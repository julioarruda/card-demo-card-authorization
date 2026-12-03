// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.enums.ErrorLocation;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Receptor da fila de requisição de autorização (EXT-1, EVT-1; D-9): abre a fila, mantém N consumidores
 * simultâneos lendo solicitações e a fecha ao parar. Não usa o contêiner de listener do Spring para que as falhas
 * de abertura, leitura e fechamento da fila sejam registradas.
 *
 * <ul>
 *   <li>Abertura: se falha, grava o erro crítico M001 com os dois códigos de erro da fila e a recepção é encerrada
 *       (nenhum consumidor é iniciado, nenhuma solicitação é lida) (AC-36).
 *   <li>Leitura: "não há solicitação disponível" não é erro e não gera registro; qualquer outra falha grava o erro
 *       crítico M003 e o consumidor segue para a próxima leitura (AC-37).
 *   <li>Fechamento: se falha, grava o aviso M005; o que já foi confirmado não é tocado (AC-38).
 *   <li>Cada solicitação é entregue a {@link AuthorizationProcessingService#process} como uma unidade própria: a
 *       falha de uma não derruba o laço do consumidor nem as demais (AC-29).
 * </ul>
 *
 * <p>O número de consumidores vem de {@code authorization.consumers}. O receptor só inicia sozinho com
 * {@code authorization.receiver-enabled=true} (desligado por padrão); fora disso só {@link #start()} o inicia.
 * A fila é resolvida na partida, pois sem o receptor ligado o adaptador de produção não existe.
 */
@Slf4j
@Component
public class AuthorizationRequestReceiver implements SmartLifecycle {

    /** Pausa, em ms, de um consumidor depois de uma falha de leitura, para não inundar o registro de erro. */
    static final long READ_FAILURE_BACKOFF_MS = 200L;

    /** Espera máxima, em ms, pelo fim dos consumidores ao parar; depois disso eles são interrompidos. */
    static final long STOP_WAIT_MS = 30_000L;

    private final ObjectProvider<AuthorizationRequestQueue> queueProvider;
    private final AuthorizationProcessingService processingService;
    private final ErrorLogService errorLogService;
    private final AuthorizationProperties properties;

    private final Object lifecycleLock = new Object();
    private final AtomicInteger threadCounter = new AtomicInteger();
    private final List<Thread> consumerThreads = new ArrayList<>();
    private volatile boolean running;
    private AuthorizationRequestQueue queue;

    public AuthorizationRequestReceiver(ObjectProvider<AuthorizationRequestQueue> queueProvider,
            AuthorizationProcessingService processingService, ErrorLogService errorLogService,
            AuthorizationProperties properties) {
        this.queueProvider = queueProvider;
        this.processingService = processingService;
        this.errorLogService = errorLogService;
        this.properties = properties;
    }

    // ------------------------------------------------------------------ ciclo de vida

    @Override
    public void start() {
        synchronized (lifecycleLock) {
            if (running) {
                return;
            }
            AuthorizationRequestQueue requestQueue = queueProvider.getObject();
            try {
                requestQueue.open();
            } catch (AuthorizationRequestQueue.RequestQueueException failure) {
                log.error("Falha ao abrir a fila de requisição; a recepção de solicitações foi encerrada", failure);
                errorLogService.record(ErrorLocation.M001, null, failure.getErrorCode1(), failure.getErrorCode2());
                return;
            } catch (RuntimeException failure) {
                log.error("Falha ao abrir a fila de requisição; a recepção de solicitações foi encerrada", failure);
                errorLogService.record(ErrorLocation.M001, null, null, failure.getClass().getSimpleName());
                return;
            }

            queue = requestQueue;
            running = true;
            int consumers = Math.max(1, properties.getConsumers());
            for (int i = 0; i < consumers; i++) {
                Thread consumer = new Thread(() -> consume(requestQueue),
                        "authorization-receiver-" + threadCounter.incrementAndGet());
                consumer.setDaemon(true);
                consumerThreads.add(consumer);
                consumer.start();
            }
            log.info("Recepção de solicitações iniciada com {} consumidor(es)", consumers);
        }
    }

    @Override
    public void stop() {
        AuthorizationRequestQueue requestQueue;
        List<Thread> threads;
        synchronized (lifecycleLock) {
            if (!running) {
                return;
            }
            running = false;
            requestQueue = queue;
            queue = null;
            threads = new ArrayList<>(consumerThreads);
            consumerThreads.clear();
        }

        // Os consumidores terminam a solicitação em curso (cada uma é uma unidade) e saem do laço.
        for (Thread consumer : threads) {
            awaitEnd(consumer);
        }

        try {
            requestQueue.close();
        } catch (RuntimeException failure) {
            log.warn("Falha ao fechar a fila de requisição", failure);
            String code1 = null;
            String code2 = failure.getClass().getSimpleName();
            if (failure instanceof AuthorizationRequestQueue.RequestQueueException queueFailure) {
                code1 = queueFailure.getErrorCode1();
                code2 = queueFailure.getErrorCode2();
            }
            errorLogService.record(ErrorLocation.M005, null, code1, code2);
        }
        log.info("Recepção de solicitações encerrada");
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public boolean isAutoStartup() {
        return properties.isReceiverEnabled();
    }

    /** Inicia por último e para primeiro, depois de o resto do contexto estar pronto. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    // ------------------------------------------------------------------ consumidor

    /** Laço de um consumidor: lê, entrega cada solicitação como uma unidade e segue até a parada. */
    private void consume(AuthorizationRequestQueue requestQueue) {
        while (running) {
            Optional<InboundAuthorizationMessageDto> received;
            try {
                received = requestQueue.receive();
            } catch (RuntimeException failure) {
                if (!running) {
                    return;
                }
                recordReadFailure(failure);
                if (!pause(READ_FAILURE_BACKOFF_MS)) {
                    return;
                }
                continue;
            }

            if (received == null || received.isEmpty()) {
                continue; // "não há solicitação disponível" não é erro (AC-37)
            }
            handle(received.get());
        }
    }

    /** Uma solicitação, uma unidade: nenhuma falha dela sai daqui (AC-29). */
    private void handle(InboundAuthorizationMessageDto message) {
        try {
            processingService.process(message);
        } catch (RuntimeException | Error failure) {
            // Sem o corpo da solicitação no log: pode conter o número do cartão.
            log.error("Falha inesperada ao processar uma solicitação (correlação {})", message.getCorrelationId(),
                    failure);
        }
    }

    private void recordReadFailure(RuntimeException failure) {
        log.error("Falha ao ler a fila de requisição", failure);
        String code1 = null;
        String code2 = failure.getClass().getSimpleName();
        if (failure instanceof AuthorizationRequestQueue.RequestQueueException queueFailure) {
            code1 = queueFailure.getErrorCode1();
            code2 = queueFailure.getErrorCode2();
        }
        try {
            errorLogService.record(ErrorLocation.M003, null, code1, code2);
        } catch (RuntimeException recordFailure) {
            log.error("Falha ao gravar o registro de erro M003", recordFailure);
        }
    }

    // ------------------------------------------------------------------ apoio

    private void awaitEnd(Thread consumer) {
        try {
            consumer.join(STOP_WAIT_MS);
            if (consumer.isAlive()) {
                log.warn("Consumidor {} não terminou em {} ms; interrompendo", consumer.getName(), STOP_WAIT_MS);
                consumer.interrupt();
                consumer.join(STOP_WAIT_MS);
            }
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    /** Dorme sem ignorar a parada; devolve {@code false} se o consumidor deve sair. */
    private boolean pause(long millis) {
        try {
            Thread.sleep(millis);
            return running;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return false;
        }
    }
}
