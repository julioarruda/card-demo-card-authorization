// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.service;

import java.time.Clock;
import java.time.LocalDate;

import org.springframework.stereotype.Service;

import com.example.demo.dto.NormalizedFraudEventDto;
import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.FraudRejectionRule;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Registra um evento de autorização com indicadores de fraude (EVT-1) no Registro de fraude (ENT-1).
 *
 * <p>Um evento, uma unidade: o {@link FraudEventNormalizer} normaliza e valida sem tocar no banco; na primeira regra
 * violada, grava um único aviso A006 com a mensagem da regra, o campo em {@code error_code_1} e a chave do evento, e
 * termina sem tocar em {@code authorization_fraud} (BR-12). Sem rejeição, insere o registro inteiro pela porta
 * {@link AuthorizationFraudStore}, com a data de relato do {@link Clock} (BR-11, D-12); se a chave já existe
 * (inclusive quando outro evento da mesma chave acabou de inserir), atualiza só o indicador de fraude e a data de
 * relato (BR-13, D-10). Qualquer outra falha na inserção ou na atualização grava um único erro crítico D001 com
 * "FRAUD RECORD INSERT FAILED" ou "FRAUD RECORD UPDATE FAILED", o SQLState e o código do banco (BR-15, D-11).
 *
 * <p>O serviço não abre transação: cada operação da porta confirma ou desfaz na sua própria transação, e o Registro
 * de erro é gravado na transação própria de {@link ErrorLogService}. Nenhuma exceção sai de {@link #register(String)}:
 * o adaptador da fila não reentrega o evento (D-2, D-11). O número do cartão nunca aparece em claro no log (D-13).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthorizationFraudService {

    static final String INSERT_FAILED_MESSAGE = "FRAUD RECORD INSERT FAILED";
    static final String UPDATE_FAILED_MESSAGE = "FRAUD RECORD UPDATE FAILED";

    private final FraudEventNormalizer normalizer;
    private final AuthorizationFraudStore fraudStore;
    private final ErrorLogService errorLogService;
    private final Clock clock;

    /**
     * Registra um evento, como chegou da fila.
     *
     * @param body corpo JSON do evento ({@code FraudAuthorizationEvent}); nulo ou inválido é rejeitado (D-4)
     */
    public void register(String body) {
        String eventKey = "";
        try {
            FraudEventNormalizer.Result result = normalizer.normalize(body);
            eventKey = result.eventKey();
            if (!result.isValid()) {
                reject(eventKey, result.rejection());
                return;
            }
            write(eventKey, result.event());
        } catch (RuntimeException e) {
            // Nunca deveria acontecer (o normalizador não lança e as falhas de gravação já viram D001); o evento não
            // é reentregue. Só a classe da falha vai ao log: a mensagem pode trazer o número do cartão.
            log.error("fraud_event_unexpected_failure event_key={} exception={}", ErrorLogService.mask(eventKey),
                    e.getClass().getName());
        }
    }

    /** BR-12: um único aviso A006, com a mensagem da regra e o campo violado; nada é gravado no Registro de fraude. */
    private void reject(String eventKey, FraudRejectionRule rule) {
        recordError(ErrorLocation.A006, eventKey, rule.getMessage(), rule.getField(), null);
    }

    /** Inserção; chave duplicada vira a atualização de BR-13; outra falha vira D001 (D-10, D-11). */
    private void write(String eventKey, NormalizedFraudEventDto event) {
        LocalDate fraudReportDate = LocalDate.now(clock);
        try {
            fraudStore.insert(toRecord(event, fraudReportDate));
            return;
        } catch (FraudRecordWriteException e) {
            if (!e.isDuplicateKey()) {
                writeFailed(eventKey, INSERT_FAILED_MESSAGE, e.getSqlState(), e.getDatabaseCode());
                return;
            }
        } catch (RuntimeException e) {
            writeFailed(eventKey, INSERT_FAILED_MESSAGE, FraudRecordWriteException.NO_SQL_STATE,
                    e.getClass().getName());
            return;
        }
        update(eventKey, event, fraudReportDate);
    }

    /** BR-13: só o indicador de fraude e a data de relato do registro da chave exata. */
    private void update(String eventKey, NormalizedFraudEventDto event, LocalDate fraudReportDate) {
        try {
            fraudStore.updateFraudIndicator(event.getCardNumber(), event.getAuthTimestamp(), event.getAuthFraud(),
                    fraudReportDate);
        } catch (FraudRecordWriteException e) {
            writeFailed(eventKey, UPDATE_FAILED_MESSAGE, e.getSqlState(), e.getDatabaseCode());
        } catch (RuntimeException e) {
            writeFailed(eventKey, UPDATE_FAILED_MESSAGE, FraudRecordWriteException.NO_SQL_STATE,
                    e.getClass().getName());
        }
    }

    /** BR-15: um único erro crítico D001, com SQLState e código do banco. */
    private void writeFailed(String eventKey, String message, String sqlState, String databaseCode) {
        recordError(ErrorLocation.D001, eventKey, message, sqlState, databaseCode);
    }

    /** Grava o Registro de erro; se a própria gravação falha, só o log fica (a exceção não sai do serviço). */
    private void recordError(ErrorLocation location, String eventKey, String message, String errorCode1,
            String errorCode2) {
        try {
            errorLogService.record(location, eventKey, message, errorCode1, errorCode2);
        } catch (RuntimeException e) {
            log.error("error_log_write_failed location_code={} message=\"{}\" event_key={} exception={}",
                    location.getCode(), message, ErrorLogService.mask(eventKey), e.getClass().getName());
        }
    }

    /**
     * O registro inteiro, com as 23 colunas do evento normalizado e a data de relato do sistema (BR-11). Visível no
     * pacote para ser reaproveitado pela marcação de fraude da 005.
     */
    static AuthorizationFraud toRecord(NormalizedFraudEventDto event, LocalDate fraudReportDate) {
        AuthorizationFraud record = new AuthorizationFraud();
        record.setCardNumber(event.getCardNumber());
        record.setAuthTimestamp(event.getAuthTimestamp());
        record.setAuthType(event.getAuthType());
        record.setCardExpiryDate(event.getCardExpiryDate());
        record.setMessageType(event.getMessageType());
        record.setMessageSource(event.getMessageSource());
        record.setAuthIdCode(event.getAuthIdCode());
        record.setAuthResponseReason(event.getAuthResponseReason());
        record.setProcessingCode(event.getProcessingCode());
        record.setMerchantCategoryCode(event.getMerchantCategoryCode());
        record.setAcquirerCountryCode(event.getAcquirerCountryCode());
        record.setPosEntryMode(event.getPosEntryMode());
        record.setMerchantId(event.getMerchantId());
        record.setMerchantName(event.getMerchantName());
        record.setMerchantCity(event.getMerchantCity());
        record.setMerchantState(event.getMerchantState());
        record.setMerchantZip(event.getMerchantZip());
        record.setTransactionId(event.getTransactionId());
        record.setTransactionAmount(event.getTransactionAmount());
        record.setApprovedAmount(event.getApprovedAmount());
        record.setAuthResponseCode(event.getAuthResponseCode());
        record.setMatchStatus(event.getMatchStatus());
        record.setAuthFraud(event.getAuthFraud());
        record.setFraudReportDate(fraudReportDate);
        record.setAccountId(event.getAccountId());
        record.setCustomerId(event.getCustomerId());
        return record;
    }
}
