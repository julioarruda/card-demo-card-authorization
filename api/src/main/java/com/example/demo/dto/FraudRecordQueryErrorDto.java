// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.dto;

import com.example.demo.enums.FraudRecordQueryRejection;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Recusa da consulta dos Registros de fraude ({@code Error} de API-1): {@code {"status":"F","code":...,"message":...}},
 * a mesma forma do {@code Error} da 005 e do corpo que a cadeia de segurança escreve no 401 e no 403. Nunca traz
 * {@code records} nem o número do cartão.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonPropertyOrder({"status", "code", "message"})
public class FraudRecordQueryErrorDto {

    /** Status de toda recusa: a consulta foi recusada. */
    public static final String FAILED = "F";

    /** Sempre "F". */
    private String status;

    /** {@code invalid_card_number} ou {@code invalid_after_auth_timestamp}. */
    private String code;

    /** A mensagem da recusa (contracts.yaml, {@code Error.message}). */
    private String message;

    /** O corpo da recusa dada. */
    public static FraudRecordQueryErrorDto of(FraudRecordQueryRejection rejection) {
        return new FraudRecordQueryErrorDto(FAILED, rejection.getCode(), rejection.getMessage());
    }
}
