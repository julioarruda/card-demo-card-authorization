// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.authorization.support;

import com.example.demo.dto.PurgeDetailDto;
import com.example.demo.service.PurgeStore;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Substituto roteirizável da porta {@link PurgeStore} para os testes de aceitação da feature
 * 011-purge-de-autorizacoes-expiradas (plano, D-9).
 *
 * <p>Sem roteiro, delega ao adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME}, para o purge ler, excluir e
 * ajustar o que foi semeado no banco. Com roteiro, a operação roteirizada falha uma única vez por motivo técnico, sem
 * chegar ao banco:
 * <ul>
 *   <li>{@link #failSummaryReadAtCall(int)}: a n-ésima leitura do próximo resumo (AC-14);
 *   <li>{@link #failDetailReadAtCall(long, int)}: a n-ésima leitura de detalhe da conta dada (AC-15);
 *   <li>{@link #failDetailDelete(long, LocalDate)}: a exclusão do detalhe da conta e da data dadas (AC-16, AC-19 a
 *       AC-21); o detalhe é reconhecido pelo que a própria porta devolveu na leitura;
 *   <li>{@link #failSubtractTotals(long)}: a gravação dos totais ajustados do resumo da conta (AC-18);
 *   <li>{@link #failSummaryDelete(long)}: a exclusão do resumo da conta (AC-17);
 *   <li>{@link #failCommitAfterSummaryRead(int)}: a confirmação da transação corrente depois do n-ésimo resumo lido
 *       com sucesso (AC-23). Registra na transação uma {@link TransactionSynchronization} cujo
 *       {@code beforeCommit} lança a falha, de modo que o {@code commit} falha e o Spring desfaz a transação.
 * </ul>
 * A falha é uma {@link DataAccessResourceFailureException} com uma {@link SQLException} de estado
 * {@link #SCRIPTED_SQL_STATE} como causa; o texto das duas traz {@link #SCRIPTED_FAILURE_MESSAGE}, que nunca pode
 * chegar ao Registro de erro (NFR-3).
 *
 * <p>Conta todas as chamadas à porta, inclusive as que falham. {@link #reset()} limpa o roteiro e as contagens.
 */
public class ScriptedPurgeStore implements PurgeStore {

    /** Nome do bean do adaptador real ao qual este substituto delega. */
    public static final String DELEGATE_BEAN_NAME = "jpaPurgeStore";

    /** Texto das exceções roteirizadas; não pode chegar ao Registro de erro (NFR-3). */
    public static final String SCRIPTED_FAILURE_MESSAGE = "falha técnica roteirizada no purge";

    /** SQLState da causa das exceções roteirizadas (conexão com o armazenamento indisponível). */
    public static final String SCRIPTED_SQL_STATE = "08001";

    /** Nome simples da classe das exceções roteirizadas. */
    public static final String SCRIPTED_EXCEPTION_CLASS = DataAccessResourceFailureException.class.getSimpleName();

    /** Conta e data de um detalhe devolvido pela leitura. */
    private record DetailKey(long accountId, LocalDate authorizationDate) {
    }

    private final PurgeStore delegate;

    // Contagens
    private final AtomicInteger readNextSummaryCalls = new AtomicInteger();
    private final AtomicInteger summariesRead = new AtomicInteger();
    private final AtomicInteger readNextDetailCalls = new AtomicInteger();
    private final Map<Long, AtomicInteger> detailReadCallsByAccount = new ConcurrentHashMap<>();
    private final AtomicInteger deleteDetailCalls = new AtomicInteger();
    private final AtomicInteger subtractTotalsCalls = new AtomicInteger();
    private final AtomicInteger deleteSummaryCalls = new AtomicInteger();

    /** Os detalhes devolvidos pela leitura, pelo {@code id}: para reconhecer a exclusão roteirizada. */
    private final Map<Long, DetailKey> detailsRead = new ConcurrentHashMap<>();

    // Roteiro (cada ponto falha uma única vez; zero ou nulo = sem roteiro)
    private int failSummaryReadAtCall;
    private Long failDetailReadAccount;
    private int failDetailReadAtCall;
    private DetailKey failDetailDelete;
    private Long failSubtractTotalsAccount;
    private Long failSummaryDeleteAccount;
    private int failCommitAfterSummaryRead;

    /** @param delegate o adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME} */
    public ScriptedPurgeStore(PurgeStore delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public Optional<Long> readNextSummary(Long afterAccountId) {
        int call = readNextSummaryCalls.incrementAndGet();
        synchronized (this) {
            if (failSummaryReadAtCall > 0 && call == failSummaryReadAtCall) {
                failSummaryReadAtCall = 0;
                throw scriptedFailure();
            }
        }
        Optional<Long> next = delegate.readNextSummary(afterAccountId);
        if (next.isPresent()) {
            int read = summariesRead.incrementAndGet();
            boolean failCommit;
            synchronized (this) {
                failCommit = failCommitAfterSummaryRead > 0 && read == failCommitAfterSummaryRead;
                if (failCommit) {
                    failCommitAfterSummaryRead = 0;
                }
            }
            if (failCommit) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void beforeCommit(boolean readOnly) {
                        throw scriptedFailure();
                    }
                });
            }
        }
        return next;
    }

    @Override
    public Optional<PurgeDetailDto> readNextDetail(long accountId, PurgeDetailDto after) {
        readNextDetailCalls.incrementAndGet();
        int call = detailReadCallsByAccount.computeIfAbsent(accountId, id -> new AtomicInteger()).incrementAndGet();
        synchronized (this) {
            if (failDetailReadAccount != null && failDetailReadAccount == accountId && call == failDetailReadAtCall) {
                failDetailReadAccount = null;
                failDetailReadAtCall = 0;
                throw scriptedFailure();
            }
        }
        Optional<PurgeDetailDto> next = delegate.readNextDetail(accountId, after);
        next.ifPresent(detail -> detailsRead.put(detail.getId(),
                new DetailKey(accountId, detail.getAuthorizationDate())));
        return next;
    }

    @Override
    public void deleteDetail(long detailId) {
        deleteDetailCalls.incrementAndGet();
        DetailKey key = detailsRead.get(detailId);
        synchronized (this) {
            if (failDetailDelete != null && failDetailDelete.equals(key)) {
                failDetailDelete = null;
                throw scriptedFailure();
            }
        }
        delegate.deleteDetail(detailId);
    }

    @Override
    public void subtractTotals(long accountId, int approvedCount, BigDecimal approvedAmount, int declinedCount,
            BigDecimal declinedAmount) {
        subtractTotalsCalls.incrementAndGet();
        synchronized (this) {
            if (failSubtractTotalsAccount != null && failSubtractTotalsAccount == accountId) {
                failSubtractTotalsAccount = null;
                throw scriptedFailure();
            }
        }
        delegate.subtractTotals(accountId, approvedCount, approvedAmount, declinedCount, declinedAmount);
    }

    @Override
    public void deleteSummary(long accountId) {
        deleteSummaryCalls.incrementAndGet();
        synchronized (this) {
            if (failSummaryDeleteAccount != null && failSummaryDeleteAccount == accountId) {
                failSummaryDeleteAccount = null;
                throw scriptedFailure();
            }
        }
        delegate.deleteSummary(accountId);
    }

    // --------------------------------------------------------------- roteiro

    /** A n-ésima leitura do próximo resumo (contada desde o último {@link #reset()}) falha uma vez (P001). */
    public synchronized void failSummaryReadAtCall(int call) {
        this.failSummaryReadAtCall = call;
    }

    /** A n-ésima leitura de detalhe da conta dada (contada desde o último {@link #reset()}) falha uma vez (P002). */
    public synchronized void failDetailReadAtCall(long accountId, int call) {
        this.failDetailReadAccount = accountId;
        this.failDetailReadAtCall = call;
    }

    /** A exclusão do detalhe da conta e da data da autorização dadas falha uma vez (P003). */
    public synchronized void failDetailDelete(long accountId, LocalDate authorizationDate) {
        this.failDetailDelete = new DetailKey(accountId, Objects.requireNonNull(authorizationDate));
    }

    /** A gravação dos totais ajustados do resumo da conta dada falha uma vez (P004). */
    public synchronized void failSubtractTotals(long accountId) {
        this.failSubtractTotalsAccount = accountId;
    }

    /** A exclusão do resumo da conta dada falha uma vez (P005). */
    public synchronized void failSummaryDelete(long accountId) {
        this.failSummaryDeleteAccount = accountId;
    }

    /**
     * A confirmação da transação corrente depois do n-ésimo resumo lido com sucesso (contado desde o último
     * {@link #reset()}) falha uma vez (P006).
     */
    public synchronized void failCommitAfterSummaryRead(int summaryRead) {
        this.failCommitAfterSummaryRead = summaryRead;
    }

    // ------------------------------------------------------------ evidências

    /** Quantas leituras do próximo resumo foram pedidas, inclusive as que falharam e as que não acharam nada. */
    public int readNextSummaryCalls() {
        return readNextSummaryCalls.get();
    }

    /** Quantos resumos foram lidos com sucesso. */
    public int summariesRead() {
        return summariesRead.get();
    }

    /** Quantas leituras de detalhe foram pedidas, de todas as contas. */
    public int readNextDetailCalls() {
        return readNextDetailCalls.get();
    }

    /** Quantas leituras de detalhe da conta dada foram pedidas. */
    public int readNextDetailCalls(long accountId) {
        AtomicInteger calls = detailReadCallsByAccount.get(accountId);
        return calls == null ? 0 : calls.get();
    }

    /** Quantas exclusões de detalhe foram pedidas. */
    public int deleteDetailCalls() {
        return deleteDetailCalls.get();
    }

    /** Quantas gravações de totais ajustados foram pedidas. */
    public int subtractTotalsCalls() {
        return subtractTotalsCalls.get();
    }

    /** Quantas exclusões de resumo foram pedidas. */
    public int deleteSummaryCalls() {
        return deleteSummaryCalls.get();
    }

    /** Todas as chamadas à porta. */
    public int totalCalls() {
        return readNextSummaryCalls.get() + readNextDetailCalls.get() + deleteDetailCalls.get()
                + subtractTotalsCalls.get() + deleteSummaryCalls.get();
    }

    /** Limpa o roteiro e as contagens; chamado antes de cada teste. */
    public synchronized void reset() {
        failSummaryReadAtCall = 0;
        failDetailReadAccount = null;
        failDetailReadAtCall = 0;
        failDetailDelete = null;
        failSubtractTotalsAccount = null;
        failSummaryDeleteAccount = null;
        failCommitAfterSummaryRead = 0;
        readNextSummaryCalls.set(0);
        summariesRead.set(0);
        readNextDetailCalls.set(0);
        detailReadCallsByAccount.clear();
        deleteDetailCalls.set(0);
        subtractTotalsCalls.set(0);
        deleteSummaryCalls.set(0);
        detailsRead.clear();
    }

    private static RuntimeException scriptedFailure() {
        return new DataAccessResourceFailureException(SCRIPTED_FAILURE_MESSAGE,
                new SQLException(SCRIPTED_FAILURE_MESSAGE, SCRIPTED_SQL_STATE));
    }
}
