// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.repository;

import com.example.demo.entity.AuthorizationListNavigation;
import com.example.demo.entity.AuthorizationListNavigationPage;
import com.example.demo.entity.AuthorizationListNavigationPageId;
import com.example.demo.service.AuthorizationListNavigationStore;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptador JPA da porta {@link AuthorizationListNavigationStore} (ENT-3, tabelas
 * {@code authorization_list_navigation} e {@code authorization_list_navigation_page}).
 *
 * <p>Cada gravação roda em uma só transação e as leituras em transação {@code readOnly}. Falhas de acesso sobem
 * como exceção, sem captura, pois o serviço da lista as converte em V005. As colunas {@code CHAR(17)} voltam
 * sem espaços nas pontas e o branco vira nulo. {@code discard} apaga as chaves de página antes do cabeçalho, por
 * causa da chave estrangeira.
 */
@Component
public class JpaAuthorizationListNavigationStore implements AuthorizationListNavigationStore {

    private final AuthorizationListNavigationRepository navigationRepository;
    private final AuthorizationListNavigationPageRepository pageRepository;

    public JpaAuthorizationListNavigationStore(AuthorizationListNavigationRepository navigationRepository,
            AuthorizationListNavigationPageRepository pageRepository) {
        this.navigationRepository = navigationRepository;
        this.pageRepository = pageRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AuthorizationListNavigationState> find(String userId) {
        Objects.requireNonNull(userId, "userId");
        return navigationRepository.findById(userId).map(JpaAuthorizationListNavigationStore::toState);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<String> findPageFirstKey(String userId, int pageNumber) {
        Objects.requireNonNull(userId, "userId");
        return pageRepository.findById(new AuthorizationListNavigationPageId(userId, pageNumber))
                .map(AuthorizationListNavigationPage::getFirstKey)
                .map(JpaAuthorizationListNavigationStore::normalize);
    }

    @Override
    @Transactional
    public void saveDisplayedPage(String userId, AuthorizationListNavigationState state, int pageNumber,
            String firstKey) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(firstKey, "firstKey");
        if (pageNumber < 1) {
            throw new IllegalArgumentException("pageNumber deve ser pelo menos 1");
        }
        saveHeader(userId, state);
        pageRepository.saveAndFlush(new AuthorizationListNavigationPage(userId, pageNumber, firstKey));
    }

    @Override
    @Transactional
    public void saveRows(String userId, AuthorizationListNavigationState state) {
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(state, "state");
        saveHeader(userId, state);
    }

    @Override
    @Transactional
    public void discard(String userId) {
        Objects.requireNonNull(userId, "userId");
        // As chaves de página primeiro: a tabela tem chave estrangeira para o cabeçalho.
        pageRepository.deleteByUserId(userId);
        navigationRepository.deleteById(userId);
        navigationRepository.flush();
    }

    private void saveHeader(String userId, AuthorizationListNavigationState state) {
        List<String> keys = state.rowKeys();
        AuthorizationListNavigation header = new AuthorizationListNavigation(userId, state.accountId(),
                state.pageNumber(), state.hasNextPage(), state.nextPageStartKey(),
                keys.get(0), keys.get(1), keys.get(2), keys.get(3), keys.get(4));
        navigationRepository.saveAndFlush(header);
    }

    private static AuthorizationListNavigationState toState(AuthorizationListNavigation header) {
        return new AuthorizationListNavigationState(header.getAccountId(), header.getPageNumber(),
                Boolean.TRUE.equals(header.getHasNextPage()), normalize(header.getNextPageStartKey()),
                Arrays.asList(normalize(header.getRowKey1()), normalize(header.getRowKey2()),
                        normalize(header.getRowKey3()), normalize(header.getRowKey4()),
                        normalize(header.getRowKey5())));
    }

    private static String normalize(String key) {
        if (key == null) {
            return null;
        }
        String trimmed = key.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
