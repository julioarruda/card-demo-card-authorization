// Feature: 013-totalizacao-de-folha-de-pagamento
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
 * Resumo da folha por chave de pagamento (ENT-3, tabela {@code payroll_summary}): ID do funcionário, período, bruto,
 * impostos, deduções, líquido e horas trabalhadas, um por chave.
 */
@Entity
@Table(name = "payroll_summary")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayrollSummary {

    /** Chave de pagamento, até 14 caracteres; dado pessoal, fora do {@code toString}. */
    @Id
    @ToString.Exclude
    @Column(name = "payment_key", nullable = false, length = 14)
    private String paymentKey;

    /** ID do funcionário, 8 caracteres; dado pessoal, fora do {@code toString}. */
    @ToString.Exclude
    @Column(name = "employee_id", nullable = false, length = 8)
    private String employeeId;

    @Column(name = "pay_period", nullable = false, length = 6)
    private String payPeriod;

    @Column(name = "gross_pay", nullable = false, precision = 31, scale = 2)
    private BigDecimal grossPay;

    @Column(name = "taxes_withheld", nullable = false, precision = 31, scale = 2)
    private BigDecimal taxesWithheld;

    @Column(name = "deductions", nullable = false, precision = 31, scale = 2)
    private BigDecimal deductions;

    @Column(name = "net_pay", nullable = false, precision = 31, scale = 2)
    private BigDecimal netPay;

    @Column(name = "hours_worked", nullable = false, precision = 13, scale = 2)
    private BigDecimal hoursWorked;
}
