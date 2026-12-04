// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.demo.authorization.support.MutableClock;
import com.example.demo.authorization.support.ScriptedFraudMarkingStore;
import com.example.demo.authorization.support.StubJwtDecoder;
import com.example.demo.repository.JpaAuthorizationFraudStore;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Testes de aceitação da feature 005-marcacao-e-remocao-de-fraude-em-autorizacao (AC-1 a AC-18): a Gestão de fraude
 * reporta (F) ou remove (R) a fraude de uma autorização e recebe, na mesma chamada, o status, a mensagem e os dados
 * que enviou.
 *
 * <p>Cada teste envia o pedido-base da spec pela operação {@code mark-authorization-fraud}
 * ({@code POST /api/fraud-markings}, API-1), por MockMvc com a cadeia de segurança real, mudando só o campo testado, e
 * observa o status HTTP, o corpo da resposta ({@code FraudMarkingResponse}) e as tabelas {@code authorization_fraud}
 * (ENT-1) e {@code error_log} (ENT-2), por JDBC, limpas antes de cada teste. Os registros prévios são semeados por
 * JDBC. O pedido-base é: cartão 9999000011112222, data original "260315", hora original "143005123", valores
 * 150.00/150.00, ID da transação "TX0000000000001", nome do comerciante "LOJA A", status de correspondência "N",
 * conta 12345678901 e cliente 123456789. A data corrente do sistema é 2026-03-20 ({@link MutableClock}).
 *
 * <p>Substitutos ({@code @Primary}): {@link ScriptedFraudMarkingStore}, que delega ao adaptador JPA real e falha,
 * executa uma ação antes da próxima inserção ou conta as chamadas quando o teste manda; e {@link StubJwtDecoder}, com
 * um token fictício com o escopo {@code fraud-marking} e outro sem ele. Só números de cartão fictícios (prefixo 9999).
 *
 * <p>Contrato usado (contracts.yaml e plano, "Data model"): HTTP 201/200/422/500/401/403; corpo com {@code status}
 * S/F, {@code message}, {@code error_code} ({@code invalid_input}, {@code insert_failed}, {@code update_failed}) e
 * {@code request} igual, como árvore JSON exata, ao corpo enviado; recusas com "INVALID INPUT: " seguida do texto da
 * regra do catálogo {@code FraudMarkingRejectionRule}; falha de sistema com um único erro crítico D002
 * ({@code CRITICAL}/{@code DB}) e a chave {@code <cartão>|<data> <hora>} como recebidos; 401/403 em JSON
 * ({@code Error}: {@code status}, {@code code}, {@code message}).
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        FraudMarkingAcceptanceTest.FraudMarkingSupportConfiguration.class})
class FraudMarkingAcceptanceTest {

    /** Relógio fixável, armazenamento roteirizável e decodificador de token substituto, todos {@code @Primary}. */
    @TestConfiguration(proxyBeanMethods = false)
    @Import(StubJwtDecoder.Registrar.class)
    static class FraudMarkingSupportConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        ScriptedFraudMarkingStore scriptedFraudMarkingStore(JpaAuthorizationFraudStore jpaStore) {
            return new ScriptedFraudMarkingStore(jpaStore);
        }
    }

    private static final String PATH = "/api/fraud-markings";

    private static final String CARD = "9999000011112222";
    private static final String ORIG_DATE = "260315";
    private static final String ORIG_TIME = "143005123";
    private static final String ERROR_EVENT_KEY = CARD + "|" + ORIG_DATE + " " + ORIG_TIME;

    /** A data corrente do sistema nos exemplos da spec. */
    private static final LocalDate SYSTEM_DATE = LocalDate.of(2026, 3, 20);
    /** A data de relato dos registros semeados. */
    private static final LocalDate PREVIOUS_REPORT_DATE = LocalDate.of(2026, 3, 15);

    private static final String ADD_SUCCESS = "ADD SUCCESS";
    private static final String UPDT_SUCCESS = "UPDT SUCCESS";
    private static final String INVALID_INPUT_PREFIX = "INVALID INPUT: ";

    // Textos das regras depois de "INVALID INPUT: " (plano, "Data model", FraudMarkingRejectionRule)
    private static final String RULE_ACTION = "ACTION MUST BE F OR R";
    private static final String RULE_AUTH_FRAUD = "NO ACTION AND AUTH FRAUD NOT F OR R";
    private static final String RULE_CARD = "CARD NUMBER MUST HAVE 16 CHARACTERS";
    private static final String RULE_DATE = "AUTH ORIG DATE NOT A VALID YYMMDD";
    private static final String RULE_TIME = "AUTH ORIG TIME NOT A VALID HHMMSSMMM";
    private static final String RULE_ACCOUNT = "ACCOUNT ID NOT NUMERIC UP TO 11 DIGITS";
    private static final String RULE_CUSTOMER = "CUSTOMER ID NOT NUMERIC UP TO 9 DIGITS";

    /** Leitor JSON exato (decimais e inteiros sem ponto flutuante, zeros à direita preservados), como o da 004. */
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
    ScriptedFraudMarkingStore fraudStore;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        jdbc.update("DELETE FROM authorization_fraud");
        jdbc.update("DELETE FROM error_log");
        jdbc.update("DELETE FROM pending_authorization_detail");
        jdbc.update("DELETE FROM pending_authorization_summary");
        fraudStore.reset();
        clock.reset();
        clock.setDate(SYSTEM_DATE);
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp
     * 2026-03-15 14:30:05.123000, quando a Gestão de fraude envia o pedido-base com a ação "F", então é criado um único
     * Registro de fraude identificado por esse cartão e esse timestamp, com indicador de fraude "Y", data de relato
     * 2026-03-20, conta 12345678901 e cliente 123456789 como recebidos no pedido e os demais dados da autorização do
     * pedido, e a resposta tem status "S" e mensagem "ADD SUCCESS".
     */
    @Test
    @DisplayName("AC-1 reportar sem registro cria o registro com Y e responde ADD SUCCESS")
    void test_ac1_reportar_sem_registro_cria_registro_y_e_responde_add_success() {
        // Dado: nenhum registro para a chave (tabelas limpas)
        MarkingRequest request = base().text("action", "F");

        // Quando
        HttpResult result = send(request);

        // Então
        assertSuccess(result, 201, ADD_SUCCESS, request);
        assertThat(fraudRows()).containsExactly(expectedCreatedRow("Y"));
        assertThat(errorRows()).isEmpty();
        // BR-12: só o Registro de fraude muda
        assertThat(count("pending_authorization_detail")).isZero();
        assertThat(count("pending_authorization_summary")).isZero();
    }

    /**
     * AC-2 (US-1) Dado o pedido-base com a ação "F", com data original "260315" e hora original "143005123", quando o
     * Registro de fraude é criado, então o timestamp do registro é 2026-03-15 14:30:05.123000: o ano de dois dígitos é
     * completado com o século corrente (26 vira 2026), a hora, o minuto, o segundo e os milissegundos são tomados por
     * posição, e a fração de segundo é completada com zeros até 6 dígitos, sem conversão de fuso horário.
     */
    @Test
    @DisplayName("AC-2 timestamp composto da data e da hora originais, com microssegundos")
    void test_ac2_timestamp_composto_da_data_e_hora_originais_com_microssegundos() {
        // Quando
        HttpResult result = send(base().text("action", "F"));

        // Então
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(201);
        assertThat(singleRow().authTimestamp()).isEqualTo(LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_000_000));
    }

    /**
     * AC-3 (US-1) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123000, com
     * indicador de fraude "N", data de relato 2026-03-15, valor da transação 150,00 e nome do comerciante "LOJA A",
     * quando a Gestão de fraude envia o pedido-base com a ação "F", mas com valor da transação 200,00 e nome do
     * comerciante "LOJA B", então continua existindo um único Registro de fraude para essa chave, com indicador de
     * fraude "Y" e data de relato 2026-03-20, os demais campos mantêm os valores anteriores (valor da transação 150,00
     * e nome do comerciante "LOJA A"), e a resposta tem status "S" e mensagem "UPDT SUCCESS".
     */
    @Test
    @DisplayName("AC-3 reportar com registro existente atualiza só o indicador e a data de relato")
    void test_ac3_reportar_com_registro_existente_atualiza_so_indicador_e_data() {
        // Dado
        seed(at(123), "N", PREVIOUS_REPORT_DATE);
        FraudRow before = singleRow();
        MarkingRequest request = base().text("action", "F").raw("transaction_amount", "200.00")
                .text("merchant_name", "LOJA B");

        // Quando
        HttpResult result = send(request);

        // Então
        assertSuccess(result, 200, UPDT_SUCCESS, request);
        assertThat(fraudRows()).containsExactly(before.withFraud("Y", SYSTEM_DATE));
        assertThat(singleRow().transactionAmount()).isEqualByComparingTo("150.00");
        assertThat(singleRow().merchantName()).isEqualTo("LOJA A");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-4 (US-1) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123000 e
     * indicador de fraude "N", quando a Gestão de fraude envia o pedido-base com a ação "F" e a hora original
     * "143005124", um milissegundo depois, então é criado um segundo Registro de fraude com o timestamp
     * 2026-03-15 14:30:05.124000 e indicador "Y", a resposta tem status "S" e mensagem "ADD SUCCESS", e o registro de
     * 14:30:05.123000 permanece sem nenhuma mudança (indicador "N").
     */
    @Test
    @DisplayName("AC-4 um milissegundo depois cria um segundo registro sem tocar o primeiro")
    void test_ac4_um_milissegundo_depois_cria_segundo_registro_sem_tocar_o_primeiro() {
        // Dado
        seed(at(123), "N", PREVIOUS_REPORT_DATE);
        FraudRow first = singleRow();
        MarkingRequest request = base().text("action", "F").text("auth_orig_time", "143005124");

        // Quando
        HttpResult result = send(request);

        // Então
        assertSuccess(result, 201, ADD_SUCCESS, request);
        assertThat(fraudRows()).hasSize(2);
        assertThat(rowAt(123)).isEqualTo(first);
        assertThat(rowAt(123).authFraud()).isEqualTo("N");
        assertThat(rowAt(124).authFraud()).isEqualTo("Y");
        assertThat(rowAt(124).fraudReportDate()).isEqualTo(SYSTEM_DATE);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-7 (US-1) Dado que não existe Registro de fraude para a chave do pedido-base, quando a Gestão de fraude envia
     * o pedido-base sem a ação e com o indicador de fraude da autorização "F", então o registro é criado com indicador
     * de fraude "Y"; e quando envia o pedido-base com a ação "R" e o indicador de fraude da autorização "F", então o
     * registro é criado com indicador "N": a ação informada prevalece sobre o indicador da autorização, que só é usado
     * quando a ação não é informada.
     */
    @Test
    @DisplayName("AC-7 a ação prevalece e o indicador da autorização só vale sem ação")
    void test_ac7_acao_prevalece_e_indicador_da_autorizacao_so_vale_sem_acao() {
        // Dado: duas chaves distintas, sem registro
        MarkingRequest withoutAction = base().text("auth_fraud", "F");
        MarkingRequest withAction = base().text("action", "R").text("auth_fraud", "F")
                .text("auth_orig_time", "143005124");

        // Quando
        HttpResult first = send(withoutAction);
        HttpResult second = send(withAction);

        // Então
        assertSuccess(first, 201, ADD_SUCCESS, withoutAction);
        assertSuccess(second, 201, ADD_SUCCESS, withAction);
        assertThat(rowAt(123).authFraud()).as("sem ação, indicador da autorização \"F\"").isEqualTo("Y");
        assertThat(rowAt(124).authFraud()).as("ação \"R\", indicador da autorização \"F\"").isEqualTo("N");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-16 (US-1) Dado que não existe Registro de fraude para a chave do pedido-base, quando a Gestão de fraude envia
     * o pedido-base com a ação "F" e o status de correspondência da autorização "P", então o Registro de fraude é
     * criado com status de correspondência "N", como no registro por evento da funcionalidade 004; o mesmo vale para
     * "D", "E" e "M", e "Y" é gravado como "Y".
     */
    @Test
    @DisplayName("AC-16 status de correspondência gravado só como Y ou N")
    void test_ac16_status_de_correspondencia_gravado_so_como_y_ou_n() {
        // Dado: uma chave distinta por valor (hora original 143005124, 143005125, ...)
        List<String> received = List.of("P", "D", "E", "M", "Y");
        Map<Integer, String> byMillis = new LinkedHashMap<>();

        // Quando
        int millis = 123;
        for (String value : received) {
            millis++;
            byMillis.put(millis, value);
            MarkingRequest request = base().text("action", "F").text("auth_orig_time", time(millis))
                    .text("match_status", value);
            assertSuccess(send(request), 201, ADD_SUCCESS, request);
        }

        // Então
        for (Map.Entry<Integer, String> entry : byMillis.entrySet()) {
            String expected = "Y".equals(entry.getValue()) ? "Y" : "N";
            assertThat(rowAt(entry.getKey()).matchStatus())
                    .as("status de correspondência \"%s\"", entry.getValue()).isEqualTo(expected);
        }
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-17 (US-1) Dado que não existe Registro de fraude para a chave do pedido-base, quando dois pedidos com a ação
     * "F" para essa mesma chave são processados ao mesmo tempo, então existe ao final um único Registro de fraude para
     * a chave, com indicador "Y", e as duas respostas têm status "S": uma com a mensagem "ADD SUCCESS" e a outra com
     * "UPDT SUCCESS".
     */
    @Test
    @DisplayName("AC-17 dois pedidos simultâneos terminam com um registro, um ADD e um UPDT")
    void test_ac17_dois_pedidos_simultaneos_terminam_com_um_registro_add_e_updt() {
        // Dado: logo antes da inserção do pedido A, o pedido B, da mesma chave, é processado inteiro (em outra thread,
        // como outra chamada HTTP) e cria o registro; A então encontra a chave já existente
        MarkingRequest requestA = base().text("action", "F");
        MarkingRequest requestB = base().text("action", "F");
        AtomicReference<HttpResult> resultB = new AtomicReference<>();
        fraudStore.runBeforeNextInsert(() -> resultB.set(
                CompletableFuture.supplyAsync(() -> send(requestB)).orTimeout(60, TimeUnit.SECONDS).join()));

        // Quando
        HttpResult resultA = send(requestA);

        // Então
        assertSuccess(resultA, 200, UPDT_SUCCESS, requestA);
        assertThat(resultB.get()).as("resposta do pedido B (processado antes da inserção de A)").isNotNull();
        assertSuccess(resultB.get(), 201, ADD_SUCCESS, requestB);
        List<FraudRow> rows = fraudRows();
        assertThat(rows).hasSize(1);
        assertThat(rows.get(0).cardNumber()).isEqualTo(CARD);
        assertThat(rows.get(0).authTimestamp()).isEqualTo(at(123));
        assertThat(rows.get(0).authFraud()).isEqualTo("Y");
        assertThat(errorRows()).isEmpty();
        // Sem nova tentativa: duas inserções (B e A) e uma atualização (A)
        assertThat(fraudStore.insertCalls()).isEqualTo(2);
        assertThat(fraudStore.updateCalls()).isEqualTo(1);
    }

    // =================================================================== US-2

    /**
     * AC-5 (US-2) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123000, com
     * indicador de fraude "Y" e data de relato 2026-03-15, quando a Gestão de fraude envia o pedido-base com a ação
     * "R", então o mesmo registro passa a ter indicador de fraude "N" e data de relato 2026-03-20, sem criar outro
     * registro e sem mudar os demais campos, e a resposta tem status "S" e mensagem "UPDT SUCCESS".
     */
    @Test
    @DisplayName("AC-5 remover com registro existente passa o indicador para N")
    void test_ac5_remover_com_registro_existente_passa_indicador_para_n() {
        // Dado
        seed(at(123), "Y", PREVIOUS_REPORT_DATE);
        FraudRow before = singleRow();
        MarkingRequest request = base().text("action", "R");

        // Quando
        HttpResult result = send(request);

        // Então
        assertSuccess(result, 200, UPDT_SUCCESS, request);
        assertThat(fraudRows()).containsExactly(before.withFraud("N", SYSTEM_DATE));
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-6 (US-2) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp
     * 2026-03-15 14:30:05.123000, quando a Gestão de fraude envia o pedido-base com a ação "R", então é criado um
     * único Registro de fraude para essa chave, com indicador de fraude "N" e data de relato 2026-03-20, e a resposta
     * tem status "S" e mensagem "ADD SUCCESS".
     */
    @Test
    @DisplayName("AC-6 remover sem registro cria o registro com N")
    void test_ac6_remover_sem_registro_cria_registro_com_n() {
        // Dado
        MarkingRequest request = base().text("action", "R");

        // Quando
        HttpResult result = send(request);

        // Então
        assertSuccess(result, 201, ADD_SUCCESS, request);
        FraudRow row = singleRow();
        assertThat(row.cardNumber()).isEqualTo(CARD);
        assertThat(row.authTimestamp()).isEqualTo(at(123));
        assertThat(row.authFraud()).isEqualTo("N");
        assertThat(row.fraudReportDate()).isEqualTo(SYSTEM_DATE);
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-3

    /**
     * AC-8 (US-3) Dado que não existe Registro de fraude para a chave do pedido-base, quando a Gestão de fraude envia
     * o pedido-base com a ação "F" e o nome do comerciante com 30 caracteres, "LOJA DE CONVENIENCIA CENTRO 01", então
     * o Registro de fraude é criado com o nome "LOJA DE CONVENIENCIA C" (os 22 primeiros), e a resposta traz, além do
     * status "S" e da mensagem "ADD SUCCESS", a ação, os dados da autorização, a conta e o cliente exatamente como
     * foram recebidos, inclusive o nome do comerciante com os 30 caracteres.
     */
    @Test
    @DisplayName("AC-8 nome truncado no registro e resposta com os dados como recebidos")
    void test_ac8_nome_truncado_no_registro_e_resposta_com_dados_como_recebidos() {
        // Dado
        MarkingRequest request = base().text("action", "F").text("merchant_name", "LOJA DE CONVENIENCIA CENTRO 01");

        // Quando
        HttpResult result = send(request);

        // Então
        assertSuccess(result, 201, ADD_SUCCESS, request);
        assertThat(result.body().path("request").path("merchant_name").asText())
                .isEqualTo("LOJA DE CONVENIENCIA CENTRO 01");
        assertThat(result.body().path("request").path("action").asText()).isEqualTo("F");
        assertThat(singleRow().merchantName()).isEqualTo("LOJA DE CONVENIENCIA C");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-9 (US-3) Dado que não existe Registro de fraude para a chave do pedido-base, quando a Gestão de fraude envia
     * o pedido-base com a ação "F" e a criação do Registro de fraude falha por um motivo técnico diferente de já
     * existir registro para a chave (por exemplo, o armazenamento está indisponível), então nenhum Registro de fraude é
     * criado ou alterado, nada é tentado de novo, um único erro crítico é registrado no Registro de erro, e a resposta
     * tem status "F", os dados recebidos inalterados e a mensagem "SYSTEM ERROR DB2 CODE " seguida do código numérico
     * do erro informado pelo armazenamento, com sinal e zeros à esquerda até 6 posições (zero quando o armazenamento
     * não informa código), de ", STATE " e do estado do erro, de 5 caracteres, informado pelo armazenamento; por
     * exemplo, para o código -911 e o estado "40001", a mensagem é "SYSTEM ERROR DB2 CODE -00911, STATE 40001".
     */
    @Test
    @DisplayName("AC-9 falha técnica na criação responde SYSTEM ERROR sem gravar")
    void test_ac9_falha_tecnica_na_criacao_responde_system_error_sem_gravar() {
        // Dado
        fraudStore.failNextInsert(-911, "40001");
        MarkingRequest request = base().text("action", "F");

        // Quando
        HttpResult result = send(request);

        // Então
        assertFailure(result, 500, "insert_failed", "SYSTEM ERROR DB2 CODE -00911, STATE 40001", request);
        assertThat(fraudRows()).isEmpty();
        assertThat(fraudStore.insertCalls()).as("inserções tentadas").isEqualTo(1);
        assertThat(fraudStore.updateCalls()).as("atualizações tentadas").isZero();
        assertSingleCriticalError();
    }

    /**
     * AC-9 (US-3), armazenamento sem código: quando a criação falha por motivo técnico e o armazenamento não informa
     * código numérico, a mensagem traz o código zero com sinal e zeros à esquerda até 6 posições,
     * "SYSTEM ERROR DB2 CODE +00000, STATE 40001", e nada é gravado nem tentado de novo.
     */
    @Test
    @DisplayName("AC-9 armazenamento sem código responde código zero")
    void test_ac9_armazenamento_sem_codigo_responde_codigo_zero() {
        // Dado
        fraudStore.failNextInsert(null, "40001");
        MarkingRequest request = base().text("action", "F");

        // Quando
        HttpResult result = send(request);

        // Então
        assertFailure(result, 500, "insert_failed", "SYSTEM ERROR DB2 CODE +00000, STATE 40001", request);
        assertThat(fraudRows()).isEmpty();
        assertThat(fraudStore.insertCalls()).as("inserções tentadas").isEqualTo(1);
        assertThat(fraudStore.updateCalls()).as("atualizações tentadas").isZero();
        assertSingleCriticalError();
    }

    /**
     * AC-10 (US-3) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123000,
     * com indicador de fraude "N" e data de relato 2026-03-15, quando a Gestão de fraude envia o pedido-base com a
     * ação "F" e a atualização do registro falha por motivo técnico, então o registro permanece com indicador "N" e
     * data de relato 2026-03-15, nada é tentado de novo, um único erro crítico é registrado no Registro de erro, e a
     * resposta tem status "F", os dados recebidos inalterados e a mensagem "UPDT ERROR DB2 CODE " seguida do código
     * numérico do erro informado pelo armazenamento, com sinal e zeros à esquerda até 6 posições (zero quando o
     * armazenamento não informa código), de ", STATE " e do estado do erro, de 5 caracteres; por exemplo, para o
     * código -911 e o estado "40001", a mensagem é "UPDT ERROR DB2 CODE -00911, STATE 40001".
     */
    @Test
    @DisplayName("AC-10 falha técnica na atualização responde UPDT ERROR sem alterar")
    void test_ac10_falha_tecnica_na_atualizacao_responde_updt_error_sem_alterar() {
        // Dado
        seed(at(123), "N", PREVIOUS_REPORT_DATE);
        FraudRow before = singleRow();
        fraudStore.failNextUpdate(-911, "40001");
        MarkingRequest request = base().text("action", "F");

        // Quando
        HttpResult result = send(request);

        // Então
        assertFailure(result, 500, "update_failed", "UPDT ERROR DB2 CODE -00911, STATE 40001", request);
        assertThat(fraudRows()).containsExactly(before);
        assertThat(singleRow().authFraud()).isEqualTo("N");
        assertThat(singleRow().fraudReportDate()).isEqualTo(PREVIOUS_REPORT_DATE);
        assertThat(fraudStore.insertCalls()).as("inserções tentadas").isEqualTo(1);
        assertThat(fraudStore.updateCalls()).as("atualizações tentadas").isEqualTo(1);
        assertSingleCriticalError();
    }

    // =================================================================== US-4

    /**
     * AC-11 (US-4) Dado o pedido-base, quando a ação chega como "X", "Y", "f" ou "r", ou quando a ação não é informada
     * e o indicador de fraude da autorização também não é informado, está vazio ou tem valor diferente de "F" e "R",
     * então o pedido é recusado, nenhum Registro de fraude é criado ou alterado, nada é registrado no Registro de erro,
     * e a resposta tem status "F", os dados recebidos inalterados e uma mensagem que começa com "INVALID INPUT: "
     * seguida da regra violada.
     */
    @Test
    @DisplayName("AC-11 ação ou indicador inválido recusa sem gravar nem registrar erro")
    void test_ac11_acao_ou_indicador_invalido_recusa_sem_gravar_nem_registrar_erro() {
        // Quando / Então: ação informada com outro valor
        for (String action : List.of("X", "Y", "f", "r")) {
            assertRejected(base().text("action", action), RULE_ACTION);
        }

        // Quando / Então: sem ação e sem indicador válido
        assertRejected(base(), RULE_AUTH_FRAUD);
        assertRejected(base().text("auth_fraud", ""), RULE_AUTH_FRAUD);
        assertRejected(base().text("auth_fraud", "X"), RULE_AUTH_FRAUD);

        assertThat(fraudRows()).isEmpty();
    }

    /**
     * AC-12 (US-4) Dado o pedido-base com a ação "F", quando o número do cartão chega ausente, com 15 caracteres,
     * "999900001111222", ou com 17 caracteres, "99990000111122223", então o pedido é recusado, nenhum Registro de
     * fraude é criado ou alterado, e a resposta tem status "F", os dados recebidos inalterados e uma mensagem que
     * começa com "INVALID INPUT: " seguida da regra violada.
     */
    @Test
    @DisplayName("AC-12 cartão ausente ou sem 16 caracteres recusa")
    void test_ac12_cartao_ausente_ou_sem_16_caracteres_recusa() {
        assertRejected(base().text("action", "F").absent("card_number"), RULE_CARD);
        assertRejected(base().text("action", "F").text("card_number", "999900001111222"), RULE_CARD);
        assertRejected(base().text("action", "F").text("card_number", "99990000111122223"), RULE_CARD);

        assertThat(fraudRows()).isEmpty();
    }

    /**
     * AC-13 (US-4) Dado o pedido-base com a ação "F", quando a data original da autorização chega ausente, como
     * "261315" (mês 13), "260230" (30 de fevereiro) ou "26AB15", ou a hora original chega ausente, como "250000000"
     * (hora 25), "146005000" (minuto 60) ou "14300512" (8 dígitos), então o pedido é recusado, o sistema não usa a
     * data nem a hora do próprio relógio no lugar delas, nenhum Registro de fraude é criado ou alterado, e a resposta
     * tem status "F", os dados recebidos inalterados e uma mensagem que começa com "INVALID INPUT: " seguida da regra
     * violada.
     */
    @Test
    @DisplayName("AC-13 data ou hora original inválida recusa sem usar o relógio")
    void test_ac13_data_ou_hora_original_invalida_recusa_sem_usar_o_relogio() {
        // Dado: o relógio do sistema está fixado em 2026-03-20 e não pode substituir a data nem a hora

        // Quando / Então: data original
        assertRejected(base().text("action", "F").absent("auth_orig_date"), RULE_DATE);
        for (String date : List.of("261315", "260230", "26AB15")) {
            assertRejected(base().text("action", "F").text("auth_orig_date", date), RULE_DATE);
        }

        // Quando / Então: hora original
        assertRejected(base().text("action", "F").absent("auth_orig_time"), RULE_TIME);
        for (String time : List.of("250000000", "146005000", "14300512")) {
            assertRejected(base().text("action", "F").text("auth_orig_time", time), RULE_TIME);
        }

        assertThat(fraudRows()).isEmpty();
    }

    /**
     * AC-14 (US-4) Dado o pedido-base com a ação "F", quando a conta chega ausente, como "ABC" ou como 100000000000
     * (12 dígitos), ou o cliente chega ausente, como "XYZ" ou como 1000000000 (10 dígitos), então o pedido é recusado,
     * nenhum Registro de fraude é criado ou alterado, e a resposta tem status "F", os dados recebidos inalterados e
     * uma mensagem que começa com "INVALID INPUT: " seguida da regra violada; e a conta 99999999999 e o cliente
     * 999999999 são aceitos.
     */
    @Test
    @DisplayName("AC-14 conta ou cliente inválido recusa e os limites são aceitos")
    void test_ac14_conta_ou_cliente_invalido_recusa_e_limites_sao_aceitos() {
        // Quando / Então: conta
        assertRejected(base().text("action", "F").absent("account_id"), RULE_ACCOUNT);
        assertRejected(base().text("action", "F").text("account_id", "ABC"), RULE_ACCOUNT);
        assertRejected(base().text("action", "F").raw("account_id", "100000000000"), RULE_ACCOUNT);

        // Quando / Então: cliente
        assertRejected(base().text("action", "F").absent("customer_id"), RULE_CUSTOMER);
        assertRejected(base().text("action", "F").text("customer_id", "XYZ"), RULE_CUSTOMER);
        assertRejected(base().text("action", "F").raw("customer_id", "1000000000"), RULE_CUSTOMER);
        assertThat(fraudRows()).isEmpty();

        // Quando / Então: os limites são aceitos
        MarkingRequest limits = base().text("action", "F").raw("account_id", "99999999999")
                .raw("customer_id", "999999999");
        assertSuccess(send(limits), 201, ADD_SUCCESS, limits);
        assertThat(singleRow().accountId()).isEqualTo(99_999_999_999L);
        assertThat(singleRow().customerId()).isEqualTo(999_999_999L);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-15 (US-4) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123000,
     * com indicador de fraude "N" e data de relato 2026-03-15, quando a Gestão de fraude envia o pedido-base com a
     * ação "F", mas com a conta "ABC", então o pedido é recusado antes de qualquer gravação, o registro existente
     * permanece com indicador "N" e data de relato 2026-03-15, e a resposta tem status "F", os dados recebidos
     * inalterados e uma mensagem que começa com "INVALID INPUT: " seguida da regra violada.
     */
    @Test
    @DisplayName("AC-15 pedido inválido não altera o registro existente")
    void test_ac15_pedido_invalido_nao_altera_registro_existente() {
        // Dado
        seed(at(123), "N", PREVIOUS_REPORT_DATE);

        // Quando / Então
        assertRejected(base().text("action", "F").text("account_id", "ABC"), RULE_ACCOUNT);
        FraudRow row = singleRow();
        assertThat(row.authFraud()).isEqualTo("N");
        assertThat(row.fraudReportDate()).isEqualTo(PREVIOUS_REPORT_DATE);
        assertThat(fraudStore.insertCalls()).as("nenhuma gravação tentada").isZero();
        assertThat(fraudStore.updateCalls()).as("nenhuma gravação tentada").isZero();
    }

    /**
     * AC-18 (US-4) Dado que não existe Registro de fraude para a chave do pedido-base, quando um chamador não
     * autenticado pelo provedor de identidade corporativo, ou autenticado mas sem a permissão própria da marcação e
     * remoção de fraude, envia o pedido-base com a ação "F", então o pedido é recusado e nenhum Registro de fraude é
     * criado ou alterado. Aqui: o chamador não autenticado (sem token e com token inválido).
     */
    @Test
    @DisplayName("AC-18 chamador não autenticado é recusado sem gravar")
    void test_ac18_chamador_nao_autenticado_e_recusado_sem_gravar() {
        MarkingRequest request = base().text("action", "F");

        // Quando / Então: sem token
        assertCallerRejected(send(request, null), 401, "unauthenticated", "UNAUTHENTICATED CALLER");

        // Quando / Então: token que o provedor não reconhece
        assertCallerRejected(send(request, StubJwtDecoder.INVALID_TOKEN), 401, "unauthenticated",
                "UNAUTHENTICATED CALLER");

        assertThat(fraudRows()).isEmpty();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-18 (US-4) Dado que não existe Registro de fraude para a chave do pedido-base, quando um chamador não
     * autenticado pelo provedor de identidade corporativo, ou autenticado mas sem a permissão própria da marcação e
     * remoção de fraude, envia o pedido-base com a ação "F", então o pedido é recusado e nenhum Registro de fraude é
     * criado ou alterado. Aqui: o chamador autenticado sem a permissão (sem o escopo {@code fraud-marking}).
     */
    @Test
    @DisplayName("AC-18 chamador sem a permissão é recusado sem gravar")
    void test_ac18_chamador_sem_permissao_e_recusado_sem_gravar() {
        MarkingRequest request = base().text("action", "F");

        // Quando
        HttpResult result = send(request, StubJwtDecoder.NO_PERMISSION_TOKEN);

        // Então
        assertCallerRejected(result, 403, "forbidden", "CALLER WITHOUT FRAUD MARKING PERMISSION");
        assertThat(fraudRows()).isEmpty();
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== apoio: verificações

    /** Sucesso: o status HTTP dado, "S", a mensagem dada e o pedido devolvido como recebido. */
    private static void assertSuccess(HttpResult result, int httpStatus, String message, MarkingRequest sent) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        assertThat(result.body().path("status").asText()).as("status; corpo: %s", result.raw()).isEqualTo("S");
        assertThat(result.body().path("message").asText()).as("mensagem; corpo: %s", result.raw()).isEqualTo(message);
        assertEcho(result, sent);
    }

    /** Falha: o status HTTP dado, "F", o código técnico, a mensagem dada e o pedido devolvido como recebido. */
    private static void assertFailure(HttpResult result, int httpStatus, String errorCode, String message,
            MarkingRequest sent) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        assertThat(result.body().path("status").asText()).as("status; corpo: %s", result.raw()).isEqualTo("F");
        assertThat(result.body().path("error_code").asText()).as("error_code; corpo: %s", result.raw())
                .isEqualTo(errorCode);
        assertThat(result.body().path("message").asText()).as("mensagem; corpo: %s", result.raw()).isEqualTo(message);
        assertEcho(result, sent);
    }

    /** O objeto {@code request} da resposta é, como árvore JSON exata, o corpo enviado (BR-8). */
    private static void assertEcho(HttpResult result, MarkingRequest sent) {
        assertThat(result.body().path("request")).as("request devolvido; corpo: %s", result.raw())
                .isEqualTo(sent.tree());
    }

    /**
     * Envia o pedido com o token autorizado e verifica a recusa: HTTP 422, "F", {@code invalid_input}, a mensagem
     * "INVALID INPUT: " seguida do texto da regra, o pedido devolvido como recebido, nenhuma linha criada ou alterada
     * em {@code authorization_fraud} e nada em {@code error_log}.
     */
    private void assertRejected(MarkingRequest request, String ruleText) {
        List<FraudRow> before = fraudRows();

        HttpResult result = send(request);

        assertThat(result.status()).as("status HTTP de %s; corpo: %s", request.json(), result.raw()).isEqualTo(422);
        assertThat(result.body().path("status").asText()).as("status de %s", request.json()).isEqualTo("F");
        assertThat(result.body().path("error_code").asText()).as("error_code de %s", request.json())
                .isEqualTo("invalid_input");
        assertThat(result.body().path("message").asText()).as("mensagem de %s", request.json())
                .startsWith(INVALID_INPUT_PREFIX)
                .isEqualTo(INVALID_INPUT_PREFIX + ruleText);
        assertEcho(result, request);
        assertThat(fraudRows()).as("authorization_fraud sem mudança (%s)", request.json()).isEqualTo(before);
        assertThat(errorRows()).as("error_log vazio (%s)", request.json()).isEmpty();
    }

    /**
     * Recusa do chamador (401/403): o status HTTP dado e o corpo {@code Error} em JSON, com o código e a mensagem
     * definidos em contracts.yaml.
     */
    private static void assertCallerRejected(HttpResult result, int httpStatus, String code, String message) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        assertThat(result.body().path("status").asText()).as("status; corpo: %s", result.raw()).isEqualTo("F");
        assertThat(result.body().path("code").asText()).as("code; corpo: %s", result.raw()).isEqualTo(code);
        assertThat(result.body().path("message").asText()).as("mensagem; corpo: %s", result.raw()).isEqualTo(message);
    }

    /** Um único erro crítico de falha de sistema (D002, {@code CRITICAL}/{@code DB}), com a chave como recebida. */
    private void assertSingleCriticalError() {
        List<ErrorRow> errors = errorRows();
        assertThat(errors).as("um único registro em error_log").hasSize(1);
        ErrorRow error = errors.get(0);
        assertThat(error.locationCode()).isEqualTo("D002");
        assertThat(error.level()).isEqualTo("CRITICAL");
        assertThat(error.subsystem()).isEqualTo("DB");
        assertThat(error.eventKey()).isEqualTo(ERROR_EVENT_KEY);
    }

    // =================================================================== apoio: HTTP

    /** O resultado de uma chamada: status HTTP, corpo cru e corpo lido como JSON (ausente se não for JSON). */
    private record HttpResult(int status, String raw, JsonNode body) {
    }

    /** Envia o pedido com o token fictício do sistema de Gestão de fraude (escopo {@code fraud-marking}). */
    private HttpResult send(MarkingRequest request) {
        return send(request, StubJwtDecoder.AUTHORIZED_TOKEN);
    }

    /** Envia o pedido por {@code POST /api/fraud-markings}; sem token quando {@code token} é nulo. */
    private HttpResult send(MarkingRequest request, String token) {
        MockHttpServletRequestBuilder builder = post(PATH).contentType(MediaType.APPLICATION_JSON)
                .content(request.json());
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        try {
            MvcResult result = mockMvc.perform(builder).andReturn();
            String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            return new HttpResult(result.getResponse().getStatus(), raw, readJson(raw));
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao enviar o pedido " + request.json(), e);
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

    /** Semeia um Registro de fraude do cartão base, com valor 150,00 e nome do comerciante "LOJA A". */
    private void seed(LocalDateTime authTimestamp, String authFraud, LocalDate fraudReportDate) {
        jdbc.update("INSERT INTO authorization_fraud (card_number, auth_timestamp, auth_type, merchant_id,"
                + " merchant_name, merchant_zip, transaction_id, transaction_amount, approved_amount, match_status,"
                + " auth_fraud, fraud_report_date, account_id, customer_id)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                CARD, Timestamp.valueOf(authTimestamp), "    ", "MERCH0000000001", "LOJA A", "123456789",
                "TX0000000000001", new BigDecimal("150.00"), new BigDecimal("150.00"), "N", authFraud,
                Date.valueOf(fraudReportDate), 12_345_678_901L, 123_456_789L);
    }

    private List<FraudRow> fraudRows() {
        return jdbc.query("SELECT * FROM authorization_fraud ORDER BY card_number, auth_timestamp", FRAUD_ROW_MAPPER);
    }

    private List<ErrorRow> errorRows() {
        return jdbc.query("SELECT * FROM error_log ORDER BY id", ERROR_ROW_MAPPER);
    }

    private int count(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }

    private FraudRow singleRow() {
        List<FraudRow> rows = fraudRows();
        assertThat(rows).as("um único Registro de fraude").hasSize(1);
        return rows.get(0);
    }

    /** O registro do cartão base em 2026-03-15 14:30:05 e {@code millis} milissegundos. */
    private FraudRow rowAt(int millis) {
        List<FraudRow> found = fraudRows().stream()
                .filter(row -> CARD.equals(row.cardNumber()) && at(millis).equals(row.authTimestamp()))
                .toList();
        assertThat(found).as("registro de 14:30:05.%03d", millis).hasSize(1);
        return found.get(0);
    }

    /** 2026-03-15 14:30:05 e {@code millis} milissegundos (a fração completada com zeros até microssegundos). */
    private static LocalDateTime at(int millis) {
        return LocalDateTime.of(2026, 3, 15, 14, 30, 5, millis * 1_000_000);
    }

    /** A hora original HHMMSSmmm de 14:30:05 e {@code millis} milissegundos. */
    private static String time(int millis) {
        return String.format("143005%03d", millis);
    }

    /**
     * O registro criado pelo pedido-base (AC-1), com as 24 colunas: os campos ausentes do pedido nulos ou em espaços
     * pelas regras da 004, o indicador de fraude dado e a data de relato do sistema.
     */
    private static FraudRow expectedCreatedRow(String authFraud) {
        return new FraudRow(CARD, at(123), "    ", null, null, null, null, null, null, null, " ".repeat(15), "LOJA A",
                null, null, " ".repeat(9), "TX0000000000001", new BigDecimal("150.00"), new BigDecimal("150.00"),
                null, "N", authFraud, SYSTEM_DATE, 12_345_678_901L, 123_456_789L);
    }

    private static String padRight(String value, int length) {
        if (value == null) {
            return null;
        }
        return value + " ".repeat(Math.max(0, length - value.length()));
    }

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    private static final RowMapper<FraudRow> FRAUD_ROW_MAPPER = (rs, rowNum) -> new FraudRow(
            padRight(rs.getString("card_number"), 16),
            rs.getObject("auth_timestamp", LocalDateTime.class),
            padRight(rs.getString("auth_type"), 4),
            padRight(rs.getString("card_expiry_date"), 4),
            rs.getString("message_type"),
            rs.getString("message_source"),
            rs.getString("processing_code"),
            rs.getString("merchant_category_code"),
            padRight(rs.getString("acquirer_country_code"), 3),
            nullableInt(rs, "pos_entry_mode"),
            padRight(rs.getString("merchant_id"), 15),
            rs.getString("merchant_name"),
            rs.getString("merchant_city"),
            rs.getString("merchant_state"),
            padRight(rs.getString("merchant_zip"), 9),
            padRight(rs.getString("transaction_id"), 15),
            rs.getBigDecimal("transaction_amount"),
            rs.getBigDecimal("approved_amount"),
            rs.getString("auth_response_code"),
            padRight(rs.getString("match_status"), 1),
            padRight(rs.getString("auth_fraud"), 1),
            rs.getObject("fraud_report_date", LocalDate.class),
            rs.getLong("account_id"),
            rs.getLong("customer_id"));

    private static final RowMapper<ErrorRow> ERROR_ROW_MAPPER = (rs, rowNum) -> new ErrorRow(
            rs.getString("location_code"),
            rs.getString("level"),
            rs.getString("subsystem"),
            rs.getString("error_code_1"),
            rs.getString("error_code_2"),
            rs.getString("message"),
            rs.getString("event_key"));

    /**
     * Uma linha de {@code authorization_fraud} (as 24 colunas). As colunas {@code char} vêm completadas com espaços
     * até o tamanho da coluna, qualquer que seja a forma como o banco as devolve.
     */
    private record FraudRow(String cardNumber, LocalDateTime authTimestamp, String authType, String cardExpiryDate,
            String messageType, String messageSource, String processingCode, String merchantCategoryCode,
            String acquirerCountryCode, Integer posEntryMode, String merchantId, String merchantName,
            String merchantCity, String merchantState, String merchantZip, String transactionId,
            BigDecimal transactionAmount, BigDecimal approvedAmount, String authResponseCode, String matchStatus,
            String authFraud, LocalDate fraudReportDate, Long accountId, Long customerId) {

        /** O mesmo registro com outro indicador de fraude e outra data de relato (BR-7). */
        FraudRow withFraud(String newAuthFraud, LocalDate newFraudReportDate) {
            return new FraudRow(cardNumber, authTimestamp, authType, cardExpiryDate, messageType, messageSource,
                    processingCode, merchantCategoryCode, acquirerCountryCode, posEntryMode, merchantId,
                    merchantName, merchantCity, merchantState, merchantZip, transactionId, transactionAmount,
                    approvedAmount, authResponseCode, matchStatus, newAuthFraud, newFraudReportDate, accountId,
                    customerId);
        }
    }

    /** Uma linha de {@code error_log} (as colunas que o teste verifica). */
    private record ErrorRow(String locationCode, String level, String subsystem, String errorCode1,
            String errorCode2, String message, String eventKey) {
    }

    // =================================================================== apoio: o pedido FraudMarkingRequest

    /** O pedido-base da spec, sem a ação (cada teste a acrescenta quando o critério a informa). */
    private static MarkingRequest base() {
        return new MarkingRequest().text("card_number", CARD).text("auth_orig_date", ORIG_DATE)
                .text("auth_orig_time", ORIG_TIME).raw("transaction_amount", "150.00")
                .raw("approved_amount", "150.00").text("transaction_id", "TX0000000000001")
                .text("merchant_name", "LOJA A").text("match_status", "N").raw("account_id", "12345678901")
                .raw("customer_id", "123456789");
    }

    /**
     * O corpo JSON do pedido montado campo a campo: cada campo é um literal JSON (texto, número) ou fica ausente.
     * Números vão como literais, sem passar por ponto flutuante.
     */
    private static final class MarkingRequest {

        private static final ObjectMapper WRITER = new ObjectMapper();

        private final Map<String, String> fields = new LinkedHashMap<>();

        /** O campo como texto JSON. */
        MarkingRequest text(String name, String value) {
            try {
                fields.put(name, WRITER.writeValueAsString(value));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        /** O campo como literal JSON dado (número, por exemplo {@code 150.00}). */
        MarkingRequest raw(String name, String literal) {
            fields.put(name, literal);
            return this;
        }

        /** O campo ausente do pedido. */
        MarkingRequest absent(String name) {
            fields.remove(name);
            return this;
        }

        String json() {
            StringBuilder body = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<String, String> field : fields.entrySet()) {
                if (!first) {
                    body.append(',');
                }
                first = false;
                body.append('"').append(field.getKey()).append("\":").append(field.getValue());
            }
            return body.append('}').toString();
        }

        /** O corpo como árvore JSON exata, para comparar com o {@code request} da resposta. */
        JsonNode tree() {
            return readJson(json());
        }
    }
}
