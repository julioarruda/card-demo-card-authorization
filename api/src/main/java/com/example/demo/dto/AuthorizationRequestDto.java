// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Solicitação de autorização (EVT-1) separada nas 18 posições do contrato de entrada (plano, D-6).
 *
 * <p>Os campos de texto são os valores como chegaram, sem {@code trim}; campo ausente (vazio, só espaços ou
 * faltando na mensagem) fica como texto vazio, nunca nulo. {@link #valid} diz se a solicitação cumpre BR-14: uma
 * solicitação inválida ainda traz os campos lidos, para a resposta de rejeição e a chave do evento do aviso A004.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationRequestDto {

    /** Data da solicitação (posição 1); só a presença é verificada. */
    @Builder.Default
    private String date = "";

    /** Hora da solicitação (posição 2); é o código de autorização da resposta. */
    @Builder.Default
    private String time = "";

    /** Número do cartão (posição 3), como chegou. */
    @Builder.Default
    private String cardNumber = "";

    /** Tipo de autorização (posição 4). */
    @Builder.Default
    private String authType = "";

    /** Validade do cartão (posição 5). */
    @Builder.Default
    private String cardExpiry = "";

    /** Tipo da mensagem (posição 6; parte de "tipo e origem da mensagem"). */
    @Builder.Default
    private String messageType = "";

    /** Origem da mensagem (posição 7; parte de "tipo e origem da mensagem"). */
    @Builder.Default
    private String messageSource = "";

    /** Código de processamento (posição 8). */
    @Builder.Default
    private String processingCode = "";

    /** Valor da transação (posição 9) como chegou. */
    @Builder.Default
    private String amountText = "";

    /** Valor da transação já convertido; nulo quando a solicitação é inválida pelo valor. */
    private BigDecimal amount;

    /** MCC (posição 10). */
    @Builder.Default
    private String mcc = "";

    /** País adquirente (posição 11). */
    @Builder.Default
    private String country = "";

    /** Modo de entrada POS (posição 12); não é validado. */
    @Builder.Default
    private String posEntryMode = "";

    /** ID do comerciante (posição 13). */
    @Builder.Default
    private String merchantId = "";

    /** Nome do comerciante (posição 14). */
    @Builder.Default
    private String merchantName = "";

    /** Cidade do comerciante (posição 15). */
    @Builder.Default
    private String merchantCity = "";

    /** Estado do comerciante (posição 16). */
    @Builder.Default
    private String merchantState = "";

    /** CEP do comerciante (posição 17). */
    @Builder.Default
    private String merchantZip = "";

    /** ID da transação (posição 18), como chegou. */
    @Builder.Default
    private String transactionId = "";

    /** Se a solicitação cumpre BR-14 e pode seguir para a decisão. */
    private boolean valid;
}
