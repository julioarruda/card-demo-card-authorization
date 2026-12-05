// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.demo.authorization.support.FakeMasterDataClient;
import com.example.demo.authorization.support.ScriptedPendingAuthorizationSummaryReader;
import com.example.demo.authorization.support.StubJwtDecoder;
import com.example.demo.repository.PendingAuthorizationSummaryRepository;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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
 * Testes de aceitação da feature 007-consulta-de-conta-e-resumo-de-autorizacoes (AC-1 a AC-14): o usuário da consulta
 * de autorizações informa o ID de uma conta e vê o cliente, os limites da Conta e o Resumo de autorizações pendentes;
 * recebe mensagens claras em português quando algo não é encontrado ou falha; volta ao menu com F3 ou com a ação
 * "Voltar ao menu".
 *
 * <p>Cada teste envia interações pela operação {@code interact-account-authorization-summary}
 * ({@code POST /api/account-authorization-summary/interactions}, API-1), por MockMvc com a cadeia de segurança real e
 * o token fictício {@link StubJwtDecoder#ACCOUNT_SUMMARY_TOKEN} (salvo em AC-14), e observa o status HTTP, o corpo
 * ({@code AuthorizationSummaryScreen}, em snake_case e com os campos sem valor omitidos), as chamadas às consultas e as
 * tabelas {@code pending_authorization_summary} (ENT-4) e {@code error_log} (ENT-5), por JDBC.
 *
 * <p>Conta-base (spec): ID da conta 12345678901 na referência cruzada com o cliente 123456789 e o cartão fictício
 * 9999000000007001; conta com limite de crédito 5000.00 e limite de crédito de saque 1000.00; cliente "MARIA EXEMPLO",
 * "RUA DAS FLORES 100" / "CENTRO SAO PAULO SP", "(11) 90000-0000"; Resumo semeado por JDBC com 3 / 1800.00 / 1 /
 * 200.00 / saldo de crédito 1800.00 / saldo de saque 0.00. O Resumo semeado tem limites diferentes dos da Conta
 * (9999.00 e 888.00) e a Conta tem saldo atual 4321.00, para provar que os limites vêm só da Conta e os saldos só do
 * Resumo (BR-3).
 *
 * <p>Substitutos ({@code @Primary}): {@link FakeMasterDataClient} (Account &amp; Card Master Data, da 001, estendido) e
 * {@link ScriptedPendingAuthorizationSummaryReader}, que lê o Resumo pelo repositório real, falha quando o teste manda
 * e conta as leituras; {@link StubJwtDecoder} dá os tokens. Só dados fictícios.
 *
 * <p>Contrato usado (contracts.yaml e plano, "Data model" e D-7 a D-9): 200/404/422/503 com a forma da tela;
 * 401/403 com {@code AccessError} ({@code status} F, {@code code}, {@code message}); falha técnica com um único erro
 * crítico V001 a V004 em {@code error_log}, com a chave do evento = o ID da conta e {@code error_code_1} = a operação.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        AccountAuthorizationSummaryAcceptanceTest.AccountSummarySupportConfiguration.class})
class AccountAuthorizationSummaryAcceptanceTest {

    /** Leitor roteirizável do Resumo e decodificador de token substituto, ambos {@code @Primary}. */
    @TestConfiguration(proxyBeanMethods = false)
    @Import(StubJwtDecoder.Registrar.class)
    static class AccountSummarySupportConfiguration {

        @Bean
        @Primary
        ScriptedPendingAuthorizationSummaryReader scriptedPendingAuthorizationSummaryReader(
                PendingAuthorizationSummaryRepository repository) {
            return new ScriptedPendingAuthorizationSummaryReader(repository);
        }
    }

    private static final String PATH = "/api/account-authorization-summary/interactions";

    private static final String ACCOUNT = "12345678901";
    private static final long ACCOUNT_ID = 12_345_678_901L;
    private static final long CUSTOMER_ID = 123_456_789L;
    private static final String CARD = "9999000000007001";
    private static final String NAME = "MARIA EXEMPLO";
    private static final String ADDRESS_1 = "RUA DAS FLORES 100";
    private static final String ADDRESS_2 = "CENTRO SAO PAULO SP";
    private static final String PHONE = "(11) 90000-0000";
    private static final String UNKNOWN_ACCOUNT = "99999999999";

    private static final String OP_XREF = "lookup-card-xref-by-account:";
    private static final String OP_ACCOUNT = "get-account:";
    private static final String OP_CUSTOMER = "get-customer:";

    /** Leitor JSON exato (decimais e inteiros sem ponto flutuante, zeros à direita preservados), como o da 005. */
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
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanStateAndSeedBaseAccount() {
        jdbc.update("DELETE FROM error_log");
        jdbc.update("DELETE FROM pending_authorization_detail");
        jdbc.update("DELETE FROM pending_authorization_summary");
        masterData.reset();
        summaryReader.reset();
        seedBaseMasterData(true, true);
        seedBaseSummary();
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado a conta-base, quando o usuário informa o ID da conta 12345678901 e confirma, então a consulta
     * exibe o ID da conta 12345678901, o ID do cliente 123456789, o nome "MARIA EXEMPLO", as duas linhas do endereço
     * "RUA DAS FLORES 100" e "CENTRO SAO PAULO SP", o telefone "(11) 90000-0000", o limite de crédito 5.000,00 e o
     * limite de crédito de saque 1.000,00, ambos obtidos da Conta, sem nenhuma mensagem de erro; o número do cartão da
     * referência cruzada não é exibido.
     */
    @Test
    @DisplayName("AC-1 exibe cliente e limites da conta, sem o número do cartão")
    void test_ac1_exibe_cliente_e_limites_da_conta_sem_numero_do_cartao() {
        // Dado: guarda as consultas já feitas quando o Resumo é lido (ordem da BR-2)
        AtomicReference<List<String>> doneBeforeSummary = new AtomicReference<>();
        summaryReader.runBeforeNextRead(() -> doneBeforeSummary.set(masterData.operationLog()));

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então
        assertFoundWithCustomerAndAccount(result);
        assertThat(result.body().has("message")).as("sem mensagem; corpo: %s", result.raw()).isFalse();
        assertThat(result.raw()).as("o número do cartão não é exibido").doesNotContain(CARD);
        assertThat(masterData.operationLog()).as("uma chamada a cada consulta, na ordem da BR-2")
                .containsExactly(OP_XREF + ACCOUNT_ID, OP_ACCOUNT + ACCOUNT_ID, OP_CUSTOMER + CUSTOMER_ID);
        assertThat(summaryReader.readAccountIds()).containsExactly(ACCOUNT_ID);
        assertThat(doneBeforeSummary.get()).as("o Resumo é lido por último")
                .containsExactly(OP_XREF + ACCOUNT_ID, OP_ACCOUNT + ACCOUNT_ID, OP_CUSTOMER + CUSTOMER_ID);
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-2

    /**
     * AC-2 (US-2) Dado a conta-base, quando o usuário consulta a conta 12345678901, então a consulta exibe também o
     * resumo de autorizações pendentes da conta, com os dados obtidos do Resumo de autorizações pendentes (e não da
     * Conta): contagem de aprovadas 3, valor aprovado 1.800,00, contagem de recusadas 1, valor recusado 200,00, saldo
     * de crédito 1.800,00 e saldo de saque 0,00; e, depois da consulta, a conta, o cliente e o resumo continuam
     * exatamente como estavam.
     */
    @Test
    @DisplayName("AC-2 exibe os totais do Resumo e não altera nada")
    void test_ac2_exibe_resumo_do_resumo_e_nao_altera_nada() {
        // Dado
        Map<String, Object> summaryBefore = summaryRow();

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então
        assertFoundWithCustomerAndAccount(result);
        assertBaseSummaryTotals(result);
        // Os limites continuam os da Conta, e não os do Resumo (9999.00 e 888.00)
        assertDecimal(result, "account.credit_limit", "5000.00");
        assertDecimal(result, "account.cash_credit_limit", "1000.00");
        // Somente leitura (BR-7)
        assertThat(summaryRow()).as("Resumo sem nenhuma mudança").isEqualTo(summaryBefore);
        assertThat(count("pending_authorization_summary")).isEqualTo(1);
        assertThat(count("pending_authorization_detail")).isZero();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-3 (US-2) Dado a conta-base sem nenhum Resumo de autorizações pendentes para a conta 12345678901, quando o
     * usuário consulta essa conta, então a consulta exibe os dados do cliente e os limites da conta como em AC-1, exibe
     * a mensagem "Não há autorizações pendentes para a conta 12345678901." e não exibe nenhum dado de resumo
     * (contagens, valores aprovado e recusado e saldos de crédito e de saque ficam em branco, e não como zero); isso
     * não é tratado como erro, nenhum resumo é criado e nada é registrado no Registro de erro.
     */
    @Test
    @DisplayName("AC-3 sem Resumo exibe a mensagem e deixa os campos do resumo em branco")
    void test_ac3_sem_resumo_exibe_mensagem_e_campos_do_resumo_em_branco() {
        // Dado
        jdbc.update("DELETE FROM pending_authorization_summary");

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então
        assertFoundWithCustomerAndAccount(result);
        assertThat(result.body().path("message").asText()).as("mensagem; corpo: %s", result.raw())
                .isEqualTo("Não há autorizações pendentes para a conta 12345678901.");
        assertThat(result.body().has("summary")).as("summary omitido, e não zerado; corpo: %s", result.raw())
                .isFalse();
        assertThat(summaryReader.readAccountIds()).containsExactly(ACCOUNT_ID);
        assertThat(count("pending_authorization_summary")).as("nenhum resumo criado").isZero();
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-3

    /**
     * AC-4 (US-3) Dado a consulta aberta, quando o usuário confirma com o ID da conta em branco, então a consulta exibe
     * a mensagem "Informe o ID da conta.", não consulta a referência cruzada, a conta, o cliente nem o resumo, e não
     * exibe nenhum dado.
     */
    @Test
    @DisplayName("AC-4 ID em branco pede o ID sem consultar nada")
    void test_ac4_id_em_branco_pede_o_id_sem_consultar() {
        List<String> blanks = new ArrayList<>();
        blanks.add(null); // campo ausente
        blanks.add("");
        blanks.add("   ");

        for (String blank : blanks) {
            HttpResult result = enter(blank);

            assertScreenError(result, 422, "account_id_required", "Informe o ID da conta.");
            assertFocusOnAccountId(result);
        }
        assertNothingConsulted();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-5 (US-3) Dado a consulta aberta, quando o usuário confirma com o ID da conta "1234567890A", "12345 67890" ou
     * "-1234567890", então a consulta exibe a mensagem "O ID da conta deve ser numérico.", não faz nenhuma consulta e
     * não exibe nenhum dado.
     */
    @Test
    @DisplayName("AC-5 ID não numérico é recusado sem consultar nada")
    void test_ac5_id_nao_numerico_recusado_sem_consultar() {
        for (String invalid : List.of("1234567890A", "12345 67890", "-1234567890")) {
            HttpResult result = enter(invalid);

            assertScreenError(result, 422, "account_id_not_numeric", "O ID da conta deve ser numérico.");
            assertFocusOnAccountId(result);
        }
        assertNothingConsulted();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-6 (US-3) Dado a consulta aberta, quando o usuário confirma com o ID da conta numérico "1234567890" (10
     * dígitos) ou "123456789012" (12 dígitos), então a consulta exibe a mensagem "O ID da conta deve ter 11 dígitos.",
     * não faz nenhuma consulta e não exibe nenhum dado; e o ID "00000000001", com 11 dígitos, é aceito e consultado.
     */
    @Test
    @DisplayName("AC-6 ID sem 11 dígitos é recusado e zeros à esquerda são aceitos")
    void test_ac6_id_sem_11_digitos_recusado_e_zeros_a_esquerda_aceitos() {
        // Quando / Então: 10 e 12 dígitos
        for (String invalid : List.of("1234567890", "123456789012")) {
            HttpResult result = enter(invalid);

            assertScreenError(result, 422, "account_id_invalid_length", "O ID da conta deve ter 11 dígitos.");
            assertFocusOnAccountId(result);
        }
        assertNothingConsulted();

        // Quando / Então: 11 dígitos com zeros à esquerda é consultado (a conta 1 não existe na referência cruzada)
        HttpResult accepted = enter("00000000001");

        assertScreenError(accepted, 404, "account_not_found_in_xref", "Conta 00000000001 não encontrada.");
        assertThat(masterData.operationLog()).as("consultado pelo ID 1")
                .containsExactly(OP_XREF + 1L);
        assertThat(summaryReader.readCalls()).isZero();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-7 (US-3) Dado que o ID da conta 99999999999 não existe na referência cruzada, quando o usuário consulta essa
     * conta, então a consulta exibe a mensagem "Conta 99999999999 não encontrada.", sem códigos técnicos, não consulta
     * a conta, o cliente nem o resumo, não exibe nenhum dado e deixa o campo do ID da conta pronto para correção, com o
     * valor informado.
     */
    @Test
    @DisplayName("AC-7 conta fora da referência cruzada não é encontrada")
    void test_ac7_conta_fora_da_referencia_cruzada_nao_encontrada() {
        // Quando
        HttpResult result = enter(UNKNOWN_ACCOUNT);

        // Então
        assertScreenError(result, 404, "account_not_found_in_xref", "Conta 99999999999 não encontrada.");
        assertFocusOnAccountId(result);
        assertThat(result.body().path("account_id").asText()).as("o valor informado é mantido; corpo: %s",
                result.raw()).isEqualTo(UNKNOWN_ACCOUNT);
        assertThat(masterData.operationLog()).containsExactly(OP_XREF + 99_999_999_999L);
        assertThat(summaryReader.readCalls()).isZero();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-8 (US-3) Dado que o ID da conta 12345678901 existe na referência cruzada, mas a conta não é encontrada no
     * cadastro de contas, quando o usuário consulta essa conta, então a consulta exibe a mensagem "Conta 12345678901
     * não encontrada no cadastro de contas.", sem códigos técnicos, não consulta o cliente nem o resumo, não exibe
     * nenhum dado e deixa o campo do ID da conta pronto para correção.
     */
    @Test
    @DisplayName("AC-8 conta fora do cadastro de contas não é encontrada")
    void test_ac8_conta_fora_do_cadastro_de_contas_nao_encontrada() {
        // Dado: referência cruzada e cliente, sem a conta
        masterData.reset();
        seedBaseMasterData(false, true);

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então
        assertScreenError(result, 404, "account_not_found",
                "Conta 12345678901 não encontrada no cadastro de contas.");
        assertFocusOnAccountId(result);
        assertThat(result.body().path("account_id").asText()).isEqualTo(ACCOUNT);
        assertThat(masterData.operationLog()).containsExactly(OP_XREF + ACCOUNT_ID, OP_ACCOUNT + ACCOUNT_ID);
        assertThat(summaryReader.readCalls()).isZero();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-9 (US-3) Dado que a conta 12345678901 existe na referência cruzada e no cadastro de contas, ligada ao cliente
     * 123456789, mas esse cliente não é encontrado no cadastro de clientes, quando o usuário consulta essa conta, então
     * a consulta exibe a mensagem "Cliente 123456789 não encontrado.", sem códigos técnicos, não consulta o resumo, não
     * exibe nenhum dado da conta, do cliente nem do resumo, e deixa o campo do ID da conta pronto para correção.
     */
    @Test
    @DisplayName("AC-9 cliente não encontrado, sem nenhum dado")
    void test_ac9_cliente_nao_encontrado_sem_dados() {
        // Dado: referência cruzada e conta, sem o cliente
        masterData.reset();
        seedBaseMasterData(true, false);

        // Quando
        HttpResult result = enter(ACCOUNT);

        // Então
        assertScreenError(result, 404, "customer_not_found", "Cliente 123456789 não encontrado.");
        assertFocusOnAccountId(result);
        assertThat(result.body().path("account_id").asText()).isEqualTo(ACCOUNT);
        assertThat(masterData.operationLog())
                .containsExactly(OP_XREF + ACCOUNT_ID, OP_ACCOUNT + ACCOUNT_ID, OP_CUSTOMER + CUSTOMER_ID);
        assertThat(summaryReader.readCalls()).isZero();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-10 (US-3) Dado a conta-base, quando o usuário consulta a conta 12345678901 e a consulta da referência cruzada,
     * da conta, do cliente ou do resumo falha por motivo técnico (por exemplo, a fonte está indisponível), então a
     * consulta exibe, respectivamente, a mensagem "Erro de sistema ao consultar a referência cruzada da conta
     * 12345678901. Tente novamente.", "Erro de sistema ao consultar a conta 12345678901. Tente novamente.", "Erro de
     * sistema ao consultar o cliente 123456789. Tente novamente." ou "Erro de sistema ao consultar o resumo de
     * autorizações da conta 12345678901. Tente novamente.", sem nenhum código técnico na mensagem, não faz as
     * consultas seguintes, não exibe nenhum dado, e um único erro crítico é registrado no Registro de erro, com o ID
     * da conta como chave do evento e os detalhes técnicos da falha.
     */
    @Test
    @DisplayName("AC-10 falha técnica em cada consulta registra um único erro crítico")
    void test_ac10_falha_tecnica_em_cada_consulta_registra_um_erro_critico() {
        // Referência cruzada (V001)
        resetCallsFailuresAndErrors();
        masterData.failLookupCardXrefByAccount();
        HttpResult xref = enter(ACCOUNT);
        assertScreenError(xref, 503, "xref_unavailable",
                "Erro de sistema ao consultar a referência cruzada da conta 12345678901. Tente novamente.");
        assertThat(masterData.operationLog()).containsExactly(OP_XREF + ACCOUNT_ID);
        assertThat(summaryReader.readCalls()).isZero();
        assertSingleCriticalError("V001", "CICS", "SUMMARY VIEW XREF READ FAILED", "lookup-card-xref-by-account",
                "MasterDataAccessException");

        // Conta (V002)
        resetCallsFailuresAndErrors();
        masterData.failGetAccount();
        HttpResult account = enter(ACCOUNT);
        assertScreenError(account, 503, "account_unavailable",
                "Erro de sistema ao consultar a conta 12345678901. Tente novamente.");
        assertThat(masterData.operationLog()).containsExactly(OP_XREF + ACCOUNT_ID, OP_ACCOUNT + ACCOUNT_ID);
        assertThat(summaryReader.readCalls()).isZero();
        assertSingleCriticalError("V002", "CICS", "SUMMARY VIEW ACCT READ FAILED", "get-account",
                "MasterDataAccessException");

        // Cliente (V003): a mensagem traz o ID do cliente; a chave do evento continua o ID da conta
        resetCallsFailuresAndErrors();
        masterData.failGetCustomer();
        HttpResult customer = enter(ACCOUNT);
        assertScreenError(customer, 503, "customer_unavailable",
                "Erro de sistema ao consultar o cliente 123456789. Tente novamente.");
        assertThat(masterData.operationLog())
                .containsExactly(OP_XREF + ACCOUNT_ID, OP_ACCOUNT + ACCOUNT_ID, OP_CUSTOMER + CUSTOMER_ID);
        assertThat(summaryReader.readCalls()).isZero();
        assertSingleCriticalError("V003", "CICS", "SUMMARY VIEW CUST READ FAILED", "get-customer",
                "MasterDataAccessException");

        // Resumo (V004)
        resetCallsFailuresAndErrors();
        summaryReader.failReads();
        HttpResult summary = enter(ACCOUNT);
        assertScreenError(summary, 503, "summary_unavailable",
                "Erro de sistema ao consultar o resumo de autorizações da conta 12345678901. Tente novamente.");
        assertThat(masterData.operationLog())
                .containsExactly(OP_XREF + ACCOUNT_ID, OP_ACCOUNT + ACCOUNT_ID, OP_CUSTOMER + CUSTOMER_ID);
        assertThat(summaryReader.readAccountIds()).as("uma única leitura, sem nova tentativa")
                .containsExactly(ACCOUNT_ID);
        assertSingleCriticalError("V004", "DB", "SUMMARY VIEW AUTH SUMMARY FAILED",
                "read-pending-authorization-summary", "DataAccessResourceFailureException");
    }

    /**
     * AC-11 (US-3) Dado que a consulta exibe a mensagem de AC-7 para a conta 99999999999, quando o usuário informa o ID
     * da conta 12345678901 da conta-base e confirma, então a mensagem anterior deixa de ser exibida e a consulta exibe
     * os dados de AC-1 e AC-2; e, depois de qualquer resultado, a consulta continua aberta, pronta para receber outro
     * ID de conta.
     */
    @Test
    @DisplayName("AC-11 nova consulta substitui a mensagem e os dados anteriores")
    void test_ac11_nova_consulta_substitui_mensagem_e_dados_anteriores() {
        // Dado: a mensagem de AC-7
        HttpResult notFound = enter(UNKNOWN_ACCOUNT);
        assertScreenError(notFound, 404, "account_not_found_in_xref", "Conta 99999999999 não encontrada.");

        // Quando: a conta-base
        HttpResult found = enter(ACCOUNT);

        // Então: os dados de AC-1 e AC-2, sem a mensagem anterior
        assertFoundWithCustomerAndAccount(found);
        assertBaseSummaryTotals(found);
        assertThat(found.body().has("message")).as("a mensagem anterior deixa de ser exibida; corpo: %s",
                found.raw()).isFalse();

        // E depois de uma falha técnica, a consulta continua pronta para outro pedido
        masterData.failGetAccount();
        HttpResult failure = enter(ACCOUNT);
        assertThat(failure.status()).as("status HTTP; corpo: %s", failure.raw()).isEqualTo(503);
        masterData.clearFailures();

        HttpResult again = enter(ACCOUNT);
        assertFoundWithCustomerAndAccount(again);
        assertBaseSummaryTotals(again);
        assertThat(again.body().has("message")).as("corpo: %s", again.raw()).isFalse();
    }

    // =================================================================== US-4

    /**
     * AC-12 (US-4) Dado a consulta aberta, com ou sem um ID de conta digitado e com ou sem dados exibidos, quando o
     * usuário pressiona a tecla F3 ou aciona a ação visível "Voltar ao menu", então, nos dois casos, o usuário é levado
     * ao menu principal da Security &amp; Navigation (ou, enquanto esse menu não existir, ao substituto que honra o
     * mesmo contrato), sem que a referência cruzada, a conta, o cliente ou o resumo sejam consultados; e a ação "Voltar
     * ao menu" está sempre visível na consulta.
     */
    @Test
    @DisplayName("AC-12 F3 e Voltar ao menu levam ao menu sem consultar nada")
    void test_ac12_f3_e_voltar_ao_menu_levam_ao_menu_sem_consultar() {
        // Dado: dados exibidos de uma consulta anterior
        assertThat(enter(ACCOUNT).status()).isEqualTo(200);

        List<String> typedIds = new ArrayList<>();
        typedIds.add(null); // sem ID digitado
        typedIds.add(ACCOUNT);

        for (String action : List.of("PF3", "BACK_TO_MENU")) {
            for (String typed : typedIds) {
                masterData.clearCalls();
                summaryReader.clearCalls();

                // Quando
                HttpResult result = send(action, typed);

                // Então
                assertThat(result.status()).as("status HTTP de %s/%s; corpo: %s", action, typed, result.raw())
                        .isEqualTo(200);
                JsonNode navigation = result.body().path("navigation");
                assertThat(navigation.path("target").asText()).as("destino; corpo: %s", result.raw())
                        .isEqualTo("main_menu");
                assertThat(navigation.path("url").asText()).as("endereço do menu; corpo: %s", result.raw())
                        .isEqualTo("/menu");
                assertThat(navigation.path("url").asText()).as("nenhum dado de conta no endereço")
                        .doesNotContain(ACCOUNT);
                assertThat(result.body().has("error_code")).as("corpo: %s", result.raw()).isFalse();
                assertNoData(result);
                assertNothingConsulted();
            }
        }
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-13 (US-4) Dado a consulta exibindo os dados da conta-base, quando o usuário pressiona uma tecla sem função na
     * consulta, por exemplo PF5, PF7, PF8 ou PF12, então a consulta exibe a mensagem "Tecla inválida.", sem códigos
     * técnicos, não faz nenhuma consulta e mantém o ID da conta e os dados que já estavam na tela.
     *
     * <p>PF7 e PF8 deixaram de ser teclas sem função: navegam na lista de autorizações pendentes (008 AC-7, AC-11,
     * AC-16 e AC-17); por isso este teste usa só PF5, PF12 e uma ação desconhecida.
     */
    @Test
    @DisplayName("AC-13 tecla sem função responde Tecla inválida sem consultar nada")
    void test_ac13_tecla_sem_funcao_responde_tecla_invalida_sem_consultar() {
        // Dado: a consulta exibindo os dados da conta-base
        assertThat(enter(ACCOUNT).status()).isEqualTo(200);
        masterData.clearCalls();
        summaryReader.clearCalls();

        // Quando / Então: as teclas do critério e uma ação desconhecida
        for (String action : List.of("PF5", "PF12", "XYZ")) {
            HttpResult result = send(action, ACCOUNT);

            assertScreenError(result, 422, "invalid_key", "Tecla inválida.");
        }
        assertNothingConsulted();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-14 (US-1) Dado a conta-base, quando um usuário não autenticado pelo provedor de identidade corporativo, ou
     * autenticado mas sem a permissão de consulta de conta e resumo de autorizações (por exemplo, um usuário que tem
     * apenas permissões de outras operações), tenta consultar a conta 12345678901, então a consulta é recusada e nenhum
     * dado da conta, do cliente ou do resumo é exibido; e um usuário de um perfil da área de autorizações ou de
     * atendimento que recebeu essa permissão consegue consultar a conta como em AC-1.
     */
    @Test
    @DisplayName("AC-14 sem autenticação ou sem permissão é recusado; com a permissão consulta")
    void test_ac14_sem_autenticacao_ou_sem_permissao_recusado_e_com_permissao_consulta() {
        // Não autenticado: sem token e com token que o provedor não reconhece
        assertAccessRejected(send("ENTER", ACCOUNT, null), 401, "unauthenticated", "Usuário não autenticado.");
        assertAccessRejected(send("ENTER", ACCOUNT, StubJwtDecoder.INVALID_TOKEN), 401, "unauthenticated",
                "Usuário não autenticado.");

        // Autenticado sem a permissão: só outra permissão de leitura, ou só a permissão da marcação de fraude
        String forbidden = "Usuário sem permissão para a consulta de conta e resumo de autorizações.";
        assertAccessRejected(send("ENTER", ACCOUNT, StubJwtDecoder.NO_PERMISSION_TOKEN), 403, "forbidden",
                forbidden);
        assertAccessRejected(send("ENTER", ACCOUNT, StubJwtDecoder.AUTHORIZED_TOKEN), 403, "forbidden", forbidden);

        assertNothingConsulted();

        // Com a permissão própria da consulta: como em AC-1
        HttpResult allowed = send("ENTER", ACCOUNT, StubJwtDecoder.ACCOUNT_SUMMARY_TOKEN);
        assertFoundWithCustomerAndAccount(allowed);
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== apoio: verificações

    /**
     * Sucesso (HTTP 200): sem {@code error_code}, {@code focus_field} nem {@code navigation}; o ID da conta como
     * informado; o cliente e os limites da conta-base, em snake_case e com os valores exatos (duas casas); nenhum campo
     * nulo serializado; o número do cartão nunca aparece.
     */
    private static void assertFoundWithCustomerAndAccount(HttpResult result) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(200);
        JsonNode body = result.body();
        assertThat(body.has("error_code")).as("sem error_code; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("focus_field")).as("sem focus_field; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("navigation")).as("sem navigation; corpo: %s", result.raw()).isFalse();
        assertThat(body.path("account_id").asText()).as("account_id; corpo: %s", result.raw()).isEqualTo(ACCOUNT);

        assertInteger(result, "customer.customer_id", CUSTOMER_ID);
        assertText(result, "customer.name", NAME);
        assertText(result, "customer.address_line_1", ADDRESS_1);
        assertText(result, "customer.address_line_2", ADDRESS_2);
        assertText(result, "customer.phone", PHONE);

        assertInteger(result, "account.account_id", ACCOUNT_ID);
        assertDecimal(result, "account.credit_limit", "5000.00");
        assertDecimal(result, "account.cash_credit_limit", "1000.00");

        assertThat(result.raw()).as("campos sem valor são omitidos, nunca null").doesNotContain(":null");
        assertThat(result.raw()).as("o número do cartão não é exibido").doesNotContain(CARD);
    }

    /** Os totais do Resumo da conta-base, só do Resumo (BR-3): 3 / 1800.00 / 1 / 200.00 / 1800.00 / 0.00. */
    private static void assertBaseSummaryTotals(HttpResult result) {
        assertInteger(result, "summary.approved_auth_count", 3);
        assertDecimal(result, "summary.approved_auth_amount", "1800.00");
        assertInteger(result, "summary.declined_auth_count", 1);
        assertDecimal(result, "summary.declined_auth_amount", "200.00");
        assertDecimal(result, "summary.credit_balance", "1800.00");
        assertDecimal(result, "summary.cash_balance", "0.00");
    }

    /**
     * Erro com a forma da tela: o status HTTP, o {@code error_code} e a mensagem exata; a mensagem sem códigos técnicos
     * (nem o {@code error_code}, nem "Resp", "Reas" ou "COPA", nem o texto da exceção); nenhum dado nem navegação; nenhum
     * campo nulo serializado.
     */
    private static void assertScreenError(HttpResult result, int httpStatus, String errorCode, String message) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        assertThat(result.body().path("error_code").asText()).as("error_code; corpo: %s", result.raw())
                .isEqualTo(errorCode);
        String shown = result.body().path("message").asText();
        assertThat(shown).as("mensagem; corpo: %s", result.raw()).isEqualTo(message);
        assertThat(shown).as("mensagem sem códigos técnicos").doesNotContain(errorCode).doesNotContain("Resp")
                .doesNotContain("Reas").doesNotContain("COPA");
        assertThat(result.raw()).as("o texto da exceção não chega à tela").doesNotContain("simulada")
                .doesNotContain("roteirizada");
        assertThat(result.raw()).as("campos sem valor são omitidos, nunca null").doesNotContain(":null");
        assertThat(result.body().has("navigation")).as("sem navigation; corpo: %s", result.raw()).isFalse();
        assertNoData(result);
    }

    /** O campo do ID da conta fica pronto para correção. */
    private static void assertFocusOnAccountId(HttpResult result) {
        assertThat(result.body().path("focus_field").asText()).as("focus_field; corpo: %s", result.raw())
                .isEqualTo("account_id");
    }

    /** Nenhum dado do cliente, da conta ou do resumo (nem dado pessoal) na resposta. */
    private static void assertNoData(HttpResult result) {
        assertThat(result.body().has("customer")).as("sem customer; corpo: %s", result.raw()).isFalse();
        assertThat(result.body().has("account")).as("sem account; corpo: %s", result.raw()).isFalse();
        assertThat(result.body().has("summary")).as("sem summary; corpo: %s", result.raw()).isFalse();
        assertThat(result.raw()).doesNotContain(NAME).doesNotContain(ADDRESS_1).doesNotContain(PHONE)
                .doesNotContain(CARD);
    }

    /** Recusa de acesso (401/403): {@code AccessError} com status F, o código e a mensagem; nenhum dado. */
    private static void assertAccessRejected(HttpResult result, int httpStatus, String code, String message) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        assertThat(result.body().path("status").asText()).as("status; corpo: %s", result.raw()).isEqualTo("F");
        assertThat(result.body().path("code").asText()).as("code; corpo: %s", result.raw()).isEqualTo(code);
        assertThat(result.body().path("message").asText()).as("mensagem; corpo: %s", result.raw()).isEqualTo(message);
        assertNoData(result);
    }

    /** Nenhuma consulta: nem referência cruzada, nem conta, nem cliente, nem Resumo. */
    private void assertNothingConsulted() {
        assertThat(masterData.operationLog()).as("nenhuma consulta à Account & Card Master Data").isEmpty();
        assertThat(masterData.lookupCardXrefByAccountCalls()).isZero();
        assertThat(masterData.getAccountCalls()).isZero();
        assertThat(masterData.getCustomerCalls()).isZero();
        assertThat(summaryReader.readCalls()).as("nenhuma leitura do Resumo").isZero();
    }

    /**
     * Um único erro crítico no Registro de erro: o código de localização, o subsistema e a mensagem do catálogo; a
     * chave do evento = o ID da conta; {@code error_code_1} = a operação e {@code error_code_2} com a classe da
     * exceção. Nenhuma coluna traz o texto da exceção, dados pessoais nem o número do cartão (D-7, NFR-3).
     */
    private void assertSingleCriticalError(String locationCode, String subsystem, String catalogMessage,
            String operation, String exceptionClass) {
        List<ErrorRow> errors = errorRows();
        assertThat(errors).as("um único registro em error_log (%s)", locationCode).hasSize(1);
        ErrorRow error = errors.get(0);
        assertThat(error.locationCode()).isEqualTo(locationCode);
        assertThat(error.level()).isEqualTo("CRITICAL");
        assertThat(error.subsystem()).isEqualTo(subsystem);
        assertThat(error.programId()).isEqualTo("COPAUA0C");
        assertThat(error.transactionId()).isEqualTo("CP00");
        assertThat(error.message()).isEqualTo(catalogMessage);
        assertThat(error.eventKey()).as("chave do evento = o ID da conta").isEqualTo(ACCOUNT);
        assertThat(error.errorCode1()).as("a operação que falhou").isEqualTo(operation);
        assertThat(error.errorCode2()).as("a classe da exceção").contains(exceptionClass);
        String allColumns = error.toString();
        assertThat(allColumns).as("sem o texto da exceção").doesNotContain("simulada").doesNotContain("roteirizada");
        assertThat(allColumns).as("sem dados pessoais nem o cartão").doesNotContain(NAME)
                .doesNotContain("RUA DAS FLORES").doesNotContain("CENTRO SAO PAULO").doesNotContain(PHONE)
                .doesNotContain(CARD);
    }

    private static void assertText(HttpResult result, String path, String expected) {
        JsonNode node = at(result, path);
        assertThat(node.isTextual()).as("%s é texto; corpo: %s", path, result.raw()).isTrue();
        assertThat(node.asText()).as("%s; corpo: %s", path, result.raw()).isEqualTo(expected);
    }

    private static void assertInteger(HttpResult result, String path, long expected) {
        JsonNode node = at(result, path);
        assertThat(node.isIntegralNumber()).as("%s é inteiro JSON; corpo: %s", path, result.raw()).isTrue();
        assertThat(node.bigIntegerValue()).as("%s; corpo: %s", path, result.raw())
                .isEqualTo(BigInteger.valueOf(expected));
    }

    /** Número JSON decimal com o valor e a escala exatos (duas casas), lido sem ponto flutuante. */
    private static void assertDecimal(HttpResult result, String path, String expected) {
        JsonNode node = at(result, path);
        assertThat(node.isNumber()).as("%s é número JSON; corpo: %s", path, result.raw()).isTrue();
        assertThat(node.decimalValue()).as("%s; corpo: %s", path, result.raw())
                .isEqualByComparingTo(expected)
                .isEqualTo(new BigDecimal(expected));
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

    /** ENTER com o ID dado (ausente quando nulo), com o token da consulta. */
    private HttpResult enter(String accountId) {
        return send("ENTER", accountId);
    }

    /** A ação e o ID dados (ausente quando nulo), com o token da consulta. */
    private HttpResult send(String action, String accountId) {
        return send(action, accountId, StubJwtDecoder.ACCOUNT_SUMMARY_TOKEN);
    }

    /** Envia a interação por {@code POST /api/account-authorization-summary/interactions}; sem token quando nulo. */
    private HttpResult send(String action, String accountId, String token) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (action != null) {
            fields.put("action", action);
        }
        if (accountId != null) {
            fields.put("account_id", accountId);
        }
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

    /**
     * A conta-base na Account &amp; Card Master Data: a referência cruzada sempre; a conta e o cliente quando pedidos.
     * A conta tem saldo atual 4321.00, que nunca deve aparecer como saldo do resumo.
     */
    private void seedBaseMasterData(boolean withAccount, boolean withCustomer) {
        masterData.addCardXref(CARD, CUSTOMER_ID, ACCOUNT_ID);
        if (withAccount) {
            masterData.addAccount(ACCOUNT_ID, "Y", "4321.00", "5000.00", "1000.00");
        }
        if (withCustomer) {
            masterData.addCustomer(CUSTOMER_ID, NAME, ADDRESS_1, ADDRESS_2, PHONE);
        }
    }

    /** O Resumo da conta-base, com limites diferentes dos da Conta (9999.00 e 888.00). */
    private void seedBaseSummary() {
        jdbc.update("INSERT INTO pending_authorization_summary (account_id, customer_id, credit_limit, cash_limit,"
                + " credit_balance, cash_balance, approved_auth_count, approved_auth_amount, declined_auth_count,"
                + " declined_auth_amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                ACCOUNT_ID, CUSTOMER_ID, new BigDecimal("9999.00"), new BigDecimal("888.00"),
                new BigDecimal("1800.00"), new BigDecimal("0.00"), 3, new BigDecimal("1800.00"), 1,
                new BigDecimal("200.00"));
    }

    /** Antes de cada cenário de AC-10: limpa as falhas, as contagens e o Registro de erro, mantendo os dados. */
    private void resetCallsFailuresAndErrors() {
        masterData.clearFailures();
        masterData.clearCalls();
        summaryReader.reset();
        jdbc.update("DELETE FROM error_log");
    }

    /** A linha do Resumo da conta-base, coluna a coluna. */
    private Map<String, Object> summaryRow() {
        return jdbc.queryForMap("SELECT * FROM pending_authorization_summary WHERE account_id = ?", ACCOUNT_ID);
    }

    private int count(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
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
