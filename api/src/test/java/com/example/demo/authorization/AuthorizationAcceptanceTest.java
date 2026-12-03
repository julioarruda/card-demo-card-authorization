// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.authorization.support.FakeAuthorizationReplySender;
import com.example.demo.authorization.support.FakeAuthorizationRequestQueue;
import com.example.demo.authorization.support.FakeMasterDataClient;
import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.service.AuthorizationProcessingService;
import jakarta.jms.ConnectionFactory;
import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mockito;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 001-autorizar-ou-recusar-cartao-em-tempo-real (AC-1 a AC-4, AC-7 a AC-35).
 *
 * <p>Cada teste entrega uma solicitação de autorização (EVT-1: texto de 18 posições separadas por vírgula, com
 * reply-to e identificador de correlação) ao {@link AuthorizationProcessingService}, a unidade de trabalho de
 * uma solicitação, e observa só o que é visível de fora: a resposta entregue à porta
 * {@code AuthorizationReplySender} (EVT-2), as tabelas {@code pending_authorization_summary},
 * {@code pending_authorization_detail} e {@code error_log} de {@code contracts.yaml} (lidas e semeadas por JDBC)
 * e as chamadas à porta {@code MasterDataClient}. As três portas são trocadas por substitutos em memória
 * ({@code @Primary}); o banco é H2, criado pelas migrações Flyway. Só números de cartão fictícios (prefixo 999).
 *
 * <p>Contrato usado com as classes de produção (tarefas T-02 a T-11):
 * {@code AuthorizationProcessingService.process(InboundAuthorizationMessageDto)};
 * {@code InboundAuthorizationMessageDto} com {@code body}, {@code replyTo} e {@code correlationId} (construtor
 * sem argumentos e setters); propriedade {@code authorization.lock-wait-ms} (padrão 10 000 em
 * {@code application.properties}); nível do registro de erro {@code WARNING}/{@code CRITICAL}; subsistemas
 * {@code APP}, {@code CICS}, {@code IMS} e {@code MQ} (plano, "Data model").
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(AuthorizationAcceptanceTest.FakePortsConfiguration.class)
class AuthorizationAcceptanceTest {

    /** Substitutos em memória das portas e a única {@link ConnectionFactory} do contexto (um mock). */
    @TestConfiguration(proxyBeanMethods = false)
    public static class FakePortsConfiguration {

        @Bean
        @Primary
        FakeMasterDataClient fakeMasterDataClient() {
            return new FakeMasterDataClient();
        }

        @Bean
        @Primary
        FakeAuthorizationRequestQueue fakeAuthorizationRequestQueue() {
            return new FakeAuthorizationRequestQueue();
        }

        @Bean
        @Primary
        FakeAuthorizationReplySender fakeAuthorizationReplySender() {
            return new FakeAuthorizationReplySender();
        }

        @Bean
        ConnectionFactory connectionFactory() {
            return Mockito.mock(ConnectionFactory.class);
        }
    }

    static final String REPLY_TO = "AUTH.REPLY.TEST";
    static final String TIME = "143015";
    static final String DATE = "261203";

    private static final AtomicInteger CORRELATION = new AtomicInteger();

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

    @Autowired
    DataSource dataSource;

    @BeforeEach
    void cleanState() {
        cleanDatabase(jdbc);
        masterData.reset();
        replySender.reset();
        requestQueue.reset();
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado um cartão de 16 dígitos presente na referência cruzada e ligado a uma conta existente,
     * cujo resumo de autorizações pendentes tem limite de crédito 5.000,00 e saldo de crédito 1.200,00 (crédito
     * disponível 3.800,00), quando chega uma solicitação de 3.000,00 para esse cartão, então a resposta traz
     * código de resposta 00, motivo 0000 e valor aprovado 3.000,00.
     */
    @Test
    @DisplayName("AC-1 aprova com resumo e crédito disponível")
    void test_ac1_aprova_com_resumo_e_credito_disponivel() {
        // Dado
        String card = "9990000000000101";
        long account = 10000000101L;
        masterData.addCardXref(card, 100000101L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100000101L);
        seedSummary(account, 100000101L, "5000.00", "500.00", "1200.00", "0.00", 1, "1200.00", 0, "0.00");

        // Quando
        String reply = decide(req(card, "3000.00").txId("TX-AC1"));

        // Então
        assertThat(reply).isEqualTo(reply(card, "TX-AC1", TIME, "00", "0000", "3000.00"));
    }

    /**
     * AC-2 (US-1) Dado um cartão presente na referência cruzada, ligado a uma conta com limite de crédito 2.000,00
     * e saldo atual 500,00 (crédito disponível 1.500,00) e sem resumo de autorizações pendentes, quando chega uma
     * solicitação de 1.000,00, então a resposta traz código 00, motivo 0000 e valor aprovado 1.000,00.
     */
    @Test
    @DisplayName("AC-2 aprova sem resumo pelo saldo da conta")
    void test_ac2_aprova_sem_resumo_pelo_saldo_da_conta() {
        String card = "9990000000000201";
        long account = 10000000201L;
        masterData.addCardXref(card, 100000201L, account).addAccount(account, "Y", "500.00", "2000.00", "400.00")
                .addCustomer(100000201L);

        String reply = decide(req(card, "1000.00").txId("TX-AC2"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC2", TIME, "00", "0000", "1000.00"));
    }

    /**
     * AC-3 (US-1) Dado um crédito disponível de 1.500,00, quando chega uma solicitação de exatamente 1.500,00,
     * então a autorização é aprovada pelo valor total (só há recusa quando o valor excede o disponível).
     */
    @Test
    @DisplayName("AC-3 aprova valor igual ao crédito disponível")
    void test_ac3_aprova_valor_igual_ao_credito_disponivel() {
        String card = "9990000000000301";
        long account = 10000000301L;
        masterData.addCardXref(card, 100000301L, account).addAccount(account, "Y", "500.00", "2000.00", "400.00")
                .addCustomer(100000301L);

        String reply = decide(req(card, "1500.00").txId("TX-AC3"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC3", TIME, "00", "0000", "1500.00"));
    }

    /**
     * AC-4 (US-1) Dado que uma solicitação foi decidida (aprovada ou recusada), quando a resposta é montada,
     * então ela contém, nesta ordem e separados por vírgula: o número do cartão da solicitação, o ID da transação
     * da solicitação, o código de autorização (igual à hora informada na solicitação), o código de resposta, o
     * código do motivo e o valor aprovado; o valor aprovado segue o formato do contrato do legado, com 10 posições
     * inteiras (zeros à esquerda suprimidos, a última posição inteira sempre exibida), ponto como separador
     * decimal e 2 casas decimais: o valor zero sai como "0.00" e o valor 3.000,00 sai como "3000.00".
     */
    @Test
    @DisplayName("AC-4 resposta com seis campos e formato do valor aprovado")
    void test_ac4_resposta_seis_campos_e_formato_do_valor() {
        String card = "9990000000000401";
        long account = 10000000401L;
        masterData.addCardXref(card, 100000401L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100000401L);

        // Quando: uma aprovada de 3.000 (sem casas decimais na solicitação) e uma recusada
        String approved = decide(req(card, "3000").time("091530123").txId("TX-AC4-A"));
        pauseForDistinctTimestamp();
        String declined = decide(req(card, "9000.00").time("235959").txId("TX-AC4-B"));

        // Então: seis campos, na ordem do contrato, e o valor no formato do legado
        assertThat(approved.split(",", -1)).containsExactly(card, "TX-AC4-A", "091530123", "00", "0000", "3000.00");
        assertThat(declined.split(",", -1)).containsExactly(card, "TX-AC4-B", "235959", "05", "4100", "0.00");
    }

    /**
     * AC-7 (US-1) Dado um crédito disponível de 100,00, quando chega uma solicitação de 500,00 cujo tipo ou
     * código de processamento indica crédito ou estorno, então ela é tratada como débito e comparada ao crédito
     * disponível como qualquer outra (recusada, motivo 4100).
     */
    @Test
    @DisplayName("AC-7 crédito ou estorno tratado como débito")
    void test_ac7_credito_ou_estorno_tratado_como_debito() {
        // Dado: dois cartões em contas distintas, cada uma com crédito disponível de 100,00 e sem resumo; assim a
        // recusa do estorno (que cria um resumo zerado, BR-10/AC-15) não interfere na decisão do crédito
        String refundCard = "9990000000000701";
        long refundAccount = 10000000701L;
        masterData.addCardXref(refundCard, 100000701L, refundAccount)
                .addAccount(refundAccount, "Y", "900.00", "1000.00", "100.00").addCustomer(100000701L);
        String creditCard = "9990000000000702";
        long creditAccount = 10000000702L;
        masterData.addCardXref(creditCard, 100000702L, creditAccount)
                .addAccount(creditAccount, "Y", "900.00", "1000.00", "100.00").addCustomer(100000702L);

        // Quando: código de processamento de estorno (20xxxx) e tipo de autorização de crédito
        String refund = decide(req(refundCard, "500.00").processingCode("200000").txId("TX-AC7-A"));
        pauseForDistinctTimestamp();
        String credit = decide(req(creditCard, "500.00").authType("C").txId("TX-AC7-B"));

        // Então: ambas tratadas como débito e recusadas por falta de crédito
        assertThat(refund).isEqualTo(reply(refundCard, "TX-AC7-A", TIME, "05", "4100", "0.00"));
        assertThat(credit).isEqualTo(reply(creditCard, "TX-AC7-B", TIME, "05", "4100", "0.00"));
    }

    // =================================================================== US-2

    /**
     * AC-8 (US-2) Dado um número de cartão que não existe na referência cruzada, quando chega uma solicitação
     * para esse cartão, então a resposta traz código de resposta 05, motivo 3100 e valor aprovado 0.
     */
    @Test
    @DisplayName("AC-8 cartão fora da referência cruzada recusa 3100")
    void test_ac8_cartao_fora_da_xref_recusa_3100() {
        String card = "9990000000000801";

        String reply = decide(req(card, "10.00").txId("TX-AC8"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC8", TIME, "05", "3100", "0.00"));
    }

    /**
     * AC-9 (US-2) Dado um cartão presente na referência cruzada cuja conta não é encontrada no cadastro de
     * contas, exista ou não resumo de autorizações pendentes para essa conta, quando chega uma solicitação para
     * esse cartão, então a resposta traz código 05, motivo 3100 e valor aprovado 0.
     */
    @Test
    @DisplayName("AC-9 conta não encontrada recusa 3100, com e sem resumo")
    void test_ac9_conta_nao_encontrada_recusa_3100_com_e_sem_resumo() {
        String cardWithSummary = "9990000000000901";
        String cardWithoutSummary = "9990000000000902";
        masterData.addCardXref(cardWithSummary, 100000901L, 10000000901L).addCustomer(100000901L);
        masterData.addCardXref(cardWithoutSummary, 100000902L, 10000000902L).addCustomer(100000902L);
        seedSummary(10000000901L, 100000901L, "5000.00", "500.00", "0.00", "0.00", 0, "0.00", 0, "0.00");

        String withSummary = decide(req(cardWithSummary, "10.00").txId("TX-AC9-A"));
        String withoutSummary = decide(req(cardWithoutSummary, "10.00").txId("TX-AC9-B"));

        assertThat(withSummary).isEqualTo(reply(cardWithSummary, "TX-AC9-A", TIME, "05", "3100", "0.00"));
        assertThat(withoutSummary).isEqualTo(reply(cardWithoutSummary, "TX-AC9-B", TIME, "05", "3100", "0.00"));
    }

    /**
     * AC-10 (US-2) Dado um resumo com limite de crédito 5.000,00 e saldo de crédito 4.900,00 (crédito disponível
     * 100,00), quando chega uma solicitação de 100,01, então a resposta traz código 05, motivo 4100 e valor
     * aprovado 0.
     */
    @Test
    @DisplayName("AC-10 recusa 4100 quando excede o crédito do resumo")
    void test_ac10_recusa_4100_quando_excede_resumo() {
        String card = "9990000000001001";
        long account = 10000001001L;
        masterData.addCardXref(card, 100001001L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100001001L);
        seedSummary(account, 100001001L, "5000.00", "500.00", "4900.00", "0.00", 5, "4900.00", 0, "0.00");

        String reply = decide(req(card, "100.01").txId("TX-AC10"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC10", TIME, "05", "4100", "0.00"));
    }

    /**
     * AC-11 (US-2) Dado que existe uma conta com limite de crédito 2.000,00 e saldo atual 1.900,00, sem resumo de
     * autorizações pendentes, quando chega uma solicitação de 150,00, então a resposta traz código 05, motivo
     * 4100 e valor aprovado 0.
     */
    @Test
    @DisplayName("AC-11 recusa 4100 sem resumo")
    void test_ac11_recusa_4100_sem_resumo() {
        String card = "9990000000001101";
        long account = 10000001101L;
        masterData.addCardXref(card, 100001101L, account).addAccount(account, "Y", "1900.00", "2000.00", "400.00")
                .addCustomer(100001101L);

        String reply = decide(req(card, "150.00").txId("TX-AC11"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC11", TIME, "05", "4100", "0.00"));
    }

    /**
     * AC-12 (US-2) Dado um resumo com limite de crédito 5.000,00 e saldo de crédito 4.900,00, e a conta
     * correspondente com limite de crédito 5.000,00 e saldo atual 0,00, quando chega uma solicitação de 500,00,
     * então o crédito disponível considerado é o do resumo (100,00) e a autorização é recusada com motivo 4100.
     */
    @Test
    @DisplayName("AC-12 crédito disponível vem do resumo")
    void test_ac12_credito_disponivel_vem_do_resumo() {
        String card = "9990000000001201";
        long account = 10000001201L;
        masterData.addCardXref(card, 100001201L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100001201L);
        seedSummary(account, 100001201L, "5000.00", "500.00", "4900.00", "0.00", 3, "4900.00", 0, "0.00");

        String reply = decide(req(card, "500.00").txId("TX-AC12"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC12", TIME, "05", "4100", "0.00"));
        Map<String, Object> detail = singleDetail(account);
        assertMoney(detail, "credit_limit", "5000.00");
        assertMoney(detail, "credit_balance", "4900.00");
    }

    /**
     * AC-13 (US-2) Dado que existe uma conta cujo status não é ativo e com crédito disponível suficiente, quando
     * chega uma solicitação, então ela é aprovada; nenhuma resposta desta funcionalidade traz os motivos 4200,
     * 4300, 5100 ou 5200.
     */
    @Test
    @DisplayName("AC-13 status da conta não entra na decisão")
    void test_ac13_status_da_conta_nao_entra_na_decisao() {
        String inactiveCard = "9990000000001301";
        String closedCard = "9990000000001302";
        masterData.addCardXref(inactiveCard, 100001301L, 10000001301L)
                .addAccount(10000001301L, "N", "0.00", "2000.00", "400.00").addCustomer(100001301L);
        masterData.addCardXref(closedCard, 100001302L, 10000001302L)
                .addAccount(10000001302L, "C", "0.00", "2000.00", "400.00").addCustomer(100001302L);

        String inactive = decide(req(inactiveCard, "100.00").txId("TX-AC13-A"));
        String closed = decide(req(closedCard, "100.00").txId("TX-AC13-B"));

        assertThat(inactive).isEqualTo(reply(inactiveCard, "TX-AC13-A", TIME, "00", "0000", "100.00"));
        assertThat(closed).isEqualTo(reply(closedCard, "TX-AC13-B", TIME, "00", "0000", "100.00"));
        for (FakeAuthorizationReplySender.SentReply sent : replySender.sent()) {
            assertThat(sent.body().split(",", -1)[4]).isNotIn("4200", "4300", "5100", "5200");
        }
    }

    // =================================================================== US-3

    /**
     * AC-14 (US-3) Dado um resumo existente com contagem de aprovadas 2, valor aprovado 800,00, saldo de crédito
     * 1.200,00 e saldo de saque 50,00, quando uma solicitação de 300,00 é aprovada para a conta, então o resumo
     * passa a ter contagem de aprovadas 3, valor aprovado 1.100,00, saldo de crédito 1.500,00 e saldo de saque 0,
     * e a contagem e o valor de recusadas não mudam.
     */
    @Test
    @DisplayName("AC-14 aprovação atualiza o resumo existente")
    void test_ac14_aprovacao_atualiza_resumo_existente() {
        String card = "9990000000001401";
        long account = 10000001401L;
        masterData.addCardXref(card, 100001401L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100001401L);
        seedSummary(account, 100001401L, "5000.00", "500.00", "1200.00", "50.00", 2, "800.00", 4, "350.00");

        String reply = decide(req(card, "300.00").txId("TX-AC14"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC14", TIME, "00", "0000", "300.00"));
        Map<String, Object> summary = summary(account);
        assertCount(summary, "approved_auth_count", 3);
        assertMoney(summary, "approved_auth_amount", "1100.00");
        assertMoney(summary, "credit_balance", "1500.00");
        assertMoney(summary, "cash_balance", "0.00");
        assertCount(summary, "declined_auth_count", 4);
        assertMoney(summary, "declined_auth_amount", "350.00");
    }

    /**
     * AC-15 (US-3) Dado que existe uma conta com limite de crédito 2.000,00 e limite de crédito de saque 400,00,
     * sem resumo, quando uma solicitação de 1.000,00 é aprovada, então é criado um resumo com o ID da conta e o ID
     * do cliente da referência cruzada, limite de crédito 2.000,00, limite de saque 400,00, contagem de aprovadas
     * 1, valor aprovado 1.000,00, saldo de crédito 1.000,00, saldo de saque 0 e contagem e valor de recusadas
     * zerados.
     */
    @Test
    @DisplayName("AC-15 aprovação cria o resumo")
    void test_ac15_aprovacao_cria_resumo() {
        String card = "9990000000001501";
        long account = 10000001501L;
        long customer = 100001501L;
        masterData.addCardXref(card, customer, account).addAccount(account, "Y", "500.00", "2000.00", "400.00")
                .addCustomer(customer);
        assertThat(summary(account)).isNull();

        String reply = decide(req(card, "1000.00").txId("TX-AC15"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC15", TIME, "00", "0000", "1000.00"));
        Map<String, Object> summary = summary(account);
        assertThat(summary).as("resumo criado para a conta").isNotNull();
        assertThat(((Number) summary.get("customer_id")).longValue()).isEqualTo(customer);
        assertMoney(summary, "credit_limit", "2000.00");
        assertMoney(summary, "cash_limit", "400.00");
        assertCount(summary, "approved_auth_count", 1);
        assertMoney(summary, "approved_auth_amount", "1000.00");
        assertMoney(summary, "credit_balance", "1000.00");
        assertMoney(summary, "cash_balance", "0.00");
        assertCount(summary, "declined_auth_count", 0);
        assertMoney(summary, "declined_auth_amount", "0.00");
    }

    /**
     * AC-16 (US-3) Dado um resumo existente com contagem de recusadas 1, valor recusado 200,00 e saldo de crédito
     * 4.900,00, quando uma solicitação de 500,00 é recusada por fundos insuficientes, então o resumo passa a ter
     * contagem de recusadas 2 e valor recusado 700,00, e o saldo de crédito, a contagem de aprovadas e o valor
     * aprovado não mudam.
     */
    @Test
    @DisplayName("AC-16 recusa soma aos totais de recusadas")
    void test_ac16_recusa_soma_totais_de_recusadas() {
        String card = "9990000000001601";
        long account = 10000001601L;
        masterData.addCardXref(card, 100001601L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100001601L);
        seedSummary(account, 100001601L, "5000.00", "500.00", "4900.00", "0.00", 7, "4900.00", 1, "200.00");

        String reply = decide(req(card, "500.00").txId("TX-AC16"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC16", TIME, "05", "4100", "0.00"));
        Map<String, Object> summary = summary(account);
        assertCount(summary, "declined_auth_count", 2);
        assertMoney(summary, "declined_auth_amount", "700.00");
        assertMoney(summary, "credit_balance", "4900.00");
        assertCount(summary, "approved_auth_count", 7);
        assertMoney(summary, "approved_auth_amount", "4900.00");
    }

    /**
     * AC-17 (US-3) Dada uma solicitação válida decidida para um cartão presente na referência cruzada e com conta
     * existente, quando o registro é feito, então existe um novo detalhe de autorização pendente sob o resumo da
     * mesma conta, com os dados da solicitação, o código de resposta, o motivo e o valor aprovado, a data e a hora
     * originais informadas na solicitação, a data e a hora em que o sistema decidiu, e status de correspondência
     * P se aprovada ou D se recusada; o limite de crédito e o saldo de crédito do detalhe são os usados na
     * decisão, antes da atualização do resumo (os do resumo, se ele existia; o limite de crédito e o saldo atual
     * da conta, se não existia): no caso de AC-14, o detalhe traz saldo de crédito 1.200,00, e não 1.500,00; o
     * detalhe não recebe o status de registro A/R/H/C.
     */
    @Test
    @DisplayName("AC-17 detalhe com os dados da decisão")
    void test_ac17_detalhe_com_dados_da_decisao() {
        // Dado: o caso de AC-14 (com resumo) e uma conta sem resumo que será recusada
        String card = "9990000000001701";
        long account = 10000001701L;
        masterData.addCardXref(card, 100001701L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100001701L);
        seedSummary(account, 100001701L, "5000.00", "500.00", "1200.00", "50.00", 2, "800.00", 0, "0.00");
        String declinedCard = "9990000000001702";
        long declinedAccount = 10000001702L;
        masterData.addCardXref(declinedCard, 100001702L, declinedAccount)
                .addAccount(declinedAccount, "Y", "1900.00", "2000.00", "400.00").addCustomer(100001702L);

        // Quando
        LocalDate dayBefore = LocalDate.now();
        LocalTime timeBefore = LocalTime.now();
        decide(req(card, "300.00").date("261130").time("101112").authType("01").cardExpiry("2812")
                .messageType("0100").messageSource("POS").processingCode("000000").mcc("5411").country("076")
                .posEntryMode("051").merchantId("MRC000017").merchantName("LOJA FICTICIA 17")
                .merchantCity("SAO PAULO").merchantState("SP").merchantZip("01001000").txId("TX-AC17-A"));
        decide(req(declinedCard, "150.00").date("261201").time("202122").txId("TX-AC17-B"));
        LocalTime timeAfter = LocalTime.now();
        LocalDate dayAfter = LocalDate.now();

        // Então: detalhe aprovado, com os valores do resumo antes da atualização
        Map<String, Object> approved = singleDetail(account);
        assertThat(summary(account)).as("detalhe sob o resumo da mesma conta").isNotNull();
        assertThat(approved.get("card_number")).isEqualTo(card);
        assertThat(approved.get("transaction_id")).isEqualTo("TX-AC17-A");
        assertThat(approved.get("original_auth_date")).isEqualTo("261130");
        assertThat(approved.get("original_auth_time")).isEqualTo("101112");
        assertMoney(approved, "transaction_amount", "300.00");
        assertThat(approved.get("auth_response_code")).isEqualTo("00");
        assertThat(approved.get("auth_response_reason")).isEqualTo("0000");
        assertMoney(approved, "approved_amount", "300.00");
        assertThat(approved.get("match_status")).isEqualTo("P");
        assertMoney(approved, "credit_limit", "5000.00");
        assertMoney(approved, "credit_balance", "1200.00");
        assertThat(approved.get("auth_type")).isEqualTo("01");
        assertThat(approved.get("card_expiry_date")).isEqualTo("2812");
        assertThat(approved.get("message_type")).isEqualTo("0100");
        assertThat(approved.get("message_source")).isEqualTo("POS");
        assertThat(approved.get("processing_code")).isEqualTo("000000");
        assertThat(approved.get("merchant_category_code")).isEqualTo("5411");
        assertThat(approved.get("acquirer_country_code")).isEqualTo("076");
        assertThat(approved.get("pos_entry_mode")).isEqualTo("051");
        assertThat(approved.get("merchant_id")).isEqualTo("MRC000017");
        assertThat(approved.get("merchant_name")).isEqualTo("LOJA FICTICIA 17");
        assertThat(approved.get("merchant_city")).isEqualTo("SAO PAULO");
        assertThat(approved.get("merchant_state")).isEqualTo("SP");
        assertThat(approved.get("merchant_zip")).isEqualTo("01001000");
        assertSystemDecisionTimestamp(approved, dayBefore, dayAfter, timeBefore, timeAfter);

        // Então: detalhe recusado, com o limite e o saldo atual da conta (não havia resumo)
        Map<String, Object> declined = singleDetail(declinedAccount);
        assertThat(declined.get("auth_response_code")).isEqualTo("05");
        assertThat(declined.get("auth_response_reason")).isEqualTo("4100");
        assertMoney(declined, "approved_amount", "0.00");
        assertMoney(declined, "transaction_amount", "150.00");
        assertThat(declined.get("match_status")).isEqualTo("D");
        assertMoney(declined, "credit_limit", "2000.00");
        assertMoney(declined, "credit_balance", "1900.00");
        assertThat(declined.get("original_auth_date")).isEqualTo("261201");
        assertThat(declined.get("original_auth_time")).isEqualTo("202122");
        assertSystemDecisionTimestamp(declined, dayBefore, dayAfter, timeBefore, timeAfter);

        // Então: nenhuma coluna de status de registro A/R/H/C no detalhe
        List<String> statusColumns = jdbc.queryForList(
                "SELECT UPPER(COLUMN_NAME) FROM INFORMATION_SCHEMA.COLUMNS "
                        + "WHERE UPPER(TABLE_NAME) = 'PENDING_AUTHORIZATION_DETAIL' AND UPPER(COLUMN_NAME) LIKE '%STATUS%'",
                String.class);
        assertThat(statusColumns).containsExactly("MATCH_STATUS");
    }

    /**
     * AC-18 (US-3) Dado um número de cartão que não existe na referência cruzada, quando a solicitação é
     * recusada, então nenhum resumo é criado ou alterado e nenhum detalhe é registrado.
     */
    @Test
    @DisplayName("AC-18 cartão fora da referência cruzada não grava nada")
    void test_ac18_cartao_fora_da_xref_nao_grava_nada() {
        // Dado: um resumo de outra conta, que não pode mudar
        seedSummary(10000001899L, 100001899L, "5000.00", "500.00", "100.00", "0.00", 1, "100.00", 0, "0.00");
        List<Map<String, Object>> summariesBefore = allSummaries();
        String card = "9990000000001801";

        String reply = decide(req(card, "10.00").txId("TX-AC18"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC18", TIME, "05", "3100", "0.00"));
        assertThat(allSummaries()).isEqualTo(summariesBefore);
        assertThat(countAllDetails()).isZero();
    }

    /**
     * AC-31 (US-3) Dado um resumo existente com limite de crédito 5.000,00 e limite de saque 500,00, e a conta
     * correspondente com limite de crédito 6.000,00 e limite de crédito de saque 800,00, quando uma solicitação
     * para a conta é decidida e registrada, então o resumo passa a ter limite de crédito 6.000,00 e limite de
     * saque 800,00.
     */
    @Test
    @DisplayName("AC-31 limites do resumo recebem os da conta")
    void test_ac31_limites_do_resumo_recebem_os_da_conta() {
        String card = "9990000000003101";
        long account = 10000003101L;
        masterData.addCardXref(card, 100003101L, account).addAccount(account, "Y", "0.00", "6000.00", "800.00")
                .addCustomer(100003101L);
        seedSummary(account, 100003101L, "5000.00", "500.00", "1000.00", "0.00", 1, "1000.00", 0, "0.00");

        decide(req(card, "100.00").txId("TX-AC31"));

        Map<String, Object> summary = summary(account);
        assertMoney(summary, "credit_limit", "6000.00");
        assertMoney(summary, "cash_limit", "800.00");
        assertThat(countDetails(account)).isEqualTo(1);
    }

    /**
     * AC-32 (US-3) Dado um cartão presente na referência cruzada cuja conta não é encontrada, e um resumo
     * existente para essa conta com contagem de recusadas 1 e valor recusado 200,00, quando a solicitação é
     * recusada, então o resumo permanece com contagem de recusadas 1 e valor recusado 200,00, nenhum resumo é
     * criado e nenhum detalhe é registrado.
     */
    @Test
    @DisplayName("AC-32 conta não encontrada não altera o resumo")
    void test_ac32_conta_nao_encontrada_nao_altera_resumo() {
        String card = "9990000000003201";
        long account = 10000003201L;
        masterData.addCardXref(card, 100003201L, account).addCustomer(100003201L);
        seedSummary(account, 100003201L, "5000.00", "500.00", "300.00", "0.00", 1, "300.00", 1, "200.00");
        Map<String, Object> before = summary(account);

        String reply = decide(req(card, "50.00").txId("TX-AC32"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC32", TIME, "05", "3100", "0.00"));
        Map<String, Object> after = summary(account);
        assertCount(after, "declined_auth_count", 1);
        assertMoney(after, "declined_auth_amount", "200.00");
        assertThat(after).isEqualTo(before);
        assertThat(countAllSummaries()).isEqualTo(1);
        assertThat(countAllDetails()).isZero();
    }

    /**
     * AC-33 (US-3) Dado que existe uma conta cujo resumo já tem 100.000 detalhes de autorização pendente, quando
     * uma nova solicitação válida para a conta é decidida, então o resumo é atualizado e um novo detalhe é
     * registrado como em AC-17, sem recusa nem erro por causa da quantidade de detalhes.
     */
    @Test
    @DisplayName("AC-33 conta com 100.000 detalhes registra normalmente")
    void test_ac33_conta_com_100000_detalhes_registra_normalmente() {
        String card = "9990000000003301";
        long account = 10000003301L;
        masterData.addCardXref(card, 100003301L, account).addAccount(account, "Y", "0.00", "500000.00", "500.00")
                .addCustomer(100003301L);
        seedSummary(account, 100003301L, "500000.00", "500.00", "100000.00", "0.00", 100000, "100000.00", 0,
                "0.00");
        jdbc.update("INSERT INTO pending_authorization_detail (account_id, authorization_date, authorization_time, "
                + "original_auth_date, original_auth_time, card_number, transaction_id, transaction_amount, "
                + "auth_response_code, auth_response_reason, approved_amount, match_status, credit_limit, "
                + "credit_balance) "
                + "SELECT CAST(? AS BIGINT), DATE '2000-01-01', LPAD(CAST(X AS VARCHAR), 9, '0'), '000101', "
                + "'000000', CAST(? AS CHAR(16)), "
                + "CONCAT('TX-SEED-', CAST(X AS VARCHAR)), 1.00, '00', '0000', 1.00, 'P', 500000.00, 0.00 "
                + "FROM SYSTEM_RANGE(1, 100000)", account, card);
        assertThat(countDetails(account)).isEqualTo(100000);

        String reply = decide(req(card, "100.00").txId("TX-AC33"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC33", TIME, "00", "0000", "100.00"));
        assertThat(countDetails(account)).isEqualTo(100001);
        Map<String, Object> summary = summary(account);
        assertCount(summary, "approved_auth_count", 100001);
        assertMoney(summary, "credit_balance", "100100.00");
        Map<String, Object> detail = jdbc.queryForMap(
                "SELECT * FROM pending_authorization_detail WHERE account_id = ? AND transaction_id = 'TX-AC33'",
                account);
        assertThat(detail.get("match_status")).isEqualTo("P");
        assertMoney(detail, "credit_balance", "100000.00");
        assertThat(errorLogs()).isEmpty();
    }

    // =================================================================== US-4

    /**
     * AC-19 (US-4) Dado que uma solicitação traz um valor da transação que não é numérico, está vazio, é
     * negativo, tem mais de 10 dígitos inteiros ou tem mais de 2 casas decimais, quando ela é recebida, então ela
     * não segue para a decisão, a resposta traz código de resposta 05, motivo 9000 e valor aprovado 0, nenhum
     * detalhe é registrado e o resumo não muda (nem o saldo de crédito, nem os totais de aprovadas, nem os de
     * recusadas); na resposta, o número do cartão, o ID da transação e o código de autorização saem como chegaram
     * na solicitação, e o que falta sai vazio, mantendo a ordem dos seis campos e as vírgulas de AC-4; é gravado
     * um registro de erro de nível aviso para a rejeição, com código de localização A004, mensagem "INVALID AUTH
     * REQUEST", o mesmo subsistema dos avisos A001 a A003 e, como chave do evento, o número do cartão como chegou
     * na solicitação (vazio, se ausente).
     */
    @ParameterizedTest(name = "AC-19 valor da transação inválido: \"{0}\"")
    @ValueSource(strings = {"ABC", "", "-10.00", "12345678901.00", "10.123"})
    @DisplayName("AC-19 valor inválido rejeita com 9000 e grava aviso A004")
    void test_ac19_valor_invalido_rejeita_9000_e_avisa_a004(String amount) {
        String card = "9990000000001901";
        long account = 10000001901L;
        masterData.addCardXref(card, 100001901L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100001901L);
        seedSummary(account, 100001901L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
        Map<String, Object> before = summary(account);

        String reply = decide(req(card, amount).txId("TX-AC19"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC19", TIME, "05", "9000", "0.00"));
        assertInvalidRequestRejected(card, account, before);
    }

    /**
     * AC-20 (US-4) Dado que uma solicitação não tem ID da transação, quando ela é recebida, então ela é rejeitada
     * da mesma forma que em AC-19 (código 05, motivo 9000, valor aprovado 0, sem detalhe, resumo inalterado e
     * registro de erro de nível aviso, com código de localização A004 e mensagem "INVALID AUTH REQUEST"), e na
     * resposta o campo do ID da transação sai vazio, com as duas vírgulas que o delimitam mantidas.
     */
    @Test
    @DisplayName("AC-20 sem ID da transação rejeita")
    void test_ac20_sem_id_da_transacao_rejeita() {
        String card = "9990000000002001";
        long account = 10000002001L;
        masterData.addCardXref(card, 100002001L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100002001L);
        seedSummary(account, 100002001L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
        Map<String, Object> before = summary(account);

        String reply = decide(req(card, "10.00").txId(""));

        assertThat(reply).isEqualTo(card + ",," + TIME + ",05,9000,0.00");
        assertInvalidRequestRejected(card, account, before);
    }

    /**
     * AC-21 (US-4) Dado que uma solicitação traz um ID da transação que repete o de uma solicitação anterior ou
     * tem qualquer formato, quando ela é recebida, então ela é decidida normalmente; a estrutura e a unicidade do
     * ID da transação não são verificadas.
     */
    @Test
    @DisplayName("AC-21 ID repetido ou em qualquer formato é decidido")
    void test_ac21_id_repetido_ou_qualquer_formato_e_decidido() {
        String card = "9990000000002101";
        long account = 10000002101L;
        masterData.addCardXref(card, 100002101L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100002101L);

        String first = decide(req(card, "10.00").txId("DUP-1"));
        pauseForDistinctTimestamp();
        String repeated = decide(req(card, "20.00").txId("DUP-1"));
        pauseForDistinctTimestamp();
        String odd = decide(req(card, "30.00").txId("#x y/z?!"));

        assertThat(first).isEqualTo(reply(card, "DUP-1", TIME, "00", "0000", "10.00"));
        assertThat(repeated).isEqualTo(reply(card, "DUP-1", TIME, "00", "0000", "20.00"));
        assertThat(odd).isEqualTo(reply(card, "#x y/z?!", TIME, "00", "0000", "30.00"));
        assertThat(countDetails(account)).isEqualTo(3);
        assertThat(errorLogsAt("A004")).isEmpty();
    }

    /**
     * AC-22 (US-4) Dado que uma solicitação tem valor da transação igual a zero, quando ela é recebida, então ela
     * é rejeitada da mesma forma que em AC-19 (código 05, motivo 9000, valor aprovado 0, resumo inalterado e
     * registro de erro de nível aviso, com código de localização A004 e mensagem "INVALID AUTH REQUEST") e nenhum
     * detalhe de autorização pendente é registrado para ela.
     */
    @ParameterizedTest(name = "AC-22 valor zero: \"{0}\"")
    @ValueSource(strings = {"0", "0.00"})
    @DisplayName("AC-22 valor zero rejeita")
    void test_ac22_valor_zero_rejeita(String zero) {
        String card = "9990000000002201";
        long account = 10000002201L;
        masterData.addCardXref(card, 100002201L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100002201L);
        seedSummary(account, 100002201L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
        Map<String, Object> before = summary(account);

        String reply = decide(req(card, zero).txId("TX-AC22"));

        assertThat(reply).isEqualTo(reply(card, "TX-AC22", TIME, "05", "9000", "0.00"));
        assertInvalidRequestRejected(card, account, before);
    }

    /**
     * AC-34 (US-4) Dado que uma solicitação não tem data, não tem hora ou traz um número de cartão que não tem
     * exatamente 16 dígitos, quando ela é recebida, então ela é rejeitada da mesma forma que em AC-19 (resumo
     * inalterado e registro de erro de nível aviso, com código de localização A004 e mensagem "INVALID AUTH
     * REQUEST", incluídos); na resposta, o código de autorização sai vazio quando a hora está ausente, e o número
     * do cartão sai como chegou, mesmo sem ter 16 dígitos (vazio, se ausente); a chave do evento do aviso é esse
     * mesmo número do cartão como chegou, mesmo sem ter 16 dígitos (vazia, se ele está ausente); da data e da
     * hora só a presença é verificada, e o modo de entrada POS e os demais campos não são validados e são
     * copiados como chegam.
     */
    @Test
    @DisplayName("AC-34 sem data, sem hora ou cartão sem 16 dígitos rejeita")
    void test_ac34_sem_data_sem_hora_ou_cartao_sem_16_digitos_rejeita() {
        String card = "9990000000003401";
        long account = 10000003401L;
        record Case(String label, Req request, String expectedReply, String expectedEventKey) {
        }
        List<Case> cases = List.of(
                new Case("sem data", req(card, "10.00").date("").txId("TX-AC34-1"),
                        reply(card, "TX-AC34-1", TIME, "05", "9000", "0.00"), card),
                new Case("sem hora", req(card, "10.00").time("").txId("TX-AC34-2"),
                        reply(card, "TX-AC34-2", "", "05", "9000", "0.00"), card),
                new Case("cartão com 15 dígitos", req("999000000000341", "10.00").txId("TX-AC34-3"),
                        reply("999000000000341", "TX-AC34-3", TIME, "05", "9000", "0.00"), "999000000000341"),
                new Case("cartão com 17 dígitos", req("99900000000003401", "10.00").txId("TX-AC34-4"),
                        reply("99900000000003401", "TX-AC34-4", TIME, "05", "9000", "0.00"), "99900000000003401"),
                new Case("cartão com letras", req("99900000000034AB", "10.00").txId("TX-AC34-5"),
                        reply("99900000000034AB", "TX-AC34-5", TIME, "05", "9000", "0.00"), "99900000000034AB"),
                new Case("sem cartão", req("", "10.00").txId("TX-AC34-6"),
                        reply("", "TX-AC34-6", TIME, "05", "9000", "0.00"), ""));

        for (Case c : cases) {
            // Dado
            cleanDatabase(jdbc);
            masterData.reset();
            replySender.reset();
            masterData.addCardXref(card, 100003401L, account)
                    .addAccount(account, "Y", "0.00", "5000.00", "500.00").addCustomer(100003401L);
            seedSummary(account, 100003401L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
            Map<String, Object> before = summary(account);

            // Quando
            String reply = decide(c.request());

            // Então
            assertThat(reply).as(c.label()).isEqualTo(c.expectedReply());
            assertThat(summary(account)).as(c.label() + ": resumo inalterado").isEqualTo(before);
            assertThat(countAllDetails()).as(c.label() + ": sem detalhe").isZero();
            assertThat(masterData.lookupCardXrefCalls()).as(c.label() + ": não segue para a decisão").isZero();
            Map<String, Object> warning = singleErrorLog("A004");
            assertThat(warning.get("level")).as(c.label()).isEqualTo("WARNING");
            assertThat(warning.get("message")).as(c.label()).isEqualTo("INVALID AUTH REQUEST");
            assertThat(warning.get("subsystem")).as(c.label()).isEqualTo("APP");
            assertEventKey(warning, c.expectedEventKey(), c.label());
        }

        // Dado/Quando: data em qualquer formato e modo de entrada POS e demais campos fora de qualquer tabela
        cleanDatabase(jdbc);
        masterData.reset();
        replySender.reset();
        masterData.addCardXref(card, 100003401L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100003401L);
        String accepted = decide(req(card, "10.00").date("XX/YY").posEntryMode("ZZZ").mcc("????")
                .country("@@").txId("TX-AC34-7"));

        // Então: decidida normalmente e os campos copiados como chegaram
        assertThat(accepted).isEqualTo(reply(card, "TX-AC34-7", TIME, "00", "0000", "10.00"));
        Map<String, Object> detail = singleDetail(account);
        assertThat(detail.get("original_auth_date")).isEqualTo("XX/YY");
        assertThat(detail.get("pos_entry_mode")).isEqualTo("ZZZ");
        assertThat(detail.get("merchant_category_code")).isEqualTo("????");
        assertThat(detail.get("acquirer_country_code")).isEqualTo("@@");
        assertThat(errorLogsAt("A004")).isEmpty();
    }

    /**
     * AC-35 (US-4) Dado que uma solicitação tem mais de 500 posições, o tamanho aceito do contrato de entrada,
     * quando ela é recebida, então ela é rejeitada da mesma forma que em AC-19 (código 05, motivo 9000, valor
     * aprovado 0, sem detalhe, resumo inalterado e registro de erro de nível aviso, com código de localização
     * A004 e mensagem "INVALID AUTH REQUEST"), e na resposta os campos copiados da solicitação saem como
     * chegaram, vazios quando faltam; a chave do evento do aviso é o número do cartão como chegou na solicitação
     * (vazia, se ele está ausente); uma solicitação de exatamente 500 posições não é rejeitada pelo tamanho.
     */
    @Test
    @DisplayName("AC-35 mais de 500 posições rejeita e 500 é aceita")
    void test_ac35_mais_de_500_posicoes_rejeita_e_500_aceita() {
        String card = "9990000000003501";
        long account = 10000003501L;
        masterData.addCardXref(card, 100003501L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100003501L);
        seedSummary(account, 100003501L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
        Map<String, Object> before = summary(account);

        // Quando: 501 posições
        Req tooLong = sizedTo(req(card, "10.00").txId("TX-AC35-A"), 501);
        assertThat(tooLong.body()).hasSize(501);
        String rejected = decide(tooLong);

        // Então
        assertThat(rejected).isEqualTo(reply(card, "TX-AC35-A", TIME, "05", "9000", "0.00"));
        assertInvalidRequestRejected(card, account, before);

        // Quando: exatamente 500 posições
        cleanDatabase(jdbc);
        masterData.clearCalls();
        seedSummary(account, 100003501L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
        Req exact = sizedTo(req(card, "10.00").txId("TX-AC35-B"), 500);
        assertThat(exact.body()).hasSize(500);
        String accepted = decide(exact);

        // Então: não é rejeitada pelo tamanho
        assertThat(accepted).isEqualTo(reply(card, "TX-AC35-B", TIME, "00", "0000", "10.00"));
        assertThat(countDetails(account)).isEqualTo(1);
        assertThat(errorLogsAt("A004")).isEmpty();
    }

    // =================================================================== US-5

    /**
     * AC-23 (US-5) Dado um cartão que não existe na referência cruzada, quando a solicitação é processada, então é
     * gravado um registro de erro de nível aviso, com código de localização A001, mensagem "CARD NOT FOUND IN
     * XREF" e o número do cartão como chave do evento.
     */
    @Test
    @DisplayName("AC-23 aviso A001 para cartão não encontrado")
    void test_ac23_aviso_a001_cartao_nao_encontrado() {
        String card = "9990000000002301";

        decide(req(card, "10.00").txId("TX-AC23"));

        Map<String, Object> warning = singleErrorLog("A001");
        assertThat(warning.get("level")).isEqualTo("WARNING");
        assertThat(warning.get("message")).isEqualTo("CARD NOT FOUND IN XREF");
        assertThat(warning.get("event_key")).isEqualTo(card);
        assertThat(warning.get("program_id")).isEqualTo("COPAUA0C");
        assertThat(warning.get("transaction_id")).isEqualTo("CP00");
    }

    /**
     * AC-24 (US-5) Dado um cartão presente na referência cruzada cuja conta não é encontrada, quando a
     * solicitação é processada, então é gravado um registro de erro de nível aviso, com código de localização
     * A002 e mensagem "ACCT NOT FOUND IN XREF"; a solicitação é recusada como em AC-9 e nada é gravado no resumo
     * nem no detalhe, como em AC-32.
     */
    @Test
    @DisplayName("AC-24 aviso A002 para conta não encontrada")
    void test_ac24_aviso_a002_conta_nao_encontrada() {
        String card = "9990000000002401";
        long account = 10000002401L;
        masterData.addCardXref(card, 100002401L, account).addCustomer(100002401L);
        seedSummary(account, 100002401L, "5000.00", "500.00", "300.00", "0.00", 1, "300.00", 1, "200.00");
        Map<String, Object> before = summary(account);

        String reply = decide(req(card, "10.00").txId("TX-AC24"));

        Map<String, Object> warning = singleErrorLog("A002");
        assertThat(warning.get("level")).isEqualTo("WARNING");
        assertThat(warning.get("message")).isEqualTo("ACCT NOT FOUND IN XREF");
        assertThat(reply).isEqualTo(reply(card, "TX-AC24", TIME, "05", "3100", "0.00"));
        assertThat(summary(account)).isEqualTo(before);
        assertThat(countAllSummaries()).isEqualTo(1);
        assertThat(countAllDetails()).isZero();
    }

    /**
     * AC-25 (US-5) Dado um cartão presente na referência cruzada, com conta existente e cliente não encontrado,
     * quando a solicitação é processada, então é gravado um registro de erro de nível aviso, com código de
     * localização A003 e mensagem "CUST NOT FOUND IN XREF", e o processamento continua com a avaliação do crédito
     * disponível; a decisão e o motivo seguem as demais regras (aprovada com 0000 se há crédito disponível;
     * recusada com 4100 se não há), e o cliente não encontrado nunca leva ao motivo 3100.
     */
    @Test
    @DisplayName("AC-25 aviso A003 para cliente não encontrado e o processamento segue")
    void test_ac25_aviso_a003_cliente_nao_encontrado_e_segue() {
        // Dado: duas contas cujo cliente não existe; uma com crédito, outra sem
        String cardWithCredit = "9990000000002501";
        String cardWithoutCredit = "9990000000002502";
        masterData.addCardXref(cardWithCredit, 100002501L, 10000002501L)
                .addAccount(10000002501L, "Y", "500.00", "2000.00", "400.00");
        masterData.addCardXref(cardWithoutCredit, 100002502L, 10000002502L)
                .addAccount(10000002502L, "Y", "1900.00", "2000.00", "400.00");

        // Quando
        String approved = decide(req(cardWithCredit, "1000.00").txId("TX-AC25-A"));
        String declined = decide(req(cardWithoutCredit, "150.00").txId("TX-AC25-B"));

        // Então
        assertThat(approved).isEqualTo(reply(cardWithCredit, "TX-AC25-A", TIME, "00", "0000", "1000.00"));
        assertThat(declined).isEqualTo(reply(cardWithoutCredit, "TX-AC25-B", TIME, "05", "4100", "0.00"));
        List<Map<String, Object>> warnings = errorLogsAt("A003");
        assertThat(warnings).hasSize(2);
        for (Map<String, Object> warning : warnings) {
            assertThat(warning.get("level")).isEqualTo("WARNING");
            assertThat(warning.get("message")).isEqualTo("CUST NOT FOUND IN XREF");
        }
        assertThat(countDetails(10000002501L)).as("o processamento continua até o registro").isEqualTo(1);
        assertThat(countDetails(10000002502L)).isEqualTo(1);
    }

    /**
     * AC-26 (US-5) Dado que ocorre uma falha técnica (diferente de "não encontrado") na consulta da referência
     * cruzada, da conta, do cliente ou do resumo, quando a solicitação é processada, então é gravado um registro
     * de erro de nível crítico com o código de localização e a mensagem literais do legado correspondentes (C001
     * "FAILED TO READ XREF FILE", C002 "FAILED TO READ ACCT FILE", C003 "FAILED TO READ CUST FILE", I002 "IMS GET
     * SUMMARY FAILED"), ID do programa COPAUA0C e ID da transação CP00; a solicitação não é aprovada, nenhum
     * resumo ou detalhe é criado ou alterado, e o solicitante recebe uma resposta com código 05, motivo 9000 e
     * valor aprovado 0.
     */
    @ParameterizedTest(name = "AC-26 falha técnica {0}")
    @ValueSource(strings = {"C001", "C002", "C003", "I002"})
    @DisplayName("AC-26 falha técnica de consulta grava erro crítico e responde 9000")
    void test_ac26_falha_tecnica_de_consulta_critico_e_9000(String location) {
        // Dado
        String card = "9990000000002601";
        long account = 10000002601L;
        masterData.addCardXref(card, 100002601L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100002601L);
        seedSummary(account, 100002601L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
        Map<String, Object> before = summary(account);
        String expectedMessage = switch (location) {
            case "C001" -> "FAILED TO READ XREF FILE";
            case "C002" -> "FAILED TO READ ACCT FILE";
            case "C003" -> "FAILED TO READ CUST FILE";
            default -> "IMS GET SUMMARY FAILED";
        };

        // Quando
        String reply;
        switch (location) {
            case "C001" -> {
                masterData.failLookupCardXref();
                reply = processTolerantly(req(card, "10.00").txId("TX-AC26"));
            }
            case "C002" -> {
                masterData.failGetAccount();
                reply = processTolerantly(req(card, "10.00").txId("TX-AC26"));
            }
            case "C003" -> {
                masterData.failGetCustomer();
                reply = processTolerantly(req(card, "10.00").txId("TX-AC26"));
            }
            default -> {
                // Falha técnica na leitura do resumo: a tabela fica indisponível durante a solicitação
                jdbc.execute("ALTER TABLE pending_authorization_summary RENAME TO pas_ac26_unavailable");
                try {
                    reply = processTolerantly(req(card, "10.00").txId("TX-AC26"));
                } finally {
                    jdbc.execute("ALTER TABLE pas_ac26_unavailable RENAME TO pending_authorization_summary");
                }
            }
        }

        // Então
        Map<String, Object> critical = singleErrorLog(location);
        assertThat(critical.get("level")).isEqualTo("CRITICAL");
        assertThat(critical.get("message")).isEqualTo(expectedMessage);
        assertThat(critical.get("program_id")).isEqualTo("COPAUA0C");
        assertThat(critical.get("transaction_id")).isEqualTo("CP00");
        assertThat(reply).isEqualTo(reply(card, "TX-AC26", TIME, "05", "9000", "0.00"));
        assertThat(summary(account)).isEqualTo(before);
        assertThat(countAllSummaries()).isEqualTo(1);
        assertThat(countAllDetails()).isZero();
    }

    /**
     * AC-27 (US-5) Dado que uma solicitação foi decidida (aprovação ou recusa) e ocorre uma falha ao atualizar ou
     * criar o resumo, ou ao registrar o detalhe, quando a solicitação é processada, então é gravado um registro de
     * erro de nível crítico com a mensagem literal do legado (I003 "IMS UPDATE SUMRY FAILED" ou I004 "IMS INSERT
     * DETL FAILED"), ID do programa COPAUA0C e ID da transação CP00; tudo o que a solicitação alterou é desfeito
     * (não fica resumo atualizado sem detalhe nem detalhe sem resumo atualizado), e a resposta enviada ao
     * solicitante traz código 05, motivo 9000 e valor aprovado 0, mesmo que a decisão tivesse sido aprovação:
     * nenhuma resposta com código 00 é enviada sem que o resumo e o detalhe estejam gravados.
     */
    @ParameterizedTest(name = "AC-27 falha de gravação: {0}")
    @ValueSource(strings = {"I003_ATUALIZA_RESUMO", "I003_CRIA_RESUMO", "I004_APROVADA", "I004_RECUSADA"})
    @DisplayName("AC-27 falha de gravação desfaz e responde 9000")
    void test_ac27_falha_de_gravacao_desfaz_e_responde_9000(String scenario) {
        // Dado
        String card = "9990000000002701";
        long account = 10000002701L;
        long customer = 100002701L;
        masterData.addCardXref(card, customer, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(customer);
        boolean createsSummary = scenario.equals("I003_CRIA_RESUMO");
        if (!createsSummary) {
            seedSummary(account, customer, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
        }
        Map<String, Object> before = createsSummary ? null : summary(account);
        String amount = scenario.equals("I004_RECUSADA") ? "4500.00" : "10.00";
        String[] blocker = switch (scenario) {
            case "I003_ATUALIZA_RESUMO" -> new String[] {"pending_authorization_summary", "ac27_block_summary_update",
                "approved_auth_count <> 3"};
            case "I003_CRIA_RESUMO" -> new String[] {"pending_authorization_summary", "ac27_block_summary_insert",
                "customer_id <> " + customer};
            default -> new String[] {"pending_authorization_detail", "ac27_block_detail_insert",
                "transaction_id <> 'TX-AC27'"};
        };
        String expectedLocation = scenario.startsWith("I003") ? "I003" : "I004";
        String expectedMessage = scenario.startsWith("I003") ? "IMS UPDATE SUMRY FAILED" : "IMS INSERT DETL FAILED";

        // Quando
        jdbc.execute("ALTER TABLE " + blocker[0] + " ADD CONSTRAINT " + blocker[1] + " CHECK (" + blocker[2] + ")");
        String reply;
        try {
            reply = processTolerantly(req(card, amount).txId("TX-AC27"));
        } finally {
            jdbc.execute("ALTER TABLE " + blocker[0] + " DROP CONSTRAINT " + blocker[1]);
        }

        // Então
        Map<String, Object> critical = singleErrorLog(expectedLocation);
        assertThat(critical.get("level")).isEqualTo("CRITICAL");
        assertThat(critical.get("message")).isEqualTo(expectedMessage);
        assertThat(critical.get("program_id")).isEqualTo("COPAUA0C");
        assertThat(critical.get("transaction_id")).isEqualTo("CP00");
        assertThat(reply).isEqualTo(reply(card, "TX-AC27", TIME, "05", "9000", "0.00"));
        assertThat(replySender.sent()).extracting(r -> r.body().split(",", -1)[3]).doesNotContain("00");
        if (createsSummary) {
            assertThat(summary(account)).as("resumo criado pela solicitação foi desfeito").isNull();
        } else {
            assertThat(summary(account)).as("resumo com os valores de antes").isEqualTo(before);
        }
        assertThat(countAllDetails()).isZero();
    }

    /**
     * AC-28 (US-5) Dado que ocorre uma falha ao enviar a resposta ao destino indicado, quando a solicitação é
     * processada, então é gravado um registro de erro de nível crítico, com código de localização M004, mensagem
     * "FAILED TO PUT ON REPLY MQ" e o número do cartão como chave do evento, e nenhuma outra resposta é tentada
     * para a solicitação; o resumo e o detalhe gravados para essa solicitação são desfeitos (o resumo fica com os
     * valores de antes da solicitação, ou não existe se foi criado por ela, e não existe detalhe dela), de modo
     * que o resultado é o do legado: sem resposta, sem registro.
     */
    @Test
    @DisplayName("AC-28 falha de envio grava M004 e desfaz os registros")
    void test_ac28_falha_de_envio_m004_desfaz_registros() {
        // Dado: uma conta com resumo e outra sem
        String cardWithSummary = "9990000000002801";
        long accountWithSummary = 10000002801L;
        String cardWithoutSummary = "9990000000002802";
        long accountWithoutSummary = 10000002802L;
        masterData.addCardXref(cardWithSummary, 100002801L, accountWithSummary)
                .addAccount(accountWithSummary, "Y", "0.00", "5000.00", "500.00").addCustomer(100002801L);
        masterData.addCardXref(cardWithoutSummary, 100002802L, accountWithoutSummary)
                .addAccount(accountWithoutSummary, "Y", "0.00", "5000.00", "500.00").addCustomer(100002802L);
        seedSummary(accountWithSummary, 100002801L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1,
                "50.00");
        Map<String, Object> before = summary(accountWithSummary);
        replySender.failSends();

        // Quando
        processTolerantly(req(cardWithSummary, "100.00").txId("TX-AC28-A"));
        int attemptsAfterFirst = replySender.attempts();
        processTolerantly(req(cardWithoutSummary, "100.00").txId("TX-AC28-B"));

        // Então
        assertThat(attemptsAfterFirst).as("nenhuma outra resposta é tentada").isEqualTo(1);
        assertThat(replySender.attempts()).isEqualTo(2);
        assertThat(replySender.sent()).isEmpty();
        List<Map<String, Object>> criticals = errorLogsAt("M004");
        assertThat(criticals).hasSize(2);
        assertThat(criticals).allSatisfy(row -> {
            assertThat(row.get("level")).isEqualTo("CRITICAL");
            assertThat(row.get("message")).isEqualTo("FAILED TO PUT ON REPLY MQ");
        });
        assertThat(criticals).extracting(row -> row.get("event_key"))
                .containsExactlyInAnyOrder(cardWithSummary, cardWithoutSummary);
        assertThat(summary(accountWithSummary)).isEqualTo(before);
        assertThat(summary(accountWithoutSummary)).as("resumo criado pela solicitação foi desfeito").isNull();
        assertThat(countAllDetails()).isZero();
    }

    /**
     * AC-29 (US-5) Dado que duas solicitações são processadas em sequência, quando a segunda falha (inclusive no
     * envio da resposta) ou é recusada, então o resumo e o detalhe confirmados pela primeira permanecem
     * inalterados: cada solicitação é confirmada como uma unidade própria, depois do envio da sua resposta.
     */
    @Test
    @DisplayName("AC-29 a segunda solicitação não afeta a primeira")
    void test_ac29_segunda_solicitacao_nao_afeta_a_primeira() {
        // Dado
        String card = "9990000000002901";
        long account = 10000002901L;
        masterData.addCardXref(card, 100002901L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100002901L);
        AtomicLong detailsSeenInsideUnit = new AtomicLong(-1);
        AtomicLong detailsSeenOutsideUnit = new AtomicLong(-1);
        replySender.beforeEachSend(() -> {
            detailsSeenInsideUnit.set(countDetails(account));
            detailsSeenOutsideUnit.set(onAnotherThread(() -> (long) countDetails(account)));
        });

        // Quando: a primeira é aprovada e confirmada
        String first = decide(req(card, "1000.00").txId("TX-AC29-1"));
        replySender.beforeEachSend(null);

        // Então: a resposta foi enviada com o registro gravado e antes da confirmação da unidade
        assertThat(first).isEqualTo(reply(card, "TX-AC29-1", TIME, "00", "0000", "1000.00"));
        assertThat(detailsSeenInsideUnit.get()).as("detalhe gravado antes do envio").isEqualTo(1);
        assertThat(detailsSeenOutsideUnit.get()).as("unidade ainda não confirmada no envio").isZero();
        Map<String, Object> summaryAfterFirst = summary(account);
        Map<String, Object> firstDetail = singleDetail(account);

        // Quando: a segunda falha no envio da resposta
        pauseForDistinctTimestamp();
        replySender.failSends();
        processTolerantly(req(card, "500.00").txId("TX-AC29-2"));
        replySender.allowSends();
        // Então
        assertThat(summary(account)).isEqualTo(summaryAfterFirst);
        assertThat(allDetails(account)).containsExactly(firstDetail);

        // Quando: a segunda falha por motivo técnico na consulta da conta
        pauseForDistinctTimestamp();
        masterData.failGetAccount();
        processTolerantly(req(card, "500.00").txId("TX-AC29-3"));
        masterData.clearFailures();
        // Então
        assertThat(summary(account)).isEqualTo(summaryAfterFirst);
        assertThat(allDetails(account)).containsExactly(firstDetail);

        // Quando: a segunda é recusada
        pauseForDistinctTimestamp();
        String declined = decide(req(card, "9000.00").txId("TX-AC29-4"));
        // Então: a recusa tem o seu próprio registro, e o da primeira não muda
        assertThat(declined).isEqualTo(reply(card, "TX-AC29-4", TIME, "05", "4100", "0.00"));
        Map<String, Object> summaryAfterDecline = summary(account);
        assertCount(summaryAfterDecline, "approved_auth_count", 1);
        assertMoney(summaryAfterDecline, "approved_auth_amount", "1000.00");
        assertMoney(summaryAfterDecline, "credit_balance", "1000.00");
        assertThat(allDetails(account)).hasSize(2).contains(firstDetail);
    }

    /**
     * AC-30 (US-5) Dado o resumo de uma conta bloqueado por outro processamento, quando uma solicitação para a
     * mesma conta espera mais de 10 segundos pelo resumo, então a espera termina com erro, tratado como a falha
     * técnica de AC-26 (registro de erro crítico, sem aprovação, sem registros parciais, resposta com código 05,
     * motivo 9000 e valor aprovado 0).
     *
     * <p>A espera padrão (10 000 ms) é verificada em {@code application.properties}; o perfil de teste a reduz
     * para 4 000 ms, valor diferente da espera própria do H2, para o teste distinguir as duas.
     */
    @Test
    @DisplayName("AC-30 resumo bloqueado além da espera é falha técnica")
    void test_ac30_resumo_bloqueado_alem_da_espera_e_falha_tecnica() throws Exception {
        // Dado: a espera padrão é de 10 segundos, e a deste perfil de teste é de 4 segundos
        assertThat(mainApplicationProperty("authorization.lock-wait-ms")).isEqualTo("10000");
        long configuredWaitMs = 4000L;
        String card = "9990000000003001";
        long account = 10000003001L;
        masterData.addCardXref(card, 100003001L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100003001L);
        seedSummary(account, 100003001L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 1, "50.00");
        Map<String, Object> before = summary(account);

        // Dado: outro processamento mantém o resumo bloqueado
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> {
            try (Connection connection = dataSource.getConnection()) {
                connection.setAutoCommit(false);
                try (PreparedStatement statement = connection.prepareStatement(
                        "SELECT * FROM pending_authorization_summary WHERE account_id = ? FOR UPDATE")) {
                    statement.setLong(1, account);
                    try (ResultSet rows = statement.executeQuery()) {
                        rows.next();
                    }
                }
                locked.countDown();
                release.await(30, TimeUnit.SECONDS);
                connection.rollback();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
        assertThat(locked.await(10, TimeUnit.SECONDS)).as("resumo bloqueado pelo outro processamento").isTrue();

        // Quando
        String reply;
        long elapsedMs;
        try {
            long start = System.nanoTime();
            reply = processTolerantly(req(card, "10.00").txId("TX-AC30"));
            elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        } finally {
            release.countDown();
            holder.get(30, TimeUnit.SECONDS);
        }

        // Então: esperou o tempo configurado e terminou como a falha técnica de AC-26
        assertThat(elapsedMs).as("espera pelo resumo bloqueado").isGreaterThanOrEqualTo(configuredWaitMs - 500)
                .isLessThan(configuredWaitMs + 5000);
        Map<String, Object> critical = singleErrorLog("I002");
        assertThat(critical.get("level")).isEqualTo("CRITICAL");
        assertThat(critical.get("message")).isEqualTo("IMS GET SUMMARY FAILED");
        assertThat(reply).isEqualTo(reply(card, "TX-AC30", TIME, "05", "9000", "0.00"));
        assertThat(summary(account)).isEqualTo(before);
        assertThat(countAllDetails()).isZero();
    }

    // ============================================================== apoio

    /** Uma solicitação de EVT-1, com os 18 campos na ordem do contrato (plano, D-6). */
    static final class Req {
        private final String[] fields = new String[18];

        Req(String card, String amount) {
            fields[0] = DATE;
            fields[1] = TIME;
            fields[2] = card;
            fields[3] = "01";
            fields[4] = "2812";
            fields[5] = "0100";
            fields[6] = "POS";
            fields[7] = "000000";
            fields[8] = amount;
            fields[9] = "5411";
            fields[10] = "076";
            fields[11] = "051";
            fields[12] = "MRC000000001";
            fields[13] = "LOJA FICTICIA";
            fields[14] = "SAO PAULO";
            fields[15] = "SP";
            fields[16] = "01001000";
            fields[17] = "TX-0001";
        }

        private Req set(int index, String value) {
            fields[index] = value;
            return this;
        }

        Req date(String v) {
            return set(0, v);
        }

        Req time(String v) {
            return set(1, v);
        }

        Req authType(String v) {
            return set(3, v);
        }

        Req cardExpiry(String v) {
            return set(4, v);
        }

        Req messageType(String v) {
            return set(5, v);
        }

        Req messageSource(String v) {
            return set(6, v);
        }

        Req processingCode(String v) {
            return set(7, v);
        }

        Req mcc(String v) {
            return set(9, v);
        }

        Req country(String v) {
            return set(10, v);
        }

        Req posEntryMode(String v) {
            return set(11, v);
        }

        Req merchantId(String v) {
            return set(12, v);
        }

        Req merchantName(String v) {
            return set(13, v);
        }

        Req merchantCity(String v) {
            return set(14, v);
        }

        Req merchantState(String v) {
            return set(15, v);
        }

        Req merchantZip(String v) {
            return set(16, v);
        }

        Req txId(String v) {
            return set(17, v);
        }

        String body() {
            return String.join(",", fields);
        }
    }

    static Req req(String card, String amount) {
        return new Req(card, amount);
    }

    /** Completa o nome do comerciante até a solicitação ter exatamente {@code size} posições. */
    static Req sizedTo(Req request, int size) {
        request.merchantName("");
        int missing = size - request.body().length();
        return request.merchantName("M".repeat(missing));
    }

    /** O corpo esperado da resposta (EVT-2): seis campos separados por vírgula. */
    static String reply(String card, String txId, String authCode, String responseCode, String reason,
            String approvedAmount) {
        return String.join(",", card, txId, authCode, responseCode, reason, approvedAmount);
    }

    static InboundAuthorizationMessageDto message(String body) {
        InboundAuthorizationMessageDto message = new InboundAuthorizationMessageDto();
        message.setBody(body);
        message.setReplyTo(REPLY_TO);
        message.setCorrelationId("CORR-" + CORRELATION.incrementAndGet());
        return message;
    }

    /** Processa a solicitação e devolve o corpo da única resposta enviada por ela. */
    private String decide(Req request) {
        int before = replySender.sent().size();
        processingService.process(message(request.body()));
        List<FakeAuthorizationReplySender.SentReply> sent = replySender.sent();
        assertThat(sent).as("uma resposta enviada para a solicitação").hasSize(before + 1);
        return sent.get(sent.size() - 1).body();
    }

    /**
     * Processa uma solicitação em cenário de falha: uma exceção propagada pela unidade de trabalho não é o que se
     * verifica aqui; devolve o corpo da resposta enviada por ela, ou {@code null} se nenhuma foi enviada.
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

    private void assertInvalidRequestRejected(String card, long account, Map<String, Object> summaryBefore) {
        assertThat(masterData.lookupCardXrefCalls()).as("não segue para a decisão").isZero();
        assertThat(summary(account)).as("resumo inalterado").isEqualTo(summaryBefore);
        assertThat(countAllDetails()).as("nenhum detalhe").isZero();
        Map<String, Object> warning = singleErrorLog("A004");
        assertThat(warning.get("level")).isEqualTo("WARNING");
        assertThat(warning.get("message")).isEqualTo("INVALID AUTH REQUEST");
        assertThat(warning.get("subsystem")).as("mesmo subsistema de A001 a A003").isEqualTo("APP");
        assertThat(warning.get("event_key")).isEqualTo(card);
    }

    private static void assertEventKey(Map<String, Object> row, String expected, String label) {
        Object actual = row.get("event_key");
        if (expected.isEmpty()) {
            assertThat(actual == null || actual.toString().isEmpty()).as(label + ": chave do evento vazia").isTrue();
        } else {
            assertThat(actual).as(label).isEqualTo(expected);
        }
    }

    private static void assertSystemDecisionTimestamp(Map<String, Object> detail, LocalDate dayBefore,
            LocalDate dayAfter, LocalTime timeBefore, LocalTime timeAfter) {
        Object rawDate = detail.get("authorization_date");
        LocalDate date = rawDate instanceof java.sql.Date sqlDate ? sqlDate.toLocalDate() : (LocalDate) rawDate;
        assertThat(date).as("data em que o sistema decidiu").isBetween(dayBefore, dayAfter);
        String time = detail.get("authorization_time").toString();
        assertThat(time).as("hora do sistema em HHMMSSmmm").matches("([01][0-9]|2[0-3])[0-5][0-9][0-5][0-9][0-9]{3}");
        if (dayBefore.equals(dayAfter)) {
            LocalTime decided = LocalTime.of(Integer.parseInt(time.substring(0, 2)),
                    Integer.parseInt(time.substring(2, 4)), Integer.parseInt(time.substring(4, 6)),
                    Integer.parseInt(time.substring(6, 9)) * 1_000_000);
            assertThat(decided).as("hora em que o sistema decidiu")
                    .isBetween(timeBefore.minusSeconds(1), timeAfter.plusSeconds(1));
        }
    }

    static void assertMoney(Map<String, Object> row, String column, String expected) {
        assertThat((BigDecimal) row.get(column)).as(column).isEqualByComparingTo(new BigDecimal(expected));
    }

    static void assertCount(Map<String, Object> row, String column, int expected) {
        assertThat(((Number) row.get(column)).intValue()).as(column).isEqualTo(expected);
    }

    /** Espera curta entre solicitações seguidas da mesma conta (a identidade do detalhe vai ao milissegundo). */
    static void pauseForDistinctTimestamp() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static <T> T onAnotherThread(java.util.function.Supplier<T> supplier) {
        try {
            return CompletableFuture.supplyAsync(supplier).get(10, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static String mainApplicationProperty(String name) throws IOException {
        Properties properties = new Properties();
        try (InputStream in = new ClassPathResource("application.properties").getInputStream()) {
            properties.load(in);
        }
        return properties.getProperty(name);
    }

    // ------------------------------------------------------------- banco

    static void cleanDatabase(JdbcTemplate jdbc) {
        jdbc.update("DELETE FROM pending_authorization_detail");
        jdbc.update("DELETE FROM pending_authorization_summary");
        jdbc.update("DELETE FROM error_log");
    }

    void seedSummary(long account, long customer, String creditLimit, String cashLimit, String creditBalance,
            String cashBalance, int approvedCount, String approvedAmount, int declinedCount, String declinedAmount) {
        seedSummary(jdbc, account, customer, creditLimit, cashLimit, creditBalance, cashBalance, approvedCount,
                approvedAmount, declinedCount, declinedAmount);
    }

    static void seedSummary(JdbcTemplate jdbc, long account, long customer, String creditLimit, String cashLimit,
            String creditBalance, String cashBalance, int approvedCount, String approvedAmount, int declinedCount,
            String declinedAmount) {
        jdbc.update("INSERT INTO pending_authorization_summary (account_id, customer_id, credit_limit, cash_limit, "
                + "credit_balance, cash_balance, approved_auth_count, approved_auth_amount, declined_auth_count, "
                + "declined_auth_amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)", account, customer,
                new BigDecimal(creditLimit), new BigDecimal(cashLimit), new BigDecimal(creditBalance),
                new BigDecimal(cashBalance), approvedCount, new BigDecimal(approvedAmount), declinedCount,
                new BigDecimal(declinedAmount));
    }

    /** O resumo da conta, ou {@code null} se não existe. */
    Map<String, Object> summary(long account) {
        return summary(jdbc, account);
    }

    static Map<String, Object> summary(JdbcTemplate jdbc, long account) {
        List<Map<String, Object>> rows =
                jdbc.queryForList("SELECT * FROM pending_authorization_summary WHERE account_id = ?", account);
        assertThat(rows.size()).as("no máximo um resumo por conta").isLessThanOrEqualTo(1);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private List<Map<String, Object>> allSummaries() {
        return jdbc.queryForList("SELECT * FROM pending_authorization_summary ORDER BY account_id");
    }

    private int countAllSummaries() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM pending_authorization_summary", Integer.class);
    }

    int countDetails(long account) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM pending_authorization_detail WHERE account_id = ?",
                Integer.class, account);
    }

    private int countAllDetails() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM pending_authorization_detail", Integer.class);
    }

    static List<Map<String, Object>> allDetails(JdbcTemplate jdbc, long account) {
        return jdbc.queryForList("SELECT * FROM pending_authorization_detail WHERE account_id = ? ORDER BY id",
                account);
    }

    private List<Map<String, Object>> allDetails(long account) {
        return allDetails(jdbc, account);
    }

    private Map<String, Object> singleDetail(long account) {
        List<Map<String, Object>> rows = allDetails(account);
        assertThat(rows).as("um detalhe para a conta " + account).hasSize(1);
        return rows.get(0);
    }

    static List<Map<String, Object>> errorLogs(JdbcTemplate jdbc) {
        return jdbc.queryForList("SELECT * FROM error_log ORDER BY id");
    }

    private List<Map<String, Object>> errorLogs() {
        return errorLogs(jdbc);
    }

    static List<Map<String, Object>> errorLogsAt(JdbcTemplate jdbc, String location) {
        return jdbc.queryForList("SELECT * FROM error_log WHERE location_code = ? ORDER BY id", location);
    }

    private List<Map<String, Object>> errorLogsAt(String location) {
        return errorLogsAt(jdbc, location);
    }

    private Map<String, Object> singleErrorLog(String location) {
        List<Map<String, Object>> rows = errorLogsAt(location);
        assertThat(rows).as("um registro de erro " + location + " (todos: " + errorLogs() + ")").hasSize(1);
        return rows.get(0);
    }
}
