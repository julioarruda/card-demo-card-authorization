// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.enums;

/**
 * Recusas da consulta dos Registros de fraude (operação {@code search-fraud-records}, API-1), na ordem de avaliação: a
 * primeira violada é a da resposta. Cada uma traz o código técnico ({@code code} do {@code Error} de contracts.yaml) e
 * a mensagem. As duas dão o status HTTP 422; o 401 e o 403 são da cadeia de segurança, não deste catálogo.
 */
public enum FraudRecordQueryRejection {

    /** Cartão ausente, nulo, não texto, corpo vazio ou que não é objeto JSON, ou sem exatamente 16 caracteres (BR-11). */
    INVALID_CARD_NUMBER("invalid_card_number", "CARD NUMBER MUST HAVE 16 CHARACTERS"),

    /** {@code after_auth_timestamp} fora do formato {@code AAAA-MM-DDTHH:MM:SS.ffffffZ} ou data e hora inexistentes (D-11). */
    INVALID_AFTER_AUTH_TIMESTAMP("invalid_after_auth_timestamp", "AFTER AUTH TIMESTAMP NOT A VALID UTC TIMESTAMP");

    private final String code;
    private final String message;

    FraudRecordQueryRejection(String code, String message) {
        this.code = code;
        this.message = message;
    }

    /** Código técnico da recusa, o {@code code} do corpo {@code Error}. */
    public String getCode() {
        return code;
    }

    /** Mensagem da recusa, o {@code message} do corpo {@code Error}. */
    public String getMessage() {
        return message;
    }
}
