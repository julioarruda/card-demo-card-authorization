// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.demo.authorization.support.FakeMasterDataClient;
import com.example.demo.authorization.support.ScriptedPendingAuthorizationDetailReader;
import com.example.demo.authorization.support.ScriptedPendingAuthorizationSummaryReader;
import com.example.demo.authorization.support.StubJwtDecoder;
import com.example.demo.repository.PendingAuthorizationSummaryRepository;
import com.example.demo.service.PendingAuthorizationDetailReader;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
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
 * Testes de aceitação da feature 008-lista-paginada-de-autorizacoes-pendentes (AC-1 a AC-24): na tela de resumo da
 * conta consultada, o usuário da consulta de autorizações vê as autorizações pendentes da conta, até cinco por página;
 * avança com PF8 e volta com PF7, é avisado no fim e no início da lista e volta sempre às mesmas páginas, sem limite de
 * páginas; e marca uma linha com "S" para abrir o detalhe da autorização escolhida.
 *
 * <p>Cada teste envia interações pela operação {@code interact-account-authorization-summary}
 * ({@code POST /api/account-authorization-summary/interactions}, API-1, estendida da 007), por MockMvc com a cadeia de
 * segurança real e o token fictício {@link StubJwtDecoder#ACCOUNT_SUMMARY_TOKEN} (salvo em AC-22); um único usuário,
 * o sujeito desse token. Observa o status HTTP, o corpo ({@code AuthorizationSummaryScreen}, em snake_case e com os
 * campos sem valor omitidos), as leituras das portas e as tabelas {@code pending_authorization_detail},
 * {@code pending_authorization_summary} e {@code error_log}, por JDBC.
 *
 * <p>Conta-base (spec): a conta 12345678901 da 007 na Account &amp; Card Master Data ({@link FakeMasterDataClient}),
 * com o Resumo e os Detalhes A1 a A12 semeados por JDBC, na ordem da lista: A1 tem a chave mais recente e cada An
 * seguinte uma chave menor; IDs da transação TX0000000001 a TX0000000012. A1 = "261203", "143015", tipo "01", "00",
 * "P", 1250.00; A2 = "261203", "120501", "01", "05", "D", aprovado 0.00 e valor da transação 80.00. A data da
 * autorização registrada pelo sistema de A1 é 2026-12-04, diferente da data original, para provar que a lista exibe a
 * data original. Conta-dois: 10987654321, com referência cruzada, conta, cliente, Resumo e B1 a B7, com chaves que
 * nunca coincidem com as da conta-base.
 *
 * <p>Substitutos ({@code @Primary}): {@link FakeMasterDataClient}, {@link ScriptedPendingAuthorizationSummaryReader}
 * (da 007), {@link ScriptedPendingAuthorizationDetailReader} (decorador do bean
 * {@code jpaPendingAuthorizationDetailReader}, que falha quando o teste manda e guarda o limite e as linhas de cada
 * leitura, NFR-4) e {@link StubJwtDecoder}. Só dados fictícios.
 *
 * <p>Contrato usado (contracts.yaml e plano, "Data model", D-5 a D-11): {@code authorization_list} com
 * {@code page_number}, {@code has_next_page} e {@code rows} ({@code row_number}, {@code authorization_key} de 17
 * dígitos, {@code transaction_id}, {@code original_date}, {@code original_time}, {@code auth_type},
 * {@code approval_status}, {@code match_status}, {@code approved_amount}); {@code selections} com {@code row},
 * {@code value} e {@code authorization_key}; 409 {@code end_of_list}, {@code start_of_list},
 * {@code no_list_displayed}; 422 {@code invalid_selection}, {@code multiple_selection}, {@code invalid_key}; 503
 * {@code authorization_list_unavailable} com um único erro crítico V005 em {@code error_log}.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        PendingAuthorizationListAcceptanceTest.AuthorizationListSupportConfiguration.class})
class PendingAuthorizationListAcceptanceTest {

    /** Leitores roteirizáveis do Resumo (007) e dos Detalhes (008) e o decodificador de token substituto. */
    @TestConfiguration(proxyBeanMethods = false)
    @Import(StubJwtDecoder.Registrar.class)
    static class AuthorizationListSupportConfiguration {

        @Bean
        @Primary
        ScriptedPendingAuthorizationSummaryReader scriptedPendingAuthorizationSummaryReader(
                PendingAuthorizationSummaryRepository repository) {
            return new ScriptedPendingAuthorizationSummaryReader(repository);
        }

        @Bean
        @Primary
        ScriptedPendingAuthorizationDetailReader scriptedPendingAuthorizationDetailReader(
                @Qualifier("jpaPendingAuthorizationDetailReader") PendingAuthorizationDetailReader delegate) {
            return new ScriptedPendingAuthorizationDetailReader(delegate);
        }
    }

    private static final String PATH = "/api/account-authorization-summary/interactions";

    // Conta-base (a da 007)
    private static final String ACCOUNT = "12345678901";
    private static final long ACCOUNT_ID = 12_345_678_901L;
    private static final long CUSTOMER_ID = 123_456_789L;
    private static final String CARD = "9999000000007001";
    private static final String NAME = "MARIA EXEMPLO";
    private static final String ADDRESS_1 = "RUA DAS FLORES 100";
    private static final String ADDRESS_2 = "CENTRO SAO PAULO SP";
    private static final String PHONE = "(11) 90000-0000";

    // Conta-dois
    private static final String B_ACCOUNT = "10987654321";
    private static final long B_ACCOUNT_ID = 10_987_654_321L;
    private static final long B_CUSTOMER_ID = 987_654_321L;
    private static final String B_CARD = "9999000000008002";
    private static final String B_NAME = "JOAO FICTICIO";

    private static final String UNKNOWN_ACCOUNT = "99999999999";

    private static final int BASE_DETAILS = 12;
    private static final int B_DETAILS = 7;
    private static final int PAGE_READ_LIMIT = 6;

    private static final LocalDate BASE_FIRST_DATE = LocalDate.of(2026, 12, 4);
    private static final LocalDate B_FIRST_DATE = LocalDate.of(2026, 11, 20);

    private static final String MSG_LIST_UNAVAILABLE =
            "Erro de sistema ao consultar as autorizações pendentes da conta 12345678901. Tente novamente.";
    private static final String MSG_END = "Você já está no fim da lista de autorizações.";
    private static final String MSG_START = "Você já está no início da lista de autorizações.";
    private static final String MSG_NO_LIST = "Consulte uma conta para ver as autorizações pendentes.";
    private static final String MSG_INVALID_SELECTION = "Seleção inválida. Marque S em uma autorização da lista.";
    private static final String MSG_MULTIPLE_SELECTION = "Selecione apenas uma autorização.";
    private static final String MSG_INVALID_KEY = "Tecla inválida.";
    private static final String MSG_NO_SUMMARY = "Não há autorizações pendentes para a conta 12345678901.";
    private static final String MSG_UNAUTHENTICATED = "Usuário não autenticado.";
    private static final String MSG_FORBIDDEN =
            "Usuário sem permissão para a consulta de conta e resumo de autorizações.";

    private static final String BRAZILIAN_AMOUNT = "^[0-9]{1,3}([.][0-9]{3})*,[0-9]{2}$";

    /** Leitor JSON exato (decimais e inteiros sem ponto flutuante, zeros à direita preservados), como o da 007. */
    private static final ObjectMapper EXACT_JSON = JsonMapper.builder()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS)
            .enable(DeserializationFeature.USE_BIG_INTEGER_FOR_INTS)
            .configure(JsonNodeFeature.STRIP_TRAILING_BIGDECIMAL_ZEROES, false)
            .build();

    private static final ObjectMapper WRITER = new ObjectMapper();

    @Autowired
    MockMvc mockMvc;

    @Autowired
    FakeMasterDataClient masterData;

    @Autowired
    ScriptedPendingAuthorizationSummaryReader summaryReader;

    @Autowired
    ScriptedPendingAuthorizationDetailReader detailReader;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanStateAndSeedAccounts() {
        jdbc.update("DELETE FROM authorization_list_navigation_page");
        jdbc.update("DELETE FROM authorization_list_navigation");
        jdbc.update("DELETE FROM error_log");
        jdbc.update("DELETE FROM pending_authorization_detail");
        jdbc.update("DELETE FROM pending_authorization_summary");
        masterData.reset();
        summaryReader.reset();
        detailReader.reset();

        seedBaseMasterData();
        seedBaseSummary();
        seedBaseDetails(BASE_DETAILS);

        seedSecondMasterData();
        seedSecondSummary();
        seedSecondDetails(B_DETAILS);
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado a conta-base, quando o usuário informa o ID da conta 12345678901 e confirma, sem marcar nenhuma
     * linha, então a tela exibe os dados da conta e do resumo como na funcionalidade 007. Ela exibe também a página 1
     * da lista, com exatamente cinco linhas, A1 a A5, nessa ordem. Cada linha traz o ID da transação, a data, a hora, o
     * tipo, o status, a correspondência e o valor. A linha de A1 exibe "TX0000000001", "12/03/26", "143015", "01",
     * "A", "P" e "1.250,00". A data é a data original da autorização, e não a data corrente. Nenhuma mensagem de
     * navegação é exibida.
     */
    @Test
    @DisplayName("AC-1 consulta exibe os dados da 007 e a página 1 com cinco autorizações")
    void test_ac1_consulta_exibe_dados_da_007_e_pagina_1_com_cinco_autorizacoes() {
        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então: os dados da 007
        assertBaseAccountAndSummaryShown(result);
        assertThat(result.body().has("message")).as("nenhuma mensagem; corpo: %s", result.raw()).isFalse();

        // E a página 1, com A1 a A5
        JsonNode list = assertPage(result, 1, true, base(1, 5));
        assertRow(list.path("rows").get(0), "TX0000000001", "12/03/26", "143015", "01", "A", "P", "1.250,00");
        assertThat(list.path("rows").get(0).path("original_date").asText())
                .as("a data original, e não a data da autorização registrada pelo sistema (2026-12-04)")
                .isNotEqualTo("12/04/26");

        // Uma única leitura do Resumo (007) e uma única leitura da lista, com limite 6
        assertThat(summaryReader.readAccountIds()).containsExactly(ACCOUNT_ID);
        assertThat(detailReader.pageReads()).as("uma leitura da lista").hasSize(1);
        assertThat(detailReader.pageReads().get(0).accountId()).isEqualTo(ACCOUNT_ID);
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-2 (US-1) Dado a conta-base exibida na página 1, quando o usuário olha a linha de A2, então ela exibe o status
     * "D", porque o código de resposta é "05", a correspondência "D" e o valor "0,00", que é o valor aprovado, e não o
     * valor da transação. Uma autorização com código de resposta "00" é sempre exibida com status "A", e qualquer outro
     * código é exibido com "D". Depois da exibição, os Detalhes de autorização pendente e o Resumo continuam exatamente
     * como estavam.
     */
    @Test
    @DisplayName("AC-2 status D, valor aprovado e nada alterado")
    void test_ac2_status_d_valor_aprovado_e_nada_alterado() {
        // Dado
        List<Map<String, Object>> detailsBefore = detailRows();
        List<Map<String, Object>> summariesBefore = summaryRows();

        // Quando
        HttpResult page1 = enter(ACCOUNT);

        // Então: a linha de A2
        JsonNode list = assertPage(page1, 1, true, base(1, 5));
        JsonNode rowA2 = list.path("rows").get(1);
        assertRow(rowA2, "TX0000000002", "12/03/26", "120501", "01", "D", "D", "0,00");
        assertThat(rowA2.path("approved_amount").asText()).as("o valor aprovado, e não o da transação (80.00)")
                .isNotEqualTo("80,00");

        // "00" é sempre A; qualquer outro código é D
        for (int i = 0; i < 5; i++) {
            int n = i + 1;
            assertThat(list.path("rows").get(i).path("approval_status").asText())
                    .as("status de A%d (código %s)", n, responseCode(n))
                    .isEqualTo("00".equals(responseCode(n)) ? "A" : "D");
        }

        // E exibir, navegar e selecionar não alteram nada (BR-12)
        assertPage(send("PF8", ACCOUNT), 2, true, base(6, 10));
        assertPage(send("PF7", ACCOUNT), 1, true, base(1, 5));
        HttpResult selected = select(ACCOUNT, new Selection(1, "S", baseKey(1)));
        assertThat(selected.status()).as("seleção válida; corpo: %s", selected.raw()).isEqualTo(200);

        assertThat(detailRows()).as("Detalhes sem nenhuma mudança").isEqualTo(detailsBefore);
        assertThat(summaryRows()).as("Resumos sem nenhuma mudança").isEqualTo(summariesBefore);
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-3 (US-1) Dado a conta 12345678901 com só 3 Detalhes de autorização pendente, quando o usuário a consulta,
     * então a página 1 exibe as 3 autorizações nas linhas 1 a 3. As linhas 4 e 5 ficam vazias e sem campo de seleção
     * disponível. A lista não tem próxima página.
     */
    @Test
    @DisplayName("AC-3 três autorizações, sem próxima página")
    void test_ac3_tres_autorizacoes_sem_proxima_pagina() {
        // Dado
        reseedBaseDetails(3);

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então: só as linhas 1 a 3, sem próxima página
        JsonNode list = assertPage(result, 1, false, base(1, 3));
        assertThat(list.path("rows").size()).as("linhas 4 e 5 vazias").isEqualTo(3);

        // A lista não tem próxima página: PF8 avisa o fim, sem ler
        detailReader.clearCalls();
        HttpResult next = send("PF8", ACCOUNT);
        assertListMessage(next, 409, "end_of_list", MSG_END);
        assertThat(detailReader.readCalls()).as("PF8 sem próxima página não lê nada").isZero();

        // As linhas 4 e 5 não podem ser selecionadas
        for (int row : List.of(4, 5)) {
            assertListMessage(select(ACCOUNT, new Selection(row, "S", null)), 422, "invalid_selection",
                    MSG_INVALID_SELECTION);
        }
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-4 (US-1) Dado uma consulta que não exibe os dados da conta, ou que os exibe sem Resumo de autorizações
     * pendentes, então nenhuma linha da lista é exibida e nenhuma linha pode ser selecionada. No primeiro caso, a
     * consulta exibiu uma das mensagens de ID inválido, de "não encontrado" ou de erro de sistema da funcionalidade 007.
     * No segundo, exibiu a mensagem "Não há autorizações pendentes para a conta 12345678901." da funcionalidade 007,
     * que continua sendo exibida.
     */
    @Test
    @DisplayName("AC-4 sem dados da conta ou sem Resumo, nenhuma lista")
    void test_ac4_sem_dados_da_conta_ou_sem_resumo_nao_exibe_lista() {
        // ID inválido (007)
        displayBasePage1();
        detailReader.clearCalls();
        HttpResult invalidId = enter("123");
        assertThat(invalidId.status()).as("corpo: %s", invalidId.raw()).isEqualTo(422);
        assertThat(invalidId.body().path("error_code").asText()).isEqualTo("account_id_invalid_length");
        assertNoListAndNothingReadThenSelectionRefused(invalidId);

        // Conta não encontrada (007)
        displayBasePage1();
        detailReader.clearCalls();
        HttpResult notFound = enter(UNKNOWN_ACCOUNT);
        assertThat(notFound.status()).as("corpo: %s", notFound.raw()).isEqualTo(404);
        assertThat(notFound.body().path("error_code").asText()).isEqualTo("account_not_found_in_xref");
        assertNoListAndNothingReadThenSelectionRefused(notFound);

        // Erro de sistema (007)
        displayBasePage1();
        detailReader.clearCalls();
        masterData.failGetAccount();
        HttpResult failure = enter(ACCOUNT);
        masterData.clearFailures();
        assertThat(failure.status()).as("corpo: %s", failure.raw()).isEqualTo(503);
        assertThat(failure.body().path("error_code").asText()).isEqualTo("account_unavailable");
        assertNoListAndNothingReadThenSelectionRefused(failure);

        // Dados da conta sem Resumo: a mensagem da 007 continua
        displayBasePage1();
        detailReader.clearCalls();
        jdbc.update("DELETE FROM pending_authorization_detail WHERE account_id = ?", ACCOUNT_ID);
        jdbc.update("DELETE FROM pending_authorization_summary WHERE account_id = ?", ACCOUNT_ID);
        HttpResult noSummary = enter(ACCOUNT);
        assertThat(noSummary.status()).as("corpo: %s", noSummary.raw()).isEqualTo(200);
        assertThat(noSummary.body().path("message").asText()).as("corpo: %s", noSummary.raw())
                .isEqualTo(MSG_NO_SUMMARY);
        assertThat(noSummary.body().path("customer").path("name").asText()).isEqualTo(NAME);
        assertThat(noSummary.body().has("summary")).as("corpo: %s", noSummary.raw()).isFalse();
        assertNoListAndNothingReadThenSelectionRefused(noSummary);

        assertThat(errorRows()).as("nenhum erro da lista (V005)")
                .noneMatch(error -> "V005".equals(error.locationCode()));
    }

    /**
     * AC-5 (US-1) Dado a conta-base com o valor aprovado de A1 igual a 12.345.678,90 e o de A3 igual a 0,50, quando a
     * página 1 é exibida, então o valor de A1 aparece como "12.345.678,90" e o de A3 como "0,50". Os valores seguem o
     * formato brasileiro, com "." como separador de milhar e "," como separador decimal, e nunca o formato do legado (o
     * valor de A1 nunca aparece como "12345678.90"). Os valores sempre têm duas casas decimais, sem sinal e sem
     * arredondamento além do que já está guardado.
     */
    @Test
    @DisplayName("AC-5 valores no formato brasileiro")
    void test_ac5_valores_no_formato_brasileiro() {
        // Dado
        updateAmounts(1, "12345678.90", "12345678.90");
        updateAmounts(3, "0.50", "0.50");

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então
        JsonNode rows = assertPage(result, 1, true, base(1, 5)).path("rows");
        assertThat(rows.get(0).path("approved_amount").asText()).isEqualTo("12.345.678,90");
        assertThat(rows.get(2).path("approved_amount").asText()).isEqualTo("0,50");
        for (JsonNode row : rows) {
            assertThat(row.path("approved_amount").isTextual()).as("valor como texto; linha: %s", row).isTrue();
            assertThat(row.path("approved_amount").asText()).as("formato brasileiro, duas casas, sem sinal")
                    .matches(BRAZILIAN_AMOUNT);
        }
        assertThat(result.raw()).as("nunca o formato do legado").doesNotContain("12345678.90")
                .doesNotContain("12345678,90");
        assertReadsWithinLimit();
    }

    /**
     * AC-6 (US-1) Dado a conta-base, quando o usuário consulta a conta 12345678901 e a leitura das autorizações
     * pendentes falha por motivo técnico, então a tela exibe a mensagem "Erro de sistema ao consultar as autorizações
     * pendentes da conta 12345678901. Tente novamente.", sem nenhum código técnico. Os dados da conta e do resumo já
     * lidos continuam exibidos. Nenhuma linha da lista é exibida e nenhuma linha pode ser selecionada. O campo do ID da
     * conta fica pronto para uma nova consulta. Um único erro crítico é registrado no Registro de erro, com o ID da
     * conta como chave do evento e os detalhes técnicos da falha.
     */
    @Test
    @DisplayName("AC-6 falha na página 1 mantém a conta e registra um erro crítico")
    void test_ac6_falha_na_pagina_1_mantem_conta_e_registra_um_erro_critico() {
        // Dado
        detailReader.failReads();

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então: a mensagem, sem lista
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(503);
        assertThat(result.body().path("error_code").asText()).as("corpo: %s", result.raw())
                .isEqualTo("authorization_list_unavailable");
        assertThat(result.body().path("message").asText()).isEqualTo(MSG_LIST_UNAVAILABLE);
        assertNoTechnicalCode(result, "authorization_list_unavailable");
        assertThat(result.body().path("focus_field").asText()).as("pronto para nova consulta").isEqualTo("account_id");
        assertThat(result.body().has("authorization_list")).as("nenhuma linha; corpo: %s", result.raw()).isFalse();

        // Os dados da conta e do resumo já lidos continuam exibidos
        assertThat(result.body().path("customer").path("name").asText()).as("corpo: %s", result.raw())
                .isEqualTo(NAME);
        assertInteger(result, "account.account_id", ACCOUNT_ID);
        assertInteger(result, "summary.approved_auth_count", 3);

        // Uma única leitura, sem nova tentativa, e um único erro crítico
        assertThat(detailReader.pageReadCalls()).as("sem nova tentativa").isEqualTo(1);
        assertSingleListReadError("read-authorization-list-page");

        // Nenhuma linha pode ser selecionada, e não há lista para navegar
        detailReader.clearFailure();
        detailReader.clearCalls();
        assertListMessage(select(ACCOUNT, new Selection(1, "S", baseKey(1))), 422, "invalid_selection",
                MSG_INVALID_SELECTION);
        assertListMessage(send("PF8", ACCOUNT), 409, "no_list_displayed", MSG_NO_LIST);
        assertThat(detailReader.readCalls()).isZero();
        assertThat(errorRows()).as("ainda um único erro").hasSize(1);
    }

    // =================================================================== US-2

    /**
     * AC-7 (US-2) Dado a conta-base exibida na página 1, quando o usuário pressiona PF8, então a tela exibe a página 2
     * com A6 a A10, nessa ordem e sem nenhuma linha da página 1. Nenhuma mensagem de navegação é exibida, e os dados da
     * conta e do resumo continuam como estavam.
     */
    @Test
    @DisplayName("AC-7 PF8 exibe a página 2")
    void test_ac7_pf8_exibe_pagina_2() {
        // Dado
        displayBasePage1();
        List<Map<String, Object>> detailsBefore = detailRows();
        List<Map<String, Object>> summariesBefore = summaryRows();
        clearAllCalls();

        // Quando
        HttpResult result = send("PF8", ACCOUNT);

        // Então
        assertListPage(result, 2, true, base(6, 10), ACCOUNT);
        for (int n = 1; n <= 5; n++) {
            assertThat(result.raw()).as("nenhuma linha da página 1").doesNotContain(tx(n));
        }
        assertThat(masterData.operationLog()).as("nenhuma consulta à Account & Card Master Data").isEmpty();
        assertThat(summaryReader.readCalls()).as("nenhuma leitura do Resumo").isZero();
        assertThat(detailReader.pageReads()).as("uma leitura da lista").hasSize(1);
        assertReadsWithinLimit();
        assertThat(detailRows()).isEqualTo(detailsBefore);
        assertThat(summaryRows()).isEqualTo(summariesBefore);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-8 (US-2) Dado a conta-base exibida na página 2, quando o usuário pressiona PF8, então a tela exibe a página 3
     * com A11 e A12 nas linhas 1 e 2. As linhas 3 a 5 ficam vazias, sem nenhum dado da página 2 e sem campo de seleção
     * disponível.
     */
    @Test
    @DisplayName("AC-8 PF8 exibe a página 3 com duas linhas")
    void test_ac8_pf8_exibe_pagina_3_com_duas_linhas() {
        // Dado
        displayBasePage1();
        assertListPage(send("PF8", ACCOUNT), 2, true, base(6, 10), ACCOUNT);

        // Quando
        HttpResult result = send("PF8", ACCOUNT);

        // Então
        JsonNode list = assertListPage(result, 3, false, base(11, 12), ACCOUNT);
        assertThat(list.path("rows").size()).as("linhas 3 a 5 vazias").isEqualTo(2);
        for (int n = 6; n <= 10; n++) {
            assertThat(result.raw()).as("nenhum dado da página 2").doesNotContain(tx(n));
        }

        // As linhas 3 a 5 não podem ser selecionadas
        for (int row : List.of(3, 4, 5)) {
            assertListMessage(select(ACCOUNT, new Selection(row, "S", null)), 422, "invalid_selection",
                    MSG_INVALID_SELECTION);
        }
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-9 (US-2) Dado a conta-base exibida na página 3, que é a última, quando o usuário pressiona PF8, então a tela
     * exibe a mensagem "Você já está no fim da lista de autorizações." e continua na página 3, com A11 e A12.
     * Pressionar PF8 de novo exibe a mesma mensagem, sem avançar e sem exibir uma página vazia.
     */
    @Test
    @DisplayName("AC-9 PF8 na última página avisa o fim sem avançar")
    void test_ac9_pf8_na_ultima_pagina_avisa_fim_sem_avancar() {
        // Dado
        displayBasePage3();
        detailReader.clearCalls();

        // Quando / Então: duas vezes
        for (int attempt = 1; attempt <= 2; attempt++) {
            HttpResult result = send("PF8", ACCOUNT);
            assertListMessage(result, 409, "end_of_list", MSG_END);
            assertThat(result.body().path("account_id").asText()).as("corpo: %s", result.raw()).isEqualTo(ACCOUNT);
        }
        assertThat(detailReader.readCalls()).as("sem leitura e sem página vazia").isZero();

        // Continuava na página 3: PF7 volta à página 2
        assertListPage(send("PF7", ACCOUNT), 2, true, base(6, 10), ACCOUNT);
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-10 (US-2) Dado a conta 12345678901 com exatamente 5 Detalhes de autorização pendente, quando o usuário a
     * consulta, então a página 1 exibe as 5. Quando ele pressiona PF8, a tela exibe a mensagem "Você já está no fim da
     * lista de autorizações." e continua na página 1 com as mesmas 5 autorizações, sem exibir uma página vazia.
     */
    @Test
    @DisplayName("AC-10 cinco autorizações: PF8 avisa o fim sem página vazia")
    void test_ac10_cinco_autorizacoes_pf8_avisa_fim_sem_pagina_vazia() {
        // Dado
        reseedBaseDetails(5);

        // Quando
        HttpResult page1 = enter(ACCOUNT);
        assertPage(page1, 1, false, base(1, 5));
        detailReader.clearCalls();
        HttpResult next = send("PF8", ACCOUNT);

        // Então
        assertListMessage(next, 409, "end_of_list", MSG_END);
        assertThat(detailReader.readCalls()).as("sem leitura e sem página vazia").isZero();

        // Continua na página 1: PF7 avisa o início, e a página atual tem as mesmas 5
        assertListMessage(send("PF7", ACCOUNT), 409, "start_of_list", MSG_START);
        assertListPage(send("RETURN_FROM_DETAIL", ACCOUNT), 1, false, base(1, 5), ACCOUNT);
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-11 (US-2) Dado a conta-base exibida na página 1, quando o usuário pressiona PF7, então a tela exibe a mensagem
     * "Você já está no início da lista de autorizações." e continua na página 1, com A1 a A5.
     */
    @Test
    @DisplayName("AC-11 PF7 na página 1 avisa o início")
    void test_ac11_pf7_na_pagina_1_avisa_inicio() {
        // Dado
        displayBasePage1();
        detailReader.clearCalls();

        // Quando
        HttpResult result = send("PF7", ACCOUNT);

        // Então
        assertListMessage(result, 409, "start_of_list", MSG_START);
        assertThat(result.body().path("account_id").asText()).as("corpo: %s", result.raw()).isEqualTo(ACCOUNT);
        assertThat(detailReader.readCalls()).isZero();

        // Continuava na página 1: PF8 vai à página 2
        assertListPage(send("PF8", ACCOUNT), 2, true, base(6, 10), ACCOUNT);
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-12 (US-2) Dado a conta-base exibida na página 3, depois de o usuário ter avançado com PF8 a partir da página
     * 1, quando ele pressiona PF7, então a tela exibe a página 2 com exatamente A6 a A10, as mesmas que tinha mostrado
     * antes. Quando ele pressiona PF7 de novo, a tela exibe a página 1 com exatamente A1 a A5. Nenhuma mensagem de
     * navegação é exibida.
     */
    @Test
    @DisplayName("AC-12 PF7 volta às mesmas páginas")
    void test_ac12_pf7_volta_as_mesmas_paginas() {
        // Dado
        HttpResult forward1 = enter(ACCOUNT);
        assertPage(forward1, 1, true, base(1, 5));
        HttpResult forward2 = send("PF8", ACCOUNT);
        assertListPage(forward2, 2, true, base(6, 10), ACCOUNT);
        assertListPage(send("PF8", ACCOUNT), 3, false, base(11, 12), ACCOUNT);

        // Quando / Então
        HttpResult back2 = send("PF7", ACCOUNT);
        assertListPage(back2, 2, true, base(6, 10), ACCOUNT);
        assertThat(back2.body().path("authorization_list").path("rows"))
                .as("as mesmas linhas da ida").isEqualTo(forward2.body().path("authorization_list").path("rows"));

        HttpResult back1 = send("PF7", ACCOUNT);
        assertListPage(back1, 1, true, base(1, 5), ACCOUNT);
        assertThat(back1.body().path("authorization_list").path("rows"))
                .as("as mesmas linhas da ida").isEqualTo(forward1.body().path("authorization_list").path("rows"));
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-13 (US-2) Dado a conta 12345678901 com 110 Detalhes de autorização pendente, de A1 a A110 na ordem da lista,
     * quando o usuário consulta a conta e pressiona PF8 21 vezes, então ele chega à página 22, com A106 a A110. Ao
     * pressionar PF7, ele volta à página 21, com A101 a A105. Ao continuar com PF7, cada página exibe as mesmas
     * autorizações que exibiu na ida, até a página 1, com A1 a A5. Não há limite de 20 páginas em nenhum dos dois
     * sentidos.
     */
    @Test
    @DisplayName("AC-13 cento e dez autorizações, sem limite de páginas")
    void test_ac13_cento_e_dez_autorizacoes_sem_limite_de_paginas() {
        // Dado
        reseedBaseDetails(110);
        Map<Integer, JsonNode> forward = new LinkedHashMap<>();

        // Quando: a consulta e PF8 21 vezes
        HttpResult page1 = enter(ACCOUNT);
        assertPage(page1, 1, true, base(1, 5));
        forward.put(1, page1.body().path("authorization_list").path("rows"));
        for (int page = 2; page <= 22; page++) {
            HttpResult result = send("PF8", ACCOUNT);
            assertListPage(result, page, page < 22, base(5 * page - 4, 5 * page), ACCOUNT);
            forward.put(page, result.body().path("authorization_list").path("rows"));
        }

        // Então: PF7 até a página 1, cada página igual à da ida
        for (int page = 21; page >= 1; page--) {
            HttpResult result = send("PF7", ACCOUNT);
            assertListPage(result, page, true, base(5 * page - 4, 5 * page), ACCOUNT);
            assertThat(result.body().path("authorization_list").path("rows"))
                    .as("página %d igual à da ida", page).isEqualTo(forward.get(page));
        }

        // Toda leitura com limite 6 e no máximo 6 linhas (NFR-4)
        assertThat(detailReader.pageReads()).as("uma leitura por página exibida").hasSize(1 + 21 + 21);
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-14 (US-2) Dado a conta-base exibida na página 3, quando o usuário informa o ID 10987654321 da conta-dois e
     * confirma, então a tela exibe a conta-dois e a página 1 da lista dela, com B1 a B5. PF7 exibe "Você já está no
     * início da lista de autorizações.", e PF8 exibe a página 2, com B6 e B7. Da mesma forma, se o usuário confirma de
     * novo o ID 12345678901 enquanto está na página 3 dessa conta, sem marcar nenhuma linha, a tela volta à página 1,
     * com A1 a A5.
     */
    @Test
    @DisplayName("AC-14 nova consulta recomeça na página 1")
    void test_ac14_nova_consulta_recomeca_na_pagina_1() {
        // Dado
        displayBasePage3();

        // Quando: a conta-dois
        HttpResult secondAccount = enter(B_ACCOUNT);

        // Então
        assertThat(secondAccount.status()).as("corpo: %s", secondAccount.raw()).isEqualTo(200);
        assertThat(secondAccount.body().path("customer").path("name").asText()).isEqualTo(B_NAME);
        assertInteger(secondAccount, "account.account_id", B_ACCOUNT_ID);
        assertPage(secondAccount, 1, true, second(1, 5));

        HttpResult previous = send("PF7", B_ACCOUNT);
        assertListMessage(previous, 409, "start_of_list", MSG_START);
        assertThat(previous.body().path("account_id").asText()).isEqualTo(B_ACCOUNT);
        assertListPage(send("PF8", B_ACCOUNT), 2, false, second(6, 7), B_ACCOUNT);

        // E a mesma conta confirmada de novo na página 3 volta à página 1
        displayBasePage3();
        HttpResult again = enter(ACCOUNT);
        assertBaseAccountAndSummaryShown(again);
        assertPage(again, 1, true, base(1, 5));
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-15 (US-2) Dado a conta-base exibida na página 2, quando o usuário pressiona PF8 ou PF7 e a leitura das
     * autorizações pendentes falha por motivo técnico, então a tela exibe a mensagem "Erro de sistema ao consultar as
     * autorizações pendentes da conta 12345678901. Tente novamente.", sem nenhum código técnico. Nenhuma linha da
     * lista é exibida e um único erro crítico é registrado no Registro de erro, com o ID da conta como chave do
     * evento. A página atual continua sendo a 2: quando a leitura volta a funcionar, PF8 exibe a página 3 e PF7 exibe a
     * página 1.
     */
    @Test
    @DisplayName("AC-15 falha ao navegar mantém a página atual")
    void test_ac15_falha_ao_navegar_mantem_a_pagina_atual() {
        // PF8 falha na página 2
        displayBasePage2();
        detailReader.clearCalls();
        detailReader.failReads();
        HttpResult failedNext = send("PF8", ACCOUNT);
        assertNavigationFailure(failedNext);
        assertThat(detailReader.pageReadCalls()).as("sem nova tentativa").isEqualTo(1);
        assertSingleListReadError("read-authorization-list-page");

        // Nenhuma linha pode ser selecionada depois da falha
        detailReader.clearFailure();
        assertListMessage(select(ACCOUNT, new Selection(1, "S", baseKey(6))), 422, "invalid_selection",
                MSG_INVALID_SELECTION);

        // A página continuava a 2: PF7 exibe a página 1
        assertListPage(send("PF7", ACCOUNT), 1, true, base(1, 5), ACCOUNT);

        // PF7 falha na página 2
        assertListPage(send("PF8", ACCOUNT), 2, true, base(6, 10), ACCOUNT);
        jdbc.update("DELETE FROM error_log");
        detailReader.clearCalls();
        detailReader.failReads();
        HttpResult failedPrevious = send("PF7", ACCOUNT);
        assertNavigationFailure(failedPrevious);
        assertThat(detailReader.pageReadCalls()).as("sem nova tentativa").isEqualTo(1);
        assertSingleListReadError("read-authorization-list-page");

        // A página continuava a 2: PF8 exibe a página 3
        detailReader.clearFailure();
        assertListPage(send("PF8", ACCOUNT), 3, false, base(11, 12), ACCOUNT);
        assertReadsWithinLimit();
    }

    /**
     * AC-16 (US-2) Dado a tela de resumo sem lista exibida (nenhuma conta foi consultada, ou a última consulta
     * terminou como em AC-4 ou AC-6), quando o usuário pressiona PF7 ou PF8, então a tela exibe a mensagem "Consulte
     * uma conta para ver as autorizações pendentes." e não lê nenhuma autorização. Dado a conta-base exibida na página
     * 2, quando o usuário apaga o ID da conta ou digita outro sem confirmar e pressiona PF8, então a navegação vale
     * para a conta exibida: a tela exibe a página 3 da conta 12345678901 e mostra de novo esse ID no campo.
     */
    @Test
    @DisplayName("AC-16 sem lista pede a consulta; ID mudado navega na conta exibida")
    void test_ac16_sem_lista_pede_consulta_e_id_mudado_navega_na_conta_exibida() {
        // Nenhuma conta consultada
        assertNoListDisplayedForPf7AndPf8();

        // A tela aberta (descarta qualquer lista anterior)
        displayBasePage1();
        HttpResult opened = send("OPEN_SCREEN", null);
        assertThat(opened.status()).as("corpo: %s", opened.raw()).isEqualTo(200);
        assertThat(opened.body().has("authorization_list")).as("corpo: %s", opened.raw()).isFalse();
        assertNoListDisplayedForPf7AndPf8();

        // A última consulta terminou como em AC-4 (ID inválido)
        displayBasePage1();
        assertThat(enter("123").status()).isEqualTo(422);
        assertNoListDisplayedForPf7AndPf8();

        // A última consulta terminou como em AC-6
        displayBasePage1();
        detailReader.failReads();
        assertThat(enter(ACCOUNT).status()).isEqualTo(503);
        detailReader.clearFailure();
        assertNoListDisplayedForPf7AndPf8();

        // Na página 2, com o ID apagado ou outro ID digitado sem confirmar, PF8 navega na conta exibida
        displayBasePage2();
        masterData.clearCalls();
        summaryReader.clearCalls();

        HttpResult erased = send("PF8", "");
        assertListPage(erased, 3, false, base(11, 12), ACCOUNT);

        assertListPage(send("PF7", null), 2, true, base(6, 10), ACCOUNT);

        HttpResult otherTyped = send("PF8", UNKNOWN_ACCOUNT);
        assertListPage(otherTyped, 3, false, base(11, 12), ACCOUNT);

        assertThat(masterData.operationLog()).as("nenhuma consulta da conta digitada").isEmpty();
        assertThat(summaryReader.readCalls()).isZero();
        assertThat(detailReader.pageReads()).as("só leituras da conta exibida")
                .allMatch(read -> read.accountId() != null && read.accountId() == ACCOUNT_ID);

        // A última consulta terminou como em AC-4 (sem Resumo)
        jdbc.update("DELETE FROM pending_authorization_detail WHERE account_id = ?", ACCOUNT_ID);
        jdbc.update("DELETE FROM pending_authorization_summary WHERE account_id = ?", ACCOUNT_ID);
        HttpResult noSummary = enter(ACCOUNT);
        assertThat(noSummary.body().path("message").asText()).as("corpo: %s", noSummary.raw())
                .isEqualTo(MSG_NO_SUMMARY);
        assertNoListDisplayedForPf7AndPf8();
        assertReadsWithinLimit();
    }

    /**
     * AC-17 (US-2) Dado a conta-base exibida na página 2, quando o usuário pressiona uma tecla sem função na tela, por
     * exemplo PF5 ou PF12, então a tela exibe "Tecla inválida." e mantém a página 2, com A6 a A10. A tecla F3 e a ação
     * "Voltar ao menu" continuam levando ao menu principal, como na funcionalidade 007.
     */
    @Test
    @DisplayName("AC-17 tecla sem função mantém a página; F3 vai ao menu")
    void test_ac17_tecla_sem_funcao_mantem_a_pagina_e_f3_vai_ao_menu() {
        // Dado
        displayBasePage2();
        clearAllCalls();

        // Quando / Então
        for (String key : List.of("PF5", "PF12")) {
            assertListMessage(send(key, ACCOUNT), 422, "invalid_key", MSG_INVALID_KEY);
        }
        assertThat(detailReader.readCalls()).as("tecla inválida não lê nada").isZero();

        // A página 2 foi mantida
        assertListPage(send("RETURN_FROM_DETAIL", ACCOUNT), 2, true, base(6, 10), ACCOUNT);
        assertListPage(send("PF8", ACCOUNT), 3, false, base(11, 12), ACCOUNT);

        // F3 e "Voltar ao menu", como na 007
        for (String action : List.of("PF3", "BACK_TO_MENU")) {
            HttpResult result = send(action, ACCOUNT);
            assertThat(result.status()).as("%s; corpo: %s", action, result.raw()).isEqualTo(200);
            assertThat(result.body().path("navigation").path("target").asText()).isEqualTo("main_menu");
            assertThat(result.body().path("navigation").path("url").asText()).isEqualTo("/menu");
        }
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-3

    /**
     * AC-18 (US-3) Dado a conta-base exibida na página 2, quando o usuário marca "S" na linha 2 (A7) e confirma, então
     * ele é levado ao detalhe da autorização A7, identificada pela conta 12345678901 e pela chave de A7, sem que a
     * conta e o resumo sejam consultados de novo. Enquanto a tela de detalhe da autorização não existir, o usuário é
     * levado a um substituto que mostra a identificação da autorização escolhida: a conta 12345678901, a chave de A7 e
     * o ID da transação "TX0000000007". Quando o usuário volta desse substituto, a tela de resumo exibe de novo a conta
     * 12345678901 na página 2 da lista, com A6 a A10. Marcar "s" minúsculo tem o mesmo efeito.
     */
    @Test
    @DisplayName("AC-18 seleção S leva ao detalhe e volta à mesma página")
    void test_ac18_selecao_s_leva_ao_detalhe_e_volta_a_mesma_pagina() {
        // Dado
        displayBasePage2();

        for (Selection selection : List.of(new Selection(2, "S", baseKey(7)), new Selection(2, "s", null))) {
            clearAllCalls();

            // Quando
            HttpResult result = select(ACCOUNT, selection);

            // Então: o detalhe de A7
            assertNavigatedToDetailOfA7(result, selection.value());
            assertThat(masterData.operationLog()).as("a conta não é consultada de novo").isEmpty();
            assertThat(summaryReader.readCalls()).as("o Resumo não é consultado de novo").isZero();
            assertThat(detailReader.pageReadCalls()).as("nenhuma página é lida").isZero();

            // E a volta exibe a página 2
            HttpResult back = send("RETURN_FROM_DETAIL", null);
            assertListPage(back, 2, true, base(6, 10), ACCOUNT);
            assertThat(masterData.operationLog()).isEmpty();
            assertThat(summaryReader.readCalls()).isZero();
        }
        assertReadsWithinLimit();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-19 (US-3) Dado a conta-base exibida na página 2, quando o usuário marca "X" (ou qualquer valor diferente de
     * "S" e "s") na linha 2 e confirma, então a tela exibe a mensagem "Seleção inválida. Marque S em uma autorização da
     * lista." O usuário não é levado ao detalhe, e a página 2 continua com A6 a A10.
     */
    @Test
    @DisplayName("AC-19 valor diferente de S é recusado")
    void test_ac19_valor_diferente_de_s_e_recusado() {
        // Dado
        displayBasePage2();
        detailReader.clearCalls();

        // Quando / Então
        for (String value : List.of("X", "N", "1")) {
            HttpResult result = select(ACCOUNT, new Selection(2, value, baseKey(7)));
            assertListMessage(result, 422, "invalid_selection", MSG_INVALID_SELECTION);
        }
        assertThat(detailReader.readCalls()).as("nada é lido").isZero();

        // A página 2 continua com A6 a A10
        assertListPage(send("RETURN_FROM_DETAIL", ACCOUNT), 2, true, base(6, 10), ACCOUNT);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-20 (US-3) Dado a conta-base exibida na página 3, com A11 e A12, quando chega uma seleção "S" para a linha 4,
     * que não tem autorização, então a seleção é recusada com a mensagem de AC-19. O usuário não é levado a nenhum
     * detalhe, e a página 3 continua como estava.
     */
    @Test
    @DisplayName("AC-20 linha sem autorização é recusada")
    void test_ac20_linha_sem_autorizacao_e_recusada() {
        // Dado
        displayBasePage3();
        detailReader.clearCalls();

        // Quando
        HttpResult result = select(ACCOUNT, new Selection(4, "S", null));

        // Então
        assertListMessage(result, 422, "invalid_selection", MSG_INVALID_SELECTION);
        assertThat(detailReader.readCalls()).as("nada é lido").isZero();
        assertListPage(send("RETURN_FROM_DETAIL", ACCOUNT), 3, false, base(11, 12), ACCOUNT);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-21 (US-3) Dado a conta-base exibida na página 1, quando o usuário marca "S" nas linhas 1 e 3 e confirma,
     * então a tela exibe a mensagem "Selecione apenas uma autorização." O usuário não é levado a nenhum detalhe, e a
     * página 1 continua com A1 a A5.
     */
    @Test
    @DisplayName("AC-21 mais de uma linha marcada é recusada")
    void test_ac21_mais_de_uma_linha_marcada_e_recusada() {
        // Dado
        displayBasePage1();
        detailReader.clearCalls();

        // Quando
        HttpResult result = select(ACCOUNT, new Selection(1, "S", baseKey(1)), new Selection(3, "S", baseKey(3)));

        // Então
        assertListMessage(result, 422, "multiple_selection", MSG_MULTIPLE_SELECTION);
        assertThat(detailReader.readCalls()).as("nada é lido").isZero();
        assertListPage(send("RETURN_FROM_DETAIL", ACCOUNT), 1, true, base(1, 5), ACCOUNT);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-22 (US-3) Dado a conta-base, quando um usuário não autenticado, ou sem a permissão de consulta de conta e
     * resumo de autorizações, tenta exibir a lista, navegar com PF7 ou PF8 ou selecionar uma autorização, então o
     * pedido é recusado e nenhuma autorização é exibida. Dado a conta-base exibida, quando chega uma seleção que aponta
     * para uma autorização da conta-dois, que não está na lista exibida, então a seleção é recusada com a mensagem de
     * AC-19 e nenhum dado da conta-dois é exibido.
     */
    @Test
    @DisplayName("AC-22 sem permissão é recusado; seleção de outra conta é recusada")
    void test_ac22_sem_permissao_recusado_e_selecao_de_outra_conta_recusada() {
        // Dado: a lista da conta-base exibida pelo usuário com a permissão
        displayBasePage1();
        clearAllCalls();

        // Quando / Então: sem autenticação ou sem a permissão
        List<String> tokens = new ArrayList<>();
        tokens.add(null);
        tokens.add(StubJwtDecoder.INVALID_TOKEN);
        tokens.add(StubJwtDecoder.NO_PERMISSION_TOKEN);
        tokens.add(StubJwtDecoder.AUTHORIZED_TOKEN);
        for (String token : tokens) {
            boolean authenticated = StubJwtDecoder.NO_PERMISSION_TOKEN.equals(token)
                    || StubJwtDecoder.AUTHORIZED_TOKEN.equals(token);
            int status = authenticated ? 403 : 401;
            String code = authenticated ? "forbidden" : "unauthenticated";
            String message = authenticated ? MSG_FORBIDDEN : MSG_UNAUTHENTICATED;

            assertAccessRejected(postInteraction(fields("ENTER", ACCOUNT), token), status, code, message);
            assertAccessRejected(postInteraction(fields("PF8", ACCOUNT), token), status, code, message);
            assertAccessRejected(postInteraction(fields("PF7", ACCOUNT), token), status, code, message);
            assertAccessRejected(postInteraction(selectionFields(ACCOUNT, new Selection(2, "S", baseKey(2))), token),
                    status, code, message);
        }
        assertThat(detailReader.readCalls()).as("nenhuma autorização lida").isZero();
        assertThat(masterData.operationLog()).isEmpty();
        assertThat(summaryReader.readCalls()).isZero();

        // Seleção que aponta para B2, da conta-dois, com o ID da conta exibida ou com o da conta-dois
        for (String typed : List.of(ACCOUNT, B_ACCOUNT)) {
            HttpResult result = select(typed, new Selection(2, "S", secondKey(2)));
            assertListMessage(result, 422, "invalid_selection", MSG_INVALID_SELECTION);
            assertThat(result.raw()).as("nenhum dado da conta-dois").doesNotContain(B_ACCOUNT)
                    .doesNotContain(secondTx(2)).doesNotContain(secondKey(2)).doesNotContain(B_NAME);
        }

        // A lista exibida continua a página 1 da conta-base
        assertListPage(send("RETURN_FROM_DETAIL", ACCOUNT), 1, true, base(1, 5), ACCOUNT);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-23 (US-1) Dado a conta-base em que A3 tem status de correspondência "E" e A4 tem status de correspondência
     * "M", quando o usuário consulta a conta 12345678901, então a página 1 exibe A1 a A5, nessa ordem, sem deixar A3
     * nem A4 de fora. A linha de A3 exibe a correspondência "E" e a de A4 exibe "M".
     */
    @Test
    @DisplayName("AC-23 correspondências E e M entram na lista")
    void test_ac23_correspondencia_e_e_m_entram_na_lista() {
        // Dado
        updateMatchStatus(3, "E");
        updateMatchStatus(4, "M");

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então
        JsonNode rows = assertPage(result, 1, true, base(1, 5)).path("rows");
        assertThat(rows.get(2).path("match_status").asText()).as("A3").isEqualTo("E");
        assertThat(rows.get(3).path("match_status").asText()).as("A4").isEqualTo("M");
        assertReadsWithinLimit();
    }

    /**
     * AC-24 (US-1) Dado a conta-base em que a data original de A1 está guardada como "2612", fora do formato AAMMDD,
     * quando a página 1 é exibida, então a linha de A1 exibe a data "2612", exatamente como guardada, sem reformatar e
     * sem deixá-la em branco. As demais linhas continuam exibindo a data original no formato MM/DD/AA, e a linha de A2
     * exibe "12/03/26".
     */
    @Test
    @DisplayName("AC-24 data fora do formato é exibida como guardada")
    void test_ac24_data_fora_do_formato_exibida_como_guardada() {
        // Dado
        jdbc.update("UPDATE pending_authorization_detail SET original_auth_date = ? WHERE account_id = ?"
                + " AND transaction_id = ?", "2612", ACCOUNT_ID, tx(1));

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então
        JsonNode rows = assertPage(result, 1, true, base(1, 5)).path("rows");
        assertThat(rows.get(0).path("original_date").asText()).as("A1 como guardada").isEqualTo("2612");
        assertThat(rows.get(1).path("original_date").asText()).as("A2").isEqualTo("12/03/26");
        for (int i = 2; i < 5; i++) {
            assertThat(rows.get(i).path("original_date").asText()).as("A%d em MM/DD/AA", i + 1)
                    .isEqualTo("12/02/26");
        }
        assertReadsWithinLimit();
    }

    // =================================================================== apoio: navegação

    private void displayBasePage1() {
        assertPage(enter(ACCOUNT), 1, true, base(1, 5));
    }

    private void displayBasePage2() {
        displayBasePage1();
        assertListPage(send("PF8", ACCOUNT), 2, true, base(6, 10), ACCOUNT);
    }

    private void displayBasePage3() {
        displayBasePage2();
        assertListPage(send("PF8", ACCOUNT), 3, false, base(11, 12), ACCOUNT);
    }

    private void clearAllCalls() {
        masterData.clearCalls();
        summaryReader.clearCalls();
        detailReader.clearCalls();
    }

    // =================================================================== apoio: verificações

    /** Uma autorização esperada numa linha: o ID da transação e a chave (17 dígitos). */
    private record Ref(String transactionId, String key) {
    }

    /**
     * Uma página exibida (HTTP 200): sem {@code error_code}, {@code message}, {@code navigation} nem
     * {@code selected_authorization}; {@code page_number}, {@code has_next_page} e as linhas exatas, na ordem, com
     * {@code row_number} de 1 a n; nenhum número de cartão nem campo nulo no corpo.
     */
    private static JsonNode assertPage(HttpResult result, int pageNumber, boolean hasNextPage, List<Ref> expected) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(200);
        JsonNode body = result.body();
        assertThat(body.has("error_code")).as("sem error_code; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("message")).as("nenhuma mensagem de navegação; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("navigation")).as("sem navigation; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("selected_authorization")).as("corpo: %s", result.raw()).isFalse();

        JsonNode list = body.path("authorization_list");
        assertThat(list.isObject()).as("authorization_list; corpo: %s", result.raw()).isTrue();
        assertInteger(result, "authorization_list.page_number", pageNumber);
        assertThat(list.path("has_next_page").isBoolean()).as("has_next_page; corpo: %s", result.raw()).isTrue();
        assertThat(list.path("has_next_page").asBoolean()).as("has_next_page; corpo: %s", result.raw())
                .isEqualTo(hasNextPage);

        JsonNode rows = list.path("rows");
        assertThat(rows.isArray()).as("rows; corpo: %s", result.raw()).isTrue();
        List<String> transactionIds = new ArrayList<>();
        List<String> keys = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            JsonNode row = rows.get(i);
            assertThat(row.path("row_number").isIntegralNumber()).as("row_number; linha: %s", row).isTrue();
            assertThat(row.path("row_number").asInt()).as("row_number; linha: %s", row).isEqualTo(i + 1);
            transactionIds.add(row.path("transaction_id").asText());
            keys.add(row.path("authorization_key").asText());
        }
        assertThat(transactionIds).as("IDs da transação, na ordem da lista; corpo: %s", result.raw())
                .containsExactlyElementsOf(expected.stream().map(Ref::transactionId).toList());
        assertThat(keys).as("chaves das autorizações; corpo: %s", result.raw())
                .containsExactlyElementsOf(expected.stream().map(Ref::key).toList());

        assertThat(result.raw()).as("campos sem valor são omitidos, nunca null").doesNotContain(":null");
        assertThat(result.raw()).as("o número do cartão não é exibido").doesNotContain(CARD).doesNotContain(B_CARD)
                .doesNotContain("card_number");
        return list;
    }

    /**
     * Uma página exibida por PF7, PF8 ou RETURN_FROM_DETAIL: como {@link #assertPage}, com o ID da conta exibida no
     * {@code account_id} e sem os dados da conta e do resumo.
     */
    private static JsonNode assertListPage(HttpResult result, int pageNumber, boolean hasNextPage, List<Ref> expected,
            String account) {
        JsonNode list = assertPage(result, pageNumber, hasNextPage, expected);
        assertThat(result.body().path("account_id").asText()).as("o ID da conta exibida; corpo: %s", result.raw())
                .isEqualTo(account);
        assertThat(result.body().has("customer")).as("sem customer; corpo: %s", result.raw()).isFalse();
        assertThat(result.body().has("account")).as("sem account; corpo: %s", result.raw()).isFalse();
        assertThat(result.body().has("summary")).as("sem summary; corpo: %s", result.raw()).isFalse();
        return list;
    }

    /** Os campos de uma linha, como exibidos. */
    private static void assertRow(JsonNode row, String transactionId, String originalDate, String originalTime,
            String authType, String approvalStatus, String matchStatus, String approvedAmount) {
        assertThat(row.path("transaction_id").asText()).as("ID da transação; linha: %s", row).isEqualTo(transactionId);
        assertThat(row.path("original_date").asText()).as("data; linha: %s", row).isEqualTo(originalDate);
        assertThat(row.path("original_time").asText()).as("hora; linha: %s", row).isEqualTo(originalTime);
        assertThat(row.path("auth_type").asText()).as("tipo; linha: %s", row).isEqualTo(authType);
        assertThat(row.path("approval_status").asText()).as("status; linha: %s", row).isEqualTo(approvalStatus);
        assertThat(row.path("match_status").asText()).as("correspondência; linha: %s", row).isEqualTo(matchStatus);
        assertThat(row.path("approved_amount").asText()).as("valor; linha: %s", row).isEqualTo(approvedAmount);
    }

    /** Os dados da 007 da conta-base: cliente, limites da Conta e totais do Resumo. */
    private static void assertBaseAccountAndSummaryShown(HttpResult result) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(200);
        assertThat(result.body().path("account_id").asText()).isEqualTo(ACCOUNT);
        assertInteger(result, "customer.customer_id", CUSTOMER_ID);
        assertThat(result.body().path("customer").path("name").asText()).isEqualTo(NAME);
        assertThat(result.body().path("customer").path("address_line_1").asText()).isEqualTo(ADDRESS_1);
        assertThat(result.body().path("customer").path("address_line_2").asText()).isEqualTo(ADDRESS_2);
        assertThat(result.body().path("customer").path("phone").asText()).isEqualTo(PHONE);
        assertInteger(result, "account.account_id", ACCOUNT_ID);
        assertDecimal(result, "account.credit_limit", "5000.00");
        assertDecimal(result, "account.cash_credit_limit", "1000.00");
        assertInteger(result, "summary.approved_auth_count", 3);
        assertDecimal(result, "summary.approved_auth_amount", "1800.00");
        assertInteger(result, "summary.declined_auth_count", 1);
        assertDecimal(result, "summary.declined_auth_amount", "200.00");
        assertDecimal(result, "summary.credit_balance", "1800.00");
        assertDecimal(result, "summary.cash_balance", "0.00");
    }

    /**
     * Uma mensagem da lista (aviso ou recusa): o status HTTP, o {@code error_code} e a mensagem exata, sem códigos
     * técnicos; nenhuma lista, nenhuma navegação e nenhuma autorização selecionada; nenhum campo nulo.
     */
    private static void assertListMessage(HttpResult result, int httpStatus, String errorCode, String message) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        assertThat(result.body().path("error_code").asText()).as("error_code; corpo: %s", result.raw())
                .isEqualTo(errorCode);
        assertThat(result.body().path("message").asText()).as("mensagem; corpo: %s", result.raw()).isEqualTo(message);
        assertNoTechnicalCode(result, errorCode);
        assertThat(result.body().has("authorization_list")).as("sem lista; corpo: %s", result.raw()).isFalse();
        assertThat(result.body().has("navigation")).as("sem navigation; corpo: %s", result.raw()).isFalse();
        assertThat(result.body().has("selected_authorization")).as("corpo: %s", result.raw()).isFalse();
        assertThat(result.raw()).as("campos sem valor são omitidos, nunca null").doesNotContain(":null");
        assertThat(result.raw()).doesNotContain(CARD).doesNotContain(B_CARD);
    }

    private static void assertNoTechnicalCode(HttpResult result, String errorCode) {
        String shown = result.body().path("message").asText();
        assertThat(shown).as("mensagem sem códigos técnicos").doesNotContain(errorCode).doesNotContain("V005")
                .doesNotContain("Exception").doesNotContain("SQL");
        assertThat(result.raw()).as("o texto da exceção não chega à tela").doesNotContain("roteirizada")
                .doesNotContain("simulada");
    }

    /** A falha técnica ao navegar (AC-15): 503, a mensagem, o ID da conta exibida no campo e nenhuma linha. */
    private static void assertNavigationFailure(HttpResult result) {
        assertListMessage(result, 503, "authorization_list_unavailable", MSG_LIST_UNAVAILABLE);
        assertThat(result.body().path("account_id").asText()).as("corpo: %s", result.raw()).isEqualTo(ACCOUNT);
        assertThat(result.body().path("focus_field").asText()).as("corpo: %s", result.raw()).isEqualTo("account_id");
        assertThat(result.body().has("customer")).isFalse();
        assertThat(result.body().has("summary")).isFalse();
    }

    /** PF7 e PF8 sem lista: "Consulte uma conta ..." e nenhuma leitura. */
    private void assertNoListDisplayedForPf7AndPf8() {
        detailReader.clearCalls();
        for (String key : List.of("PF7", "PF8")) {
            assertListMessage(send(key, ACCOUNT), 409, "no_list_displayed", MSG_NO_LIST);
        }
        assertThat(detailReader.readCalls()).as("nenhuma autorização lida").isZero();
    }

    /** AC-4: a consulta não trouxe lista, não leu nenhuma autorização e nenhuma linha pode ser selecionada. */
    private void assertNoListAndNothingReadThenSelectionRefused(HttpResult result) {
        assertThat(result.body().has("authorization_list")).as("nenhuma linha; corpo: %s", result.raw()).isFalse();
        assertThat(detailReader.pageReadCalls()).as("nenhuma leitura da lista nesta consulta").isZero();
        HttpResult selection = select(ACCOUNT, new Selection(1, "S", baseKey(1)));
        assertListMessage(selection, 422, "invalid_selection", MSG_INVALID_SELECTION);
        assertThat(detailReader.readCalls()).as("nenhuma autorização lida").isZero();
    }

    /** A seleção válida de A7: o destino do detalhe e a identificação da autorização (AC-18). */
    private static void assertNavigatedToDetailOfA7(HttpResult result, String value) {
        assertThat(result.status()).as("seleção %s; corpo: %s", value, result.raw()).isEqualTo(200);
        assertThat(result.body().has("error_code")).as("corpo: %s", result.raw()).isFalse();
        JsonNode navigation = result.body().path("navigation");
        assertThat(navigation.path("target").asText()).as("corpo: %s", result.raw()).isEqualTo("authorization_detail");
        assertThat(navigation.path("url").asText()).as("corpo: %s", result.raw()).isEqualTo("/authorization-detail");
        assertThat(navigation.path("url").asText()).as("nenhum dado no endereço").doesNotContain(ACCOUNT)
                .doesNotContain(baseKey(7));
        assertInteger(result, "selected_authorization.account_id", ACCOUNT_ID);
        assertThat(result.body().path("selected_authorization").path("authorization_key").asText())
                .as("a chave de A7; corpo: %s", result.raw()).isEqualTo(baseKey(7));
        assertThat(result.body().path("selected_authorization").path("transaction_id").asText())
                .as("corpo: %s", result.raw()).isEqualTo("TX0000000007");
        assertThat(result.body().has("customer")).as("a conta não é consultada de novo").isFalse();
        assertThat(result.body().has("summary")).as("o Resumo não é consultado de novo").isFalse();
        assertThat(result.raw()).doesNotContain(CARD).doesNotContain(":null");
    }

    /** Recusa de acesso (401/403): {@code AccessError} com status F, o código e a mensagem; nenhuma autorização. */
    private static void assertAccessRejected(HttpResult result, int httpStatus, String code, String message) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        assertThat(result.body().path("status").asText()).as("corpo: %s", result.raw()).isEqualTo("F");
        assertThat(result.body().path("code").asText()).as("corpo: %s", result.raw()).isEqualTo(code);
        assertThat(result.body().path("message").asText()).as("corpo: %s", result.raw()).isEqualTo(message);
        assertThat(result.body().has("authorization_list")).isFalse();
        assertThat(result.body().has("selected_authorization")).isFalse();
        for (int n = 1; n <= BASE_DETAILS; n++) {
            assertThat(result.raw()).as("nenhuma autorização exibida").doesNotContain(tx(n));
        }
    }

    /** NFR-4: toda leitura de página pede no máximo seis Detalhes e nenhuma traz mais de seis. */
    private void assertReadsWithinLimit() {
        for (ScriptedPendingAuthorizationDetailReader.PageRead read : detailReader.pageReads()) {
            assertThat(read.limit()).as("limite pedido; leitura %s", read).isEqualTo(PAGE_READ_LIMIT);
            assertThat(read.rowCount()).as("linhas lidas; leitura %s", read).isLessThanOrEqualTo(PAGE_READ_LIMIT);
        }
    }

    /**
     * Um único erro crítico V005 no Registro de erro: a chave do evento = o ID da conta; {@code error_code_1} = a
     * operação; {@code error_code_2} com a classe da exceção; nenhuma coluna com o texto da exceção ou o cartão.
     */
    private void assertSingleListReadError(String operation) {
        List<ErrorRow> errors = errorRows();
        assertThat(errors).as("um único registro em error_log").hasSize(1);
        ErrorRow error = errors.get(0);
        assertThat(error.locationCode()).isEqualTo("V005");
        assertThat(error.level()).isEqualTo("CRITICAL");
        assertThat(error.subsystem()).isEqualTo("DB");
        assertThat(error.programId()).isEqualTo("COPAUA0C");
        assertThat(error.transactionId()).isEqualTo("CP00");
        assertThat(error.message()).isEqualTo("SUMMARY VIEW AUTH LIST READ FAILED");
        assertThat(error.eventKey()).as("chave do evento = o ID da conta").isEqualTo(ACCOUNT);
        assertThat(error.errorCode1()).as("a operação que falhou").isEqualTo(operation);
        assertThat(error.errorCode2()).as("a classe da exceção").contains("DataAccessResourceFailureException");
        assertThat(error.toString()).as("sem o texto da exceção nem o cartão").doesNotContain("roteirizada")
                .doesNotContain(CARD).doesNotContain(NAME);
    }

    private static void assertInteger(HttpResult result, String path, long expected) {
        JsonNode node = at(result, path);
        assertThat(node.isIntegralNumber()).as("%s é inteiro JSON; corpo: %s", path, result.raw()).isTrue();
        assertThat(node.bigIntegerValue()).as("%s; corpo: %s", path, result.raw())
                .isEqualTo(BigInteger.valueOf(expected));
    }

    private static void assertDecimal(HttpResult result, String path, String expected) {
        JsonNode node = at(result, path);
        assertThat(node.isNumber()).as("%s é número JSON; corpo: %s", path, result.raw()).isTrue();
        assertThat(node.decimalValue()).as("%s; corpo: %s", path, result.raw()).isEqualByComparingTo(expected);
    }

    private static JsonNode at(HttpResult result, String dottedPath) {
        JsonNode node = result.body();
        for (String part : dottedPath.split("\\.")) {
            node = node.path(part);
        }
        return node;
    }

    // =================================================================== apoio: HTTP

    /** O resultado de uma chamada: status HTTP, corpo cru e corpo lido como JSON (ausente se não for JSON). */
    private record HttpResult(int status, String raw, JsonNode body) {
    }

    /** Uma linha marcada: a linha, o valor e a chave exibida (omitida quando nula). */
    private record Selection(Object row, String value, String authorizationKey) {
    }

    private HttpResult enter(String accountId) {
        return send("ENTER", accountId);
    }

    /** A ação e o ID digitado (ausente quando nulo), com o token da consulta. */
    private HttpResult send(String action, String accountId) {
        return postInteraction(fields(action, accountId), StubJwtDecoder.ACCOUNT_SUMMARY_TOKEN);
    }

    /** ENTER com as linhas marcadas, com o token da consulta. */
    private HttpResult select(String accountId, Selection... selections) {
        return postInteraction(selectionFields(accountId, selections), StubJwtDecoder.ACCOUNT_SUMMARY_TOKEN);
    }

    private static Map<String, Object> fields(String action, String accountId) {
        Map<String, Object> fields = new LinkedHashMap<>();
        if (action != null) {
            fields.put("action", action);
        }
        if (accountId != null) {
            fields.put("account_id", accountId);
        }
        return fields;
    }

    private static Map<String, Object> selectionFields(String accountId, Selection... selections) {
        Map<String, Object> fields = fields("ENTER", accountId);
        List<Map<String, Object>> marked = new ArrayList<>();
        for (Selection selection : selections) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("row", selection.row());
            item.put("value", selection.value());
            if (selection.authorizationKey() != null) {
                item.put("authorization_key", selection.authorizationKey());
            }
            marked.add(item);
        }
        fields.put("selections", marked);
        return fields;
    }

    /** Envia a interação por {@code POST /api/account-authorization-summary/interactions}; sem token quando nulo. */
    private HttpResult postInteraction(Map<String, Object> fields, String token) {
        String json;
        try {
            json = WRITER.writeValueAsString(fields);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
        MockHttpServletRequestBuilder builder = post(PATH).contentType(MediaType.APPLICATION_JSON).content(json);
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token);
        }
        try {
            MvcResult result = mockMvc.perform(builder).andReturn();
            String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
            return new HttpResult(result.getResponse().getStatus(), raw, readJson(raw));
        } catch (Exception e) {
            throw new IllegalStateException("Falha ao enviar a interação " + json, e);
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

    // =================================================================== apoio: dados

    /** ID da transação de An na conta-base: TX0000000001, TX0000000002, ... */
    private static String tx(int n) {
        return String.format("TX%010d", n);
    }

    /** ID da transação de Bn na conta-dois. */
    private static String secondTx(int n) {
        return String.format("TXB%09d", n);
    }

    /** Data da autorização registrada pelo sistema de An: três por dia, a partir de 2026-12-04, para trás. */
    private static LocalDate baseDate(int n) {
        return BASE_FIRST_DATE.minusDays((n - 1) / 3);
    }

    /** Hora da autorização (HHMMSSmmm) de An: 21h, 15h e 9h de cada dia, a mais recente primeiro. */
    private static String baseTime(int n) {
        return String.format("%02d3015123", 21 - 6 * ((n - 1) % 3));
    }

    private static LocalDate secondDate(int n) {
        return B_FIRST_DATE.minusDays((n - 1) / 3);
    }

    private static String secondTime(int n) {
        return String.format("%02d4500456", 20 - 6 * ((n - 1) % 3));
    }

    private static String key(LocalDate date, String time) {
        return date.format(DateTimeFormatter.BASIC_ISO_DATE) + time;
    }

    private static String baseKey(int n) {
        return key(baseDate(n), baseTime(n));
    }

    private static String secondKey(int n) {
        return key(secondDate(n), secondTime(n));
    }

    private static List<Ref> base(int from, int to) {
        List<Ref> refs = new ArrayList<>();
        for (int n = from; n <= to; n++) {
            refs.add(new Ref(tx(n), baseKey(n)));
        }
        return refs;
    }

    private static List<Ref> second(int from, int to) {
        List<Ref> refs = new ArrayList<>();
        for (int n = from; n <= to; n++) {
            refs.add(new Ref(secondTx(n), secondKey(n)));
        }
        return refs;
    }

    /** As ímpares são aprovadas ("00", "P"); as pares, recusadas ("05", "D"). */
    private static String responseCode(int n) {
        return n % 2 == 1 ? "00" : "05";
    }

    private void seedBaseMasterData() {
        masterData.addCardXref(CARD, CUSTOMER_ID, ACCOUNT_ID);
        masterData.addAccount(ACCOUNT_ID, "Y", "4321.00", "5000.00", "1000.00");
        masterData.addCustomer(CUSTOMER_ID, NAME, ADDRESS_1, ADDRESS_2, PHONE);
    }

    private void seedSecondMasterData() {
        masterData.addCardXref(B_CARD, B_CUSTOMER_ID, B_ACCOUNT_ID);
        masterData.addAccount(B_ACCOUNT_ID, "Y", "100.00", "3000.00", "500.00");
        masterData.addCustomer(B_CUSTOMER_ID, B_NAME, "AV BRASIL 200", "BELA VISTA SAO PAULO SP", "(11) 98888-0000");
    }

    /** O Resumo da conta-base, o mesmo da 007. */
    private void seedBaseSummary() {
        insertSummary(ACCOUNT_ID, CUSTOMER_ID, "9999.00", "888.00", "1800.00", "0.00", 3, "1800.00", 1, "200.00");
    }

    private void seedSecondSummary() {
        insertSummary(B_ACCOUNT_ID, B_CUSTOMER_ID, "3000.00", "500.00", "400.00", "0.00", 4, "400.00", 3, "150.00");
    }

    private void insertSummary(long accountId, long customerId, String creditLimit, String cashLimit,
            String creditBalance, String cashBalance, int approvedCount, String approvedAmount, int declinedCount,
            String declinedAmount) {
        jdbc.update("INSERT INTO pending_authorization_summary (account_id, customer_id, credit_limit, cash_limit,"
                + " credit_balance, cash_balance, approved_auth_count, approved_auth_amount, declined_auth_count,"
                + " declined_auth_amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                accountId, customerId, new BigDecimal(creditLimit), new BigDecimal(cashLimit),
                new BigDecimal(creditBalance), new BigDecimal(cashBalance), approvedCount,
                new BigDecimal(approvedAmount), declinedCount, new BigDecimal(declinedAmount));
    }

    /** Troca os Detalhes da conta-base por A1 a A{count}. */
    private void reseedBaseDetails(int count) {
        jdbc.update("DELETE FROM pending_authorization_detail WHERE account_id = ?", ACCOUNT_ID);
        seedBaseDetails(count);
    }

    /**
     * A1 a A{count}: A1 = "261203", "143015", "01", "00", "P", 1250.00; A2 = "261203", "120501", "01", "05", "D",
     * aprovado 0.00 e transação 80.00; as demais com a data original "261202", alternando aprovadas e recusadas.
     */
    private void seedBaseDetails(int count) {
        for (int n = 1; n <= count; n++) {
            boolean approved = "00".equals(responseCode(n));
            String originalDate = n <= 2 ? "261203" : "261202";
            String originalTime = n == 1 ? "143015" : n == 2 ? "120501" : String.format("%02d%02d30", 8 + n % 10,
                    n % 60);
            String transactionAmount = n == 1 ? "1250.00" : n == 2 ? "80.00" : (approved ? 100 + n : 50 + n) + ".00";
            insertDetail(ACCOUNT_ID, baseDate(n), baseTime(n), originalDate, originalTime, CARD, tx(n),
                    transactionAmount, responseCode(n), approved ? transactionAmount : "0.00");
        }
    }

    /** B1 a B{count} da conta-dois, com chaves que nunca coincidem com as da conta-base. */
    private void seedSecondDetails(int count) {
        for (int n = 1; n <= count; n++) {
            boolean approved = "00".equals(responseCode(n));
            String transactionAmount = (approved ? 200 + n : 70 + n) + ".00";
            insertDetail(B_ACCOUNT_ID, secondDate(n), secondTime(n), "261120", "110000", B_CARD, secondTx(n),
                    transactionAmount, responseCode(n), approved ? transactionAmount : "0.00");
        }
    }

    private void insertDetail(long accountId, LocalDate authorizationDate, String authorizationTime,
            String originalDate, String originalTime, String card, String transactionId, String transactionAmount,
            String responseCode, String approvedAmount) {
        boolean approved = "00".equals(responseCode);
        jdbc.update("INSERT INTO pending_authorization_detail (account_id, authorization_date, authorization_time,"
                + " original_auth_date, original_auth_time, card_number, transaction_id, transaction_amount,"
                + " auth_response_code, auth_response_reason, approved_amount, match_status, credit_limit,"
                + " credit_balance, auth_type) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                accountId, Date.valueOf(authorizationDate), authorizationTime, originalDate, originalTime, card,
                transactionId, new BigDecimal(transactionAmount), responseCode, approved ? "0000" : "4100",
                new BigDecimal(approvedAmount), approved ? "P" : "D", new BigDecimal("5000.00"),
                new BigDecimal("1800.00"), "01");
    }

    private void updateAmounts(int n, String transactionAmount, String approvedAmount) {
        jdbc.update("UPDATE pending_authorization_detail SET transaction_amount = ?, approved_amount = ?"
                + " WHERE account_id = ? AND transaction_id = ?", new BigDecimal(transactionAmount),
                new BigDecimal(approvedAmount), ACCOUNT_ID, tx(n));
    }

    private void updateMatchStatus(int n, String matchStatus) {
        jdbc.update("UPDATE pending_authorization_detail SET match_status = ? WHERE account_id = ?"
                + " AND transaction_id = ?", matchStatus, ACCOUNT_ID, tx(n));
    }

    /** Os Detalhes, coluna a coluna, na ordem do id. */
    private List<Map<String, Object>> detailRows() {
        return jdbc.queryForList("SELECT * FROM pending_authorization_detail ORDER BY id");
    }

    /** Os Resumos, coluna a coluna, na ordem da conta. */
    private List<Map<String, Object>> summaryRows() {
        return jdbc.queryForList("SELECT * FROM pending_authorization_summary ORDER BY account_id");
    }

    private List<ErrorRow> errorRows() {
        return jdbc.query("SELECT * FROM error_log ORDER BY id", ERROR_ROW_MAPPER);
    }

    private static final RowMapper<ErrorRow> ERROR_ROW_MAPPER = (rs, rowNum) -> new ErrorRow(
            trim(rs.getString("location_code")),
            rs.getString("level"),
            rs.getString("subsystem"),
            rs.getString("program_id"),
            rs.getString("transaction_id"),
            rs.getString("error_code_1"),
            rs.getString("error_code_2"),
            rs.getString("message"),
            rs.getString("event_key"));

    private static String trim(String value) {
        return value == null ? null : value.trim();
    }

    /** Uma linha de {@code error_log} (as colunas que o teste verifica). */
    private record ErrorRow(String locationCode, String level, String subsystem, String programId,
            String transactionId, String errorCode1, String errorCode2, String message, String eventKey) {
    }
}
