// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.authorization.support.ScriptedPaymentTotalsStore;
import com.example.demo.service.PaymentTotalsService;
import com.example.demo.service.PaymentTotalsStore;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 012-totalizacao-de-pagamentos-por-chave (AC-1 a AC-11): a execução em lote lê todos
 * os Registros de pagamento, acumula por chave de 14 caracteres a contagem, os créditos (tipo exatamente "C"), os
 * débitos (qualquer outro tipo) e o líquido, e soma esses acumulados aos Totais de pagamento da chave, ou os cria;
 * não altera os Registros de pagamento, não valida nada, e nas falhas técnicas registra o erro sem a chave nem os
 * valores.
 *
 * <p>Cada teste chama o serviço {@link PaymentTotalsService#run()} e, em AC-8 e AC-10, também o lançador do perfil
 * {@code payment-totals} (o bean que é {@link ApplicationRunner} e {@link ExitCodeGenerator}). O resultado é lido por
 * JDBC nas tabelas {@code payment_totals} (ENT-1), {@code payment_record} (ENT-2) e {@code error_log} (ENT-3). A classe
 * não é transacional: a totalização confirma de verdade.
 *
 * <p>Dados semeados por JDBC, só os fictícios da spec: as chaves "FUNC0001202603", "FUNC0002202603" e
 * "FUNC0003202603" e os valores de cada critério, na ordem do critério.
 *
 * <p>Substituto ({@code @Primary}, plano D-7): {@link ScriptedPaymentTotalsStore}, que delega ao adaptador real (bean
 * {@code jpaPaymentTotalsStore}), falha uma vez quando o teste manda, conta as chamadas e guarda a ordem das chaves
 * gravadas.
 *
 * <p>Contrato do Registro de erro (plano, "Data model"): T001 (falha de leitura) e T002 (falha de gravação de uma
 * chave), ambos {@code CRITICAL}/{@code DB}, com {@code error_code_1} = SQLState e classes da falha, nunca a mensagem;
 * {@code event_key} sempre vazio; {@code error_code_2} = {@code records_read=<n>} no T001 e vazio no T002.
 */
@SpringBootTest
@ActiveProfiles({"test", "payment-totals"})
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        PaymentTotalsAcceptanceTest.PaymentTotalsSupportConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class PaymentTotalsAcceptanceTest {

    /** Porta da totalização roteirizável. */
    @TestConfiguration(proxyBeanMethods = false)
    static class PaymentTotalsSupportConfiguration {

        @Bean
        @Primary
        ScriptedPaymentTotalsStore scriptedPaymentTotalsStore(
                @Qualifier(ScriptedPaymentTotalsStore.DELEGATE_BEAN_NAME) PaymentTotalsStore jpaPaymentTotalsStore) {
            return new ScriptedPaymentTotalsStore(jpaPaymentTotalsStore);
        }
    }

    private static final int RC_NORMAL = 0;
    private static final int RC_ABEND = 16;

    private static final String KEY_1 = "FUNC0001202603";
    private static final String KEY_2 = "FUNC0002202603";
    private static final String KEY_3 = "FUNC0003202603";

    // Registro de erro (plano, "Data model")
    private static final String T001 = "T001";
    private static final String T002 = "T002";
    private static final String MSG_T001 = "PAYMENT RECORD READ FAILED";
    private static final String MSG_T002 = "PAYMENT TOTALS WRITE FAILED";

    @Autowired
    PaymentTotalsService service;

    @Autowired
    ScriptedPaymentTotalsStore store;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationContext context;

    @BeforeEach
    void cleanState() {
        resetScenario();
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado três registros de pagamento da chave "FUNC0001202603", de tipo "C" e valor 100,00, de tipo "D"
     * e valor 30,00 e de tipo "C" e valor 20,00, e nenhum Totais de pagamento dessa chave, quando a totalização é
     * executada, então é criado o Totais de pagamento da chave "FUNC0001202603" com contagem 3, total de créditos
     * 120,00, total de débitos 30,00 e líquido 90,00.
     */
    @Test
    @DisplayName("AC-1 cria os totais da chave com contagem, créditos, débitos e líquido")
    void test_ac1_cria_totais_da_chave_com_contagem_creditos_debitos_e_liquido() {
        // Dado
        seedRecordsOfAc1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_NORMAL);
        assertThat(totalsKeys()).as("um único Totais de pagamento, o da chave").containsExactly(KEY_1);
        assertTotals(KEY_1, 3, "120.00", "30.00", "90.00");
        assertThat(errorRows()).as("nada no Registro de erro").isEmpty();
    }

    /**
     * AC-2 (US-1) Dado quatro registros de pagamento da chave "FUNC0002202603", de tipos "D" (10,00), "X" (5,00), em
     * branco (2,00) e "c" minúsculo (1,00), e nenhum Totais de pagamento dessa chave, quando a totalização é
     * executada, então os quatro contam como débito: é criado o Totais de pagamento da chave com contagem 4, total de
     * créditos 0,00, total de débitos 18,00 e líquido -18,00.
     */
    @Test
    @DisplayName("AC-2 tipo diferente de C maiúsculo conta como débito")
    void test_ac2_tipo_diferente_de_C_maiusculo_conta_como_debito() {
        // Dado
        seedRecord(KEY_2, "D", "10.00");
        seedRecord(KEY_2, "X", "5.00");
        seedRecord(KEY_2, " ", "2.00");
        seedRecord(KEY_2, "c", "1.00");

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(totalsKeys()).containsExactly(KEY_2);
        assertTotals(KEY_2, 4, "0.00", "18.00", "-18.00");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-3 (US-1) Dado, nesta ordem, um registro da chave "FUNC0001202603" de tipo "C" e valor 50,00, um da chave
     * "FUNC0002202603" de tipo "D" e valor 20,00 e um da chave "FUNC0001202603" de tipo "D" e valor 10,00, e nenhum
     * Totais de pagamento, quando a totalização é executada, então a chave "FUNC0001202603" fica com contagem 2,
     * créditos 50,00, débitos 10,00 e líquido 40,00, e a chave "FUNC0002202603" com contagem 1, créditos 0,00, débitos
     * 20,00 e líquido -20,00: cada registro entra só nos totais da sua chave, qualquer que seja a ordem.
     */
    @Test
    @DisplayName("AC-3 cada registro entra só nos totais da sua chave, qualquer que seja a ordem")
    void test_ac3_cada_registro_entra_so_nos_totais_da_sua_chave() {
        // Dado
        seedRecordsOfAc3();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(totalsKeys()).containsExactly(KEY_1, KEY_2);
        assertTotals(KEY_1, 2, "50.00", "10.00", "40.00");
        assertTotals(KEY_2, 1, "0.00", "20.00", "-20.00");
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-2

    /**
     * AC-4 (US-2) Dado o Totais de pagamento da chave "FUNC0001202603" com contagem 5, créditos 200,00, débitos 50,00
     * e líquido 150,00, e os três registros de pagamento da AC-1, quando a totalização é executada, então o Totais de
     * pagamento da chave passa a ter contagem 8, créditos 320,00, débitos 80,00 e líquido 240,00, e nenhum outro
     * Totais de pagamento é criado para essa chave.
     */
    @Test
    @DisplayName("AC-4 soma aos totais existentes sem criar outro")
    void test_ac4_soma_aos_totais_existentes_sem_criar_outro() {
        // Dado
        seedTotals(KEY_1, 5, "200.00", "50.00", "150.00");
        seedRecordsOfAc1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(countTotalsOf(KEY_1)).as("um único Totais de pagamento da chave").isEqualTo(1);
        assertThat(totalsKeys()).containsExactly(KEY_1);
        assertTotals(KEY_1, 8, "320.00", "80.00", "240.00");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-5 (US-2) Dado o Totais de pagamento da chave "FUNC0003202603" com contagem 3, créditos 30,00, débitos 0,00 e
     * líquido 30,00, e nenhum registro de pagamento dessa chave, quando a totalização é executada com os registros da
     * AC-1, então o Totais de pagamento da chave "FUNC0003202603" continua com os mesmos valores.
     */
    @Test
    @DisplayName("AC-5 a chave sem registros mantém os totais")
    void test_ac5_chave_sem_registros_mantem_os_totais() {
        // Dado
        seedTotals(KEY_3, 3, "30.00", "0.00", "30.00");
        seedRecordsOfAc1();
        Map<String, Object> key3Before = totalsRow(KEY_3);

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(totalsRow(KEY_3)).as("FUNC0003202603 igual ao semeado, coluna a coluna").isEqualTo(key3Before);
        assertTotals(KEY_3, 3, "30.00", "0.00", "30.00");
        assertTotals(KEY_1, 3, "120.00", "30.00", "90.00");
        assertThat(totalsKeys()).containsExactly(KEY_1, KEY_3);
    }

    // =================================================================== US-3

    /**
     * AC-6 (US-3) Dado a execução da AC-4, quando a totalização termina, então os três registros de pagamento da chave
     * "FUNC0001202603" continuam existindo com a mesma chave, o mesmo tipo e o mesmo valor, sob o Totais de pagamento
     * da sua chave; nenhum registro de pagamento é criado, excluído, dividido, juntado ou passado para outra chave.
     */
    @Test
    @DisplayName("AC-6 os registros de pagamento continuam como estavam, sob o Totais da sua chave")
    void test_ac6_registros_de_pagamento_continuam_como_estavam() {
        // Dado: o cenário da AC-4
        seedTotals(KEY_1, 5, "200.00", "50.00", "150.00");
        seedRecordsOfAc1();
        List<Map<String, Object>> recordsBefore = recordRows();
        assertThat(recordsBefore).as("os três registros semeados").hasSize(3);

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(count("payment_record")).as("nenhum registro criado nem excluído").isEqualTo(3);
        assertThat(recordRows()).as("id, chave, tipo e valor de cada registro, coluna a coluna")
                .isEqualTo(recordsBefore);
        for (Map<String, Object> record : recordRows()) {
            String key = text(record, "payment_key");
            assertThat(key).as("a mesma chave").isEqualTo(KEY_1);
            assertThat(countTotalsOf(key)).as("o registro fica sob o Totais da sua chave").isEqualTo(1);
        }
        assertTotals(KEY_1, 8, "320.00", "80.00", "240.00");
    }

    /**
     * AC-7 (US-3) Dado o Totais de pagamento da chave "FUNC0001202603" com contagem 0, créditos 100,00, débitos 40,00
     * e líquido 0,00 (o líquido não é créditos menos débitos), e dois registros dessa chave de tipo "C", um de valor
     * 0,00 e outro de valor 10,00, quando a totalização é executada, então o Totais de pagamento passa a ter contagem
     * 2, créditos 110,00, débitos 40,00 e líquido 10,00: nenhum registro é rejeitado, nenhum total é corrigido e
     * nenhum aviso é registrado.
     */
    @Test
    @DisplayName("AC-7 sem validação: soma o valor zero e não corrige os totais")
    void test_ac7_sem_validacao_soma_valor_zero_e_nao_corrige_totais() {
        // Dado
        seedTotals(KEY_1, 0, "100.00", "40.00", "0.00");
        seedRecord(KEY_1, "C", "0.00");
        seedRecord(KEY_1, "C", "10.00");
        List<Map<String, Object>> recordsBefore = recordRows();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertTotals(KEY_1, 2, "110.00", "40.00", "10.00");
        assertThat(recordRows()).as("nenhum registro rejeitado nem corrigido").isEqualTo(recordsBefore);
        assertThat(errorRows()).as("nenhum aviso registrado").isEmpty();
    }

    /**
     * AC-8 (US-1) Dado nenhum registro de pagamento e o Totais de pagamento da chave "FUNC0003202603" da AC-5, quando a
     * totalização é executada, então nenhum Totais de pagamento é criado nem alterado e a execução termina
     * normalmente.
     */
    @Test
    @DisplayName("AC-8 sem registros termina normalmente sem gravar, também pelo lançador")
    void test_ac8_sem_registros_termina_normalmente_sem_gravar() throws Exception {
        // Dado
        seedTotals(KEY_3, 3, "30.00", "0.00", "30.00");
        List<Map<String, Object>> totalsBefore = totalsRows();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_NORMAL);
        assertThat(totalsRows()).as("nenhum Totais criado nem alterado").isEqualTo(totalsBefore);
        assertThat(errorRows()).isEmpty();
        assertThat(store.addTotalsCalls()).as("nenhuma gravação de totais").isZero();

        // Dado / Quando: o mesmo cenário pelo lançador do perfil payment-totals
        resetScenario();
        seedTotals(KEY_3, 3, "30.00", "0.00", "30.00");
        totalsBefore = totalsRows();
        int exitCode = runThroughLauncher();

        // Então
        assertThat(exitCode).as("código de saída do lançador").isEqualTo(RC_NORMAL);
        assertThat(totalsRows()).isEqualTo(totalsBefore);
        assertThat(errorRows()).isEmpty();
        assertThat(store.addTotalsCalls()).isZero();
    }

    /**
     * AC-9 (US-2) Dado os registros de pagamento da AC-3, quando a gravação dos totais da chave "FUNC0001202603" falha
     * por motivo técnico, então a totalização registra um erro com a descrição técnica da falha, sem a chave nem os
     * valores, o Totais de pagamento da chave "FUNC0001202603" fica como estava antes da execução (nenhum dos quatro
     * totais muda), os totais da chave "FUNC0002202603" são gravados e a execução termina normalmente.
     */
    @Test
    @DisplayName("AC-9 falha na gravação de uma chave registra o erro, desfaz a chave e segue")
    void test_ac9_falha_na_gravacao_de_uma_chave_registra_erro_e_segue(CapturedOutput output) {
        // Dado: sem Totais anterior
        seedRecordsOfAc3();
        store.failAddTotals(KEY_1);
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_NORMAL);
        assertThat(store.addTotalsKeys()).as("FUNC0002202603 gravada depois da falha de FUNC0001202603")
                .containsExactly(KEY_1, KEY_2);
        assertThat(countTotalsOf(KEY_1)).as("FUNC0001202603 continua sem Totais").isZero();
        assertTotals(KEY_2, 1, "0.00", "20.00", "-20.00");
        assertPaymentFailure(T002, MSG_T002, null);
        assertLogWithoutKeys(output, logStart);

        // Dado: variante com o Totais de FUNC0001202603 semeado
        resetScenario();
        seedTotals(KEY_1, 5, "200.00", "50.00", "150.00");
        seedRecordsOfAc3();
        Map<String, Object> key1Before = totalsRow(KEY_1);
        store.failAddTotals(KEY_1);
        logStart = output.getAll().length();

        // Quando
        returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(store.addTotalsKeys()).containsExactly(KEY_1, KEY_2);
        assertThat(totalsRow(KEY_1)).as("nenhum dos quatro totais de FUNC0001202603 muda").isEqualTo(key1Before);
        assertTotals(KEY_1, 5, "200.00", "50.00", "150.00");
        assertTotals(KEY_2, 1, "0.00", "20.00", "-20.00");
        assertPaymentFailure(T002, MSG_T002, null);
        assertLogWithoutKeys(output, logStart);
    }

    /**
     * AC-10 (US-1) Dado os registros de pagamento da AC-3, quando a leitura do segundo registro falha por motivo
     * técnico, então a totalização registra um erro com a descrição técnica da falha e o total de registros lidos
     * (1), sem a chave, nenhum Totais de pagamento é criado nem alterado e a execução termina com erro, com código de
     * retorno 16.
     */
    @Test
    @DisplayName("AC-10 falha na leitura registra o erro, não grava e retorna 16, também pelo lançador")
    void test_ac10_falha_na_leitura_registra_erro_nao_grava_e_retorna_16(CapturedOutput output) throws Exception {
        // Dado
        seedRecordsOfAc3();
        store.failReadAtCall(2);
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_ABEND);
        assertThat(count("payment_totals")).as("nenhum Totais criado").isZero();
        assertThat(store.addTotalsCalls()).as("nenhuma gravação de totais").isZero();
        assertPaymentFailure(T001, MSG_T001, "records_read=1");
        assertLogWithoutKeys(output, logStart);

        // Dado / Quando: o mesmo cenário pelo lançador do perfil payment-totals
        resetScenario();
        seedRecordsOfAc3();
        store.failReadAtCall(2);
        logStart = output.getAll().length();
        int exitCode = runThroughLauncher();

        // Então
        assertThat(exitCode).as("código de saída do lançador").isEqualTo(RC_ABEND);
        assertThat(count("payment_totals")).isZero();
        assertThat(store.addTotalsCalls()).isZero();
        assertPaymentFailure(T001, MSG_T001, "records_read=1");
        assertLogWithoutKeys(output, logStart);
    }

    /**
     * AC-11 (US-2) Dado o Totais de pagamento da chave "FUNC0001202603" criado na AC-1 (contagem 3, créditos 120,00,
     * débitos 30,00 e líquido 90,00) e os mesmos três registros de pagamento da AC-1 ainda existentes no sistema,
     * quando a totalização é executada de novo, então os três registros são somados outra vez e o Totais de pagamento
     * da chave passa a ter contagem 6, créditos 240,00, débitos 60,00 e líquido 180,00.
     */
    @Test
    @DisplayName("AC-11 a nova execução soma os mesmos registros de novo")
    void test_ac11_nova_execucao_soma_os_mesmos_registros_de_novo() {
        // Dado: a execução da AC-1
        seedRecordsOfAc1();
        int firstReturnCode = service.run();
        assertThat(firstReturnCode).isEqualTo(RC_NORMAL);
        assertTotals(KEY_1, 3, "120.00", "30.00", "90.00");
        assertThat(count("payment_record")).as("os três registros ainda existem").isEqualTo(3);

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(countTotalsOf(KEY_1)).isEqualTo(1);
        assertTotals(KEY_1, 6, "240.00", "60.00", "180.00");
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== apoio: verificações

    private void assertTotals(String paymentKey, long totalCount, String creditAmount, String debitAmount,
            String netAmount) {
        Map<String, Object> totals = totalsRow(paymentKey);
        assertThat(totals).as("o Totais de pagamento da chave %s", paymentKey).isNotNull();
        assertThat(((Number) totals.get("total_count")).longValue()).as("%s: contagem", paymentKey)
                .isEqualTo(totalCount);
        assertThat(decimal(totals, "credit_amount")).as("%s: total de créditos", paymentKey)
                .isEqualByComparingTo(creditAmount);
        assertThat(decimal(totals, "debit_amount")).as("%s: total de débitos", paymentKey)
                .isEqualByComparingTo(debitAmount);
        assertThat(decimal(totals, "net_amount")).as("%s: líquido", paymentKey).isEqualByComparingTo(netAmount);
    }

    /**
     * Uma falha (BR-6, BR-7, NFR-3): exatamente um erro crítico com o código dado; a descrição técnica traz o SQLState
     * e a classe da falha simulada, nunca a mensagem; nenhuma coluna traz a chave, os valores nem a mensagem da
     * exceção.
     */
    private void assertPaymentFailure(String locationCode, String catalogMessage, String errorCode2) {
        List<Map<String, Object>> errors = errorRows();
        assertThat(errors).as("exatamente um erro (%s)", locationCode).hasSize(1);

        Map<String, Object> error = errors.get(0);
        assertThat(text(error, "location_code")).isEqualTo(locationCode);
        assertThat(text(error, "level")).isEqualTo("CRITICAL");
        assertThat(text(error, "subsystem")).isEqualTo("DB");
        assertThat(text(error, "message")).isEqualTo(catalogMessage);
        assertThat(text(error, "event_key")).as("event_key vazio: sem a chave").isNullOrEmpty();
        assertThat(text(error, "error_code_1")).as("descrição técnica da falha").isNotNull()
                .contains(ScriptedPaymentTotalsStore.SCRIPTED_EXCEPTION_CLASS)
                .contains(ScriptedPaymentTotalsStore.SCRIPTED_SQL_STATE);
        if (errorCode2 == null) {
            assertThat(text(error, "error_code_2")).as("error_code_2").isNullOrEmpty();
        } else {
            assertThat(text(error, "error_code_2")).as("total de registros lidos").isEqualTo(errorCode2);
        }

        String allColumns = errors.toString();
        assertThat(allColumns).as("sem as chaves").doesNotContain(KEY_1).doesNotContain(KEY_2).doesNotContain(KEY_3);
        assertThat(allColumns).as("sem os valores")
                .doesNotContain("50.00").doesNotContain("20.00").doesNotContain("10.00")
                .doesNotContain(ScriptedPaymentTotalsStore.SCRIPTED_AMOUNT);
        assertThat(allColumns).as("sem a mensagem da exceção").doesNotContain("roteirizada")
                .doesNotContain(ScriptedPaymentTotalsStore.SCRIPTED_FAILURE_MESSAGE);
    }

    /** O log escrito desde {@code logStart} não traz as chaves nem a mensagem da exceção simulada (NFR-3). */
    private static void assertLogWithoutKeys(CapturedOutput output, int logStart) {
        String log = output.getAll().substring(logStart);
        assertThat(log).as("log da aplicação sem as chaves").doesNotContain(KEY_1).doesNotContain(KEY_2)
                .doesNotContain(KEY_3);
        assertThat(log).as("log da aplicação sem a mensagem da exceção")
                .doesNotContain(ScriptedPaymentTotalsStore.SCRIPTED_FAILURE_MESSAGE);
    }

    // =================================================================== apoio: execução

    /** Roda a totalização pelo lançador do perfil payment-totals (o bean que é ApplicationRunner e ExitCodeGenerator). */
    private int runThroughLauncher() throws Exception {
        List<ApplicationRunner> launchers = context.getBeansOfType(ApplicationRunner.class).values().stream()
                .filter(ExitCodeGenerator.class::isInstance).toList();
        assertThat(launchers).as("o lançador do perfil payment-totals (ApplicationRunner e ExitCodeGenerator)")
                .hasSize(1);
        ApplicationRunner launcher = launchers.get(0);
        launcher.run(new DefaultApplicationArguments());
        return ((ExitCodeGenerator) launcher).getExitCode();
    }

    /** Tabelas vazias, roteiro e contagens do substituto zerados. */
    private void resetScenario() {
        jdbc.update("DELETE FROM error_log");
        jdbc.update("DELETE FROM payment_record");
        jdbc.update("DELETE FROM payment_totals");
        store.reset();
    }

    // =================================================================== apoio: dados

    /** Os três registros da AC-1, da chave FUNC0001202603: C 100,00, D 30,00 e C 20,00. */
    private void seedRecordsOfAc1() {
        seedRecord(KEY_1, "C", "100.00");
        seedRecord(KEY_1, "D", "30.00");
        seedRecord(KEY_1, "C", "20.00");
    }

    /** Os três registros da AC-3, nesta ordem: FUNC0001202603 C 50,00, FUNC0002202603 D 20,00, FUNC0001202603 D 10,00. */
    private void seedRecordsOfAc3() {
        seedRecord(KEY_1, "C", "50.00");
        seedRecord(KEY_2, "D", "20.00");
        seedRecord(KEY_1, "D", "10.00");
    }

    private void seedRecord(String paymentKey, String transactionType, String transactionAmount) {
        jdbc.update("INSERT INTO payment_record (payment_key, transaction_amount, transaction_type) VALUES (?, ?, ?)",
                paymentKey, new BigDecimal(transactionAmount), transactionType);
    }

    private void seedTotals(String paymentKey, long totalCount, String creditAmount, String debitAmount,
            String netAmount) {
        jdbc.update("INSERT INTO payment_totals (payment_key, total_count, credit_amount, debit_amount, net_amount)"
                + " VALUES (?, ?, ?, ?, ?)", paymentKey, totalCount, new BigDecimal(creditAmount),
                new BigDecimal(debitAmount), new BigDecimal(netAmount));
    }

    // =================================================================== apoio: leitura

    private Map<String, Object> totalsRow(String paymentKey) {
        List<Map<String, Object>> found = rows("SELECT * FROM payment_totals WHERE payment_key = ?", paymentKey);
        return found.isEmpty() ? null : found.get(0);
    }

    private List<Map<String, Object>> totalsRows() {
        return rows("SELECT * FROM payment_totals ORDER BY payment_key");
    }

    private List<String> totalsKeys() {
        return jdbc.queryForList("SELECT payment_key FROM payment_totals ORDER BY payment_key", String.class);
    }

    private int countTotalsOf(String paymentKey) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM payment_totals WHERE payment_key = ?",
                Integer.class, paymentKey);
        return count == null ? 0 : count;
    }

    /** Todas as linhas de {@code payment_record} ({@code id}, chave, tipo e valor), em {@code id} crescente. */
    private List<Map<String, Object>> recordRows() {
        return rows("SELECT id, payment_key, transaction_type, transaction_amount FROM payment_record ORDER BY id");
    }

    private List<Map<String, Object>> errorRows() {
        return rows("SELECT * FROM error_log ORDER BY id");
    }

    private int count(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }

    /** As linhas da consulta, com os nomes das colunas em minúsculas e as datas como {@code java.time}. */
    private List<Map<String, Object>> rows(String sql, Object... args) {
        List<Map<String, Object>> normalized = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(sql, args)) {
            Map<String, Object> copy = new LinkedHashMap<>();
            row.forEach((column, value) -> copy.put(column.toLowerCase(Locale.ROOT), normalize(value)));
            normalized.add(copy);
        }
        return normalized;
    }

    private static Object normalize(Object value) {
        if (value instanceof Timestamp timestamp) {
            return timestamp.toLocalDateTime();
        }
        if (value instanceof Date date) {
            return date.toLocalDate();
        }
        return value;
    }

    private static String text(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? null : value.toString().trim();
    }

    private static BigDecimal decimal(Map<String, Object> row, String column) {
        return (BigDecimal) row.get(column);
    }
}
