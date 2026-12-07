// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Detalhe de folha (ENT-4, tabela {@code payroll_detail}) montado pela totalização de folha (plano, D-3). A chave é a
 * do resumo com o qual o detalhe é gravado.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayrollDetailDto {

    /** Número da linha, de "001" a "999" (BR-7). */
    private String lineNumber;

    /** ID do funcionário, o mesmo do resumo; dado pessoal, fora do {@code toString} (NFR-3). */
    @ToString.Exclude
    private String employeeId;

    /** Período de pagamento, o mesmo do resumo (BR-7). */
    private String payPeriod;

    /** Tipo de pagamento copiado do lançamento (BR-7). */
    private String paymentType;

    /** Valor copiado do lançamento sem alteração (BR-7). */
    private BigDecimal amount;

    /** Descrição da tabela estática de tipos; nula para tipo fora da tabela (BR-7). */
    private String description;
}
