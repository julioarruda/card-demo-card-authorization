// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.authorization.support;

import com.example.demo.authorization.support.PurgeCallJournal.Call;
import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.enums.PurgeStoreStatus;
import com.example.demo.service.PendingAuthorizationPurgeStore;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Substituto roteirizável da porta {@link PendingAuthorizationPurgeStore} (operações de banco do purge e unidade de
 * trabalho) para os testes de aceitação da feature 010-parametros-e-controle-do-purge-de-autorizacoes (plano, D-12).
 *
 * <p>Sem roteiro, delega ao adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME}, para a execução ler o que foi
 * semeado no banco e confirmar ou desfazer de verdade. Com roteiro ({@link #script}), a N-ésima chamada (a partir de 1,
 * contando desde o último {@link #reset()}) de {@code start}, {@code readNextSummary}, {@code readNextDetail},
 * {@code writeCheckpoint} ou {@code finish} devolve o resultado roteirizado, sem delegar. {@code abort()} sempre
 * delega: o desfazer é o do banco real.
 *
 * <p>Um gancho ({@link #beforeEachCall}) roda antes de cada chamada de operação roteirizável, antes de decidir se ela
 * é roteirizada, com a operação e o número da chamada; o teste de AC-10 o usa para mudar o relógio no meio da
 * execução. Cada chamada vai para o {@link PurgeCallJournal}, com os argumentos, e os checkpoints pedidos ficam em
 * {@link #writtenCheckpoints()}, inclusive os roteirizados.
 */
public class ScriptedPendingAuthorizationPurgeStore implements PendingAuthorizationPurgeStore {

    /** Nome do bean do adaptador real ao qual este substituto delega. */
    public static final String DELEGATE_BEAN_NAME = "jpaPendingAuthorizationPurgeStore";

    /** Operações que se pode roteirizar. */
    public enum Operation {
        START, READ_SUMMARY, READ_DETAIL, WRITE_CHECKPOINT, FINISH
    }

    /** Gancho chamado antes de cada chamada de operação roteirizável. */
    @FunctionalInterface
    public interface BeforeCall {

        /**
         * @param operation  a operação chamada
         * @param callNumber o número da chamada dessa operação, a partir de 1
         */
        void before(Operation operation, int callNumber);
    }

    /** Um checkpoint pedido à porta. */
    public record WrittenCheckpoint(String checkpointId, Long lastAccountId, LocalDateTime writtenAt) {
    }

    private final PendingAuthorizationPurgeStore delegate;
    private final PurgeCallJournal journal;

    private final Map<Operation, Integer> calls = new EnumMap<>(Operation.class);
    private final Map<Operation, Map<Integer, PurgeStoreResultDto<?>>> scripts = new EnumMap<>(Operation.class);
    private final List<WrittenCheckpoint> writtenCheckpoints = new ArrayList<>();
    private BeforeCall beforeCall;

    /**
     * @param delegate o adaptador real, o bean de nome {@link #DELEGATE_BEAN_NAME}
     * @param journal  o diário das chamadas
     */
    public ScriptedPendingAuthorizationPurgeStore(PendingAuthorizationPurgeStore delegate, PurgeCallJournal journal) {
        this.delegate = Objects.requireNonNull(delegate, "delegate");
        this.journal = Objects.requireNonNull(journal, "journal");
    }

    // ---------------------------------------------------------------- porta

    @Override
    public PurgeStoreResultDto<Long> start() {
        journal.record(Call.START, null);
        PurgeStoreResultDto<Long> scripted = scriptedFor(Operation.START);
        return scripted != null ? scripted : delegate.start();
    }

    @Override
    public PurgeStoreResultDto<PendingAuthorizationSummary> readNextSummary(Long afterAccountId) {
        journal.record(Call.READ_SUMMARY, "after=" + afterAccountId);
        PurgeStoreResultDto<PendingAuthorizationSummary> scripted = scriptedFor(Operation.READ_SUMMARY);
        return scripted != null ? scripted : delegate.readNextSummary(afterAccountId);
    }

    @Override
    public PurgeStoreResultDto<PendingAuthorizationDetail> readNextDetail(Long accountId, Long afterDetailId) {
        journal.record(Call.READ_DETAIL, "account=" + accountId + ",after=" + afterDetailId);
        PurgeStoreResultDto<PendingAuthorizationDetail> scripted = scriptedFor(Operation.READ_DETAIL);
        return scripted != null ? scripted : delegate.readNextDetail(accountId, afterDetailId);
    }

    @Override
    public PurgeStoreResultDto<Void> writeCheckpoint(String checkpointId, Long lastAccountId,
            LocalDateTime writtenAt) {
        journal.record(Call.WRITE_CHECKPOINT, checkpointId + "|" + lastAccountId);
        synchronized (this) {
            writtenCheckpoints.add(new WrittenCheckpoint(checkpointId, lastAccountId, writtenAt));
        }
        PurgeStoreResultDto<Void> scripted = scriptedFor(Operation.WRITE_CHECKPOINT);
        return scripted != null ? scripted : delegate.writeCheckpoint(checkpointId, lastAccountId, writtenAt);
    }

    @Override
    public PurgeStoreResultDto<Void> finish() {
        journal.record(Call.FINISH, null);
        PurgeStoreResultDto<Void> scripted = scriptedFor(Operation.FINISH);
        return scripted != null ? scripted : delegate.finish();
    }

    /** Sempre delega: o desfazer é o do banco real. */
    @Override
    public void abort() {
        journal.record(Call.ABORT, null);
        delegate.abort();
    }

    // --------------------------------------------------------------- roteiro

    /**
     * Roteiriza o resultado da N-ésima chamada de uma operação; essa chamada não chega ao banco.
     *
     * @param operation  a operação
     * @param callNumber o número da chamada, a partir de 1
     * @param result     o resultado devolvido
     */
    public synchronized void script(Operation operation, int callNumber, PurgeStoreResultDto<?> result) {
        scripts.computeIfAbsent(operation, o -> new java.util.HashMap<>()).put(callNumber, result);
    }

    /** Resultado roteirizado sem registro, com o status e o código dados. */
    public static <T> PurgeStoreResultDto<T> result(PurgeStoreStatus status, String resultCode) {
        return new PurgeStoreResultDto<>(status, resultCode, null);
    }

    /** Define o gancho que roda antes de cada chamada de operação roteirizável. */
    public synchronized void beforeEachCall(BeforeCall hook) {
        this.beforeCall = hook;
    }

    // ------------------------------------------------------------ evidências

    /** Quantas vezes a operação foi chamada, inclusive as roteirizadas. */
    public synchronized int calls(Operation operation) {
        return calls.getOrDefault(operation, 0);
    }

    /** Os checkpoints pedidos à porta, em ordem, inclusive os roteirizados. */
    public synchronized List<WrittenCheckpoint> writtenCheckpoints() {
        return List.copyOf(writtenCheckpoints);
    }

    /** Só os identificadores dos checkpoints pedidos, em ordem. */
    public List<String> writtenCheckpointIds() {
        return writtenCheckpoints().stream().map(WrittenCheckpoint::checkpointId).toList();
    }

    /** Limpa o roteiro, o gancho, as contagens e os checkpoints pedidos; chamado antes de cada teste. */
    public synchronized void reset() {
        calls.clear();
        scripts.clear();
        writtenCheckpoints.clear();
        beforeCall = null;
    }

    @SuppressWarnings("unchecked")
    private <T> PurgeStoreResultDto<T> scriptedFor(Operation operation) {
        int number;
        BeforeCall hook;
        PurgeStoreResultDto<?> scripted;
        synchronized (this) {
            number = calls.merge(operation, 1, Integer::sum);
            hook = beforeCall;
            Map<Integer, PurgeStoreResultDto<?>> byCall = scripts.get(operation);
            scripted = byCall == null ? null : byCall.get(number);
        }
        if (hook != null) {
            hook.before(operation, number);
        }
        return (PurgeStoreResultDto<T>) scripted;
    }
}
