// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.Table;
import java.sql.Types;
import lombok.AllArgsConstructor;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.JdbcTypeCode;

/**
 * Chave da primeira autorização de cada página já exibida (ENT-3, tabela {@code authorization_list_navigation_page}),
 * sem limite de páginas (D-3, D-4). É o que permite o PF7 reler a página anterior a partir de uma chave fixa.
 *
 * <p>A coluna {@code user_id} tem chave estrangeira para {@code authorization_list_navigation} no banco; aqui é só
 * uma coluna da chave composta, sem associação JPA. Igualdade e hash pela chave.
 */
@Entity
@Table(name = "authorization_list_navigation_page")
@IdClass(AuthorizationListNavigationPageId.class)
@Getter
@Setter
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationListNavigationPage {

    @Id
    @EqualsAndHashCode.Include
    @Column(name = "user_id", nullable = false, updatable = false, length = 255)
    private String userId;

    @Id
    @EqualsAndHashCode.Include
    @Column(name = "page_number", nullable = false, updatable = false)
    private Integer pageNumber;

    /** Chave (17 dígitos) da primeira autorização da página. */
    @JdbcTypeCode(Types.CHAR)
    @Column(name = "first_key", nullable = false, length = 17)
    private String firstKey;
}
