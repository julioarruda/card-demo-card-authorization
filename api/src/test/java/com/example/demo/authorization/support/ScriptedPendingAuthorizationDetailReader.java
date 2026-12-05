// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.authorization.support;

import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.service.PendingAuthorizationDetailReader;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * Substituto roteirizável da porta {@link PendingAuthorizationDetailReader} (leitura do Detalhe de autorização
 * pendente, ENT-1) para os testes de aceitação da feature 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
 * (plano, D-12).
 *
 * <p>Sem roteiro, delega ao adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME}, para o detalhe ler o que foi
 * semeado no banco. Com roteiro, a próxima leitura roteirizada falha uma única vez por motivo técnico, sem chegar ao
 * banco:
 * <ul>
 *   <li>{@link #failNextFindSelected()}: a próxima leitura da autorização selecionada (ENTER, AC-8);
 *   <li>{@link #failNextFindNext()}: a próxima leitura da autorização seguinte (PF8, AC-13).
 * </ul>
 * A falha é uma {@link DataAccessResourceFailureException} com uma {@link SQLException} de estado
 * {@link #SCRIPTED_SQL_STATE} como causa; o texto das duas traz {@link #SCRIPTED_FAILURE_MESSAGE}, que nunca pode
 * chegar à tela nem ao Registro de erro.
 *
 * <p>Conta todas as leituras pedidas à porta, inclusive as que falham, para os testes verificarem que nada foi lido ou
 * que nada foi tentado de novo. {@link #reset()} limpa o roteiro e as contagens.
 */
public class ScriptedPendingAuthorizationDetailReader implements PendingAuthorizationDetailReader {

    /** Nome do bean do adaptador real ao qual este substituto delega. */
    public static final String DELEGATE_BEAN_NAME = "jpaPendingAuthorizationDetailReader";

    /** Texto das exceções roteirizadas; não pode chegar à tela nem ao Registro de erro (BR-11, NFR-3). */
    public static final String SCRIPTED_FAILURE_MESSAGE = "falha técnica roteirizada na leitura do Detalhe";

    /** SQLState da causa das exceções roteirizadas (conexão com o armazenamento indisponível). */
    public static final String SCRIPTED_SQL_STATE = "08001";

    /** Nome simples da classe das exceções roteirizadas. */
    public static final String SCRIPTED_EXCEPTION_CLASS = DataAccessResourceFailureException.class.getSimpleName();

    private final PendingAuthorizationDetailReader delegate;

    private final AtomicInteger findSelectedCalls = new AtomicInteger();
    private final AtomicInteger findNextCalls = new AtomicInteger();
    private final AtomicBoolean failNextFindSelected = new AtomicBoolean();
    private final AtomicBoolean failNextFindNext = new AtomicBoolean();

    /** @param delegate o adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME} */
    public ScriptedPendingAuthorizationDetailReader(PendingAuthorizationDetailReader delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public Optional<PendingAuthorizationDetail> findSelected(Long accountId, LocalDate authorizationDate,
            String authorizationTime) {
        findSelectedCalls.incrementAndGet();
        if (failNextFindSelected.getAndSet(false)) {
            throw scriptedFailure();
        }
        return delegate.findSelected(accountId, authorizationDate, authorizationTime);
    }

    @Override
    public Optional<PendingAuthorizationDetail> findNext(Long accountId, LocalDate authorizationDate,
            String authorizationTime) {
        findNextCalls.incrementAndGet();
        if (failNextFindNext.getAndSet(false)) {
            throw scriptedFailure();
        }
        return delegate.findNext(accountId, authorizationDate, authorizationTime);
    }

    // --------------------------------------------------------------- roteiro

    /** A próxima leitura da autorização selecionada falha uma vez por motivo técnico (W001). */
    public void failNextFindSelected() {
        failNextFindSelected.set(true);
    }

    /** A próxima leitura da autorização seguinte falha uma vez por motivo técnico (W002). */
    public void failNextFindNext() {
        failNextFindNext.set(true);
    }

    // ------------------------------------------------------------ evidências

    /** Quantas leituras da autorização selecionada foram pedidas, inclusive as que falharam. */
    public int findSelectedCalls() {
        return findSelectedCalls.get();
    }

    /** Quantas leituras da autorização seguinte foram pedidas, inclusive as que falharam. */
    public int findNextCalls() {
        return findNextCalls.get();
    }

    /** Todas as leituras pedidas à porta. */
    public int readCalls() {
        return findSelectedCalls.get() + findNextCalls.get();
    }

    /** Zera só as contagens, mantendo o roteiro. */
    public void clearCalls() {
        findSelectedCalls.set(0);
        findNextCalls.set(0);
    }

    /** Limpa o roteiro e as contagens; chamado antes de cada teste. */
    public void reset() {
        failNextFindSelected.set(false);
        failNextFindNext.set(false);
        clearCalls();
    }

    private static RuntimeException scriptedFailure() {
        return new DataAccessResourceFailureException(SCRIPTED_FAILURE_MESSAGE,
                new SQLException(SCRIPTED_FAILURE_MESSAGE, SCRIPTED_SQL_STATE));
    }
}
