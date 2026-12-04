// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.repository;

import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.service.AuthorizationFraudStore;
import com.example.demo.service.FraudRecordWriteException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Adaptador JPA da porta {@link AuthorizationFraudStore} (D-10, D-11).
 *
 * <p>A inserção é {@code persist} + {@code flush} numa transação própria ({@code REQUIRES_NEW}): o {@code flush}
 * faz o {@code INSERT} acontecer dentro da transação, de modo que a violação da chave primária aparece aqui e a
 * transação é desfeita. Nunca usa {@code save}/{@code merge}, que gravaria o registro inteiro sobre um existente
 * (BR-13). Chave duplicada é o SQLState 23505 em qualquer nível da cadeia de causas, inclusive quando outro evento
 * da mesma chave acabou de inserir.
 *
 * <p>A atualização roda em outra transação própria, só de {@code auth_fraud} e {@code fraud_report_date} pela chave
 * exata; nenhuma linha afetada é falha e desfaz a transação. Toda falha sai como {@link FraudRecordWriteException},
 * com o SQLState e o código do banco da {@link SQLException} da cadeia (sem ela, {@code JPA} e a classe da exceção).
 */
@Component
public class JpaAuthorizationFraudStore implements AuthorizationFraudStore {

    /** Segundo código quando a atualização não afeta nenhuma linha (não há {@link SQLException}). */
    static final String NO_ROW_UPDATED_CODE = "0 ROWS UPDATED";

    /** Limite da busca na cadeia de causas, contra cadeias circulares. */
    private static final int MAX_CAUSE_DEPTH = 20;

    private final AuthorizationFraudRepository repository;
    private final TransactionTemplate requiresNewTransaction;

    @PersistenceContext
    private EntityManager entityManager;

    public JpaAuthorizationFraudStore(AuthorizationFraudRepository repository,
            PlatformTransactionManager transactionManager) {
        this.repository = repository;
        this.requiresNewTransaction = new TransactionTemplate(transactionManager);
        this.requiresNewTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Override
    public void insert(AuthorizationFraud record) {
        Objects.requireNonNull(record, "record");
        try {
            requiresNewTransaction.executeWithoutResult(status -> {
                entityManager.persist(record);
                entityManager.flush();
            });
        } catch (RuntimeException e) {
            throw toWriteException("Falha ao inserir o Registro de fraude", e);
        }
    }

    @Override
    public void updateFraudIndicator(String cardNumber, LocalDateTime authTimestamp, String authFraud,
            LocalDate fraudReportDate) {
        try {
            requiresNewTransaction.executeWithoutResult(status -> {
                int rows = repository.updateFraudIndicator(cardNumber, authTimestamp, authFraud, fraudReportDate);
                if (rows != 1) {
                    // Lançada dentro do callback para a transação ser desfeita.
                    throw new FraudRecordWriteException(
                            "A atualização do Registro de fraude afetou " + rows + " linhas; esperada 1",
                            FraudRecordWriteException.NO_SQL_STATE,
                            rows == 0 ? NO_ROW_UPDATED_CODE : rows + " ROWS UPDATED", false);
                }
            });
        } catch (FraudRecordWriteException e) {
            throw e;
        } catch (RuntimeException e) {
            throw toWriteException("Falha ao atualizar o Registro de fraude", e);
        }
    }

    /**
     * Monta a falha: com uma {@link SQLException} de SQLState 23505 em qualquer nível da cadeia, chave duplicada com
     * os códigos dela; senão, os códigos da primeira {@link SQLException} da cadeia; sem nenhuma, {@code JPA} e o
     * nome da classe da exceção.
     */
    private FraudRecordWriteException toWriteException(String message, RuntimeException failure) {
        SQLException first = null;
        Throwable current = failure;
        for (int depth = 0; current != null && depth < MAX_CAUSE_DEPTH; depth++) {
            if (current instanceof SQLException sqlException) {
                if (FraudRecordWriteException.DUPLICATE_KEY_SQL_STATE.equals(sqlException.getSQLState())) {
                    return new FraudRecordWriteException(message, sqlException.getSQLState(),
                            String.valueOf(sqlException.getErrorCode()), true, failure);
                }
                if (first == null) {
                    first = sqlException;
                }
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        if (first != null) {
            String sqlState = first.getSQLState();
            String code1 = (sqlState == null || sqlState.isBlank()) ? FraudRecordWriteException.NO_SQL_STATE : sqlState;
            return new FraudRecordWriteException(message, code1, String.valueOf(first.getErrorCode()), false, failure);
        }
        return new FraudRecordWriteException(message, FraudRecordWriteException.NO_SQL_STATE,
                failure.getClass().getName(), false, failure);
    }
}
