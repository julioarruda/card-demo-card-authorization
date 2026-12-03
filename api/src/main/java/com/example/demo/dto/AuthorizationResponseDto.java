// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.dto;

import com.example.demo.enums.ReasonCode;
import com.example.demo.enums.ResponseCode;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Resposta de autorização (EVT-2) antes de virar texto: os seis campos do contrato de saída, na ordem em que
 * saem. Os três primeiros são copiados da solicitação como chegaram, ou vazios quando não puderam ser lidos.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationResponseDto {

    /** Número do cartão da solicitação, como chegou (vazio se ausente). */
    @Builder.Default
    private String cardNumber = "";

    /** ID da transação da solicitação, como chegou (vazio se ausente). */
    @Builder.Default
    private String transactionId = "";

    /** Código de autorização: a hora informada na solicitação (vazio se ausente). */
    @Builder.Default
    private String authorizationCode = "";

    /** Código de resposta. */
    private ResponseCode responseCode;

    /** Código do motivo. */
    private ReasonCode reasonCode;

    /** Valor aprovado; nulo vale zero. */
    private BigDecimal approvedAmount;
}
