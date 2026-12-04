// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.annotation.JsonPropertyOrder;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Um Registro de fraude na resposta da consulta ({@code FraudRecord} de API-1): os 26 campos da tabela
 * {@code authorization_fraud} (ENT-1), em snake_case, sempre presentes; o campo vazio é escrito como {@code null}.
 *
 * <p>{@code auth_timestamp} é texto {@code AAAA-MM-DDTHH:MM:SS.ffffffZ}, sempre com 6 dígitos de fração e o sufixo
 * {@code Z} (D-11): é o valor que o chamador devolve em {@code after_auth_timestamp} na continuação. Os valores são
 * números JSON com 2 casas (D-10), e {@code fraud_report_date} é a data {@code AAAA-MM-DD}.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonInclude(JsonInclude.Include.ALWAYS)
@JsonPropertyOrder({"card_number", "auth_timestamp", "auth_type", "card_expiry_date", "message_type", "message_source",
        "auth_id_code", "auth_response_code", "auth_response_reason", "processing_code", "transaction_amount",
        "approved_amount", "merchant_category_code", "acquirer_country_code", "merchant_id", "merchant_name",
        "merchant_city", "merchant_state", "merchant_zip", "pos_entry_mode", "transaction_id", "match_status",
        "auth_fraud", "fraud_report_date", "account_id", "customer_id"})
public class FraudRecordDto {

    /** Os 16 caracteres como gravados (BR-4); fora do {@code toString} para não aparecer em claro no log (NFR-3). */
    @ToString.Exclude
    @JsonProperty("card_number")
    private String cardNumber;

    /** Timestamp da autorização em UTC, {@code AAAA-MM-DDTHH:MM:SS.ffffffZ} (D-11). */
    @JsonProperty("auth_timestamp")
    private String authTimestamp;

    @JsonProperty("auth_type")
    private String authType;

    @JsonProperty("card_expiry_date")
    private String cardExpiryDate;

    @JsonProperty("message_type")
    private String messageType;

    @JsonProperty("message_source")
    private String messageSource;

    @JsonProperty("auth_id_code")
    private String authIdCode;

    @JsonProperty("auth_response_code")
    private String authResponseCode;

    @JsonProperty("auth_response_reason")
    private String authResponseReason;

    @JsonProperty("processing_code")
    private String processingCode;

    @JsonProperty("transaction_amount")
    private BigDecimal transactionAmount;

    @JsonProperty("approved_amount")
    private BigDecimal approvedAmount;

    @JsonProperty("merchant_category_code")
    private String merchantCategoryCode;

    @JsonProperty("acquirer_country_code")
    private String acquirerCountryCode;

    @JsonProperty("merchant_id")
    private String merchantId;

    @JsonProperty("merchant_name")
    private String merchantName;

    @JsonProperty("merchant_city")
    private String merchantCity;

    @JsonProperty("merchant_state")
    private String merchantState;

    @JsonProperty("merchant_zip")
    private String merchantZip;

    @JsonProperty("pos_entry_mode")
    private Short posEntryMode;

    @JsonProperty("transaction_id")
    private String transactionId;

    @JsonProperty("match_status")
    private String matchStatus;

    @JsonProperty("auth_fraud")
    private String authFraud;

    @JsonProperty("fraud_report_date")
    @JsonFormat(shape = JsonFormat.Shape.STRING, pattern = "yyyy-MM-dd")
    private LocalDate fraudReportDate;

    @JsonProperty("account_id")
    private Long accountId;

    @JsonProperty("customer_id")
    private Long customerId;
}
