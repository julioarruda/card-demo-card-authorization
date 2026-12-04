// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.demo.authorization.support.FraudRecordQueryJwtDecoder;
import com.example.demo.authorization.support.MutableClock;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.ResultSetMetaData;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Testes de aceitação da feature 006-estrutura-e-indice-dos-registros-de-fraude (AC-19 a AC-25): a consulta dos
 * Registros de fraude de um cartão, do mais recente para o mais antigo, em páginas fixas de 5 registros com
 * continuação por chave (US-5, BR-11, BR-12).
 *
 * <p>Cada teste chama a operação {@code search-fraud-records} ({@code POST /api/fraud-records/search}, API-1) por
 * MockMvc, com a cadeia de segurança real, e observa o status HTTP, o corpo ({@code FraudRecordPage} ou
 * {@code Error}) e a tabela {@code authorization_fraud} (ENT-1), semeada por JDBC e limpa antes de cada teste. O
 * decodificador de token é o {@link FraudRecordQueryJwtDecoder} ({@code @Primary}): o token fictício do sistema de
 * Gestão de fraude tem o escopo {@code fraud-record-query}; o do analista é autenticado sem esse escopo; qualquer
 * outro é inválido.
 *
 * <p>Contrato usado (contracts.yaml e plano, "Data model"): pedido {@code {"card_number", "after_auth_timestamp"}};
 * 200 com {@code {"records": [...]}}, de 0 a 5 registros com os 26 campos em snake_case, nulos escritos como
 * {@code null} e {@code auth_timestamp} no formato {@code AAAA-MM-DDTHH:MM:SS.ffffffZ}; 422 {@code invalid_card_number}
 * e {@code invalid_after_auth_timestamp}; 401 {@code unauthenticated}; 403 {@code forbidden}, com o corpo
 * {@code {"status":"F","code":...,"message":...}} e sem {@code records}.
 *
 * <p>O registro semeado é o de AC-1: "SALE", "AUTH01", "ACQSYS", 150,00/120,00, "5411", "BRA", "M12345678901234",
 * "LOJA A", "SAO PAULO", "SP", "01310100 ", 2, "TX0000000000001", "N", "Y", 2026-03-20, 12345678901, 123456789,
 * sem validade do cartão, código de processamento, código de resposta, código de identificação da autorização e motivo
 * da resposta. Só números de cartão fictícios (prefixo 9999 ou 0000).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        FraudRecordQueryAcceptanceTest.QuerySupportConfiguration.class})
class FraudRecordQueryAcceptanceTest {

    /** Relógio fixável e decodificador de token substituto, ambos {@code @Primary}. */
    @TestConfiguration(proxyBeanMethods = false)
    static class QuerySupportConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        JwtDecoder fraudRecordQueryJwtDecoder() {
            return new FraudRecordQueryJwtDecoder();
        }
    }

    private static final String PATH = "/api/fraud-records/search";

    private static final String CARD = "9999000011112222";
    private static final String OTHER_CARD = "9999000011113333";
    private static final LocalDateTime TS = LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_456_000);
    private static final LocalDateTime TS_NEXT = LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_457_000);
    private static final LocalDateTime TS_PREVIOUS_DAY = LocalDateTime.of(2026, 3, 14, 9, 0, 0);
    private static final LocalDateTime TS_OTHER_CARD = LocalDateTime.of(2026, 3, 15, 10, 0, 0);

    private static final LocalDate SYSTEM_DATE = LocalDate.of(2026, 3, 20);

    /** Tamanho fixo da página (DEC-0160). */
    private static final int PAGE_SIZE = 5;

    /** Formato do {@code auth_timestamp} na resposta e no {@code after_auth_timestamp} (D-11). */
    private static final DateTimeFormatter TIMESTAMP_TEXT = DateTimeFormatter.ofPattern(
            "uuuu-MM-dd'T'HH:mm:ss.SSSSSS'Z'", Locale.ROOT);
    private static final Pattern TIMESTAMP_PATTERN =
            Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T\\d{2}:\\d{2}:\\d{2}\\.\\d{6}Z$");

    /** Os 26 campos de {@code FraudRecord} (contracts.yaml). */
    private static final Set<String> RECORD_FIELDS = Set.of("card_number", "auth_timestamp", "auth_type",
            "card_expiry_date", "message_type", "message_source", "auth_id_code", "auth_response_code",
            "auth_response_reason", "processing_code", "transaction_amount", "approved_amount",
            "merchant_category_code", "acquirer_country_code", "merchant_id", "merchant_name", "merchant_city",
            "merchant_state", "merchant_zip", "pos_entry_mode", "transaction_id", "match_status", "auth_fraud",
            "fraud_report_date", "account_id", "customer_id");

    private static final String UNAUTHENTICATED_BODY =
            "{\"status\":\"F\",\"code\":\"unauthenticated\",\"message\":\"UNAUTHENTICATED CALLER\"}";
    private static final String FORBIDDEN_BODY =
            "{\"status\":\"F\",\"code\":\"forbidden\",\"message\":\"CALLER WITHOUT FRAUD RECORD QUERY PERMISSION\"}";
    private static final String INVALID_CARD_MESSAGE = "CARD NUMBER MUST HAVE 16 CHARACTERS";
    private static final String INVALID_AFTER_MESSAGE = "AFTER AUTH TIMESTAMP NOT A VALID UTC TIMESTAMP";

    /** Leitor JSON exato (decimais e inteiros sem ponto flutuante, zeros à direita preservados). */
    private static final ObjectMapper EXACT_JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS)
            .configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false)
            .build();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        jdbc.update("DELETE FROM authorization_fraud");
        jdbc.update("DELETE FROM error_log");
        clock.reset();
        clock.setDate(SYSTEM_DATE);
    }

    // =================================================================== US-5

    /**
     * AC-19 (US-5) Dados os quatro Registros de fraude de AC-12, quando o sistema de Gestão de fraude, autenticado e
     * com a permissão própria da consulta, consulta os Registros de fraude do cartão 9999000011112222, então recebe,
     * na primeira página, que comporta até 5 registros, exatamente os três registros desse cartão, cada um com os
     * campos do registro, nesta ordem: 1. 2026-03-15 14:30:05.123457; 2. 2026-03-15 14:30:05.123456;
     * 3. 2026-03-14 09:00:00.000000. O registro do cartão 9999000011113333 não é devolvido, e nenhum Registro de
     * fraude é criado ou alterado pela consulta. Quando consulta o cartão 9999000011113333, recebe só o registro desse
     * cartão.
     */
    @Test
    @DisplayName("AC-19 consulta devolve só o cartão, do mais recente ao mais antigo")
    void test_ac19_consulta_devolve_so_o_cartao_do_mais_recente_ao_mais_antigo() {
        // Dado
        seedAc12Records();
        List<Map<String, Object>> before = rows();

        // Quando
        HttpResult result = search(query(CARD));

        // Então: os três registros do cartão, do mais recente ao mais antigo, com os 26 campos
        List<JsonNode> records = assertPage(result);
        assertThat(records).hasSize(3);
        assertThat(timestampsOf(records)).containsExactly(
                "2026-03-15T14:30:05.123457Z", "2026-03-15T14:30:05.123456Z", "2026-03-14T09:00:00.000000Z");
        for (JsonNode record : records) {
            assertBaseRecordFields(record, CARD);
        }

        // Quando / Então: o outro cartão devolve só o seu registro
        List<JsonNode> other = assertPage(search(query(OTHER_CARD)));
        assertThat(other).hasSize(1);
        assertBaseRecordFields(other.get(0), OTHER_CARD);
        assertThat(other.get(0).path("auth_timestamp").asText()).isEqualTo("2026-03-15T10:00:00.000000Z");

        // E: a consulta não cria nem altera nenhum Registro de fraude
        assertThat(rows()).isEqualTo(before);
    }

    /**
     * AC-20 (US-5) Dado que não existe Registro de fraude do cartão 9999000099998888, quando o sistema de Gestão de
     * fraude, autenticado e com a permissão própria da consulta, consulta esse cartão, então a consulta é atendida com
     * um resultado vazio, sem erro.
     */
    @Test
    @DisplayName("AC-20 cartão sem registros devolve resultado vazio")
    void test_ac20_cartao_sem_registros_devolve_resultado_vazio() {
        // Dado: só os registros de outros cartões
        seedAc12Records();

        // Quando
        HttpResult result = search(query("9999000099998888"));

        // Então
        assertThat(assertPage(result)).isEmpty();
    }

    /**
     * AC-21 (US-5) Dados os Registros de fraude de AC-2, com os cartões "0000000011112222" e "·999900001111222",
     * quando o sistema de Gestão de fraude consulta o cartão "·999900001111222", então recebe só o registro desse
     * cartão, comparado exatamente com os 16 caracteres, inclusive o espaço à esquerda. Quando a consulta chega sem
     * número do cartão ou com um número que não tem exatamente 16 caracteres, como "999900001111222" (15) ou
     * "99990000111122223" (17), então a consulta é recusada como inválida e nenhum registro é devolvido.
     */
    @Test
    @DisplayName("AC-21 cartão comparado nos 16 caracteres e tamanho inválido recusado")
    void test_ac21_cartao_comparado_nos_16_caracteres_e_tamanho_invalido_recusado() {
        // Dado
        String leadingZeros = "0000000011112222";
        String leadingSpace = " 999900001111222";
        seed(leadingZeros, TS);
        seed(leadingSpace, TS);

        // Quando
        List<JsonNode> records = assertPage(search(query(leadingSpace)));

        // Então: só o registro do cartão com o espaço à esquerda
        assertThat(records).hasSize(1);
        assertThat(records.get(0).path("card_number").asText()).isEqualTo(leadingSpace).hasSize(16);

        // Quando / Então: sem cartão, corpo vazio, 15 e 17 caracteres → recusada
        assertInvalid(search("{}"), "invalid_card_number", INVALID_CARD_MESSAGE, "sem card_number");
        assertInvalid(search(""), "invalid_card_number", INVALID_CARD_MESSAGE, "corpo vazio");
        assertInvalid(search("{\"card_number\":null}"), "invalid_card_number", INVALID_CARD_MESSAGE,
                "card_number nulo");
        assertInvalid(search(query("999900001111222")), "invalid_card_number", INVALID_CARD_MESSAGE,
                "cartão com 15 caracteres");
        assertInvalid(search(query("99990000111122223")), "invalid_card_number", INVALID_CARD_MESSAGE,
                "cartão com 17 caracteres");
    }

    /**
     * AC-22 (US-5) Dados os Registros de fraude de AC-12, quando a consulta do cartão 9999000011112222, ou a
     * continuação dela, é pedida por quem não está autenticado pelo provedor de identidade corporativo, ou por quem
     * está autenticado mas não tem a permissão própria da consulta, como um analista da área de Gestão de fraude,
     * então a consulta é recusada e nenhum registro é devolvido.
     */
    @Test
    @DisplayName("AC-22 sem autenticação ou sem permissão é recusado, inclusive na continuação")
    void test_ac22_sem_autenticacao_ou_sem_permissao_recusado_inclusive_na_continuacao() {
        // Dado
        seedAc12Records();
        String firstPage = query(CARD);
        String continuation = continuation(CARD, "2026-03-15T14:30:05.123457Z");

        for (String body : List.of(firstPage, continuation)) {
            // Quando / Então: sem autenticação (sem cabeçalho ou com token inválido) → 401
            assertCallerRejected(search(body, null), 401, UNAUTHENTICATED_BODY, "sem token: " + body);
            assertCallerRejected(search(body, FraudRecordQueryJwtDecoder.INVALID_TOKEN), 401, UNAUTHENTICATED_BODY,
                    "token inválido: " + body);

            // Quando / Então: analista autenticado, sem a permissão da consulta → 403
            assertCallerRejected(search(body, FraudRecordQueryJwtDecoder.ANALYST_TOKEN), 403, FORBIDDEN_BODY,
                    "analista sem o escopo: " + body);
        }
    }

    /**
     * AC-23 (US-5) Dado que o cartão 9999000011114444 tem 7 Registros de fraude, todos com timestamps diferentes,
     * quando o sistema de Gestão de fraude, autenticado e com a permissão própria da consulta, consulta esse cartão,
     * então recebe uma página com exatamente os 5 registros mais recentes, do mais recente para o mais antigo, e não 6
     * nem os 7. Quando ele continua a consulta informando o número do cartão e o timestamp do último registro
     * recebido, então recebe os 2 registros restantes, a começar pelo registro imediatamente seguinte ao último
     * recebido na ordem da estrutura de unicidade, do mais recente para o mais antigo. As duas páginas juntas trazem
     * os 7 registros, cada um uma única vez: sem repetição e sem lacuna. Quando ele continua a partir do último desses
     * 2 registros, então recebe um resultado vazio, sem erro, que é o fim dos resultados.
     */
    @Test
    @DisplayName("AC-23 sete registros em páginas de 5 e 2, sem repetição nem lacuna")
    void test_ac23_sete_registros_em_paginas_de_5_e_2_sem_repeticao_nem_lacuna() {
        // Dado: 7 registros do cartão, gravados fora de ordem, um deles com fração .000000
        String card = "9999000011114444";
        List<LocalDateTime> seeded = new ArrayList<>();
        for (int i : new int[] {3, 0, 6, 1, 5, 2, 4}) {
            LocalDateTime authTimestamp = LocalDateTime.of(2026, 3, 10 + i, 9, 0, 0).plusNanos(i * 1_000L);
            seed(card, authTimestamp);
            seeded.add(authTimestamp);
        }
        List<String> expected = seeded.stream().sorted((a, b) -> b.compareTo(a)).map(TIMESTAMP_TEXT::format)
                .toList();

        // Quando: a primeira página
        List<String> first = timestampsOf(assertPage(search(query(card))));

        // Então: os 5 mais recentes, do mais recente ao mais antigo
        assertThat(first).containsExactlyElementsOf(expected.subList(0, 5));

        // Quando: a continuação a partir do último recebido
        List<String> second = timestampsOf(assertPage(search(continuation(card, first.get(4)))));

        // Então: os 2 restantes; as duas páginas trazem os 7, sem repetição nem lacuna
        assertThat(second).containsExactlyElementsOf(expected.subList(5, 7));
        List<String> union = new ArrayList<>(first);
        union.addAll(second);
        assertThat(union).doesNotHaveDuplicates().containsExactlyElementsOf(expected);

        // Quando / Então: a continuação a partir do último dos 2 é o fim dos resultados
        assertThat(assertPage(search(continuation(card, second.get(1))))).isEmpty();
    }

    /**
     * AC-23 (US-5), continuação inválida: a continuação informa o timestamp do último registro recebido exatamente
     * como veio na resposta; um timestamp fora desse formato (UTC, 6 dígitos de fração e sufixo Z) é recusado como
     * inválido e nenhum registro é devolvido.
     */
    @Test
    @DisplayName("AC-23 continuação com timestamp fora do formato é recusada")
    void test_ac23_continuacao_com_timestamp_fora_do_formato_recusada() {
        // Dado
        seedAc12Records();

        // Quando / Então
        for (String after : List.of("2026-03-15 14:30:05.123456", "2026-03-15T14:30:05.123Z",
                "2026-03-15T14:30:05.123456-03:00", "2026-02-30T14:30:05.123456Z", "ABC")) {
            assertInvalid(search(continuation(CARD, after)), "invalid_after_auth_timestamp", INVALID_AFTER_MESSAGE,
                    "after_auth_timestamp \"" + after + "\"");
        }
    }

    /**
     * AC-24 (US-5) Dados os quatro Registros de fraude de AC-12, quando o sistema de Gestão de fraude continua a
     * consulta do cartão 9999000011112222 a partir do último registro desse cartão, o de 2026-03-14 09:00:00.000000,
     * então recebe um resultado vazio, sem erro. O registro do cartão 9999000011113333, que vem logo depois na ordem
     * da estrutura de unicidade, não é devolvido: a continuação não passa para outro cartão.
     */
    @Test
    @DisplayName("AC-24 continuação não passa para outro cartão")
    void test_ac24_continuacao_nao_passa_para_outro_cartao() {
        // Dado
        seedAc12Records();

        // Quando
        HttpResult result = search(continuation(CARD, "2026-03-14T09:00:00.000000Z"));

        // Então
        assertThat(assertPage(result)).isEmpty();
    }

    /**
     * AC-25 (US-5) Dado que o cartão 9999000011115555 tem 106 Registros de fraude (21 × 5 + 1), todos com timestamps
     * diferentes, quando o sistema de Gestão de fraude consulta esse cartão e continua a consulta, a cada vez, a partir
     * do último registro recebido, então recebe 22 páginas, as 21 primeiras com 5 registros cada e a última com 1
     * registro. Todos os 106 registros do cartão são devolvidos, cada um uma única vez, do mais recente para o mais
     * antigo: não há limite de páginas, nem o limite de 20 páginas (100 registros) da navegação do legado.
     */
    @Test
    @DisplayName("AC-25 106 registros em 22 páginas, sem limite de páginas")
    void test_ac25_106_registros_em_22_paginas_sem_limite_de_paginas() {
        // Dado: 106 registros do cartão, semeados em lote
        String card = "9999000011115555";
        List<LocalDateTime> seeded = new ArrayList<>();
        for (int i = 0; i < 106; i++) {
            seeded.add(LocalDateTime.of(2026, 1, 1, 0, 0, 0).plusMinutes(i * 37L).plusNanos(i * 1_000L));
        }
        seedBatch(card, seeded);
        List<String> expected = seeded.stream().sorted((a, b) -> b.compareTo(a)).map(TIMESTAMP_TEXT::format)
                .toList();

        // Quando: a primeira página e as continuações, até o resultado vazio
        List<Integer> pageSizes = new ArrayList<>();
        List<String> received = new ArrayList<>();
        String body = query(card);
        for (int call = 0; call < 40; call++) {
            List<String> page = timestampsOf(assertPage(search(body)));
            if (page.isEmpty()) {
                break;
            }
            pageSizes.add(page.size());
            received.addAll(page);
            body = continuation(card, page.get(page.size() - 1));
        }

        // Então: 22 páginas, 21 de 5 e a última de 1, com os 106 registros uma única vez, do mais recente ao mais antigo
        List<Integer> expectedSizes = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            expectedSizes.add(PAGE_SIZE);
        }
        expectedSizes.add(1);
        assertThat(pageSizes).containsExactlyElementsOf(expectedSizes);
        assertThat(received).hasSize(106).doesNotHaveDuplicates().containsExactlyElementsOf(expected);
    }

    // =================================================================== apoio: verificações

    /**
     * Uma página atendida: HTTP 200 e {@code records} com no máximo 5 registros, cada um com os 26 campos e o
     * {@code auth_timestamp} no formato de 6 dígitos com {@code Z}.
     */
    private static List<JsonNode> assertPage(HttpResult result) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(200);
        JsonNode records = result.body().path("records");
        assertThat(records.isArray()).as("records é uma lista; corpo: %s", result.raw()).isTrue();
        assertThat(records.size()).as("tamanho da página; corpo: %s", result.raw()).isLessThanOrEqualTo(PAGE_SIZE);
        List<JsonNode> list = new ArrayList<>();
        for (JsonNode record : records) {
            Set<String> fields = new HashSet<>();
            record.fieldNames().forEachRemaining(fields::add);
            assertThat(fields).as("campos do registro; corpo: %s", result.raw())
                    .containsExactlyInAnyOrderElementsOf(RECORD_FIELDS);
            assertThat(record.path("auth_timestamp").asText()).as("formato de auth_timestamp")
                    .matches(TIMESTAMP_PATTERN);
            list.add(record);
        }
        return list;
    }

    /** O registro semeado (AC-1) no cartão dado, com os nulos escritos como {@code null}. */
    private static void assertBaseRecordFields(JsonNode record, String card) {
        assertThat(record.path("card_number").asText()).isEqualTo(card);
        assertThat(record.path("auth_type").asText()).isEqualTo("SALE");
        assertThat(record.path("message_type").asText()).isEqualTo("AUTH01");
        assertThat(record.path("message_source").asText()).isEqualTo("ACQSYS");
        assertThat(record.path("transaction_amount").isNumber()).isTrue();
        assertThat(record.path("transaction_amount").decimalValue()).isEqualByComparingTo("150.00");
        assertThat(record.path("approved_amount").isNumber()).isTrue();
        assertThat(record.path("approved_amount").decimalValue()).isEqualByComparingTo("120.00");
        assertThat(record.path("merchant_category_code").asText()).isEqualTo("5411");
        assertThat(record.path("acquirer_country_code").asText()).isEqualTo("BRA");
        assertThat(record.path("merchant_id").asText()).isEqualTo("M12345678901234");
        assertThat(record.path("merchant_name").asText()).isEqualTo("LOJA A");
        assertThat(record.path("merchant_city").asText()).isEqualTo("SAO PAULO");
        assertThat(record.path("merchant_state").asText()).isEqualTo("SP");
        assertThat(record.path("merchant_zip").asText()).isEqualTo("01310100 ");
        assertThat(record.path("pos_entry_mode").isIntegralNumber()).isTrue();
        assertThat(record.path("pos_entry_mode").intValue()).isEqualTo(2);
        assertThat(record.path("transaction_id").asText()).isEqualTo("TX0000000000001");
        assertThat(record.path("match_status").asText()).isEqualTo("N");
        assertThat(record.path("auth_fraud").asText()).isEqualTo("Y");
        assertThat(record.path("fraud_report_date").asText()).isEqualTo("2026-03-20");
        assertThat(record.path("account_id").isIntegralNumber()).isTrue();
        assertThat(record.path("account_id").bigIntegerValue().longValueExact()).isEqualTo(12_345_678_901L);
        assertThat(record.path("customer_id").isIntegralNumber()).isTrue();
        assertThat(record.path("customer_id").bigIntegerValue().longValueExact()).isEqualTo(123_456_789L);
        for (String nullField : List.of("card_expiry_date", "auth_id_code", "auth_response_code",
                "auth_response_reason", "processing_code")) {
            assertThat(record.has(nullField)).as("%s presente", nullField).isTrue();
            assertThat(record.get(nullField).isNull()).as("%s escrito como null", nullField).isTrue();
        }
    }

    /** Consulta recusada como inválida: HTTP 422, {@code Error} com o código e a mensagem dados, sem registros. */
    private static void assertInvalid(HttpResult result, String code, String message, String description) {
        assertThat(result.status()).as("status HTTP (%s); corpo: %s", description, result.raw()).isEqualTo(422);
        assertThat(result.body().path("status").asText()).as("status (%s)", description).isEqualTo("F");
        assertThat(result.body().path("code").asText()).as("code (%s)", description).isEqualTo(code);
        assertThat(result.body().path("message").asText()).as("message (%s)", description).isEqualTo(message);
        assertThat(result.body().has("records")).as("nenhum registro devolvido (%s)", description).isFalse();
    }

    /** Recusa do chamador (401/403): o status HTTP e exatamente o corpo {@code Error} dado, sem registros. */
    private static void assertCallerRejected(HttpResult result, int httpStatus, String expectedBody,
            String description) {
        assertThat(result.status()).as("status HTTP (%s); corpo: %s", description, result.raw())
                .isEqualTo(httpStatus);
        assertThat(result.body()).as("corpo (%s); corpo: %s", description, result.raw())
                .isEqualTo(readJson(expectedBody));
        assertThat(result.body().has("records")).as("nenhum registro devolvido (%s)", description).isFalse();
    }

    private static List<String> timestampsOf(List<JsonNode> records) {
        return records.stream().map(record -> record.path("auth_timestamp").asText()).toList();
    }

    // =================================================================== apoio: HTTP

    /** O resultado de uma chamada: status HTTP, corpo cru e corpo lido como JSON (ausente se não for JSON). */
    private record HttpResult(int status, String raw, JsonNode body) {
    }

    /** Consulta com o token fictício do sistema de Gestão de fraude (escopo {@code fraud-record-query}). */
    private HttpResult search(String body) {
        return search(body, FraudRecordQueryJwtDecoder.FRAUD_MANAGEMENT_TOKEN);
    }

    /** {@code POST /api/fraud-records/search} com o corpo dado; sem cabeçalho {@code Authorization} se o token é nulo. */
    private HttpResult search(String body, String token) {
        MockHttpServletRequestBuilder builder = post(PATH).contentType(MediaType.APPLICATION_JSON).content(body);
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        try {
            MvcResult result = mockMvc.perform(builder).andReturn();
            String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            return new HttpResult(result.getResponse().getStatus(), raw, readJson(raw));
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao enviar a consulta " + body, e);
        }
    }

    /** Corpo da primeira página: só o número do cartão. */
    private static String query(String card) {
        ObjectNode body = EXACT_JSON.createObjectNode();
        body.put("card_number", card);
        return write(body);
    }

    /** Corpo da continuação: o número do cartão e o timestamp do último registro recebido. */
    private static String continuation(String card, String afterAuthTimestamp) {
        ObjectNode body = EXACT_JSON.createObjectNode();
        body.put("card_number", card);
        body.put("after_auth_timestamp", afterAuthTimestamp);
        return write(body);
    }

    private static String write(JsonNode body) {
        try {
            return EXACT_JSON.writeValueAsString(body);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static JsonNode readJson(String raw) {
        if (raw == null || raw.isBlank()) {
            return EXACT_JSON.missingNode();
        }
        try {
            return EXACT_JSON.readTree(raw);
        } catch (JsonProcessingException e) {
            return EXACT_JSON.missingNode();
        }
    }

    // =================================================================== apoio: banco

    private static final String INSERT_SQL = "INSERT INTO authorization_fraud (card_number, auth_timestamp,"
            + " auth_type, message_type, message_source, transaction_amount, approved_amount, merchant_category_code,"
            + " acquirer_country_code, merchant_id, merchant_name, merchant_city, merchant_state, merchant_zip,"
            + " pos_entry_mode, transaction_id, match_status, auth_fraud, fraud_report_date, account_id, customer_id)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    /** Semeia o registro-base (AC-1) no cartão e timestamp dados. */
    private void seed(String card, LocalDateTime authTimestamp) {
        jdbc.update(INSERT_SQL, baseValues(card, authTimestamp));
    }

    /** Semeia o registro-base nos timestamps dados, em lote. */
    private void seedBatch(String card, List<LocalDateTime> authTimestamps) {
        jdbc.batchUpdate(INSERT_SQL, authTimestamps.stream().map(ts -> baseValues(card, ts)).toList());
    }

    private static Object[] baseValues(String card, LocalDateTime authTimestamp) {
        return new Object[] {card, authTimestamp, "SALE", "AUTH01", "ACQSYS", new BigDecimal("150.00"),
            new BigDecimal("120.00"), "5411", "BRA", "M12345678901234", "LOJA A", "SAO PAULO", "SP", "01310100 ", 2,
            "TX0000000000001", "N", "Y", SYSTEM_DATE, 12_345_678_901L, 123_456_789L};
    }

    /** Os quatro registros de AC-12, gravados nesta ordem. */
    private void seedAc12Records() {
        seed(OTHER_CARD, TS_OTHER_CARD);
        seed(CARD, TS);
        seed(CARD, TS_PREVIOUS_DAY);
        seed(CARD, TS_NEXT);
    }

    /** Todas as linhas de {@code authorization_fraud}, com todas as colunas, em ordem estável. */
    private List<Map<String, Object>> rows() {
        return jdbc.query("SELECT * FROM authorization_fraud ORDER BY card_number, auth_timestamp", ROW_MAPPER);
    }

    private static final RowMapper<Map<String, Object>> ROW_MAPPER = (rs, rowNum) -> {
        ResultSetMetaData metaData = rs.getMetaData();
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 1; i <= metaData.getColumnCount(); i++) {
            Object value = switch (metaData.getColumnType(i)) {
                case Types.TIMESTAMP -> rs.getObject(i, LocalDateTime.class);
                case Types.DATE -> rs.getObject(i, LocalDate.class);
                default -> rs.getObject(i);
            };
            row.put(metaData.getColumnLabel(i).toLowerCase(Locale.ROOT), value);
        }
        return row;
    };
}
