// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.authorization.support;

import com.example.demo.dto.PurgeRunMessageDto;
import com.example.demo.enums.PurgeMessageType;
import com.example.demo.service.PurgeRunLog;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Substituto da porta {@link PurgeRunLog} para os testes de aceitação da feature
 * 010-parametros-e-controle-do-purge-de-autorizacoes (plano, D-12): guarda as mensagens mostradas, em ordem, e as
 * registra também no {@link PurgeCallJournal}. Não escreve em log nenhum.
 */
public class RecordingPurgeRunLog implements PurgeRunLog {

    /** Início do texto da mensagem de término com falha (BR-13). */
    public static final String ABENDING_PREFIX = "CBPAUP0C ABENDING";

    private final PurgeCallJournal journal;
    private final List<PurgeRunMessageDto> messages = new ArrayList<>();

    /** @param journal o diário em que as mensagens também são registradas */
    public RecordingPurgeRunLog(PurgeCallJournal journal) {
        this.journal = Objects.requireNonNull(journal, "journal");
    }

    @Override
    public synchronized void show(PurgeRunMessageDto message) {
        messages.add(message);
        journal.recordMessage(message);
    }

    /** Todas as mensagens mostradas, em ordem (cópia). */
    public synchronized List<PurgeRunMessageDto> messages() {
        return List.copyOf(messages);
    }

    /** As mensagens de um tipo, em ordem. */
    public List<PurgeRunMessageDto> messagesOf(PurgeMessageType type) {
        return messages().stream().filter(m -> m.getType() == type).toList();
    }

    /** As mensagens de erro de diagnóstico: de tipo {@code ERROR}, sem a mensagem {@code CBPAUP0C ABENDING ...}. */
    public List<PurgeRunMessageDto> diagnostics() {
        return messagesOf(PurgeMessageType.ERROR).stream().filter(m -> !isAbending(m)).toList();
    }

    /** As mensagens {@code CBPAUP0C ABENDING ...}. */
    public List<PurgeRunMessageDto> abendings() {
        return messagesOf(PurgeMessageType.ERROR).stream().filter(RecordingPurgeRunLog::isAbending).toList();
    }

    /** Se a mensagem é a {@code CBPAUP0C ABENDING ...}. */
    public static boolean isAbending(PurgeRunMessageDto message) {
        return message.getType() == PurgeMessageType.ERROR && message.getText() != null
                && message.getText().startsWith(ABENDING_PREFIX);
    }

    /** Esquece as mensagens; chamado antes de cada teste. */
    public synchronized void reset() {
        messages.clear();
    }
}
