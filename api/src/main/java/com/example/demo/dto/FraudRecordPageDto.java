// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.dto;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Uma página da consulta dos Registros de fraude ({@code FraudRecordPage} de API-1): {@code {"records": [...]}}, com
 * de 0 a 5 registros do cartão, do timestamp mais recente para o mais antigo. A lista vazia é o fim dos resultados ou
 * um cartão sem registros (BR-11); nunca é nula.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FraudRecordPageDto {

    /** Os registros da página, na ordem do índice {@code pk_authorization_fraud_xauthfrd}. */
    private List<FraudRecordDto> records;
}
