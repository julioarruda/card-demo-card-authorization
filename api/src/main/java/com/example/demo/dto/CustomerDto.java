// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Cliente (API-1 {@code Customer} da 001).
 *
 * <p>Feature 007-consulta-de-conta-e-resumo-de-autorizacoes (API-2 {@code Customer}, D-6): ganha o nome, as duas
 * linhas do endereço e o telefone, dados pessoais exibidos só na consulta de conta e resumo e nunca registrados em
 * log (NFR-3). O construtor {@link #CustomerDto(Long)} é mantido para o código da 001.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CustomerDto {

    private Long customerId;

    /** Nome do cliente (ENT-3.nome). */
    private String name;

    /** Endereço, linha 1 (ENT-3). */
    private String addressLine1;

    /** Endereço, linha 2 (ENT-3). */
    private String addressLine2;

    /** Telefone, como recebido da Account &amp; Card Master Data (ENT-3). */
    private String phone;

    /** Cliente só com o ID (uso da 001, que não lê nome, endereço nem telefone). */
    public CustomerDto(Long customerId) {
        this.customerId = customerId;
    }
}
