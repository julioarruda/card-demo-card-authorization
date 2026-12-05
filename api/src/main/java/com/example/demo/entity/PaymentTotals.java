// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.entity;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Totais por chave de pagamento (ENT-1, tabela {@code payment_totals}): contagem, créditos, débitos e líquido,
 * um por chave.
 */
@Entity
@Table(name = "payment_totals")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PaymentTotals {

    /** Chave de pagamento, até 14 caracteres; dado pessoal, fora do {@code toString} (NFR-3). */
    @Id
    @ToString.Exclude
    @Column(name = "payment_key", nullable = false, length = 14)
    private String paymentKey;

    @Column(name = "total_count", nullable = false)
    private Long totalCount;

    @Column(name = "credit_amount", nullable = false, precision = 31, scale = 2)
    private BigDecimal creditAmount;

    @Column(name = "debit_amount", nullable = false, precision = 31, scale = 2)
    private BigDecimal debitAmount;

    @Column(name = "net_amount", nullable = false, precision = 31, scale = 2)
    private BigDecimal netAmount;
}
