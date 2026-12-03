// Feature: 003-decisao-de-autorizacao-e-registro-do-resultado
package com.example.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Registro do cartão na Account &amp; Card Master Data (API-1 {@code Card}, ENT-9); só em memória. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CardDto {

    private String cardNumber;

    /** Indicador de cartão ativo. */
    private boolean active;
}
