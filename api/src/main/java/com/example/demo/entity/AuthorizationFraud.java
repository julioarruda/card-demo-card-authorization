// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;

/**
 * Registro de fraude (ENT-1, tabela {@code authorization_fraud}): o evento de autorização já normalizado, um por
 * número do cartão e timestamp da autorização (BR-1).
 *
 * <p>Depois de gravado, só o indicador de fraude e a data de relato mudam (BR-13, BR-14): todas as demais colunas
 * são {@code updatable = false}. A gravação é só por {@code persist} (nunca {@code merge}/{@code save}, que
 * regravaria o registro inteiro) e a atualização é a de {@code AuthorizationFraudRepository} pela chave exata (D-10).
 * Igualdade e hash pela chave.
 */
@Entity
@Table(name = "authorization_fraud")
@IdClass(AuthorizationFraudId.class)
@Getter
@Setter
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationFraud {

    /** Número do cartão, 16 caracteres (BR-2); fora do {@code toString} para não aparecer em claro no log (D-13). */
    @Id
    @EqualsAndHashCode.Include
    @ToString.Exclude
    @JdbcTypeCode(Types.CHAR)
    @Column(name = "card_number", nullable = false, updatable = false, length = 16)
    private String cardNumber;

    /** Timestamp da autorização em UTC, sem fuso, com 6 dígitos de fração (BR-3). */
    @Id
    @EqualsAndHashCode.Include
    @Column(name = "auth_timestamp", nullable = false, updatable = false)
    private LocalDateTime authTimestamp;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "auth_type", nullable = false, updatable = false, length = 4)
    private String authType;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "card_expiry_date", updatable = false, length = 4)
    private String cardExpiryDate;

    @Column(name = "message_type", updatable = false)
    private String messageType;

    @Column(name = "message_source", updatable = false)
    private String messageSource;

    /** Código de identificação da autorização (AUTHIDCODE), como recebido, sem limite de tamanho; opcional (BR-10). */
    @Column(name = "auth_id_code", updatable = false)
    private String authIdCode;

    /** Motivo da resposta da autorização (AUTHRESPREASON), como recebido, sem limite de tamanho; opcional (BR-10). */
    @Column(name = "auth_response_reason", updatable = false)
    private String authResponseReason;

    @Column(name = "processing_code", updatable = false)
    private String processingCode;

    @Column(name = "merchant_category_code", updatable = false)
    private String merchantCategoryCode;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "acquirer_country_code", updatable = false, length = 3)
    private String acquirerCountryCode;

    /** Modo de entrada no POS, de -32768 a 32767, como recebido (BR-6); opcional. */
    @Column(name = "pos_entry_mode", updatable = false)
    private Short posEntryMode;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "merchant_id", nullable = false, updatable = false, length = 15)
    private String merchantId;

    /** Até 22 caracteres, sem completar, com os espaços preservados (BR-5). */
    @Column(name = "merchant_name", updatable = false, length = 22)
    private String merchantName;

    @Column(name = "merchant_city", updatable = false)
    private String merchantCity;

    @Column(name = "merchant_state", updatable = false)
    private String merchantState;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "merchant_zip", nullable = false, updatable = false, length = 9)
    private String merchantZip;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "transaction_id", nullable = false, updatable = false, length = 15)
    private String transactionId;

    @Column(name = "transaction_amount", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal transactionAmount;

    @Column(name = "approved_amount", nullable = false, updatable = false, precision = 12, scale = 2)
    private BigDecimal approvedAmount;

    @Column(name = "auth_response_code", updatable = false)
    private String authResponseCode;

    /** Status de correspondência, Y ou N (BR-10). */
    @JdbcTypeCode(Types.CHAR)
    @Column(name = "match_status", nullable = false, updatable = false, length = 1)
    private String matchStatus;

    /** Indicador de fraude, Y ou N (BR-9); atualizável pela atualização de BR-13. */
    @JdbcTypeCode(Types.CHAR)
    @Column(name = "auth_fraud", nullable = false, length = 1)
    private String authFraud;

    /** Data corrente do sistema na gravação (BR-11); atualizável pela atualização de BR-13. */
    @Column(name = "fraud_report_date", nullable = false)
    private LocalDate fraudReportDate;

    @Column(name = "account_id", nullable = false, updatable = false)
    private Long accountId;

    @Column(name = "customer_id", nullable = false, updatable = false)
    private Long customerId;
}
