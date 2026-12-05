// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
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
 * Estado de navegação da lista de autorizações pendentes (ENT-3, tabela {@code authorization_list_navigation}):
 * uma linha por usuário, o sujeito do token (D-3).
 *
 * <p>Guarda a conta exibida, a página atual, se há próxima página, a chave de onde a próxima página começa e as
 * chaves das cinco linhas exibidas. As chaves são texto de 17 dígitos ({@code AAAAMMDD} + {@code HHMMSSmmm}); as
 * das linhas vazias são nulas. Não há chave estrangeira para o Resumo (D-3). Igualdade e hash pelo usuário.
 */
@Entity
@Table(name = "authorization_list_navigation")
@Getter
@Setter
@ToString
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationListNavigation {

    /** Usuário, o sujeito do token. */
    @Id
    @EqualsAndHashCode.Include
    @Column(name = "user_id", nullable = false, updatable = false, length = 255)
    private String userId;

    /** Conta exibida, a única em que PF7, PF8 e a seleção operam (BR-8). */
    @Column(name = "account_id", nullable = false)
    private Long accountId;

    /** Página atual, a partir de 1. */
    @Column(name = "page_number", nullable = false)
    private Integer pageNumber;

    @Column(name = "has_next_page", nullable = false)
    private Boolean hasNextPage;

    /** Chave da sexta leitura, de onde a próxima página começa; nula sem próxima página. */
    @JdbcTypeCode(Types.CHAR)
    @Column(name = "next_page_start_key", length = 17)
    private String nextPageStartKey;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "row_key_1", length = 17)
    private String rowKey1;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "row_key_2", length = 17)
    private String rowKey2;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "row_key_3", length = 17)
    private String rowKey3;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "row_key_4", length = 17)
    private String rowKey4;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "row_key_5", length = 17)
    private String rowKey5;
}
