// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

/** Falha do acesso ao banco de autorizações, com os dois códigos de retorno (gravados em I001 e I005). */
public class StoreAccessException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final String errorCode1;
    private final String errorCode2;

    public StoreAccessException(String message, String errorCode1, String errorCode2) {
        super(message);
        this.errorCode1 = errorCode1;
        this.errorCode2 = errorCode2;
    }

    public StoreAccessException(String message, String errorCode1, String errorCode2, Throwable cause) {
        super(message, cause);
        this.errorCode1 = errorCode1;
        this.errorCode2 = errorCode2;
    }

    /** Primeiro código de retorno (SQLState, ou {@code JPA} sem SQLState). */
    public String getErrorCode1() {
        return errorCode1;
    }

    /** Segundo código de retorno (código do fornecedor, ou classe da exceção). */
    public String getErrorCode2() {
        return errorCode2;
    }
}
