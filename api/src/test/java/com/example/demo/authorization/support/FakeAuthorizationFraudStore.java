// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.authorization.support;

import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.service.AuthorizationFraudStore;
import com.example.demo.service.FraudRecordWriteException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Substituto da porta {@link AuthorizationFraudStore} (gravação do Registro de fraude) para os testes de aceitação
 * da feature 004-registro-de-autorizacao-com-indicadores-de-fraude (D-14).
 *
 * <p>Sem roteiro, delega ao adaptador real ({@code JpaAuthorizationFraudStore}), para a gravação usar o banco de
 * verdade. Com roteiro:
 * <ul>
 *   <li>{@link #failNextInsert()}: a próxima inserção falha por motivo técnico, sem chegar ao banco (AC-7);
 *   <li>{@link #failNextUpdate()}: a próxima atualização falha por motivo técnico, sem chegar ao banco (AC-7);
 *   <li>{@link #insertBeforeNextInsert(AuthorizationFraud)}: logo antes da próxima inserção, grava de verdade outro
 *       registro, simulando o evento concorrente da mesma chave que acabou de inserir; a inserção do evento então
 *       falha por chave duplicada, como no banco (AC-29, NFR-4).
 * </ul>
 * A falha simulada tem SQLState {@link #SIMULATED_SQL_STATE}, diferente de 23505 (chave duplicada), e código do banco
 * {@link #SIMULATED_DATABASE_CODE}. Os roteiros valem uma vez e são limpos por {@link #reset()}.
 */
public class FakeAuthorizationFraudStore implements AuthorizationFraudStore {

    /** SQLState da falha técnica simulada (falha de conexão), diferente de 23505. */
    public static final String SIMULATED_SQL_STATE = "08006";

    /** Código do banco da falha técnica simulada. */
    public static final String SIMULATED_DATABASE_CODE = "90067";

    private final AuthorizationFraudStore delegate;

    private volatile boolean failNextInsert;
    private volatile boolean failNextUpdate;
    private volatile AuthorizationFraud competingRecord;

    public FakeAuthorizationFraudStore(AuthorizationFraudStore delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public void insert(AuthorizationFraud record) {
        AuthorizationFraud competing = competingRecord;
        competingRecord = null;
        if (competing != null) {
            // O evento concorrente da mesma chave grava primeiro; a inserção abaixo bate na chave duplicada.
            delegate.insert(competing);
        }
        if (failNextInsert) {
            failNextInsert = false;
            throw simulatedFailure("Falha técnica simulada na inserção do Registro de fraude");
        }
        delegate.insert(record);
    }

    @Override
    public void updateFraudIndicator(String cardNumber, LocalDateTime authTimestamp, String authFraud,
            LocalDate fraudReportDate) {
        if (failNextUpdate) {
            failNextUpdate = false;
            throw simulatedFailure("Falha técnica simulada na atualização do Registro de fraude");
        }
        delegate.updateFraudIndicator(cardNumber, authTimestamp, authFraud, fraudReportDate);
    }

    // --------------------------------------------------------------- roteiro

    /** A próxima inserção falha por motivo técnico (SQLState diferente de 23505), sem gravar nada. */
    public void failNextInsert() {
        failNextInsert = true;
    }

    /** A próxima atualização falha por motivo técnico (SQLState diferente de 23505), sem alterar nada. */
    public void failNextUpdate() {
        failNextUpdate = true;
    }

    /**
     * Logo antes da próxima inserção, grava o registro dado (com a mesma chave do evento), simulando a corrida de
     * dois eventos da mesma chave; a inserção do evento falha por chave duplicada.
     */
    public void insertBeforeNextInsert(AuthorizationFraud record) {
        competingRecord = Objects.requireNonNull(record, "record");
    }

    /** Limpa todos os roteiros pendentes; chamado antes de cada teste. */
    public void reset() {
        failNextInsert = false;
        failNextUpdate = false;
        competingRecord = null;
    }

    private static FraudRecordWriteException simulatedFailure(String message) {
        return new FraudRecordWriteException(message, SIMULATED_SQL_STATE, SIMULATED_DATABASE_CODE, false);
    }
}
