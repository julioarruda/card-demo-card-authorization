// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.PurgeCountersDto;
import com.example.demo.dto.PurgeParametersDto;
import com.example.demo.dto.PurgeRunContextDto;
import com.example.demo.dto.PurgeRunMessageDto;
import com.example.demo.dto.PurgeRunResultDto;
import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.enums.PurgeMessageType;
import com.example.demo.enums.PurgeStoreStatus;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * Uma execução do purge de autorizações (UC-1; plano, D-5 a D-10), síncrona, com término 0 ou 16.
 *
 * <p>Os parâmetros efetivos e a data de referência são determinados uma única vez, no início (BR-1, BR-6); os
 * contadores e o identificador do checkpoint começam em zero em cada execução (BR-9, BR-11). Diante de um resultado
 * inesperado do banco, de um expurgo sem sucesso ou de uma falha de checkpoint, a execução mostra o diagnóstico de
 * BR-13, depois {@code CBPAUP0C ABENDING ...}, desfaz o trabalho não confirmado e termina com 16, sem nenhuma outra
 * operação (AC-30).
 */
@Service
@RequiredArgsConstructor
public class AuthorizationPurgeService {

    /** Código de término do fim normal (BR-14). */
    static final int EXIT_NORMAL = 0;

    /** Código de término com falha (BR-13, NFR-5). */
    static final int EXIT_ABEND = 16;

    /** Mensagem mostrada depois de todo diagnóstico de término com falha (BR-13). */
    static final String ABENDING_TEXT = "CBPAUP0C ABENDING ...";

    /** O contador do identificador do checkpoint vai de 0 a 9999 e, depois de 9999, volta a 0 (BR-9). */
    private static final int CHECKPOINT_ID_COUNTER_LIMIT = 10_000;

    private final AuthorizationProperties properties;
    private final PurgeParametersResolver parametersResolver;
    private final PendingAuthorizationPurgeStore store;
    private final PendingAuthorizationPurgeRule rule;
    private final PurgeRunLog runLog;
    private final Clock clock;

    /**
     * Executa o purge uma vez.
     *
     * @return o código de término, os parâmetros efetivos, a data de referência e os contadores
     */
    public PurgeRunResultDto runPurge() {
        PurgeParametersDto parameters = parametersResolver.resolve(properties.getPurgeExpiryDays(),
                properties.getPurgeCheckpointFrequency(), properties.getPurgeCheckpointDisplayFrequency(),
                properties.getPurgeDebug());
        LocalDate referenceDate = LocalDate.now(clock);
        PurgeRunContextDto context = new PurgeRunContextDto(parameters.getExpiryDays(), referenceDate);
        PurgeCountersDto counters = new PurgeCountersDto();

        int exitCode = execute(parameters, context, counters);
        return new PurgeRunResultDto(exitCode, parameters, referenceDate, counters);
    }

    /** Percorre os resumos a partir da retomada até o fim dos dados ou a primeira falha (D-10). */
    private int execute(PurgeParametersDto parameters, PurgeRunContextDto context, PurgeCountersDto counters) {
        PurgeStoreResultDto<Long> started = store.start();
        if (started.getStatus() != PurgeStoreStatus.SUCCESS) {
            // falha ao abrir a execução = falha da leitura do primeiro resumo (D-7, AC-29)
            return abend(summaryReadFailure(started.getResultCode(), null, counters));
        }
        Long afterAccountId = started.getRecord();
        Long lastAccountId = null;

        while (true) {
            trace(parameters, "DEBUG READ NEXT AUTH SUMMARY", null);
            PurgeStoreResultDto<PendingAuthorizationSummary> read = store.readNextSummary(afterAccountId);
            if (read.getStatus() == PurgeStoreStatus.END_OF_DATA) {
                return finish(lastAccountId, counters);
            }
            if (read.getStatus() != PurgeStoreStatus.RECORD_READ) {
                return abend(summaryReadFailure(read.getResultCode(), lastAccountId, counters));
            }
            PendingAuthorizationSummary summary = read.getRecord();
            lastAccountId = summary.getAccountId();
            afterAccountId = lastAccountId;
            counters.setSummariesRead(counters.getSummariesRead() + 1);
            counters.setSummariesSinceCheckpoint(counters.getSummariesSinceCheckpoint() + 1);

            PurgeRunMessageDto failure = processSummary(summary, parameters, context, counters);
            if (failure == null && counters.getSummariesSinceCheckpoint() >= parameters.getCheckpointFrequency()) {
                failure = checkpoint(lastAccountId, parameters, counters);
            }
            if (failure != null) {
                return abend(failure);
            }
        }
    }

    /**
     * Lê os detalhes do resumo até "não há mais detalhes" ou "fim dos dados", passando cada um pela regra, e depois
     * passa o resumo pela regra (D-8).
     *
     * @return o diagnóstico da falha, ou {@code null} se o resumo foi processado
     */
    private PurgeRunMessageDto processSummary(PendingAuthorizationSummary summary, PurgeParametersDto parameters,
            PurgeRunContextDto context, PurgeCountersDto counters) {
        Long accountId = summary.getAccountId();
        Long afterDetailId = null;
        while (true) {
            trace(parameters, "DEBUG READ NEXT AUTH DETAIL", null);
            PurgeStoreResultDto<PendingAuthorizationDetail> read = store.readNextDetail(accountId, afterDetailId);
            if (read.getStatus() == PurgeStoreStatus.NO_MORE_DETAILS
                    || read.getStatus() == PurgeStoreStatus.END_OF_DATA) {
                break;
            }
            if (read.getStatus() != PurgeStoreStatus.RECORD_READ) {
                return error("AUTH DETAIL READ FAILED RESULT " + read.getResultCode() + " ACCOUNT ID "
                        + account(accountId) + " DETAILS READ " + counters.getDetailsRead(), accountId,
                        read.getResultCode(), counters.getDetailsRead());
            }
            PendingAuthorizationDetail detail = read.getRecord();
            afterDetailId = detail.getId();
            counters.setDetailsRead(counters.getDetailsRead() + 1);

            if (rule.isDetailToPurge(detail, context)) {
                Long detailAccountId = detail.getAccountId();
                trace(parameters, "DEBUG PURGE AUTH DETAIL ACCOUNT ID " + account(detailAccountId), detailAccountId);
                PurgeStoreResultDto<Void> purged = rule.purgeDetail(detail);
                if (purged.getStatus() != PurgeStoreStatus.SUCCESS) {
                    return error("AUTH DETAIL PURGE FAILED RESULT " + purged.getResultCode() + " ACCOUNT ID "
                            + account(detailAccountId), detailAccountId, purged.getResultCode(), null);
                }
                counters.setDetailsPurged(counters.getDetailsPurged() + 1);
            }
        }

        if (rule.isSummaryToPurge(summary, context)) {
            trace(parameters, "DEBUG PURGE AUTH SUMMARY ACCOUNT ID " + account(accountId), accountId);
            PurgeStoreResultDto<Void> purged = rule.purgeSummary(summary);
            if (purged.getStatus() != PurgeStoreStatus.SUCCESS) {
                return error("AUTH SUMMARY PURGE FAILED RESULT " + purged.getResultCode() + " ACCOUNT ID "
                        + account(accountId), accountId, purged.getResultCode(), null);
            }
            counters.setSummariesPurged(counters.getSummariesPurged() + 1);
        }
        return null;
    }

    /**
     * Grava o checkpoint {@code RMAD%04d} com a conta do resumo corrente; com sucesso, avança o identificador (9999 →
     * 0000), zera os resumos desde o último checkpoint e mostra a mensagem de sucesso quando os checkpoints desde a
     * última atingem a frequência de exibição, com ou sem debug (BR-7, BR-9, BR-10).
     *
     * @return o diagnóstico da falha, ou {@code null} se o checkpoint foi gravado
     */
    private PurgeRunMessageDto checkpoint(Long accountId, PurgeParametersDto parameters, PurgeCountersDto counters) {
        String checkpointId = String.format("RMAD%04d", counters.getCheckpointIdCounter());
        PurgeStoreResultDto<Void> written = store.writeCheckpoint(checkpointId, accountId, LocalDateTime.now(clock));
        if (written.getStatus() != PurgeStoreStatus.SUCCESS) {
            return checkpointFailure(written.getResultCode(), accountId, counters);
        }
        counters.setCheckpointIdCounter((counters.getCheckpointIdCounter() + 1) % CHECKPOINT_ID_COUNTER_LIMIT);
        counters.setSummariesSinceCheckpoint(0);
        counters.setCheckpointsSinceMessage(counters.getCheckpointsSinceMessage() + 1);
        if (counters.getCheckpointsSinceMessage() >= parameters.getCheckpointDisplayFrequency()) {
            runLog.show(new PurgeRunMessageDto(PurgeMessageType.CHECKPOINT_SUCCESS,
                    "CHKP SUCCESS AUTH COUNT " + counters.getSummariesRead() + " ACCOUNT ID " + account(accountId),
                    accountId, null, counters.getSummariesRead()));
            counters.setCheckpointsSinceMessage(0);
        }
        return null;
    }

    /**
     * Fim dos dados: confirma o trabalho ainda não confirmado, sem checkpoint "RMAD" e sem mensagem de totais (BR-14,
     * DEC-0188, DEC-0189); uma falha da confirmação segue BR-13 como falha de checkpoint (D-10).
     */
    private int finish(Long lastAccountId, PurgeCountersDto counters) {
        PurgeStoreResultDto<Void> finished = store.finish();
        if (finished.getStatus() != PurgeStoreStatus.SUCCESS) {
            return abend(checkpointFailure(finished.getResultCode(), lastAccountId, counters));
        }
        return EXIT_NORMAL;
    }

    /** Mostra o diagnóstico e {@code CBPAUP0C ABENDING ...}, desfaz o trabalho não confirmado e devolve 16 (BR-13). */
    private int abend(PurgeRunMessageDto diagnostic) {
        runLog.show(diagnostic);
        runLog.show(new PurgeRunMessageDto(PurgeMessageType.ERROR, ABENDING_TEXT, null, null, null));
        store.abort();
        return EXIT_ABEND;
    }

    /** Diagnóstico da leitura de resumo: código, conta do último resumo lido e total de resumos lidos (BR-13). */
    private static PurgeRunMessageDto summaryReadFailure(String resultCode, Long lastAccountId,
            PurgeCountersDto counters) {
        return error("AUTH SUMMARY READ FAILED RESULT " + resultCode + " ACCOUNT ID " + account(lastAccountId)
                + " SUMMARIES READ " + counters.getSummariesRead(), lastAccountId, resultCode,
                counters.getSummariesRead());
    }

    /** Diagnóstico da falha de checkpoint: causa, total de resumos lidos e conta do resumo corrente (BR-13). */
    private static PurgeRunMessageDto checkpointFailure(String resultCode, Long accountId, PurgeCountersDto counters) {
        return error("CHKP FAILED RESULT " + resultCode + " REC COUNT " + counters.getSummariesRead()
                + " ACCOUNT ID " + account(accountId), accountId, resultCode, counters.getSummariesRead());
    }

    private static PurgeRunMessageDto error(String text, Long accountId, String resultCode, Long count) {
        return new PurgeRunMessageDto(PurgeMessageType.ERROR, text, accountId, resultCode, count);
    }

    /** Mostra a mensagem de rastreio só com o debug efetivo ligado (BR-5). */
    private void trace(PurgeParametersDto parameters, String text, Long accountId) {
        if (parameters.isDebug()) {
            runLog.show(new PurgeRunMessageDto(PurgeMessageType.TRACE, text, accountId, null, null));
        }
    }

    /** O ID da conta como aparece no texto das mensagens: 11 dígitos com zeros à esquerda; sem conta, zeros. */
    private static String account(Long accountId) {
        return String.format("%011d", accountId == null ? 0L : accountId);
    }
}
