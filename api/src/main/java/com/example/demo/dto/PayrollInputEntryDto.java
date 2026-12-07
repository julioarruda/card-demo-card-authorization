// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Projeção do Lançamento de folha (ENT-2, tabela {@code payroll_input_entry}) lida pela totalização de folha (plano,
 * D-4). O construtor de todos os campos é o usado pela consulta JPQL {@code select new}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayrollInputEntryDto {

    /** Ordem do lançamento na entrada ({@code position}); os detalhes seguem a ordem crescente (BR-7). */
    private Integer position;

    /** Tipo de pagamento como veio ({@code payment_type}), sem validação (BR-7, DEC-0211). */
    private String paymentType;

    /** Valor do lançamento ({@code amount}); pode ser zero ou negativo (BR-5). */
    private BigDecimal amount;
}
