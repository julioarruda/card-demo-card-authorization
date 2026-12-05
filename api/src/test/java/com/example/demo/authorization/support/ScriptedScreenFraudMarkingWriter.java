// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.authorization.support;

import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.service.ScreenFraudMarkingWriter;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.CannotAcquireLockException;

/**
 * Substituto roteirizável da porta {@link ScreenFraudMarkingWriter} (gravações da marcação de fraude pela tela, PF5)
 * para os testes de aceitação da feature 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela (plano, D-12).
 *
 * <p>Sem roteiro, delega ao adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME}, na transação de quem chama.
 * Com roteiro, a próxima chamada roteirizada falha uma única vez por motivo técnico, dentro da transação corrente e
 * sem chegar ao banco:
 * <ul>
 *   <li>{@link #failNextInsertFraudRecord()}: a próxima criação do Registro de fraude (AC-20);
 *   <li>{@link #failNextUpdateFraudIndicator()}: a próxima atualização do Registro de fraude (AC-21);
 *   <li>{@link #failNextUpdateDetailFraudStatus()}: a próxima gravação do status de fraude no Detalhe, depois de uma
 *       criação ou atualização do Registro de fraude que chegou ao banco na mesma transação (AC-22).
 * </ul>
 * A falha é uma {@link CannotAcquireLockException} com uma {@link SQLException} de estado {@link #SCRIPTED_SQL_STATE}
 * como causa; o texto das duas traz {@link #SCRIPTED_FAILURE_MESSAGE} e o número do cartão (quando a chamada o tem),
 * que nunca podem chegar à tela nem ao Registro de erro.
 *
 * <p>Conta todas as chamadas, inclusive as que falham, para os testes verificarem que nada foi gravado ou tentado de
 * novo. {@link #reset()} limpa o roteiro e as contagens.
 */
public class ScriptedScreenFraudMarkingWriter implements ScreenFraudMarkingWriter {

    /** Nome do bean do adaptador real ao qual este substituto delega. */
    public static final String DELEGATE_BEAN_NAME = "jpaScreenFraudMarkingWriter";

    /** Texto das exceções roteirizadas; não pode chegar à tela nem ao Registro de erro (BR-11, NFR-3). */
    public static final String SCRIPTED_FAILURE_MESSAGE = "falha técnica roteirizada na marcação de fraude";

    /** SQLState da causa das exceções roteirizadas (impasse de bloqueio). */
    public static final String SCRIPTED_SQL_STATE = "40001";

    /** Nome simples da classe das exceções roteirizadas. */
    public static final String SCRIPTED_EXCEPTION_CLASS = CannotAcquireLockException.class.getSimpleName();

    private final ScreenFraudMarkingWriter delegate;

    private final AtomicInteger fraudRecordExistsCalls = new AtomicInteger();
    private final AtomicInteger insertFraudRecordCalls = new AtomicInteger();
    private final AtomicInteger updateFraudIndicatorCalls = new AtomicInteger();
    private final AtomicInteger updateDetailFraudStatusCalls = new AtomicInteger();
    private final AtomicBoolean failNextInsertFraudRecord = new AtomicBoolean();
    private final AtomicBoolean failNextUpdateFraudIndicator = new AtomicBoolean();
    private final AtomicBoolean failNextUpdateDetailFraudStatus = new AtomicBoolean();

    /** @param delegate o adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME} */
    public ScriptedScreenFraudMarkingWriter(ScreenFraudMarkingWriter delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public boolean fraudRecordExists(String cardNumber, LocalDateTime authTimestamp) {
        fraudRecordExistsCalls.incrementAndGet();
        return delegate.fraudRecordExists(cardNumber, authTimestamp);
    }

    @Override
    public void insertFraudRecord(AuthorizationFraud record) {
        insertFraudRecordCalls.incrementAndGet();
        if (failNextInsertFraudRecord.getAndSet(false)) {
            throw scriptedFailure(record == null ? null : record.getCardNumber());
        }
        delegate.insertFraudRecord(record);
    }

    @Override
    public void updateFraudIndicator(String cardNumber, LocalDateTime authTimestamp, String authFraud,
            LocalDate fraudReportDate) {
        updateFraudIndicatorCalls.incrementAndGet();
        if (failNextUpdateFraudIndicator.getAndSet(false)) {
            throw scriptedFailure(cardNumber);
        }
        delegate.updateFraudIndicator(cardNumber, authTimestamp, authFraud, fraudReportDate);
    }

    @Override
    public void updateDetailFraudStatus(Long detailId, String authFraud, LocalDate fraudReportDate) {
        updateDetailFraudStatusCalls.incrementAndGet();
        if (failNextUpdateDetailFraudStatus.getAndSet(false)) {
            throw scriptedFailure(null);
        }
        delegate.updateDetailFraudStatus(detailId, authFraud, fraudReportDate);
    }

    // --------------------------------------------------------------- roteiro

    /** A próxima criação do Registro de fraude falha uma vez por motivo técnico. */
    public void failNextInsertFraudRecord() {
        failNextInsertFraudRecord.set(true);
    }

    /** A próxima atualização do Registro de fraude falha uma vez por motivo técnico. */
    public void failNextUpdateFraudIndicator() {
        failNextUpdateFraudIndicator.set(true);
    }

    /** A próxima gravação do status de fraude no Detalhe falha uma vez por motivo técnico. */
    public void failNextUpdateDetailFraudStatus() {
        failNextUpdateDetailFraudStatus.set(true);
    }

    // ------------------------------------------------------------ evidências

    /** Quantas verificações de existência do Registro de fraude foram pedidas. */
    public int fraudRecordExistsCalls() {
        return fraudRecordExistsCalls.get();
    }

    /** Quantas criações do Registro de fraude foram pedidas, inclusive as que falharam. */
    public int insertFraudRecordCalls() {
        return insertFraudRecordCalls.get();
    }

    /** Quantas atualizações do Registro de fraude foram pedidas, inclusive as que falharam. */
    public int updateFraudIndicatorCalls() {
        return updateFraudIndicatorCalls.get();
    }

    /** Quantas gravações do status de fraude no Detalhe foram pedidas, inclusive as que falharam. */
    public int updateDetailFraudStatusCalls() {
        return updateDetailFraudStatusCalls.get();
    }

    /** Todas as chamadas à porta. */
    public int totalCalls() {
        return fraudRecordExistsCalls.get() + insertFraudRecordCalls.get() + updateFraudIndicatorCalls.get()
                + updateDetailFraudStatusCalls.get();
    }

    /** Zera só as contagens, mantendo o roteiro. */
    public void clearCalls() {
        fraudRecordExistsCalls.set(0);
        insertFraudRecordCalls.set(0);
        updateFraudIndicatorCalls.set(0);
        updateDetailFraudStatusCalls.set(0);
    }

    /** Limpa o roteiro e as contagens; chamado antes de cada teste. */
    public void reset() {
        failNextInsertFraudRecord.set(false);
        failNextUpdateFraudIndicator.set(false);
        failNextUpdateDetailFraudStatus.set(false);
        clearCalls();
    }

    private static RuntimeException scriptedFailure(String cardNumber) {
        String message = cardNumber == null ? SCRIPTED_FAILURE_MESSAGE
                : SCRIPTED_FAILURE_MESSAGE + " do cartão " + cardNumber;
        return new CannotAcquireLockException(message, new SQLException(message, SCRIPTED_SQL_STATE));
    }
}
