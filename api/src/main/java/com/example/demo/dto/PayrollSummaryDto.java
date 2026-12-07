// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/** Resumo de folha (ENT-3, tabela {@code payroll_summary}) montado pela totalização de folha (plano, D-3). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayrollSummaryDto {

    /** PAYMENTKEY de até 14 caracteres, exatamente como veio; dado pessoal, fora do {@code toString} (NFR-3). */
    @ToString.Exclude
    private String paymentKey;

    /** ID do funcionário: os 8 primeiros caracteres da chave; dado pessoal, fora do {@code toString} (NFR-3). */
    @ToString.Exclude
    private String employeeId;

    /** Período de pagamento: os 6 últimos caracteres da chave (BR-2). */
    private String payPeriod;

    /** Pagamento bruto (BR-3). */
    private BigDecimal grossPay;

    /** Impostos retidos (BR-4). */
    private BigDecimal taxesWithheld;

    /** Deduções (BR-5). */
    private BigDecimal deductions;

    /** Pagamento líquido: bruto − impostos − deduções (BR-5). */
    private BigDecimal netPay;

    /** Horas trabalhadas, limitadas a 999.99 (BR-6). */
    private BigDecimal hoursWorked;
}
