// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.service;

import com.example.demo.dto.NormalizedFraudEventDto;
import com.example.demo.enums.FraudRejectionRule;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Regras da funcionalidade 004 para os demais dados de uma autorização, extraídas de {@link FraudEventNormalizer} sem
 * mudar o comportamento (D-10 da 005): ID da transação, valores, modo de entrada, textos de tamanho fixo, nome do
 * comerciante até 22 caracteres, campos como recebidos e status de correspondência.
 *
 * <p>Cada grupo de regras é um método público que devolve o valor normalizado ou a {@link FraudRejectionRule} da 004
 * violada ({@link Checked}). Quem chama decide a ordem de avaliação e traduz a regra, se precisar: o normalizador do
 * evento da 004 os chama na sua ordem (ID da transação, valores, conta e cliente, modo de entrada) e usa a regra como
 * está; o validador da marcação de fraude da 005 os chama depois das suas próprias regras e traduz a regra para a sua.
 *
 * <p>O JSON é lido por um leitor próprio, com decimais exatos ({@code BigDecimal}/{@code BigInteger}, sem ponto
 * flutuante e sem descartar zeros à direita); o {@code ObjectMapper} da aplicação não muda. O valor de um campo "como
 * recebido" é o texto do valor JSON: texto sem {@code trim}; número ou booleano pelo seu texto.
 *
 * <p>O componente é puro: não usa o relógio, não toca no banco e nunca lança por conteúdo do corpo.
 */
@Component
public class AuthorizationDataNormalizer {

    /** Leitor exato: decimais sem ponto flutuante e sem remover zeros à direita (D-3 da 004, D-4 da 005). */
    private static final ObjectMapper EXACT_READER = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS)
            .configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false)
            .build();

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
     * expandir um expoente enorme); a gravação os recusa como falha técnica (plano da 004, Risks).
     */
    private static final int MAX_AMOUNT_INTEGER_DIGITS = 100;

    private static final BigInteger MIN_POS_ENTRY_MODE = BigInteger.valueOf(Short.MIN_VALUE);
    private static final BigInteger MAX_POS_ENTRY_MODE = BigInteger.valueOf(Short.MAX_VALUE);
    private static final Pattern INTEGER_TEXT = Pattern.compile("^[+-]?[0-9]+$");

    private static final String YES = "Y";
    private static final String NO = "N";
    /** Valores do status de correspondência que viram "Y", por comparação exata (BR-10 e D-9 da 004). */
    private static final Set<String> MATCH_STATUS_YES =
            Set.of("Y", "y", "Match", "MATCH", "TRUE", "true", "1", "yes");

    // ------------------------------------------------------------------ leitura do JSON (D-4 da 004)

    /**
     * O objeto JSON do corpo, lido com o leitor exato.
     *
     * @param body corpo como chegou
     * @return o objeto; vazio quando o corpo é nulo, não é JSON válido ou não é um objeto JSON
     */
    public Optional<ObjectNode> readObject(String body) {
        if (body == null) {
            return Optional.empty();
        }
        try {
            JsonNode node = EXACT_READER.readTree(body);
            return node != null && node.isObject() ? Optional.of((ObjectNode) node) : Optional.empty();
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    /** Um objeto JSON vazio do leitor exato (o corpo que não é objeto JSON, no caminho por evento da 004). */
    public ObjectNode emptyObject() {
        return EXACT_READER.createObjectNode();
    }

    /** O texto do valor JSON do campo, como recebido; nulo quando o campo falta ou é {@code null}. */
    public static String received(JsonNode request, String field) {
        JsonNode node = request.get(field);
        if (node == null || node.isNull() || node.isMissingNode()) {
            return null;
        }
        if (node.isNumber()) {
            return node.isIntegralNumber() ? node.bigIntegerValue().toString() : node.decimalValue().toString();
        }
        return received(node);
    }

    /**
     * O texto de um valor JSON que não é número: texto como recebido; booleano pelo seu texto; objeto ou lista pelo seu
     * JSON.
     */
    public static String received(JsonNode node) {
        if (node.isTextual()) {
            return node.textValue();
        }
        return node.isValueNode() ? node.asText() : node.toString();
    }

    /** Quantidade de caracteres (code points) do texto, como as regras de tamanho da 004 contam. */
    public static int characters(String value) {
        return value.codePointCount(0, value.length());
    }

    // ------------------------------------------------------------------ ID da transação (BR-4 da 004)

    /**
     * ID da transação: presente e não em branco; completado com espaços ou truncado em 15 caracteres.
     *
     * @return o ID com 15 caracteres ou {@link FraudRejectionRule#TRANSACTION_ID_MISSING}
     */
    public Checked<String> transactionId(JsonNode request) {
        String transactionId = received(request, "transaction_id");
        if (transactionId == null || transactionId.isBlank()) {
            return Checked.rejected(FraudRejectionRule.TRANSACTION_ID_MISSING);
        }
        return Checked.valid(fixed(transactionId, TRANSACTION_ID_LENGTH));
    }

    // ------------------------------------------------------------------ valores (BR-7 e D-3 da 004)

    /**
     * Valor da transação e valor aprovado, nessa ordem: número JSON ou texto numérico, não negativo, arredondado
     * half-up para 2 casas; a transação maior que zero; o aprovado até o valor da transação.
     *
     * @return os dois valores ou a primeira regra violada, na ordem {@link FraudRejectionRule#TRANSACTION_AMOUNT_INVALID},
     *         {@link FraudRejectionRule#TRANSACTION_AMOUNT_ZERO}, {@link FraudRejectionRule#APPROVED_AMOUNT_INVALID},
     *         {@link FraudRejectionRule#APPROVED_AMOUNT_EXCEEDS}
     */
    public Checked<Amounts> amounts(JsonNode request) {
        BigDecimal transactionReceived = decimal(request.get("transaction_amount"));
        if (transactionReceived == null || transactionReceived.signum() < 0) {
            return Checked.rejected(FraudRejectionRule.TRANSACTION_AMOUNT_INVALID);
        }
        BigDecimal transactionAmount = roundToCent(transactionReceived);
        if (transactionAmount.signum() == 0) {
            return Checked.rejected(FraudRejectionRule.TRANSACTION_AMOUNT_ZERO);
        }

        BigDecimal approvedReceived = decimal(request.get("approved_amount"));
        if (approvedReceived == null || approvedReceived.signum() < 0) {
            return Checked.rejected(FraudRejectionRule.APPROVED_AMOUNT_INVALID);
        }
        BigDecimal approvedAmount = roundToCent(approvedReceived);
        if (approvedAmount.compareTo(transactionAmount) > 0) {
            return Checked.rejected(FraudRejectionRule.APPROVED_AMOUNT_EXCEEDS);
        }
        return Checked.valid(new Amounts(transactionAmount, approvedAmount));
    }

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

    // ------------------------------------------------------------------ modo de entrada (BR-6 e D-8 da 004)

    /**
     * Modo de entrada no POS: inteiro JSON ou texto de inteiro de -32768 a 32767, como recebido; ausente, nulo ou vazio
     * é nulo (válido).
     *
     * @return o modo (possivelmente nulo) ou {@link FraudRejectionRule#POS_ENTRY_MODE_INVALID} quando fora da faixa,
     *         com parte decimal ou outro valor
     */
    public Checked<Short> posEntryMode(JsonNode request) {
        JsonNode node = request.get("pos_entry_mode");
        if (node == null || node.isNull() || node.isMissingNode()) {
            return Checked.valid(null);
        }
        BigInteger value;
        if (node.isIntegralNumber()) {
            value = node.bigIntegerValue();
        } else if (node.isTextual()) {
            String text = node.textValue();
            if (text.isBlank()) {
                return Checked.valid(null);
            }
            if (!INTEGER_TEXT.matcher(text).matches()) {
                return Checked.rejected(FraudRejectionRule.POS_ENTRY_MODE_INVALID);
            }
            value = new BigInteger(text);
        } else {
            return Checked.rejected(FraudRejectionRule.POS_ENTRY_MODE_INVALID);
        }
        if (value.compareTo(MIN_POS_ENTRY_MODE) < 0 || value.compareTo(MAX_POS_ENTRY_MODE) > 0) {
            return Checked.rejected(FraudRejectionRule.POS_ENTRY_MODE_INVALID);
        }
        return Checked.valid(value.shortValueExact());
    }

    // ------------------------------------------------------------------ textos e status (BR-4, BR-5, BR-6, BR-10 da 004)

    /**
     * Preenche no {@code builder} os textos da autorização, que nunca rejeitam: tipo de autorização, validade do cartão,
     * país adquirente, ID e CEP do comerciante em tamanho fixo (BR-4); nome do comerciante truncado em 22 caracteres
     * (BR-5); tipo e origem da mensagem, código de processamento, MCC, cidade e estado do comerciante e código de
     * resposta como recebidos (BR-6); código de identificação e motivo da resposta, opcionais, também como recebidos,
     * sem truncar nem recusar (BR-10 da 006). Não preenche cartão, timestamp, ID da transação, valores, modo de entrada, status
     * de correspondência, indicador de fraude, conta nem cliente.
     *
     * @return o mesmo {@code builder}
     */
    public NormalizedFraudEventDto.NormalizedFraudEventDtoBuilder texts(JsonNode request,
            NormalizedFraudEventDto.NormalizedFraudEventDtoBuilder builder) {
        return builder
                .authType(fixed(nullToEmpty(received(request, "auth_type")), AUTH_TYPE_LENGTH))
                .cardExpiryDate(fixedOrNull(received(request, "card_expiry_date"), CARD_EXPIRY_DATE_LENGTH))
                .messageType(received(request, "message_type"))
                .messageSource(received(request, "message_source"))
                .authIdCode(received(request, "auth_id_code"))
                .authResponseReason(received(request, "auth_response_reason"))
                .processingCode(received(request, "processing_code"))
                .merchantCategoryCode(received(request, "merchant_category_code"))
                .acquirerCountryCode(fixedOrNull(received(request, "acquirer_country_code"),
                        ACQUIRER_COUNTRY_CODE_LENGTH))
                .merchantId(fixed(nullToEmpty(received(request, "merchant_id")), MERCHANT_ID_LENGTH))
                .merchantName(truncateOrNull(received(request, "merchant_name"), MERCHANT_NAME_MAX_LENGTH))
                .merchantCity(received(request, "merchant_city"))
                .merchantState(received(request, "merchant_state"))
                .merchantZip(fixed(nullToEmpty(received(request, "merchant_zip")), MERCHANT_ZIP_LENGTH))
                .authResponseCode(received(request, "auth_response_code"));
    }

    /**
     * Status de correspondência: "Y" quando o texto recebido é um de Y, y, Match, MATCH, TRUE, true, 1 ou yes, por
     * comparação exata; qualquer outro, inclusive ausente ou nulo, é "N" (BR-10 e D-9 da 004; BR-11 e D-11 da 005).
     */
    public String matchStatus(JsonNode request) {
        return indicator(received(request, "match_status"), MATCH_STATUS_YES);
    }

    /** "Y" quando o texto recebido está na lista, por comparação exata, sem {@code trim} nem caixa; senão "N". */
    public static String indicator(String value, Set<String> yes) {
        return value != null && yes.contains(value) ? YES : NO;
    }

    /** Completa com espaços à direita ou trunca, contando caracteres (BR-4 da 004). */
    private static String fixed(String value, int length) {
        int count = characters(value);
        if (count >= length) {
            return value.substring(0, value.offsetByCodePoints(0, length));
        }
        return value + " ".repeat(length - count);
    }

    /** Como {@link #fixed}, mas nulo continua nulo (opcionais, D-6 da 004). */
    private static String fixedOrNull(String value, int length) {
        return value == null ? null : fixed(value, length);
    }

    /** Trunca nos primeiros caracteres, sem completar; nulo continua nulo (BR-5 da 004). */
    private static String truncateOrNull(String value, int maxLength) {
        if (value == null || characters(value) <= maxLength) {
            return value;
        }
        return value.substring(0, value.offsetByCodePoints(0, maxLength));
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    // ------------------------------------------------------------------ resultados

    /** Valor da transação e valor aprovado, com 2 casas. */
    public record Amounts(BigDecimal transactionAmount, BigDecimal approvedAmount) {
    }

    /**
     * Valor normalizado de um grupo de regras ou a regra da 004 que ele viola; quando a regra é nula, o valor vale
     * (e pode ser nulo num campo opcional).
     *
     * @param value     o valor normalizado; nulo quando rejeitado
     * @param rejection a regra violada; nula quando válido
     */
    public record Checked<T>(T value, FraudRejectionRule rejection) {

        public static <T> Checked<T> valid(T value) {
            return new Checked<>(value, null);
        }

        public static <T> Checked<T> rejected(FraudRejectionRule rejection) {
            return new Checked<>(null, rejection);
        }

        public boolean isValid() {
            return rejection == null;
        }
    }
}
