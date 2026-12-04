// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.service;

import com.example.demo.dto.FraudRecordDto;
import com.example.demo.dto.FraudRecordPageDto;
import com.example.demo.dto.FraudRecordQueryErrorDto;
import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.enums.FraudRecordQueryRejection;
import com.example.demo.repository.AuthorizationFraudRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Consulta dos Registros de fraude de um cartão (operação {@code search-fraud-records}, API-1, UC-2): uma página de
 * até {@value #PAGE_SIZE} registros, do timestamp mais recente para o mais antigo, na ordem do índice
 * {@code pk_authorization_fraud_xauthfrd} (BR-7, BR-11).
 *
 * <p>O corpo é lido pelo leitor exato de {@link AuthorizationDataNormalizer}, e a validação segue esta ordem; a
 * primeira recusa é a da resposta (422), sem nenhuma leitura no banco:
 * <ol>
 *   <li>{@code card_number}: texto JSON com exatamente 16 caracteres, contados como code points, comparado como está,
 *       sem {@code trim} nem preenchimento (BR-4). Ausente, nulo, não texto, corpo nulo, vazio ou que não é objeto
 *       JSON → {@link FraudRecordQueryRejection#INVALID_CARD_NUMBER};</li>
 *   <li>{@code after_auth_timestamp}: ausente ou nulo é a primeira página; senão, texto no formato estrito
 *       {@code AAAA-MM-DDTHH:MM:SS.ffffffZ}, com data e hora existentes (D-11). Qualquer outro valor →
 *       {@link FraudRecordQueryRejection#INVALID_AFTER_AUTH_TIMESTAMP}.</li>
 * </ol>
 *
 * <p>A leitura é pelo repositório, numa transação só de leitura (D-4): a primeira página pelo cartão exato e a
 * continuação pelo cartão exato e {@code auth_timestamp} estritamente anterior ao informado. Nunca passa para outro
 * cartão nem grava nada. O tamanho da página é fixo (DEC-0160); o chamador não o escolhe.
 *
 * <p>O número do cartão nunca vai ao log: o serviço não registra o corpo, o cartão nem os registros lidos (NFR-3).
 */
@Service
@RequiredArgsConstructor
public class FraudRecordQueryService {

    /** Tamanho fixo da página (DEC-0160); é o limite das leituras {@code findTop5...} do repositório. */
    public static final int PAGE_SIZE = 5;

    /** Status HTTP da consulta atendida (página, inclusive vazia). */
    public static final int HTTP_OK = 200;

    /** Status HTTP da consulta recusada como inválida (constituição, plano). */
    public static final int HTTP_UNPROCESSABLE = 422;

    static final String CARD_NUMBER_FIELD = "card_number";
    static final String AFTER_AUTH_TIMESTAMP_FIELD = "after_auth_timestamp";

    /** Quantidade exata de caracteres do número do cartão (BR-4, BR-11). */
    private static final int CARD_NUMBER_LENGTH = 16;

    /** Forma exata do timestamp: só dígitos nas posições, 4 de ano e 6 de fração, sufixo Z (D-11). */
    private static final Pattern TIMESTAMP_SHAPE =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$");

    /**
     * Formato do timestamp na resposta e na continuação (D-11). {@link ResolverStyle#STRICT} recusa datas e horas
     * inexistentes (30 de fevereiro, 24:00:00) em vez de ajustá-las.
     */
    static final DateTimeFormatter TIMESTAMP_TEXT = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm:ss.SSSSSS'Z'", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);

    private final AuthorizationDataNormalizer normalizer;
    private final AuthorizationFraudRepository repository;

    /**
     * Atende uma consulta, como chegou.
     *
     * @param body corpo do pedido ({@code FraudRecordQueryRequest}); nulo, vazio ou que não é objeto JSON é recusado
     * @return a página (200) ou a recusa (422); nunca nulo
     */
    @Transactional(readOnly = true)
    public Result search(String body) {
        Optional<ObjectNode> request = normalizer.readObject(body);
        if (request.isEmpty()) {
            return Result.rejected(FraudRecordQueryRejection.INVALID_CARD_NUMBER);
        }

        String cardNumber = cardNumber(request.get());
        if (cardNumber == null) {
            return Result.rejected(FraudRecordQueryRejection.INVALID_CARD_NUMBER);
        }

        JsonNode afterNode = request.get().get(AFTER_AUTH_TIMESTAMP_FIELD);
        List<AuthorizationFraud> records;
        if (afterNode == null || afterNode.isNull()) {
            records = repository.findTop5ByCardNumberOrderByCardNumberAscAuthTimestampDesc(cardNumber);
        } else {
            LocalDateTime after = parseTimestamp(afterNode);
            if (after == null) {
                return Result.rejected(FraudRecordQueryRejection.INVALID_AFTER_AUTH_TIMESTAMP);
            }
            records = repository
                    .findTop5ByCardNumberAndAuthTimestampLessThanOrderByCardNumberAscAuthTimestampDesc(cardNumber,
                            after);
        }

        List<FraudRecordDto> page = records.stream().limit(PAGE_SIZE).map(FraudRecordQueryService::toDto).toList();
        return Result.page(new FraudRecordPageDto(page));
    }

    /** O cartão como recebido, se for texto com exatamente 16 caracteres (code points); senão nulo. */
    private static String cardNumber(ObjectNode request) {
        JsonNode node = request.get(CARD_NUMBER_FIELD);
        if (node == null || !node.isTextual()) {
            return null;
        }
        String cardNumber = node.textValue();
        return AuthorizationDataNormalizer.characters(cardNumber) == CARD_NUMBER_LENGTH ? cardNumber : null;
    }

    /**
     * O {@code after_auth_timestamp} lido no formato estrito de D-11, sem conversão de fuso (o valor já é UTC, BR-5);
     * nulo quando não é texto, não segue o formato ou não é uma data e hora existentes.
     */
    static LocalDateTime parseTimestamp(JsonNode node) {
        if (!node.isTextual()) {
            return null;
        }
        String text = node.textValue();
        if (!TIMESTAMP_SHAPE.matcher(text).matches()) {
            return null;
        }
        try {
            return LocalDateTime.parse(text, TIMESTAMP_TEXT);
        } catch (DateTimeParseException e) {
            return null;
        }
    }

    /** O registro na forma da resposta, com os 26 campos e o timestamp no formato de D-11. */
    static FraudRecordDto toDto(AuthorizationFraud record) {
        return FraudRecordDto.builder()
                .cardNumber(record.getCardNumber())
                .authTimestamp(TIMESTAMP_TEXT.format(record.getAuthTimestamp()))
                .authType(record.getAuthType())
                .cardExpiryDate(record.getCardExpiryDate())
                .messageType(record.getMessageType())
                .messageSource(record.getMessageSource())
                .authIdCode(record.getAuthIdCode())
                .authResponseCode(record.getAuthResponseCode())
                .authResponseReason(record.getAuthResponseReason())
                .processingCode(record.getProcessingCode())
                .transactionAmount(record.getTransactionAmount())
                .approvedAmount(record.getApprovedAmount())
                .merchantCategoryCode(record.getMerchantCategoryCode())
                .acquirerCountryCode(record.getAcquirerCountryCode())
                .merchantId(record.getMerchantId())
                .merchantName(record.getMerchantName())
                .merchantCity(record.getMerchantCity())
                .merchantState(record.getMerchantState())
                .merchantZip(record.getMerchantZip())
                .posEntryMode(record.getPosEntryMode())
                .transactionId(record.getTransactionId())
                .matchStatus(record.getMatchStatus())
                .authFraud(record.getAuthFraud())
                .fraudReportDate(record.getFraudReportDate())
                .accountId(record.getAccountId())
                .customerId(record.getCustomerId())
                .build();
    }

    /**
     * Resultado da consulta: a página atendida ou a recusa, exatamente um dos dois.
     *
     * @param page      a página (200); nula quando recusada
     * @param rejection a recusa (422); nula quando atendida
     */
    public record Result(FraudRecordPageDto page, FraudRecordQueryRejection rejection) {

        static Result page(FraudRecordPageDto page) {
            return new Result(page, null);
        }

        static Result rejected(FraudRecordQueryRejection rejection) {
            return new Result(null, rejection);
        }

        /** Verdadeiro quando a consulta foi recusada como inválida. */
        public boolean isRejected() {
            return rejection != null;
        }

        /** 200 para a página, 422 para a recusa. */
        public int httpStatus() {
            return isRejected() ? HTTP_UNPROCESSABLE : HTTP_OK;
        }

        /** O corpo da resposta: {@link FraudRecordPageDto} ou {@link FraudRecordQueryErrorDto}. */
        public Object body() {
            return isRejected() ? FraudRecordQueryErrorDto.of(rejection) : page;
        }
    }
}
