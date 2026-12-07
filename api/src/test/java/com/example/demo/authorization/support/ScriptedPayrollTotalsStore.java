// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.authorization.support;

import com.example.demo.dto.PayrollDetailDto;
import com.example.demo.dto.PayrollInputEntryDto;
import com.example.demo.dto.PayrollInputRecordDto;
import com.example.demo.dto.PayrollSummaryDto;
import com.example.demo.service.PayrollTotalsStore;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * Substituto roteirizável da porta {@link PayrollTotalsStore} para os testes de aceitação da feature
 * 013-totalizacao-de-folha-de-pagamento (plano, D-7).
 *
 * <p>Sem roteiro, delega ao adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME}, para a totalização ler e
 * gravar o que foi semeado no banco. Com roteiro, a operação roteirizada falha uma única vez por motivo técnico:
 * <ul>
 *   <li>{@link #failReadAtCall(int)}: a n-ésima leitura de registro falha <b>sem chegar ao banco</b> (AC-16);
 *   <li>{@link #failReplaceSummary(String)}: a substituição do resumo da chave dada falha <b>depois de delegar</b>: a
 *       substituição real acontece e a exceção força o <i>rollback</i> da transação da chave (AC-17).
 * </ul>
 * A falha é uma {@link DataAccessResourceFailureException} com uma {@link SQLException} de estado
 * {@link #SCRIPTED_SQL_STATE} como causa; o texto das duas é {@link #SCRIPTED_FAILURE_MESSAGE}, que traz uma chave e
 * um valor fictícios e nunca pode chegar ao Registro de erro nem ao log (NFR-3).
 *
 * <p>Conta todas as chamadas à porta, inclusive as que falham, guarda o maior {@code limit} pedido a
 * {@link #readEntries(long, int)} e a ordem das chaves passadas a {@link #replaceSummary(PayrollSummaryDto, List)}.
 * {@link #reset()} limpa o roteiro, as contagens e a ordem.
 */
public class ScriptedPayrollTotalsStore implements PayrollTotalsStore {

    /** Nome do bean do adaptador real ao qual este substituto delega. */
    public static final String DELEGATE_BEAN_NAME = "jpaPayrollTotalsStore";

    /** Chave fictícia (da spec) no texto das exceções roteirizadas. */
    public static final String SCRIPTED_PAYMENT_KEY = "FUNC0001202603";

    /** Valor fictício (da spec) no texto das exceções roteirizadas. */
    public static final String SCRIPTED_AMOUNT = "3850.00";

    /** Texto das exceções roteirizadas; não pode chegar ao Registro de erro nem ao log (NFR-3). */
    public static final String SCRIPTED_FAILURE_MESSAGE = "falha técnica roteirizada na totalização de folha: chave "
            + SCRIPTED_PAYMENT_KEY + ", valor " + SCRIPTED_AMOUNT;

    /** SQLState da causa das exceções roteirizadas (conexão com o armazenamento indisponível). */
    public static final String SCRIPTED_SQL_STATE = "08001";

    /** Nome simples da classe das exceções roteirizadas. */
    public static final String SCRIPTED_EXCEPTION_CLASS = DataAccessResourceFailureException.class.getSimpleName();

    private final PayrollTotalsStore delegate;

    // Contagens, maior limite e ordem
    private final AtomicInteger readNextRecordCalls = new AtomicInteger();
    private final AtomicInteger readEntriesCalls = new AtomicInteger();
    private final AtomicInteger replaceSummaryCalls = new AtomicInteger();
    private int maxReadEntriesLimit;
    private final List<String> replaceSummaryKeys = new ArrayList<>();

    // Roteiro (cada ponto falha uma única vez; zero ou nulo = sem roteiro)
    private int failReadAtCall;
    private String failReplaceSummaryKey;

    /** @param delegate o adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME} */
    public ScriptedPayrollTotalsStore(PayrollTotalsStore delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public Optional<PayrollInputRecordDto> readNextRecord(Long afterId) {
        int call = readNextRecordCalls.incrementAndGet();
        synchronized (this) {
            if (failReadAtCall > 0 && call == failReadAtCall) {
                failReadAtCall = 0;
                throw scriptedFailure();
            }
        }
        return delegate.readNextRecord(afterId);
    }

    @Override
    public List<PayrollInputEntryDto> readEntries(long inputRecordId, int limit) {
        readEntriesCalls.incrementAndGet();
        synchronized (this) {
            maxReadEntriesLimit = Math.max(maxReadEntriesLimit, limit);
        }
        return delegate.readEntries(inputRecordId, limit);
    }

    @Override
    public void replaceSummary(PayrollSummaryDto summary, List<PayrollDetailDto> details) {
        replaceSummaryCalls.incrementAndGet();
        String paymentKey = summary == null ? null : summary.getPaymentKey();
        boolean fail;
        synchronized (this) {
            replaceSummaryKeys.add(paymentKey);
            fail = failReplaceSummaryKey != null && failReplaceSummaryKey.equals(paymentKey);
            if (fail) {
                failReplaceSummaryKey = null;
            }
        }
        delegate.replaceSummary(summary, details);
        if (fail) {
            throw scriptedFailure();
        }
    }

    // --------------------------------------------------------------- roteiro

    /** A n-ésima leitura de registro (contada desde o último {@link #reset()}) falha uma vez, sem chegar ao banco. */
    public synchronized void failReadAtCall(int call) {
        this.failReadAtCall = call;
    }

    /** A substituição do resumo da chave dada falha uma vez, depois de delegada ao adaptador real. */
    public synchronized void failReplaceSummary(String paymentKey) {
        this.failReplaceSummaryKey = Objects.requireNonNull(paymentKey, "paymentKey");
    }

    // ------------------------------------------------------------ evidências

    /** Quantas leituras de registro foram pedidas, inclusive as que falharam e as que não acharam nada. */
    public int readNextRecordCalls() {
        return readNextRecordCalls.get();
    }

    /** Quantas leituras de lançamentos foram pedidas. */
    public int readEntriesCalls() {
        return readEntriesCalls.get();
    }

    /** O maior {@code limit} pedido a {@link #readEntries(long, int)}; zero se nenhum foi pedido. */
    public synchronized int maxReadEntriesLimit() {
        return maxReadEntriesLimit;
    }

    /** Quantas substituições de resumo foram pedidas, inclusive as que falharam. */
    public int replaceSummaryCalls() {
        return replaceSummaryCalls.get();
    }

    /** As chaves cuja substituição foi pedida, na ordem das chamadas, inclusive as que falharam. */
    public synchronized List<String> replaceSummaryKeys() {
        return Collections.unmodifiableList(new ArrayList<>(replaceSummaryKeys));
    }

    /** Limpa o roteiro, as contagens, o maior limite e a ordem; chamado antes de cada teste. */
    public synchronized void reset() {
        failReadAtCall = 0;
        failReplaceSummaryKey = null;
        readNextRecordCalls.set(0);
        readEntriesCalls.set(0);
        replaceSummaryCalls.set(0);
        maxReadEntriesLimit = 0;
        replaceSummaryKeys.clear();
    }

    private static RuntimeException scriptedFailure() {
        return new DataAccessResourceFailureException(SCRIPTED_FAILURE_MESSAGE,
                new SQLException(SCRIPTED_FAILURE_MESSAGE, SCRIPTED_SQL_STATE));
    }
}
