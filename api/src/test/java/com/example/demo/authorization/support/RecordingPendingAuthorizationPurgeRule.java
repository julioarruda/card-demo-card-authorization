// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.authorization.support;

import com.example.demo.authorization.support.PurgeCallJournal.Call;
import com.example.demo.dto.PurgeRunContextDto;
import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.enums.PurgeStoreStatus;
import com.example.demo.service.PendingAuthorizationPurgeRule;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiPredicate;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Regra do purge de teste para os testes de aceitação da feature 010-parametros-e-controle-do-purge-de-autorizacoes
 * (plano, D-12): faz o papel da regra de outra funcionalidade (DEC-0184), que ainda não existe.
 *
 * <p>Sem configuração ({@link #reset()}), delega ao bean da regra padrão, {@link #DEFAULT_RULE_BEAN_NAME}, que não
 * expurga nada; assim os testes "sem a regra de expurgo" (AC-11, AC-22, AC-28) exercem a regra real. Basta chamar um
 * dos métodos {@code purge...} de configuração para a regra passar a decidir por conta ou por
 * {@link PurgeRunContextDto#exceedsExpiry(LocalDate)}. Os expurgos configurados fazem o que a regra real fará: gravam
 * na transação de trabalho da execução, que fica vinculada à thread; para tornar o trabalho visível, cada expurgo
 * (de detalhe ou de resumo) soma 1 a {@code cash_balance} do resumo da conta por JDBC, de modo que o teste vê, depois
 * da execução, o que foi confirmado (commit) e o que foi desfeito (rollback).
 *
 * <p>Registra o {@link PurgeRunContextDto} recebido em cada pergunta, o que decidiu e o que expurgou, e vai para o
 * {@link PurgeCallJournal}. A N-ésima chamada de {@code purgeDetail} ou de {@code purgeSummary} pode ter o resultado
 * roteirizado ({@link #scriptDetailPurge}, {@link #scriptSummaryPurge}), sem somar nada.
 */
public class RecordingPendingAuthorizationPurgeRule implements PendingAuthorizationPurgeRule {

    /** Nome do bean da regra padrão à qual este substituto delega enquanto não configurado. */
    public static final String DEFAULT_RULE_BEAN_NAME = "noPendingAuthorizationPurgeRule";

    /** O que a regra decidiu sobre um detalhe: a conta, a data da autorização e se deve ser expurgado. */
    public record DetailDecision(Long accountId, LocalDate authorizationDate, boolean toPurge) {
    }

    private final JdbcTemplate jdbc;
    private final PendingAuthorizationPurgeRule defaultRule;
    private final PurgeCallJournal journal;

    private boolean useDefaultRule = true;
    private BiPredicate<PendingAuthorizationDetail, PurgeRunContextDto> detailPredicate = (d, c) -> false;
    private BiPredicate<PendingAuthorizationSummary, PurgeRunContextDto> summaryPredicate = (s, c) -> false;

    private int detailPurgeCalls;
    private int summaryPurgeCalls;
    private final Map<Integer, PurgeStoreResultDto<Void>> detailPurgeScript = new HashMap<>();
    private final Map<Integer, PurgeStoreResultDto<Void>> summaryPurgeScript = new HashMap<>();

    private final List<PurgeRunContextDto> contexts = new ArrayList<>();
    private final List<DetailDecision> detailDecisions = new ArrayList<>();
    private final List<PendingAuthorizationDetail> purgedDetails = new ArrayList<>();
    private final List<PendingAuthorizationSummary> purgedSummaries = new ArrayList<>();

    /**
     * @param jdbc        o acesso JDBC ao banco do contexto, que participa da transação corrente da thread
     * @param defaultRule a regra padrão, o bean de nome {@link #DEFAULT_RULE_BEAN_NAME}
     * @param journal     o diário das chamadas
     */
    public RecordingPendingAuthorizationPurgeRule(JdbcTemplate jdbc, PendingAuthorizationPurgeRule defaultRule,
            PurgeCallJournal journal) {
        this.jdbc = Objects.requireNonNull(jdbc, "jdbc");
        this.defaultRule = Objects.requireNonNull(defaultRule, "defaultRule");
        this.journal = Objects.requireNonNull(journal, "journal");
    }

    // ---------------------------------------------------------- configuração

    /** Os detalhes que satisfazem o predicado são expurgados; sai do modo da regra padrão. */
    public synchronized void purgeDetailsWhen(BiPredicate<PendingAuthorizationDetail, PurgeRunContextDto> predicate) {
        useDefaultRule = false;
        detailPredicate = Objects.requireNonNull(predicate, "predicate");
    }

    /** Os resumos que satisfazem o predicado são expurgados; sai do modo da regra padrão. */
    public synchronized void purgeSummariesWhen(BiPredicate<PendingAuthorizationSummary, PurgeRunContextDto> predicate) {
        useDefaultRule = false;
        summaryPredicate = Objects.requireNonNull(predicate, "predicate");
    }

    /** Todos os detalhes das contas dadas são expurgados. */
    public void purgeDetailsOfAccounts(Long... accountIds) {
        Set<Long> accounts = Set.of(accountIds);
        purgeDetailsWhen((d, c) -> accounts.contains(d.getAccountId()));
    }

    /** Os resumos das contas dadas são expurgados. */
    public void purgeSummariesOfAccounts(Long... accountIds) {
        Set<Long> accounts = Set.of(accountIds);
        purgeSummariesWhen((s, c) -> accounts.contains(s.getAccountId()));
    }

    /** Todos os resumos são expurgados. */
    public void purgeAllSummaries() {
        purgeSummariesWhen((s, c) -> true);
    }

    /** Os detalhes que excedem o prazo ({@link PurgeRunContextDto#exceedsExpiry}) são expurgados. */
    public void purgeExpiredDetails() {
        purgeDetailsWhen((d, c) -> c.exceedsExpiry(d.getAuthorizationDate()));
    }

    /** O resultado da N-ésima chamada de {@code purgeDetail} (a partir de 1) é o dado; nada é somado nela. */
    public synchronized void scriptDetailPurge(int callNumber, PurgeStoreResultDto<Void> result) {
        detailPurgeScript.put(callNumber, result);
    }

    /** O resultado da N-ésima chamada de {@code purgeSummary} (a partir de 1) é o dado; nada é somado nela. */
    public synchronized void scriptSummaryPurge(int callNumber, PurgeStoreResultDto<Void> result) {
        summaryPurgeScript.put(callNumber, result);
    }

    // ---------------------------------------------------------------- porta

    @Override
    public boolean isDetailToPurge(PendingAuthorizationDetail detail, PurgeRunContextDto context) {
        journal.record(Call.EVALUATE_DETAIL, String.valueOf(detail.getAccountId()));
        boolean decision;
        synchronized (this) {
            contexts.add(context);
            decision = useDefaultRule ? defaultRule.isDetailToPurge(detail, context)
                    : detailPredicate.test(detail, context);
            detailDecisions.add(new DetailDecision(detail.getAccountId(), detail.getAuthorizationDate(), decision));
        }
        return decision;
    }

    @Override
    public PurgeStoreResultDto<Void> purgeDetail(PendingAuthorizationDetail detail) {
        journal.record(Call.PURGE_DETAIL, String.valueOf(detail.getAccountId()));
        PurgeStoreResultDto<Void> scripted;
        synchronized (this) {
            detailPurgeCalls++;
            scripted = detailPurgeScript.get(detailPurgeCalls);
            if (scripted == null && useDefaultRule) {
                return defaultRule.purgeDetail(detail);
            }
            if (scripted == null) {
                purgedDetails.add(detail);
            }
        }
        if (scripted != null) {
            return scripted;
        }
        addOneToCashBalance(detail.getAccountId());
        return new PurgeStoreResultDto<>(PurgeStoreStatus.SUCCESS, PurgeStoreStatus.SUCCESS.name(), null);
    }

    @Override
    public boolean isSummaryToPurge(PendingAuthorizationSummary summary, PurgeRunContextDto context) {
        journal.record(Call.EVALUATE_SUMMARY, String.valueOf(summary.getAccountId()));
        synchronized (this) {
            contexts.add(context);
            return useDefaultRule ? defaultRule.isSummaryToPurge(summary, context)
                    : summaryPredicate.test(summary, context);
        }
    }

    @Override
    public PurgeStoreResultDto<Void> purgeSummary(PendingAuthorizationSummary summary) {
        journal.record(Call.PURGE_SUMMARY, String.valueOf(summary.getAccountId()));
        PurgeStoreResultDto<Void> scripted;
        synchronized (this) {
            summaryPurgeCalls++;
            scripted = summaryPurgeScript.get(summaryPurgeCalls);
            if (scripted == null && useDefaultRule) {
                return defaultRule.purgeSummary(summary);
            }
            if (scripted == null) {
                purgedSummaries.add(summary);
            }
        }
        if (scripted != null) {
            return scripted;
        }
        addOneToCashBalance(summary.getAccountId());
        return new PurgeStoreResultDto<>(PurgeStoreStatus.SUCCESS, PurgeStoreStatus.SUCCESS.name(), null);
    }

    // ------------------------------------------------------------ evidências

    /** Os contextos recebidos em cada pergunta à regra, em ordem. */
    public synchronized List<PurgeRunContextDto> contexts() {
        return List.copyOf(contexts);
    }

    /** O que a regra decidiu sobre cada detalhe perguntado, em ordem. */
    public synchronized List<DetailDecision> detailDecisions() {
        return List.copyOf(detailDecisions);
    }

    /** Os detalhes expurgados com sucesso, em ordem. */
    public synchronized List<PendingAuthorizationDetail> purgedDetails() {
        return List.copyOf(purgedDetails);
    }

    /** As contas dos resumos expurgados com sucesso, em ordem. */
    public synchronized List<Long> purgedSummaryAccounts() {
        return purgedSummaries.stream().map(PendingAuthorizationSummary::getAccountId).toList();
    }

    /** Volta à regra padrão, sem roteiro e sem registros; chamado antes de cada teste. */
    public synchronized void reset() {
        useDefaultRule = true;
        detailPredicate = (d, c) -> false;
        summaryPredicate = (s, c) -> false;
        detailPurgeCalls = 0;
        summaryPurgeCalls = 0;
        detailPurgeScript.clear();
        summaryPurgeScript.clear();
        contexts.clear();
        detailDecisions.clear();
        purgedDetails.clear();
        purgedSummaries.clear();
    }

    /** Grava, na transação corrente da thread, o que torna o expurgo visível no banco. */
    private void addOneToCashBalance(Long accountId) {
        jdbc.update("UPDATE pending_authorization_summary SET cash_balance = cash_balance + 1 WHERE account_id = ?",
                accountId);
    }
}
