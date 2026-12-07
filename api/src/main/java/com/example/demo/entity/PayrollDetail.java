// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.entity;

import java.math.BigDecimal;
import java.sql.Types;

import org.hibernate.annotations.JdbcTypeCode;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Detalhe da folha (ENT-4, tabela {@code payroll_detail}): uma linha por lançamento, numerada com 3 caracteres
 * dentro da chave de pagamento. Igualdade e hash pela chave.
 */
@Entity
@Table(name = "payroll_detail")
@IdClass(PayrollDetailId.class)
@Getter
@Setter
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class PayrollDetail {

    /** Chave de pagamento, até 14 caracteres; dado pessoal, fora do {@code toString}. */
    @Id
    @EqualsAndHashCode.Include
    @ToString.Exclude
    @Column(name = "payment_key", nullable = false, length = 14)
    private String paymentKey;

    @Id
    @EqualsAndHashCode.Include
    @JdbcTypeCode(Types.CHAR)
    @Column(name = "line_number", nullable = false, length = 3)
    private String lineNumber;

    /** ID do funcionário, 8 caracteres; dado pessoal, fora do {@code toString}. */
    @ToString.Exclude
    @Column(name = "employee_id", nullable = false, length = 8)
    private String employeeId;

    @Column(name = "pay_period", nullable = false, length = 6)
    private String payPeriod;

    @Column(name = "payment_type", nullable = false, length = 50)
    private String paymentType;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(name = "description", length = 50)
    private String description;
}
