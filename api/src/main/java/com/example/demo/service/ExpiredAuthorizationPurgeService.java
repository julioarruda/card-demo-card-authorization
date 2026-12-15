// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.service;

import com.example.demo.dto.PurgeDetailDto;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.ResponseCode;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

/**
 * Purge das autorizações pendentes expiradas (spec 011, UC-1; plano, D-3, D-6, D-7 e D-8).
 *
 * <p>Percorre os Resumos de autorizações pendentes em ordem de conta e, para cada um, os seus Detalhes do mais antigo
 * para o mais novo, pela porta {@link PurgeStore}. Exclui cada detalhe com idade em dias corridos maior que o prazo
 * (BR-2, BR-3) e acumula o que deve ser subtraído do resumo (BR-5). No fim do resumo, exclui o resumo sem detalhes
 * restantes ou grava os totais ajustados (BR-6).
 *
 * <p>O trabalho fica numa transação programática por grupo de resumos, confirmada a cada grupo do tamanho da
 * frequência de confirmação e no fim dos dados (BR-7, BR-9). A cada número de confirmações de grupo igual à
 * frequência da mensagem de acompanhamento, grava um P007 (BR-10). Numa falha, desfaz a transação corrente, grava um
 * único erro crítico (P001 a P006) e a mensagem de término anormal (P008) e devolve 16 (BR-8).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ExpiredAuthorizationPurgeService {

    /** Código de retorno do fim normal (BR-7). */
    public static final int RETURN_CODE_NORMAL = 0;

    /** Código de retorno do término anormal (BR-8). */
    public static final int RETURN_CODE_ABEND = 16;

    private static final String SUMMARIES_READ = "summaries_read=";
    private static final String DETAILS_READ = "details_read=";

    private final PurgeStore store;
    private final PlatformTransactionManager transactionManager;
    private final ErrorLogService errorLogService;
    private final Clock clock;

    /**
     * Executa o purge uma vez.
     *
     * @param expiryDays               prazo de expiração em dias, como informado ({@code null} = não informado)
     * @param commitFrequency          frequência de confirmação em resumos, como informada
     * @param progressMessageFrequency frequência da mensagem de acompanhamento em confirmações, como informada
     * @return {@link #RETURN_CODE_NORMAL} ou {@link #RETURN_CODE_ABEND}
     */
    public int run(String expiryDays, String commitFrequency, String progressMessageFrequency) {
        return run(expiryDays, commitFrequency, progressMessageFrequency, null);
    }

    /**
     * Executa o purge uma vez com os quatro parâmetros de entrada (feature 015, D-6).
     *
     * @param debugFlag indicador de depuração, como informado ({@code null} = não informado); só "Y" liga
     * @return {@link #RETURN_CODE_NORMAL} ou {@link #RETURN_CODE_ABEND}
     */
    public int run(String expiryDays, String commitFrequency, String progressMessageFrequency, String debugFlag) {
        PurgeParameters parameters =
                PurgeParameters.resolve(expiryDays, commitFrequency, progressMessageFrequency, debugFlag);
        LocalDate today = LocalDate.now(clock);
        return new Execution(parameters, today).run();
    }

    /** O estado de uma execução: contadores da execução inteira, conta corrente e a transação do grupo. */
    private final class Execution {

        private final PurgeParameters parameters;
        private final LocalDate today;

        /** Resumos lidos com sucesso desde o início (CLM-0319). */
        private int summariesRead;
        /** Detalhes lidos com sucesso desde o início (CLM-0323, DEC-0034). */
        private int detailsRead;
        /** Conta do último resumo lido com sucesso; {@code null} antes do primeiro. */
        private Long lastAccountId;
        /** Confirmações de grupo desde a última mensagem de acompanhamento (D-7). */
        private int commitsSinceProgressMessage;
        /** A operação em curso: o código do erro se ela falhar (D-8). */
        private ErrorLocation step;
        /** A transação do grupo corrente. */
        private TransactionStatus transaction;

        Execution(PurgeParameters parameters, LocalDate today) {
            this.parameters = parameters;
            this.today = today;
        }

        int run() {
            transaction = transactionManager.getTransaction(new DefaultTransactionDefinition());
            try {
                int summariesInGroup = 0;
                while (true) {
                    step = ErrorLocation.P001;
                    debug("purge_debug step=summary_read");
                    Optional<Long> next = store.readNextSummary(lastAccountId);
                    if (next.isEmpty()) {
                        break;
                    }
                    long accountId = next.get();
                    summariesRead++;
                    lastAccountId = accountId;

                    purgeSummary(accountId);

                    summariesInGroup++;
                    if (summariesInGroup >= parameters.commitFrequency()) {
                        commit();
                        summariesInGroup = 0;
                        countCommitForProgressMessage();
                        transaction = transactionManager.getTransaction(new DefaultTransactionDefinition());
                    }
                }
                // Fim dos dados (BR-7): confirma o que falta; não conta para a mensagem de acompanhamento (D-6).
                commit();
                return RETURN_CODE_NORMAL;
            } catch (RuntimeException failure) {
                rollback();
                recordFailure(failure);
                record(ErrorLocation.P008, null, null, null);
                return RETURN_CODE_ABEND;
            }
        }

        /** Avalia todos os detalhes da conta, exclui os expirados e, no fim, exclui ou ajusta o resumo (D-3). */
        private void purgeSummary(long accountId) {
            int read = 0;
            int deleted = 0;
            int approvedCount = 0;
            BigDecimal approvedAmount = BigDecimal.ZERO;
            int declinedCount = 0;
            BigDecimal declinedAmount = BigDecimal.ZERO;

            PurgeDetailDto previous = null;
            while (true) {
                step = ErrorLocation.P002;
                debug("purge_debug step=detail_read");
                Optional<PurgeDetailDto> next = store.readNextDetail(accountId, previous);
                if (next.isEmpty()) {
                    break;
                }
                PurgeDetailDto detail = next.get();
                detailsRead++;
                read++;

                if (isExpired(detail)) {
                    step = ErrorLocation.P003;
                    debug("purge_debug step=detail_delete account_id={}", accountId);
                    store.deleteDetail(detail.getId());
                    deleted++;
                    if (ResponseCode.APPROVED.getCode().equals(detail.getAuthResponseCode())) {
                        approvedCount++;
                        approvedAmount = approvedAmount.add(detail.getApprovedAmount());
                    } else {
                        declinedCount++;
                        declinedAmount = declinedAmount.add(detail.getTransactionAmount());
                    }
                }
                previous = detail;
            }

            if (deleted == read) {
                // Nenhum detalhe restante, inclusive sem nenhum detalhe lido (BR-6, AC-9): exclui, sem aviso.
                step = ErrorLocation.P005;
                debug("purge_debug step=summary_delete account_id={}", accountId);
                store.deleteSummary(accountId);
            } else if (deleted > 0) {
                step = ErrorLocation.P004;
                store.subtractTotals(accountId, approvedCount, approvedAmount, declinedCount, declinedAmount);
            }
        }

        /** Idade em dias corridos, sem a hora (BR-2), estritamente maior que o prazo (BR-3). */
        private boolean isExpired(PurgeDetailDto detail) {
            return ChronoUnit.DAYS.between(detail.getAuthorizationDate(), today) > parameters.expiryDays();
        }

        /**
         * Feature 015 (BR-4, D-3 a D-5): com o indicador ligado, uma linha de depuração no nível INFO, só com a etapa
         * e, nas exclusões, o ID da conta. Nada vai para o Registro de erro.
         */
        private void debug(String message, Object... arguments) {
            if (parameters.debugEnabled()) {
                log.info(message, arguments);
            }
        }

        private void commit() {
            step = ErrorLocation.P006;
            transactionManager.commit(transaction);
        }

        /** D-7: cada confirmação de grupo soma 1; na frequência, um P007 e a contagem volta a zero. */
        private void countCommitForProgressMessage() {
            commitsSinceProgressMessage++;
            if (commitsSinceProgressMessage >= parameters.progressMessageFrequency()) {
                commitsSinceProgressMessage = 0;
                record(ErrorLocation.P007, accountKey(lastAccountId), null, SUMMARIES_READ + summariesRead);
            }
        }

        /** Desfaz a transação corrente, se o {@code commit} que falhou já não a desfez. */
        private void rollback() {
            if (transaction == null || transaction.isCompleted()) {
                return;
            }
            try {
                transactionManager.rollback(transaction);
            } catch (RuntimeException e) {
                log.error("purge_rollback_failed account_id={} detail={}", accountKey(lastAccountId),
                        ScreenFraudMarkingException.detailOf(e));
            }
        }

        /** Um único P001 a P006 com a conta e o total da tabela "Data model" do plano (D-8). */
        private void recordFailure(RuntimeException failure) {
            String technicalDescription = ScreenFraudMarkingException.detailOf(failure);
            switch (step) {
                case P001, P006 -> record(step, accountKey(lastAccountId), technicalDescription,
                        SUMMARIES_READ + summariesRead);
                case P002 -> record(step, accountKey(lastAccountId), technicalDescription,
                        DETAILS_READ + detailsRead);
                default -> record(step, accountKey(lastAccountId), technicalDescription, null);
            }
        }

        /** Grava no Registro de erro; se a própria gravação falha, só o log fica, sem a mensagem da exceção. */
        private void record(ErrorLocation location, String eventKey, String errorCode1, String errorCode2) {
            try {
                errorLogService.record(location, eventKey, errorCode1, errorCode2);
            } catch (RuntimeException e) {
                log.error("error_log_write_failed location_code={} error_code_1={} error_code_2={} event_key={} "
                        + "write_exception={}", location.getCode(), errorCode1, errorCode2, eventKey,
                        e.getClass().getSimpleName());
            }
        }

        private static String accountKey(Long accountId) {
            return accountId == null ? "" : String.valueOf(accountId);
        }
    }
}
