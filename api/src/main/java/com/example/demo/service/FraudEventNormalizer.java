// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.service;

import com.example.demo.dto.NormalizedFraudEventDto;
import com.example.demo.enums.FraudRejectionRule;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Lê, normaliza e valida o evento de autorização com indicadores de fraude (EVT-1, {@code FraudAuthorizationEvent}),
 * sem tocar no banco (BR-2 a BR-10, NFR-3).
 *
 * <p>Avalia na ordem do UC-1 e para na primeira {@link FraudRejectionRule} violada (BR-12): cartão e timestamp
 * presentes, cartão com 16 caracteres, timestamp ({@link AuthTimestampParser}), ID da transação, valores, conta,
 * cliente e modo de entrada. O resultado traz sempre a chave do evento, {@code <cartão como recebido>|<timestamp como
 * recebido>} (ausente ou nulo é vazio; corpo que não é objeto JSON dá {@code "|"}).
 *
 * <p>O JSON é lido por um leitor próprio, com decimais exatos ({@code BigDecimal}/{@code BigInteger}, sem ponto
 * flutuante e sem descartar zeros à direita); o {@code ObjectMapper} da aplicação não muda (D-3, D-4). O valor de um
 * campo "como recebido" é o texto do valor JSON: texto sem {@code trim}; número ou booleano pelo seu texto (D-4).
 * A data de relato do evento ({@code fraud_report_date}) não é lida (BR-11).
 *
 * <p>O normalizador é puro: não usa o relógio e nunca lança por conteúdo do corpo.
 */
@Component
public class FraudEventNormalizer {

    /** Leitor só deste evento: decimais exatos, sem ponto flutuante (D-3). */
    private static final ObjectMapper EVENT_READER = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false)
            .build();

    private static final String KEY_SEPARATOR = "|";

    private static final int CARD_NUMBER_LENGTH = 16;
    private static final int AUTH_TYPE_LENGTH = 4;
    private static final int CARD_EXPIRY_DATE_LENGTH = 4;
    private static final int ACQUIRER_COUNTRY_CODE_LENGTH = 3;
    private static final int MERCHANT_ID_LENGTH = 15;
    private static final int MERCHANT_NAME_MAX_LENGTH = 22;
    private static final int MERCHANT_ZIP_LENGTH = 9;
    private static final int TRANSACTION_ID_LENGTH = 15;

    private static final int AMOUNT_SCALE = 2;
    private static final BigDecimal ZERO_AMOUNT = BigDecimal.ZERO.setScale(AMOUNT_SCALE);
    /** Abaixo de meio centavo, o valor arredondado é zero. */
    private static final BigDecimal HALF_CENT = new BigDecimal("0.005");
    /**
     * Valores com mais dígitos inteiros que isto não cabem em {@code numeric(12,2)} e não são reescalados (evita
     * expandir um expoente enorme); a gravação os recusa como falha técnica (plano, Risks).
     */
    private static final int MAX_AMOUNT_INTEGER_DIGITS = 100;

    private static final BigInteger MAX_ACCOUNT_ID = new BigInteger("99999999999");
    private static final BigInteger MAX_CUSTOMER_ID = new BigInteger("999999999");

    private static final BigInteger MIN_POS_ENTRY_MODE = BigInteger.valueOf(Short.MIN_VALUE);
    private static final BigInteger MAX_POS_ENTRY_MODE = BigInteger.valueOf(Short.MAX_VALUE);
    private static final Pattern INTEGER_TEXT = Pattern.compile("^[+-]?[0-9]+$");

    private static final String YES = "Y";
    private static final String NO = "N";
    /** Valores do indicador de fraude que viram "Y", por comparação exata (BR-9, D-9). */
    private static final Set<String> AUTH_FRAUD_YES =
            Set.of("Y", "y", "Flagged", "FRAUD", "true", "TRUE", "1", "yes", "F");
    /** Valores do status de correspondência que viram "Y", por comparação exata (BR-10, D-9). */
    private static final Set<String> MATCH_STATUS_YES =
            Set.of("Y", "y", "Match", "MATCH", "TRUE", "true", "1", "yes");

    private final AuthTimestampParser timestampParser;

    public FraudEventNormalizer(AuthTimestampParser timestampParser) {
        this.timestampParser = timestampParser;
    }

    /**
     * Normaliza e valida um evento.
     *
     * @param body corpo do evento, como chegou; nulo ou que não é um objeto JSON é um evento sem cartão e sem
     *             timestamp (D-4)
     * @return o evento normalizado ou a primeira regra violada, sempre com a chave do evento
     */
    public Result normalize(String body) {
        JsonNode event = readObject(body);

        String cardNumber = received(event, "card_number");
        String authTimestamp = received(event, "auth_timestamp");
        String eventKey = nullToEmpty(cardNumber) + KEY_SEPARATOR + nullToEmpty(authTimestamp);

        // UC-1, passo 2: cartão e timestamp presentes, cartão com 16 caracteres (BR-2)
        if (cardNumber == null) {
            return Result.rejected(eventKey, FraudRejectionRule.CARD_NUMBER_MISSING);
        }
        if (authTimestamp == null || authTimestamp.isBlank()) {
            return Result.rejected(eventKey, FraudRejectionRule.AUTH_TIMESTAMP_MISSING);
        }
        if (characters(cardNumber) != CARD_NUMBER_LENGTH) {
            return Result.rejected(eventKey, FraudRejectionRule.CARD_NUMBER_LENGTH);
        }

        // UC-1, passo 3: timestamp em UTC com 6 dígitos de fração (BR-3)
        AuthTimestampParser.Result timestamp = timestampParser.parse(authTimestamp);
        if (!timestamp.isValid()) {
            return Result.rejected(eventKey, timestamp.rejection());
        }

        // UC-1, passo 5, na ordem de FraudRejectionRule
        String transactionId = received(event, "transaction_id");
        if (transactionId == null || transactionId.isBlank()) {
            return Result.rejected(eventKey, FraudRejectionRule.TRANSACTION_ID_MISSING);
        }

        BigDecimal transactionReceived = decimal(event.get("transaction_amount"));
        if (transactionReceived == null || transactionReceived.signum() < 0) {
            return Result.rejected(eventKey, FraudRejectionRule.TRANSACTION_AMOUNT_INVALID);
        }
        BigDecimal transactionAmount = roundToCent(transactionReceived);
        if (transactionAmount.signum() == 0) {
            return Result.rejected(eventKey, FraudRejectionRule.TRANSACTION_AMOUNT_ZERO);
        }

        BigDecimal approvedReceived = decimal(event.get("approved_amount"));
        if (approvedReceived == null || approvedReceived.signum() < 0) {
            return Result.rejected(eventKey, FraudRejectionRule.APPROVED_AMOUNT_INVALID);
        }
        BigDecimal approvedAmount = roundToCent(approvedReceived);
        if (approvedAmount.compareTo(transactionAmount) > 0) {
            return Result.rejected(eventKey, FraudRejectionRule.APPROVED_AMOUNT_EXCEEDS);
        }

        Parsed<Long> accountId = identifier(event.get("account_id"), MAX_ACCOUNT_ID,
                FraudRejectionRule.ACCOUNT_ID_MISSING, FraudRejectionRule.ACCOUNT_ID_NEGATIVE,
                FraudRejectionRule.ACCOUNT_ID_TOO_LARGE);
        if (accountId.rejection() != null) {
            return Result.rejected(eventKey, accountId.rejection());
        }

        Parsed<Long> customerId = identifier(event.get("customer_id"), MAX_CUSTOMER_ID,
                FraudRejectionRule.CUSTOMER_ID_MISSING, FraudRejectionRule.CUSTOMER_ID_NEGATIVE,
                FraudRejectionRule.CUSTOMER_ID_TOO_LARGE);
        if (customerId.rejection() != null) {
            return Result.rejected(eventKey, customerId.rejection());
        }

        Parsed<Short> posEntryMode = posEntryMode(event.get("pos_entry_mode"));
        if (posEntryMode.rejection() != null) {
            return Result.rejected(eventKey, posEntryMode.rejection());
        }

        // UC-1, passo 4: textos, indicadores e campos como recebidos (nenhum deles rejeita)
        NormalizedFraudEventDto normalized = NormalizedFraudEventDto.builder()
                .cardNumber(cardNumber)
                .authTimestamp(timestamp.value())
                .authType(fixed(nullToEmpty(received(event, "auth_type")), AUTH_TYPE_LENGTH))
                .cardExpiryDate(fixedOrNull(received(event, "card_expiry_date"), CARD_EXPIRY_DATE_LENGTH))
                .messageType(received(event, "message_type"))
                .messageSource(received(event, "message_source"))
                .processingCode(received(event, "processing_code"))
                .merchantCategoryCode(received(event, "merchant_category_code"))
                .acquirerCountryCode(fixedOrNull(received(event, "acquirer_country_code"),
                        ACQUIRER_COUNTRY_CODE_LENGTH))
                .posEntryMode(posEntryMode.value())
                .merchantId(fixed(nullToEmpty(received(event, "merchant_id")), MERCHANT_ID_LENGTH))
                .merchantName(truncateOrNull(received(event, "merchant_name"), MERCHANT_NAME_MAX_LENGTH))
                .merchantCity(received(event, "merchant_city"))
                .merchantState(received(event, "merchant_state"))
                .merchantZip(fixed(nullToEmpty(received(event, "merchant_zip")), MERCHANT_ZIP_LENGTH))
                .transactionId(fixed(transactionId, TRANSACTION_ID_LENGTH))
                .transactionAmount(transactionAmount)
                .approvedAmount(approvedAmount)
                .authResponseCode(received(event, "auth_response_code"))
                .matchStatus(indicator(received(event, "match_status"), MATCH_STATUS_YES))
                .authFraud(indicator(received(event, "auth_fraud"), AUTH_FRAUD_YES))
                .accountId(accountId.value())
                .customerId(customerId.value())
                .build();
        return Result.valid(eventKey, normalized);
    }

    // ------------------------------------------------------------------ leitura do JSON (D-4)

    /** O objeto JSON do corpo; qualquer outro corpo (nulo, inválido, não objeto) vira um objeto vazio. */
    private static JsonNode readObject(String body) {
        if (body == null) {
            return EVENT_READER.createObjectNode();
        }
        try {
            JsonNode node = EVENT_READER.readTree(body);
            return node != null && node.isObject() ? node : EVENT_READER.createObjectNode();
        } catch (JsonProcessingException e) {
            return EVENT_READER.createObjectNode();
        }
    }

    /** O texto do valor JSON do campo, como recebido; nulo quando o campo falta ou é {@code null}. */
    private static String received(JsonNode event, String field) {
        JsonNode node = event.get(field);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isTextual()) {
            return node.textValue();
        }
        if (node.isNumber()) {
            return node.isIntegralNumber() ? node.bigIntegerValue().toString() : node.decimalValue().toString();
        }
        if (node.isValueNode()) {
            return node.asText();
        }
        return node.toString();
    }

    // ------------------------------------------------------------------ valores (BR-7, D-3)

    /** O valor exato do número JSON ou do texto numérico; nulo quando ausente, nulo ou não numérico. */
    private static BigDecimal decimal(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isNumber()) {
            return node.isIntegralNumber() ? new BigDecimal(node.bigIntegerValue()) : node.decimalValue();
        }
        if (node.isTextual()) {
            try {
                return new BigDecimal(node.textValue());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }

    /** Arredonda half-up para o centavo um valor não negativo. */
    private static BigDecimal roundToCent(BigDecimal value) {
        if (value.compareTo(HALF_CENT) < 0) {
            return ZERO_AMOUNT;
        }
        if (value.precision() - value.scale() > MAX_AMOUNT_INTEGER_DIGITS) {
            return value;
        }
        return value.setScale(AMOUNT_SCALE, RoundingMode.HALF_UP);
    }

    // ------------------------------------------------------------------ conta e cliente (BR-8, D-7)

    /**
     * Conta ou cliente: número JSON com a parte decimal descartada (sinal negativo rejeita); texto com um "-" antes do
     * primeiro dígito rejeita, é cortado no primeiro ponto e dele ficam só os dígitos; o limite é sobre o valor.
     */
    private static Parsed<Long> identifier(JsonNode node, BigInteger max, FraudRejectionRule missing,
            FraudRejectionRule negative, FraudRejectionRule tooLarge) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return Parsed.rejected(missing);
        }
        BigInteger value;
        if (node.isNumber()) {
            BigDecimal number = node.isIntegralNumber() ? new BigDecimal(node.bigIntegerValue()) : node.decimalValue();
            if (number.signum() < 0) {
                return Parsed.rejected(negative);
            }
            if (number.compareTo(new BigDecimal(max).add(BigDecimal.ONE)) >= 0) {
                return Parsed.rejected(tooLarge);
            }
            value = number.compareTo(BigDecimal.ONE) < 0 ? BigInteger.ZERO : number.setScale(0, RoundingMode.DOWN)
                    .toBigIntegerExact();
        } else {
            String text = received(node);
            int firstDigit = firstDigit(text);
            if (firstDigit < 0) {
                return Parsed.rejected(missing);
            }
            if (text.substring(0, firstDigit).indexOf('-') >= 0) {
                return Parsed.rejected(negative);
            }
            int point = text.indexOf('.');
            String digits = digitsOnly(point < 0 ? text : text.substring(0, point));
            if (digits.isEmpty()) {
                return Parsed.rejected(missing);
            }
            value = new BigInteger(digits);
        }
        if (value.compareTo(max) > 0) {
            return Parsed.rejected(tooLarge);
        }
        return Parsed.valid(value.longValueExact());
    }

    /** O texto de um valor JSON que não é número (texto como recebido; booleano, objeto ou lista pelo seu texto). */
    private static String received(JsonNode node) {
        if (node.isTextual()) {
            return node.textValue();
        }
        return node.isValueNode() ? node.asText() : node.toString();
    }

    private static int firstDigit(String text) {
        for (int i = 0; i < text.length(); i++) {
            if (isAsciiDigit(text.charAt(i))) {
                return i;
            }
        }
        return -1;
    }

    private static String digitsOnly(String text) {
        StringBuilder digits = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (isAsciiDigit(c)) {
                digits.append(c);
            }
        }
        return digits.toString();
    }

    private static boolean isAsciiDigit(char c) {
        return c >= '0' && c <= '9';
    }

    // ------------------------------------------------------------------ modo de entrada (BR-6, D-8)

    /**
     * Inteiro JSON ou texto de inteiro de -32768 a 32767, como recebido; ausente, nulo ou vazio é nulo; fora da faixa,
     * com parte decimal ou outro valor rejeita.
     */
    private static Parsed<Short> posEntryMode(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return Parsed.valid(null);
        }
        BigInteger value;
        if (node.isIntegralNumber()) {
            value = node.bigIntegerValue();
        } else if (node.isTextual()) {
            String text = node.textValue();
            if (text.isBlank()) {
                return Parsed.valid(null);
            }
            if (!INTEGER_TEXT.matcher(text).matches()) {
                return Parsed.rejected(FraudRejectionRule.POS_ENTRY_MODE_INVALID);
            }
            value = new BigInteger(text);
        } else {
            return Parsed.rejected(FraudRejectionRule.POS_ENTRY_MODE_INVALID);
        }
        if (value.compareTo(MIN_POS_ENTRY_MODE) < 0 || value.compareTo(MAX_POS_ENTRY_MODE) > 0) {
            return Parsed.rejected(FraudRejectionRule.POS_ENTRY_MODE_INVALID);
        }
        return Parsed.valid(value.shortValueExact());
    }

    // ------------------------------------------------------------------ textos e indicadores (BR-4, BR-5, BR-9, BR-10)

    /** Completa com espaços à direita ou trunca, contando caracteres (BR-4). */
    private static String fixed(String value, int length) {
        int count = characters(value);
        if (count >= length) {
            return value.substring(0, value.offsetByCodePoints(0, length));
        }
        return value + " ".repeat(length - count);
    }

    /** Como {@link #fixed}, mas nulo continua nulo (opcionais, D-6). */
    private static String fixedOrNull(String value, int length) {
        return value == null ? null : fixed(value, length);
    }

    /** Trunca nos primeiros caracteres, sem completar; nulo continua nulo (BR-5). */
    private static String truncateOrNull(String value, int maxLength) {
        if (value == null || characters(value) <= maxLength) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, maxLength));
    }

    /** "Y" quando o texto recebido está na lista, por comparação exata, sem {@code trim} nem caixa; senão "N" (D-9). */
    private static String indicator(String value, Set<String> yes) {
        return value != null && yes.contains(value) ? YES : NO;
    }

    private static int characters(String value) {
        return value.codePointCount(0, value.length());
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /** Valor lido de um campo ou a regra que ele viola; exatamente um dos dois vale, exceto o opcional nulo. */
    private record Parsed<T>(T value, FraudRejectionRule rejection) {

        static <T> Parsed<T> valid(T value) {
            return new Parsed<>(value, null);
        }

        static <T> Parsed<T> rejected(FraudRejectionRule rejection) {
            return new Parsed<>(null, rejection);
        }
    }

    /**
     * Resultado da normalização: o evento normalizado ou a primeira regra violada (exatamente um dos dois é não nulo),
     * sempre com a chave do evento.
     *
     * @param eventKey  {@code <cartão como recebido>|<timestamp como recebido>}, nunca nula
     * @param event     o evento normalizado; nulo quando rejeitado
     * @param rejection a primeira regra violada; nula quando válido
     */
    public record Result(String eventKey, NormalizedFraudEventDto event, FraudRejectionRule rejection) {

        public static Result valid(String eventKey, NormalizedFraudEventDto event) {
            return new Result(eventKey, event, null);
        }

        public static Result rejected(String eventKey, FraudRejectionRule rejection) {
            return new Result(eventKey, null, rejection);
        }

        public boolean isValid() {
            return rejection == null;
        }
    }
}
