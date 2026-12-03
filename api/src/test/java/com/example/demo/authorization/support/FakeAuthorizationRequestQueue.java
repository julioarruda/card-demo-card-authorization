// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.authorization.support;

import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.service.RequestQueueConnection;
import com.example.demo.service.RequestQueueConnector;
import com.example.demo.service.RequestQueueException;
import java.time.Duration;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Substituto em memória da porta {@link RequestQueueConnector} (EXT-1, Fila MQ de requisição de autorização) para
 * os testes de aceitação da feature 001-autorizar-ou-recusar-cartao-em-tempo-real que rodam um ciclo da feature
 * 002 (AC-36 a AC-38).
 *
 * <p>Permite simular: fila vazia ({@link Optional#empty()}, que não é erro), falha de abertura, falha de
 * leitura e falha de fechamento (todas com {@link RequestQueueException} e os dois códigos de erro da fila). As
 * leituras podem ser roteirizadas, na ordem: cada leitura consome primeiro o próximo resultado roteirizado e, sem
 * roteiro, a próxima mensagem enfileirada. O roteiro, as mensagens e os contadores são do substituto, não de uma
 * conexão: valem para todos os ciclos que o usam, na ordem em que leem.
 */
public class FakeAuthorizationRequestQueue implements RequestQueueConnector {

    /** Espera de uma leitura sem mensagem, para o ciclo não girar em falso durante o teste (a espera pedida é ignorada). */
    private static final long EMPTY_READ_WAIT_MS = 20L;

    /** Resultado roteirizado de uma leitura: falha, ou "não há solicitação disponível" quando nula. */
    private record ScriptedRead(RequestQueueException failure) {
    }

    private final BlockingQueue<InboundAuthorizationMessageDto> messages = new LinkedBlockingQueue<>();
    private final Deque<ScriptedRead> scriptedReads = new ConcurrentLinkedDeque<>();

    private volatile RequestQueueException openFailure;
    private volatile RequestQueueException closeFailure;
    private volatile Runnable beforeClose;
    private volatile boolean open;

    private final AtomicInteger openCalls = new AtomicInteger();
    private final AtomicInteger receiveCalls = new AtomicInteger();
    private final AtomicInteger emptyReads = new AtomicInteger();
    private final AtomicInteger closeCalls = new AtomicInteger();

    // ---------------------------------------------------------------- porta

    @Override
    public RequestQueueConnection open(String queueName) {
        openCalls.incrementAndGet();
        RequestQueueException failure = openFailure;
        if (failure != null) {
            throw failure;
        }
        open = true;
        return new FakeConnection();
    }

    @Override
    public boolean hasPendingRequests(String queueName) {
        return !messages.isEmpty();
    }

    /** Conexão de um ciclo: lê e fecha sobre o roteiro e os contadores do substituto. */
    private final class FakeConnection implements RequestQueueConnection {

        @Override
        public Optional<InboundAuthorizationMessageDto> receive(Duration wait) {
            receiveCalls.incrementAndGet();
            ScriptedRead scripted = scriptedReads.poll();
            if (scripted != null) {
                if (scripted.failure() != null) {
                    throw scripted.failure();
                }
                pause();
                emptyReads.incrementAndGet();
                return Optional.empty();
            }
            InboundAuthorizationMessageDto message = null;
            try {
                message = messages.poll(EMPTY_READ_WAIT_MS, TimeUnit.MILLISECONDS);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
            if (message == null) {
                emptyReads.incrementAndGet();
            }
            return Optional.ofNullable(message);
        }

        @Override
        public void close() {
            closeCalls.incrementAndGet();
            open = false;
            Runnable hook = beforeClose;
            if (hook != null) {
                hook.run();
            }
            RequestQueueException failure = closeFailure;
            if (failure != null) {
                throw failure;
            }
        }
    }

    // --------------------------------------------------------------- roteiro

    /** Põe uma solicitação na fila. */
    public void enqueue(InboundAuthorizationMessageDto message) {
        messages.add(message);
    }

    /** A abertura da fila passa a falhar com a exceção dada (M001). */
    public void failOpenWith(RequestQueueException failure) {
        openFailure = failure;
    }

    /** A próxima leitura ainda não roteirizada devolve "não há solicitação disponível". */
    public void scriptEmptyRead() {
        scriptedReads.add(new ScriptedRead(null));
    }

    /** A próxima leitura ainda não roteirizada falha com a exceção dada (M003). */
    public void scriptReadFailure(RequestQueueException failure) {
        scriptedReads.add(new ScriptedRead(failure));
    }

    /** O fechamento da fila passa a falhar com a exceção dada (M005). */
    public void failCloseWith(RequestQueueException failure) {
        closeFailure = failure;
    }

    /** Gancho executado no fechamento da fila, antes de a falha de fechamento (se houver) ser lançada. */
    public void beforeClose(Runnable hook) {
        beforeClose = hook;
    }

    // ------------------------------------------------------------ evidências

    public int openCalls() {
        return openCalls.get();
    }

    public int receiveCalls() {
        return receiveCalls.get();
    }

    /** Leituras que devolveram "não há solicitação disponível". */
    public int emptyReads() {
        return emptyReads.get();
    }

    public int closeCalls() {
        return closeCalls.get();
    }

    /** Solicitações enfileiradas e ainda não lidas. */
    public int pendingMessages() {
        return messages.size();
    }

    public boolean isOpen() {
        return open;
    }

    /** Zera todo o estado (mensagens, roteiro, falhas, gancho e contadores) entre testes. */
    public void reset() {
        messages.clear();
        scriptedReads.clear();
        openFailure = null;
        closeFailure = null;
        beforeClose = null;
        open = false;
        openCalls.set(0);
        receiveCalls.set(0);
        emptyReads.set(0);
        closeCalls.set(0);
    }

    private static void pause() {
        try {
            TimeUnit.MILLISECONDS.sleep(EMPTY_READ_WAIT_MS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
