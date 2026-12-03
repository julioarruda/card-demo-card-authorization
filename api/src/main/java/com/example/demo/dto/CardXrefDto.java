// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Referência cruzada cartão-conta (API-1 {@code CardXref}). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CardXrefDto {

    private String cardNumber;

    private Long customerId;

    private Long accountId;
}
