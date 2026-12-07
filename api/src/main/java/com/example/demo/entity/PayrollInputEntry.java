// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.entity;

import java.math.BigDecimal;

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
 * Lançamento de entrada da folha (ENT-2, tabela {@code payroll_input_entry}): tipo de pagamento e valor, na
 * posição dada dentro do registro de entrada. Igualdade e hash pela chave.
 */
@Entity
@Table(name = "payroll_input_entry")
@IdClass(PayrollInputEntryId.class)
@Getter
@Setter
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class PayrollInputEntry {

    @Id
    @EqualsAndHashCode.Include
    @Column(name = "input_record_id", nullable = false)
    private Long inputRecordId;

    @Id
    @EqualsAndHashCode.Include
    @Column(name = "position", nullable = false)
    private Integer position;

    @Column(name = "payment_type", nullable = false, length = 50)
    private String paymentType;

    @Column(name = "amount", nullable = false, precision = 12, scale = 2)
    private BigDecimal amount;
}
