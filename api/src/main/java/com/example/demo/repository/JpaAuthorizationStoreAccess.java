// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.repository;

import com.example.demo.enums.StoreAccessObtainResult;
import com.example.demo.service.AuthorizationStoreAccess;
import com.example.demo.service.StoreAccessException;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import java.sql.SQLException;
import org.hibernate.Session;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.orm.jpa.EntityManagerHolder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Acesso ao banco de autorizações como sessão de persistência (JPA) do ciclo (D-7).
 *
 * <p>"Obter" cria o {@link EntityManager}, valida a conexão e o vincula à thread (chave: a
 * {@link EntityManagerFactory}, como faz o {@code JpaTransactionManager}), de modo que todas as unidades do ciclo
 * o usam. "Encerrar" desvincula e fecha. Nenhum estado fica no componente: o vínculo é da thread, então ciclos
 * simultâneos em threads diferentes têm cada um a sua sessão.
 */
@Component
public class JpaAuthorizationStoreAccess implements AuthorizationStoreAccess {

    private static final Logger LOG = LoggerFactory.getLogger(JpaAuthorizationStoreAccess.class);

    /** Código de retorno 1 quando a falha não traz SQLState. */
    static final String JPA_CODE = "JPA";

    /** Tempo, em segundos, que a validação da conexão espera pela resposta do banco. */
    private static final int CONNECTION_VALIDATION_TIMEOUT_SECONDS = 5;

    private final EntityManagerFactory entityManagerFactory;

    public JpaAuthorizationStoreAccess(EntityManagerFactory entityManagerFactory) {
        this.entityManagerFactory = entityManagerFactory;
    }

    @Override
    public StoreAccessObtainResult obtain() {
        if (TransactionSynchronizationManager.hasResource(entityManagerFactory)) {
            return StoreAccessObtainResult.ALREADY_OBTAINED;
        }
        EntityManager entityManager = null;
        try {
            entityManager = entityManagerFactory.createEntityManager();
            validateConnection(entityManager);
            TransactionSynchronizationManager.bindResource(entityManagerFactory, new EntityManagerHolder(entityManager));
            return StoreAccessObtainResult.OBTAINED;
        } catch (RuntimeException e) {
            // Nunca deixa a sessão vinculada nem aberta depois de uma falha.
            TransactionSynchronizationManager.unbindResourceIfPossible(entityManagerFactory);
            closeQuietly(entityManager);
            throw toStoreAccessException("Falha ao obter o acesso ao banco de autorizações", e);
        }
    }

    @Override
    public void terminate() {
        EntityManagerHolder holder =
                (EntityManagerHolder) TransactionSynchronizationManager.unbindResourceIfPossible(entityManagerFactory);
        if (holder == null) {
            return;
        }
        // Já desvinculada: mesmo que o fechamento falhe, a thread não fica com a sessão.
        try {
            EntityManager entityManager = holder.getEntityManager();
            if (entityManager != null && entityManager.isOpen()) {
                entityManager.close();
            }
        } catch (RuntimeException e) {
            throw toStoreAccessException("Falha ao encerrar o acesso ao banco de autorizações", e);
        }
    }

    @Override
    public void resetBetweenUnits() {
        EntityManagerHolder holder =
                (EntityManagerHolder) TransactionSynchronizationManager.getResource(entityManagerFactory);
        if (holder == null) {
            return;
        }
        try {
            EntityManager entityManager = holder.getEntityManager();
            if (entityManager != null && entityManager.isOpen()) {
                entityManager.clear();
            }
        } catch (RuntimeException e) {
            throw toStoreAccessException("Falha ao limpar a sessão do banco de autorizações", e);
        }
    }

    private void validateConnection(EntityManager entityManager) {
        Boolean valid = entityManager.unwrap(Session.class)
                .doReturningWork(connection -> connection.isValid(CONNECTION_VALIDATION_TIMEOUT_SECONDS));
        if (!Boolean.TRUE.equals(valid)) {
            throw new IllegalStateException("A conexão com o banco de autorizações não é válida");
        }
    }

    private void closeQuietly(EntityManager entityManager) {
        if (entityManager == null) {
            return;
        }
        try {
            if (entityManager.isOpen()) {
                entityManager.close();
            }
        } catch (RuntimeException e) {
            LOG.warn("Falha ao fechar a sessão depois de erro ao obter o acesso: {}", e.getClass().getName());
        }
    }

    /**
     * Monta a falha com os dois códigos: SQLState e código do fornecedor da primeira {@link SQLException} da cadeia
     * de causas; sem SQLException, {@code JPA} e o nome da classe da exceção.
     */
    private StoreAccessException toStoreAccessException(String message, RuntimeException failure) {
        SQLException sqlException = findSqlException(failure);
        if (sqlException != null) {
            String sqlState = sqlException.getSQLState();
            String code1 = (sqlState == null || sqlState.isBlank()) ? JPA_CODE : sqlState;
            return new StoreAccessException(message, code1, String.valueOf(sqlException.getErrorCode()), failure);
        }
        return new StoreAccessException(message, JPA_CODE, failure.getClass().getName(), failure);
    }

    private SQLException findSqlException(Throwable failure) {
        Throwable current = failure;
        // O limite evita laço em cadeias de causas circulares.
        for (int depth = 0; current != null && depth < 20; depth++) {
            if (current instanceof SQLException sqlException) {
                return sqlException;
            }
            current = current.getCause() == current ? null : current.getCause();
        }
        return null;
    }
}
