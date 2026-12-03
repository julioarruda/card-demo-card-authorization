// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

/**
 * Porta de EXT-2 (fila de resposta de autorização, EVT-2): entrega o corpo da resposta ao destino indicado na
 * solicitação, com o mesmo identificador de correlação, não persistente e com validade configurada.
 *
 * <p>A falha de envio (M004) é {@link ReplySendException}.
 */
public interface AuthorizationReplySender {

    /**
     * Envia a resposta.
     *
     * @param replyTo destino da resposta, como veio na solicitação
     * @param correlationId identificador de correlação da solicitação
     * @param body corpo da resposta, seis campos separados por vírgula
     * @throws ReplySendException se a resposta não puder ser entregue
     */
    void send(String replyTo, String correlationId, String body);

    /** Falha ao entregar a resposta. */
    class ReplySendException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public ReplySendException(String message) {
            super(message);
        }

        public ReplySendException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
