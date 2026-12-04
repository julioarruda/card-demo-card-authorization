// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.entity;

import java.io.Serializable;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

/**
 * Chave composta do Registro de fraude (ENT-1), para {@code @IdClass}: número do cartão e timestamp da autorização
 * em UTC com 6 dígitos de fração (BR-1). Dois timestamps que diferem em um microssegundo são chaves diferentes.
 * Igualdade e hash pelos dois campos.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationFraudId implements Serializable {

    private static final long serialVersionUID = 1L;

    /** Número do cartão; fora do {@code toString} para não aparecer em claro no log (D-13). */
    @ToString.Exclude
    private String cardNumber;

    private LocalDateTime authTimestamp;
}
