// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.authorization.support;

import com.example.demo.dto.PaymentRecordDto;
import com.example.demo.service.PaymentTotalsStore;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * Substituto roteirizável da porta {@link PaymentTotalsStore} para os testes de aceitação da feature
 * 012-totalizacao-de-pagamentos-por-chave (plano, D-7).
 *
 * <p>Sem roteiro, delega ao adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME}, para a totalização ler e
 * gravar o que foi semeado no banco. Com roteiro, a operação roteirizada falha uma única vez por motivo técnico:
 * <ul>
 *   <li>{@link #failReadAtCall(int)}: a n-ésima leitura de registro falha <b>sem chegar ao banco</b> (AC-10);
 *   <li>{@link #failAddTotals(String)}: a gravação dos totais da chave dada falha <b>depois de delegar</b>: a gravação
 *       real acontece e a exceção força o <i>rollback</i> da transação da chave (AC-9).
 * </ul>
 * A falha é uma {@link DataAccessResourceFailureException} com uma {@link SQLException} de estado
 * {@link #SCRIPTED_SQL_STATE} como causa; o texto das duas é {@link #SCRIPTED_FAILURE_MESSAGE}, que traz uma chave e
 * um valor fictícios e nunca pode chegar ao Registro de erro nem ao log (NFR-3).
 *
 * <p>Conta todas as chamadas à porta, inclusive as que falham, e guarda a ordem das chaves cuja gravação foi pedida.
 * {@link #reset()} limpa o roteiro, as contagens e a ordem.
 */
public class ScriptedPaymentTotalsStore implements PaymentTotalsStore {

    /** Nome do bean do adaptador real ao qual este substituto delega. */
    public static final String DELEGATE_BEAN_NAME = "jpaPaymentTotalsStore";

    /** Chave fictícia (da spec) no texto das exceções roteirizadas. */
    public static final String SCRIPTED_PAYMENT_KEY = "FUNC0001202603";

    /** Valor fictício (da spec) no texto das exceções roteirizadas. */
    public static final String SCRIPTED_AMOUNT = "120.00";

    /** Texto das exceções roteirizadas; não pode chegar ao Registro de erro nem ao log (NFR-3). */
    public static final String SCRIPTED_FAILURE_MESSAGE = "falha técnica roteirizada na totalização: chave "
            + SCRIPTED_PAYMENT_KEY + ", valor " + SCRIPTED_AMOUNT;

    /** SQLState da causa das exceções roteirizadas (conexão com o armazenamento indisponível). */
    public static final String SCRIPTED_SQL_STATE = "08001";

    /** Nome simples da classe das exceções roteirizadas. */
    public static final String SCRIPTED_EXCEPTION_CLASS = DataAccessResourceFailureException.class.getSimpleName();

    private final PaymentTotalsStore delegate;

    // Contagens e ordem
    private final AtomicInteger readNextRecordCalls = new AtomicInteger();
    private final AtomicInteger addTotalsCalls = new AtomicInteger();
    private final List<String> addTotalsKeys = new ArrayList<>();

    // Roteiro (cada ponto falha uma única vez; zero ou nulo = sem roteiro)
    private int failReadAtCall;
    private String failAddTotalsKey;

    /** @param delegate o adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME} */
    public ScriptedPaymentTotalsStore(PaymentTotalsStore delegate) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public Optional<PaymentRecordDto> readNextRecord(Long afterId) {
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
    public void addTotals(String paymentKey, long count, BigDecimal creditAmount, BigDecimal debitAmount,
            BigDecimal netAmount) {
        addTotalsCalls.incrementAndGet();
        boolean fail;
        synchronized (this) {
            addTotalsKeys.add(paymentKey);
            fail = failAddTotalsKey != null && failAddTotalsKey.equals(paymentKey);
            if (fail) {
                failAddTotalsKey = null;
            }
        }
        delegate.addTotals(paymentKey, count, creditAmount, debitAmount, netAmount);
        if (fail) {
            throw scriptedFailure();
        }
    }

    // --------------------------------------------------------------- roteiro

    /** A n-ésima leitura de registro (contada desde o último {@link #reset()}) falha uma vez, sem chegar ao banco. */
    public synchronized void failReadAtCall(int call) {
        this.failReadAtCall = call;
    }

    /** A gravação dos totais da chave dada falha uma vez, depois de delegada ao adaptador real. */
    public synchronized void failAddTotals(String paymentKey) {
        this.failAddTotalsKey = Objects.requireNonNull(paymentKey, "paymentKey");
    }

    // ------------------------------------------------------------ evidências

    /** Quantas leituras de registro foram pedidas, inclusive as que falharam e as que não acharam nada. */
    public int readNextRecordCalls() {
        return readNextRecordCalls.get();
    }

    /** Quantas gravações de totais foram pedidas, inclusive as que falharam. */
    public int addTotalsCalls() {
        return addTotalsCalls.get();
    }

    /** As chaves cuja gravação foi pedida, na ordem das chamadas, inclusive as que falharam. */
    public synchronized List<String> addTotalsKeys() {
        return List.copyOf(addTotalsKeys);
    }

    /** Limpa o roteiro, as contagens e a ordem; chamado antes de cada teste. */
    public synchronized void reset() {
        failReadAtCall = 0;
        failAddTotalsKey = null;
        readNextRecordCalls.set(0);
        addTotalsCalls.set(0);
        addTotalsKeys.clear();
    }

    private static RuntimeException scriptedFailure() {
        return new DataAccessResourceFailureException(SCRIPTED_FAILURE_MESSAGE,
                new SQLException(SCRIPTED_FAILURE_MESSAGE, SCRIPTED_SQL_STATE));
    }
}
