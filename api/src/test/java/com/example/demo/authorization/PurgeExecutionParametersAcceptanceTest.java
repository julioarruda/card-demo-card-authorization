// Feature: 015-parametros-de-execucao-do-purge-de-autorizacoes
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.authorization.support.MutableClock;
import com.example.demo.authorization.support.ScriptedPurgeStore;
import com.example.demo.config.AuthorizationProperties;
import com.example.demo.service.ExpiredAuthorizationPurgeService;
import java.math.BigDecimal;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.ExitCodeGenerator;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 015-parametros-de-execucao-do-purge-de-autorizacoes (AC-1 a AC-9): a execução do
 * purge da 011 passa a receber o quarto parâmetro de entrada, o indicador de depuração (ligado só com "Y"), e emite
 * no log da execução uma linha de depuração antes de cada leitura de resumo, de cada leitura de detalhe, de cada
 * exclusão de detalhe e de cada exclusão de resumo, sem mudar o que o purge exclui, ajusta e confirma.
 *
 * <p>Cada teste chama {@link ExpiredAuthorizationPurgeService#run(String, String, String, String)} (prazo, frequência
 * de confirmação, frequência da mensagem de acompanhamento e indicador, como texto; {@code null} = não informado) e,
 * na variante de AC-7, também o lançador do perfil {@code purge}. O resultado é lido por JDBC. A classe não é
 * transacional: o purge confirma de verdade. A montagem é a da 011 (plano, D-7): {@code FakePortsConfiguration} e
 * {@code PurgeSupportConfiguration} (relógio fixável e porta do purge roteirizável) são importadas sem mudança.
 *
 * <p>Linhas de depuração (plano, "Contracts"), lidas só do trecho do log capturado pela execução, no formato exato:
 * <ul>
 *   <li>{@code purge_debug step=summary_read} (SR) e {@code purge_debug step=detail_read} (DR);
 *   <li>{@code purge_debug step=detail_delete account_id=<id>} (DD) e
 *       {@code purge_debug step=summary_delete account_id=<id>} (SD).
 * </ul>
 * Qualquer outra forma de linha {@code purge_debug} reprova o teste (NFR-3): nenhum outro dado, nem o ID da conta nas
 * de leitura.
 *
 * <p>Dados fictícios, os da 011 (cartão 9999000011112222, cliente 123456789), semeados por JDBC; data corrente
 * 2026-03-20.
 */
@SpringBootTest
@ActiveProfiles({"test", "purge"})
@ExtendWith(OutputCaptureExtension.class)
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        ExpiredAuthorizationPurgeAcceptanceTest.PurgeSupportConfiguration.class})
class PurgeExecutionParametersAcceptanceTest {

    private static final int RC_NORMAL = 0;
    private static final int RC_ABEND = 16;

    private static final String ACCOUNT = "12345678901";
    private static final long ACCOUNT_ID = 12_345_678_901L;
    private static final String OTHER_ACCOUNT = "10987654321";
    private static final long OTHER_ACCOUNT_ID = 10_987_654_321L;
    private static final long CUSTOMER_ID = 123_456_789L;
    private static final String CARD = "9999000011112222";
    private static final String TRANSACTION_ID = "TX0000000000001";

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

    // Linhas de depuração (plano, "Contracts")
    private static final String DEBUG_MARKER = "purge_debug";
    private static final String SR = "purge_debug step=summary_read";
    private static final String DR = "purge_debug step=detail_read";
    private static final Pattern DEBUG_LINE = Pattern.compile(
            "purge_debug step=(summary_read|detail_read)|purge_debug step=(detail_delete|summary_delete) account_id=\\d+");

    // Registro de erro (plano da 011, "Data model")
    private static final String P003 = "P003";
    private static final String P007 = "P007";
    private static final String P008 = "P008";
    private static final String MSG_P003 = "PURGE DETAIL DELETE FAILED";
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
    ApplicationContext context;

    @Autowired
    AuthorizationProperties properties;

    @BeforeEach
    void cleanState() {
        clock.reset();
        clock.setDate(SYSTEM_DATE);
        resetScenario();
    }

    /** O contexto pode ser compartilhado com o teste da 011: os quatro parâmetros do lançador voltam a vazio. */
    @AfterEach
    void restoreProperties() {
        AuthorizationProperties.Purge purge = properties.getPurge();
        purge.setExpiryDays("");
        purge.setCommitFrequency("");
        purge.setProgressMessageFrequency("");
        purge.setDebugFlag("");
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado a conta-base e o indicador de depuração informado como "Y", quando o purge é executado, então
     * é emitida uma mensagem de depuração de exclusão de detalhe com o ID da conta 12345678901 antes da exclusão de
     * "aprovada-antiga" e outra antes da exclusão de "recusada-antiga", nenhuma mensagem de depuração de exclusão de
     * resumo é emitida, e os detalhes e o resumo da conta-base ficam como na AC-1 e na AC-6 da 011.
     */
    @Test
    @DisplayName("AC-1 indicador Y emite a depuração de exclusão de detalhe com a conta e deixa o resultado da 011")
    void test_ac1_indicador_y_emite_depuracao_de_exclusao_de_detalhe_com_a_conta(CapturedOutput output) {
        // Dado
        seedBaseAccount();
        Map<String, Object> summaryBefore = summaryRow(ACCOUNT_ID);
        Map<String, Object> recentBefore = detailRow(ACCOUNT_ID, RECENT_APPROVED_DATE);
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run(null, null, null, "Y");

        // Então
        List<String> debug = debugLines(output, logStart);
        assertThat(returnCode).as("código de retorno").isEqualTo(RC_NORMAL);
        List<Integer> detailReads = indexesOf(debug, DR);
        List<Integer> detailDeletes = indexesOf(debug, dd(ACCOUNT));
        assertThat(detailDeletes).as("exatamente duas exclusões de detalhe, com o ID da conta").hasSize(2);
        assertThat(detailDeletes.get(0)).as("a 1ª exclusão vem depois da 1ª leitura de detalhe")
                .isGreaterThan(detailReads.get(0));
        assertThat(detailDeletes.get(1)).as("a 2ª exclusão vem depois da 2ª leitura de detalhe")
                .isGreaterThan(detailReads.get(1));
        assertThat(debug).as("nenhuma depuração de exclusão de resumo")
                .noneMatch(line -> line.startsWith("purge_debug step=summary_delete"));
        assertThat(debug).as("todas as linhas de exclusão são desta conta")
                .filteredOn(line -> line.contains("_delete")).containsOnly(dd(ACCOUNT));

        assertResultOfAc1(returnCode, "indicador Y");
        assertBaseAccountAsAfterPurge(summaryBefore);
        assertThat(detailRow(ACCOUNT_ID, RECENT_APPROVED_DATE)).as("aprovada-recente sem alteração")
                .isEqualTo(recentBefore);
    }

    /**
     * AC-2 (US-1) Dado a conta-base como único resumo e o indicador de depuração "Y", quando o purge é executado,
     * então são emitidas exatamente 2 mensagens de depuração de leitura de resumo (antes da leitura do resumo da
     * conta-base e antes da leitura que encontra o fim dos resumos) e exatamente 4 de leitura de detalhe (antes da
     * leitura de cada um dos três detalhes e antes da leitura que encontra o fim dos detalhes da conta-base), cada uma
     * antes da leitura a que se refere e trazendo só a etapa (leitura de resumo ou leitura de detalhe), sem o ID da
     * conta nem outro dado.
     */
    @Test
    @DisplayName("AC-2 a depuração de leitura traz só a etapa e vem antes de cada leitura")
    void test_ac2_depuracao_de_leitura_so_com_a_etapa_antes_de_cada_leitura(CapturedOutput output) {
        // Dado
        seedBaseAccount();
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run(null, null, null, "Y");

        // Então: a sequência inteira, sem nenhuma linha em subtractTotals nem no commit
        List<String> debug = debugLines(output, logStart);
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(debug).as("sequência completa de depuração")
                .containsExactly(SR, DR, dd(ACCOUNT), DR, dd(ACCOUNT), DR, DR, SR);
        assertThat(debug).filteredOn(line -> line.equals(SR)).as("leituras de resumo").hasSize(2);
        assertThat(debug).filteredOn(line -> line.equals(DR)).as("leituras de detalhe").hasSize(4);
        assertThat(debug).filteredOn(line -> line.contains("_read")).as("leituras sem o ID da conta")
                .noneMatch(line -> line.contains(ACCOUNT));

        // "Antes da leitura": a linha sai mesmo quando a leitura do resumo falha
        resetScenario();
        seedBaseAccount();
        store.failSummaryReadAtCall(1);
        logStart = output.getAll().length();
        returnCode = service.run(null, null, null, "Y");
        assertThat(returnCode).as("falha na 1ª leitura de resumo").isEqualTo(RC_ABEND);
        assertThat(debugLines(output, logStart)).as("a linha da leitura que falhou foi emitida antes dela")
                .containsExactly(SR);

        // ... e quando a leitura do 1º detalhe falha
        resetScenario();
        seedBaseAccount();
        store.failDetailReadAtCall(ACCOUNT_ID, 1);
        logStart = output.getAll().length();
        returnCode = service.run(null, null, null, "Y");
        assertThat(returnCode).as("falha na 1ª leitura de detalhe").isEqualTo(RC_ABEND);
        assertThat(debugLines(output, logStart)).as("as linhas até a leitura de detalhe que falhou")
                .containsExactly(SR, DR);
    }

    /**
     * AC-3 (US-1) Dado só o resumo da conta 10987654321 com contagem de aprovadas 1, valor aprovado 60,00, contagem de
     * recusadas 1 e valor recusado 40,00, e dois detalhes expirados, um aprovado de 2026-03-01 e um recusado de
     * 2026-03-02 (a AC-7 da 011), e o indicador "Y", quando o purge é executado, então são emitidas duas mensagens de
     * depuração de exclusão de detalhe e, depois delas, uma de exclusão de resumo, as três com o ID da conta
     * 10987654321, e os dois detalhes e o resumo são excluídos.
     */
    @Test
    @DisplayName("AC-3 a depuração de exclusão de resumo vem depois das de detalhe, com a conta")
    void test_ac3_depuracao_de_exclusao_de_resumo_depois_das_de_detalhe(CapturedOutput output) {
        // Dado
        seedOtherAccountAllExpired();
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run(null, null, null, "Y");

        // Então
        List<String> debug = debugLines(output, logStart);
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(debug).as("sequência completa de depuração")
                .containsExactly(SR, DR, dd(OTHER_ACCOUNT), DR, dd(OTHER_ACCOUNT), DR, sd(OTHER_ACCOUNT), SR);
        assertThat(detailDates(OTHER_ACCOUNT_ID)).as("os dois detalhes foram excluídos").isEmpty();
        assertThat(summaryRow(OTHER_ACCOUNT_ID)).as("o resumo foi excluído").isNull();
    }

    /**
     * AC-4 (US-1) Dado a conta-base, quando o purge é executado com o indicador de depuração não informado, em branco,
     * "N", "y", "S" ou "YES", então nenhuma mensagem de depuração é emitida, nenhum erro nem aviso é registrado por
     * causa do indicador, e o resultado é o da AC-1 e da AC-6 da 011.
     */
    @Test
    @DisplayName("AC-4 indicador diferente de Y não emite depuração, nem erro, nem aviso")
    void test_ac4_indicador_diferente_de_y_nao_emite_depuracao(CapturedOutput output) {
        for (String flag : Arrays.asList(null, "", " ", "N", "y", "S", "YES")) {
            String label = "indicador " + quoted(flag);

            // Dado
            resetScenario();
            seedBaseAccount();
            Map<String, Object> summaryBefore = summaryRow(ACCOUNT_ID);
            int logStart = output.getAll().length();

            // Quando
            int returnCode = service.run(null, null, null, flag);

            // Então
            assertThat(debugLines(output, logStart)).as("%s: nenhuma mensagem de depuração", label).isEmpty();
            assertThat(output.getAll().substring(logStart).lines()
                    .filter(line -> line.contains(" WARN ") || line.contains(" ERROR "))
                    .filter(line -> line.contains("ExpiredAuthorizationPurgeService")
                            || line.contains("ErrorLogService")).toList())
                    .as("%s: nenhum aviso nem erro por causa do indicador", label).isEmpty();
            assertResultOfAc1(returnCode, label);
            assertBaseAccountAsAfterPurge(summaryBefore);
        }
    }

    /**
     * AC-5 (US-1) Dado a frequência de confirmação "1", a frequência da mensagem de acompanhamento "2" e cinco
     * resumos, cada um com um detalhe expirado, quando o purge é executado uma vez com o indicador "Y" e, sobre os
     * mesmos dados de partida, uma vez com o indicador "N", então as duas execuções terminam com código de retorno 0,
     * deixam os mesmos detalhes e resumos, e registram as mesmas duas mensagens de acompanhamento da AC-22 da 011
     * (totais de resumos lidos 2 e 4); só a execução com "Y" emite mensagens de depuração.
     */
    @Test
    @DisplayName("AC-5 a depuração não muda o resultado nem as mensagens de acompanhamento")
    void test_ac5_depuracao_nao_muda_resultado_nem_mensagens_de_acompanhamento(CapturedOutput output) {
        // Dado / Quando: indicador Y
        List<Long> accounts = seedNumberedAccounts(5);
        int logStart = output.getAll().length();
        int returnCodeY = service.run("5", "1", "2", "Y");
        List<String> debugY = debugLines(output, logStart);
        State stateY = state();
        List<Map<String, Object>> errorsY = errorRows();

        // Dado / Quando: os mesmos dados de partida, indicador N
        resetScenario();
        seedNumberedAccounts(5);
        logStart = output.getAll().length();
        int returnCodeN = service.run("5", "1", "2", "N");
        List<String> debugN = debugLines(output, logStart);
        State stateN = state();
        List<Map<String, Object>> errorsN = errorRows();

        // Então
        assertThat(returnCodeY).as("código de retorno com Y").isEqualTo(RC_NORMAL);
        assertThat(returnCodeN).as("código de retorno com N").isEqualTo(RC_NORMAL);
        assertThat(stateY.details()).as("detalhes só com o recente em cada conta").hasSize(5);
        assertThat(stateY).as("os mesmos detalhes e resumos nas duas execuções").isEqualTo(stateN);
        for (List<Map<String, Object>> errors : List.of(errorsY, errorsN)) {
            assertThat(errors).as("só as duas mensagens de acompanhamento; nenhum erro").hasSize(2);
            assertProgressMessage(errors.get(0), String.valueOf(accounts.get(1)), "summaries_read=2");
            assertProgressMessage(errors.get(1), String.valueOf(accounts.get(3)), "summaries_read=4");
        }
        assertThat(debugY).as("só a execução com Y emite depuração").isNotEmpty();
        assertThat(debugN).as("a execução com N não emite nenhuma").isEmpty();
    }

    /**
     * AC-6 (US-1) Dado a conta-base, o indicador "Y" e uma falha técnica na exclusão do detalhe "recusada-antiga" (a
     * AC-16 da 011), quando o purge é executado, então a mensagem de depuração de exclusão de detalhe com o ID da conta
     * 12345678901 é emitida antes da tentativa de exclusão e continua emitida depois da falha; o purge registra o erro
     * e a mensagem de término anormal como na AC-16 da 011, desfaz o trabalho não confirmado (os detalhes e os totais
     * do resumo da conta-base ficam como antes da execução), não emite mais nenhuma mensagem de depuração e termina
     * com código de retorno 16.
     */
    @Test
    @DisplayName("AC-6 a falha na exclusão mantém a depuração emitida, não emite mais nenhuma e retorna 16")
    void test_ac6_falha_na_exclusao_mantem_a_depuracao_emitida_e_retorna_16(CapturedOutput output) {
        // Dado
        seedBaseAccount();
        State before = state();
        store.failDetailDelete(ACCOUNT_ID, OLD_DECLINED_DATE);
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run(null, null, null, "Y");

        // Então: a última linha é a da exclusão que falhou, e nenhuma vem depois (nem no caminho de falha)
        List<String> debug = debugLines(output, logStart);
        assertThat(returnCode).isEqualTo(RC_ABEND);
        assertThat(debug).containsExactly(SR, DR, dd(ACCOUNT), DR, dd(ACCOUNT));
        assertThat(state()).as("detalhes e resumo como antes da execução, coluna a coluna").isEqualTo(before);

        List<Map<String, Object>> errors = errorRows();
        assertThat(errors).as("o erro P003 e a mensagem de término anormal P008").hasSize(2);
        assertThat(text(errors.get(0), "location_code")).isEqualTo(P003);
        assertThat(text(errors.get(0), "level")).isEqualTo("CRITICAL");
        assertThat(text(errors.get(0), "message")).isEqualTo(MSG_P003);
        assertThat(text(errors.get(0), "event_key")).isEqualTo(ACCOUNT);
        assertThat(text(errors.get(1), "location_code")).isEqualTo(P008);
        assertThat(text(errors.get(1), "message")).isEqualTo(MSG_P008);
        assertThat(errors.toString()).as("nenhuma linha de depuração no Registro de erro")
                .doesNotContain(DEBUG_MARKER).doesNotContain(CARD);
    }

    // =================================================================== US-2

    /**
     * AC-7 (US-2) Dado a conta-base como único resumo, quando o purge é executado com o prazo de expiração "09", a
     * frequência de confirmação "00001", a frequência da mensagem de acompanhamento "00001" e o indicador "Y", então só
     * "aprovada-antiga" (10 dias) é excluída, o resumo da conta-base fica com contagem de aprovadas 1, valor aprovado
     * 100,00, contagem de recusadas 1 e valor recusado 80,00, é registrada exatamente uma mensagem de acompanhamento,
     * com o total de 1 resumo lido e o ID da conta 12345678901, e é emitida a mensagem de depuração de exclusão de
     * detalhe com o ID da conta 12345678901.
     */
    @Test
    @DisplayName("AC-7 os quatro parâmetros na mesma execução, pelo serviço e pelo lançador")
    void test_ac7_quatro_parametros_na_mesma_execucao(CapturedOutput output) throws Exception {
        // Dado
        seedBaseAccount();
        int logStart = output.getAll().length();

        // Quando
        int returnCode = service.run("09", "00001", "00001", "Y");

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertAc7Result("serviço", debugLines(output, logStart));

        // Dado / Quando: o mesmo cenário pelo lançador do perfil purge
        resetScenario();
        seedBaseAccount();
        AuthorizationProperties.Purge purge = properties.getPurge();
        purge.setExpiryDays("09");
        purge.setCommitFrequency("00001");
        purge.setProgressMessageFrequency("00001");
        purge.setDebugFlag("Y");
        logStart = output.getAll().length();
        int exitCode = purgeThroughLauncher();

        // Então
        assertThat(exitCode).as("código de saída do lançador").isEqualTo(RC_NORMAL);
        assertAc7Result("lançador", debugLines(output, logStart));
    }

    /**
     * AC-8 (US-2) Dado a conta-base, quando o purge é executado com o prazo de expiração "AB", as duas frequências em
     * branco e o indicador "Y", então o prazo usado é 5 dias, o resultado é o da AC-1 da 011 e as mensagens de
     * depuração são emitidas; e, quando é executado com o prazo "9" e o indicador "X", então só "aprovada-antiga" é
     * excluída e nenhuma mensagem de depuração é emitida: um parâmetro inválido não muda o valor dos outros.
     */
    @Test
    @DisplayName("AC-8 um parâmetro inválido não muda o valor dos outros")
    void test_ac8_parametro_invalido_nao_muda_os_outros(CapturedOutput output) {
        // Dado / Quando: prazo inválido, frequências em branco, indicador Y
        seedBaseAccount();
        int logStart = output.getAll().length();
        int returnCode = service.run("AB", "", "", "Y");

        // Então
        assertResultOfAc1(returnCode, "prazo \"AB\"");
        assertThat(debugLines(output, logStart)).as("as mensagens de depuração são emitidas")
                .containsExactly(SR, DR, dd(ACCOUNT), DR, dd(ACCOUNT), DR, DR, SR);

        // Dado / Quando: prazo 9, indicador inválido X
        resetScenario();
        seedBaseAccount();
        logStart = output.getAll().length();
        returnCode = service.run("9", null, null, "X");

        // Então
        assertThat(returnCode).isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).as("só a aprovada-antiga sai (prazo 9)")
                .containsExactly(OLD_DECLINED_DATE, RECENT_APPROVED_DATE);
        assertTotals(ACCOUNT_ID, 1, "100.00", 1, "80.00");
        assertThat(debugLines(output, logStart)).as("indicador X: nenhuma mensagem de depuração").isEmpty();
    }

    /**
     * AC-9 (US-2) Dado a frequência de confirmação "00002", a frequência da mensagem de acompanhamento "00001" e cinco
     * resumos com detalhes expirados, quando o purge processa os quatro primeiros e a exclusão de um detalhe do quinto
     * falha, então o trabalho dos quatro primeiros resumos continua feito (confirmado depois do segundo e do quarto),
     * só o do quinto é desfeito, e foram registradas duas mensagens de acompanhamento, com os totais de 2 e de 4
     * resumos lidos: os valores de 5 posições com zeros à esquerda valem pelo número que representam.
     */
    @Test
    @DisplayName("AC-9 as frequências de 5 posições valem pelo número que representam")
    void test_ac9_frequencias_de_5_posicoes_valem_pelo_numero() {
        // Dado
        List<Long> accounts = seedNumberedAccounts(5);
        Map<String, Object> fifthSummaryBefore = summaryRow(accounts.get(4));
        List<Map<String, Object>> fifthDetailsBefore = detailRows(accounts.get(4));
        store.failDetailDelete(accounts.get(4), OLD_APPROVED_DATE);

        // Quando
        int returnCode = service.run(null, "00002", "00001", null);

        // Então
        assertThat(returnCode).isEqualTo(RC_ABEND);
        for (int i = 0; i < 4; i++) {
            assertNumberedAccountProcessed(accounts.get(i));
        }
        assertThat(summaryRow(accounts.get(4))).as("o quinto resumo fica como semeado").isEqualTo(fifthSummaryBefore);
        assertThat(detailRows(accounts.get(4))).as("os detalhes do quinto ficam como semeados")
                .isEqualTo(fifthDetailsBefore);

        List<Map<String, Object>> errors = errorRows();
        assertThat(errors).as("P007, P007, P003 e P008, em ordem").hasSize(4);
        assertProgressMessage(errors.get(0), String.valueOf(accounts.get(1)), "summaries_read=2");
        assertProgressMessage(errors.get(1), String.valueOf(accounts.get(3)), "summaries_read=4");
        assertThat(text(errors.get(2), "location_code")).isEqualTo(P003);
        assertThat(text(errors.get(2), "event_key")).isEqualTo(String.valueOf(accounts.get(4)));
        assertThat(text(errors.get(3), "location_code")).isEqualTo(P008);
    }

    // =================================================================== apoio: verificações

    /** O resultado de AC-1 (e de AC-6) da 011 para a conta-base, com o prazo efetivo de 5 dias. */
    private void assertResultOfAc1(int returnCode, String label) {
        assertThat(returnCode).as("%s: código de retorno", label).isEqualTo(RC_NORMAL);
        assertThat(detailDates(ACCOUNT_ID)).as("%s: só resta a aprovada-recente (prazo 5)", label)
                .containsExactly(RECENT_APPROVED_DATE);
        assertTotals(ACCOUNT_ID, 1, "100.00", 0, "0.00");
        assertThat(errorRows()).as("%s: nada no Registro de erro", label).isEmpty();
    }

    /** O resumo da conta-base depois do purge (AC-6 da 011): 1/100,00 e 0/0,00, demais colunas como semeadas. */
    private void assertBaseAccountAsAfterPurge(Map<String, Object> before) {
        Map<String, Object> after = summaryRow(ACCOUNT_ID);
        assertThat(after).as("o resumo da conta-base continua existindo").isNotNull();
        assertTotals(ACCOUNT_ID, 1, "100.00", 0, "0.00");
        for (String column : List.of("customer_id", "credit_limit", "cash_limit", "credit_balance", "cash_balance")) {
            assertThat(after.get(column)).as("%s não muda", column).isEqualTo(before.get(column));
        }
        assertThat(detailDates(ACCOUNT_ID)).containsExactly(RECENT_APPROVED_DATE);
    }

    /** O resultado de AC-7: só a "aprovada-antiga" sai, uma mensagem de acompanhamento e uma depuração de exclusão. */
    private void assertAc7Result(String label, List<String> debug) {
        assertThat(detailDates(ACCOUNT_ID)).as("%s: só a aprovada-antiga sai (prazo 9)", label)
                .containsExactly(OLD_DECLINED_DATE, RECENT_APPROVED_DATE);
        assertTotals(ACCOUNT_ID, 1, "100.00", 1, "80.00");
        List<Map<String, Object>> errors = errorRows();
        assertThat(errors).as("%s: exatamente uma mensagem de acompanhamento", label).hasSize(1);
        assertProgressMessage(errors.get(0), ACCOUNT, "summaries_read=1");
        assertThat(debug).as("%s: exatamente uma depuração de exclusão de detalhe, com a conta", label)
                .filteredOn(line -> line.contains("_delete")).containsExactly(dd(ACCOUNT));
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

    /** Uma mensagem de acompanhamento (P007, INFO/APP) com a conta do último resumo lido e o total de resumos lidos. */
    private static void assertProgressMessage(Map<String, Object> row, String eventKey, String errorCode2) {
        assertThat(text(row, "location_code")).isEqualTo(P007);
        assertThat(text(row, "level")).isEqualTo("INFO");
        assertThat(text(row, "subsystem")).isEqualTo("APP");
        assertThat(text(row, "message")).isEqualTo(MSG_P007);
        assertThat(text(row, "event_key")).as("conta do último resumo lido").isEqualTo(eventKey);
        assertThat(text(row, "error_code_2")).as("resumos lidos até então").isEqualTo(errorCode2);
        assertThat(row.toString()).doesNotContain(CARD).doesNotContain(DEBUG_MARKER);
    }

    // =================================================================== apoio: log de depuração

    private static String dd(String accountId) {
        return "purge_debug step=detail_delete account_id=" + accountId;
    }

    private static String sd(String accountId) {
        return "purge_debug step=summary_delete account_id=" + accountId;
    }

    /**
     * As linhas de depuração do trecho do log escrito depois de {@code logStart}, em ordem, cada uma do texto
     * {@code purge_debug} até o fim da linha. Toda linha tem de casar exatamente com o formato do plano
     * ("Contracts"): só a etapa e, nas de exclusão, o ID da conta (NFR-3).
     */
    private static List<String> debugLines(CapturedOutput output, int logStart) {
        List<String> lines = new ArrayList<>();
        for (String line : output.getAll().substring(logStart).split("\\R")) {
            int at = line.indexOf(DEBUG_MARKER);
            if (at >= 0) {
                lines.add(line.substring(at).strip());
            }
        }
        for (String line : lines) {
            assertThat(DEBUG_LINE.matcher(line).matches()).as("formato exato da linha de depuração: [%s]", line)
                    .isTrue();
        }
        return lines;
    }

    private static List<Integer> indexesOf(List<String> lines, String expected) {
        List<Integer> indexes = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (lines.get(i).equals(expected)) {
                indexes.add(i);
            }
        }
        return indexes;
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

    /** A conta 10987654321 da AC-7 da 011: aprovadas 1/60,00, recusadas 1/40,00 e dois detalhes expirados. */
    private void seedOtherAccountAllExpired() {
        seedSummary(OTHER_ACCOUNT_ID, 1, "60.00", 1, "40.00");
        seedDetail(OTHER_ACCOUNT_ID, LocalDate.of(2026, 3, 1), "101500000", "00", "60.00", "60.00");
        seedDetail(OTHER_ACCOUNT_ID, LocalDate.of(2026, 3, 2), "101500000", "05", "40.00", "0.00");
    }

    /** As contas 10000000001 a 100000000NN, em ordem, cada uma com um detalhe expirado e um recente. */
    private List<Long> seedNumberedAccounts(int count) {
        List<Long> accounts = new ArrayList<>();
        for (int n = 1; n <= count; n++) {
            long accountId = 10_000_000_000L + n;
            seedSummary(accountId, 2, "250.00", 0, "0.00");
            seedDetail(accountId, OLD_APPROVED_DATE, OLD_APPROVED_TIME, "00", "150.00", "150.00");
            seedDetail(accountId, RECENT_APPROVED_DATE, RECENT_APPROVED_TIME, "00", "100.00", "100.00");
            accounts.add(accountId);
        }
        return accounts;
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

    /**
     * Todos os resumos e detalhes, coluna a coluna, sem a coluna gerada {@code id} dos detalhes: o estado final de duas
     * execuções sobre os mesmos dados de partida é comparável.
     */
    private record State(List<Map<String, Object>> summaries, List<Map<String, Object>> details) {
    }

    private State state() {
        List<Map<String, Object>> details = new ArrayList<>();
        for (Map<String, Object> row : rows("SELECT * FROM pending_authorization_detail"
                + " ORDER BY account_id, authorization_date, authorization_time")) {
            row.remove("id");
            details.add(row);
        }
        return new State(rows("SELECT * FROM pending_authorization_summary ORDER BY account_id"), details);
    }

    private Map<String, Object> summaryRow(long accountId) {
        List<Map<String, Object>> found =
                rows("SELECT * FROM pending_authorization_summary WHERE account_id = " + accountId);
        return found.isEmpty() ? null : found.get(0);
    }

    private List<Map<String, Object>> detailRows(long accountId) {
        return rows("SELECT * FROM pending_authorization_detail WHERE account_id = " + accountId + " ORDER BY id");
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
