// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

import com.example.demo.dto.InboundAuthorizationMessageDto;
import java.util.Optional;

/**
 * Porta de EXT-1 (fila de requisição de autorização, EVT-1): abrir, ler e fechar.
 *
 * <p>Fila sem solicitação disponível não é erro: {@link #receive()} devolve {@link Optional#empty()}. As falhas
 * de abertura (M001), de leitura (M003) e de fechamento (M005) são {@link RequestQueueException}, com os dois
 * códigos de erro da fila.
 */
public interface AuthorizationRequestQueue {

    /** Abre a fila de requisição. */
    void open();

    /** Lê a próxima solicitação; vazio se não há solicitação disponível. */
    Optional<InboundAuthorizationMessageDto> receive();

    /** Fecha a fila de requisição. */
    void close();

    /** Falha técnica da fila de requisição, com os dois códigos de erro da fila. */
    class RequestQueueException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final String errorCode1;
        private final String errorCode2;

        public RequestQueueException(String message, String errorCode1, String errorCode2) {
            super(message);
            this.errorCode1 = errorCode1;
            this.errorCode2 = errorCode2;
        }

        public RequestQueueException(String message, String errorCode1, String errorCode2, Throwable cause) {
            super(message, cause);
            this.errorCode1 = errorCode1;
            this.errorCode2 = errorCode2;
        }

        /** Primeiro código de erro da fila. */
        public String getErrorCode1() {
            return errorCode1;
        }

        /** Segundo código de erro da fila. */
        public String getErrorCode2() {
            return errorCode2;
        }
    }
}
