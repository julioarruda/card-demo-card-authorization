// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.entity;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Chave composta do Lançamento de entrada (ENT-2), para {@code @IdClass}: o registro de entrada e a posição do
 * lançamento nele. Igualdade e hash pelos dois campos.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayrollInputEntryId implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long inputRecordId;

    private Integer position;
}
