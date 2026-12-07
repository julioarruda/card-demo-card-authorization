// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.entity;

import java.math.BigDecimal;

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
 * Registro de entrada da folha (ENT-1, tabela {@code payroll_input_record}): chave de pagamento e horas normais e
 * extras.
 */
@Entity
@Table(name = "payroll_input_record")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayrollInputRecord {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Chave de pagamento, até 50 caracteres; dado pessoal, fora do {@code toString}. */
    @ToString.Exclude
    @Column(name = "payment_key", nullable = false, length = 50)
    private String paymentKey;

    @Column(name = "regular_hours", nullable = false, precision = 12, scale = 2)
    private BigDecimal regularHours;

    @Column(name = "overtime_hours", nullable = false, precision = 12, scale = 2)
    private BigDecimal overtimeHours;
}
