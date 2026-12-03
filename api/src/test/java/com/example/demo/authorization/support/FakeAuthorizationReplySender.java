// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.authorization.support;

import com.example.demo.service.AuthorizationReplySender;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Substituto em memória da porta {@link AuthorizationReplySender} (EXT-2, Fila MQ de resposta de
 * autorização) para os testes de aceitação da feature 001-autorizar-ou-recusar-cartao-em-tempo-real.
 *
 * <p>Registra cada resposta entregue (destino reply-to, identificador de correlação e corpo) e conta as
 * tentativas de envio; permite simular a falha de envio (M004) com
 * {@link AuthorizationReplySender.ReplySendException}.
 */
public class FakeAuthorizationReplySender implements AuthorizationReplySender {

    /** Uma resposta entregue: destino indicado na solicitação, correlação e corpo de seis campos. */
    public record SentReply(String replyTo, String correlationId, String body) {
    }

    private final List<SentReply> sent = new CopyOnWriteArrayList<>();
    private final AtomicInteger attempts = new AtomicInteger();
    private volatile boolean failing;
    private volatile Runnable beforeSend;

    // ---------------------------------------------------------------- porta

    @Override
    public void send(String replyTo, String correlationId, String body) {
        attempts.incrementAndGet();
        Runnable hook = beforeSend;
        if (hook != null) {
            hook.run();
        }
        if (failing) {
            throw new AuthorizationReplySender.ReplySendException("falha simulada no envio da resposta");
        }
        sent.add(new SentReply(replyTo, correlationId, body));
    }

    // --------------------------------------------------------------- roteiro

    /** A partir de agora, todo envio falha. */
    public void failSends() {
        failing = true;
    }

    /** Os envios voltam a funcionar; o que já foi registrado é mantido. */
    public void allowSends() {
        failing = false;
    }

    /**
     * Executa o gancho dado no início de cada envio, na thread de quem envia (dentro da unidade de
     * trabalho da solicitação), para os testes observarem o que está gravado no momento do envio.
     * {@code null} remove o gancho.
     */
    public void beforeEachSend(Runnable hook) {
        beforeSend = hook;
    }

    // ------------------------------------------------------------ evidências

    /** Respostas entregues com sucesso, na ordem do envio (cópia imutável). */
    public List<SentReply> sent() {
        return List.copyOf(sent);
    }

    /** Tentativas de envio, com ou sem sucesso. */
    public int attempts() {
        return attempts.get();
    }

    /** Zera todo o estado (respostas, tentativas e falha) entre testes. */
    public void reset() {
        sent.clear();
        attempts.set(0);
        failing = false;
        beforeSend = null;
    }
}
