// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.authorization.support;

import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.service.AuthorizationRequestQueue;
import java.util.Deque;
import java.util.Optional;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Substituto em memória da porta {@link AuthorizationRequestQueue} (EXT-1, Fila MQ de requisição de
 * autorização) para os testes de aceitação da feature 001-autorizar-ou-recusar-cartao-em-tempo-real.
 *
 * <p>Permite simular: fila vazia ({@link Optional#empty()}, que não é erro), falha de abertura, falha de
 * leitura e falha de fechamento (todas com {@link AuthorizationRequestQueue.RequestQueueException} e os dois
 * códigos de erro da fila). As leituras podem ser roteirizadas, na ordem: cada leitura consome primeiro o
 * próximo resultado roteirizado e, sem roteiro, a próxima mensagem enfileirada.
 */
public class FakeAuthorizationRequestQueue implements AuthorizationRequestQueue {

    /** Espera de uma leitura sem mensagem, para o receptor não girar em falso durante o teste. */
    private static final long EMPTY_READ_WAIT_MS = 20L;

    /** Resultado roteirizado de uma leitura: falha, ou "não há solicitação disponível" quando nula. */
    private record ScriptedRead(AuthorizationRequestQueue.RequestQueueException failure) {
    }

    private final BlockingQueue<InboundAuthorizationMessageDto> messages = new LinkedBlockingQueue<>();
    private final Deque<ScriptedRead> scriptedReads = new ConcurrentLinkedDeque<>();

    private volatile AuthorizationRequestQueue.RequestQueueException openFailure;
    private volatile AuthorizationRequestQueue.RequestQueueException closeFailure;
    private volatile boolean open;

    private final AtomicInteger openCalls = new AtomicInteger();
    private final AtomicInteger receiveCalls = new AtomicInteger();
    private final AtomicInteger emptyReads = new AtomicInteger();
    private final AtomicInteger closeCalls = new AtomicInteger();

    // ---------------------------------------------------------------- porta

    @Override
    public void open() {
        openCalls.incrementAndGet();
        AuthorizationRequestQueue.RequestQueueException failure = openFailure;
        if (failure != null) {
            throw failure;
        }
        open = true;
    }

    @Override
    public Optional<InboundAuthorizationMessageDto> receive() {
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
        AuthorizationRequestQueue.RequestQueueException failure = closeFailure;
        if (failure != null) {
            throw failure;
        }
    }

    // --------------------------------------------------------------- roteiro

    /** Põe uma solicitação na fila. */
    public void enqueue(InboundAuthorizationMessageDto message) {
        messages.add(message);
    }

    /** A abertura da fila passa a falhar com a exceção dada (M001). */
    public void failOpenWith(AuthorizationRequestQueue.RequestQueueException failure) {
        openFailure = failure;
    }

    /** A próxima leitura ainda não roteirizada devolve "não há solicitação disponível". */
    public void scriptEmptyRead() {
        scriptedReads.add(new ScriptedRead(null));
    }

    /** A próxima leitura ainda não roteirizada falha com a exceção dada (M003). */
    public void scriptReadFailure(AuthorizationRequestQueue.RequestQueueException failure) {
        scriptedReads.add(new ScriptedRead(failure));
    }

    /** O fechamento da fila passa a falhar com a exceção dada (M005). */
    public void failCloseWith(AuthorizationRequestQueue.RequestQueueException failure) {
        closeFailure = failure;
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

    /** Zera todo o estado (mensagens, roteiro, falhas e contadores) entre testes. */
    public void reset() {
        messages.clear();
        scriptedReads.clear();
        openFailure = null;
        closeFailure = null;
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
