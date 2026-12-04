// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.service;

import static com.example.demo.service.AuthorizationDataNormalizer.characters;
import static com.example.demo.service.AuthorizationDataNormalizer.received;

import com.example.demo.dto.NormalizedFraudEventDto;
import com.example.demo.enums.FraudMarkingRejectionRule;
import com.example.demo.enums.FraudRejectionRule;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigInteger;
import java.time.Clock;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.Optional;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Lê, valida e normaliza o pedido de marcação ou remoção de fraude ({@code FraudMarkingRequest}), sem tocar no banco
 * (BR-10, NFR-3).
 *
 * <p>O corpo é lido com o leitor JSON exato de {@link AuthorizationDataNormalizer} (decimais sem ponto flutuante e sem
 * remover zeros à direita, D-4). Corpo nulo, vazio, que não é JSON válido ou que não é um objeto JSON é recusado com
 * {@link FraudMarkingRejectionRule#REQUEST_NOT_JSON_OBJECT}, sem objeto recebido.
 *
 * <p>Avalia na ordem do UC-1 e de {@link FraudMarkingRejectionRule} e para na primeira regra violada:
 * <ol>
 *   <li>ação efetiva (BR-1, D-5): {@code action} informada precisa ser exatamente "F" ou "R"; sem ela (ausente, nula,
 *       vazia ou só de espaços), {@code auth_fraud} precisa ser exatamente "F" ou "R";</li>
 *   <li>cartão: o texto do valor recebido com exatamente 16 caracteres, sem exigir dígitos (D-6);</li>
 *   <li>data original (AAMMDD) e hora original (HHMMSSmmm): textos JSON só de dígitos ASCII, com 6 e 9 dígitos, de
 *       uma data e uma hora existentes; o timestamp da autorização (AUTHTS) é composto com o século corrente do
 *       {@link Clock}, sem conversão de fuso (BR-3, D-6, D-12);</li>
 *   <li>conta e cliente: inteiro JSON não negativo ou texto só de dígitos ASCII, até 99999999999 e 999999999 (BR-5,
 *       D-6);</li>
 *   <li>demais dados da autorização pelas regras da 004 ({@link AuthorizationDataNormalizer}): ID da transação,
 *       valores e modo de entrada, com a regra da 004 traduzida para a {@link FraudMarkingRejectionRule} (BR-10,
 *       D-10).</li>
 * </ol>
 *
 * <p>O pedido válido vira o {@link NormalizedFraudEventDto} da 004, com o indicador de fraude "Y" para a ação efetiva
 * "F" e "N" para "R" (BR-2) e o status de correspondência pela regra da 004 (BR-11, D-11). Em todos os casos, o
 * resultado traz o objeto JSON recebido, sem alteração (BR-8), e a chave do erro
 * {@code <cartão como recebido>|<data original como recebida> <hora original como recebida>}, com o campo ausente ou
 * nulo vazio (BR-12).
 *
 * <p>O validador é puro: não toca no banco e nunca lança por conteúdo do corpo. O relógio dá só o século do ano de
 * dois dígitos; nunca a data ou a hora da autorização (AC-13, DEC-0040).
 */
@Component
public class FraudMarkingRequestValidator {

    private static final String KEY_SEPARATOR = "|";
    private static final String DATE_TIME_SEPARATOR = " ";

    private static final String ACTION_REPORT = "F";
    private static final String ACTION_REMOVE = "R";
    private static final String AUTH_FRAUD_YES = "Y";
    private static final String AUTH_FRAUD_NO = "N";

    private static final int CARD_NUMBER_LENGTH = 16;

    private static final Pattern ORIG_DATE = Pattern.compile("^[0-9]{6}$");
    private static final Pattern ORIG_TIME = Pattern.compile("^[0-9]{9}$");
    private static final Pattern DIGITS = Pattern.compile("^[0-9]+$");

    private static final int YEARS_PER_CENTURY = 100;
    private static final int NANOS_PER_MILLI = 1_000_000;

    private static final BigInteger MAX_ACCOUNT_ID = new BigInteger("99999999999");
    private static final BigInteger MAX_CUSTOMER_ID = new BigInteger("999999999");

    private final Clock clock;
    private final AuthorizationDataNormalizer authorizationData;

    public FraudMarkingRequestValidator(Clock clock, AuthorizationDataNormalizer authorizationData) {
        this.clock = clock;
        this.authorizationData = authorizationData;
    }

    /**
     * Valida e normaliza um pedido.
     *
     * @param body corpo do pedido, como chegou; nulo, vazio ou que não é um objeto JSON é recusado
     * @return o pedido normalizado ou a primeira regra violada, sempre com a chave do erro e, quando o corpo é um
     *         objeto JSON, com o objeto recebido
     */
    public Result validate(String body) {
        Optional<ObjectNode> read = authorizationData.readObject(body);
        if (read.isEmpty()) {
            return Result.rejected(null, errorKey(null, null, null), FraudMarkingRejectionRule.REQUEST_NOT_JSON_OBJECT);
        }
        ObjectNode request = read.get();

        String cardNumber = received(request, "card_number");
        String origDate = received(request, "auth_orig_date");
        String origTime = received(request, "auth_orig_time");
        String errorKey = errorKey(cardNumber, origDate, origTime);

        // UC-1, passo 2: ação efetiva (BR-1, D-5)
        Checked<String> action = effectiveAction(request);
        if (action.rejection() != null) {
            return Result.rejected(request, errorKey, action.rejection());
        }

        // UC-1, passo 3: cartão com 16 caracteres (BR-10, D-6)
        if (cardNumber == null || characters(cardNumber) != CARD_NUMBER_LENGTH) {
            return Result.rejected(request, errorKey, FraudMarkingRejectionRule.CARD_NUMBER_INVALID);
        }

        // UC-1, passo 3: data e hora originais e AUTHTS com o século corrente (BR-3, D-6)
        Checked<LocalDate> date = origDate(request.get("auth_orig_date"));
        if (date.rejection() != null) {
            return Result.rejected(request, errorKey, date.rejection());
        }
        Checked<LocalTime> time = origTime(request.get("auth_orig_time"));
        if (time.rejection() != null) {
            return Result.rejected(request, errorKey, time.rejection());
        }
        LocalDateTime authTimestamp = LocalDateTime.of(date.value(), time.value());

        // UC-1, passo 3: conta e cliente (BR-5, D-6)
        Checked<Long> accountId = identifier(request.get("account_id"), MAX_ACCOUNT_ID,
                FraudMarkingRejectionRule.ACCOUNT_ID_INVALID);
        if (accountId.rejection() != null) {
            return Result.rejected(request, errorKey, accountId.rejection());
        }
        Checked<Long> customerId = identifier(request.get("customer_id"), MAX_CUSTOMER_ID,
                FraudMarkingRejectionRule.CUSTOMER_ID_INVALID);
        if (customerId.rejection() != null) {
            return Result.rejected(request, errorKey, customerId.rejection());
        }

        // UC-1, passo 3: demais dados pelas regras da 004 (BR-10, D-10), na ordem de FraudMarkingRejectionRule
        AuthorizationDataNormalizer.Checked<String> transactionId = authorizationData.transactionId(request);
        if (!transactionId.isValid()) {
            return Result.rejected(request, errorKey, translate(transactionId.rejection()));
        }
        AuthorizationDataNormalizer.Checked<AuthorizationDataNormalizer.Amounts> amounts =
                authorizationData.amounts(request);
        if (!amounts.isValid()) {
            return Result.rejected(request, errorKey, translate(amounts.rejection()));
        }
        AuthorizationDataNormalizer.Checked<Short> posEntryMode = authorizationData.posEntryMode(request);
        if (!posEntryMode.isValid()) {
            return Result.rejected(request, errorKey, translate(posEntryMode.rejection()));
        }

        // Textos, status de correspondência (BR-11) e indicador de fraude pela ação efetiva (BR-2)
        NormalizedFraudEventDto normalized = authorizationData.texts(request, NormalizedFraudEventDto.builder())
                .cardNumber(cardNumber)
                .authTimestamp(authTimestamp)
                .posEntryMode(posEntryMode.value())
                .transactionId(transactionId.value())
                .transactionAmount(amounts.value().transactionAmount())
                .approvedAmount(amounts.value().approvedAmount())
                .matchStatus(authorizationData.matchStatus(request))
                .authFraud(ACTION_REPORT.equals(action.value()) ? AUTH_FRAUD_YES : AUTH_FRAUD_NO)
                .accountId(accountId.value())
                .customerId(customerId.value())
                .build();
        return Result.valid(request, errorKey, normalized);
    }

    // ------------------------------------------------------------------ ação efetiva (BR-1, D-5)

    /**
     * A ação efetiva, "F" ou "R": a ação informada ou, sem ela, o indicador de fraude da autorização. A ação informada
     * com outro valor recusa sem recorrer ao indicador; com a ação válida, o indicador não é lido.
     */
    private static Checked<String> effectiveAction(JsonNode request) {
        JsonNode action = request.get("action");
        if (isInformed(action)) {
            String value = exactAction(action);
            return value != null ? Checked.valid(value) : Checked.rejected(FraudMarkingRejectionRule.ACTION_INVALID);
        }
        String authFraud = exactAction(request.get("auth_fraud"));
        return authFraud != null ? Checked.valid(authFraud)
                : Checked.rejected(FraudMarkingRejectionRule.AUTH_FRAUD_INVALID);
    }

    /** Ausente, nulo, texto vazio ou só de espaços é não informado (no legado, o campo não informado chega em espaços). */
    private static boolean isInformed(JsonNode node) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return false;
        }
        return !(node.isTextual() && node.textValue().isBlank());
    }

    /** "F" ou "R" quando o valor é exatamente esse texto JSON, sem {@code trim} nem caixa; senão nulo. */
    private static String exactAction(JsonNode node) {
        if (node == null || !node.isTextual()) {
            return null;
        }
        String value = node.textValue();
        return ACTION_REPORT.equals(value) || ACTION_REMOVE.equals(value) ? value : null;
    }

    // ------------------------------------------------------------------ data e hora originais (BR-3, D-6)

    /**
     * Data original AAMMDD: texto JSON com exatamente 6 dígitos ASCII, de uma data existente no século corrente
     * (resolução estrita: mês 13 e 30 de fevereiro são inválidos). Um número JSON é recusado, porque perderia os zeros
     * à esquerda.
     */
    private Checked<LocalDate> origDate(JsonNode node) {
        if (node == null || !node.isTextual() || !ORIG_DATE.matcher(node.textValue()).matches()) {
            return Checked.rejected(FraudMarkingRejectionRule.AUTH_ORIG_DATE_INVALID);
        }
        String text = node.textValue();
        int century = LocalDate.now(clock).getYear() / YEARS_PER_CENTURY;
        int year = century * YEARS_PER_CENTURY + Integer.parseInt(text.substring(0, 2));
        int month = Integer.parseInt(text.substring(2, 4));
        int day = Integer.parseInt(text.substring(4, 6));
        try {
            return Checked.valid(LocalDate.of(year, month, day));
        } catch (DateTimeException e) {
            return Checked.rejected(FraudMarkingRejectionRule.AUTH_ORIG_DATE_INVALID);
        }
    }

    /**
     * Hora original HHMMSSmmm: texto JSON com exatamente 9 dígitos ASCII, hora de 00 a 23, minuto e segundo de 00 a 59;
     * os milissegundos são completados com zeros até microssegundos. Um número JSON é recusado.
     */
    private static Checked<LocalTime> origTime(JsonNode node) {
        if (node == null || !node.isTextual() || !ORIG_TIME.matcher(node.textValue()).matches()) {
            return Checked.rejected(FraudMarkingRejectionRule.AUTH_ORIG_TIME_INVALID);
        }
        String text = node.textValue();
        int hour = Integer.parseInt(text.substring(0, 2));
        int minute = Integer.parseInt(text.substring(2, 4));
        int second = Integer.parseInt(text.substring(4, 6));
        int millis = Integer.parseInt(text.substring(6, 9));
        try {
            return Checked.valid(LocalTime.of(hour, minute, second, millis * NANOS_PER_MILLI));
        } catch (DateTimeException e) {
            return Checked.rejected(FraudMarkingRejectionRule.AUTH_ORIG_TIME_INVALID);
        }
    }

    // ------------------------------------------------------------------ conta e cliente (BR-5, D-6)

    /**
     * Conta ou cliente: inteiro JSON não negativo ou texto só de dígitos ASCII, com valor até o máximo. Ausente, nulo,
     * com parte decimal, negativo, vazio ou com qualquer outro caractere é a regra dada.
     */
    private static Checked<Long> identifier(JsonNode node, BigInteger max, FraudMarkingRejectionRule invalid) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return Checked.rejected(invalid);
        }
        BigInteger value;
        if (node.isIntegralNumber()) {
            value = node.bigIntegerValue();
        } else if (node.isTextual() && DIGITS.matcher(node.textValue()).matches()) {
            value = new BigInteger(node.textValue());
        } else {
            return Checked.rejected(invalid);
        }
        if (value.signum() < 0 || value.compareTo(max) > 0) {
            return Checked.rejected(invalid);
        }
        return Checked.valid(value.longValueExact());
    }

    // ------------------------------------------------------------------ regras da 004 (D-10)

    /** A regra da 004 que {@link AuthorizationDataNormalizer} devolve, como regra desta funcionalidade. */
    private static FraudMarkingRejectionRule translate(FraudRejectionRule rule) {
        return switch (rule) {
            case TRANSACTION_ID_MISSING -> FraudMarkingRejectionRule.TRANSACTION_ID_MISSING;
            case TRANSACTION_AMOUNT_INVALID -> FraudMarkingRejectionRule.TRANSACTION_AMOUNT_INVALID;
            case TRANSACTION_AMOUNT_ZERO -> FraudMarkingRejectionRule.TRANSACTION_AMOUNT_ZERO;
            case APPROVED_AMOUNT_INVALID -> FraudMarkingRejectionRule.APPROVED_AMOUNT_INVALID;
            case APPROVED_AMOUNT_EXCEEDS -> FraudMarkingRejectionRule.APPROVED_AMOUNT_EXCEEDS;
            case POS_ENTRY_MODE_INVALID -> FraudMarkingRejectionRule.POS_ENTRY_MODE_INVALID;
            default -> throw new IllegalStateException("Regra da 004 sem tradução na 005: " + rule);
        };
    }

    // ------------------------------------------------------------------ chave do erro (BR-12)

    /** {@code <cartão>|<data> <hora>}, como recebidos; o campo ausente ou nulo é vazio. */
    private static String errorKey(String cardNumber, String origDate, String origTime) {
        return nullToEmpty(cardNumber) + KEY_SEPARATOR + nullToEmpty(origDate) + DATE_TIME_SEPARATOR
                + nullToEmpty(origTime);
    }

    private static String nullToEmpty(String value) {
        return value == null ? "" : value;
    }

    // ------------------------------------------------------------------ resultados

    /** Valor lido de um campo ou a regra que ele viola; exatamente um dos dois vale. */
    private record Checked<T>(T value, FraudMarkingRejectionRule rejection) {

        static <T> Checked<T> valid(T value) {
            return new Checked<>(value, null);
        }

        static <T> Checked<T> rejected(FraudMarkingRejectionRule rejection) {
            return new Checked<>(null, rejection);
        }
    }

    /**
     * Resultado da validação: o pedido normalizado ou a primeira regra violada (exatamente um dos dois é não nulo),
     * sempre com a chave do erro e o objeto recebido.
     *
     * @param request    o objeto JSON recebido, sem nenhuma normalização (BR-8); nulo só quando o corpo não é um objeto
     *                   JSON ({@link FraudMarkingRejectionRule#REQUEST_NOT_JSON_OBJECT})
     * @param errorKey   {@code <cartão>|<data> <hora>} como recebidos, com o campo ausente ou nulo vazio; nunca nula
     * @param normalized o pedido normalizado, pronto para o Registro de fraude; nulo quando recusado
     * @param rejection  a primeira regra violada; nula quando válido
     */
    public record Result(ObjectNode request, String errorKey, NormalizedFraudEventDto normalized,
            FraudMarkingRejectionRule rejection) {

        public static Result valid(ObjectNode request, String errorKey, NormalizedFraudEventDto normalized) {
            return new Result(request, errorKey, normalized, null);
        }

        public static Result rejected(ObjectNode request, String errorKey, FraudMarkingRejectionRule rejection) {
            return new Result(request, errorKey, null, rejection);
        }

        public boolean isValid() {
            return rejection == null;
        }
    }
}
