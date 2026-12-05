// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.entity;

import java.math.BigDecimal;
import java.sql.Types;

import org.hibernate.annotations.JdbcTypeCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Registro de pagamento (ENT-2, tabela {@code payment_record}): valor sem sinal e tipo; C é crédito e qualquer
 * outro valor é débito (BR-2).
 */
@Entity
@Table(name = "payment_record")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PaymentRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Chave de pagamento, até 14 caracteres; dado pessoal, fora do {@code toString} (NFR-3). */
    @ToString.Exclude
    @Column(name = "payment_key", nullable = false, length = 14)
    private String paymentKey;

    @Column(name = "transaction_amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal transactionAmount;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "transaction_type", nullable = false, length = 1)
    private String transactionType;
}
