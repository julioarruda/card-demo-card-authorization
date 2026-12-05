// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.repository;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.entity.PendingAuthorizationSummary;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Map;
import java.util.Optional;
import org.hibernate.Session;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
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

    /** O próximo resumo do purge (011, D-5): o de menor conta maior que a dada. Sem bloqueio. */
    Optional<PendingAuthorizationSummary> findFirstByAccountIdGreaterThanOrderByAccountIdAsc(Long accountId);

    /**
     * Subtrai os totais no resumo da conta (011, D-5), num {@code UPDATE} relativo que só toca as quatro colunas de
     * totais. Devolve o número de linhas afetadas.
     */
    @Modifying
    @Query("update PendingAuthorizationSummary s set s.approvedAuthCount = s.approvedAuthCount - :approvedCount,"
            + " s.approvedAuthAmount = s.approvedAuthAmount - :approvedAmount,"
            + " s.declinedAuthCount = s.declinedAuthCount - :declinedCount,"
            + " s.declinedAuthAmount = s.declinedAuthAmount - :declinedAmount where s.accountId = :accountId")
    int subtractTotals(@Param("accountId") Long accountId, @Param("approvedCount") int approvedCount,
            @Param("approvedAmount") BigDecimal approvedAmount, @Param("declinedCount") int declinedCount,
            @Param("declinedAmount") BigDecimal declinedAmount);

    /** Exclui o resumo da conta (011, D-5). Devolve o número de linhas afetadas. */
    @Modifying
    @Query("delete from PendingAuthorizationSummary s where s.accountId = :accountId")
    int deleteSummary(@Param("accountId") Long accountId);
}

/**
 * Implementação de {@link PendingAuthorizationSummaryRepository#findByAccountIdForUpdate(Long)}. Fica a cargo do
 * Spring Data (sufixo {@code Impl}) porque a espera vem de {@link AuthorizationProperties} e um {@code @QueryHint}
 * só aceita constante.
 *
 * <p>A dica {@code jakarta.persistence.lock.timeout} é mantida, mas nem o H2 (testes) nem o PostgreSQL a honram em
 * ms: no PostgreSQL a espera é fixada na própria transação com {@code lock_timeout} local; no H2, com
 * {@code SET LOCK_TIMEOUT} na conexão da transação, restaurado ao fim da leitura (D-7).
 */
class PendingAuthorizationSummaryRepositoryImpl {

    private static final String LOCK_TIMEOUT_HINT = "jakarta.persistence.lock.timeout";
    private static final long H2_DEFAULT_LOCK_TIMEOUT_MS = 2000;

    @PersistenceContext
    private EntityManager entityManager;

    private final AuthorizationProperties properties;

    PendingAuthorizationSummaryRepositoryImpl(AuthorizationProperties properties) {
        this.properties = properties;
    }

    public Optional<PendingAuthorizationSummary> findByAccountIdForUpdate(Long accountId) {
        long waitMs = properties.getLockWaitMs();
        String product = databaseProduct();
        if ("PostgreSQL".equalsIgnoreCase(product)) {
            // Equivale a SET LOCAL lock_timeout, mas aceita parâmetro; vale só até o fim da transação.
            entityManager.createNativeQuery("SELECT set_config('lock_timeout', :ms, true)")
                    .setParameter("ms", Long.toString(waitMs)).getSingleResult();
            return find(accountId, waitMs);
        }
        if ("H2".equalsIgnoreCase(product)) {
            // No H2 a dica é ignorada e vale o LOCK_TIMEOUT da sessão (2 000 ms por padrão): fixa-o na conexão da
            // transação durante a leitura e devolve o valor anterior, pois a conexão volta ao pool.
            long previousMs = h2LockTimeout();
            setH2LockTimeout(waitMs);
            try {
                return find(accountId, waitMs);
            } finally {
                setH2LockTimeout(previousMs);
            }
        }
        return find(accountId, waitMs);
    }

    private Optional<PendingAuthorizationSummary> find(Long accountId, long waitMs) {
        PendingAuthorizationSummary summary = entityManager.find(PendingAuthorizationSummary.class, accountId,
                LockModeType.PESSIMISTIC_WRITE, Map.of(LOCK_TIMEOUT_HINT, (int) waitMs));
        return Optional.ofNullable(summary);
    }

    private String databaseProduct() {
        return entityManager.unwrap(Session.class)
                .doReturningWork(connection -> connection.getMetaData().getDatabaseProductName());
    }

    /** Lê o LOCK_TIMEOUT corrente da sessão H2 (ms); na falta da leitura, o padrão do H2. */
    private long h2LockTimeout() {
        return entityManager.unwrap(Session.class).doReturningWork(connection -> {
            try (Statement statement = connection.createStatement();
                    ResultSet rs = statement.executeQuery("CALL LOCK_TIMEOUT()")) {
                return rs.next() ? rs.getLong(1) : H2_DEFAULT_LOCK_TIMEOUT_MS;
            } catch (SQLException e) {
                return H2_DEFAULT_LOCK_TIMEOUT_MS;
            }
        });
    }

    private void setH2LockTimeout(long ms) {
        entityManager.unwrap(Session.class).doWork(connection -> {
            try (Statement statement = connection.createStatement()) {
                statement.execute("SET LOCK_TIMEOUT " + ms);
            }
        });
    }
}
