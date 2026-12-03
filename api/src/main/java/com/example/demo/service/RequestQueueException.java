// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

/** Falha técnica da fila de requisição, com os dois códigos de erro da fila (gravados em M001, M003 e M005). */
public class RequestQueueException extends RuntimeException {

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
