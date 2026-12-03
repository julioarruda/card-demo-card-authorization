// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.repository;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.entity.PendingAuthorizationSummary;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.util.Map;
import java.util.Optional;
import org.hibernate.Session;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Acesso ao resumo das autorizações pendentes.
 *
 * <p>{@link #findByAccountIdForUpdate(Long)} é a leitura da unidade de trabalho de uma solicitação (D-4): bloqueio
 * pessimista de escrita no resumo da conta, com espera limitada ao valor de {@code authorization.lock-wait-ms}
 * (D-7, padrão 10 000 ms). Passada a espera, a leitura termina com a exceção de bloqueio do Spring (subclasse de
 * {@code PessimisticLockingFailureException}, não "não encontrado"), que a unidade de trabalho trata como a falha
 * técnica I002 (AC-26, AC-30). O método exige uma transação ativa.
 */
@Repository
public interface PendingAuthorizationSummaryRepository extends JpaRepository<PendingAuthorizationSummary, Long> {

    /**
     * Lê o resumo da conta com {@code SELECT ... FOR UPDATE} e espera limitada; vazio se a conta não tem resumo.
     */
    Optional<PendingAuthorizationSummary> findByAccountIdForUpdate(Long accountId);
}

/**
 * Implementação de {@link PendingAuthorizationSummaryRepository#findByAccountIdForUpdate(Long)}. Fica a cargo do
 * Spring Data (sufixo {@code Impl}) porque a espera vem de {@link AuthorizationProperties} e um {@code @QueryHint}
 * só aceita constante.
 *
 * <p>No H2 (testes) a espera segue a dica {@code jakarta.persistence.lock.timeout}; o PostgreSQL ignora essa dica
 * para valores em ms, então ali a espera é fixada na própria transação com {@code lock_timeout} local (D-7).
 */
class PendingAuthorizationSummaryRepositoryImpl {

    private static final String LOCK_TIMEOUT_HINT = "jakarta.persistence.lock.timeout";

    @PersistenceContext
    private EntityManager entityManager;

    private final AuthorizationProperties properties;

    PendingAuthorizationSummaryRepositoryImpl(AuthorizationProperties properties) {
        this.properties = properties;
    }

    public Optional<PendingAuthorizationSummary> findByAccountIdForUpdate(Long accountId) {
        long waitMs = properties.getLockWaitMs();
        if (isPostgreSql()) {
            // Equivale a SET LOCAL lock_timeout, mas aceita parâmetro; vale só até o fim da transação.
            entityManager.createNativeQuery("SELECT set_config('lock_timeout', :ms, true)")
                    .setParameter("ms", Long.toString(waitMs)).getSingleResult();
        }
        PendingAuthorizationSummary summary = entityManager.find(PendingAuthorizationSummary.class, accountId,
                LockModeType.PESSIMISTIC_WRITE, Map.of(LOCK_TIMEOUT_HINT, (int) waitMs));
        return Optional.ofNullable(summary);
    }

    private boolean isPostgreSql() {
        String product = entityManager.unwrap(Session.class)
                .doReturningWork(connection -> connection.getMetaData().getDatabaseProductName());
        return "PostgreSQL".equalsIgnoreCase(product);
    }
}
