// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.authorization.support;

import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.service.AuthorizationFraudStore;
import com.example.demo.service.FraudRecordWriteException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Substituto roteirizável da porta {@link AuthorizationFraudStore} (gravação do Registro de fraude) para os testes de
 * aceitação da feature 005-marcacao-e-remocao-de-fraude-em-autorizacao (plano, D-15).
 *
 * <p>Sem roteiro, delega ao adaptador real ({@code JpaAuthorizationFraudStore}), para a gravação usar o banco de
 * verdade, inclusive a chave duplicada (SQLState 23505) quando o registro já existe. Com roteiro:
 * <ul>
 *   <li>{@link #failNextInsert(Integer, String)}: a próxima inserção falha por motivo técnico, com o código numérico
 *       e o estado dados (por exemplo -911 e "40001"; código {@code null} = o armazenamento não informa código), sem
 *       chegar ao banco (AC-9);
 *   <li>{@link #failNextUpdate(Integer, String)}: a próxima atualização falha da mesma forma, sem alterar nada
 *       (AC-10);
 *   <li>{@link #runBeforeNextInsert(Runnable)}: executa uma ação logo antes da próxima inserção, por exemplo outro
 *       pedido inteiro para a mesma chave, simulando a corrida de dois pedidos simultâneos (AC-17).
 * </ul>
 * Conta todas as chamadas de inserção e de atualização, inclusive as que falham, para os testes verificarem que nada
 * é tentado de novo. Os roteiros valem uma vez e são limpos por {@link #reset()}.
 */
public class ScriptedFraudMarkingStore implements AuthorizationFraudStore {

    private final AuthorizationFraudStore delegate;

    private final AtomicInteger insertCalls = new AtomicInteger();
    private final AtomicInteger updateCalls = new AtomicInteger();
    private final AtomicReference<ScriptedFailure> nextInsertFailure = new AtomicReference<>();
    private final AtomicReference<ScriptedFailure> nextUpdateFailure = new AtomicReference<>();
    private final AtomicReference<Runnable> beforeNextInsert = new AtomicReference<>();

    public ScriptedFraudMarkingStore(AuthorizationFraudStore delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public void insert(AuthorizationFraud record) {
        insertCalls.incrementAndGet();
        // A ação é retirada antes de rodar: se ela mesma inserir (outro pedido), não dispara de novo.
        Runnable action = beforeNextInsert.getAndSet(null);
        if (action != null) {
            action.run();
        }
        ScriptedFailure failure = nextInsertFailure.getAndSet(null);
        if (failure != null) {
            throw failure.toException("Falha técnica roteirizada na inserção do Registro de fraude");
        }
        delegate.insert(record);
    }

    @Override
    public void updateFraudIndicator(String cardNumber, LocalDateTime authTimestamp, String authFraud,
            LocalDate fraudReportDate) {
        updateCalls.incrementAndGet();
        ScriptedFailure failure = nextUpdateFailure.getAndSet(null);
        if (failure != null) {
            throw failure.toException("Falha técnica roteirizada na atualização do Registro de fraude");
        }
        delegate.updateFraudIndicator(cardNumber, authTimestamp, authFraud, fraudReportDate);
    }

    // --------------------------------------------------------------- roteiro

    /**
     * A próxima inserção falha por motivo técnico, diferente de chave duplicada, sem gravar nada.
     *
     * @param databaseCode código numérico do erro informado pelo armazenamento; {@code null} quando ele não informa
     *                     código
     * @param sqlState     estado do erro, de 5 caracteres (por exemplo "40001")
     */
    public void failNextInsert(Integer databaseCode, String sqlState) {
        nextInsertFailure.set(new ScriptedFailure(databaseCode, sqlState));
    }

    /**
     * A próxima atualização falha por motivo técnico, sem alterar nada.
     *
     * @param databaseCode código numérico do erro informado pelo armazenamento; {@code null} quando ele não informa
     *                     código
     * @param sqlState     estado do erro, de 5 caracteres (por exemplo "40001")
     */
    public void failNextUpdate(Integer databaseCode, String sqlState) {
        nextUpdateFailure.set(new ScriptedFailure(databaseCode, sqlState));
    }

    /** Executa a ação dada logo antes da próxima inserção (uma vez), antes de gravar ou falhar. */
    public void runBeforeNextInsert(Runnable action) {
        beforeNextInsert.set(Objects.requireNonNull(action, "action"));
    }

    /** Quantas inserções foram pedidas à porta desde o último {@link #reset()}, inclusive as que falharam. */
    public int insertCalls() {
        return insertCalls.get();
    }

    /** Quantas atualizações foram pedidas à porta desde o último {@link #reset()}, inclusive as que falharam. */
    public int updateCalls() {
        return updateCalls.get();
    }

    /** Limpa os roteiros pendentes e zera as contagens; chamado antes de cada teste. */
    public void reset() {
        nextInsertFailure.set(null);
        nextUpdateFailure.set(null);
        beforeNextInsert.set(null);
        insertCalls.set(0);
        updateCalls.set(0);
    }

    /** Falha roteirizada: o código numérico do armazenamento (ou nenhum) e o estado. */
    private record ScriptedFailure(Integer databaseCode, String sqlState) {

        FraudRecordWriteException toException(String message) {
            String code = databaseCode == null ? null : String.valueOf(databaseCode);
            return new FraudRecordWriteException(message, sqlState, code, false);
        }
    }
}
