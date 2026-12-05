// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.authorization.support.MutableClock;
import com.example.demo.authorization.support.ScriptedPurgeStore;
import com.example.demo.service.ExpiredAuthorizationPurgeService;
import com.example.demo.service.PurgeStore;
import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.Date;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * Testes de aceitação da feature 011-purge-de-autorizacoes-expiradas (AC-1 a AC-23): a execução em lote do purge
 * exclui os Detalhes de autorização pendente cuja idade em dias corridos excede o prazo de expiração, ajusta a
 * contagem e o valor de aprovadas ou de recusadas do Resumo da conta, exclui o Resumo que fica sem detalhes, confirma
 * o trabalho a cada grupo de resumos e, numa falha técnica, registra o erro e a mensagem de término anormal, desfaz o
 * trabalho não confirmado e termina com código de retorno 16.
 *
 * <p>Cada teste chama o serviço {@link ExpiredAuthorizationPurgeService#run(String, String, String)} (prazo,
 * frequência de confirmação e frequência da mensagem de acompanhamento, como texto; {@code null} = não informado) e,
 * em AC-13 e AC-16, também o lançador do perfil {@code purge} (o bean que é {@link ApplicationRunner} e
 * {@link ExitCodeGenerator}). O resultado é lido por JDBC nas tabelas {@code pending_authorization_summary} (ENT-1),
 * {@code pending_authorization_detail} (ENT-2) e {@code error_log} (ENT-3). A classe não é transacional: o purge
 * confirma de verdade.
 *
 * <p>Dados (spec e plano, "Test strategy"), semeados por JDBC, só fictícios (cartão 9999000011112222, cliente
 * 123456789):
 * <ul>
 *   <li>data corrente 2026-03-20 ({@link MutableClock});
 *   <li>conta-base 12345678901: aprovadas 2/250,00, recusadas 1/80,00, com "aprovada-antiga" (2026-03-10, 00,
 *       150,00/150,00), "recusada-antiga" (2026-03-12, 05, 80,00/0,00) e "aprovada-recente" (2026-03-18, 00,
 *       100,00/100,00);
 *   <li>conta 10987654321, conforme o critério;
 *   <li>contas numeradas 100000000NN, quando o critério pede vários resumos: aprovadas 2/250,00, recusadas 0/0,00, um
 *       detalhe aprovado expirado (2026-03-10, 150,00) e um aprovado recente (2026-03-18, 100,00).
 * </ul>
 *
 * <p>Substitutos ({@code @Primary}, plano D-9): {@link ScriptedPurgeStore}, que delega ao adaptador real (bean
 * {@code jpaPurgeStore}), falha uma vez quando o teste manda e conta as chamadas; e {@link MutableClock}.
 *
 * <p>Contrato do Registro de erro (plano, "Data model"): P001 a P006 ({@code CRITICAL}/{@code DB}) com
 * {@code error_code_1} = SQLState e classes da falha, nunca a mensagem; P007 ({@code INFO}/{@code APP}) para a
 * mensagem de acompanhamento; P008 ({@code INFO}/{@code APP}) para a mensagem de término anormal.
 */
@SpringBootTest
@ActiveProfiles({"test", "purge"})
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        ExpiredAuthorizationPurgeAcceptanceTest.PurgeSupportConfiguration.class})
class ExpiredAuthorizationPurgeAcceptanceTest {

    /** Relógio fixável e porta do purge roteirizável. */
    @TestConfiguration(proxyBeanMethods = false)
    static class PurgeSupportConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        ScriptedPurgeStore scriptedPurgeStore(
                @Qualifier(ScriptedPurgeStore.DELEGATE_BEAN_NAME) PurgeStore jpaPurgeStore) {
            return new ScriptedPurgeStore(jpaPurgeStore);
        }
    }

    private static final int RC_NORMAL = 0;
    private static final int RC_ABEND = 16;

    private static final String ACCOUNT = "12345678901";
    private static final long ACCOUNT_ID = 12_345_678_901L;
    private static final String OTHER_ACCOUNT = "10987654321";
    private static final long OTHER_ACCOUNT_ID = 10_987_654_321L;
    private static final long CUSTOMER_ID = 123_456_789L;
    private static final String CARD = "9999000011112222";
    private static final String TRANSACTION_ID = "TX0000000000001";

    /** A data corrente dos exemplos da spec. */
    private static final LocalDate SYSTEM_DATE = LocalDate.of(2026, 3, 20);

    /** "aprovada-antiga" (10 dias). */
    private static final LocalDate OLD_APPROVED_DATE = LocalDate.of(2026, 3, 10);
    private static final String OLD_APPROVED_TIME = "101500000";
    /** "recusada-antiga" (8 dias). */
    private static final LocalDate OLD_DECLINED_DATE = LocalDate.of(2026, 3, 12);
    private static final String OLD_DECLINED_TIME = "090000000";
    /** "aprovada-recente" (2 dias). */
    private static final LocalDate RECENT_APPROVED_DATE = LocalDate.of(2026, 3, 18);
    private static final String RECENT_APPROVED_TIME = "143000000";

    // Registro de erro (plano, "Data model")
    private static final String P001 = "P001";
    private static final String P002 = "P002";
    private static final String P003 = "P003";
    private static final String P004 = "P004";
    private static final String P005 = "P005";
    private static final String P006 = "P006";
    private static final String P007 = "P007";
    private static final String P008 = "P008";
    private static final String MSG_P001 = "PURGE SUMMARY READ FAILED";
    private static final String MSG_P002 = "PURGE DETAIL READ FAILED";
    private static final String MSG_P003 = "PURGE DETAIL DELETE FAILED";
    private static final String MSG_P004 = "PURGE SUMMARY UPDATE FAILED";
    private static final String MSG_P005 = "PURGE SUMMARY DELETE FAILED";
    private static final String MSG_P006 = "PURGE COMMIT FAILED";
    private static final String MSG_P007 = "PURGE COMMIT PROGRESS";
    private static final String MSG_P008 = "CBPAUP0C ABENDING";

    @Autowired
    ExpiredAuthorizationPurgeService service;

    @Autowired
    ScriptedPurgeStore store;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    DataSource dataSource;

    @Autowired
    ApplicationContext context;

    @BeforeEach
    void cleanState() {
        clock.reset();
        clock.setDate(SYSTEM_DATE);
        resetScenario();
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado a conta-base, quando o purge é executado, então os detalhes "aprovada-antiga" (10 dias) e
     * "recusada-antiga" (8 dias) são excluídos, e o detalhe "aprovada-recente" (2 dias) continua existindo, sem
     * nenhuma alteração.
     */
    @Test
    @DisplayName("AC-1 exclui os detalhes com idade acima do prazo e mantém o recente sem alteração")
    void test_ac1_exclui_detalhes_com_idade_acima_do_prazo_e_mantem_o_recente() {
        // Dado
        seedBaseAccount();
        Map<String, Object> recentBefore = detailRow(ACCOUNT_ID, RECENT_APPROVED_DATE);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).as("só resta a aprovada-recente").containsExactly(RECENT_APPROVED_DATE);
        assertThat(detailRow(ACCOUNT_ID, RECENT_APPROVED_DATE)).as("aprovada-recente sem nenhuma alteração")
                .isEqualTo(recentBefore);
        assertThat(summaryRow(ACCOUNT_ID)).as("o resumo da conta-base continua existindo").isNotNull();
        assertThat(errorRows()).as("nada no Registro de erro").isEmpty();
    }

    /**
     * AC-2 (US-1) Dado um resumo de outra conta, 10987654321, com um detalhe aprovado de 2026-03-15 às 23:59 (5 dias,
     * igual ao prazo) e um detalhe aprovado de 2026-03-14 às 00:01 (6 dias), quando o purge é executado, então só o
     * detalhe de 2026-03-14 é excluído; o de 2026-03-15 continua existindo e não muda nenhum total do resumo por
     * causa dele; a hora da autorização não altera o resultado.
     */
    @Test
    @DisplayName("AC-2 idade igual ao prazo mantém o detalhe e a hora não conta")
    void test_ac2_idade_igual_ao_prazo_mantem_e_hora_nao_conta() {
        // Dado
        LocalDate fiveDays = LocalDate.of(2026, 3, 15);
        LocalDate sixDays = LocalDate.of(2026, 3, 14);
        seedSummary(OTHER_ACCOUNT_ID, 2, "100.00", 0, "0.00");
        seedDetail(OTHER_ACCOUNT_ID, fiveDays, "235900000", "00", "70.00", "70.00");
        seedDetail(OTHER_ACCOUNT_ID, sixDays, "000100000", "00", "30.00", "30.00");
        Map<String, Object> fiveDaysBefore = detailRow(OTHER_ACCOUNT_ID, fiveDays);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(OTHER_ACCOUNT_ID)).as("só o de 2026-03-14 (6 dias) sai").containsExactly(fiveDays);
        assertThat(detailRow(OTHER_ACCOUNT_ID, fiveDays)).as("o de 2026-03-15 sem alteração").isEqualTo(fiveDaysBefore);
        assertTotals(OTHER_ACCOUNT_ID, 1, "70.00", 0, "0.00");
    }

    /**
     * AC-3 (US-1) Dado a data corrente 2026-01-02 e um resumo com um detalhe de 2025-12-30 (3 dias corridos) e um
     * detalhe de 2025-12-20 (13 dias corridos), quando o purge é executado com o prazo de 5 dias, então só o detalhe de
     * 2025-12-20 é excluído: a idade é contada em dias corridos reais, também na virada do ano.
     */
    @Test
    @DisplayName("AC-3 idade em dias corridos reais na virada do ano")
    void test_ac3_idade_em_dias_corridos_reais_na_virada_do_ano() {
        // Dado
        clock.setDate(LocalDate.of(2026, 1, 2));
        LocalDate threeDays = LocalDate.of(2025, 12, 30);
        LocalDate thirteenDays = LocalDate.of(2025, 12, 20);
        seedSummary(ACCOUNT_ID, 2, "250.00", 0, "0.00");
        seedDetail(ACCOUNT_ID, threeDays, "101500000", "00", "100.00", "100.00");
        seedDetail(ACCOUNT_ID, thirteenDays, "143000000", "00", "150.00", "150.00");

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).as("só o de 2025-12-20 sai").containsExactly(threeDays);
        assertTotals(ACCOUNT_ID, 1, "100.00", 0, "0.00");
    }

    // =================================================================== US-2

    /**
     * AC-4 (US-2) Dado a conta-base, quando o purge exclui o detalhe "aprovada-antiga", então o resumo da conta-base
     * passa a ter contagem de aprovadas 1 e valor aprovado 100,00 (250,00 menos o valor aprovado 150,00 do detalhe), e
     * a contagem e o valor de recusadas não mudam por causa dessa exclusão.
     */
    @Test
    @DisplayName("AC-4 a exclusão de uma aprovada subtrai a contagem e o valor aprovado")
    void test_ac4_exclusao_de_aprovada_subtrai_contagem_e_valor_aprovado() {
        // Dado / Quando: execução com o prazo dos exemplos
        seedBaseAccount();
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).doesNotContain(OLD_APPROVED_DATE);
        Map<String, Object> summary = summaryRow(ACCOUNT_ID);
        assertThat(intValue(summary, "approved_auth_count")).as("contagem de aprovadas").isEqualTo(1);
        assertThat(decimal(summary, "approved_auth_amount")).as("valor aprovado").isEqualByComparingTo("100.00");

        // Dado / Quando: só a "aprovada-antiga" expira (prazo 9), para isolar o efeito dessa exclusão
        resetScenario();
        seedBaseAccount();
        returnCode = service.run("9", null, null);

        // Então: as recusadas não mudam por causa da exclusão da aprovada
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).containsExactly(OLD_DECLINED_DATE, RECENT_APPROVED_DATE);
        assertTotals(ACCOUNT_ID, 1, "100.00", 1, "80.00");
    }

    /**
     * AC-5 (US-2) Dado a conta-base, quando o purge exclui o detalhe "recusada-antiga", então o resumo da conta-base
     * passa a ter contagem de recusadas 0 e valor recusado 0,00 (80,00 menos o valor da transação 80,00 do detalhe), e
     * a contagem e o valor de aprovadas não mudam por causa dessa exclusão.
     */
    @Test
    @DisplayName("AC-5 a exclusão de uma recusada subtrai a contagem e o valor da transação")
    void test_ac5_exclusao_de_recusada_subtrai_contagem_e_valor_da_transacao() {
        // Dado
        seedBaseAccount();

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).doesNotContain(OLD_DECLINED_DATE);
        Map<String, Object> summary = summaryRow(ACCOUNT_ID);
        assertThat(intValue(summary, "declined_auth_count")).as("contagem de recusadas").isZero();
        assertThat(decimal(summary, "declined_auth_amount")).as("valor recusado").isEqualByComparingTo("0.00");
        // As aprovadas mudam só pela "aprovada-antiga" (250,00 - 150,00), nada pela recusada
        assertThat(intValue(summary, "approved_auth_count")).isEqualTo(1);
        assertThat(decimal(summary, "approved_auth_amount")).isEqualByComparingTo("100.00");
    }

    /**
     * AC-6 (US-2) Dado a conta-base, quando o purge termina, então o resumo da conta-base continua existindo, porque
     * lhe resta o detalhe "aprovada-recente", com contagem de aprovadas 1, valor aprovado 100,00, contagem de recusadas
     * 0 e valor recusado 0,00; o ID do cliente, os limites e os saldos de crédito e de saque do resumo não mudam.
     */
    @Test
    @DisplayName("AC-6 o resumo com detalhe restante fica com os totais ajustados e os demais dados")
    void test_ac6_resumo_com_detalhe_restante_fica_com_totais_ajustados_e_demais_dados() {
        // Dado
        seedBaseAccount();
        Map<String, Object> before = summaryRow(ACCOUNT_ID);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertBaseAccountAsAfterPurge(before);
    }

    /**
     * AC-7 (US-2) Dado um resumo da conta 10987654321 com contagem de aprovadas 1, valor aprovado 60,00, contagem de
     * recusadas 1 e valor recusado 40,00, e só dois detalhes, um aprovado de 2026-03-01 e um recusado de 2026-03-02,
     * ambos expirados, quando o purge é executado, então os dois detalhes e o resumo da conta 10987654321 são
     * excluídos.
     */
    @Test
    @DisplayName("AC-7 o resumo sem detalhes restantes é excluído")
    void test_ac7_resumo_sem_detalhes_restantes_e_excluido() {
        // Dado
        seedBaseAccount();
        seedOtherAccountAllExpired();
        Map<String, Object> baseBefore = summaryRow(ACCOUNT_ID);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(OTHER_ACCOUNT_ID)).as("os dois detalhes da conta 10987654321").isEmpty();
        assertThat(summaryRow(OTHER_ACCOUNT_ID)).as("o resumo da conta 10987654321").isNull();
        assertBaseAccountAsAfterPurge(baseBefore);
    }

    /**
     * AC-8 (US-2) Dado um resumo da conta 10987654321 com contagem de aprovadas 1, valor aprovado 60,00, contagem de
     * recusadas 1 e valor recusado 40,00, com um detalhe aprovado expirado de 2026-03-01 e um detalhe recusado de
     * 2026-03-19, não expirado, quando o purge é executado, então só o detalhe aprovado é excluído e o resumo continua
     * existindo, com contagem de aprovadas 0 e valor aprovado 0,00, porque ainda lhe resta um detalhe.
     */
    @Test
    @DisplayName("AC-8 o resumo com uma recusada restante é mantido com aprovadas zero")
    void test_ac8_resumo_com_recusada_restante_e_mantido_com_aprovadas_zero() {
        // Dado
        LocalDate declinedRecent = LocalDate.of(2026, 3, 19);
        seedSummary(OTHER_ACCOUNT_ID, 1, "60.00", 1, "40.00");
        seedDetail(OTHER_ACCOUNT_ID, LocalDate.of(2026, 3, 1), "101500000", "00", "60.00", "60.00");
        seedDetail(OTHER_ACCOUNT_ID, declinedRecent, "101500000", "05", "40.00", "0.00");
        Map<String, Object> declinedBefore = detailRow(OTHER_ACCOUNT_ID, declinedRecent);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(OTHER_ACCOUNT_ID)).as("só a recusada de 2026-03-19 fica").containsExactly(declinedRecent);
        assertThat(detailRow(OTHER_ACCOUNT_ID, declinedRecent)).isEqualTo(declinedBefore);
        assertThat(summaryRow(OTHER_ACCOUNT_ID)).as("o resumo continua existindo").isNotNull();
        assertTotals(OTHER_ACCOUNT_ID, 0, "0.00", 1, "40.00");
    }

    /**
     * AC-9 (US-2) Dado um resumo da conta 10987654321 que não tem nenhum detalhe, quando o purge chega a ele, então o
     * resumo é excluído, sem registrar aviso.
     */
    @Test
    @DisplayName("AC-9 o resumo sem nenhum detalhe é excluído sem aviso")
    void test_ac9_resumo_sem_nenhum_detalhe_e_excluido_sem_aviso() {
        // Dado
        seedSummary(OTHER_ACCOUNT_ID, 0, "0.00", 0, "0.00");

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(summaryRow(OTHER_ACCOUNT_ID)).as("o resumo sem detalhes é excluído").isNull();
        assertThat(errorRows()).as("nenhum aviso no Registro de erro").isEmpty();
    }

    // =================================================================== US-3

    /**
     * AC-10 (US-3) Dado a conta-base e o prazo de expiração informado como 9 dias, quando o purge é executado, então
     * só o detalhe "aprovada-antiga" (10 dias) é excluído; "recusada-antiga" (8 dias) e "aprovada-recente" (2 dias)
     * continuam existindo.
     */
    @Test
    @DisplayName("AC-10 prazo informado de 9 dias")
    void test_ac10_prazo_informado_de_9_dias() {
        // Dado
        seedBaseAccount();

        // Quando
        int returnCode = service.run("9", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).containsExactly(OLD_DECLINED_DATE, RECENT_APPROVED_DATE);
        assertTotals(ACCOUNT_ID, 1, "100.00", 1, "80.00");
    }

    /**
     * AC-11 (US-3) Dado a conta-base, quando o purge é executado com o prazo de expiração não informado, ou informado
     * como "0", ou como "AB", então o prazo usado é 5 dias e o resultado é o de AC-1.
     */
    @Test
    @DisplayName("AC-11 prazo ausente, zero ou não numérico usa 5 dias")
    void test_ac11_prazo_ausente_zero_ou_nao_numerico_usa_5_dias() {
        for (String expiryDays : Arrays.asList(null, "", "0", "AB")) {
            // Dado
            resetScenario();
            seedBaseAccount();

            // Quando
            int returnCode = service.run(expiryDays, null, null);

            // Então
            assertResultOfAc1(returnCode, "prazo " + quoted(expiryDays));
        }
    }

    /**
     * AC-12 (US-3) Dado a conta-base, quando o purge é executado com o prazo de expiração informado como "150", acima
     * do limite de 2 posições (1 a 99), então o prazo usado é 5 dias e o resultado é o de AC-1.
     */
    @Test
    @DisplayName("AC-12 prazo acima de 99 usa 5 dias")
    void test_ac12_prazo_acima_de_99_usa_5_dias() {
        // Dado
        seedBaseAccount();

        // Quando
        int returnCode = service.run("150", null, null);

        // Então
        assertResultOfAc1(returnCode, "prazo \"150\"");
    }

    // =================================================================== US-4

    /**
     * AC-13 (US-4) Dado a conta-base e a conta 10987654321 da AC-7, quando o purge processa o último resumo e não há
     * mais resumos, então o trabalho ainda não confirmado é confirmado e a execução termina normalmente, com código de
     * retorno 0; e, dado que não existe nenhum resumo, a execução termina normalmente, com código de retorno 0, sem
     * alterar nada.
     */
    @Test
    @DisplayName("AC-13 o fim dos resumos confirma o trabalho e retorna 0, inclusive sem nenhum resumo e pelo lançador")
    void test_ac13_fim_dos_resumos_confirma_e_retorna_0() throws Exception {
        // Dado: a conta-base e a conta 10987654321 da AC-7 (2 resumos, menos que a frequência padrão de 5)
        seedBaseAccount();
        seedOtherAccountAllExpired();
        Map<String, Object> baseBefore = summaryRow(ACCOUNT_ID);

        // Quando
        int returnCode = service.run(null, null, null);

        // Então: confirmado, visto por outra conexão
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                .as("nenhuma transação do purge fica aberta").isFalse();
        assertConfirmedResultOfAc6AndAc7();
        assertBaseAccountAsAfterPurge(baseBefore);
        assertThat(errorRows()).isEmpty();

        // Dado: nenhum resumo
        resetScenario();

        // Quando
        returnCode = service.run(null, null, null);

        // Então
        assertThat(returnCode).as("sem nenhum resumo").isEqualTo(RC_NORMAL);
        assertThat(count("pending_authorization_summary")).isZero();
        assertThat(count("pending_authorization_detail")).isZero();
        assertThat(count("error_log")).isZero();
        assertThat(store.deleteDetailCalls() + store.subtractTotalsCalls() + store.deleteSummaryCalls())
                .as("nada alterado").isZero();

        // Dado / Quando: o mesmo cenário pelo lançador do perfil purge
        resetScenario();
        seedBaseAccount();
        seedOtherAccountAllExpired();
        int exitCode = purgeThroughLauncher();

        // Então
        assertThat(exitCode).as("código de saída do lançador").isEqualTo(RC_NORMAL);
        assertConfirmedResultOfAc6AndAc7();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-14 (US-4) Dado a frequência de confirmação de 5 resumos, quando a leitura do terceiro resumo falha por motivo
     * técnico, então o purge registra um erro com a descrição técnica da falha, o ID da conta do último resumo lido com
     * sucesso e o total de 2 resumos lidos, registra a mensagem de término anormal, desfaz as exclusões e os ajustes
     * feitos nos dois primeiros resumos (ainda não confirmados), não processa mais nenhum resumo e termina com código
     * de retorno 16.
     */
    @Test
    @DisplayName("AC-14 falha na leitura do terceiro resumo desfaz o não confirmado e retorna 16")
    void test_ac14_falha_na_leitura_do_terceiro_resumo_desfaz_e_retorna_16() {
        // Dado
        List<Long> accounts = seedNumberedAccounts(4);
        Snapshot before = snapshot();
        store.failSummaryReadAtCall(3);

        // Quando
        int returnCode = service.run("5", "5", null);

        // Então
        assertThat(returnCode).isEqualTo(RC_ABEND);
        assertThat(snapshot()).as("os dois primeiros resumos voltam ao semeado; nada mais muda").isEqualTo(before);
        assertThat(store.readNextSummaryCalls()).as("três leituras de resumo: o 4º não é lido").isEqualTo(3);
        assertThat(store.readNextDetailCalls(accounts.get(3))).as("nenhum detalhe do 4º resumo é lido").isZero();
        assertAbend(P001, MSG_P001, String.valueOf(accounts.get(1)), "summaries_read=2");
    }

    /**
     * AC-15 (US-4) Dado a conta-base, quando a leitura do segundo detalhe dela falha por motivo técnico, então o purge
     * registra um erro com a descrição técnica da falha, o ID da conta 12345678901 e o total de 1 detalhe lido,
     * registra a mensagem de término anormal, desfaz o trabalho ainda não confirmado (o detalhe já excluído da
     * conta-base volta a existir e o resumo volta aos totais de antes da execução) e termina com código de retorno 16.
     */
    @Test
    @DisplayName("AC-15 falha na leitura do segundo detalhe desfaz o não confirmado e retorna 16")
    void test_ac15_falha_na_leitura_de_detalhe_desfaz_e_retorna_16() {
        // Dado
        seedBaseAccount();
        Snapshot before = snapshot();
        store.failDetailReadAtCall(ACCOUNT_ID, 2);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_ABEND);
        assertThat(store.deleteDetailCalls()).as("a aprovada-antiga foi excluída antes da falha").isEqualTo(1);
        assertThat(snapshot()).as("aprovada-antiga volta a existir e o resumo volta a 2/250,00 e 1/80,00")
                .isEqualTo(before);
        assertTotals(ACCOUNT_ID, 2, "250.00", 1, "80.00");
        assertAbend(P002, MSG_P002, ACCOUNT, "details_read=1");
    }

    /**
     * AC-16 (US-4) Dado a conta-base, quando a exclusão do detalhe "recusada-antiga" falha por motivo técnico, então o
     * purge registra um erro com a descrição técnica da falha e o ID da conta 12345678901, registra a mensagem de
     * término anormal, desfaz o trabalho ainda não confirmado (os detalhes e os totais do resumo da conta-base ficam
     * como antes da execução) e termina com código de retorno 16.
     */
    @Test
    @DisplayName("AC-16 falha na exclusão de um detalhe desfaz o não confirmado e retorna 16, também pelo lançador")
    void test_ac16_falha_na_exclusao_de_detalhe_desfaz_e_retorna_16() throws Exception {
        // Dado
        seedBaseAccount();
        Snapshot before = snapshot();
        store.failDetailDelete(ACCOUNT_ID, OLD_DECLINED_DATE);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_ABEND);
        assertThat(snapshot()).as("detalhes e totais da conta-base como antes da execução").isEqualTo(before);
        assertAbend(P003, MSG_P003, ACCOUNT, null);

        // Dado / Quando: o mesmo cenário pelo lançador do perfil purge
        resetScenario();
        seedBaseAccount();
        before = snapshot();
        store.failDetailDelete(ACCOUNT_ID, OLD_DECLINED_DATE);
        int exitCode = purgeThroughLauncher();

        // Então
        assertThat(exitCode).as("código de saída do lançador").isEqualTo(RC_ABEND);
        assertThat(snapshot()).isEqualTo(before);
        assertAbend(P003, MSG_P003, ACCOUNT, null);
    }

    /**
     * AC-17 (US-4) Dado a conta 10987654321 da AC-7, quando a exclusão do resumo dela falha por motivo técnico, então o
     * purge registra um erro com a descrição técnica da falha e o ID da conta 10987654321, registra a mensagem de
     * término anormal, desfaz o trabalho ainda não confirmado (os dois detalhes da conta voltam a existir) e termina
     * com código de retorno 16.
     */
    @Test
    @DisplayName("AC-17 falha na exclusão do resumo desfaz o não confirmado e retorna 16")
    void test_ac17_falha_na_exclusao_do_resumo_desfaz_e_retorna_16() {
        // Dado
        seedOtherAccountAllExpired();
        Snapshot before = snapshot();
        store.failSummaryDelete(OTHER_ACCOUNT_ID);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_ABEND);
        assertThat(store.deleteDetailCalls()).as("os dois detalhes foram excluídos antes da falha").isEqualTo(2);
        assertThat(snapshot()).as("os dois detalhes voltam a existir e o resumo fica").isEqualTo(before);
        assertAbend(P005, MSG_P005, OTHER_ACCOUNT, null);
    }

    /**
     * AC-18 (US-4) Dado a conta-base, quando a gravação dos totais ajustados do resumo dela falha por motivo técnico,
     * então o purge age como na falha de exclusão (AC-16): registra o erro com o ID da conta 12345678901, desfaz o
     * trabalho ainda não confirmado e termina com código de retorno 16.
     */
    @Test
    @DisplayName("AC-18 falha na gravação dos totais desfaz o não confirmado e retorna 16")
    void test_ac18_falha_na_gravacao_dos_totais_desfaz_e_retorna_16() {
        // Dado
        seedBaseAccount();
        Snapshot before = snapshot();
        store.failSubtractTotals(ACCOUNT_ID);

        // Quando
        int returnCode = service.run("5", null, null);

        // Então
        assertThat(returnCode).isEqualTo(RC_ABEND);
        assertThat(store.subtractTotalsCalls()).as("a gravação dos totais foi tentada").isEqualTo(1);
        assertThat(snapshot()).as("detalhes e resumo como semeados").isEqualTo(before);
        assertAbend(P004, MSG_P004, ACCOUNT, null);
    }

    /**
     * AC-19 (US-4) Dado uma execução que terminou com código de retorno 16 como na AC-16, quando o purge é executado de
     * novo, com a mesma data corrente e sem falha, então o resultado final é o mesmo de uma execução sem falha (AC-1 e
     * AC-6): cada detalhe expirado é excluído uma única vez e os totais de cada resumo são ajustados uma única vez,
     * inclusive os de resumos cujo trabalho já tinha sido confirmado antes da falha.
     */
    @Test
    @DisplayName("AC-19 a nova execução depois da falha chega ao resultado de uma execução sem falha")
    void test_ac19_nova_execucao_apos_falha_chega_ao_resultado_sem_falha() {
        // Dado: a conta 10000000001, processada antes da conta-base e confirmada antes da falha (frequência 1)
        long firstAccount = numberedAccount(1);
        seedNumberedAccount(firstAccount);
        seedBaseAccount();
        Map<String, Object> baseBefore = summaryRow(ACCOUNT_ID);
        store.failDetailDelete(ACCOUNT_ID, OLD_DECLINED_DATE);
        int firstReturnCode = service.run("5", "1", null);
        assertThat(firstReturnCode).as("a execução com falha, como na AC-16").isEqualTo(RC_ABEND);
        assertNumberedAccountProcessed(firstAccount);
        assertThat(detailDates(ACCOUNT_ID)).as("a conta-base foi desfeita")
                .containsExactly(OLD_APPROVED_DATE, OLD_DECLINED_DATE, RECENT_APPROVED_DATE);
        int errorRowsAfterFailure = count("error_log");

        // Quando: nova execução, mesma data, sem roteiro
        store.reset();
        int returnCode = service.run("5", "1", null);

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertNumberedAccountProcessed(firstAccount);
        assertThat(detailDates(ACCOUNT_ID)).as("resultado de AC-1").containsExactly(RECENT_APPROVED_DATE);
        assertBaseAccountAsAfterPurge(baseBefore);
        assertThat(count("error_log")).as("nenhum registro novo na execução sem falha").isEqualTo(errorRowsAfterFailure);
    }

    // =================================================================== US-5

    /**
     * AC-20 (US-5) Dado a frequência de confirmação de 2 resumos e cinco resumos com detalhes expirados, quando o purge
     * processa os quatro primeiros e a exclusão de um detalhe do quinto falha, então as exclusões e os ajustes dos
     * quatro primeiros resumos continuam feitos (foram confirmados depois do segundo e do quarto resumo), e só o
     * trabalho do quinto resumo é desfeito.
     */
    @Test
    @DisplayName("AC-20 confirmação a cada 2 resumos mantém o confirmado e desfaz só o quinto")
    void test_ac20_confirmacao_a_cada_2_resumos_mantem_o_confirmado() {
        // Dado
        List<Long> accounts = seedNumberedAccounts(5);
        AccountState fifthBefore = accountState(accounts.get(4));
        store.failDetailDelete(accounts.get(4), OLD_APPROVED_DATE);

        // Quando
        int returnCode = service.run("5", "2", null);

        // Então
        assertThat(returnCode).isEqualTo(RC_ABEND);
        for (int i = 0; i < 4; i++) {
            assertNumberedAccountProcessed(accounts.get(i));
        }
        assertThat(accountState(accounts.get(4))).as("o quinto resumo fica como semeado").isEqualTo(fifthBefore);
        assertAbend(P003, MSG_P003, String.valueOf(accounts.get(4)), null);
    }

    /**
     * AC-21 (US-5) Dado sete resumos com detalhes expirados, quando o purge é executado com a frequência de
     * confirmação não informada, ou informada como "0", em branco ou "AB", e a exclusão de um detalhe do sétimo resumo
     * falha, então o trabalho dos cinco primeiros resumos continua feito e o do sexto e do sétimo é desfeito: a
     * frequência usada é 5 resumos.
     */
    @Test
    @DisplayName("AC-21 frequência de confirmação ausente ou inválida usa 5 resumos")
    void test_ac21_frequencia_de_confirmacao_invalida_usa_5_resumos() {
        for (String commitFrequency : Arrays.asList(null, "", "0", " ", "AB", "150")) {
            // Dado
            resetScenario();
            List<Long> accounts = seedNumberedAccounts(7);
            AccountState sixthBefore = accountState(accounts.get(5));
            AccountState seventhBefore = accountState(accounts.get(6));
            store.failDetailDelete(accounts.get(6), OLD_APPROVED_DATE);
            String label = "frequência " + quoted(commitFrequency);

            // Quando
            int returnCode = service.run("5", commitFrequency, null);

            // Então
            assertThat(returnCode).as(label).isEqualTo(RC_ABEND);
            for (int i = 0; i < 5; i++) {
                assertNumberedAccountProcessed(accounts.get(i));
            }
            assertThat(accountState(accounts.get(5))).as("%s: o sexto fica como semeado", label).isEqualTo(sixthBefore);
            assertThat(accountState(accounts.get(6))).as("%s: o sétimo fica como semeado", label)
                    .isEqualTo(seventhBefore);
            assertAbend(P003, MSG_P003, String.valueOf(accounts.get(6)), null);
        }
    }

    /**
     * AC-22 (US-5) Dado a frequência de confirmação de 1 resumo, a frequência da mensagem de acompanhamento de 2
     * confirmações e cinco resumos, quando o purge é executado sem falha, então são registradas exatamente duas
     * mensagens de acompanhamento, depois da segunda e da quarta confirmação, cada uma com o total de resumos lidos até
     * então (2 e 4) e o ID da conta do último resumo lido; e, com a frequência da mensagem não informada, zero ou em
     * branco, a frequência usada é 10 confirmações; as mensagens são registradas sempre, sem depender de indicador de
     * depuração.
     */
    @Test
    @DisplayName("AC-22 mensagem de acompanhamento a cada N confirmações, com padrão de 10")
    void test_ac22_mensagem_de_acompanhamento_a_cada_n_confirmacoes() {
        // Dado
        List<Long> accounts = seedNumberedAccounts(5);

        // Quando
        int returnCode = service.run("5", "1", "2");

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        List<Map<String, Object>> errors = errorRows();
        assertThat(errors).as("só as duas mensagens de acompanhamento; nenhum erro").hasSize(2);
        assertProgressMessage(errors.get(0), String.valueOf(accounts.get(1)), "summaries_read=2");
        assertProgressMessage(errors.get(1), String.valueOf(accounts.get(3)), "summaries_read=4");

        for (String messageFrequency : Arrays.asList(null, "", "0", " ")) {
            String label = "frequência da mensagem " + quoted(messageFrequency);

            // Dado: 11 resumos, frequência de confirmação 1
            resetScenario();
            List<Long> eleven = seedNumberedAccounts(11);

            // Quando
            returnCode = service.run("5", "1", messageFrequency);

            // Então: uma única mensagem, na 10ª confirmação
            assertThat(returnCode).as(label).isEqualTo(RC_NORMAL);
            errors = errorRows();
            assertThat(errors).as("%s, 11 resumos: uma única mensagem", label).hasSize(1);
            assertProgressMessage(errors.get(0), String.valueOf(eleven.get(9)), "summaries_read=10");

            // Dado: 9 resumos
            resetScenario();
            seedNumberedAccounts(9);

            // Quando
            returnCode = service.run("5", "1", messageFrequency);

            // Então: nenhuma mensagem
            assertThat(returnCode).as(label).isEqualTo(RC_NORMAL);
            assertThat(errorRows()).as("%s, 9 resumos: nenhuma mensagem", label).isEmpty();
        }
    }

    /**
     * AC-23 (US-5) Dado a frequência de confirmação de 5 resumos, quando a confirmação do trabalho, depois do quinto
     * resumo, falha por motivo técnico, então o purge registra um erro com a descrição técnica da falha, o total de 5
     * resumos lidos e o ID da conta do quinto resumo, registra a mensagem de término anormal, desfaz o trabalho não
     * confirmado e termina com código de retorno 16.
     */
    @Test
    @DisplayName("AC-23 falha na confirmação registra o erro, desfaz e retorna 16")
    void test_ac23_falha_na_confirmacao_registra_erro_e_retorna_16() {
        // Dado
        List<Long> accounts = seedNumberedAccounts(6);
        Snapshot before = snapshot();
        store.failCommitAfterSummaryRead(5);

        // Quando
        int returnCode = service.run("5", "5", null);

        // Então
        assertThat(returnCode).isEqualTo(RC_ABEND);
        assertThat(snapshot()).as("os cinco resumos ficam como semeados, e o sexto também").isEqualTo(before);
        assertThat(store.readNextSummaryCalls()).as("o sexto resumo não é lido").isEqualTo(5);
        assertThat(store.readNextDetailCalls(accounts.get(5))).isZero();
        assertAbend(P006, MSG_P006, String.valueOf(accounts.get(4)), "summaries_read=5");
    }

    // =================================================================== apoio: verificações

    /** O resultado de AC-1 (e de AC-6) para a conta-base, com o prazo efetivo de 5 dias. */
    private void assertResultOfAc1(int returnCode, String label) {
        assertThat(returnCode).as("%s: código de retorno", label).isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).as("%s: só resta a aprovada-recente (prazo 5)", label)
                .containsExactly(RECENT_APPROVED_DATE);
        assertTotals(ACCOUNT_ID, 1, "100.00", 0, "0.00");
        assertThat(errorRows()).as("%s: nada no Registro de erro", label).isEmpty();
    }

    /** O resumo da conta-base depois do purge (AC-6): 1/100,00 e 0/0,00, demais colunas como semeadas. */
    private void assertBaseAccountAsAfterPurge(Map<String, Object> before) {
        Map<String, Object> after = summaryRow(ACCOUNT_ID);
        assertThat(after).as("o resumo da conta-base continua existindo").isNotNull();
        assertTotals(ACCOUNT_ID, 1, "100.00", 0, "0.00");
        for (String column : List.of("customer_id", "credit_limit", "cash_limit", "credit_balance", "cash_balance")) {
            assertThat(after.get(column)).as("%s não muda", column).isEqualTo(before.get(column));
        }
        assertThat(detailDates(ACCOUNT_ID)).containsExactly(RECENT_APPROVED_DATE);
    }

    /** O resultado de AC-6 e AC-7, lido por uma conexão nova, fora de qualquer transação da thread do teste. */
    private void assertConfirmedResultOfAc6AndAc7() throws SQLException {
        assertThat(countOnNewConnection("SELECT COUNT(*) FROM pending_authorization_detail WHERE account_id = "
                + ACCOUNT_ID)).as("conta-base: só a aprovada-recente, confirmada").isEqualTo(1);
        assertThat(countOnNewConnection("SELECT COUNT(*) FROM pending_authorization_detail WHERE account_id = "
                + OTHER_ACCOUNT_ID)).as("conta 10987654321: nenhum detalhe, confirmado").isZero();
        assertThat(countOnNewConnection("SELECT COUNT(*) FROM pending_authorization_summary WHERE account_id = "
                + OTHER_ACCOUNT_ID)).as("conta 10987654321: resumo excluído, confirmado").isZero();
        assertThat(countOnNewConnection("SELECT COUNT(*) FROM pending_authorization_summary WHERE account_id = "
                + ACCOUNT_ID + " AND approved_auth_count = 1 AND approved_auth_amount = 100.00"
                + " AND declined_auth_count = 0 AND declined_auth_amount = 0.00"))
                .as("conta-base: totais ajustados, confirmados").isEqualTo(1);
    }

    /** Uma conta numerada processada: só o detalhe recente fica e o resumo tem 1/100,00 e 0/0,00. */
    private void assertNumberedAccountProcessed(long accountId) {
        assertThat(detailDates(accountId)).as("conta %d: só o detalhe recente", accountId)
                .containsExactly(RECENT_APPROVED_DATE);
        assertTotals(accountId, 1, "100.00", 0, "0.00");
    }

    private void assertTotals(long accountId, int approvedCount, String approvedAmount, int declinedCount,
            String declinedAmount) {
        Map<String, Object> summary = summaryRow(accountId);
        assertThat(summary).as("o resumo da conta %d", accountId).isNotNull();
        assertThat(intValue(summary, "approved_auth_count")).as("conta %d: contagem de aprovadas", accountId)
                .isEqualTo(approvedCount);
        assertThat(decimal(summary, "approved_auth_amount")).as("conta %d: valor aprovado", accountId)
                .isEqualByComparingTo(approvedAmount);
        assertThat(intValue(summary, "declined_auth_count")).as("conta %d: contagem de recusadas", accountId)
                .isEqualTo(declinedCount);
        assertThat(decimal(summary, "declined_auth_amount")).as("conta %d: valor recusado", accountId)
                .isEqualByComparingTo(declinedAmount);
    }

    /**
     * Uma falha (BR-8, NFR-5): exatamente um erro crítico com o código, a conta e o total dados, e depois a mensagem
     * de término anormal (P008); a descrição técnica traz o SQLState e a classe da falha simulada, nunca a mensagem;
     * nenhuma linha traz o número do cartão.
     */
    private void assertAbend(String locationCode, String catalogMessage, String eventKey, String errorCode2) {
        List<Map<String, Object>> errors = errorRows();
        assertThat(errors).as("um erro crítico (%s) e a mensagem de término anormal (P008)", locationCode).hasSize(2);

        Map<String, Object> error = errors.get(0);
        assertThat(text(error, "location_code")).isEqualTo(locationCode);
        assertThat(text(error, "level")).isEqualTo("CRITICAL");
        assertThat(text(error, "subsystem")).isEqualTo("DB");
        assertThat(text(error, "message")).isEqualTo(catalogMessage);
        assertThat(text(error, "event_key")).as("ID da conta").isEqualTo(eventKey);
        assertThat(text(error, "error_code_1")).as("descrição técnica da falha").isNotNull()
                .contains(ScriptedPurgeStore.SCRIPTED_EXCEPTION_CLASS)
                .contains(ScriptedPurgeStore.SCRIPTED_SQL_STATE);
        if (errorCode2 == null) {
            assertThat(text(error, "error_code_2")).as("error_code_2").isNullOrEmpty();
        } else {
            assertThat(text(error, "error_code_2")).as("total lido").isEqualTo(errorCode2);
        }

        Map<String, Object> abend = errors.get(1);
        assertThat(text(abend, "location_code")).isEqualTo(P008);
        assertThat(text(abend, "level")).isEqualTo("INFO");
        assertThat(text(abend, "subsystem")).isEqualTo("APP");
        assertThat(text(abend, "message")).isEqualTo(MSG_P008);
        assertThat(text(abend, "event_key")).isNullOrEmpty();
        assertThat(text(abend, "error_code_1")).isNullOrEmpty();
        assertThat(text(abend, "error_code_2")).isNullOrEmpty();

        String allColumns = errors.toString();
        assertThat(allColumns).as("sem o número do cartão").doesNotContain(CARD);
        assertThat(allColumns).as("sem a mensagem da exceção").doesNotContain("roteirizada")
                .doesNotContain(ScriptedPurgeStore.SCRIPTED_FAILURE_MESSAGE);
    }

    /** Uma mensagem de acompanhamento (P007, INFO/APP) com a conta do último resumo lido e o total de resumos lidos. */
    private static void assertProgressMessage(Map<String, Object> row, String eventKey, String errorCode2) {
        assertThat(text(row, "location_code")).isEqualTo(P007);
        assertThat(text(row, "level")).isEqualTo("INFO");
        assertThat(text(row, "subsystem")).isEqualTo("APP");
        assertThat(text(row, "message")).isEqualTo(MSG_P007);
        assertThat(text(row, "event_key")).as("conta do último resumo lido").isEqualTo(eventKey);
        assertThat(text(row, "error_code_2")).as("resumos lidos até então").isEqualTo(errorCode2);
        assertThat(row.toString()).doesNotContain(CARD);
    }

    // =================================================================== apoio: execução

    /** Roda o purge pelo lançador do perfil purge (o bean que é ApplicationRunner e ExitCodeGenerator). */
    private int purgeThroughLauncher() throws Exception {
        List<ApplicationRunner> launchers = context.getBeansOfType(ApplicationRunner.class).values().stream()
                .filter(ExitCodeGenerator.class::isInstance).toList();
        assertThat(launchers).as("o lançador do perfil purge (ApplicationRunner e ExitCodeGenerator)").hasSize(1);
        ApplicationRunner launcher = launchers.get(0);
        launcher.run(new DefaultApplicationArguments());
        return ((ExitCodeGenerator) launcher).getExitCode();
    }

    /** Tabelas vazias, roteiro e contagens do substituto zerados. */
    private void resetScenario() {
        jdbc.update("DELETE FROM error_log");
        jdbc.update("DELETE FROM pending_authorization_detail");
        jdbc.update("DELETE FROM pending_authorization_summary");
        store.reset();
    }

    // =================================================================== apoio: dados

    /** A conta-base da spec: aprovadas 2/250,00, recusadas 1/80,00 e os três detalhes. */
    private void seedBaseAccount() {
        seedSummary(ACCOUNT_ID, 2, "250.00", 1, "80.00");
        seedDetail(ACCOUNT_ID, OLD_APPROVED_DATE, OLD_APPROVED_TIME, "00", "150.00", "150.00");
        seedDetail(ACCOUNT_ID, RECENT_APPROVED_DATE, RECENT_APPROVED_TIME, "00", "100.00", "100.00");
        seedDetail(ACCOUNT_ID, OLD_DECLINED_DATE, OLD_DECLINED_TIME, "05", "80.00", "0.00");
    }

    /** A conta 10987654321 da AC-7: aprovadas 1/60,00, recusadas 1/40,00 e dois detalhes expirados. */
    private void seedOtherAccountAllExpired() {
        seedSummary(OTHER_ACCOUNT_ID, 1, "60.00", 1, "40.00");
        seedDetail(OTHER_ACCOUNT_ID, LocalDate.of(2026, 3, 1), "101500000", "00", "60.00", "60.00");
        seedDetail(OTHER_ACCOUNT_ID, LocalDate.of(2026, 3, 2), "101500000", "05", "40.00", "0.00");
    }

    /** As contas 10000000001 a 100000000NN, em ordem, cada uma com um detalhe expirado e um recente. */
    private List<Long> seedNumberedAccounts(int count) {
        List<Long> accounts = new ArrayList<>();
        for (int n = 1; n <= count; n++) {
            long accountId = numberedAccount(n);
            seedNumberedAccount(accountId);
            accounts.add(accountId);
        }
        return accounts;
    }

    private static long numberedAccount(int n) {
        return 10_000_000_000L + n;
    }

    /** Aprovadas 2/250,00, recusadas 0/0,00; detalhe aprovado expirado (150,00) e aprovado recente (100,00). */
    private void seedNumberedAccount(long accountId) {
        seedSummary(accountId, 2, "250.00", 0, "0.00");
        seedDetail(accountId, OLD_APPROVED_DATE, OLD_APPROVED_TIME, "00", "150.00", "150.00");
        seedDetail(accountId, RECENT_APPROVED_DATE, RECENT_APPROVED_TIME, "00", "100.00", "100.00");
    }

    private void seedSummary(long accountId, int approvedCount, String approvedAmount, int declinedCount,
            String declinedAmount) {
        jdbc.update("INSERT INTO pending_authorization_summary (account_id, customer_id, credit_limit, cash_limit,"
                + " credit_balance, cash_balance, approved_auth_count, approved_auth_amount, declined_auth_count,"
                + " declined_auth_amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                accountId, CUSTOMER_ID, new BigDecimal("5000.00"), new BigDecimal("1000.00"),
                new BigDecimal("250.00"), new BigDecimal("30.00"), approvedCount, new BigDecimal(approvedAmount),
                declinedCount, new BigDecimal(declinedAmount));
    }

    /** Um detalhe com os dados fictícios comuns; status de correspondência P (00) ou D (05). */
    private void seedDetail(long accountId, LocalDate date, String time, String responseCode,
            String transactionAmount, String approvedAmount) {
        boolean approved = "00".equals(responseCode);
        jdbc.update("INSERT INTO pending_authorization_detail (account_id, authorization_date, authorization_time,"
                + " original_auth_date, original_auth_time, card_number, transaction_id, transaction_amount,"
                + " auth_response_code, auth_response_reason, approved_amount, match_status, credit_limit,"
                + " credit_balance, merchant_id, merchant_name)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                accountId, Date.valueOf(date), time, date.toString(), time, CARD, TRANSACTION_ID,
                new BigDecimal(transactionAmount), responseCode, approved ? "0000" : "4100",
                new BigDecimal(approvedAmount), approved ? "P" : "D", new BigDecimal("5000.00"),
                new BigDecimal("250.00"), "MERCH0000000001", "LOJA EXEMPLO");
    }

    // =================================================================== apoio: leitura

    /** Todas as linhas de resumos e detalhes, coluna a coluna. */
    private record Snapshot(List<Map<String, Object>> summaries, List<Map<String, Object>> details) {
    }

    private Snapshot snapshot() {
        return new Snapshot(rows("SELECT * FROM pending_authorization_summary ORDER BY account_id"),
                rows("SELECT * FROM pending_authorization_detail ORDER BY id"));
    }

    /** O resumo e os detalhes de uma conta, coluna a coluna. */
    private record AccountState(List<Map<String, Object>> summary, List<Map<String, Object>> details) {
    }

    private AccountState accountState(long accountId) {
        return new AccountState(
                rows("SELECT * FROM pending_authorization_summary WHERE account_id = " + accountId),
                rows("SELECT * FROM pending_authorization_detail WHERE account_id = " + accountId + " ORDER BY id"));
    }

    private Map<String, Object> summaryRow(long accountId) {
        List<Map<String, Object>> found =
                rows("SELECT * FROM pending_authorization_summary WHERE account_id = " + accountId);
        return found.isEmpty() ? null : found.get(0);
    }

    private Map<String, Object> detailRow(long accountId, LocalDate date) {
        List<Map<String, Object>> found = rows("SELECT * FROM pending_authorization_detail WHERE account_id = "
                + accountId + " AND authorization_date = DATE '" + date + "'");
        assertThat(found).as("o detalhe de %s da conta %d", date, accountId).hasSize(1);
        return found.get(0);
    }

    /** As datas dos detalhes da conta, em ordem crescente. */
    private List<LocalDate> detailDates(long accountId) {
        return jdbc.queryForList("SELECT authorization_date FROM pending_authorization_detail WHERE account_id = ?"
                + " ORDER BY authorization_date, authorization_time", Date.class, accountId)
                .stream().map(Date::toLocalDate).toList();
    }

    private List<Map<String, Object>> errorRows() {
        return rows("SELECT * FROM error_log ORDER BY id");
    }

    private int count(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }

    /** Conta por uma conexão nova do pool: só vê o que foi confirmado. */
    private long countOnNewConnection(String sql) throws SQLException {
        try (Connection connection = dataSource.getConnection();
                Statement statement = connection.createStatement();
                ResultSet resultSet = statement.executeQuery(sql)) {
            resultSet.next();
            return resultSet.getLong(1);
        }
    }

    /** As linhas da consulta, com os nomes das colunas em minúsculas e as datas como {@code java.time}. */
    private List<Map<String, Object>> rows(String sql) {
        List<Map<String, Object>> normalized = new ArrayList<>();
        for (Map<String, Object> row : jdbc.queryForList(sql)) {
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

    private static int intValue(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).intValue();
    }

    private static BigDecimal decimal(Map<String, Object> row, String column) {
        return (BigDecimal) row.get(column);
    }

    private static String quoted(String value) {
        return value == null ? "(não informado)" : "\"" + value + "\"";
    }
}
