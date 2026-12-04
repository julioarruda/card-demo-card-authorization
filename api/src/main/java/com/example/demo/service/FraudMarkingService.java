// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.Locale;

import org.springframework.stereotype.Service;

import com.example.demo.dto.FraudMarkingResponseDto;
import com.example.demo.dto.NormalizedFraudEventDto;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.FraudMarkingOutcome;
import com.example.demo.enums.FraudMarkingRejectionRule;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Marca (F) ou remove (R) a fraude de uma autorização no Registro de fraude (ENT-1) e responde na mesma chamada
 * (UC-1, API-1).
 *
 * <p>Um pedido, uma unidade:
 * <ul>
 *   <li>o {@link FraudMarkingRequestValidator} valida e normaliza sem tocar no banco; na primeira regra violada, a
 *       resposta é {@link FraudMarkingOutcome#INVALID_INPUT}, sem gravar nada e sem Registro de erro (BR-10, D-13);</li>
 *   <li>sem recusa, insere o registro inteiro pela porta {@link AuthorizationFraudStore}, com a data de relato do
 *       {@link Clock} → {@link FraudMarkingOutcome#ADDED} (BR-4, BR-6, D-8, D-12);</li>
 *   <li>se a chave (cartão, timestamp) já existe, inclusive quando outro pedido da mesma chave acabou de inserir,
 *       atualiza só o indicador de fraude e a data de relato → {@link FraudMarkingOutcome#UPDATED} (BR-7, AC-17);</li>
 *   <li>qualquer outra falha na inserção vira {@link FraudMarkingOutcome#INSERT_FAILED} e qualquer falha na
 *       atualização vira {@link FraudMarkingOutcome#UPDATE_FAILED}, com o código e o estado do armazenamento na
 *       mensagem (BR-9, D-7) e um único erro crítico D002 com a chave do erro (BR-12, D-13); nada é tentado de
 *       novo.</li>
 * </ul>
 *
 * <p>O serviço não abre transação: cada operação da porta confirma ou desfaz na sua própria transação, e o Registro
 * de erro é gravado na transação própria de {@link ErrorLogService}. Toda resposta traz o objeto JSON recebido, sem
 * alteração (BR-8). Nenhuma exceção sai de {@link #mark(String)}. O número do cartão nunca aparece em claro no log: o
 * serviço não registra o corpo do pedido nem a mensagem das exceções, e a chave do erro sai mascarada (D-14).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FraudMarkingService {

    /** Código quando o armazenamento não informa código numérico (D-7). */
    static final int NO_DATABASE_CODE = 0;

    /** Estado quando o armazenamento não informa SQLState: erro geral do padrão SQL (D-7). */
    static final String NO_SQL_STATE = "HY000";

    private static final String DATABASE_CODE_FORMAT = "%+06d";
    private static final int SQL_STATE_LENGTH = 5;
    private static final String STATE_SEPARATOR = ", STATE ";

    private final FraudMarkingRequestValidator validator;
    private final AuthorizationFraudStore fraudStore;
    private final ErrorLogService errorLogService;
    private final Clock clock;

    /**
     * Processa um pedido, como chegou.
     *
     * @param body corpo do pedido ({@code FraudMarkingRequest}); nulo, vazio ou que não é um objeto JSON é recusado
     * @return a resposta, com o resultado que dá o status HTTP; nunca nula
     */
    public FraudMarkingResponseDto mark(String body) {
        ObjectNode request = null;
        String errorKey = "";
        try {
            FraudMarkingRequestValidator.Result result = validator.validate(body);
            request = result.request();
            errorKey = result.errorKey();
            if (!result.isValid()) {
                return rejected(request, result.rejection());
            }
            return write(request, errorKey, result.normalized());
        } catch (RuntimeException e) {
            // Nunca deveria acontecer (o validador não lança e as falhas de gravação já viram D002). Responde como
            // falha de sistema, sem deixar a exceção sair. Só a classe da falha vai ao log: a mensagem pode trazer o
            // número do cartão.
            log.error("fraud_marking_unexpected_failure event_key={} exception={}", ErrorLogService.mask(errorKey),
                    e.getClass().getName());
            return writeFailed(FraudMarkingOutcome.INSERT_FAILED, request, errorKey,
                    FraudRecordWriteException.NO_SQL_STATE, e.getClass().getName());
        }
    }

    /** BR-10: recusa sem gravar nada e sem Registro de erro (D-13). */
    private static FraudMarkingResponseDto rejected(ObjectNode request, FraudMarkingRejectionRule rule) {
        return response(FraudMarkingOutcome.INVALID_INPUT,
                FraudMarkingOutcome.INVALID_INPUT.getMessage() + rule.getMessage(), request);
    }

    /** Inserção; chave duplicada vira a atualização de BR-7; outra falha vira INSERT_FAILED (D-8). */
    private FraudMarkingResponseDto write(ObjectNode request, String errorKey, NormalizedFraudEventDto event) {
        LocalDate fraudReportDate = LocalDate.now(clock);
        try {
            fraudStore.insert(AuthorizationFraudService.toRecord(event, fraudReportDate));
            return response(FraudMarkingOutcome.ADDED, FraudMarkingOutcome.ADDED.getMessage(), request);
        } catch (FraudRecordWriteException e) {
            if (!e.isDuplicateKey()) {
                return writeFailed(FraudMarkingOutcome.INSERT_FAILED, request, errorKey, e.getSqlState(),
                        e.getDatabaseCode());
            }
        } catch (RuntimeException e) {
            return writeFailed(FraudMarkingOutcome.INSERT_FAILED, request, errorKey,
                    FraudRecordWriteException.NO_SQL_STATE, e.getClass().getName());
        }
        return update(request, errorKey, event, fraudReportDate);
    }

    /** BR-7: só o indicador de fraude e a data de relato do registro da chave exata; uma única tentativa. */
    private FraudMarkingResponseDto update(ObjectNode request, String errorKey, NormalizedFraudEventDto event,
            LocalDate fraudReportDate) {
        try {
            fraudStore.updateFraudIndicator(event.getCardNumber(), event.getAuthTimestamp(), event.getAuthFraud(),
                    fraudReportDate);
            return response(FraudMarkingOutcome.UPDATED, FraudMarkingOutcome.UPDATED.getMessage(), request);
        } catch (FraudRecordWriteException e) {
            return writeFailed(FraudMarkingOutcome.UPDATE_FAILED, request, errorKey, e.getSqlState(),
                    e.getDatabaseCode());
        } catch (RuntimeException e) {
            return writeFailed(FraudMarkingOutcome.UPDATE_FAILED, request, errorKey,
                    FraudRecordWriteException.NO_SQL_STATE, e.getClass().getName());
        }
    }

    /**
     * BR-9, BR-12: a mensagem com o código e o estado do armazenamento e um único erro crítico D002, com a mesma
     * mensagem, o SQLState em {@code error_code_1}, o código do banco em {@code error_code_2} e a chave do erro.
     */
    private FraudMarkingResponseDto writeFailed(FraudMarkingOutcome outcome, ObjectNode request, String errorKey,
            String sqlState, String databaseCode) {
        String message = outcome.getMessage() + formatDatabaseCode(databaseCode) + STATE_SEPARATOR
                + formatSqlState(sqlState);
        recordError(errorKey, message, sqlState, databaseCode);
        return response(outcome, message, request);
    }

    /**
     * D-7: o código numérico do armazenamento com sinal e zeros à esquerda até 6 posições (-911 → "-00911"); sem
     * código numérico, zero ("+00000").
     */
    static String formatDatabaseCode(String databaseCode) {
        int code = NO_DATABASE_CODE;
        if (databaseCode != null) {
            try {
                code = Integer.parseInt(databaseCode.trim());
            } catch (NumberFormatException e) {
                code = NO_DATABASE_CODE;
            }
        }
        return String.format(Locale.ROOT, DATABASE_CODE_FORMAT, code);
    }

    /**
     * D-7: o SQLState em 5 caracteres (cortado ou completado com espaços); sem SQLState (nulo, vazio ou o valor
     * {@code JPA} da 004), "HY000".
     */
    static String formatSqlState(String sqlState) {
        if (sqlState == null || sqlState.isBlank() || FraudRecordWriteException.NO_SQL_STATE.equals(sqlState)) {
            return NO_SQL_STATE;
        }
        if (sqlState.length() >= SQL_STATE_LENGTH) {
            return sqlState.substring(0, SQL_STATE_LENGTH);
        }
        return String.format(Locale.ROOT, "%-" + SQL_STATE_LENGTH + "s", sqlState);
    }

    /** Grava o D002; se a própria gravação falha, só o log fica (a exceção não sai do serviço). */
    private void recordError(String errorKey, String message, String errorCode1, String errorCode2) {
        try {
            errorLogService.record(ErrorLocation.D002, errorKey, message, errorCode1, errorCode2);
        } catch (RuntimeException e) {
            log.error("error_log_write_failed location_code={} message=\"{}\" event_key={} exception={}",
                    ErrorLocation.D002.getCode(), message, ErrorLogService.mask(errorKey), e.getClass().getName());
        }
    }

    private static FraudMarkingResponseDto response(FraudMarkingOutcome outcome, String message, ObjectNode request) {
        return FraudMarkingResponseDto.builder()
                .status(outcome.getStatus())
                .message(message)
                .errorCode(outcome.getErrorCode())
                .request(request)
                .outcome(outcome)
                .build();
    }
}
