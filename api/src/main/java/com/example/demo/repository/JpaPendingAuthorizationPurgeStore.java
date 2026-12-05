// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.repository;

import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.entity.PurgeCheckpoint;
import com.example.demo.enums.PurgeStoreStatus;
import com.example.demo.service.PendingAuthorizationPurgeStore;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import jakarta.persistence.TypedQuery;
import java.sql.SQLException;
import java.sql.SQLNonTransientConnectionException;
import java.sql.SQLTransientConnectionException;
import java.time.LocalDateTime;
import java.util.List;
import org.hibernate.exception.JDBCConnectionException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.stereotype.Component;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/**
 * Adaptador JPA da porta {@link PendingAuthorizationPurgeStore} (plano, D-6 e D-7), com a transação de trabalho
 * controlada à mão pelo {@link PlatformTransactionManager}.
 *
 * <p>{@link #start()} abre a transação de trabalho e lê a conta de retomada da linha de {@code purge_checkpoint};
 * {@link #writeCheckpoint} troca a linha, confirma, limpa a sessão e abre a transação seguinte; {@link #finish()}
 * apaga a linha e confirma; {@link #abort()} desfaz a transação aberta e nunca lança. A transação aberta fica
 * vinculada à thread da execução, como a sessão do Spring, e a regra do purge grava nela.
 *
 * <p>Resumos são lidos um por vez em ordem crescente de {@code account_id}; detalhes, um por vez em ordem crescente
 * de {@code id}. Falha do banco vira {@code UNAVAILABLE} (conexão ou abertura da transação) ou {@code FAILED}; o
 * código do resultado é o nome do status, seguido do SQLState quando há um, e nunca a mensagem da exceção.
 */
@Component
public class JpaPendingAuthorizationPurgeStore implements PendingAuthorizationPurgeStore {

    private static final Logger LOG = LoggerFactory.getLogger(JpaPendingAuthorizationPurgeStore.class);

    /** Limite da busca na cadeia de causas, contra cadeias circulares. */
    private static final int MAX_CAUSE_DEPTH = 20;

    /** Classe de SQLState das falhas de conexão. */
    private static final String CONNECTION_SQL_STATE_CLASS = "08";

    private static final String FIRST_SUMMARY = "select s from PendingAuthorizationSummary s order by s.accountId";
    private static final String NEXT_SUMMARY = "select s from PendingAuthorizationSummary s"
            + " where s.accountId > :after order by s.accountId";
    private static final String FIRST_DETAIL = "select d from PendingAuthorizationDetail d"
            + " where d.accountId = :accountId order by d.id";
    private static final String NEXT_DETAIL = "select d from PendingAuthorizationDetail d"
            + " where d.accountId = :accountId and d.id > :after order by d.id";

    private final PlatformTransactionManager transactionManager;
    private final PurgeCheckpointRepository checkpointRepository;
    private final DefaultTransactionDefinition workDefinition = new DefaultTransactionDefinition();

    /** A transação de trabalho aberta pela execução desta thread; vazia sem transação aberta. */
    private final ThreadLocal<TransactionStatus> workTransaction = new ThreadLocal<>();

    @PersistenceContext
    private EntityManager entityManager;

    public JpaPendingAuthorizationPurgeStore(PlatformTransactionManager transactionManager,
            PurgeCheckpointRepository checkpointRepository) {
        this.transactionManager = transactionManager;
        this.checkpointRepository = checkpointRepository;
    }

    @Override
    public PurgeStoreResultDto<Long> start() {
        PurgeStoreResultDto<Long> notOpened = beginWork();
        if (notOpened != null) {
            return notOpened;
        }
        try {
            List<Long> lastAccountIds = checkpointRepository.findLastAccountIds();
            Long resumeAfter = lastAccountIds.isEmpty() ? null : lastAccountIds.get(0);
            return result(PurgeStoreStatus.SUCCESS, resumeAfter);
        } catch (RuntimeException e) {
            // A transação continua aberta: o abort() a desfaz.
            return failure(e);
        }
    }

    @Override
    public PurgeStoreResultDto<PendingAuthorizationSummary> readNextSummary(Long afterAccountId) {
        try {
            TypedQuery<PendingAuthorizationSummary> query;
            if (afterAccountId == null) {
                query = entityManager.createQuery(FIRST_SUMMARY, PendingAuthorizationSummary.class);
            } else {
                query = entityManager.createQuery(NEXT_SUMMARY, PendingAuthorizationSummary.class)
                        .setParameter("after", afterAccountId);
            }
            List<PendingAuthorizationSummary> found = query.setMaxResults(1).getResultList();
            if (found.isEmpty()) {
                return result(PurgeStoreStatus.END_OF_DATA, null);
            }
            return result(PurgeStoreStatus.RECORD_READ, found.get(0));
        } catch (RuntimeException e) {
            return failure(e);
        }
    }

    @Override
    public PurgeStoreResultDto<PendingAuthorizationDetail> readNextDetail(Long accountId, Long afterDetailId) {
        try {
            TypedQuery<PendingAuthorizationDetail> query;
            if (afterDetailId == null) {
                query = entityManager.createQuery(FIRST_DETAIL, PendingAuthorizationDetail.class);
            } else {
                query = entityManager.createQuery(NEXT_DETAIL, PendingAuthorizationDetail.class)
                        .setParameter("after", afterDetailId);
            }
            List<PendingAuthorizationDetail> found =
                    query.setParameter("accountId", accountId).setMaxResults(1).getResultList();
            if (found.isEmpty()) {
                return result(PurgeStoreStatus.NO_MORE_DETAILS, null);
            }
            return result(PurgeStoreStatus.RECORD_READ, found.get(0));
        } catch (RuntimeException e) {
            return failure(e);
        }
    }

    @Override
    public PurgeStoreResultDto<Void> writeCheckpoint(String checkpointId, Long lastAccountId,
            LocalDateTime writtenAt) {
        TransactionStatus status = workTransaction.get();
        if (status == null || status.isCompleted()) {
            return result(PurgeStoreStatus.FAILED, null);
        }
        try {
            checkpointRepository.deleteAllRows();
            entityManager.persist(new PurgeCheckpoint(checkpointId, lastAccountId, writtenAt));
            entityManager.flush();
        } catch (RuntimeException e) {
            // A transação continua aberta: o abort() a desfaz.
            return failure(e);
        }
        PurgeStoreResultDto<Void> notCommitted = commitWork(status);
        if (notCommitted != null) {
            return notCommitted;
        }
        try {
            entityManager.clear();
        } catch (RuntimeException e) {
            return failure(e);
        }
        PurgeStoreResultDto<Void> notOpened = beginWork();
        if (notOpened != null) {
            return notOpened;
        }
        return result(PurgeStoreStatus.SUCCESS, null);
    }

    @Override
    public PurgeStoreResultDto<Void> finish() {
        TransactionStatus status = workTransaction.get();
        if (status == null || status.isCompleted()) {
            return result(PurgeStoreStatus.FAILED, null);
        }
        try {
            checkpointRepository.deleteAllRows();
            entityManager.flush();
        } catch (RuntimeException e) {
            // A transação continua aberta: o abort() a desfaz.
            return failure(e);
        }
        PurgeStoreResultDto<Void> notCommitted = commitWork(status);
        if (notCommitted != null) {
            return notCommitted;
        }
        return result(PurgeStoreStatus.SUCCESS, null);
    }

    @Override
    public void abort() {
        TransactionStatus status = workTransaction.get();
        workTransaction.remove();
        if (status == null || status.isCompleted()) {
            return;
        }
        try {
            transactionManager.rollback(status);
        } catch (RuntimeException e) {
            // Nunca lança; só a classe da exceção vai para o log, nunca a mensagem.
            LOG.warn("Falha ao desfazer a transação de trabalho do purge: {}", e.getClass().getName());
        }
    }

    /** Abre a transação de trabalho; {@code null} se abriu, senão o resultado {@code UNAVAILABLE}. */
    private <T> PurgeStoreResultDto<T> beginWork() {
        try {
            workTransaction.set(transactionManager.getTransaction(workDefinition));
            return null;
        } catch (RuntimeException e) {
            workTransaction.remove();
            return result(PurgeStoreStatus.UNAVAILABLE, sqlState(e), null);
        }
    }

    /** Confirma a transação de trabalho; {@code null} se confirmou, senão o resultado da falha. */
    private <T> PurgeStoreResultDto<T> commitWork(TransactionStatus status) {
        // Depois do commit, com ou sem falha, a transação está encerrada: o abort() não tem o que desfazer.
        workTransaction.remove();
        try {
            transactionManager.commit(status);
            return null;
        } catch (RuntimeException e) {
            return failure(e);
        }
    }

    private <T> PurgeStoreResultDto<T> failure(RuntimeException failure) {
        PurgeStoreStatus status =
                isConnectionFailure(failure) ? PurgeStoreStatus.UNAVAILABLE : PurgeStoreStatus.FAILED;
        return result(status, sqlState(failure), null);
    }

    private static <T> PurgeStoreResultDto<T> result(PurgeStoreStatus status, T record) {
        return result(status, null, record);
    }

    /** Código do resultado: o nome do status, seguido do SQLState quando há um. */
    private static <T> PurgeStoreResultDto<T> result(PurgeStoreStatus status, String sqlState, T record) {
        String resultCode = sqlState == null ? status.name() : status.name() + " " + sqlState;
        return new PurgeStoreResultDto<>(status, resultCode, record);
    }

    /** O SQLState da primeira {@link SQLException} da cadeia de causas que tem um; {@code null} sem nenhum. */
    private static String sqlState(Throwable failure) {
        Throwable current = failure;
        for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (current instanceof SQLException sqlException) {
                String state = sqlException.getSQLState();
                if (state != null && !state.isBlank()) {
                    return state;
                }
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return null;
    }

    /** Falha de conexão ou de abertura de transação em qualquer nível da cadeia de causas. */
    private static boolean isConnectionFailure(Throwable failure) {
        Throwable current = failure;
        for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (current instanceof CannotCreateTransactionException
                    || current instanceof DataAccessResourceFailureException
                    || current instanceof JDBCConnectionException
                    || current instanceof SQLTransientConnectionException
                    || current instanceof SQLNonTransientConnectionException) {
                return true;
            }
            if (current instanceof SQLException sqlException && sqlException.getSQLState() != null
                    && sqlException.getSQLState().startsWith(CONNECTION_SQL_STATE_CLASS)) {
                return true;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return false;
    }
}
