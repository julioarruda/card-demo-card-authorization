// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

import com.example.demo.dto.AuthorizationRequestDto;
import com.example.demo.dto.AuthorizationResponseDto;
import com.example.demo.enums.ReasonCode;
import com.example.demo.enums.ResponseCode;
import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Monta o texto da resposta de autorização (EVT-2): seis campos separados por vírgula, nesta ordem: cartão, ID
 * da transação, código de autorização, código de resposta, motivo e valor aprovado (AC-4, BR-13, NFR-2).
 *
 * <p>O formato do valor aprovado (ainda a confirmar com um consumidor, NFR-2) fica isolado aqui: zeros à
 * esquerda suprimidos, a última posição inteira sempre exibida, ponto decimal e 2 casas decimais, sem
 * preenchimento das posições suprimidas.
 */
@Component
public class AuthorizationResponseFormatter {

    private static final String SEPARATOR = ",";

    /** A resposta a partir da solicitação lida: os três campos de identificação saem como chegaram, ou vazios. */
    public AuthorizationResponseDto toResponse(AuthorizationRequestDto request, ResponseCode responseCode,
            ReasonCode reasonCode, BigDecimal approvedAmount) {
        return AuthorizationResponseDto.builder()
                .cardNumber(orEmpty(request == null ? null : request.getCardNumber()))
                .transactionId(orEmpty(request == null ? null : request.getTransactionId()))
                .authorizationCode(orEmpty(request == null ? null : request.getTime()))
                .responseCode(responseCode)
                .reasonCode(reasonCode)
                .approvedAmount(approvedAmount)
                .build();
    }

    /** A resposta de rejeição (05, 9000, valor aprovado 0) para uma solicitação inválida ou falha técnica. */
    public AuthorizationResponseDto toRejection(AuthorizationRequestDto request) {
        return toResponse(request, ResponseCode.DECLINED, ReasonCode.OTHER, BigDecimal.ZERO);
    }

    /** O texto de EVT-2 com os seis campos. */
    public String format(AuthorizationResponseDto response) {
        return String.join(SEPARATOR,
                orEmpty(response.getCardNumber()),
                orEmpty(response.getTransactionId()),
                orEmpty(response.getAuthorizationCode()),
                response.getResponseCode() == null ? "" : response.getResponseCode().getCode(),
                response.getReasonCode() == null ? "" : response.getReasonCode().getCode(),
                formatAmount(response.getApprovedAmount()));
    }

    /** O valor aprovado como sai na resposta: "0.00", "3000.00"; nulo vale zero. */
    public String formatAmount(BigDecimal amount) {
        BigDecimal value = amount == null ? BigDecimal.ZERO : amount;
        return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
    }

    private static String orEmpty(String value) {
        return value == null ? "" : value;
    }
}
