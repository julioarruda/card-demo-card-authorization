// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.service;

import static com.example.demo.service.AuthorizationDataNormalizer.characters;
import static com.example.demo.service.AuthorizationDataNormalizer.received;

import com.example.demo.dto.NormalizedFraudEventDto;
import com.example.demo.enums.FraudRejectionRule;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;
import java.util.Set;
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
 * <p>As regras do ID da transação, dos valores, do modo de entrada, dos textos de tamanho fixo, do nome do comerciante,
 * dos campos como recebidos e do status de correspondência, e a leitura exata do JSON, ficam em
 * {@link AuthorizationDataNormalizer}, compartilhado com a marcação de fraude da 005 (D-10 da 005); aqui ficam o
 * cartão, o timestamp, a conta, o cliente, o indicador de fraude e a ordem de avaliação.
 *
 * <p>O JSON é lido com decimais exatos ({@code BigDecimal}/{@code BigInteger}, sem ponto flutuante e sem descartar
 * zeros à direita); o {@code ObjectMapper} da aplicação não muda (D-3, D-4). O valor de um campo "como recebido" é o
 * texto do valor JSON: texto sem {@code trim}; número ou booleano pelo seu texto (D-4). A data de relato do evento
 * ({@code fraud_report_date}) não é lida (BR-11).
 *
 * <p>O normalizador é puro: não usa o relógio e nunca lança por conteúdo do corpo.
 */
@Component
public class FraudEventNormalizer {

    private static final String KEY_SEPARATOR = "|";

    private static final int CARD_NUMBER_LENGTH = 16;

    private static final BigInteger MAX_ACCOUNT_ID = new BigInteger("99999999999");
    private static final BigInteger MAX_CUSTOMER_ID = new BigInteger("999999999");

    /** Valores do indicador de fraude que viram "Y", por comparação exata (BR-9, D-9). */
    private static final Set<String> AUTH_FRAUD_YES =
            Set.of("Y", "y", "Flagged", "FRAUD", "true", "TRUE", "1", "yes", "F");

    private final AuthTimestampParser timestampParser;
    private final AuthorizationDataNormalizer authorizationData;

    public FraudEventNormalizer(AuthTimestampParser timestampParser, AuthorizationDataNormalizer authorizationData) {
        this.timestampParser = timestampParser;
        this.authorizationData = authorizationData;
    }

    /**
     * Normaliza e valida um evento.
     *
     * @param body corpo do evento, como chegou; nulo ou que não é um objeto JSON é um evento sem cartão e sem
     *             timestamp (D-4)
     * @return o evento normalizado ou a primeira regra violada, sempre com a chave do evento
     */
    public Result normalize(String body) {
        JsonNode event = authorizationData.readObject(body)
                .<JsonNode>map(object -> object)
                .orElseGet(authorizationData::emptyObject);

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

        // UC-1, passo 5, na ordem de FraudRejectionRule: ID da transação, valores, conta, cliente e modo de entrada
        AuthorizationDataNormalizer.Checked<String> transactionId = authorizationData.transactionId(event);
        if (!transactionId.isValid()) {
            return Result.rejected(eventKey, transactionId.rejection());
        }

        AuthorizationDataNormalizer.Checked<AuthorizationDataNormalizer.Amounts> amounts =
                authorizationData.amounts(event);
        if (!amounts.isValid()) {
            return Result.rejected(eventKey, amounts.rejection());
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

        AuthorizationDataNormalizer.Checked<Short> posEntryMode = authorizationData.posEntryMode(event);
        if (!posEntryMode.isValid()) {
            return Result.rejected(eventKey, posEntryMode.rejection());
        }

        // UC-1, passo 4: textos, indicadores e campos como recebidos (nenhum deles rejeita)
        NormalizedFraudEventDto normalized = authorizationData.texts(event, NormalizedFraudEventDto.builder())
                .cardNumber(cardNumber)
                .authTimestamp(timestamp.value())
                .posEntryMode(posEntryMode.value())
                .transactionId(transactionId.value())
                .transactionAmount(amounts.value().transactionAmount())
                .approvedAmount(amounts.value().approvedAmount())
                .matchStatus(authorizationData.matchStatus(event))
                .authFraud(AuthorizationDataNormalizer.indicator(received(event, "auth_fraud"), AUTH_FRAUD_YES))
                .accountId(accountId.value())
                .customerId(customerId.value())
                .build();
        return Result.valid(eventKey, normalized);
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

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    /** Valor lido de um campo ou a regra que ele viola; exatamente um dos dois vale. */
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
