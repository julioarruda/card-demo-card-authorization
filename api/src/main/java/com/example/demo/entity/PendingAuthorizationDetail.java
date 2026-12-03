// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

/**
 * Detalhe de uma autorização pendente (ENT-4), sob o resumo da mesma conta.
 *
 * <p>A conta é só a coluna {@code account_id} (sem associação carregada): um resumo pode ter 100 000 detalhes
 * (AC-33) e nenhuma leitura os traz em lista. A identidade da spec é conta + {@code authorization_date} +
 * {@code authorization_time} (único no banco); {@code authorization_time} é {@code HHMMSSmmm}. Os campos copiados
 * da solicitação (data e hora originais, ID da transação etc.) ficam como texto, como chegaram (D-8). Não há status
 * de registro A/R/H/C (DEC-0088); {@code authFraud} e {@code fraudReportDate} ficam nulos (fora do escopo).
 */
@Entity
@Table(name = "pending_authorization_detail")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PendingAuthorizationDetail {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(name = "authorization_date", nullable = false)
    private LocalDate authorizationDate;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "authorization_time", nullable = false, length = 9)
    private String authorizationTime;

    @Column(name = "original_auth_date", nullable = false, length = 500)
    private String originalAuthDate;

    @Column(name = "original_auth_time", nullable = false, length = 500)
    private String originalAuthTime;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "card_number", nullable = false, length = 16)
    private String cardNumber;

    @Column(name = "transaction_id", nullable = false, length = 500)
    private String transactionId;

    @Column(name = "transaction_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal transactionAmount;

    /** Código de resposta (00 ou 05); ver {@code ResponseCode}. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "auth_response_code", nullable = false, length = 2)
    private String authResponseCode;

    /** Código do motivo; ver {@code ReasonCode}. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "auth_response_reason", nullable = false, length = 4)
    private String authResponseReason;

    @Column(name = "approved_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal approvedAmount;

    /** Status de correspondência, P ou D; ver {@code MatchStatus}. */
    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "match_status", nullable = false, length = 1)
    private String matchStatus;

    /** Limite de crédito usado na decisão, antes da atualização do resumo (AC-17). */
    @Column(name = "credit_limit", nullable = false, precision = 12, scale = 2)
    private BigDecimal creditLimit;

    /** Saldo de crédito usado na decisão, antes da atualização do resumo (AC-17). */
    @Column(name = "credit_balance", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditBalance;

    @Column(name = "auth_type", length = 500)
    private String authType;

    @Column(name = "card_expiry_date", length = 500)
    private String cardExpiryDate;

    @Column(name = "message_type", length = 500)
    private String messageType;

    @Column(name = "message_source", length = 500)
    private String messageSource;

    @Column(name = "processing_code", length = 500)
    private String processingCode;

    @Column(name = "merchant_category_code", length = 500)
    private String merchantCategoryCode;

    @Column(name = "acquirer_country_code", length = 500)
    private String acquirerCountryCode;

    @Column(name = "pos_entry_mode", length = 500)
    private String posEntryMode;

    @Column(name = "merchant_id", length = 500)
    private String merchantId;

    @Column(name = "merchant_name", length = 500)
    private String merchantName;

    @Column(name = "merchant_city", length = 500)
    private String merchantCity;

    @Column(name = "merchant_state", length = 500)
    private String merchantState;

    @Column(name = "merchant_zip", length = 500)
    private String merchantZip;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "auth_fraud", length = 1)
    private String authFraud;

    @Column(name = "fraud_report_date")
    private LocalDate fraudReportDate;
}
