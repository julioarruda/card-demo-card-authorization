// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.example.demo.authorization.support.PurgeCallJournal;
import com.example.demo.authorization.support.PurgeCallJournal.Call;
import com.example.demo.authorization.support.PurgeCallJournal.Entry;
import com.example.demo.authorization.support.RecordingPendingAuthorizationPurgeRule;
import com.example.demo.authorization.support.RecordingPendingAuthorizationPurgeRule.DetailDecision;
import com.example.demo.authorization.support.RecordingPurgeRunLog;
import com.example.demo.authorization.support.ScriptedPendingAuthorizationPurgeStore;
import com.example.demo.authorization.support.ScriptedPendingAuthorizationPurgeStore.Operation;
import com.example.demo.authorization.support.ScriptedPendingAuthorizationPurgeStore.WrittenCheckpoint;
import com.example.demo.authorization.support.SettableClock;
import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.PurgeCountersDto;
import com.example.demo.dto.PurgeParametersDto;
import com.example.demo.dto.PurgeRunContextDto;
import com.example.demo.dto.PurgeRunMessageDto;
import com.example.demo.dto.PurgeRunResultDto;
import com.example.demo.enums.PurgeMessageType;
import com.example.demo.enums.PurgeStoreStatus;
import com.example.demo.service.AuthorizationPurgeService;
import com.example.demo.service.PendingAuthorizationPurgeRule;
import com.example.demo.service.PendingAuthorizationPurgeStore;
import com.example.demo.service.PurgeParametersResolver;
import com.example.demo.service.PurgeRunner;
import java.math.BigDecimal;
import java.sql.Date;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.BeanWrapper;
import org.springframework.beans.BeanWrapperImpl;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 010-parametros-e-controle-do-purge-de-autorizacoes (AC-1 a AC-32): uma execução do
 * purge de autorizações (UC-1) recebe quatro parâmetros (dias de expiração, frequência de checkpoint, frequência de
 * exibição e indicador de debug) com padrões para o que falta ou é inválido, grava checkpoints "RMAD" mais 4 dígitos a
 * cada número de resumos igual à frequência, mostra a mensagem de sucesso a cada número de checkpoints igual à
 * frequência de exibição, mantém contadores e termina com código 0 (fim dos dados) ou 16 (falha de checkpoint ou
 * resultado inesperado), desfazendo o trabalho posterior ao último checkpoint.
 *
 * <p>Cada teste ajusta as propriedades {@code authorization.purge-*} no bean {@link AuthorizationProperties} (texto
 * bruto, como a configuração as entrega), semeia por JDBC resumos e detalhes e chama
 * {@link AuthorizationPurgeService#runPurge()} (tipo "Execução"); os testes de "Lote" usam uma subclasse de
 * {@link PurgeRunner} que guarda o código passado a {@code exit} e nunca chama {@code System.exit}. O que se observa:
 * o {@link PurgeRunResultDto} (código, parâmetros efetivos, data de referência, contadores), as mensagens do
 * {@link RecordingPurgeRunLog}, o {@link PurgeCallJournal} (chamadas e mensagens em ordem) e, por JDBC, a tabela
 * {@code purge_checkpoint} (ENT-2) e {@code cash_balance} dos resumos.
 *
 * <p>Dados (plano, D-11), semeados por JDBC antes de cada teste que os usa: resumos das contas 1, 2, 3… (a 10ª é a conta
 * 00000000010, a 7ª a 00000000007 etc.), detalhes com cartões fictícios de prefixo 999 e a data de referência de
 * 2026-03-15 ({@link SettableClock}). O trabalho "confirmado" ou "desfeito" fica visível porque a regra de teste soma 1
 * a {@code cash_balance} do resumo, por JDBC, na transação de trabalho da execução a cada expurgo: 1,00 é o que foi
 * confirmado e 0,00 o que foi desfeito.
 *
 * <p>Substitutos ({@code @Primary}, plano D-12, em configuração aninhada para não vazarem para outros testes):
 * {@link ScriptedPendingAuthorizationPurgeStore} (delega ao {@code JpaPendingAuthorizationPurgeStore} real e devolve
 * um resultado roteirizado na N-ésima chamada), {@link RecordingPendingAuthorizationPurgeRule},
 * {@link RecordingPurgeRunLog}, {@link PurgeCallJournal} e {@link SettableClock}.
 *
 * <p>Contrato usado (plano, "Contracts", "Data model" e D-4 a D-10): {@code AuthorizationPurgeService.runPurge()};
 * {@code PurgeRunResultDto(exitCode, parameters, referenceDate, counters)}; mensagens {@code PurgeRunMessageDto(type,
 * text, accountId, resultCode, count)} com o ID da conta de 11 dígitos no texto, o código do resultado e, no fim, a
 * mensagem {@code CBPAUP0C ABENDING ...}; a execução sem interrupção termina com {@code finish()} (apaga a linha de
 * {@code purge_checkpoint}) e a interrompida deixa nela o último checkpoint e chama {@code abort()}.
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        AuthorizationPurgeControlAcceptanceTest.PurgeSupportConfiguration.class})
class AuthorizationPurgeControlAcceptanceTest {

    /** Substitutos das portas do purge, o diário e o relógio ajustável; todos {@code @Primary}. */
    @TestConfiguration(proxyBeanMethods = false)
    static class PurgeSupportConfiguration {

        @Bean
        PurgeCallJournal purgeCallJournal() {
            return new PurgeCallJournal();
        }

        @Bean
        @Primary
        SettableClock settableClock() {
            return new SettableClock();
        }

        @Bean
        @Primary
        ScriptedPendingAuthorizationPurgeStore scriptedPendingAuthorizationPurgeStore(
                @Qualifier(ScriptedPendingAuthorizationPurgeStore.DELEGATE_BEAN_NAME)
                PendingAuthorizationPurgeStore jpaStore, PurgeCallJournal journal) {
            return new ScriptedPendingAuthorizationPurgeStore(jpaStore, journal);
        }

        @Bean
        @Primary
        RecordingPendingAuthorizationPurgeRule recordingPendingAuthorizationPurgeRule(JdbcTemplate jdbc,
                @Qualifier(RecordingPendingAuthorizationPurgeRule.DEFAULT_RULE_BEAN_NAME)
                PendingAuthorizationPurgeRule defaultRule, PurgeCallJournal journal) {
            return new RecordingPendingAuthorizationPurgeRule(jdbc, defaultRule, journal);
        }

        @Bean
        @Primary
        RecordingPurgeRunLog recordingPurgeRunLog(PurgeCallJournal journal) {
            return new RecordingPurgeRunLog(journal);
        }
    }

    /** O lote do purge com {@code exit} sobrescrito: guarda o código e nunca chama {@code System.exit}. */
    private static class ExitRecordingPurgeRunner extends PurgeRunner {

        private final List<Integer> exitCodes = new ArrayList<>();

        ExitRecordingPurgeRunner(AuthorizationPurgeService purgeService, ApplicationContext context) {
            super(purgeService, context);
        }

        @Override
        protected void exit(int code) {
            exitCodes.add(code);
        }
    }

    private static final String SQL_INSERT_SUMMARY = "INSERT INTO pending_authorization_summary (account_id,"
            + " customer_id, credit_limit, cash_limit, credit_balance, cash_balance, approved_auth_count,"
            + " approved_auth_amount, declined_auth_count, declined_auth_amount)"
            + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    private static final String SQL_INSERT_DETAIL = "INSERT INTO pending_authorization_detail (account_id,"
            + " authorization_date, authorization_time, original_auth_date, original_auth_time, card_number,"
            + " transaction_id, transaction_amount, auth_response_code, auth_response_reason, approved_amount,"
            + " match_status, credit_limit, credit_balance) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)";

    /** A data de referência dos testes: a data do {@link SettableClock} ao meio-dia (2026-03-15). */
    private static final LocalDate REFERENCE_DATE = SettableClock.DEFAULT_DATE_TIME.toLocalDate();

    /** Data das autorizações semeadas quando o teste não depende da idade delas. */
    private static final LocalDate AUTH_DATE = LocalDate.of(2026, 3, 10);

    private static final String PREFIX_ABENDING = RecordingPurgeRunLog.ABENDING_PREFIX;

    @Autowired
    AuthorizationPurgeService purgeService;

    @Autowired
    AuthorizationProperties properties;

    @Autowired
    ScriptedPendingAuthorizationPurgeStore store;

    @Autowired
    RecordingPendingAuthorizationPurgeRule rule;

    @Autowired
    RecordingPurgeRunLog log;

    @Autowired
    PurgeCallJournal journal;

    @Autowired
    SettableClock clock;

    @Autowired
    @Qualifier(ScriptedPendingAuthorizationPurgeStore.DELEGATE_BEAN_NAME)
    PendingAuthorizationPurgeStore realStore;

    @Autowired
    ApplicationContext context;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        jdbc.update("DELETE FROM purge_checkpoint");
        jdbc.update("DELETE FROM pending_authorization_detail");
        jdbc.update("DELETE FROM pending_authorization_summary");
        configure("", "", "", "");
        clock.reset();
        resetDoubles();
    }

    /** Se uma execução com defeito deixou a transação de trabalho aberta na thread, desfaz, para não vazar. */
    @AfterEach
    void rollbackLeftoverWork() {
        try {
            realStore.abort();
        } catch (RuntimeException ignored) {
            // a porta real ainda pode não estar implementada; nada a desfazer
        }
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado que a execução é iniciada com dias de expiração 10, frequência de checkpoint 3, frequência de
     * exibição 2 e indicador de debug "Y", quando o purge determina os parâmetros, então os valores efetivos da
     * execução são exatamente 10, 3, 2 e debug ligado.
     */
    @Test
    @DisplayName("AC-1 os parâmetros informados 10, 3, 2 e Y são os efetivos")
    void test_ac1_parametros_10_3_2_y_sao_os_efetivos() {
        // Dado
        configure("10", "3", "2", "Y");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getParameters()).isEqualTo(new PurgeParametersDto(10, 3, 2, true));
        assertCompletedWithoutErrors(result);
    }

    /**
     * AC-2 (US-1) Dado que a execução é iniciada sem nenhum dos quatro parâmetros, quando o purge determina os
     * parâmetros, então os valores efetivos são 5 dias de expiração, frequência de checkpoint 5, frequência de exibição
     * 10 e debug desligado, e a execução segue normalmente, sem mensagem de erro.
     */
    @Test
    @DisplayName("AC-2 sem parâmetros valem 5, 5, 10 e debug desligado, sem erro")
    void test_ac2_sem_parametros_usa_5_5_10_e_debug_desligado_sem_erro() {
        // Dado: os quatro parâmetros ausentes (nulos)
        configure(null, null, null, null);

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getParameters()).isEqualTo(new PurgeParametersDto(
                PurgeParametersResolver.DEFAULT_EXPIRY_DAYS, PurgeParametersResolver.DEFAULT_CHECKPOINT_FREQUENCY,
                PurgeParametersResolver.DEFAULT_CHECKPOINT_DISPLAY_FREQUENCY, false));
        assertThat(result.getParameters()).isEqualTo(new PurgeParametersDto(5, 5, 10, false));
        assertCompletedWithoutErrors(result);
    }

    /**
     * AC-3 (US-1) Dado que os dias de expiração informados são 0 (ou "00"), quando o purge determina os parâmetros,
     * então os dias de expiração efetivos são 5.
     */
    @ParameterizedTest(name = "dias \"{0}\"")
    @ValueSource(strings = {"0", "00"})
    @DisplayName("AC-3 dias de expiração 0 ou 00 viram 5")
    void test_ac3_dias_0_ou_00_viram_5(String expiryDays) {
        // Dado
        configure(expiryDays, "", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getParameters().getExpiryDays()).isEqualTo(5);
        assertCompletedWithoutErrors(result);
    }

    /**
     * AC-4 (US-1) Dado que os dias de expiração informados não são numéricos (por exemplo "AB" ou em branco), quando o
     * purge determina os parâmetros, então os dias de expiração efetivos são 5, sem mensagem de erro, e a execução
     * segue normalmente.
     */
    @ParameterizedTest(name = "dias \"{0}\"")
    @ValueSource(strings = {"AB", "", "  "})
    @DisplayName("AC-4 dias de expiração não numéricos ou em branco viram 5, sem erro")
    void test_ac4_dias_nao_numericos_ou_em_branco_viram_5_sem_erro(String expiryDays) {
        // Dado
        configure(expiryDays, "", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getParameters().getExpiryDays()).isEqualTo(5);
        assertCompletedWithoutErrors(result);
    }

    /**
     * AC-5 (US-1) Dado que os dias de expiração informados estão fora do número inteiro de 1 a 99 de dois dígitos (por
     * exemplo 100, -3 ou 2,5), quando o purge determina os parâmetros, então eles são tratados como inválidos: os dias
     * de expiração efetivos são 5, sem mensagem de erro, e a execução segue normalmente.
     */
    @ParameterizedTest(name = "dias \"{0}\"")
    @ValueSource(strings = {"100", "-3", "2,5", "2.5"})
    @DisplayName("AC-5 dias de expiração fora de 1 a 99 viram 5, sem erro")
    void test_ac5_dias_fora_de_1_a_99_viram_5_sem_erro(String expiryDays) {
        // Dado
        configure(expiryDays, "", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getParameters().getExpiryDays()).isEqualTo(5);
        assertCompletedWithoutErrors(result);
    }

    /**
     * AC-6 (US-1) Dado que a frequência de checkpoint informada está em branco, contém só zeros (por exemplo "00000")
     * ou só caracteres nulos, e a frequência de exibição informada é 4, quando o purge determina os parâmetros, então a
     * frequência de checkpoint efetiva é 5 e a frequência de exibição efetiva continua 4: só a frequência que falta ou
     * é inválida recebe o padrão.
     */
    @ParameterizedTest(name = "frequência de checkpoint [{index}]")
    @ValueSource(strings = {"", "     ", "00000", "\0\0\0\0\0"})
    @DisplayName("AC-6 checkpoint em branco, zeros ou nulos vira 5 e a exibição 4 continua")
    void test_ac6_checkpoint_em_branco_zeros_ou_nulos_vira_5_e_exibicao_4_continua(String checkpointFrequency) {
        // Dado
        configure("", checkpointFrequency, "4", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getParameters().getCheckpointFrequency()).isEqualTo(5);
        assertThat(result.getParameters().getCheckpointDisplayFrequency()).isEqualTo(4);
        assertCompletedWithoutErrors(result);
    }

    /**
     * AC-7 (US-1) Dado que a frequência de exibição informada está em branco, contém só zeros ou só caracteres nulos, e
     * a frequência de checkpoint informada é 3, quando o purge determina os parâmetros, então a frequência de exibição
     * efetiva é 10 e a frequência de checkpoint efetiva continua 3: só a frequência que falta ou é inválida recebe o
     * padrão.
     */
    @ParameterizedTest(name = "frequência de exibição [{index}]")
    @ValueSource(strings = {"", "     ", "00000", "\0\0\0\0\0"})
    @DisplayName("AC-7 exibição em branco, zeros ou nulos vira 10 e o checkpoint 3 continua")
    void test_ac7_exibicao_em_branco_zeros_ou_nulos_vira_10_e_checkpoint_3_continua(String displayFrequency) {
        // Dado
        configure("", "3", displayFrequency, "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getParameters().getCheckpointDisplayFrequency()).isEqualTo(10);
        assertThat(result.getParameters().getCheckpointFrequency()).isEqualTo(3);
        assertCompletedWithoutErrors(result);
    }

    /**
     * AC-8 (US-1) Dado que a frequência de checkpoint informada é "ABCDE" ou -2 e a frequência de exibição informada é
     * "X1" ou 1,5, quando o purge determina os parâmetros, então elas são tratadas como inválidas e as frequências
     * efetivas são 5 e 10, sem mensagem de erro, e a execução segue normalmente.
     */
    @ParameterizedTest(name = "checkpoint \"{0}\" e exibição \"{1}\"")
    @CsvSource(delimiter = '|', value = {"ABCDE|X1", "-2|1,5"})
    @DisplayName("AC-8 frequências inválidas viram 5 e 10, sem erro")
    void test_ac8_frequencias_invalidas_viram_5_e_10_sem_erro(String checkpointFrequency, String displayFrequency) {
        // Dado
        configure("", checkpointFrequency, displayFrequency, "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getParameters().getCheckpointFrequency()).isEqualTo(5);
        assertThat(result.getParameters().getCheckpointDisplayFrequency()).isEqualTo(10);
        assertCompletedWithoutErrors(result);
    }

    /**
     * AC-9 (US-1) Dado dias de expiração efetivos 10 e, sob um mesmo resumo, uma autorização com 11 dias corridos entre
     * a data da autorização e a data de referência da execução e outra com 10 dias, quando a regra de expiração (de
     * outra funcionalidade) aplica os dias de expiração efetivos e a data de referência que esta execução lhe fornece,
     * então só a de 11 dias excede o limite; com os dias de expiração padrão 5, uma autorização de 6 dias excede o
     * limite e uma de 5 dias não.
     */
    @Test
    @DisplayName("AC-9 com 10 dias só a de 11 excede e com o padrão 5 só a de 6")
    void test_ac9_com_10_dias_so_a_de_11_excede_e_com_padrao_5_so_a_de_6() {
        // Dado: dias efetivos 10; autorizações de 11 e de 10 dias sob o mesmo resumo
        seedSummaries(1);
        LocalDate elevenDays = REFERENCE_DATE.minusDays(11);
        LocalDate tenDays = REFERENCE_DATE.minusDays(10);
        seedDetail(1, elevenDays, 1);
        seedDetail(1, tenDays, 1);
        configure("10", "", "", "");
        rule.purgeExpiredDetails();

        // Quando
        PurgeRunResultDto result = run();

        // Então: a regra recebeu 10 dias e a data de referência, e só a de 11 dias excede
        assertThat(result.getExitCode()).isZero();
        assertThat(rule.contexts()).isNotEmpty()
                .allSatisfy(c -> assertThat(c).isEqualTo(new PurgeRunContextDto(10, REFERENCE_DATE)));
        assertThat(rule.detailDecisions()).extracting(DetailDecision::authorizationDate, DetailDecision::toPurge)
                .containsExactlyInAnyOrder(tuple(elevenDays, true),
                        tuple(tenDays, false));
        assertThat(new PurgeRunContextDto(10, REFERENCE_DATE).exceedsExpiry(elevenDays)).isTrue();
        assertThat(new PurgeRunContextDto(10, REFERENCE_DATE).exceedsExpiry(tenDays)).isFalse();

        // Dado: dias padrão 5; autorizações de 6 e de 5 dias
        jdbc.update("DELETE FROM pending_authorization_detail");
        LocalDate sixDays = REFERENCE_DATE.minusDays(6);
        LocalDate fiveDays = REFERENCE_DATE.minusDays(5);
        seedDetail(1, sixDays, 1);
        seedDetail(1, fiveDays, 1);
        configure("", "", "", "");
        resetDoubles();
        rule.purgeExpiredDetails();

        // Quando
        PurgeRunResultDto defaultResult = run();

        // Então
        assertThat(defaultResult.getExitCode()).isZero();
        assertThat(rule.contexts()).isNotEmpty()
                .allSatisfy(c -> assertThat(c).isEqualTo(new PurgeRunContextDto(5, REFERENCE_DATE)));
        assertThat(rule.detailDecisions()).extracting(DetailDecision::authorizationDate, DetailDecision::toPurge)
                .containsExactlyInAnyOrder(tuple(sixDays, true),
                        tuple(fiveDays, false));
        assertThat(new PurgeRunContextDto(5, REFERENCE_DATE).exceedsExpiry(sixDays)).isTrue();
        assertThat(new PurgeRunContextDto(5, REFERENCE_DATE).exceedsExpiry(fiveDays)).isFalse();
    }

    /**
     * AC-10 (US-1) Dado uma execução iniciada às 23h50 do dia D que continua depois da meia-noite, quando o purge avalia
     * a expiração de uma autorização lida já no dia D+1, então a idade dela é contada até a data D, capturada no início
     * da execução, e não até D+1.
     */
    @Test
    @DisplayName("AC-10 a execução que cruza a meia-noite conta a idade até a data do início")
    void test_ac10_execucao_que_cruza_a_meia_noite_conta_a_idade_ate_a_data_do_inicio() {
        // Dado: início às 23h50 do dia D; no D+1 às 00h10 antes da leitura do primeiro detalhe
        LocalDate dayD = LocalDate.of(2026, 3, 15);
        clock.set(dayD.atTime(23, 50));
        seedSummaries(1);
        LocalDate tenDaysOldAtD = dayD.minusDays(10);
        LocalDate elevenDaysOldAtD = dayD.minusDays(11);
        seedDetail(1, tenDaysOldAtD, 1);
        seedDetail(1, elevenDaysOldAtD, 1);
        configure("10", "", "", "");
        rule.purgeExpiredDetails();
        store.beforeEachCall((operation, callNumber) -> {
            if (operation == Operation.READ_DETAIL && callNumber == 1) {
                clock.set(dayD.plusDays(1).atTime(0, 10));
            }
        });

        // Quando
        PurgeRunResultDto result = run();

        // Então: a idade conta até D: a de 10 dias não expira (até D+1 seria 11), a de 11 dias expira
        assertThat(clock.date()).as("o relógio já estava em D+1 durante a leitura").isEqualTo(dayD.plusDays(1));
        assertThat(result.getExitCode()).isZero();
        assertThat(result.getReferenceDate()).isEqualTo(dayD);
        assertThat(rule.contexts()).isNotEmpty().allSatisfy(c -> assertThat(c.getReferenceDate()).isEqualTo(dayD));
        assertThat(rule.detailDecisions()).extracting(DetailDecision::authorizationDate, DetailDecision::toPurge)
                .containsExactlyInAnyOrder(tuple(tenDaysOldAtD, false),
                        tuple(elevenDaysOldAtD, true));
        assertThat(rule.purgedDetails()).extracting(d -> d.getAuthorizationDate()).containsExactly(elevenDaysOldAtD);
    }

    // =================================================================== US-2

    /**
     * AC-11 (US-2) Dado debug efetivo ligado (indicador "Y"), quando o purge lê um resumo e lê um detalhe, então antes
     * de cada leitura é mostrada uma mensagem de rastreio; quando a regra do purge (de outra funcionalidade) expurga um
     * detalhe ou um resumo, antes de cada expurgo também é mostrada uma mensagem de rastreio, com o ID da conta do
     * registro expurgado.
     */
    @Test
    @DisplayName("AC-11 com debug ligado há rastreio antes de cada leitura e de cada expurgo, com a conta")
    void test_ac11_debug_ligado_rastreio_antes_de_cada_leitura_e_de_cada_expurgo_com_a_conta() {
        // Dado: conta 1 com 2 detalhes e conta 2 com 1; a regra expurga os 2 detalhes da conta 1 e o resumo da conta 2
        seedSummaries(2);
        seedDetail(1, AUTH_DATE, 1);
        seedDetail(1, AUTH_DATE, 2);
        seedDetail(2, AUTH_DATE, 1);
        rule.purgeDetailsOfAccounts(1L);
        rule.purgeSummariesOfAccounts(2L);
        configure("", "", "", "Y");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertCompletedWithoutErrors(result);
        assertThat(result.getParameters().isDebug()).isTrue();
        // 3 leituras de resumo (2 mais o fim dos dados), 5 de detalhe (3 e 2 com o "não há mais"), 2 expurgos de
        // detalhe e 1 de resumo; cada um com o rastreio logo antes
        assertTraceRightBefore(Call.READ_SUMMARY, "READ NEXT AUTH SUMMARY", 3, true);
        assertTraceRightBefore(Call.READ_DETAIL, "READ NEXT AUTH DETAIL", 5, false);
        assertTraceRightBefore(Call.PURGE_DETAIL, "PURGE AUTH DETAIL", 2, false);
        assertTraceRightBefore(Call.PURGE_SUMMARY, "PURGE AUTH SUMMARY", 1, false);
        assertThat(result.getCounters().getDetailsPurged()).isEqualTo(2);
        assertThat(result.getCounters().getSummariesPurged()).isEqualTo(1);
    }

    /**
     * AC-11 (US-2) ... enquanto essa regra não é entregue, não há expurgo e, portanto, nenhuma mensagem de rastreio de
     * expurgo.
     */
    @Test
    @DisplayName("AC-11 sem a regra de expurgo (a regra padrão) não há rastreio de expurgo")
    void test_ac11_sem_a_regra_de_expurgo_nao_ha_rastreio_de_expurgo() {
        // Dado: debug ligado e a regra padrão, que não expurga nada
        seedSummaries(2);
        seedDetail(1, AUTH_DATE, 1);
        seedDetail(2, AUTH_DATE, 1);
        configure("", "", "", "Y");

        // Quando
        PurgeRunResultDto result = run();

        // Então: há rastreio de leitura, nenhum de expurgo, nenhuma chamada de expurgo
        assertCompletedWithoutErrors(result);
        assertTraceRightBefore(Call.READ_SUMMARY, "READ NEXT AUTH SUMMARY", 3, true);
        assertTraceRightBefore(Call.READ_DETAIL, "READ NEXT AUTH DETAIL", 4, false);
        assertThat(traceCount("PURGE AUTH")).isZero();
        assertThat(journal.count(Call.PURGE_DETAIL)).isZero();
        assertThat(journal.count(Call.PURGE_SUMMARY)).isZero();
        assertThat(result.getCounters().getDetailsPurged()).isZero();
        assertThat(result.getCounters().getSummariesPurged()).isZero();
    }

    /**
     * AC-12 (US-2) Dado que o indicador de debug informado é "N", está em branco, falta, ou é qualquer valor diferente
     * de "Y" exatamente (por exemplo "y" ou "S"), quando o purge executa as mesmas leituras e expurgos de AC-11, então
     * o debug efetivo é desligado e nenhuma mensagem de rastreio é mostrada; as mensagens de erro de AC-24 a AC-29
     * continuam sendo mostradas.
     */
    @ParameterizedTest(name = "debug \"{0}\"")
    @NullSource
    @ValueSource(strings = {"N", "", "y", "S"})
    @DisplayName("AC-12 debug diferente de Y exato não mostra rastreio e mostra erro")
    void test_ac12_debug_diferente_de_y_exato_nao_mostra_rastreio_e_mostra_erro(String debug) {
        // Dado: dois resumos com um detalhe cada, tudo expurgado, e a leitura do 3º resumo falha
        seedSummaries(2);
        seedDetail(1, AUTH_DATE, 1);
        seedDetail(2, AUTH_DATE, 1);
        rule.purgeDetailsOfAccounts(1L, 2L);
        rule.purgeSummariesOfAccounts(1L, 2L);
        store.script(Operation.READ_SUMMARY, 3, ScriptedPendingAuthorizationPurgeStore.result(
                PurgeStoreStatus.UNAVAILABLE, "UNAVAILABLE 08001"));
        configure("", "", "", debug);

        // Quando
        PurgeRunResultDto result = run();

        // Então: o debug efetivo é desligado, as leituras e os expurgos aconteceram e não há nenhum rastreio
        assertThat(result.getParameters().isDebug()).isFalse();
        assertThat(journal.count(Call.PURGE_DETAIL)).isEqualTo(2);
        assertThat(journal.count(Call.PURGE_SUMMARY)).isEqualTo(2);
        assertThat(log.messagesOf(PurgeMessageType.TRACE)).isEmpty();
        // e as mensagens de erro continuam: o diagnóstico e o ABENDING
        assertThat(result.getExitCode()).isEqualTo(16);
        assertThat(log.diagnostics()).hasSize(1);
        assertThat(log.abendings()).hasSize(1);
    }

    // =================================================================== US-3

    /**
     * AC-13 (US-3) Dado frequência de checkpoint efetiva 5 e 12 resumos no banco, quando o purge os processa, então é
     * gravado um checkpoint com o identificador "RMAD0000" logo depois do 5º resumo e outro com "RMAD0001" logo depois
     * do 10º; a contagem de resumos desde o último checkpoint volta a zero depois de cada um; os resumos 11 e 12 não
     * completam a frequência e não geram checkpoint; o trabalho deles é confirmado no fim da execução sem gravar
     * checkpoint "RMAD" (nenhum "RMAD0002" é gravado).
     */
    @Test
    @DisplayName("AC-13 frequência 5 e 12 resumos grava RMAD0000 e RMAD0001 e confirma o resto sem checkpoint")
    void test_ac13_frequencia_5_e_12_resumos_grava_rmad0000_e_rmad0001_e_confirma_o_resto_sem_checkpoint() {
        // Dado
        seedSummaries(12);
        rule.purgeAllSummaries();
        configure("", "5", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então: 5 leituras, checkpoint, 5 leituras, checkpoint, 2 leituras e o fim dos dados, o fim da execução
        assertCompletedWithoutErrors(result);
        assertThat(operationSequence(Call.READ_SUMMARY, Call.WRITE_CHECKPOINT, Call.FINISH))
                .containsExactly("R", "R", "R", "R", "R", "W", "R", "R", "R", "R", "R", "W", "R", "R", "R", "F");
        assertThat(store.writtenCheckpoints()).extracting(WrittenCheckpoint::checkpointId, WrittenCheckpoint::lastAccountId)
                .containsExactly(tuple("RMAD0000", 5L),
                        tuple("RMAD0001", 10L));
        assertThat(store.writtenCheckpoints()).extracting(WrittenCheckpoint::writtenAt)
                .containsOnly(clock.dateTime());
        assertThat(store.writtenCheckpointIds()).doesNotContain("RMAD0002");
        // a contagem desde o último checkpoint voltou a zero depois de cada um: sobram os resumos 11 e 12
        assertThat(result.getCounters().getSummariesRead()).isEqualTo(12);
        assertThat(result.getCounters().getSummariesSinceCheckpoint()).isEqualTo(2);
        assertThat(result.getCounters().getCheckpointIdCounter()).isEqualTo(2);
        // o trabalho dos 12 resumos está confirmado e nenhuma linha de checkpoint sobrou
        assertWorkConfirmedUpTo(12, 12);
        assertThat(checkpointRows()).isEmpty();
    }

    /**
     * AC-14 (US-3) Dado frequência de checkpoint efetiva 2 e dois resumos lidos, um sem nenhum detalhe e outro sem
     * nenhum detalhe expirado, quando o purge os processa, então os dois contam para a frequência e um checkpoint é
     * gravado depois do 2º, embora nada tenha sido expurgado.
     */
    @Test
    @DisplayName("AC-14 resumo sem detalhe e sem expirado contam para a frequência")
    void test_ac14_resumo_sem_detalhe_e_sem_expirado_contam_para_a_frequencia() {
        // Dado: a conta 1 sem detalhes e a conta 2 com um detalhe que a regra padrão não expurga
        seedSummaries(2);
        seedDetail(2, AUTH_DATE, 1);
        configure("", "2", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertCompletedWithoutErrors(result);
        assertThat(operationSequence(Call.READ_SUMMARY, Call.WRITE_CHECKPOINT, Call.FINISH))
                .containsExactly("R", "R", "W", "R", "F");
        assertThat(store.writtenCheckpoints()).extracting(WrittenCheckpoint::checkpointId, WrittenCheckpoint::lastAccountId)
                .containsExactly(tuple("RMAD0000", 2L));
        assertThat(result.getCounters().getDetailsPurged()).isZero();
        assertThat(result.getCounters().getSummariesPurged()).isZero();
    }

    /**
     * AC-15 (US-3) Dado que o checkpoint "RMAD0000" foi gravado depois do 5º resumo, quando a execução termina depois
     * disso com código 16, então todos os expurgos feitos nos 5 primeiros resumos permanecem confirmados e o trabalho
     * feito depois de "RMAD0000" é desfeito.
     */
    @Test
    @DisplayName("AC-15 término 16 depois de RMAD0000 mantém os 5 primeiros e desfaz o resto")
    void test_ac15_termino_16_depois_de_rmad0000_mantem_os_5_primeiros_e_desfaz_o_resto() {
        // Dado: 8 resumos, todos expurgados; a leitura do 8º resumo falha depois de 7 processados
        seedSummaries(8);
        rule.purgeAllSummaries();
        store.script(Operation.READ_SUMMARY, 8, ScriptedPendingAuthorizationPurgeStore.result(
                PurgeStoreStatus.FAILED, "FAILED 08006"));
        configure("", "5", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getExitCode()).isEqualTo(16);
        assertThat(store.writtenCheckpointIds()).containsExactly("RMAD0000");
        assertThat(checkpointRows()).containsExactly("RMAD0000|5");
        assertWorkConfirmedUpTo(8, 5);
    }

    /**
     * AC-16 (US-3) Dado uma execução que grava vários checkpoints com sucesso, quando o 7º e o 124º checkpoints são
     * gravados, então seus identificadores são "RMAD0006" e "RMAD0123": sempre 8 posições, o texto fixo "RMAD" seguido
     * do contador com 4 dígitos e zeros à esquerda, que sobe 1 a cada checkpoint gravado com sucesso.
     */
    @Test
    @DisplayName("AC-16 o sétimo e o 124º checkpoints são RMAD0006 e RMAD0123")
    void test_ac16_setimo_e_124o_checkpoints_sao_rmad0006_e_rmad0123() {
        // Dado: frequência 1 e 124 resumos
        seedSummaries(124);
        configure("", "1", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertCompletedWithoutErrors(result);
        List<String> ids = store.writtenCheckpointIds();
        assertThat(ids).hasSize(124);
        assertThat(ids.get(6)).isEqualTo("RMAD0006");
        assertThat(ids.get(123)).isEqualTo("RMAD0123");
        for (int i = 0; i < ids.size(); i++) {
            assertThat(ids.get(i)).as("identificador do checkpoint %d", i + 1).isEqualTo(String.format("RMAD%04d", i));
        }
    }

    /**
     * AC-17 (US-3) Dado que o checkpoint "RMAD9999" acaba de ser gravado com sucesso, quando o checkpoint seguinte é
     * gravado na mesma execução, então seu identificador é "RMAD0000".
     */
    @Test
    @DisplayName("AC-17 depois de RMAD9999 vem RMAD0000")
    void test_ac17_depois_de_rmad9999_vem_rmad0000() {
        // Dado: frequência 1 e 10 001 resumos sem detalhe, semeados em lote
        seedSummaries(10_001);
        configure("", "1", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertCompletedWithoutErrors(result);
        List<String> ids = store.writtenCheckpointIds();
        assertThat(ids).hasSize(10_001);
        assertThat(ids.get(9_998)).isEqualTo("RMAD9998");
        assertThat(ids.get(9_999)).isEqualTo("RMAD9999");
        assertThat(ids.get(10_000)).isEqualTo("RMAD0000");
    }

    /**
     * AC-18 (US-3) Dado frequência de checkpoint efetiva 5, frequência de exibição efetiva 2 e 25 resumos, quando o
     * purge os processa, então 5 checkpoints são gravados e a mensagem de sucesso de checkpoint é mostrada só depois do
     * 2º e do 4º, trazendo o total de resumos lidos até ali (10 e 20) e o ID da conta do resumo corrente; depois do 1º,
     * do 3º e do 5º não há mensagem de sucesso; o resultado é o mesmo com o debug efetivo ligado ou desligado.
     */
    @ParameterizedTest(name = "debug \"{0}\"")
    @ValueSource(strings = {"Y", "N"})
    @DisplayName("AC-18 frequências 5 e 2 com 25 resumos: mensagem só depois do 2º e do 4º checkpoints")
    void test_ac18_frequencias_5_e_2_com_25_resumos_mensagem_so_depois_do_2o_e_4o(String debug) {
        // Dado
        seedSummaries(25);
        configure("", "5", "2", debug);

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertCompletedWithoutErrors(result);
        assertThat(store.writtenCheckpointIds())
                .containsExactly("RMAD0000", "RMAD0001", "RMAD0002", "RMAD0003", "RMAD0004");
        assertThat(checkpointAndSuccessMessageSequence()).containsExactly("W", "W", "M", "W", "W", "M", "W");
        List<PurgeRunMessageDto> successes = log.messagesOf(PurgeMessageType.CHECKPOINT_SUCCESS);
        assertThat(successes).extracting(PurgeRunMessageDto::getCount).containsExactly(10L, 20L);
        assertThat(successes).extracting(PurgeRunMessageDto::getAccountId).containsExactly(10L, 20L);
        assertThat(successes.get(0).getText()).contains(account(10));
        assertThat(successes.get(1).getText()).contains(account(20));
    }

    /**
     * AC-19 (US-3) Dado frequência de exibição efetiva 10 (padrão) e debug efetivo desligado, quando os 9 primeiros
     * checkpoints são gravados com sucesso, então nenhuma mensagem de sucesso de checkpoint é mostrada; quando o 10º é
     * gravado, a mensagem é mostrada, mesmo com o debug desligado, e a contagem de checkpoints desde a última mensagem
     * volta a zero.
     */
    @Test
    @DisplayName("AC-19 exibição padrão: mensagem só no 10º checkpoint com o debug desligado")
    void test_ac19_exibicao_padrao_mensagem_so_no_10o_checkpoint_com_debug_desligado() {
        // Dado: frequência de checkpoint 1, exibição padrão, debug desligado e 12 resumos
        seedSummaries(12);
        configure("", "1", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então: nenhuma mensagem nos 9 primeiros, a mensagem depois do 10º e a contagem recomeça: sobram 2
        assertCompletedWithoutErrors(result);
        assertThat(result.getParameters()).isEqualTo(new PurgeParametersDto(5, 1, 10, false));
        assertThat(checkpointAndSuccessMessageSequence())
                .containsExactly("W", "W", "W", "W", "W", "W", "W", "W", "W", "W", "M", "W", "W");
        assertThat(log.messagesOf(PurgeMessageType.CHECKPOINT_SUCCESS)).singleElement().satisfies(m -> {
            assertThat(m.getCount()).isEqualTo(10L);
            assertThat(m.getAccountId()).isEqualTo(10L);
        });
        assertThat(result.getCounters().getCheckpointsSinceMessage()).isEqualTo(2);
    }

    /**
     * AC-20 (US-3) Dado frequência de checkpoint efetiva 5, uma execução que gravou "RMAD0000" e "RMAD0001" (10
     * resumos confirmados) e terminou com código 16 durante o 13º resumo, quando a execução seguinte é iniciada, só com
     * os quatro parâmetros de sempre, então ela percebe que a anterior não terminou normalmente e retoma
     * automaticamente a partir do 11º resumo, sem reprocessar os 10 confirmados; o trabalho dos resumos 11 a 13 da
     * execução interrompida foi desfeito; o contador do identificador recomeça em 0000, de modo que o primeiro
     * checkpoint da nova execução é "RMAD0000"; e o resultado final no banco é o mesmo de uma execução sem
     * interrupção.
     */
    @Test
    @DisplayName("AC-20 a execução seguinte retoma do 11º resumo com RMAD0000 e o mesmo resultado final")
    void test_ac20_execucao_seguinte_retoma_do_11o_resumo_com_rmad0000_e_mesmo_resultado_final() {
        // Dado: 15 resumos, todos expurgados; a primeira execução falha no expurgo do 13º resumo
        seedSummaries(15);
        rule.purgeAllSummaries();
        rule.scriptSummaryPurge(13, ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.FAILED,
                "FAILED 23505"));
        configure("", "5", "", "");

        // Quando: a primeira execução
        PurgeRunResultDto interrupted = run();

        // Então: terminou com 16, ficou RMAD0001 (conta 10) e o trabalho dos resumos 11 a 13 foi desfeito
        assertThat(interrupted.getExitCode()).isEqualTo(16);
        assertThat(store.writtenCheckpointIds()).containsExactly("RMAD0000", "RMAD0001");
        assertThat(checkpointRows()).containsExactly("RMAD0001|10");
        assertWorkConfirmedUpTo(15, 10);

        // Quando: a execução seguinte, com os mesmos quatro parâmetros
        resetDoubles();
        rule.purgeAllSummaries();
        PurgeRunResultDto resumed = run();

        // Então: retoma depois da conta 10, sem reprocessar os confirmados, com o identificador em RMAD0000
        assertCompletedWithoutErrors(resumed);
        assertThat(journal.entriesOf(Call.READ_SUMMARY).get(0).detail()).isEqualTo("after=10");
        assertThat(rule.purgedSummaryAccounts()).containsExactly(11L, 12L, 13L, 14L, 15L);
        assertThat(resumed.getCounters().getSummariesRead()).isEqualTo(5);
        assertThat(store.writtenCheckpoints()).extracting(WrittenCheckpoint::checkpointId, WrittenCheckpoint::lastAccountId)
                .containsExactly(tuple("RMAD0000", 15L));
        assertThat(checkpointRows()).isEmpty();
        assertWorkConfirmedUpTo(15, 15);

        // O resultado final é o de uma execução sem interrupção sobre os mesmos dados
        List<Map<String, Object>> afterResume = summaryRows();
        jdbc.update("DELETE FROM pending_authorization_summary");
        seedSummaries(15);
        resetDoubles();
        rule.purgeAllSummaries();
        PurgeRunResultDto uninterrupted = run();
        assertCompletedWithoutErrors(uninterrupted);
        assertThat(summaryRows()).isEqualTo(afterResume);
    }

    // =================================================================== US-4

    /**
     * AC-21 (US-4) Dado o início de uma execução, quando o purge prepara o processamento, antes de ler o primeiro
     * resumo, então os contadores de resumos lidos, resumos expurgados, detalhes lidos, detalhes expurgados, resumos
     * desde o último checkpoint e checkpoints desde a última mensagem de sucesso valem zero, e o contador do
     * identificador do checkpoint vale 0000.
     */
    @Test
    @DisplayName("AC-21 os contadores e o identificador começam em zero em cada execução")
    void test_ac21_contadores_e_identificador_comecam_em_zero_em_cada_execucao() {
        // Dado: uma execução com dados deixa os contadores diferentes de zero
        seedSummaries(7);
        seedDetail(1, AUTH_DATE, 1);
        seedDetail(1, AUTH_DATE, 2);
        rule.purgeDetailsOfAccounts(1L);
        rule.purgeSummariesOfAccounts(1L);
        configure("", "5", "2", "");
        PurgeRunResultDto first = run();
        assertCompletedWithoutErrors(first);
        assertThat(first.getCounters()).isEqualTo(new PurgeCountersDto(7, 1, 2, 2, 2, 1, 1));

        // Quando: a execução seguinte, sem resumo nenhum
        jdbc.update("DELETE FROM pending_authorization_detail");
        jdbc.update("DELETE FROM pending_authorization_summary");
        resetDoubles();
        PurgeRunResultDto second = run();

        // Então: todos os contadores e o identificador valem zero
        assertCompletedWithoutErrors(second);
        assertThat(second.getCounters()).isEqualTo(new PurgeCountersDto(0, 0, 0, 0, 0, 0, 0));
    }

    /**
     * AC-22 (US-4) Dado 3 resumos com 7 detalhes ao todo, quando a execução termina normalmente, então os contadores
     * valem 3 resumos lidos e 7 detalhes lidos, e os contadores de expurgados são mantidos: enquanto a regra de
     * expiração e o expurgo (de outra funcionalidade) não são entregues, valem 0 detalhes expurgados e 0 resumos
     * expurgados; quando essa regra expurga 2 detalhes e 1 resumo, valem 2 e 1. Nenhuma mensagem com esses totais é
     * mostrada no fim da execução, e os contadores de expurgados não aparecem em nenhuma mensagem.
     */
    @Test
    @DisplayName("AC-22 três resumos e sete detalhes lidos e expurgados, sem mensagem de totais")
    void test_ac22_tres_resumos_e_sete_detalhes_lidos_e_expurgados_sem_mensagem_de_totais() {
        // Dado: 3 resumos com 2, 3 e 2 detalhes; a regra padrão não expurga nada
        seedSummaries(3);
        seedDetails(1, 2);
        seedDetails(2, 3);
        seedDetails(3, 2);

        // Quando
        PurgeRunResultDto notPurged = run();

        // Então
        assertThat(notPurged.getExitCode()).isZero();
        assertThat(notPurged.getCounters().getSummariesRead()).isEqualTo(3);
        assertThat(notPurged.getCounters().getDetailsRead()).isEqualTo(7);
        assertThat(notPurged.getCounters().getDetailsPurged()).isZero();
        assertThat(notPurged.getCounters().getSummariesPurged()).isZero();
        assertThat(log.messages()).as("nenhuma mensagem com os totais no fim da execução").isEmpty();

        // Quando: a regra expurga 2 detalhes (os da conta 1) e 1 resumo (o da conta 3)
        resetDoubles();
        rule.purgeDetailsOfAccounts(1L);
        rule.purgeSummariesOfAccounts(3L);
        PurgeRunResultDto purged = run();

        // Então
        assertThat(purged.getExitCode()).isZero();
        assertThat(purged.getCounters().getSummariesRead()).isEqualTo(3);
        assertThat(purged.getCounters().getDetailsRead()).isEqualTo(7);
        assertThat(purged.getCounters().getDetailsPurged()).isEqualTo(2);
        assertThat(purged.getCounters().getSummariesPurged()).isEqualTo(1);
        assertThat(log.messages()).as("nenhuma mensagem com os totais, nem com os de expurgados").isEmpty();
    }

    /**
     * AC-23 (US-4) Dado um resumo com 4 detalhes, quando o purge lê os 4 detalhes, então só o contador de detalhes
     * lidos aumenta, em 4; os contadores de resumos lidos e de resumos desde o último checkpoint aumentam apenas 1, pela
     * leitura do resumo.
     */
    @Test
    @DisplayName("AC-23 quatro detalhes somam só detalhes lidos")
    void test_ac23_quatro_detalhes_somam_so_detalhes_lidos() {
        // Dado
        seedSummaries(1);
        seedDetails(1, 4);

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertCompletedWithoutErrors(result);
        assertThat(result.getCounters().getDetailsRead()).isEqualTo(4);
        assertThat(result.getCounters().getSummariesRead()).isEqualTo(1);
        assertThat(result.getCounters().getSummariesSinceCheckpoint()).isEqualTo(1);
    }

    // =================================================================== US-5

    /**
     * AC-24 (US-5) Dado frequência de checkpoint efetiva 5, o checkpoint "RMAD0000" gravado e o 10º resumo, da conta
     * 00000000010, acabado de processar, quando a gravação do checkpoint "RMAD0001" falha, então é mostrada a mensagem
     * de falha de checkpoint com a causa da falha, o total de resumos lidos (10) e o ID da conta 00000000010, seguida
     * da mensagem "CBPAUP0C ABENDING ..."; a execução termina imediatamente com código 16, sem ler outro resumo; o
     * trabalho dos resumos 6 a 10 é desfeito e o dos resumos 1 a 5 permanece confirmado.
     */
    @Test
    @DisplayName("AC-24 falha do RMAD0001: mensagem, ABENDING, 16 e desfaz os resumos 6 a 10")
    void test_ac24_falha_do_rmad0001_mensagem_abending_16_e_desfaz_6_a_10() {
        // Dado: 12 resumos expurgados; a 2ª gravação de checkpoint (RMAD0001) falha
        seedSummaries(12);
        rule.purgeAllSummaries();
        store.script(Operation.WRITE_CHECKPOINT, 2, ScriptedPendingAuthorizationPurgeStore.result(
                PurgeStoreStatus.FAILED, "FAILED 40001"));
        configure("", "5", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getExitCode()).isEqualTo(16);
        assertDiagnosticThenAbending(10L, 10L, "FAILED 40001");
        assertThat(store.writtenCheckpointIds()).containsExactly("RMAD0000", "RMAD0001");
        assertThat(journal.count(Call.READ_SUMMARY)).as("nenhum outro resumo lido").isEqualTo(10);
        assertThat(checkpointRows()).containsExactly("RMAD0000|5");
        assertWorkConfirmedUpTo(12, 5);
    }

    /** AC-24 (US-5) ... a execução termina com código 16: o lote passa 16 a {@code exit}. */
    @Test
    @DisplayName("AC-24 o lote sai com código 16")
    void test_ac24_lote_sai_com_codigo_16() {
        // Dado: 3 resumos e a leitura do 2º falha
        seedSummaries(3);
        store.script(Operation.READ_SUMMARY, 2, ScriptedPendingAuthorizationPurgeStore.result(
                PurgeStoreStatus.FAILED, "FAILED 08006"));
        ExitRecordingPurgeRunner runner = new ExitRecordingPurgeRunner(purgeService, context);

        // Quando
        runner.run(new DefaultApplicationArguments());

        // Então: o código da execução é o que vai para exit, uma vez, sem System.exit
        assertThat(runner.exitCodes).containsExactly(16);
    }

    /**
     * AC-25 (US-5) Dado uma execução que já leu 7 resumos, o último da conta 00000000007, quando a leitura do próximo
     * resumo devolve um resultado diferente de "resumo lido" e de "fim dos dados" (por exemplo, o banco fica
     * indisponível), então é mostrada uma mensagem com o código do resultado, o ID da conta 00000000007 e o total de 7
     * resumos lidos, seguida de "CBPAUP0C ABENDING ...", e a execução termina imediatamente com código 16, desfazendo o
     * trabalho feito desde o último checkpoint.
     */
    @Test
    @DisplayName("AC-25 leitura de resumo inesperada depois de 7 termina com 16")
    void test_ac25_leitura_de_resumo_inesperada_depois_de_7_termina_com_16() {
        // Dado: 7 resumos expurgados; a 8ª leitura de resumo devolve banco indisponível
        seedSummaries(7);
        rule.purgeAllSummaries();
        store.script(Operation.READ_SUMMARY, 8, ScriptedPendingAuthorizationPurgeStore.result(
                PurgeStoreStatus.UNAVAILABLE, "UNAVAILABLE 08001"));
        configure("", "5", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getExitCode()).isEqualTo(16);
        assertDiagnosticThenAbending(7L, 7L, "UNAVAILABLE 08001");
        assertThat(checkpointRows()).containsExactly("RMAD0000|5");
        assertWorkConfirmedUpTo(7, 5);
    }

    /**
     * AC-26 (US-5) Dado uma execução lendo o próximo resumo, quando a leitura devolve "registro não encontrado" em vez
     * de "fim dos dados", então esse resultado é tratado como inesperado, como em AC-25, e a execução termina com
     * código 16.
     */
    @Test
    @DisplayName("AC-26 registro não encontrado na leitura do resumo é inesperado")
    void test_ac26_registro_nao_encontrado_na_leitura_do_resumo_e_inesperado() {
        // Dado: 3 resumos; a 2ª leitura devolve "registro não encontrado"
        seedSummaries(3);
        store.script(Operation.READ_SUMMARY, 2, ScriptedPendingAuthorizationPurgeStore.result(
                PurgeStoreStatus.NOT_FOUND, "NOT_FOUND"));

        // Quando
        PurgeRunResultDto result = run();

        // Então
        assertThat(result.getExitCode()).isEqualTo(16);
        assertDiagnosticThenAbending(1L, 1L, "NOT_FOUND");
        assertThat(journal.count(Call.READ_SUMMARY)).isEqualTo(2);
        assertThat(journal.count(Call.FINISH)).as("não terminou normalmente").isZero();
    }

    /**
     * AC-27 (US-5) Dado uma execução que já leu 15 detalhes e está no resumo da conta 00000000003, quando a leitura do
     * próximo detalhe devolve um resultado diferente de "detalhe lido" e de "não há mais detalhes", então é mostrada
     * uma mensagem com o código do resultado, o ID da conta 00000000003 e o total de 15 detalhes lidos, seguida de
     * "CBPAUP0C ABENDING ...", e a execução termina imediatamente com código 16, desfazendo o trabalho feito desde o
     * último checkpoint.
     */
    @Test
    @DisplayName("AC-27 leitura de detalhe inesperada depois de 15 termina com 16")
    void test_ac27_leitura_de_detalhe_inesperada_depois_de_15_termina_com_16() {
        // Dado: conta 1 com 7 detalhes, conta 2 com 8 e conta 3 com 2; os resumos são expurgados. As leituras de detalhe
        // são 8 na conta 1 (7 mais o "não há mais"), 9 na conta 2 e a 18ª, a primeira da conta 3, falha: 15 já lidos
        seedSummaries(3);
        seedDetails(1, 7);
        seedDetails(2, 8);
        seedDetails(3, 2);
        rule.purgeAllSummaries();
        store.script(Operation.READ_DETAIL, 18, ScriptedPendingAuthorizationPurgeStore.result(
                PurgeStoreStatus.FAILED, "FAILED 08006"));
        configure("", "5", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então: sem checkpoint, o trabalho dos resumos 1 e 2 é desfeito
        assertThat(result.getExitCode()).isEqualTo(16);
        assertDiagnosticThenAbending(3L, 15L, "FAILED 08006");
        assertThat(journal.count(Call.READ_DETAIL)).isEqualTo(18);
        assertThat(checkpointRows()).isEmpty();
        assertWorkConfirmedUpTo(3, 0);
    }

    /**
     * AC-28 (US-5) Dado um detalhe expirado, ou um resumo que deve ser expurgado, da conta 00000000004, quando o
     * expurgo desse registro, feito pela regra do purge (de outra funcionalidade), devolve um resultado diferente de
     * sucesso, então é mostrada uma mensagem com o código do resultado e o ID da conta 00000000004, seguida de "CBPAUP0C
     * ABENDING ...", e a execução termina imediatamente com código 16, desfazendo o trabalho feito desde o último
     * checkpoint.
     */
    @ParameterizedTest(name = "expurgo de {0}")
    @ValueSource(strings = {"detalhe", "resumo"})
    @DisplayName("AC-28 expurgo sem sucesso termina com 16")
    void test_ac28_expurgo_sem_sucesso_termina_com_16(String kind) {
        // Dado: 5 resumos com um detalhe cada; os resumos 1 a 3 são expurgados com sucesso e o expurgo do registro da
        // conta 4 (detalhe ou resumo) não tem sucesso
        seedSummaries(5);
        for (long account = 1; account <= 5; account++) {
            seedDetail(account, AUTH_DATE, 1);
        }
        if ("detalhe".equals(kind)) {
            rule.purgeSummariesOfAccounts(1L, 2L, 3L);
            rule.purgeDetailsOfAccounts(4L);
            rule.scriptDetailPurge(1, ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.FAILED,
                    "FAILED 23505"));
        } else {
            rule.purgeSummariesOfAccounts(1L, 2L, 3L, 4L);
            rule.scriptSummaryPurge(4, ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.FAILED,
                    "FAILED 23505"));
        }
        configure("", "5", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então: termina com 16, sem ler o 5º resumo, e o trabalho desde o último checkpoint (todo ele) é desfeito
        assertThat(result.getExitCode()).isEqualTo(16);
        assertDiagnosticThenAbending(4L, null, "FAILED 23505");
        assertThat(journal.count(Call.READ_SUMMARY)).isEqualTo(4);
        assertThat(journal.count(Call.FINISH)).isZero();
        assertThat(checkpointRows()).isEmpty();
        assertWorkConfirmedUpTo(5, 0);
    }

    /** AC-28 (US-5) ... enquanto essa regra não é entregue, não há expurgo e este caso não ocorre. */
    @Test
    @DisplayName("AC-28 sem a regra de expurgo (a regra padrão) nada é expurgado")
    void test_ac28_sem_a_regra_de_expurgo_nada_e_expurgado() {
        // Dado: a regra padrão e resumos com detalhes
        seedSummaries(3);
        seedDetails(1, 2);
        seedDetails(2, 2);
        seedDetails(3, 2);

        // Quando
        PurgeRunResultDto result = run();

        // Então: nenhum expurgo pedido, nenhum erro
        assertCompletedWithoutErrors(result);
        assertThat(journal.count(Call.PURGE_DETAIL)).isZero();
        assertThat(journal.count(Call.PURGE_SUMMARY)).isZero();
        assertThat(result.getCounters().getDetailsPurged()).isZero();
        assertThat(result.getCounters().getSummariesPurged()).isZero();
        assertWorkConfirmedUpTo(3, 0);
    }

    /**
     * AC-29 (US-5) Dado que o banco está indisponível quando a execução começa, quando o purge tenta ler o primeiro
     * resumo, então a execução termina com código 16 e a mensagem de AC-25 (total de 0 resumos lidos), sem expurgar nada
     * e sem gravar checkpoint.
     */
    @Test
    @DisplayName("AC-29 banco indisponível no início termina com 16 sem checkpoint")
    void test_ac29_banco_indisponivel_no_inicio_termina_com_16_sem_checkpoint() {
        // Dado: o banco indisponível ao abrir a execução
        seedSummaries(3);
        rule.purgeAllSummaries();
        store.script(Operation.START, 1, ScriptedPendingAuthorizationPurgeStore.result(
                PurgeStoreStatus.UNAVAILABLE, "UNAVAILABLE 08001"));

        // Quando
        PurgeRunResultDto result = run();

        // Então: 16, mensagem com 0 resumos lidos, nada expurgado e nenhum checkpoint
        assertThat(result.getExitCode()).isEqualTo(16);
        assertDiagnosticThenAbending(null, 0L, "UNAVAILABLE 08001");
        assertThat(journal.count(Call.WRITE_CHECKPOINT)).isZero();
        assertThat(journal.count(Call.PURGE_DETAIL) + journal.count(Call.PURGE_SUMMARY)).isZero();
        assertThat(checkpointRows()).isEmpty();
        assertWorkConfirmedUpTo(3, 0);
    }

    /** As causas de AC-24 a AC-29 do teste de AC-30. */
    enum AbendCause {
        CHECKPOINT_FAILURE, SUMMARY_READ_UNEXPECTED, SUMMARY_NOT_FOUND, DETAIL_READ_UNEXPECTED, DETAIL_PURGE_FAILURE,
        SUMMARY_PURGE_FAILURE, DATABASE_UNAVAILABLE_AT_START
    }

    /**
     * AC-30 (US-5) Dado uma execução que terminou com código 16 por qualquer das causas de AC-24 a AC-29, quando se
     * examina o que aconteceu depois da mensagem "CBPAUP0C ABENDING ...", então nenhum outro resumo ou detalhe foi lido
     * ou expurgado, nenhum checkpoint foi gravado e nenhuma mensagem de sucesso de checkpoint foi mostrada.
     */
    @ParameterizedTest(name = "causa {0}")
    @EnumSource(AbendCause.class)
    @DisplayName("AC-30 depois do ABENDING nada mais é feito")
    void test_ac30_depois_do_abending_nada_mais_e_feito(AbendCause cause) {
        // Dado: 6 resumos com 2 detalhes cada, tudo expurgado, frequência 2, exibição 1 e uma causa de término com 16
        seedSummaries(6);
        for (long account = 1; account <= 6; account++) {
            seedDetails(account, 2);
        }
        rule.purgeDetailsOfAccounts(1L, 2L, 3L, 4L, 5L, 6L);
        rule.purgeSummariesOfAccounts(1L, 2L, 3L, 4L, 5L, 6L);
        configure("", "2", "1", "Y");
        switch (cause) {
            case CHECKPOINT_FAILURE -> store.script(Operation.WRITE_CHECKPOINT, 2,
                    ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.FAILED, "FAILED 40001"));
            case SUMMARY_READ_UNEXPECTED -> store.script(Operation.READ_SUMMARY, 4,
                    ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.UNAVAILABLE, "UNAVAILABLE 08001"));
            case SUMMARY_NOT_FOUND -> store.script(Operation.READ_SUMMARY, 3,
                    ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.NOT_FOUND, "NOT_FOUND"));
            case DETAIL_READ_UNEXPECTED -> store.script(Operation.READ_DETAIL, 5,
                    ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.FAILED, "FAILED 08006"));
            case DETAIL_PURGE_FAILURE -> rule.scriptDetailPurge(3,
                    ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.FAILED, "FAILED 23505"));
            case SUMMARY_PURGE_FAILURE -> rule.scriptSummaryPurge(3,
                    ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.FAILED, "FAILED 23505"));
            case DATABASE_UNAVAILABLE_AT_START -> store.script(Operation.START, 1,
                    ScriptedPendingAuthorizationPurgeStore.result(PurgeStoreStatus.UNAVAILABLE, "UNAVAILABLE 08001"));
            default -> throw new IllegalStateException("causa sem roteiro: " + cause);
        }

        // Quando
        PurgeRunResultDto result = run();

        // Então: código 16, um único diagnóstico seguido de um único ABENDING, e depois dele só o abort()
        assertThat(result.getExitCode()).isEqualTo(16);
        assertThat(log.diagnostics()).hasSize(1);
        assertThat(log.abendings()).hasSize(1);
        List<Entry> entries = journal.entries();
        int abendingIndex = -1;
        for (int i = 0; i < entries.size(); i++) {
            Entry entry = entries.get(i);
            if (entry.call() == Call.MESSAGE && RecordingPurgeRunLog.isAbending(entry.message())) {
                abendingIndex = i;
            }
        }
        assertThat(abendingIndex).as("a mensagem ABENDING no diário").isPositive();
        assertThat(entries.subList(abendingIndex + 1, entries.size())).as("depois do ABENDING")
                .extracting(Entry::call).containsExactly(Call.ABORT);
        assertThat(journal.count(Call.FINISH)).isZero();
        assertThat(journal.count(Call.ABORT)).isEqualTo(1);
    }

    /**
     * AC-31 (US-5) Dado uma execução que processou todos os resumos sem falha, quando a leitura do próximo resumo
     * devolve "fim dos dados", então o processamento termina sem mensagem de erro; todo o trabalho feito, inclusive o
     * dos resumos posteriores ao último checkpoint, fica confirmado no fim da execução sem gravar checkpoint "RMAD";
     * nenhuma mensagem com os totais dos contadores é mostrada; e a execução termina com código 0.
     */
    @Test
    @DisplayName("AC-31 fim dos dados confirma tudo sem checkpoint e termina com 0")
    void test_ac31_fim_dos_dados_confirma_tudo_sem_checkpoint_e_codigo_0() {
        // Dado: 7 resumos expurgados e frequência 5
        seedSummaries(7);
        rule.purgeAllSummaries();
        configure("", "5", "", "");

        // Quando
        PurgeRunResultDto result = run();

        // Então: código 0, sem mensagem alguma, só o checkpoint RMAD0000 da frequência e o trabalho todo confirmado
        assertThat(result.getExitCode()).isZero();
        assertThat(log.messages()).as("sem erro e sem mensagem de totais").isEmpty();
        assertThat(store.writtenCheckpointIds()).containsExactly("RMAD0000");
        assertThat(operationSequence(Call.READ_SUMMARY, Call.WRITE_CHECKPOINT, Call.FINISH))
                .containsExactly("R", "R", "R", "R", "R", "W", "R", "R", "R", "F");
        assertWorkConfirmedUpTo(7, 7);
        assertThat(checkpointRows()).isEmpty();
    }

    /** AC-31 (US-5) ... a execução termina com código 0: o lote passa 0 a {@code exit}. */
    @Test
    @DisplayName("AC-31 o lote sai com código 0")
    void test_ac31_lote_sai_com_codigo_0() {
        // Dado: 3 resumos e nenhuma falha
        seedSummaries(3);
        ExitRecordingPurgeRunner runner = new ExitRecordingPurgeRunner(purgeService, context);

        // Quando
        runner.run(new DefaultApplicationArguments());

        // Então
        assertThat(runner.exitCodes).containsExactly(0);
    }

    /**
     * AC-32 (US-5) Dado um resumo com 2 detalhes, quando a leitura do 3º detalhe devolve "não há mais detalhes neste
     * resumo" ou "fim dos dados", então isso não é erro: o purge passa ao resumo seguinte, sem mensagem de erro.
     */
    @ParameterizedTest(name = "resultado {0}")
    @EnumSource(value = PurgeStoreStatus.class, names = {"NO_MORE_DETAILS", "END_OF_DATA"})
    @DisplayName("AC-32 não há mais detalhes ou fim dos dados passa ao resumo seguinte")
    void test_ac32_nao_ha_mais_detalhes_ou_fim_dos_dados_passa_ao_resumo_seguinte(PurgeStoreStatus status) {
        // Dado: a conta 1 com 2 detalhes, a conta 2 com 1; a 3ª leitura de detalhe (a que termina a conta 1) devolve o
        // resultado do teste, sem ir ao banco
        seedSummaries(2);
        seedDetails(1, 2);
        seedDetails(2, 1);
        store.script(Operation.READ_DETAIL, 3, ScriptedPendingAuthorizationPurgeStore.result(status, status.name()));

        // Quando
        PurgeRunResultDto result = run();

        // Então: sem erro, os dois resumos e os 3 detalhes lidos, a leitura de resumo seguiu até o fim dos dados
        assertCompletedWithoutErrors(result);
        assertThat(result.getCounters().getSummariesRead()).isEqualTo(2);
        assertThat(result.getCounters().getDetailsRead()).isEqualTo(3);
        assertThat(journal.count(Call.READ_SUMMARY)).isEqualTo(3);
    }

    // =================================================================== apoio: execução

    private PurgeRunResultDto run() {
        return purgeService.runPurge();
    }

    /** Volta os substitutos ao estado inicial (regra padrão, sem roteiro, sem mensagens, diário vazio). */
    private void resetDoubles() {
        store.reset();
        rule.reset();
        log.reset();
        journal.clear();
    }

    /**
     * Ajusta os quatro valores brutos de {@code authorization.purge-*} no bean {@link AuthorizationProperties}, como a
     * configuração os entrega (texto, sem tratamento); a execução os lê no início.
     */
    private void configure(String expiryDays, String checkpointFrequency, String displayFrequency, String debug) {
        setRaw("purgeExpiryDays", expiryDays);
        setRaw("purgeCheckpointFrequency", checkpointFrequency);
        setRaw("purgeCheckpointDisplayFrequency", displayFrequency);
        setRaw("purgeDebug", debug);
    }

    /**
     * Grava uma propriedade de texto do bean pelo nome, sem acoplar a compilação deste arquivo às propriedades que a
     * tarefa T-04 cria ({@code purgeExpiryDays}, {@code purgeCheckpointFrequency},
     * {@code purgeCheckpointDisplayFrequency} e {@code purgeDebug}, todas {@code String}). Enquanto a propriedade não
     * existe (antes de T-04 ser integrada), o ajuste é ignorado e a execução falha pela porta ainda não implementada;
     * com T-04, o valor é gravado no bean.
     */
    private void setRaw(String propertyName, String value) {
        BeanWrapper wrapper = new BeanWrapperImpl(properties);
        if (wrapper.isWritableProperty(propertyName)) {
            wrapper.setPropertyValue(propertyName, value);
        }
    }

    // =================================================================== apoio: dados

    /** Os resumos das contas 1 a {@code count}, com {@code cash_balance} 0,00, semeados em lote. */
    private void seedSummaries(int count) {
        List<Object[]> rows = new ArrayList<>(count);
        for (long account = 1; account <= count; account++) {
            rows.add(new Object[] {account, 1_000L + account, new BigDecimal("5000.00"), new BigDecimal("1000.00"),
                    new BigDecimal("150.00"), new BigDecimal("0.00"), 0, new BigDecimal("0.00"), 0,
                    new BigDecimal("0.00")});
        }
        jdbc.batchUpdate(SQL_INSERT_SUMMARY, rows);
    }

    /** Os detalhes 1 a {@code count} da conta, na data padrão das autorizações. */
    private void seedDetails(long account, int count) {
        for (int index = 1; index <= count; index++) {
            seedDetail(account, AUTH_DATE, index);
        }
    }

    /**
     * Um detalhe da conta na data dada; o {@code index} distingue o horário (a identidade da spec é conta, data e
     * hora). Dados fictícios, cartão de prefixo 999.
     */
    private void seedDetail(long account, LocalDate date, int index) {
        jdbc.update(SQL_INSERT_DETAIL, account, Date.valueOf(date), String.format("%09d", index), "260310", "120000",
                String.format("999%013d", account), "TX" + account + "-" + index, new BigDecimal("10.00"), "00",
                "0000", new BigDecimal("10.00"), "P", new BigDecimal("5000.00"), new BigDecimal("0.00"));
    }

    // =================================================================== apoio: o que se observa

    /** O {@code cash_balance} do resumo da conta. */
    private BigDecimal cashBalance(long account) {
        return jdbc.queryForObject("SELECT cash_balance FROM pending_authorization_summary WHERE account_id = ?",
                BigDecimal.class, account);
    }

    /**
     * O trabalho das contas 1 a {@code total}: as contas até {@code confirmed} têm 1,00 (o expurgo da regra de teste
     * foi confirmado) e as demais 0,00 (nunca expurgadas ou desfeitas).
     */
    private void assertWorkConfirmedUpTo(int total, int confirmed) {
        for (long account = 1; account <= total; account++) {
            BigDecimal expected = account <= confirmed ? new BigDecimal("1.00") : new BigDecimal("0.00");
            assertThat(cashBalance(account)).as("cash_balance da conta %d", account).isEqualByComparingTo(expected);
        }
    }

    /** As linhas de {@code purge_checkpoint}, como {@code identificador|conta}. */
    private List<String> checkpointRows() {
        return jdbc.query("SELECT checkpoint_id, last_account_id FROM purge_checkpoint ORDER BY checkpoint_id",
                (rs, i) -> rs.getString("checkpoint_id") + "|" + rs.getLong("last_account_id"));
    }

    /** Todas as linhas de resumo, coluna a coluna, em ordem de conta. */
    private List<Map<String, Object>> summaryRows() {
        return jdbc.queryForList("SELECT * FROM pending_authorization_summary ORDER BY account_id");
    }

    /** O ID da conta como aparece no texto das mensagens: 11 dígitos com zeros à esquerda. */
    private static String account(long accountId) {
        return String.format("%011d", accountId);
    }

    /** Uma execução que terminou normalmente, com código 0 e sem nenhuma mensagem de erro. */
    private void assertCompletedWithoutErrors(PurgeRunResultDto result) {
        assertThat(result.getExitCode()).as("código de término").isZero();
        assertThat(log.messagesOf(PurgeMessageType.ERROR)).as("mensagens de erro").isEmpty();
    }

    /**
     * Um único diagnóstico de erro com o código do resultado e, quando dados, a conta (também no texto, com 11 dígitos)
     * e o total lido, seguido de um único "CBPAUP0C ABENDING ...", nessa ordem.
     */
    private void assertDiagnosticThenAbending(Long expectedAccount, Long expectedCount, String expectedResultCode) {
        List<PurgeRunMessageDto> errors = log.messagesOf(PurgeMessageType.ERROR);
        assertThat(errors).as("o diagnóstico e o ABENDING").hasSize(2);
        PurgeRunMessageDto diagnostic = errors.get(0);
        PurgeRunMessageDto abending = errors.get(1);
        assertThat(RecordingPurgeRunLog.isAbending(diagnostic)).isFalse();
        assertThat(diagnostic.getResultCode()).isEqualTo(expectedResultCode);
        if (expectedAccount != null) {
            assertThat(diagnostic.getAccountId()).isEqualTo(expectedAccount);
            assertThat(diagnostic.getText()).contains(account(expectedAccount));
        }
        if (expectedCount != null) {
            assertThat(diagnostic.getCount()).isEqualTo(expectedCount);
        }
        assertThat(abending.getText()).startsWith(PREFIX_ABENDING);
        assertThat(journal.count(Call.ABORT)).as("o trabalho não confirmado é desfeito").isEqualTo(1);
    }

    /** Quantas mensagens de rastreio têm o texto dado. */
    private long traceCount(String textFragment) {
        return log.messagesOf(PurgeMessageType.TRACE).stream()
                .filter(m -> m.getText() != null && m.getText().contains(textFragment)).count();
    }

    /**
     * Cada chamada do tipo dado tem logo antes uma mensagem de rastreio com o texto dado (com {@code ignoreStart}, o
     * {@code start()} da execução pode estar entre o rastreio e a primeira leitura de resumo); nos expurgos o rastreio
     * traz também o ID da conta do registro expurgado. Verifica o número de chamadas e o de rastreios.
     */
    private void assertTraceRightBefore(Call call, String textFragment, int expectedCalls, boolean ignoreStart) {
        List<Entry> all = journal.entries();
        int calls = 0;
        for (int i = 0; i < all.size(); i++) {
            Entry entry = all.get(i);
            if (entry.call() != call) {
                continue;
            }
            calls++;
            int before = i - 1;
            while (ignoreStart && before >= 0 && all.get(before).call() == Call.START) {
                before--;
            }
            assertThat(before).as("há um registro antes de %s", entry).isGreaterThanOrEqualTo(0);
            Entry previous = all.get(before);
            assertThat(previous.call()).as("o registro antes de %s", entry).isEqualTo(Call.MESSAGE);
            PurgeRunMessageDto message = previous.message();
            assertThat(message.getType()).as("o tipo da mensagem antes de %s", entry).isEqualTo(PurgeMessageType.TRACE);
            assertThat(message.getText()).as("o texto do rastreio antes de %s", entry).contains(textFragment);
            if (call == Call.PURGE_DETAIL || call == Call.PURGE_SUMMARY) {
                long purgedAccount = Long.parseLong(entry.detail());
                assertThat(message.getAccountId()).as("a conta do rastreio antes de %s", entry)
                        .isEqualTo(purgedAccount);
                assertThat(message.getText()).contains(account(purgedAccount));
            }
        }
        assertThat(calls).as("chamadas de %s", call).isEqualTo(expectedCalls);
        assertThat(traceCount(textFragment)).as("rastreios com \"%s\"", textFragment).isEqualTo(expectedCalls);
    }

    /** Os tipos de chamada dados, em ordem, como {@code R} (leitura de resumo), {@code W} (checkpoint) e {@code F}. */
    private List<String> operationSequence(Call... kinds) {
        List<Call> wanted = List.of(kinds);
        List<String> labels = new ArrayList<>();
        for (Entry entry : journal.entries()) {
            if (wanted.contains(entry.call())) {
                labels.add(switch (entry.call()) {
                    case READ_SUMMARY -> "R";
                    case WRITE_CHECKPOINT -> "W";
                    case FINISH -> "F";
                    default -> entry.call().name();
                });
            }
        }
        return labels;
    }

    /** As gravações de checkpoint ({@code W}) e as mensagens de sucesso de checkpoint ({@code M}), em ordem. */
    private List<String> checkpointAndSuccessMessageSequence() {
        List<String> labels = new ArrayList<>();
        for (Entry entry : journal.entries()) {
            if (entry.call() == Call.WRITE_CHECKPOINT) {
                labels.add("W");
            } else if (entry.call() == Call.MESSAGE
                    && entry.message().getType() == PurgeMessageType.CHECKPOINT_SUCCESS) {
                labels.add("M");
            }
        }
        return labels;
    }
}
