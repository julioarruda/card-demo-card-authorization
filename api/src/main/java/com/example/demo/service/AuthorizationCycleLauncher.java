// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.AuthorizationCycleResultDto;
import com.example.demo.dto.CycleTriggerDto;
import com.example.demo.enums.CycleEndReason;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Lançador que faz o papel do gatilho da fila de requisição e inicia os ciclos (EVT-1; BR-10, BR-9; D-4, D-5).
 *
 * <ul>
 *   <li>A cada {@code authorization.trigger-check-interval-ms} verifica, sem consumir, se há solicitações na fila
 *       monitorada ({@code authorization.request-queue}); havendo solicitações e ciclo livre, monta o gatilho
 *       (fila monitorada e {@code authorization.trigger-data}) e inicia um ciclo numa thread própria (AC-16). Sem
 *       solicitação, nenhum ciclo é iniciado.
 *   <li>No máximo {@code authorization.max-concurrent-cycles} ciclos ao mesmo tempo, controlados por um
 *       {@link Semaphore}; cada ciclo tem a sua conexão com a fila (AC-7).
 *   <li>Ao fim de um ciclo por limite de solicitações ou por espera sem solicitação, nova verificação imediata, que
 *       inicia outro ciclo se ainda há solicitações (AC-3). Ao fim por falha, ou por exceção, nenhuma verificação
 *       imediata: o próximo ciclo só vem da verificação periódica seguinte (D-5).
 *   <li>{@link #stop()} para a verificação periódica e espera os ciclos em andamento terminarem, até 30 s; só
 *       depois os interrompe (D-13).
 * </ul>
 *
 * <p>Só inicia sozinho com {@code authorization.receiver-enabled=true}. A porta da fila vem por
 * {@link ObjectProvider}: o adaptador JMS só existe com o receptor ligado; sem ele, {@link #start()} não inicia nada.
 * {@link #trigger(CycleTriggerDto)} é público para que um adaptador de fila de iniciação real possa ser ligado depois
 * sem mudar o ciclo.
 */
@Slf4j
@Component
public class AuthorizationCycleLauncher implements SmartLifecycle {

    /** Espera máxima, em ms, pelo fim dos ciclos em andamento ao parar; depois disso eles são interrompidos. */
    static final long STOP_WAIT_MS = 30_000L;

    private final AuthorizationCycleService cycleService;
    private final ObjectProvider<RequestQueueConnector> connectorProvider;
    private final AuthorizationProperties properties;

    private final Object lifecycleLock = new Object();
    private final AtomicInteger cycleThreadCounter = new AtomicInteger();
    private volatile boolean running;
    private volatile Semaphore freeCycles;
    private volatile ScheduledExecutorService scheduler;
    private volatile ExecutorService cycleExecutor;

    public AuthorizationCycleLauncher(AuthorizationCycleService cycleService,
            ObjectProvider<RequestQueueConnector> connectorProvider, AuthorizationProperties properties) {
        this.cycleService = cycleService;
        this.connectorProvider = connectorProvider;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ ciclo de vida

    /** Inicia a verificação periódica do gatilho; sem a porta da fila disponível, não inicia. */
    @Override
    public void start() {
        synchronized (lifecycleLock) {
            if (running) {
                return;
            }
            if (connectorProvider.getIfAvailable() == null) {
                log.warn("Nenhum adaptador de fila de requisição disponível (authorization.receiver-enabled); "
                        + "o lançador de ciclos não foi iniciado");
                return;
            }
            long interval = Math.max(1L, properties.getTriggerCheckIntervalMs());
            freeCycles = new Semaphore(Math.max(1, properties.getMaxConcurrentCycles()));
            cycleExecutor = Executors.newCachedThreadPool(runnable -> {
                Thread thread = new Thread(runnable, "authorization-cycle-" + cycleThreadCounter.incrementAndGet());
                thread.setDaemon(true);
                return thread;
            });
            ScheduledExecutorService checker = Executors.newSingleThreadScheduledExecutor(runnable -> {
                Thread thread = new Thread(runnable, "authorization-trigger-check");
                thread.setDaemon(true);
                return thread;
            });
            scheduler = checker;
            running = true;
            checker.scheduleWithFixedDelay(this::checkQueue, 0L, interval, TimeUnit.MILLISECONDS);
            log.info("Lançador de ciclos iniciado: fila {}, verificação a cada {} ms, até {} ciclo(s) simultâneo(s)",
                    properties.getRequestQueue(), interval, Math.max(1, properties.getMaxConcurrentCycles()));
        }
    }

    /** Para a verificação do gatilho e espera os ciclos em andamento terminarem, até 30 s (D-13). */
    @Override
    public void stop() {
        ScheduledExecutorService checker;
        ExecutorService cycles;
        synchronized (lifecycleLock) {
            if (!running) {
                return;
            }
            running = false;
            checker = scheduler;
            cycles = cycleExecutor;
            scheduler = null;
            cycleExecutor = null;
        }

        long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(STOP_WAIT_MS);
        checker.shutdown();
        boolean interrupted = !awaitTermination(checker, deadline);
        cycles.shutdown();
        interrupted = interrupted || !awaitTermination(cycles, deadline);
        if (interrupted) {
            log.warn("Ciclos ainda em andamento depois de {} ms; interrompendo", STOP_WAIT_MS);
            checker.shutdownNow();
            cycles.shutdownNow();
        }
        log.info("Lançador de ciclos encerrado");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    /** Só inicia sozinho com {@code authorization.receiver-enabled=true}. */
    @Override
    public boolean isAutoStartup() {
        return properties.isReceiverEnabled();
    }

    /** Inicia por último e para primeiro, depois de o resto do contexto estar pronto. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    // ------------------------------------------------------------------ gatilho

    /**
     * Inicia um ciclo para o gatilho dado, numa thread própria, se o lançador está em execução e há ciclo livre
     * (limite de {@code authorization.max-concurrent-cycles}). Sem ciclo livre o gatilho é ignorado: as solicitações
     * seguem na fila e a verificação periódica volta a decidir.
     */
    public void trigger(CycleTriggerDto trigger) {
        Semaphore permits = freeCycles;
        if (!running || permits == null) {
            log.warn("Lançador de ciclos parado; gatilho ignorado");
            return;
        }
        if (!permits.tryAcquire()) {
            log.debug("Nenhum ciclo livre; gatilho ignorado");
            return;
        }
        launch(trigger, permits);
    }

    /** Verificação periódica ou imediata: há solicitações na fila monitorada e ciclo livre, inicia um ciclo. */
    private void checkQueue() {
        if (!running) {
            return;
        }
        Semaphore permits = freeCycles;
        if (permits == null || !permits.tryAcquire()) {
            return;
        }
        boolean launched = false;
        try {
            RequestQueueConnector connector = connectorProvider.getIfAvailable();
            String queueName = properties.getRequestQueue();
            if (connector == null || !connector.hasPendingRequests(queueName)) {
                return;
            }
            launched = launch(new CycleTriggerDto(queueName, properties.getTriggerData()), permits);
        } catch (RuntimeException failure) {
            // Sem registro de erro definido na spec: só o log; nenhum ciclo nesta verificação (plano, Riscos).
            log.error("Falha ao verificar as solicitações da fila de requisição {}", properties.getRequestQueue(),
                    failure);
        } finally {
            if (!launched) {
                permits.release();
            }
        }
    }

    /** Submete o ciclo à sua thread; o ciclo devolve a permissão ao terminar. Devolve se o ciclo foi submetido. */
    private boolean launch(CycleTriggerDto trigger, Semaphore permits) {
        ExecutorService executor = cycleExecutor;
        if (executor == null) {
            permits.release();
            return false;
        }
        try {
            executor.execute(() -> runCycle(trigger, permits));
            return true;
        } catch (RejectedExecutionException rejected) {
            permits.release();
            log.warn("Lançador de ciclos em parada; ciclo não iniciado");
            return false;
        }
    }

    /** Corpo da thread do ciclo: executa, devolve a permissão e, conforme o término, verifica a fila na hora. */
    private void runCycle(CycleTriggerDto trigger, Semaphore permits) {
        CycleEndReason endReason = null;
        try {
            AuthorizationCycleResultDto result = cycleService.runCycle(trigger);
            endReason = result == null ? null : result.getEndReason();
            log.info("Ciclo terminou: {} solicitação(ões) lida(s), motivo {}",
                    result == null ? 0 : result.getRequestsRead(), endReason);
        } catch (RuntimeException failure) {
            log.error("Ciclo terminou por exceção inesperada", failure);
        } finally {
            permits.release();
        }
        if (endReason == CycleEndReason.REQUEST_LIMIT || endReason == CycleEndReason.NO_REQUEST_AVAILABLE) {
            checkAgainNow();
        }
    }

    /** Nova verificação imediata, na thread de verificação (serializada com a periódica). */
    private void checkAgainNow() {
        ScheduledExecutorService checker = scheduler;
        if (!running || checker == null) {
            return;
        }
        try {
            checker.execute(this::checkQueue);
        } catch (RejectedExecutionException ignored) {
            // parada em andamento: não há mais verificação
        }
    }

    /** Espera o fim do executor até o prazo; devolve falso se estourou o prazo ou a thread foi interrompida. */
    private static boolean awaitTermination(ExecutorService executor, long deadlineNanos) {
        try {
            return executor.awaitTermination(Math.max(0L, deadlineNanos - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
