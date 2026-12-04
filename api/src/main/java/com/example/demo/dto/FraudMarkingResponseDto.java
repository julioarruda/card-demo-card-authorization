// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.dto;

import com.example.demo.enums.FraudMarkingOutcome;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Resposta da marcação ou remoção de fraude ({@code FraudMarkingResponse} de API-1): status S/F, mensagem, código
 * técnico da falha e o objeto JSON recebido, sem nenhuma alteração (BR-8, NFR-2).
 *
 * <p>{@code error_code} só aparece nas falhas, e {@code request} fica ausente quando o corpo não é um objeto JSON. O
 * resultado interno ({@link FraudMarkingOutcome}) não sai no corpo: dá o status HTTP (201, 200, 422 ou 500).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonPropertyOrder({"status", "message", "error_code", "request"})
public class FraudMarkingResponseDto {

    /** "S" quando o registro foi criado ou atualizado; "F" em qualquer outro caso. */
    private String status;

    /** ADD SUCCESS, UPDT SUCCESS, SYSTEM ERROR/UPDT ERROR DB2 CODE ..., STATE ... ou INVALID INPUT: ... */
    private String message;

    /** {@code invalid_input}, {@code insert_failed} ou {@code update_failed}; nulo (ausente) nos sucessos. */
    @JsonProperty("error_code")
    private String errorCode;

    /** O objeto JSON recebido, exatamente como chegou; nulo (ausente) quando o corpo não é um objeto JSON. */
    private ObjectNode request;

    /** Resultado interno, para o status HTTP; não faz parte do corpo. */
    @JsonIgnore
    private FraudMarkingOutcome outcome;

    /** Status HTTP do resultado (201, 200, 422 ou 500); não faz parte do corpo. */
    @JsonIgnore
    public int getHttpStatus() {
        return outcome.getHttpStatus();
    }
}
