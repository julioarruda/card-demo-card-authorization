// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.entity;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Chave composta do Detalhe da folha (ENT-4), para {@code @IdClass}: chave de pagamento e número da linha.
 * Igualdade e hash pelos dois campos.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PayrollDetailId implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Chave de pagamento; dado pessoal, fora do {@code toString}. */
    @ToString.Exclude
    private String paymentKey;

    private String lineNumber;
}
