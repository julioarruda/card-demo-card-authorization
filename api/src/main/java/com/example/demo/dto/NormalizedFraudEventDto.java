// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Evento de autorização com indicadores de fraude (EVT-1) já normalizado e validado, pronto para gravar no Registro
 * de fraude (ENT-1, tabela {@code authorization_fraud}).
 *
 * <p>Traz os 23 campos que vêm do evento, já nos valores das colunas: textos de tamanho fixo completados ou truncados
 * (BR-4), nome do comerciante até 22 caracteres (BR-5), campos sem regra como recebidos (BR-6), valores com 2 casas
 * (BR-7), conta e cliente inteiros (BR-8) e indicadores Y ou N (BR-9, BR-10). A 24ª coluna, {@code fraud_report_date},
 * não vem do evento: é a data corrente do sistema, dada pelo {@code Clock} na gravação (BR-11, D-12).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class NormalizedFraudEventDto {

    /** Número do cartão como recebido, 16 caracteres (BR-2); fora do {@code toString} (D-13). */
    @ToString.Exclude
    private String cardNumber;

    /** Timestamp da autorização em UTC, sem fuso, com resolução de microssegundos (BR-3). */
    private LocalDateTime authTimestamp;

    /** Tipo de autorização, 4 caracteres; nulo vira 4 espaços (BR-4). */
    private String authType;

    /** Validade do cartão, 4 caracteres; nula continua nula (BR-4, D-6). */
    private String cardExpiryDate;

    /** Tipo da mensagem, como recebido (BR-6). */
    private String messageType;

    /** Origem da mensagem, como recebida (BR-6). */
    private String messageSource;

    /** Código de identificação da autorização, como recebido, sem limite; nulo quando ausente (BR-10 da 006). */
    private String authIdCode;

    /** Motivo da resposta da autorização, como recebido, sem limite; nulo quando ausente (BR-10 da 006). */
    private String authResponseReason;

    /** Código de processamento, como recebido (BR-6). */
    private String processingCode;

    /** MCC, como recebido (BR-6). */
    private String merchantCategoryCode;

    /** Código do país adquirente, 3 caracteres; nulo continua nulo (BR-4, D-6). */
    private String acquirerCountryCode;

    /** Modo de entrada no POS, de -32768 a 32767, como recebido; nulo quando ausente, nulo ou vazio (BR-6, D-8). */
    private Short posEntryMode;

    /** ID do comerciante, 15 caracteres; nulo vira 15 espaços (BR-4). */
    private String merchantId;

    /** Nome do comerciante, até 22 caracteres, sem completar e com os espaços preservados; nulo continua nulo (BR-5). */
    private String merchantName;

    /** Cidade do comerciante, como recebida (BR-6). */
    private String merchantCity;

    /** Estado do comerciante, como recebido (BR-6). */
    private String merchantState;

    /** CEP do comerciante, 9 caracteres; nulo vira 9 espaços (BR-4). */
    private String merchantZip;

    /** ID da transação, 15 caracteres (BR-4). */
    private String transactionId;

    /** Valor da transação, maior que zero, com 2 casas (half-up, BR-7). */
    private BigDecimal transactionAmount;

    /** Valor aprovado, de zero até o valor da transação, com 2 casas (half-up, BR-7). */
    private BigDecimal approvedAmount;

    /** Código de resposta da autorização, como recebido (BR-6). */
    private String authResponseCode;

    /** Status de correspondência, "Y" ou "N" (BR-10). */
    private String matchStatus;

    /** Indicador de fraude, "Y" ou "N" (BR-9). */
    private String authFraud;

    /** Conta, de 0 a 99999999999 (BR-8). */
    private Long accountId;

    /** Cliente, de 0 a 999999999 (BR-8). */
    private Long customerId;
}
