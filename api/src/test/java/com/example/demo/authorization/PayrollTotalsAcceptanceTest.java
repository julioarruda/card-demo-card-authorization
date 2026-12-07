// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.authorization.support.ScriptedPayrollTotalsStore;
import com.example.demo.service.PayrollTotalsService;
import com.example.demo.service.PayrollTotalsStore;
import java.math.BigDecimal;
import java.math.RoundingMode;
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
 * Testes de aceitação da feature 013-totalizacao-de-folha-de-pagamento (AC-1 a AC-19): a execução em lote lê os
 * Registros de entrada de folha um a um e grava, para cada chave de funcionário e período, o Resumo de folha (bruto,
 * impostos retidos, deduções, líquido e horas limitadas a 999,99) e um Detalhe de folha por lançamento, na ordem da
 * entrada e numerado a partir de 001, substituindo por inteiro o que a chave já tinha; recusa a chave com mais de 14
 * caracteres e o registro com mais de 999 lançamentos, e nas falhas técnicas registra o erro sem a chave nem os
 * valores.
 *
 * <p>Cada teste chama o serviço {@link PayrollTotalsService#run()} e, em AC-15 e AC-16, também o lançador do perfil
 * {@code payroll-totals} (o bean que é {@link ApplicationRunner} e {@link ExitCodeGenerator}). O resultado é lido por
 * JDBC nas tabelas {@code payroll_input_record} (ENT-1), {@code payroll_input_entry} (ENT-2),
 * {@code payroll_summary} (ENT-3), {@code payroll_detail} (ENT-4) e {@code error_log} (ENT-5). A classe não é
 * transacional: a totalização confirma de verdade.
 *
 * <p>Dados semeados por JDBC, só os fictícios da spec: os registros R1 ("FUNC0001202603") e R2 ("FUNC0002202603") e
 * os registros de cada critério, na ordem do critério, com os lançamentos em {@code position} 1, 2, 3… e os tipos
 * escritos exatamente como na tabela estática ("salário", "bônus"…).
 *
 * <p>Substituto ({@code @Primary}, plano D-7): {@link ScriptedPayrollTotalsStore}, que delega ao adaptador real (bean
 * {@code jpaPayrollTotalsStore}), falha uma vez quando o teste manda, conta as chamadas, guarda o maior {@code limit}
 * pedido aos lançamentos e a ordem das chaves gravadas.
 *
 * <p>Contrato do Registro de erro (plano, "Data model"): F001 (falha de leitura, {@code CRITICAL}/{@code DB}, com
 * {@code error_code_2} = {@code records_read=<n>}), F002 (falha de gravação de uma chave, {@code CRITICAL}/{@code DB}),
 * F003 (chave com mais de 14 caracteres, {@code CRITICAL}/{@code APP}) e F004 (mais de 999 lançamentos,
 * {@code CRITICAL}/{@code APP}); {@code event_key} sempre vazio; em F001 e F002, {@code error_code_1} = SQLState e
 * classes da falha, nunca a mensagem.
 */
@SpringBootTest
@ActiveProfiles({"test", "payroll-totals"})
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        PayrollTotalsAcceptanceTest.PayrollTotalsSupportConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
class PayrollTotalsAcceptanceTest {

    /** Porta da totalização de folha roteirizável. */
    @TestConfiguration(proxyBeanMethods = false)
    static class PayrollTotalsSupportConfiguration {

        @Bean
        @Primary
        ScriptedPayrollTotalsStore scriptedPayrollTotalsStore(
                @Qualifier(ScriptedPayrollTotalsStore.DELEGATE_BEAN_NAME) PayrollTotalsStore jpaPayrollTotalsStore) {
            return new ScriptedPayrollTotalsStore(jpaPayrollTotalsStore);
        }
    }

    private static final int RC_NORMAL = 0;
    private static final int RC_ABEND = 16;

    private static final String KEY_1 = "FUNC0001202603";
    private static final String KEY_2 = "FUNC0002202603";
    private static final String KEY_3 = "FUNC0003202603";
    private static final String KEY_4 = "FUNC0004202603";
    private static final String KEY_5 = "FUNC0005202603";
    private static final String KEY_6 = "FUNC0006202603";
    /** Chave de 14 caracteres com minúsculas, dois espaços e símbolos (AC-8). */
    private static final String KEY_ODD = "ab-01  /2026XY";
    /** Chave de 15 caracteres (AC-9). */
    private static final String KEY_15 = "FUNC00012026031";

    private static final String EMPLOYEE_1 = "FUNC0001";
    private static final String EMPLOYEE_2 = "FUNC0002";
    private static final String PERIOD = "202603";

    // Tipos da tabela estática, exatamente como na spec (DEC-0211)
    private static final String SALARIO = "salário";
    private static final String BONUS = "bônus";
    private static final String HORA_EXTRA = "hora extra";
    private static final String ADICIONAL = "adicional";
    private static final String IMPOSTO_FEDERAL = "imposto federal";
    private static final String IMPOSTO_ESTADUAL = "imposto estadual";
    private static final String IMPOSTO_LOCAL = "imposto local";
    private static final String SEGURIDADE_SOCIAL = "seguridade social";
    private static final String DEDUCAO = "dedução";
    /** Tipo fora da tabela estática (AC-18). */
    private static final String COMISSAO = "comissão";

    /** Como a descrição em branco aparece nas linhas de detalhe comparadas. */
    private static final String BLANK = "[em branco]";

    // Registro de erro (plano, "Data model")
    private static final String F001 = "F001";
    private static final String F002 = "F002";
    private static final String F003 = "F003";
    private static final String F004 = "F004";
    private static final String MSG_F001 = "PAYROLL INPUT READ FAILED";
    private static final String MSG_F002 = "PAYROLL SUMMARY WRITE FAILED";
    private static final String MSG_F003 = "PAYROLL KEY LONGER THAN 14";
    private static final String MSG_F004 = "PAYROLL RECORD OVER 999 ENTRIES";

    /** Lançamentos de R1, nesta ordem. */
    private static final List<Entry> R1_ENTRIES = List.of(
            entry(SALARIO, "3000.00"),
            entry(BONUS, "500.00"),
            entry(HORA_EXTRA, "250.00"),
            entry(ADICIONAL, "100.00"),
            entry(IMPOSTO_FEDERAL, "400.00"),
            entry(IMPOSTO_ESTADUAL, "150.00"),
            entry(IMPOSTO_LOCAL, "50.00"),
            entry(SEGURIDADE_SOCIAL, "300.00"),
            entry(DEDUCAO, "200.00"));

    /** Lançamentos de R2, nesta ordem (também os do 2º registro da AC-19). */
    private static final List<Entry> R2_ENTRIES = List.of(
            entry(SALARIO, "1500.00"),
            entry(IMPOSTO_FEDERAL, "100.00"));

    /** Os 9 detalhes de R1 (AC-10): linha, tipo, valor e descrição. */
    private static final List<String> R1_DETAILS = List.of(
            "001 salário 3000.00 salário",
            "002 bônus 500.00 bônus",
            "003 hora extra 250.00 hora extra",
            "004 adicional 100.00 adicional",
            "005 imposto federal 400.00 imposto federal",
            "006 imposto estadual 150.00 imposto estadual",
            "007 imposto local 50.00 imposto local",
            "008 seguridade social 300.00 seguridade social",
            "009 dedução 200.00 dedução");

    /** Os 2 detalhes de R2 (AC-14, AC-19). */
    private static final List<String> R2_DETAILS = List.of(
            "001 salário 1500.00 salário",
            "002 imposto federal 100.00 imposto federal");

    @Autowired
    PayrollTotalsService service;

    @Autowired
    ScriptedPayrollTotalsStore store;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    ApplicationContext context;

    @BeforeEach
    void cleanState() {
        resetScenario();
    }

    // =================================================================== US-1: totais do resumo

    /**
     * AC-1 (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então é gravado o resumo
     * da chave "FUNC0001202603" com pagamento bruto 3.850,00 (salário 3.000,00 + bônus 500,00 + hora extra 250,00 +
     * adicional 100,00).
     */
    @Test
    @DisplayName("AC-1 bruto é a soma de salário, bônus, hora extra e adicional")
    void test_ac1_bruto_e_soma_de_salario_bonus_hora_extra_e_adicional() {
        // Dado
        seedR1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).as("um único resumo, o da chave").containsExactly(KEY_1);
        assertThat(decimal(summaryRow(KEY_1), "gross_pay")).as("pagamento bruto").isEqualByComparingTo("3850.00");
        assertThat(errorRows()).as("nada no Registro de erro").isEmpty();
    }

    /**
     * AC-2 (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave
     * "FUNC0001202603" tem impostos retidos 900,00 (imposto federal 400,00 + estadual 150,00 + local 50,00 +
     * seguridade social 300,00).
     */
    @Test
    @DisplayName("AC-2 impostos retidos são a soma dos quatro impostos")
    void test_ac2_impostos_retidos_sao_a_soma_dos_quatro_impostos() {
        // Dado
        seedR1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).containsExactly(KEY_1);
        assertThat(decimal(summaryRow(KEY_1), "taxes_withheld")).as("impostos retidos")
                .isEqualByComparingTo("900.00");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-3 (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave
     * "FUNC0001202603" tem deduções 200,00 (o lançamento do tipo dedução) e pagamento líquido 2.750,00 (3.850,00 −
     * 900,00 − 200,00).
     */
    @Test
    @DisplayName("AC-3 deduções e líquido = bruto − impostos − deduções")
    void test_ac3_deducoes_e_liquido_bruto_menos_impostos_e_deducoes() {
        // Dado
        seedR1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).containsExactly(KEY_1);
        Map<String, Object> summary = summaryRow(KEY_1);
        assertThat(decimal(summary, "deductions")).as("deduções").isEqualByComparingTo("200.00");
        assertThat(decimal(summary, "net_pay")).as("pagamento líquido").isEqualByComparingTo("2750.00");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-4 (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o cabeçalho do
     * resumo tem o ID do funcionário "FUNC0001" (8 primeiros caracteres da chave) e o período "202603" (6 últimos),
     * exatamente como estão na entrada, sem nenhuma transformação.
     */
    @Test
    @DisplayName("AC-4 cabeçalho com o ID do funcionário e o período, sem transformação")
    void test_ac4_cabecalho_com_id_do_funcionario_e_periodo_sem_transformacao() {
        // Dado
        seedR1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).containsExactly(KEY_1);
        Map<String, Object> summary = summaryRow(KEY_1);
        assertThat(raw(summary, "employee_id")).as("ID do funcionário, sem transformação").isEqualTo(EMPLOYEE_1);
        assertThat(raw(summary, "pay_period")).as("período, sem transformação").isEqualTo(PERIOD);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-5 (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave
     * "FUNC0001202603" tem horas trabalhadas 170,50 (160,00 regulares + 10,50 extras).
     */
    @Test
    @DisplayName("AC-5 horas trabalhadas são regulares mais extras")
    void test_ac5_horas_trabalhadas_sao_regulares_mais_extras() {
        // Dado
        seedR1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).containsExactly(KEY_1);
        assertThat(decimal(summaryRow(KEY_1), "hours_worked")).as("horas trabalhadas")
                .isEqualByComparingTo("170.50");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-6 (US-1) Dado o registro R1 com horas regulares 900,00 e horas extras 150,00, quando a totalização de folha
     * é executada, então o resumo da chave tem horas trabalhadas 999,99, nenhum aviso é registrado, e o bruto, os
     * impostos, as deduções e o líquido são os mesmos da AC-1 à AC-3.
     */
    @Test
    @DisplayName("AC-6 horas acima de 999,99 passam a 999,99, sem aviso")
    void test_ac6_horas_acima_de_999_99_passam_a_999_99_sem_aviso() {
        // Dado
        seedInput(KEY_1, "900.00", "150.00", R1_ENTRIES);

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).containsExactly(KEY_1);
        assertThat(decimal(summaryRow(KEY_1), "hours_worked")).as("horas limitadas a 999,99")
                .isEqualByComparingTo("999.99");
        assertTotals(KEY_1, "3850.00", "900.00", "200.00", "2750.00");
        assertThat(errorRows()).as("nenhum aviso registrado").isEmpty();
    }

    /**
     * AC-7 (US-1) Dado um registro de entrada da chave "FUNC0003202603" com os lançamentos salário 1.000,00, bônus
     * −100,00, imposto federal 200,00 e dedução 900,00, quando a totalização de folha é executada, então o resumo da
     * chave tem bruto 900,00, impostos 200,00, deduções 900,00 e líquido −200,00, e nenhum registro é rejeitado,
     * nenhum valor é corrigido e nenhum aviso é registrado.
     */
    @Test
    @DisplayName("AC-7 valores negativos sem recusa nem correção, e líquido negativo")
    void test_ac7_valores_negativos_sem_recusa_nem_correcao_e_liquido_negativo() {
        // Dado
        seedInput(KEY_3, "0.00", "0.00", List.of(
                entry(SALARIO, "1000.00"),
                entry(BONUS, "-100.00"),
                entry(IMPOSTO_FEDERAL, "200.00"),
                entry(DEDUCAO, "900.00")));
        List<Map<String, Object>> entriesBefore = inputEntryRows();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).as("o registro não é rejeitado").containsExactly(KEY_3);
        assertTotals(KEY_3, "900.00", "200.00", "900.00", "-200.00");
        assertThat(detailLines(KEY_3)).as("os detalhes com os valores como vieram, inclusive o negativo")
                .containsExactly(
                        "001 salário 1000.00 salário",
                        "002 bônus -100.00 bônus",
                        "003 imposto federal 200.00 imposto federal",
                        "004 dedução 900.00 dedução");
        assertThat(inputEntryRows()).as("nenhum lançamento de entrada corrigido").isEqualTo(entriesBefore);
        assertThat(errorRows()).as("nenhum aviso nem erro registrado").isEmpty();
    }

    /**
     * AC-8 (US-1) Dado o registro R1 com a chave "ab-01  /2026XY" (14 caracteres, com letras minúsculas, espaços e
     * símbolos) no lugar de "FUNC0001202603", quando a totalização de folha é executada, então o registro é processado
     * como os demais: o resumo da chave "ab-01  /2026XY" tem os valores da AC-1 à AC-5, com o ID do funcionário
     * "ab-01  /" e o período "2026XY".
     */
    @Test
    @DisplayName("AC-8 chave de 14 caracteres com símbolos é processada como está")
    void test_ac8_chave_de_14_caracteres_com_simbolos_e_processada_como_esta() {
        // Dado
        seedInput(KEY_ODD, "160.00", "10.50", R1_ENTRIES);

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).as("a chave gravada exatamente como veio").containsExactly(KEY_ODD);
        Map<String, Object> summary = summaryRow(KEY_ODD);
        assertThat(summary).as("o resumo da chave \"ab-01  /2026XY\"").isNotNull();
        assertThat(raw(summary, "employee_id")).as("ID do funcionário").isEqualTo("ab-01  /");
        assertThat(raw(summary, "pay_period")).as("período").isEqualTo("2026XY");
        assertTotals(KEY_ODD, "3850.00", "900.00", "200.00", "2750.00");
        assertThat(decimal(summary, "hours_worked")).as("horas trabalhadas").isEqualByComparingTo("170.50");
        assertThat(detailLines(KEY_ODD)).containsExactlyElementsOf(R1_DETAILS);
        assertDetailsBelongTo(KEY_ODD, "ab-01  /", "2026XY");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-9 (US-1) Dado, nesta ordem, um registro de entrada com a chave de 15 caracteres "FUNC00012026031" e o
     * registro R2, quando a totalização de folha é executada, então nenhum resumo nem detalhe é gravado para o
     * registro de chave de 15 caracteres, é registrado um erro de validação sem a chave, o resumo e os detalhes de R2
     * são gravados e a execução termina normalmente.
     */
    @Test
    @DisplayName("AC-9 chave de 15 caracteres é recusada com erro e a execução segue")
    void test_ac9_chave_de_15_caracteres_e_recusada_com_erro_e_a_execucao_segue(CapturedOutput output) {
        // Dado
        seedInput(KEY_15, "160.00", "10.50", R1_ENTRIES);
        seedR2();
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("a execução termina normalmente").isEqualTo(RC_NORMAL);
        assertThat(countLike("payroll_summary", EMPLOYEE_1 + "%")).as("nenhum resumo da chave de 15 caracteres")
                .isZero();
        assertThat(countLike("payroll_detail", EMPLOYEE_1 + "%")).as("nenhum detalhe da chave de 15 caracteres")
                .isZero();
        assertThat(summaryKeys()).as("só o resumo de R2").containsExactly(KEY_2);
        assertTotals(KEY_2, "1500.00", "100.00", "0.00", "1400.00");
        assertThat(detailLines(KEY_2)).containsExactlyElementsOf(R2_DETAILS);
        assertSingleError(F003, MSG_F003, "APP", false, null, KEY_15, EMPLOYEE_1, KEY_2, EMPLOYEE_2);
        assertLogWithout(output, logStart, KEY_15, EMPLOYEE_1);
    }

    /**
     * AC-14 (US-1) Dado os registros de entrada R1 e R2, nesta ordem, quando a totalização de folha é executada,
     * então o resumo da chave "FUNC0002202603" tem bruto 1.500,00, impostos 100,00, deduções 0,00, líquido 1.400,00 e
     * horas 100,00, sem nenhum valor de R1, e os seus 2 detalhes são numerados 001 e 002.
     */
    @Test
    @DisplayName("AC-14 o resumo de cada registro começa zerado")
    void test_ac14_resumo_de_cada_registro_comeca_zerado() {
        // Dado
        seedR1();
        seedR2();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).containsExactly(KEY_1, KEY_2);
        assertTotals(KEY_2, "1500.00", "100.00", "0.00", "1400.00");
        assertThat(decimal(summaryRow(KEY_2), "hours_worked")).as("horas de R2").isEqualByComparingTo("100.00");
        assertThat(detailLines(KEY_2)).as("os 2 detalhes de R2, numerados 001 e 002")
                .containsExactlyElementsOf(R2_DETAILS);
        assertDetailsBelongTo(KEY_2, EMPLOYEE_2, PERIOD);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-15 (US-1) Dado nenhum registro de entrada de folha e o resumo da chave "FUNC0001202603" gravado numa execução
     * anterior, quando a totalização de folha é executada, então nenhum resumo nem detalhe é criado, alterado ou
     * excluído e a execução termina normalmente.
     */
    @Test
    @DisplayName("AC-15 sem registros nada muda e termina normalmente, também pelo lançador")
    void test_ac15_sem_registros_nada_muda_e_termina_normalmente() throws Exception {
        // Dado
        seedPreviousSummaryOfKey1();
        List<Map<String, Object>> summariesBefore = summaryRows();
        List<Map<String, Object>> detailsBefore = detailRows();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_NORMAL);
        assertThat(summaryRows()).as("nenhum resumo criado, alterado ou excluído").isEqualTo(summariesBefore);
        assertThat(detailRows()).as("nenhum detalhe criado, alterado ou excluído").isEqualTo(detailsBefore);
        assertThat(store.replaceSummaryCalls()).as("nenhuma gravação de resumo").isZero();
        assertThat(errorRows()).isEmpty();

        // Dado / Quando: o mesmo cenário pelo lançador do perfil payroll-totals
        resetScenario();
        seedPreviousSummaryOfKey1();
        summariesBefore = summaryRows();
        detailsBefore = detailRows();
        int exitCode = runThroughLauncher();

        // Então
        assertThat(exitCode).as("código de saída do lançador").isEqualTo(RC_NORMAL);
        assertThat(summaryRows()).isEqualTo(summariesBefore);
        assertThat(detailRows()).isEqualTo(detailsBefore);
        assertThat(store.replaceSummaryCalls()).isZero();
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-2: detalhes

    /**
     * AC-10 (US-2) Dado o registro de entrada R1, quando a totalização de folha é executada, então são gravados 9
     * detalhes do resumo da chave "FUNC0001202603", numerados de 001 a 009 na ordem dos lançamentos da entrada (001
     * salário 3.000,00 … 009 dedução 200,00), cada um com o ID do funcionário "FUNC0001", o período "202603", o tipo
     * de pagamento e o valor do lançamento sem alteração, e a descrição do tipo dada pela tabela estática de tipos de
     * pagamento, que é o nome do tipo (por exemplo, 001 com a descrição "salário").
     */
    @Test
    @DisplayName("AC-10 um detalhe por lançamento, numerado de 001, na ordem da entrada")
    void test_ac10_um_detalhe_por_lancamento_numerado_de_001_na_ordem_da_entrada() {
        // Dado
        seedR1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailLines(KEY_1)).as("9 detalhes: linha, tipo, valor e descrição")
                .containsExactlyElementsOf(R1_DETAILS);
        assertDetailsBelongTo(KEY_1, EMPLOYEE_1, PERIOD);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-11 (US-2) Dado um registro de entrada da chave "FUNC0004202603" com os lançamentos, nesta ordem, bônus 100,00;
     * salário 2.000,00; bônus 0,00; imposto federal 300,00, quando a totalização de folha é executada, então são
     * gravados 4 detalhes: 001 bônus 100,00; 002 salário 2.000,00; 003 bônus 0,00; 004 imposto federal 300,00, sem
     * ordenar por tipo nem por valor, sem juntar os dois bônus e sem omitir o lançamento de valor zero.
     */
    @Test
    @DisplayName("AC-11 detalhes sem ordenar, juntar nem omitir o valor zero")
    void test_ac11_detalhes_sem_ordenar_juntar_nem_omitir_valor_zero() {
        // Dado
        seedInput(KEY_4, "0.00", "0.00", List.of(
                entry(BONUS, "100.00"),
                entry(SALARIO, "2000.00"),
                entry(BONUS, "0.00"),
                entry(IMPOSTO_FEDERAL, "300.00")));

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailLines(KEY_4)).containsExactly(
                "001 bônus 100.00 bônus",
                "002 salário 2000.00 salário",
                "003 bônus 0.00 bônus",
                "004 imposto federal 300.00 imposto federal");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-12 (US-2) Dado, nesta ordem, um registro de entrada da chave "FUNC0005202603" com 1.000 lançamentos e o
     * registro R2, quando a totalização de folha é executada, então nenhum resumo nem detalhe é gravado para a chave
     * "FUNC0005202603", é registrado um erro sem a chave informando que o registro passa de 999 lançamentos, o resumo
     * e os detalhes de R2 são gravados e a execução termina normalmente.
     */
    @Test
    @DisplayName("AC-12 registro com mais de 999 lançamentos é recusado e a execução segue")
    void test_ac12_registro_com_mais_de_999_lancamentos_e_recusado_e_a_execucao_segue(CapturedOutput output) {
        // Dado
        List<Entry> thousandEntries = new ArrayList<>();
        for (int i = 0; i < 1000; i++) {
            thousandEntries.add(entry(SALARIO, "1.00"));
        }
        seedInput(KEY_5, "160.00", "0.00", thousandEntries);
        seedR2();
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("a execução termina normalmente").isEqualTo(RC_NORMAL);
        assertThat(summaryRow(KEY_5)).as("nenhum resumo de FUNC0005202603").isNull();
        assertThat(detailLines(KEY_5)).as("nenhum detalhe de FUNC0005202603").isEmpty();
        assertThat(summaryKeys()).as("só o resumo de R2").containsExactly(KEY_2);
        assertTotals(KEY_2, "1500.00", "100.00", "0.00", "1400.00");
        assertThat(detailLines(KEY_2)).containsExactlyElementsOf(R2_DETAILS);
        assertSingleError(F004, MSG_F004, "APP", false, null, KEY_5, "FUNC0005", KEY_2, EMPLOYEE_2);
        assertThat(store.maxReadEntriesLimit()).as("a leitura de lançamentos pediu no máximo 1.000")
                .isLessThanOrEqualTo(1000);
        assertLogWithout(output, logStart, KEY_5, "FUNC0005");
    }

    /**
     * AC-18 (US-2) Dado um registro de entrada da chave "FUNC0006202603" com os lançamentos, nesta ordem, salário
     * 1.000,00; comissão 50,00 (tipo que não está na tabela estática de tipos de pagamento); imposto federal 100,00,
     * quando a totalização de folha é executada, então são gravados 3 detalhes: 001 salário 1.000,00; 002 comissão
     * 50,00 com descrição em branco; 003 imposto federal 100,00, e o resumo da chave tem bruto 1.000,00, impostos
     * 100,00, deduções 0,00 e líquido 900,00, sem nenhum registro recusado nem erro registrado.
     */
    @Test
    @DisplayName("AC-18 tipo fora da tabela vira detalhe com descrição em branco")
    void test_ac18_tipo_fora_da_tabela_vira_detalhe_com_descricao_em_branco() {
        // Dado
        seedInput(KEY_6, "0.00", "0.00", List.of(
                entry(SALARIO, "1000.00"),
                entry(COMISSAO, "50.00"),
                entry(IMPOSTO_FEDERAL, "100.00")));

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailLines(KEY_6)).containsExactly(
                "001 salário 1000.00 salário",
                "002 comissão 50.00 " + BLANK,
                "003 imposto federal 100.00 imposto federal");
        assertTotals(KEY_6, "1000.00", "100.00", "0.00", "900.00");
        assertThat(errorRows()).as("nenhum registro recusado nem erro registrado").isEmpty();
    }

    // =================================================================== US-3: substituição e falhas

    /**
     * AC-13 (US-3) Dado o resumo da chave "FUNC0001202603" já gravado com bruto 9.999,00, impostos 1.000,00, deduções
     * 0,00, líquido 8.999,00, horas 50,00 e 12 detalhes numerados de 001 a 012, e o registro de entrada R1, quando a
     * totalização de folha é executada, então o resumo da chave passa a ter exatamente os valores da AC-1 à AC-5 (nada
     * é somado aos valores anteriores) e a chave passa a ter só os 9 detalhes da AC-10.
     */
    @Test
    @DisplayName("AC-13 nova execução substitui o resumo e os detalhes da chave")
    void test_ac13_nova_execucao_substitui_resumo_e_detalhes_da_chave() {
        // Dado
        seedPreviousSummaryOfKey1();
        seedR1();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(countSummariesOf(KEY_1)).as("um único resumo da chave").isEqualTo(1);
        assertSummaryOfR1(KEY_1);
        assertThat(detailLines(KEY_1)).as("só os 9 detalhes da AC-10").containsExactlyElementsOf(R1_DETAILS);
        assertDetailsBelongTo(KEY_1, EMPLOYEE_1, PERIOD);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-16 (US-3) Dado os registros de entrada R1 e R2, nesta ordem, quando a leitura do segundo registro falha por
     * motivo técnico, então a totalização registra um erro com a descrição técnica da falha e o total de registros
     * lidos (1), sem chave nem valores, o resumo e os detalhes de R1 continuam gravados e a execução termina com erro,
     * com código de retorno 16.
     */
    @Test
    @DisplayName("AC-16 falha na leitura registra o erro, mantém o gravado e retorna 16, também pelo lançador")
    void test_ac16_falha_na_leitura_registra_erro_mantem_o_gravado_e_retorna_16(CapturedOutput output)
            throws Exception {
        // Dado
        seedR1();
        seedR2();
        store.failReadAtCall(2);
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_ABEND);
        assertReadFailureOutcome(output, logStart);

        // Dado / Quando: o mesmo cenário pelo lançador do perfil payroll-totals
        resetScenario();
        seedR1();
        seedR2();
        store.failReadAtCall(2);
        logStart = output.getAll().length();
        int exitCode = runThroughLauncher();

        // Então
        assertThat(exitCode).as("código de saída do lançador").isEqualTo(RC_ABEND);
        assertReadFailureOutcome(output, logStart);
    }

    /**
     * AC-17 (US-3) Dado o resumo da chave "FUNC0001202603" da AC-13 e os registros de entrada R1 e R2, nesta ordem,
     * quando a gravação do resumo de R1 falha por motivo técnico, então a totalização registra um erro com a descrição
     * técnica da falha, sem chave nem valores, o resumo e os 12 detalhes da chave "FUNC0001202603" ficam como estavam
     * antes da execução, o resumo e os detalhes de R2 são gravados e a execução termina normalmente.
     */
    @Test
    @DisplayName("AC-17 falha na gravação mantém a chave como estava e segue")
    void test_ac17_falha_na_gravacao_mantem_a_chave_como_estava_e_segue(CapturedOutput output) {
        // Dado
        seedPreviousSummaryOfKey1();
        seedR1();
        seedR2();
        Map<String, Object> summaryBefore = summaryRow(KEY_1);
        List<Map<String, Object>> detailsBefore = detailRowsOf(KEY_1);
        assertThat(detailsBefore).as("os 12 detalhes semeados").hasSize(12);
        store.failReplaceSummary(KEY_1);
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).as("a execução termina normalmente").isEqualTo(RC_NORMAL);
        assertThat(store.replaceSummaryKeys()).as("R2 gravado depois da falha de FUNC0001202603")
                .containsExactly(KEY_1, KEY_2);
        assertThat(summaryRow(KEY_1)).as("o resumo de FUNC0001202603 como estava, coluna a coluna")
                .isEqualTo(summaryBefore);
        assertThat(detailRowsOf(KEY_1)).as("os 12 detalhes de FUNC0001202603 como estavam, coluna a coluna")
                .isEqualTo(detailsBefore);
        assertTotals(KEY_2, "1500.00", "100.00", "0.00", "1400.00");
        assertThat(detailLines(KEY_2)).containsExactlyElementsOf(R2_DETAILS);
        assertSingleError(F002, MSG_F002, "DB", true, null, KEY_1, EMPLOYEE_1, KEY_2, EMPLOYEE_2,
                "3000.00", "3850.00", "2750.00", ScriptedPayrollTotalsStore.SCRIPTED_AMOUNT);
        assertLogWithout(output, logStart, KEY_1, KEY_2, ScriptedPayrollTotalsStore.SCRIPTED_AMOUNT);
    }

    /**
     * AC-19 (US-3) Dado, nesta ordem, o registro de entrada R1 e um segundo registro com a mesma chave
     * "FUNC0001202603", horas regulares 100,00, horas extras 0,00 e os lançamentos salário 1.500,00 e imposto federal
     * 100,00, quando a totalização de folha é executada, então o resumo da chave tem bruto 1.500,00, impostos 100,00,
     * deduções 0,00, líquido 1.400,00 e horas 100,00, a chave tem só 2 detalhes, numerados 001 e 002, nenhum valor de
     * R1 é somado e nenhum registro é recusado.
     */
    @Test
    @DisplayName("AC-19 o último registro da mesma chave vence")
    void test_ac19_o_ultimo_registro_da_mesma_chave_vence() {
        // Dado
        seedR1();
        seedInput(KEY_1, "100.00", "0.00", R2_ENTRIES);

        // Quando
        int returnCode = service.run();

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryKeys()).as("um único resumo").containsExactly(KEY_1);
        assertTotals(KEY_1, "1500.00", "100.00", "0.00", "1400.00");
        assertThat(decimal(summaryRow(KEY_1), "hours_worked")).as("horas").isEqualByComparingTo("100.00");
        assertThat(detailLines(KEY_1)).as("só os 2 detalhes do 2º registro").containsExactlyElementsOf(R2_DETAILS);
        assertThat(store.replaceSummaryKeys()).as("os dois registros gravados para a chave, sem recusa")
                .containsExactly(KEY_1, KEY_1);
        assertThat(errorRows()).as("nenhum registro recusado").isEmpty();
    }

    // =================================================================== apoio: verificações

    /** Bruto, impostos, deduções e líquido do resumo da chave. */
    private void assertTotals(String paymentKey, String grossPay, String taxesWithheld, String deductions,
            String netPay) {
        Map<String, Object> summary = summaryRow(paymentKey);
        assertThat(summary).as("o resumo da chave").isNotNull();
        assertThat(decimal(summary, "gross_pay")).as("pagamento bruto").isEqualByComparingTo(grossPay);
        assertThat(decimal(summary, "taxes_withheld")).as("impostos retidos").isEqualByComparingTo(taxesWithheld);
        assertThat(decimal(summary, "deductions")).as("deduções").isEqualByComparingTo(deductions);
        assertThat(decimal(summary, "net_pay")).as("pagamento líquido").isEqualByComparingTo(netPay);
    }

    /** Os valores da AC-1 à AC-5 no resumo da chave FUNC0001202603. */
    private void assertSummaryOfR1(String paymentKey) {
        assertTotals(paymentKey, "3850.00", "900.00", "200.00", "2750.00");
        Map<String, Object> summary = summaryRow(paymentKey);
        assertThat(raw(summary, "employee_id")).as("ID do funcionário").isEqualTo(EMPLOYEE_1);
        assertThat(raw(summary, "pay_period")).as("período").isEqualTo(PERIOD);
        assertThat(decimal(summary, "hours_worked")).as("horas trabalhadas").isEqualByComparingTo("170.50");
    }

    /** Todos os detalhes da chave têm o ID do funcionário e o período dados, exatamente. */
    private void assertDetailsBelongTo(String paymentKey, String employeeId, String payPeriod) {
        List<Map<String, Object>> details = detailRowsOf(paymentKey);
        assertThat(details).as("os detalhes da chave").isNotEmpty();
        for (Map<String, Object> detail : details) {
            assertThat(raw(detail, "employee_id")).as("ID do funcionário do detalhe %s", raw(detail, "line_number"))
                    .isEqualTo(employeeId);
            assertThat(raw(detail, "pay_period")).as("período do detalhe %s", raw(detail, "line_number"))
                    .isEqualTo(payPeriod);
        }
    }

    /** AC-16: R1 gravado, nada de R2, um F001 com records_read=1, sem chave nem valores. */
    private void assertReadFailureOutcome(CapturedOutput output, int logStart) {
        assertThat(summaryKeys()).as("só o resumo de R1 continua gravado").containsExactly(KEY_1);
        assertSummaryOfR1(KEY_1);
        assertThat(detailLines(KEY_1)).as("os 9 detalhes de R1").containsExactlyElementsOf(R1_DETAILS);
        assertThat(detailLines(KEY_2)).as("nada de R2").isEmpty();
        assertSingleError(F001, MSG_F001, "DB", true, "records_read=1", KEY_1, EMPLOYEE_1, KEY_2, EMPLOYEE_2,
                "3000.00", "1500.00", "3850.00", ScriptedPayrollTotalsStore.SCRIPTED_AMOUNT);
        assertLogWithout(output, logStart, KEY_1, KEY_2, ScriptedPayrollTotalsStore.SCRIPTED_AMOUNT);
    }

    /**
     * Uma recusa ou falha (BR-9, BR-10, NFR-3): exatamente um erro crítico com o código, a mensagem e o subsistema
     * dados; {@code event_key} vazio; nas falhas técnicas, a descrição técnica traz o SQLState e a classe da falha
     * simulada, nunca a mensagem; nas recusas, sem descrição técnica; nenhuma coluna traz os textos proibidos nem a
     * mensagem da exceção.
     */
    private void assertSingleError(String locationCode, String catalogMessage, String subsystem, boolean technical,
            String errorCode2, String... forbidden) {
        List<Map<String, Object>> errors = errorRows();
        assertThat(errors).as("exatamente um erro (%s)", locationCode).hasSize(1);

        Map<String, Object> error = errors.get(0);
        assertThat(text(error, "location_code")).isEqualTo(locationCode);
        assertThat(text(error, "level")).isEqualTo("CRITICAL");
        assertThat(text(error, "subsystem")).isEqualTo(subsystem);
        assertThat(text(error, "message")).isEqualTo(catalogMessage);
        assertThat(text(error, "event_key")).as("event_key vazio: sem a chave").isNullOrEmpty();
        if (technical) {
            assertThat(text(error, "error_code_1")).as("descrição técnica da falha").isNotNull()
                    .contains(ScriptedPayrollTotalsStore.SCRIPTED_EXCEPTION_CLASS)
                    .contains(ScriptedPayrollTotalsStore.SCRIPTED_SQL_STATE);
        } else {
            assertThat(text(error, "error_code_1")).as("error_code_1").isNullOrEmpty();
        }
        if (errorCode2 == null) {
            assertThat(text(error, "error_code_2")).as("error_code_2").isNullOrEmpty();
        } else {
            assertThat(text(error, "error_code_2")).as("total de registros lidos").isEqualTo(errorCode2);
        }

        String allColumns = errors.toString();
        for (String text : forbidden) {
            assertThat(allColumns).as("o Registro de erro sem \"%s\"", text).doesNotContain(text);
        }
        assertThat(allColumns).as("sem a mensagem da exceção").doesNotContain("roteirizada")
                .doesNotContain(ScriptedPayrollTotalsStore.SCRIPTED_FAILURE_MESSAGE);
    }

    /** O log escrito desde {@code logStart} não traz os textos dados nem a mensagem da exceção simulada (NFR-3). */
    private static void assertLogWithout(CapturedOutput output, int logStart, String... forbidden) {
        String log = output.getAll().substring(logStart);
        for (String text : forbidden) {
            assertThat(log).as("log da aplicação sem \"%s\"", text).doesNotContain(text);
        }
        assertThat(log).as("log da aplicação sem a mensagem da exceção")
                .doesNotContain(ScriptedPayrollTotalsStore.SCRIPTED_FAILURE_MESSAGE);
    }

    // =================================================================== apoio: execução

    /** Roda a totalização pelo lançador do perfil payroll-totals (o bean que é ApplicationRunner e ExitCodeGenerator). */
    private int runThroughLauncher() throws Exception {
        List<ApplicationRunner> launchers = context.getBeansOfType(ApplicationRunner.class).values().stream()
                .filter(ExitCodeGenerator.class::isInstance).toList();
        assertThat(launchers).as("o lançador do perfil payroll-totals (ApplicationRunner e ExitCodeGenerator)")
                .hasSize(1);
        ApplicationRunner launcher = launchers.get(0);
        launcher.run(new DefaultApplicationArguments());
        return ((ExitCodeGenerator) launcher).getExitCode();
    }

    /** Tabelas vazias, na ordem das chaves estrangeiras; roteiro e contagens do substituto zerados. */
    private void resetScenario() {
        jdbc.update("DELETE FROM error_log");
        jdbc.update("DELETE FROM payroll_detail");
        jdbc.update("DELETE FROM payroll_summary");
        jdbc.update("DELETE FROM payroll_input_entry");
        jdbc.update("DELETE FROM payroll_input_record");
        store.reset();
    }

    // =================================================================== apoio: dados

    /** Um lançamento de entrada: tipo e valor. */
    private record Entry(String paymentType, String amount) {
    }

    private static Entry entry(String paymentType, String amount) {
        return new Entry(paymentType, amount);
    }

    /** R1: "FUNC0001202603", horas 160,00 e 10,50, os 9 lançamentos. */
    private void seedR1() {
        seedInput(KEY_1, "160.00", "10.50", R1_ENTRIES);
    }

    /** R2: "FUNC0002202603", horas 100,00 e 0,00, salário 1.500,00 e imposto federal 100,00. */
    private void seedR2() {
        seedInput(KEY_2, "100.00", "0.00", R2_ENTRIES);
    }

    /** Um Registro de entrada de folha, depois dos já semeados, com os lançamentos em position 1, 2, 3… */
    private void seedInput(String paymentKey, String regularHours, String overtimeHours, List<Entry> entries) {
        jdbc.update("INSERT INTO payroll_input_record (payment_key, regular_hours, overtime_hours) VALUES (?, ?, ?)",
                paymentKey, new BigDecimal(regularHours), new BigDecimal(overtimeHours));
        Long inputRecordId = jdbc.queryForObject("SELECT MAX(id) FROM payroll_input_record", Long.class);
        List<Object[]> rows = new ArrayList<>();
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            rows.add(new Object[] {inputRecordId, i + 1, entry.paymentType(), new BigDecimal(entry.amount())});
        }
        if (!rows.isEmpty()) {
            jdbc.batchUpdate("INSERT INTO payroll_input_entry (input_record_id, position, payment_type, amount)"
                    + " VALUES (?, ?, ?, ?)", rows);
        }
    }

    /**
     * O resumo anterior da chave FUNC0001202603 (AC-13, AC-15, AC-17): bruto 9.999,00, impostos 1.000,00, deduções
     * 0,00, líquido 8.999,00, horas 50,00 e 12 detalhes de 001 a 012.
     */
    private void seedPreviousSummaryOfKey1() {
        jdbc.update("INSERT INTO payroll_summary (payment_key, employee_id, pay_period, gross_pay, taxes_withheld,"
                + " deductions, net_pay, hours_worked) VALUES (?, ?, ?, ?, ?, ?, ?, ?)", KEY_1, EMPLOYEE_1, PERIOD,
                new BigDecimal("9999.00"), new BigDecimal("1000.00"), new BigDecimal("0.00"),
                new BigDecimal("8999.00"), new BigDecimal("50.00"));
        for (int line = 1; line <= 12; line++) {
            jdbc.update("INSERT INTO payroll_detail (payment_key, line_number, employee_id, pay_period, payment_type,"
                    + " amount, description) VALUES (?, ?, ?, ?, ?, ?, ?)", KEY_1, String.format("%03d", line),
                    EMPLOYEE_1, PERIOD, SALARIO, new BigDecimal("833.25"), SALARIO);
        }
    }

    // =================================================================== apoio: leitura

    private Map<String, Object> summaryRow(String paymentKey) {
        List<Map<String, Object>> found = rows("SELECT * FROM payroll_summary WHERE payment_key = ?", paymentKey);
        return found.isEmpty() ? null : found.get(0);
    }

    private List<Map<String, Object>> summaryRows() {
        return rows("SELECT * FROM payroll_summary ORDER BY payment_key");
    }

    private List<String> summaryKeys() {
        return jdbc.queryForList("SELECT payment_key FROM payroll_summary ORDER BY payment_key", String.class);
    }

    private int countSummariesOf(String paymentKey) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM payroll_summary WHERE payment_key = ?",
                Integer.class, paymentKey);
        return count == null ? 0 : count;
    }

    private int countLike(String table, String keyPattern) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE payment_key LIKE ?",
                Integer.class, keyPattern);
        return count == null ? 0 : count;
    }

    private List<Map<String, Object>> detailRows() {
        return rows("SELECT * FROM payroll_detail ORDER BY payment_key, line_number");
    }

    private List<Map<String, Object>> detailRowsOf(String paymentKey) {
        return rows("SELECT * FROM payroll_detail WHERE payment_key = ? ORDER BY line_number", paymentKey);
    }

    /** Os detalhes da chave, em ordem de linha, como "linha tipo valor descrição" ({@value #BLANK} se em branco). */
    private List<String> detailLines(String paymentKey) {
        List<String> lines = new ArrayList<>();
        for (Map<String, Object> detail : detailRowsOf(paymentKey)) {
            String description = raw(detail, "description");
            lines.add(raw(detail, "line_number") + " " + raw(detail, "payment_type") + " "
                    + decimal(detail, "amount").setScale(2, RoundingMode.UNNECESSARY).toPlainString() + " "
                    + (description == null || description.isBlank() ? BLANK : description));
        }
        return lines;
    }

    /** Os lançamentos de entrada (registro, posição, tipo e valor), na ordem. */
    private List<Map<String, Object>> inputEntryRows() {
        return rows("SELECT input_record_id, position, payment_type, amount FROM payroll_input_entry"
                + " ORDER BY input_record_id, position");
    }

    private List<Map<String, Object>> errorRows() {
        return rows("SELECT * FROM error_log ORDER BY id");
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

    /** O texto da coluna exatamente como gravado, sem {@code trim}. */
    private static String raw(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? null : value.toString();
    }

    /** O texto da coluna sem os espaços das pontas (colunas {@code char} do Registro de erro). */
    private static String text(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? null : value.toString().trim();
    }

    private static BigDecimal decimal(Map<String, Object> row, String column) {
        return (BigDecimal) row.get(column);
    }
}
