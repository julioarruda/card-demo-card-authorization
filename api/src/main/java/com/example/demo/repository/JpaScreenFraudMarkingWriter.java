// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.repository;

import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.entity.AuthorizationFraudId;
import com.example.demo.service.ScreenFraudMarkingWriter;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.persistence.PersistenceContext;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptador JPA da porta {@link ScreenFraudMarkingWriter} (PF5, plano D-7; bean {@code jpaScreenFraudMarkingWriter}).
 *
 * <p>Todas as operações são {@code MANDATORY}: rodam na transação de quem chama (a unidade de trabalho de PF5) e
 * falham se não houver uma. Nenhuma engole exceção: qualquer falha sobe e desfaz a transação inteira.
 *
 * <ul>
 *   <li>{@code fraudRecordExists}: {@code find} com {@code PESSIMISTIC_WRITE}.
 *   <li>{@code insertFraudRecord}: {@code persist} + {@code flush}, nunca {@code merge} (que gravaria o registro
 *       inteiro sobre um existente, BR-13).
 *   <li>{@code updateFraudIndicator}: o {@link AuthorizationFraudRepository#updateFraudIndicator} existente; uma
 *       linha, senão falha.
 *   <li>{@code updateDetailFraudStatus}: {@code UPDATE} só de {@code auth_fraud} e {@code fraud_report_date} do
 *       Detalhe pelo {@code id}, com {@code flush}; uma linha, senão falha.
 * </ul>
 */
@Component("jpaScreenFraudMarkingWriter")
public class JpaScreenFraudMarkingWriter implements ScreenFraudMarkingWriter {

    private final AuthorizationFraudRepository repository;

    @PersistenceContext
    private EntityManager entityManager;

    public JpaScreenFraudMarkingWriter(AuthorizationFraudRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean fraudRecordExists(String cardNumber, LocalDateTime authTimestamp) {
        AuthorizationFraud found = entityManager.find(AuthorizationFraud.class,
                new AuthorizationFraudId(cardNumber, authTimestamp), LockModeType.PESSIMISTIC_WRITE);
        return found != null;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void insertFraudRecord(AuthorizationFraud record) {
        Objects.requireNonNull(record, "record");
        entityManager.persist(record);
        entityManager.flush();
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateFraudIndicator(String cardNumber, LocalDateTime authTimestamp, String authFraud,
            LocalDate fraudReportDate) {
        int rows = repository.updateFraudIndicator(cardNumber, authTimestamp, authFraud, fraudReportDate);
        if (rows != 1) {
            throw new IllegalStateException(
                    "A atualização do Registro de fraude afetou " + rows + " linhas; esperada 1");
        }
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void updateDetailFraudStatus(Long detailId, String authFraud, LocalDate fraudReportDate) {
        int rows = entityManager.createQuery(
                "UPDATE PendingAuthorizationDetail d SET d.authFraud = :authFraud,"
                        + " d.fraudReportDate = :fraudReportDate WHERE d.id = :id")
                .setParameter("authFraud", authFraud)
                .setParameter("fraudReportDate", fraudReportDate)
                .setParameter("id", detailId)
                .executeUpdate();
        entityManager.flush();
        if (rows != 1) {
            throw new IllegalStateException("A gravação do status de fraude do Detalhe afetou " + rows
                    + " linhas; esperada 1");
        }
    }
}
