// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.authorization.support;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Diário, em ordem, das chamadas feitas aos substitutos das portas nos testes de aceitação da feature
 * 002-ciclo-de-processamento-de-requisicoes-de-autorizacao: abrir a fila, obter o acesso ao banco de
 * autorizações, ler, entregar uma solicitação, enviar a resposta, limpar entre unidades, fechar a fila e encerrar
 * o acesso.
 *
 * <p>Seguro para várias threads: cada registro leva um número de sequência global e o nome da thread que fez a
 * chamada, para os testes de ciclos simultâneos separarem o que é de cada ciclo.
 */
public class CycleCallJournal {

    /** Tipos de chamada registrados. */
    public enum Call {
        /** {@code RequestQueueConnector.open} (detalhe: nome da fila). */
        OPEN,
        /** {@code RequestQueueConnector.open} que falhou (detalhe: nome da fila). */
        OPEN_FAILED,
        /** {@code RequestQueueConnector.hasPendingRequests} (detalhe: nome da fila). */
        HAS_PENDING,
        /** {@code AuthorizationStoreAccess.obtain} (detalhe: {@code OBTAINED}, {@code ALREADY_OBTAINED} ou {@code FAILED}). */
        OBTAIN,
        /** {@code AuthorizationStoreAccess.terminate} (detalhe: {@code OK} ou {@code FAILED}). */
        TERMINATE,
        /** {@code AuthorizationStoreAccess.resetBetweenUnits}. */
        RESET,
        /** {@code RequestQueueConnection.receive} (detalhe: conexão, número da leitura e espera pedida). */
        RECEIVE,
        /** Uma leitura trouxe uma solicitação (detalhe: conexão e identificador de correlação). */
        DELIVER,
        /** Uma leitura não trouxe solicitação na espera (detalhe: conexão). */
        EMPTY,
        /** Uma leitura falhou (detalhe: conexão e os dois códigos). */
        READ_FAILED,
        /** {@code AuthorizationReplySender.send} (detalhe: identificador de correlação). */
        SEND,
        /** {@code RequestQueueConnection.close} (detalhe: conexão). */
        CLOSE
    }

    /** Um registro do diário. */
    public record Entry(long sequence, String thread, Call call, String detail) {

        @Override
        public String toString() {
            return sequence + ":" + call + (detail == null ? "" : "(" + detail + ")") + "@" + thread;
        }
    }

    private final AtomicLong sequence = new AtomicLong();
    private final List<Entry> entries = new CopyOnWriteArrayList<>();

    /** Registra uma chamada, na thread atual. */
    public void record(Call call, String detail) {
        // A sequência e a inclusão na lista ficam juntas para a ordem da lista ser a ordem das chamadas.
        synchronized (entries) {
            entries.add(new Entry(sequence.incrementAndGet(), Thread.currentThread().getName(), call, detail));
        }
    }

    /** Registra uma chamada sem detalhe. */
    public void record(Call call) {
        record(call, null);
    }

    /** Todos os registros, em ordem (cópia imutável). */
    public List<Entry> entries() {
        return List.copyOf(entries);
    }

    /** Só os tipos de chamada, em ordem. */
    public List<Call> calls() {
        return entries().stream().map(Entry::call).toList();
    }

    /** Os tipos de chamada, em ordem, considerando só os tipos dados. */
    public List<Call> callsAmong(Call... kinds) {
        List<Call> wanted = List.of(kinds);
        return entries().stream().map(Entry::call).filter(wanted::contains).toList();
    }

    /** Os registros de um tipo, em ordem. */
    public List<Entry> entriesOf(Call call) {
        return entries().stream().filter(e -> e.call() == call).toList();
    }

    /** Os registros feitos numa thread, em ordem. */
    public List<Entry> entriesOnThread(String thread) {
        return entries().stream().filter(e -> e.thread().equals(thread)).toList();
    }

    /** Posição (0 em diante) do primeiro registro do tipo dado, ou -1. */
    public int indexOfFirst(Call call) {
        List<Entry> all = entries();
        for (int i = 0; i < all.size(); i++) {
            if (all.get(i).call() == call) {
                return i;
            }
        }
        return -1;
    }

    /** Posição (0 em diante) do último registro do tipo dado, ou -1. */
    public int indexOfLast(Call call) {
        List<Entry> all = entries();
        for (int i = all.size() - 1; i >= 0; i--) {
            if (all.get(i).call() == call) {
                return i;
            }
        }
        return -1;
    }

    /** Esvazia o diário. */
    public void clear() {
        synchronized (entries) {
            entries.clear();
        }
    }
}
