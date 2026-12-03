// Feature: 003-decisao-de-autorizacao-e-registro-do-resultado
package com.example.demo.authorization;

import static com.example.demo.authorization.AuthorizationAcceptanceTest.TIME;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.allDetails;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.assertCount;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.assertMoney;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.cleanDatabase;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.errorLogs;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.errorLogsAt;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.message;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.pauseForDistinctTimestamp;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.seedSummary;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.summary;
import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.authorization.AuthorizationAcceptanceTest.Req;
import com.example.demo.authorization.support.FakeAuthorizationReplySender;
import com.example.demo.authorization.support.FakeAuthorizationRequestQueue;
import com.example.demo.authorization.support.FakeMasterDataClient;
import com.example.demo.service.AuthorizationProcessingService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 003-decisao-de-autorizacao-e-registro-do-resultado (AC-1 a AC-19): a decisão
 * escolhe um único motivo pela ordem de prioridade (3100, 4100, 4200, 4300; 5100 e 5200 não são avaliados) e o
 * resultado, inclusive as recusas 4200 e 4300, é registrado no resumo e no detalhe.
 *
 * <p>Cada teste entrega uma solicitação (EVT-1) ao {@link AuthorizationProcessingService} e observa só o que é
 * visível de fora: a resposta de seis campos entregue à porta de resposta (EVT-2), as tabelas
 * {@code pending_authorization_summary}, {@code pending_authorization_detail} e {@code error_log}, e as chamadas à
 * porta {@code MasterDataClient}. As portas são os substitutos em memória de
 * {@link AuthorizationAcceptanceTest.FakePortsConfiguration}; o banco é H2, criado pelas migrações Flyway. Os
 * auxiliares estáticos de pacote de {@link AuthorizationAcceptanceTest} são reaproveitados sem mudança.
 *
 * <p>Convenções: só números de cartão fictícios (prefixo 999); conta ativa tem status {@code Y}, conta não ativa
 * tem {@code C} (ou {@code N}), conta sem status tem {@code null} ou vazio; valores no formato do contrato
 * ({@code 5000.00}). O registro do cartão vem do {@link FakeMasterDataClient}: {@code addCardXref} cria um ativo.
 * Por D-11 do plano, os testes também verificam a consulta do registro do cartão ({@code lookupCardCalls}); só o
 * AC-3 (cartão fora da referência cruzada) já passa antes da implementação.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(AuthorizationAcceptanceTest.FakePortsConfiguration.class)
class AuthorizationReasonPriorityAcceptanceTest {

    @Autowired
    AuthorizationProcessingService processingService;

    @Autowired
    FakeMasterDataClient masterData;

    @Autowired
    FakeAuthorizationReplySender replySender;

    @Autowired
    FakeAuthorizationRequestQueue requestQueue;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        cleanDatabase(jdbc);
        masterData.reset();
        replySender.reset();
        requestQueue.reset();
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado um cartão de 16 dígitos presente na referência cruzada, com registro do cartão encontrado e
     * ativo, ligado a uma conta encontrada cujo status não é ativo e a um cliente encontrado, e um resumo de
     * autorizações pendentes da conta encontrado com limite de crédito 5.000,00 e saldo de crédito 4.900,00
     * (crédito disponível 100,00), quando chega uma solicitação de 500,00 para esse cartão, então a resposta traz
     * código de resposta 05, motivo 4100 e valor aprovado 0, e não 4300, porque fundos insuficientes vem antes de
     * conta encerrada na ordem de prioridade, e nenhum registro de erro é gravado pelas consultas.
     */
    @ParameterizedTest(name = "AC-1 conta com status [{0}]")
    @ValueSource(strings = {"C", "N"})
    @DisplayName("AC-1 fundos insuficientes antes de conta encerrada, com resumo")
    void test_ac1_fundos_insuficientes_antes_de_conta_encerrada_com_resumo(String accountStatus) {
        // Dado
        String card = "9993000000000101";
        long account = 30000000101L;
        register(card, 300000101L, account, accountStatus, "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300000101L, "5000.00", "500.00", "4900.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "500.00").txId("TX-AC1"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC1", "05", "4100", "0.00"));
        assertThat(errorLogs(jdbc)).as("nenhum registro de erro").isEmpty();
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    /**
     * AC-2 (US-1) Dado um cartão presente na referência cruzada, com registro do cartão ativo, ligado a uma conta
     * encontrada cujo status não é ativo, com limite de crédito 2.000,00 e saldo atual 1.900,00 (crédito
     * disponível 100,00), e sem resumo de autorizações pendentes para a conta, quando chega uma solicitação de
     * 150,00, então o crédito disponível é calculado pela conta e a resposta traz código 05, motivo 4100 e valor
     * aprovado 0, e não 4300.
     */
    @ParameterizedTest(name = "AC-2 conta com status [{0}]")
    @ValueSource(strings = {"C", "N"})
    @DisplayName("AC-2 fundos insuficientes antes de conta encerrada, sem resumo")
    void test_ac2_fundos_insuficientes_antes_de_conta_encerrada_sem_resumo(String accountStatus) {
        // Dado
        String card = "9993000000000201";
        long account = 30000000201L;
        register(card, 300000201L, account, accountStatus, "1900.00", "2000.00", "400.00");
        assertThat(summary(jdbc, account)).as("sem resumo para a conta").isNull();

        // Quando
        String reply = decide(req(card, "150.00").txId("TX-AC2"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC2", "05", "4100", "0.00"));
        assertThat(errorLogs(jdbc)).as("nenhum registro de erro").isEmpty();
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    /**
     * AC-3 (US-1) Dado um número de cartão que não existe na referência cruzada, quando chega uma solicitação de
     * 9.999.999.999,99, então a resposta traz código 05, motivo 3100 e valor aprovado 0, e nunca 4100 nem outro
     * motivo da ordem de prioridade: o crédito disponível não é avaliado, e nenhum resumo é criado ou alterado e
     * nenhum detalhe é registrado.
     */
    @Test
    @DisplayName("AC-3 cartão fora da referência cruzada recusa 3100 sem avaliar crédito")
    void test_ac3_cartao_fora_da_xref_recusa_3100_sem_avaliar_credito() {
        // Dado: o cartão não está na referência cruzada; há um resumo de outra conta, que não pode mudar
        String card = "9993000000000301";
        seedSummary(jdbc, 30000000399L, 300000399L, "5000.00", "500.00", "100.00", "0.00", 1, "100.00", 0, "0.00");
        List<Map<String, Object>> summariesBefore = allSummaries();

        // Quando
        String reply = decide(req(card, "9999999999.99").txId("TX-AC3"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC3", "05", "3100", "0.00"));
        assertThat(masterData.lookupCardCalls()).as("registro do cartão não consultado").isZero();
        assertThat(masterData.getAccountCalls()).as("conta não consultada").isZero();
        assertThat(allSummaries()).as("nenhum resumo criado ou alterado").isEqualTo(summariesBefore);
        assertThat(countAllDetails()).as("nenhum detalhe").isZero();
        assertThat(errorLogs(jdbc)).as("só o aviso A001").hasSize(1);
        assertThat(errorLogsAt(jdbc, "A001")).hasSize(1);
    }

    /**
     * AC-4 (US-1) Dado um cartão presente na referência cruzada cuja conta não é encontrada, e um resumo existente
     * para essa conta com limite de crédito 1.000,00 e saldo de crédito 1.000,00 (crédito disponível 0,00), quando
     * chega uma solicitação de 500,00, então a resposta traz código 05, motivo 3100 e valor aprovado 0, e não
     * 4100, e o resumo existente permanece como estava, sem detalhe novo.
     */
    @Test
    @DisplayName("AC-4 conta não encontrada recusa 3100 e não 4100")
    void test_ac4_conta_nao_encontrada_recusa_3100_e_nao_4100() {
        // Dado: xref, registro do cartão e cliente existem; a conta não
        String card = "9993000000000401";
        long account = 30000000401L;
        masterData.addCardXref(card, 300000401L, account).addCustomer(300000401L);
        seedSummary(jdbc, account, 300000401L, "1000.00", "100.00", "1000.00", "0.00", 1, "1000.00", 0, "0.00");
        Map<String, Object> before = summary(jdbc, account);

        // Quando
        String reply = decide(req(card, "500.00").txId("TX-AC4"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC4", "05", "3100", "0.00"));
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
        assertThat(summary(jdbc, account)).as("resumo existente como estava").isEqualTo(before);
        assertThat(countAllSummaries()).isEqualTo(1);
        assertThat(countAllDetails()).as("nenhum detalhe").isZero();
        assertThat(errorLogs(jdbc)).as("só o aviso A002").hasSize(1);
        assertThat(errorLogsAt(jdbc, "A002")).hasSize(1);
    }

    /**
     * AC-5 (US-1) Dado um cartão presente na referência cruzada, com registro do cartão encontrado, com conta
     * encontrada e cliente não encontrado, e um resumo com crédito disponível 100,00, quando chega uma solicitação
     * de 500,00, então a resposta traz código 05 e motivo 4100, e não 3100: o cliente não encontrado gera só o
     * aviso A003 e não entra na escolha do motivo.
     */
    @Test
    @DisplayName("AC-5 cliente não encontrado só avisa e não muda o motivo")
    void test_ac5_cliente_nao_encontrado_so_avisa_e_nao_muda_o_motivo() {
        // Dado: nenhum cliente cadastrado
        String card = "9993000000000501";
        long account = 30000000501L;
        masterData.addCardXref(card, 300000501L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300000501L, "5000.00", "500.00", "4900.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "500.00").txId("TX-AC5"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC5", "05", "4100", "0.00"));
        List<Map<String, Object>> logs = errorLogs(jdbc);
        assertThat(logs).as("só o aviso A003").hasSize(1);
        assertThat(logs.get(0).get("location_code")).isEqualTo("A003");
        assertThat(logs.get(0).get("level")).isEqualTo("WARNING");
        assertThat(logs.get(0).get("subsystem")).isEqualTo("APP");
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    /**
     * AC-6 (US-1) Dado um cartão presente na referência cruzada, com registro do cartão ativo, ligado a uma conta
     * encontrada com um status informado que não é ativo, e um resumo com limite de crédito 5.000,00 e saldo de
     * crédito 1.200,00 (crédito disponível 3.800,00), quando chega uma solicitação de 1.000,00, então a resposta
     * traz código 05, motivo 4300 e valor aprovado 0: o valor cabe no crédito disponível, o cartão está ativo e a
     * conta é tratada como encerrada porque o seu status é diferente de ativo.
     */
    @ParameterizedTest(name = "AC-6 conta com status [{0}]")
    @ValueSource(strings = {"C", "N"})
    @DisplayName("AC-6 conta com status não ativo recusa 4300")
    void test_ac6_conta_com_status_nao_ativo_recusa_4300(String accountStatus) {
        // Dado
        String card = "9993000000000601";
        long account = 30000000601L;
        register(card, 300000601L, account, accountStatus, "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300000601L, "5000.00", "500.00", "1200.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "1000.00").txId("TX-AC6"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC6", "05", "4300", "0.00"));
        assertThat(errorLogs(jdbc)).as("nenhum registro de erro").isEmpty();
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    /**
     * AC-7 (US-1) Dado um cartão presente na referência cruzada, com registro do cartão encontrado, com conta
     * encontrada cujo crédito disponível seria 100,00, quando chega uma solicitação de 500,00 e a consulta do
     * resumo da conta falha por motivo técnico, então a resposta traz código 05, motivo 9000 e valor aprovado 0, e
     * não 4100, é gravado o erro crítico I002 "IMS GET SUMMARY FAILED" e nenhum resumo ou detalhe é criado ou
     * alterado.
     */
    @Test
    @DisplayName("AC-7 falha na consulta do resumo grava I002 e responde 9000")
    void test_ac7_falha_na_consulta_do_resumo_i002_e_9000() {
        // Dado
        String card = "9993000000000701";
        long account = 30000000701L;
        register(card, 300000701L, account, "Y", "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300000701L, "5000.00", "500.00", "4900.00", "0.00", 2, "800.00", 1, "200.00");
        Map<String, Object> before = summary(jdbc, account);

        // Quando: a tabela do resumo fica indisponível durante a solicitação (falha técnica na leitura)
        jdbc.execute("ALTER TABLE pending_authorization_summary RENAME TO pas_f003_ac7_unavailable");
        String reply;
        try {
            reply = processTolerantly(req(card, "500.00").txId("TX-AC7"));
        } finally {
            jdbc.execute("ALTER TABLE pas_f003_ac7_unavailable RENAME TO pending_authorization_summary");
        }

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC7", "05", "9000", "0.00"));
        Map<String, Object> critical = singleErrorLog("I002");
        assertThat(critical.get("level")).isEqualTo("CRITICAL");
        assertThat(critical.get("message")).isEqualTo("IMS GET SUMMARY FAILED");
        assertThat(summary(jdbc, account)).as("resumo inalterado").isEqualTo(before);
        assertThat(countAllSummaries()).isEqualTo(1);
        assertThat(countAllDetails()).as("nenhum detalhe").isZero();
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    // =================================================================== US-2

    /**
     * AC-8 (US-2) Dado o cenário de AC-1, em que o resumo existente tem contagem de aprovadas 2, valor aprovado
     * 800,00, contagem de recusadas 1, valor recusado 200,00 e saldo de crédito 4.900,00, quando a solicitação de
     * 500,00 é recusada com motivo 4100, então esse mesmo resumo é atualizado e nenhum outro resumo é criado para a
     * conta: contagem de recusadas 2 e valor recusado 700,00, com contagem de aprovadas, valor aprovado e saldo de
     * crédito sem mudança; e é registrado um detalhe sob o resumo da conta, com o ID da conta da referência
     * cruzada, código de resposta 05, motivo 4100, valor aprovado 0, status de correspondência D, limite de
     * crédito 5.000,00 e saldo de crédito 4.900,00, os usados na decisão.
     */
    @Test
    @DisplayName("AC-8 recusa 4100 atualiza o resumo e registra o detalhe")
    void test_ac8_recusa_4100_atualiza_resumo_e_registra_detalhe() {
        // Dado: o cenário de AC-1 (conta com status não ativo)
        String card = "9993000000000801";
        long account = 30000000801L;
        register(card, 300000801L, account, "C", "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300000801L, "5000.00", "500.00", "4900.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "500.00").txId("TX-AC8"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC8", "05", "4100", "0.00"));
        assertThat(countAllSummaries()).as("nenhum outro resumo criado").isEqualTo(1);
        Map<String, Object> summary = summary(jdbc, account);
        assertCount(summary, "declined_auth_count", 2);
        assertMoney(summary, "declined_auth_amount", "700.00");
        assertCount(summary, "approved_auth_count", 2);
        assertMoney(summary, "approved_auth_amount", "800.00");
        assertMoney(summary, "credit_balance", "4900.00");
        Map<String, Object> detail = singleDetail(account);
        assertThat(((Number) detail.get("account_id")).longValue()).isEqualTo(account);
        assertThat(detail.get("auth_response_code")).isEqualTo("05");
        assertThat(detail.get("auth_response_reason")).isEqualTo("4100");
        assertMoney(detail, "approved_amount", "0.00");
        assertThat(detail.get("match_status")).isEqualTo("D");
        assertMoney(detail, "credit_limit", "5000.00");
        assertMoney(detail, "credit_balance", "4900.00");
    }

    /**
     * AC-9 (US-2) Dado o cenário de AC-2, com a conta tendo limite de crédito de saque 400,00 e sem resumo, quando
     * a solicitação de 150,00 é recusada com motivo 4100, então é criado o resumo da conta, com o ID da conta e o
     * ID do cliente da referência cruzada, limite de crédito 2.000,00, limite de saque 400,00, contagem de
     * recusadas 1, valor recusado 150,00, contagem de aprovadas 0, valor aprovado 0, saldo de crédito 0 e saldo de
     * saque 0; e é registrado um detalhe sob esse resumo, com código 05, motivo 4100, valor aprovado 0, status de
     * correspondência D, limite de crédito 2.000,00 e saldo de crédito 1.900,00, os da conta usados na decisão.
     */
    @Test
    @DisplayName("AC-9 recusa 4100 cria o resumo e registra o detalhe")
    void test_ac9_recusa_4100_cria_resumo_e_registra_detalhe() {
        // Dado: o cenário de AC-2 (conta com status não ativo, sem resumo)
        String card = "9993000000000901";
        long account = 30000000901L;
        long customer = 300000901L;
        register(card, customer, account, "C", "1900.00", "2000.00", "400.00");

        // Quando
        String reply = decide(req(card, "150.00").txId("TX-AC9"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC9", "05", "4100", "0.00"));
        Map<String, Object> summary = summary(jdbc, account);
        assertThat(summary).as("resumo criado para a conta").isNotNull();
        assertThat(((Number) summary.get("customer_id")).longValue()).isEqualTo(customer);
        assertMoney(summary, "credit_limit", "2000.00");
        assertMoney(summary, "cash_limit", "400.00");
        assertCount(summary, "declined_auth_count", 1);
        assertMoney(summary, "declined_auth_amount", "150.00");
        assertCount(summary, "approved_auth_count", 0);
        assertMoney(summary, "approved_auth_amount", "0.00");
        assertMoney(summary, "credit_balance", "0.00");
        assertMoney(summary, "cash_balance", "0.00");
        Map<String, Object> detail = singleDetail(account);
        assertThat(detail.get("auth_response_code")).isEqualTo("05");
        assertThat(detail.get("auth_response_reason")).isEqualTo("4100");
        assertMoney(detail, "approved_amount", "0.00");
        assertThat(detail.get("match_status")).isEqualTo("D");
        assertMoney(detail, "credit_limit", "2000.00");
        assertMoney(detail, "credit_balance", "1900.00");
    }

    /**
     * AC-10 (US-2) Dado um cartão presente na referência cruzada, com registro do cartão ativo, ligado a uma conta
     * ativa, e um resumo com limite de crédito 5.000,00, saldo de crédito 1.200,00 (crédito disponível 3.800,00),
     * contagem de aprovadas 2, valor aprovado 800,00 e saldo de saque 50,00, quando chega uma solicitação de
     * 1.000,00 e ela é aprovada com código 00, motivo 0000 e valor aprovado 1.000,00, então o resumo passa a ter
     * contagem de aprovadas 3, valor aprovado 1.800,00, saldo de crédito 2.200,00 e saldo de saque 0, com contagem
     * e valor de recusadas sem mudança, e é registrado um detalhe sob o resumo da conta, com código 00, motivo
     * 0000, valor aprovado 1.000,00 e status de correspondência P.
     */
    @Test
    @DisplayName("AC-10 aprovação atualiza o resumo e registra o detalhe P")
    void test_ac10_aprovacao_atualiza_resumo_e_registra_detalhe_p() {
        // Dado
        String card = "9993000000001001";
        long account = 30000001001L;
        register(card, 300001001L, account, "Y", "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300001001L, "5000.00", "500.00", "1200.00", "50.00", 2, "800.00", 4, "350.00");

        // Quando
        String reply = decide(req(card, "1000.00").txId("TX-AC10"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC10", "00", "0000", "1000.00"));
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
        Map<String, Object> summary = summary(jdbc, account);
        assertCount(summary, "approved_auth_count", 3);
        assertMoney(summary, "approved_auth_amount", "1800.00");
        assertMoney(summary, "credit_balance", "2200.00");
        assertMoney(summary, "cash_balance", "0.00");
        assertCount(summary, "declined_auth_count", 4);
        assertMoney(summary, "declined_auth_amount", "350.00");
        Map<String, Object> detail = singleDetail(account);
        assertThat(detail.get("auth_response_code")).isEqualTo("00");
        assertThat(detail.get("auth_response_reason")).isEqualTo("0000");
        assertMoney(detail, "approved_amount", "1000.00");
        assertThat(detail.get("match_status")).isEqualTo("P");
    }

    // =================================================================== US-1 (cartão inativo)

    /**
     * AC-11 (US-1) Dado um cartão presente na referência cruzada cujo registro do cartão indica que ele não está
     * ativo, ligado a uma conta ativa com limite de crédito 2.000,00 e saldo atual 500,00 (crédito disponível
     * 1.500,00), e sem resumo de autorizações pendentes para a conta, quando chega uma solicitação de 1.000,00,
     * então a resposta traz código 05, motivo 4200 e valor aprovado 0: o valor cabe no crédito disponível, e o
     * cartão inativo é o primeiro motivo da ordem que se aplica.
     */
    @Test
    @DisplayName("AC-11 cartão inativo recusa 4200")
    void test_ac11_cartao_inativo_recusa_4200() {
        // Dado
        String card = "9993000000001101";
        long account = 30000001101L;
        register(card, 300001101L, account, "Y", "500.00", "2000.00", "400.00");
        masterData.markCardInactive(card);

        // Quando
        String reply = decide(req(card, "1000.00").txId("TX-AC11"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC11", "05", "4200", "0.00"));
        assertThat(errorLogs(jdbc)).as("nenhum registro de erro").isEmpty();
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    /**
     * AC-12 (US-1) Dado um cartão presente na referência cruzada cujo registro do cartão indica que ele não está
     * ativo, ligado a uma conta cujo status não é ativo, e um resumo com limite de crédito 5.000,00 e saldo de
     * crédito 1.200,00 (crédito disponível 3.800,00), quando chega uma solicitação de 1.000,00, então a resposta
     * traz código 05, motivo 4200 e valor aprovado 0, e não 4300, porque cartão inativo vem antes de conta
     * encerrada na ordem de prioridade.
     */
    @ParameterizedTest(name = "AC-12 conta com status [{0}]")
    @NullAndEmptySource
    @ValueSource(strings = {"C", "N"})
    @DisplayName("AC-12 cartão inativo antes de conta encerrada")
    void test_ac12_cartao_inativo_antes_de_conta_encerrada(String accountStatus) {
        // Dado
        String card = "9993000000001201";
        long account = 30000001201L;
        register(card, 300001201L, account, accountStatus, "0.00", "5000.00", "500.00");
        masterData.markCardInactive(card);
        seedSummary(jdbc, account, 300001201L, "5000.00", "500.00", "1200.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "1000.00").txId("TX-AC12"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC12", "05", "4200", "0.00"));
        assertThat(errorLogs(jdbc)).as("nenhum registro de erro").isEmpty();
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    /**
     * AC-13 (US-1) Dado um cartão presente na referência cruzada cujo registro do cartão indica que ele não está
     * ativo, ligado a uma conta ativa, e um resumo com limite de crédito 5.000,00 e saldo de crédito 4.900,00
     * (crédito disponível 100,00), quando chega uma solicitação de 500,00, então a resposta traz código 05, motivo
     * 4100 e valor aprovado 0, e não 4200, porque fundos insuficientes vem antes de cartão inativo na ordem de
     * prioridade.
     */
    @Test
    @DisplayName("AC-13 fundos insuficientes antes de cartão inativo")
    void test_ac13_fundos_insuficientes_antes_de_cartao_inativo() {
        // Dado
        String card = "9993000000001301";
        long account = 30000001301L;
        register(card, 300001301L, account, "Y", "0.00", "5000.00", "500.00");
        masterData.markCardInactive(card);
        seedSummary(jdbc, account, 300001301L, "5000.00", "500.00", "4900.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "500.00").txId("TX-AC13"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC13", "05", "4100", "0.00"));
        assertThat(errorLogs(jdbc)).as("nenhum registro de erro").isEmpty();
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    /**
     * AC-14 (US-1) Dado um cartão presente na referência cruzada, com registro do cartão ativo, ligado a uma conta
     * ativa, um resumo com limite de crédito 5.000,00 e saldo de crédito 1.200,00 (crédito disponível 3.800,00) e
     * um Registro de fraude existente para esse número de cartão, quando chega uma solicitação de 1.000,00, então a
     * resposta traz código 00, motivo 0000 e valor aprovado 1.000,00: fraude de cartão e fraude de comerciante não
     * são avaliadas, e nenhuma resposta nem detalhe desta funcionalidade traz os motivos 5100 ou 5200.
     *
     * <p>O sistema não tem Registro de fraude (D-9 do plano): o teste verifica o resultado observável, a aprovação
     * sem 5100 nem 5200 em nenhuma resposta e em nenhum detalhe.
     */
    @Test
    @DisplayName("AC-14 fraude não avaliada aprova sem 5100 nem 5200")
    void test_ac14_fraude_nao_avaliada_aprova_sem_5100_nem_5200() {
        // Dado
        String card = "9993000000001401";
        long account = 30000001401L;
        register(card, 300001401L, account, "Y", "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300001401L, "5000.00", "500.00", "1200.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "1000.00").txId("TX-AC14"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC14", "00", "0000", "1000.00"));
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
        for (FakeAuthorizationReplySender.SentReply sent : replySender.sent()) {
            assertThat(sent.body().split(",", -1)[4]).isNotIn("5100", "5200");
        }
        assertThat(allDetails(jdbc, account)).isNotEmpty()
                .allSatisfy(detail -> assertThat(detail.get("auth_response_reason")).isNotIn("5100", "5200"));
    }

    /**
     * AC-15 (US-1) Dado um cartão presente na referência cruzada, quando chega uma solicitação de 1.000,00 e a
     * consulta do registro do cartão na Account &amp; Card Master Data falha por motivo técnico, então a resposta
     * traz código 05, motivo 9000 e valor aprovado 0, e não 0000 nem 4200, é gravado no Registro de erro o erro
     * crítico C004 "FAILED TO READ CARD FILE", com o número do cartão como chave do evento, e nenhum resumo ou
     * detalhe é criado ou alterado.
     */
    @Test
    @DisplayName("AC-15 falha na consulta do registro do cartão grava C004 e responde 9000")
    void test_ac15_falha_na_consulta_do_registro_do_cartao_c004_e_9000() {
        // Dado
        String card = "9993000000001501";
        long account = 30000001501L;
        register(card, 300001501L, account, "Y", "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300001501L, "5000.00", "500.00", "1200.00", "0.00", 2, "800.00", 1, "200.00");
        Map<String, Object> before = summary(jdbc, account);
        masterData.failLookupCard();

        // Quando
        String reply = processTolerantly(req(card, "1000.00").txId("TX-AC15"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC15", "05", "9000", "0.00"));
        Map<String, Object> critical = singleErrorLog("C004");
        assertThat(critical.get("level")).isEqualTo("CRITICAL");
        assertThat(critical.get("subsystem")).isEqualTo("CICS");
        assertThat(critical.get("message")).isEqualTo("FAILED TO READ CARD FILE");
        assertThat(critical.get("event_key")).as("número do cartão como chave do evento").isEqualTo(card);
        assertThat(errorLogs(jdbc)).as("só o erro C004").hasSize(1);
        assertThat(masterData.getAccountCalls()).as("a conta não é consultada").isZero();
        assertThat(summary(jdbc, account)).as("resumo inalterado").isEqualTo(before);
        assertThat(countAllSummaries()).isEqualTo(1);
        assertThat(countAllDetails()).as("nenhum detalhe").isZero();
    }

    // =================================================================== US-2 (4300 e 4200)

    /**
     * AC-16 (US-2) Dado o cenário de AC-6, em que o resumo existente tem contagem de aprovadas 2, valor aprovado
     * 800,00, contagem de recusadas 1, valor recusado 200,00 e saldo de crédito 1.200,00, quando a solicitação de
     * 1.000,00 é recusada com motivo 4300, então esse mesmo resumo é atualizado: contagem de recusadas 2 e valor
     * recusado 1.200,00, com contagem de aprovadas, valor aprovado e saldo de crédito sem mudança; e é registrado
     * um detalhe sob o resumo da conta, com o ID da conta da referência cruzada, código de resposta 05, motivo
     * 4300, valor aprovado 0, status de correspondência D, limite de crédito 5.000,00 e saldo de crédito 1.200,00.
     */
    @Test
    @DisplayName("AC-16 recusa 4300 atualiza o resumo e registra o detalhe")
    void test_ac16_recusa_4300_atualiza_resumo_e_registra_detalhe() {
        // Dado: o cenário de AC-6
        String card = "9993000000001601";
        long account = 30000001601L;
        register(card, 300001601L, account, "C", "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300001601L, "5000.00", "500.00", "1200.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "1000.00").txId("TX-AC16"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC16", "05", "4300", "0.00"));
        assertThat(countAllSummaries()).as("nenhum outro resumo criado").isEqualTo(1);
        Map<String, Object> summary = summary(jdbc, account);
        assertCount(summary, "declined_auth_count", 2);
        assertMoney(summary, "declined_auth_amount", "1200.00");
        assertCount(summary, "approved_auth_count", 2);
        assertMoney(summary, "approved_auth_amount", "800.00");
        assertMoney(summary, "credit_balance", "1200.00");
        Map<String, Object> detail = singleDetail(account);
        assertThat(((Number) detail.get("account_id")).longValue()).isEqualTo(account);
        assertThat(detail.get("auth_response_code")).isEqualTo("05");
        assertThat(detail.get("auth_response_reason")).isEqualTo("4300");
        assertMoney(detail, "approved_amount", "0.00");
        assertThat(detail.get("match_status")).isEqualTo("D");
        assertMoney(detail, "credit_limit", "5000.00");
        assertMoney(detail, "credit_balance", "1200.00");
    }

    /**
     * AC-17 (US-2) Dado o cenário de AC-11, com a conta tendo limite de crédito de saque 400,00 e sem resumo,
     * quando a solicitação de 1.000,00 é recusada com motivo 4200, então é criado o resumo da conta, com o ID da
     * conta e o ID do cliente da referência cruzada, limite de crédito 2.000,00, limite de saque 400,00, contagem
     * de recusadas 1, valor recusado 1.000,00, contagem de aprovadas 0, valor aprovado 0, saldo de crédito 0 e
     * saldo de saque 0; e é registrado um detalhe sob esse resumo, com código 05, motivo 4200, valor aprovado 0,
     * status de correspondência D, limite de crédito 2.000,00 e saldo de crédito 500,00, os da conta usados na
     * decisão.
     */
    @Test
    @DisplayName("AC-17 recusa 4200 cria o resumo e registra o detalhe")
    void test_ac17_recusa_4200_cria_resumo_e_registra_detalhe() {
        // Dado: o cenário de AC-11
        String card = "9993000000001701";
        long account = 30000001701L;
        long customer = 300001701L;
        register(card, customer, account, "Y", "500.00", "2000.00", "400.00");
        masterData.markCardInactive(card);

        // Quando
        String reply = decide(req(card, "1000.00").txId("TX-AC17"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC17", "05", "4200", "0.00"));
        Map<String, Object> summary = summary(jdbc, account);
        assertThat(summary).as("resumo criado para a conta").isNotNull();
        assertThat(((Number) summary.get("customer_id")).longValue()).isEqualTo(customer);
        assertMoney(summary, "credit_limit", "2000.00");
        assertMoney(summary, "cash_limit", "400.00");
        assertCount(summary, "declined_auth_count", 1);
        assertMoney(summary, "declined_auth_amount", "1000.00");
        assertCount(summary, "approved_auth_count", 0);
        assertMoney(summary, "approved_auth_amount", "0.00");
        assertMoney(summary, "credit_balance", "0.00");
        assertMoney(summary, "cash_balance", "0.00");
        Map<String, Object> detail = singleDetail(account);
        assertThat(detail.get("auth_response_code")).isEqualTo("05");
        assertThat(detail.get("auth_response_reason")).isEqualTo("4200");
        assertMoney(detail, "approved_amount", "0.00");
        assertThat(detail.get("match_status")).isEqualTo("D");
        assertMoney(detail, "credit_limit", "2000.00");
        assertMoney(detail, "credit_balance", "500.00");
    }

    // =================================================================== US-1 (registro do cartão ausente, sem status)

    /**
     * AC-18 (US-1) Dado um cartão presente na referência cruzada cujo registro do cartão não é encontrado na
     * Account &amp; Card Master Data, e um resumo existente para a conta da referência cruzada com limite de
     * crédito 1.000,00 e saldo de crédito 1.000,00 (crédito disponível 0,00), quando chega uma solicitação de
     * 500,00 para esse cartão, então a resposta traz código 05, motivo 3100 e valor aprovado 0, e não 4100 nem
     * 4200: o cartão não é reconhecido e o crédito disponível não é avaliado; é gravado no Registro de erro o aviso
     * A005 "CARD NOT FOUND IN MASTER", com o número do cartão como chave do evento; e o resumo existente permanece
     * como estava, sem detalhe novo.
     */
    @Test
    @DisplayName("AC-18 registro do cartão não encontrado grava A005 e recusa 3100")
    void test_ac18_registro_do_cartao_nao_encontrado_a005_e_3100() {
        // Dado: o cartão está na referência cruzada, mas o seu registro não existe
        String card = "9993000000001801";
        long account = 30000001801L;
        register(card, 300001801L, account, "Y", "0.00", "1000.00", "100.00");
        masterData.removeCard(card);
        seedSummary(jdbc, account, 300001801L, "1000.00", "100.00", "1000.00", "0.00", 1, "1000.00", 0, "0.00");
        Map<String, Object> before = summary(jdbc, account);

        // Quando
        String reply = decide(req(card, "500.00").txId("TX-AC18"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC18", "05", "3100", "0.00"));
        Map<String, Object> warning = singleErrorLog("A005");
        assertThat(warning.get("level")).isEqualTo("WARNING");
        assertThat(warning.get("subsystem")).isEqualTo("APP");
        assertThat(warning.get("message")).isEqualTo("CARD NOT FOUND IN MASTER");
        assertThat(warning.get("event_key")).as("número do cartão como chave do evento").isEqualTo(card);
        assertThat(errorLogs(jdbc)).as("só o aviso A005").hasSize(1);
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
        assertThat(masterData.getAccountCalls()).as("a conta não é consultada").isZero();
        assertThat(summary(jdbc, account)).as("resumo existente como estava").isEqualTo(before);
        assertThat(countAllSummaries()).isEqualTo(1);
        assertThat(countAllDetails()).as("nenhum detalhe").isZero();
    }

    /**
     * AC-19 (US-1) Dado um cartão presente na referência cruzada, com registro do cartão ativo, ligado a uma conta
     * encontrada sem status informado, e um resumo com limite de crédito 5.000,00 e saldo de crédito 1.200,00
     * (crédito disponível 3.800,00), quando chega uma solicitação de 1.000,00, então a resposta traz código 05,
     * motivo 4300 e valor aprovado 0, e não 0000: a falta de status é diferente de ativo e a conta é tratada como
     * encerrada.
     */
    @ParameterizedTest(name = "AC-19 conta com status [{0}]")
    @NullAndEmptySource
    @DisplayName("AC-19 conta sem status recusa 4300")
    void test_ac19_conta_sem_status_recusa_4300(String accountStatus) {
        // Dado
        String card = "9993000000001901";
        long account = 30000001901L;
        register(card, 300001901L, account, accountStatus, "0.00", "5000.00", "500.00");
        seedSummary(jdbc, account, 300001901L, "5000.00", "500.00", "1200.00", "0.00", 2, "800.00", 1, "200.00");

        // Quando
        String reply = decide(req(card, "1000.00").txId("TX-AC19"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC19", "05", "4300", "0.00"));
        assertThat(errorLogs(jdbc)).as("nenhum registro de erro").isEmpty();
        assertThat(masterData.lookupCardCalls()).as("registro do cartão consultado uma vez").isEqualTo(1);
    }

    // ============================================================== apoio

    /** Cartão na referência cruzada (com registro do cartão ativo), conta com o status dado e cliente. */
    private void register(String card, long customer, long account, String accountStatus, String currentBalance,
            String creditLimit, String cashLimit) {
        masterData.addCardXref(card, customer, account)
                .addAccount(account, accountStatus, currentBalance, creditLimit, cashLimit).addCustomer(customer);
    }

    private static Req req(String card, String amount) {
        return AuthorizationAcceptanceTest.req(card, amount);
    }

    /** O corpo esperado da resposta (EVT-2): seis campos, com o código de autorização igual à hora enviada. */
    private static String reply(String card, String txId, String responseCode, String reason, String approved) {
        return AuthorizationAcceptanceTest.reply(card, txId, TIME, responseCode, reason, approved);
    }

    /** Processa a solicitação e devolve o corpo da única resposta enviada por ela. */
    private String decide(Req request) {
        int before = replySender.sent().size();
        processingService.process(message(request.body()));
        List<FakeAuthorizationReplySender.SentReply> sent = replySender.sent();
        assertThat(sent).as("uma resposta enviada para a solicitação").hasSize(before + 1);
        pauseForDistinctTimestamp();
        return sent.get(sent.size() - 1).body();
    }

    /**
     * Processa uma solicitação em cenário de falha técnica: uma exceção propagada não é o que se verifica; devolve
     * o corpo da resposta enviada, ou {@code null} se nenhuma foi enviada.
     */
    private String processTolerantly(Req request) {
        int before = replySender.sent().size();
        try {
            processingService.process(message(request.body()));
        } catch (RuntimeException ignored) {
            // o resultado verificado é a resposta, o registro de erro e o banco
        }
        List<FakeAuthorizationReplySender.SentReply> sent = replySender.sent();
        assertThat(sent.size()).as("no máximo uma resposta por solicitação").isLessThanOrEqualTo(before + 1);
        return sent.size() == before ? null : sent.get(sent.size() - 1).body();
    }

    private List<Map<String, Object>> allSummaries() {
        return jdbc.queryForList("SELECT * FROM pending_authorization_summary ORDER BY account_id");
    }

    private int countAllSummaries() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM pending_authorization_summary", Integer.class);
    }

    private int countAllDetails() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM pending_authorization_detail", Integer.class);
    }

    private Map<String, Object> singleDetail(long account) {
        List<Map<String, Object>> rows = allDetails(jdbc, account);
        assertThat(rows).as("um detalhe para a conta " + account).hasSize(1);
        return rows.get(0);
    }

    private Map<String, Object> singleErrorLog(String location) {
        List<Map<String, Object>> rows = errorLogsAt(jdbc, location);
        assertThat(rows).as("um registro de erro " + location + " (todos: " + errorLogs(jdbc) + ")").hasSize(1);
        return rows.get(0);
    }
}
