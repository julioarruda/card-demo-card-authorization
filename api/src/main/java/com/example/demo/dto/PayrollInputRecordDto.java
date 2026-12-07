// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Projeção do Registro de entrada de folha (ENT-1, tabela {@code payroll_input_record}) lida pela totalização de folha
 * (plano, D-4). O construtor de todos os campos é o usado pela consulta JPQL {@code select new}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayrollInputRecordDto {

    /** Chave técnica do registro ({@code id}); a leitura segue o {@code id} crescente (UC-1, passo 2). */
    private Long id;

    /** PAYMENTKEY como veio ({@code payment_key}); dado pessoal, fora do {@code toString} (NFR-3). */
    @ToString.Exclude
    private String paymentKey;

    /** Horas regulares ({@code regular_hours}). */
    private BigDecimal regularHours;

    /** Horas extras ({@code overtime_hours}). */
    private BigDecimal overtimeHours;
}
