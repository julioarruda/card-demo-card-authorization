// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.authorization.support;

import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.repository.PendingAuthorizationSummaryRepository;
import com.example.demo.service.PendingAuthorizationSummaryReader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.dao.DataAccessResourceFailureException;

/**
 * Substituto roteirizável da porta {@link PendingAuthorizationSummaryReader} (leitura do Resumo de autorizações
 * pendentes, ENT-4) para os testes de aceitação da feature 007-consulta-de-conta-e-resumo-de-autorizacoes (plano,
 * D-12).
 *
 * <p>Sem roteiro, lê pelo {@link PendingAuthorizationSummaryRepository} real ({@code findById}, sem bloqueio e sem
 * gravação), para a consulta usar o Resumo semeado no banco. Com roteiro:
 * <ul>
 *   <li>{@link #failReads()}: as leituras falham por motivo técnico ({@link DataAccessResourceFailureException}), sem
 *       chegar ao banco, até {@link #clearFailure()} ou {@link #reset()} (AC-10, AC-11);
 *   <li>{@link #runBeforeNextRead(Runnable)}: executa uma ação logo antes da próxima leitura (uma vez), por exemplo
 *       para guardar quais consultas já foram feitas (a ordem da BR-2).
 * </ul>
 * Guarda o ID da conta de cada leitura pedida, inclusive as que falham, para os testes verificarem quantas leituras
 * foram feitas e de qual conta.
 */
public class ScriptedPendingAuthorizationSummaryReader implements PendingAuthorizationSummaryReader {

    /** Texto da exceção roteirizada; não pode chegar ao Registro de erro (D-7). */
    public static final String SCRIPTED_FAILURE_MESSAGE = "falha técnica roteirizada na leitura do Resumo";

    private final PendingAuthorizationSummaryRepository repository;

    private final List<Long> readAccountIds = new CopyOnWriteArrayList<>();
    private final AtomicReference<Runnable> beforeNextRead = new AtomicReference<>();
    private volatile boolean failReads;

    public ScriptedPendingAuthorizationSummaryReader(PendingAuthorizationSummaryRepository repository) {
        this.repository = Objects.requireNonNull(repository, "repository");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public Optional<PendingAuthorizationSummary> findByAccountId(Long accountId) {
        readAccountIds.add(accountId);
        Runnable action = beforeNextRead.getAndSet(null);
        if (action != null) {
            action.run();
        }
        if (failReads) {
            throw new DataAccessResourceFailureException(SCRIPTED_FAILURE_MESSAGE);
        }
        if (accountId == null) {
            return Optional.empty();
        }
        return repository.findById(accountId);
    }

    // --------------------------------------------------------------- roteiro

    /** A partir de agora, as leituras falham por motivo técnico (V004). */
    public void failReads() {
        failReads = true;
    }

    /** Desliga a falha roteirizada, mantendo as contagens. */
    public void clearFailure() {
        failReads = false;
    }

    /** Executa a ação dada logo antes da próxima leitura (uma vez), antes de ler ou falhar. */
    public void runBeforeNextRead(Runnable action) {
        beforeNextRead.set(Objects.requireNonNull(action, "action"));
    }

    // ------------------------------------------------------------ evidências

    /** Quantas leituras foram pedidas à porta desde o último {@link #reset()}, inclusive as que falharam. */
    public int readCalls() {
        return readAccountIds.size();
    }

    /** O ID da conta de cada leitura pedida, na ordem. */
    public List<Long> readAccountIds() {
        return Collections.unmodifiableList(new ArrayList<>(readAccountIds));
    }

    /** Zera só as contagens. */
    public void clearCalls() {
        readAccountIds.clear();
    }

    /** Limpa o roteiro e as contagens; chamado antes de cada teste. */
    public void reset() {
        failReads = false;
        beforeNextRead.set(null);
        readAccountIds.clear();
    }
}
