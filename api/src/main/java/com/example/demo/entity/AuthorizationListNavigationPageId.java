// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.entity;

import java.io.Serializable;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Chave composta da chave de página do estado de navegação (ENT-3), para {@code @IdClass}: o usuário e o número da
 * página. Igualdade e hash pelos dois campos.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationListNavigationPageId implements Serializable {

    private static final long serialVersionUID = 1L;

    private String userId;

    private Integer pageNumber;
}
