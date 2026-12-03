// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Resumo das autorizações pendentes de uma conta (ENT-3): chave {@code account_id}, limites, saldos e totais de
 * aprovadas e recusadas. Valores monetários em {@link BigDecimal} com escala 2 (D-3).
 */
@Entity
@Table(name = "pending_authorization_summary")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PendingAuthorizationSummary {

    @Id
    @Column(name = "account_id", nullable = false)
    private Long accountId;

    @Column(name = "customer_id", nullable = false)
    private Long customerId;

    @Column(name = "credit_limit", nullable = false, precision = 12, scale = 2)
    private BigDecimal creditLimit;

    @Column(name = "cash_limit", nullable = false, precision = 12, scale = 2)
    private BigDecimal cashLimit;

    @Column(name = "credit_balance", nullable = false, precision = 15, scale = 2)
    private BigDecimal creditBalance;

    @Column(name = "cash_balance", nullable = false, precision = 15, scale = 2)
    private BigDecimal cashBalance;

    @Column(name = "approved_auth_count", nullable = false)
    private int approvedAuthCount;

    @Column(name = "approved_auth_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal approvedAuthAmount;

    @Column(name = "declined_auth_count", nullable = false)
    private int declinedAuthCount;

    @Column(name = "declined_auth_amount", nullable = false, precision = 15, scale = 2)
    private BigDecimal declinedAuthAmount;
}
