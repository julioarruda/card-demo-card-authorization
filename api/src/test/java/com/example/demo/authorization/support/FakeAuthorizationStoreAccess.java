// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.authorization.support;

import com.example.demo.authorization.support.CycleCallJournal.Call;
import com.example.demo.enums.StoreAccessObtainResult;
import com.example.demo.service.AuthorizationStoreAccess;
import com.example.demo.service.StoreAccessException;
import java.util.Deque;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Substituto da porta {@link AuthorizationStoreAccess} (acesso ao banco de autorizações do ciclo) para os testes
 * de aceitação da feature 002-ciclo-de-processamento-de-requisicoes-de-autorizacao.
 *
 * <p>Sem roteiro, delega ao acesso real ({@code JpaAuthorizationStoreAccess}), para as unidades do ciclo usarem a
 * sessão de persistência de verdade. Com roteiro, na ordem das obtenções:
 * <ul>
 *   <li>falha na obtenção ({@link StoreAccessException} com os dois códigos de retorno, I001), sem obter nada;
 *   <li>resultado {@link StoreAccessObtainResult#ALREADY_OBTAINED}: obtém de verdade e informa que o acesso já
 *       constava como obtido, para o encerramento seguinte ter o que encerrar (AC-10, AC-14).
 * </ul>
 * O próximo encerramento pode ser roteirizado para falhar (I005); mesmo assim o acesso real é encerrado, para não
 * deixar sessão presa à thread entre testes. Toda chamada vai ao {@link CycleCallJournal}.
 */
public class FakeAuthorizationStoreAccess implements AuthorizationStoreAccess {

    private record ObtainScript(StoreAccessException failure) {

        boolean alreadyObtained() {
            return failure == null;
        }
    }

    private final AuthorizationStoreAccess delegate;
    private final CycleCallJournal journal;

    private final Deque<ObtainScript> obtainScripts = new ConcurrentLinkedDeque<>();
    private final Set<Thread> threadsWithAccess = ConcurrentHashMap.newKeySet();
    private volatile StoreAccessException nextTerminateFailure;

    private final AtomicInteger obtainCalls = new AtomicInteger();
    private final AtomicInteger terminateCalls = new AtomicInteger();
    private final AtomicInteger resetCalls = new AtomicInteger();

    public FakeAuthorizationStoreAccess(AuthorizationStoreAccess delegate, CycleCallJournal journal) {
        this.delegate = delegate;
        this.journal = journal;
    }

    // ---------------------------------------------------------------- porta

    @Override
    public StoreAccessObtainResult obtain() {
        obtainCalls.incrementAndGet();
        ObtainScript script = obtainScripts.poll();
        if (script != null && !script.alreadyObtained()) {
            journal.record(Call.OBTAIN, "FAILED");
            throw script.failure();
        }
        StoreAccessObtainResult result;
        try {
            result = delegate.obtain();
        } catch (RuntimeException failure) {
            journal.record(Call.OBTAIN, "FAILED");
            throw failure;
        }
        threadsWithAccess.add(Thread.currentThread());
        if (script != null) {
            result = StoreAccessObtainResult.ALREADY_OBTAINED;
        }
        journal.record(Call.OBTAIN, String.valueOf(result));
        return result;
    }

    @Override
    public void terminate() {
        terminateCalls.incrementAndGet();
        StoreAccessException scripted = nextTerminateFailure;
        nextTerminateFailure = null;
        try {
            delegate.terminate();
        } catch (RuntimeException failure) {
            journal.record(Call.TERMINATE, "FAILED");
            throw failure;
        } finally {
            threadsWithAccess.remove(Thread.currentThread());
        }
        if (scripted != null) {
            journal.record(Call.TERMINATE, "FAILED");
            throw scripted;
        }
        journal.record(Call.TERMINATE, "OK");
    }

    @Override
    public void resetBetweenUnits() {
        resetCalls.incrementAndGet();
        journal.record(Call.RESET);
        delegate.resetBetweenUnits();
    }

    // --------------------------------------------------------------- roteiro

    /** A próxima obtenção ainda não roteirizada falha com a exceção dada, sem obter o acesso (I001). */
    public void scriptObtainFailure(StoreAccessException failure) {
        obtainScripts.add(new ObtainScript(failure));
    }

    /** A próxima obtenção ainda não roteirizada informa que o acesso já constava como obtido. */
    public void scriptObtainAlreadyObtained() {
        obtainScripts.add(new ObtainScript(null));
    }

    /** O próximo encerramento falha com a exceção dada (I005), depois de encerrar o acesso real. */
    public void failNextTerminateWith(StoreAccessException failure) {
        nextTerminateFailure = failure;
    }

    // ------------------------------------------------------------ evidências

    public int obtainCalls() {
        return obtainCalls.get();
    }

    public int terminateCalls() {
        return terminateCalls.get();
    }

    public int resetCalls() {
        return resetCalls.get();
    }

    /** Se a thread atual tem o acesso obtido por este substituto e ainda não encerrado. */
    public boolean hasAccessOnCurrentThread() {
        return threadsWithAccess.contains(Thread.currentThread());
    }

    /** Encerra, sem registrar no diário, o acesso que tenha ficado obtido na thread atual (limpeza entre testes). */
    public void releaseLeftoverOnCurrentThread() {
        if (threadsWithAccess.remove(Thread.currentThread())) {
            try {
                delegate.terminate();
            } catch (RuntimeException ignored) {
                // limpeza: a falha não é o que se verifica
            }
        }
    }

    /** Zera roteiro e contadores entre testes (o acesso real é encerrado por {@link #releaseLeftoverOnCurrentThread()}). */
    public void reset() {
        obtainScripts.clear();
        nextTerminateFailure = null;
        obtainCalls.set(0);
        terminateCalls.set(0);
        resetCalls.set(0);
    }
}
