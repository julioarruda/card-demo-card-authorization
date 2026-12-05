// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Porta do estado de navegação da lista de autorizações pendentes (ENT-3, D-3): um estado por usuário e a chave da
 * primeira autorização de cada página já exibida.
 *
 * <p>Toda falha de acesso ao armazenamento sobe como exceção, sem ser engolida nem convertida em vazio: o serviço
 * da lista a converte em V005. Cada operação de gravação roda em uma só transação.
 */
public interface AuthorizationListNavigationStore {

    /** Quantidade de linhas exibidas por página, e portanto de chaves de linha no estado. */
    int ROWS_PER_PAGE = 5;

    /**
     * Estado de navegação de um usuário.
     *
     * @param accountId        conta exibida
     * @param pageNumber       página atual, a partir de 1
     * @param hasNextPage      se há próxima página
     * @param nextPageStartKey chave (17 dígitos) de onde a próxima página começa; nula (ou vazia) sem próxima página
     * @param rowKeys          as cinco chaves (17 dígitos) das linhas exibidas, na ordem das linhas 1 a 5; um
     *                         elemento nulo ou vazio é uma linha não preenchida. Aceita de 0 a 5 elementos e é
     *                         completada com nulos até cinco
     */
    record AuthorizationListNavigationState(Long accountId, int pageNumber, boolean hasNextPage,
            String nextPageStartKey, List<String> rowKeys) {

        public AuthorizationListNavigationState {
            Objects.requireNonNull(accountId, "accountId");
            if (pageNumber < 1) {
                throw new IllegalArgumentException("pageNumber deve ser pelo menos 1");
            }
            if (rowKeys != null && rowKeys.size() > ROWS_PER_PAGE) {
                throw new IllegalArgumentException("rowKeys deve ter no máximo " + ROWS_PER_PAGE + " chaves");
            }
            List<String> keys = new ArrayList<>(ROWS_PER_PAGE);
            for (int i = 0; i < ROWS_PER_PAGE; i++) {
                String key = rowKeys != null && i < rowKeys.size() ? rowKeys.get(i) : null;
                keys.add(key == null || key.isBlank() ? null : key);
            }
            rowKeys = Collections.unmodifiableList(keys);
            nextPageStartKey = nextPageStartKey == null || nextPageStartKey.isBlank() ? null : nextPageStartKey;
        }
    }

    /** Estado do usuário, ou vazio quando não há. */
    Optional<AuthorizationListNavigationState> find(String userId);

    /** Chave (17 dígitos) da primeira autorização da página, ou vazio quando a página não foi registrada. */
    Optional<String> findPageFirstKey(String userId, int pageNumber);

    /**
     * Grava o estado (cabeçalho, substituindo o anterior) e a chave da primeira autorização da página exibida,
     * numa só transação.
     */
    void saveDisplayedPage(String userId, AuthorizationListNavigationState state, int pageNumber, String firstKey);

    /** Grava só o estado (cabeçalho, substituindo o anterior), sem mexer nas chaves de página. */
    void saveRows(String userId, AuthorizationListNavigationState state);

    /** Apaga as chaves de página e o cabeçalho do usuário, numa só transação. */
    void discard(String userId);
}
