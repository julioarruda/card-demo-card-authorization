// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.authorization.support;

import com.example.demo.dto.PurgeRunMessageDto;
import java.util.ArrayList;
import java.util.List;

/**
 * Diário, em ordem, das chamadas feitas à porta do banco do purge e à regra do purge e das mensagens mostradas, nos
 * testes de aceitação da feature 010-parametros-e-controle-do-purge-de-autorizacoes (plano, D-12): os testes verificam
 * com ele o rastreio logo antes de cada leitura e de cada expurgo (AC-11, AC-12) e que depois de
 * {@code CBPAUP0C ABENDING ...} só houve {@code abort()} (AC-30).
 *
 * <p>Seguro para várias threads; guarda os registros numa lista comum sincronizada, porque AC-17 faz dezenas de
 * milhares de registros.
 */
public class PurgeCallJournal {

    /** Tipos de registro. */
    public enum Call {
        /** {@code PendingAuthorizationPurgeStore.start}. */
        START,
        /** {@code PendingAuthorizationPurgeStore.readNextSummary} (detalhe: {@code after=<conta ou null>}). */
        READ_SUMMARY,
        /** {@code PendingAuthorizationPurgeStore.readNextDetail} (detalhe: {@code account=<conta>,after=<id ou null>}). */
        READ_DETAIL,
        /** {@code PendingAuthorizationPurgeStore.writeCheckpoint} (detalhe: {@code <identificador>|<conta>}). */
        WRITE_CHECKPOINT,
        /** {@code PendingAuthorizationPurgeStore.finish}. */
        FINISH,
        /** {@code PendingAuthorizationPurgeStore.abort}. */
        ABORT,
        /** {@code PendingAuthorizationPurgeRule.isDetailToPurge} (detalhe: a conta). */
        EVALUATE_DETAIL,
        /** {@code PendingAuthorizationPurgeRule.isSummaryToPurge} (detalhe: a conta). */
        EVALUATE_SUMMARY,
        /** {@code PendingAuthorizationPurgeRule.purgeDetail} (detalhe: a conta). */
        PURGE_DETAIL,
        /** {@code PendingAuthorizationPurgeRule.purgeSummary} (detalhe: a conta). */
        PURGE_SUMMARY,
        /** {@code PurgeRunLog.show} (detalhe: o tipo; a mensagem inteira em {@link Entry#message()}). */
        MESSAGE
    }

    /** Um registro do diário; {@code message} só existe nos registros de {@link Call#MESSAGE}. */
    public record Entry(long sequence, Call call, String detail, PurgeRunMessageDto message) {

        @Override
        public String toString() {
            return sequence + ":" + call + (detail == null ? "" : "(" + detail + ")");
        }
    }

    private final List<Entry> entries = new ArrayList<>();

    /** Registra uma chamada. */
    public synchronized void record(Call call, String detail) {
        entries.add(new Entry(entries.size() + 1L, call, detail, null));
    }

    /** Registra uma mensagem mostrada. */
    public synchronized void recordMessage(PurgeRunMessageDto message) {
        entries.add(new Entry(entries.size() + 1L, Call.MESSAGE, String.valueOf(message.getType()), message));
    }

    /** Todos os registros, em ordem (cópia). */
    public synchronized List<Entry> entries() {
        return List.copyOf(entries);
    }

    /** Os registros de um tipo, em ordem. */
    public List<Entry> entriesOf(Call call) {
        return entries().stream().filter(e -> e.call() == call).toList();
    }

    /** Quantos registros há de um tipo. */
    public int count(Call call) {
        return (int) entries().stream().filter(e -> e.call() == call).count();
    }

    /** Só os tipos de registro, em ordem. */
    public List<Call> calls() {
        return entries().stream().map(Entry::call).toList();
    }

    /** Os registros que vêm depois do registro dado (pela posição na lista de {@link #entries()}). */
    public List<Entry> after(Entry entry) {
        List<Entry> all = entries();
        return new ArrayList<>(all.subList((int) entry.sequence(), all.size()));
    }

    /** Esvazia o diário. */
    public synchronized void clear() {
        entries.clear();
    }
}
