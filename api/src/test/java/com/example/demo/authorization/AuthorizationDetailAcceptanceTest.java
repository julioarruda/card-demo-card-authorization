// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.example.demo.authorization.support.MutableClock;
import com.example.demo.authorization.support.ScriptedPendingAuthorizationDetailReader;
import com.example.demo.authorization.support.ScriptedScreenFraudMarkingWriter;
import com.example.demo.authorization.support.StubJwtDecoder;
import com.example.demo.service.PendingAuthorizationDetailReader;
import com.example.demo.service.ScreenFraudMarkingWriter;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.cfg.JsonNodeFeature;
import com.fasterxml.jackson.databind.json.JsonMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Date;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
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
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

/**
 * Testes de aceitação da feature 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela (AC-1 a AC-24): o usuário da
 * consulta de autorizações vê o detalhe da autorização selecionada na lista de autorizações pendentes da conta, passa à
 * próxima com PF8, volta à lista com PF3 e, com a permissão de marcação de fraude, reporta ou remove a fraude da
 * autorização exibida com PF5, com o Registro de fraude e o Detalhe gravados juntos ou nenhum.
 *
 * <p>Cada teste envia interações pela operação {@code interact-authorization-detail}
 * ({@code POST /api/authorization-detail/interactions}, API-1), por MockMvc com a cadeia de segurança real e o token
 * fictício {@link StubJwtDecoder#ACCOUNT_SUMMARY_FRAUD_MARKING_TOKEN} (salvo em AC-9 e AC-23), e observa o status
 * HTTP, o corpo ({@code AuthorizationDetailScreen}, em snake_case e com os campos sem valor omitidos), as chamadas às
 * portas de leitura e de gravação e as tabelas {@code pending_authorization_detail} (ENT-1),
 * {@code pending_authorization_summary} (ENT-2), {@code authorization_fraud} (ENT-3) e {@code error_log} (ENT-4), por
 * JDBC.
 *
 * <p>Dados (spec e plano, "Test strategy"), semeados por JDBC antes de cada teste:
 * <ul>
 *   <li>conta-base 12345678901, com o Resumo do cliente 123456789;
 *   <li>autorização-base: 2026-03-15 "143005123" (chave {@code 20260315143005123}), original "260315"/"143005123",
 *       cartão 9999000011112222, resposta 00, motivo 0000, valores 150.00/150.00, validade "1228", status de
 *       correspondência P, sem fraude;
 *   <li>autorização-recusada: 2026-03-14 "101500000" (chave {@code 20260314101500000}), original "260314", resposta 05,
 *       motivo 4100, valor da transação 80.00, aprovado 0.00, validade "0127", status de correspondência D, sem fraude;
 *   <li>a data corrente do sistema é 2026-03-20 ({@link MutableClock}).
 * </ul>
 *
 * <p>Substitutos ({@code @Primary}, plano D-12): {@link ScriptedPendingAuthorizationDetailReader} e
 * {@link ScriptedScreenFraudMarkingWriter}, que delegam aos adaptadores reais pelo nome do bean, falham uma vez quando o
 * teste manda e contam as chamadas; {@link MutableClock}; e {@link StubJwtDecoder}. Só dados fictícios.
 *
 * <p>Contrato usado (contracts.yaml e plano, "Data model", D-3 a D-10): 200/401/403/404/422/503, sempre com a forma da
 * tela; {@code error_code}, mensagem exata e {@code keep_display} da tabela {@code DetailScreenOutcome}; falha técnica
 * com um único erro crítico W001 a W003 ({@code CRITICAL}/{@code DB}) em {@code error_log}, com a chave do evento
 * {@code <conta>|<chave da autorização>}, {@code error_code_1} = a operação e {@code error_code_2} com o SQLState e a
 * classe da exceção, nunca o número do cartão nem a mensagem da exceção.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        AuthorizationDetailAcceptanceTest.AuthorizationDetailSupportConfiguration.class})
class AuthorizationDetailAcceptanceTest {

    /** Relógio fixável, porta de leitura e porta de gravação roteirizáveis e decodificador de token substituto. */
    @TestConfiguration(proxyBeanMethods = false)
    @Import(StubJwtDecoder.Registrar.class)
    static class AuthorizationDetailSupportConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        ScriptedPendingAuthorizationDetailReader scriptedPendingAuthorizationDetailReader(
                @Qualifier(ScriptedPendingAuthorizationDetailReader.DELEGATE_BEAN_NAME)
                PendingAuthorizationDetailReader jpaReader) {
            return new ScriptedPendingAuthorizationDetailReader(jpaReader);
        }

        @Bean
        @Primary
        ScriptedScreenFraudMarkingWriter scriptedScreenFraudMarkingWriter(
                @Qualifier(ScriptedScreenFraudMarkingWriter.DELEGATE_BEAN_NAME) ScreenFraudMarkingWriter jpaWriter) {
            return new ScriptedScreenFraudMarkingWriter(jpaWriter);
        }
    }

    private static final String PATH = "/api/authorization-detail/interactions";

    private static final String ACCOUNT = "12345678901";
    private static final long ACCOUNT_ID = 12_345_678_901L;
    private static final long CUSTOMER_ID = 123_456_789L;
    private static final String OTHER_ACCOUNT = "10987654321";
    private static final long OTHER_ACCOUNT_ID = 10_987_654_321L;
    private static final long OTHER_CUSTOMER_ID = 987_654_321L;

    private static final String CARD = "9999000011112222";
    private static final String OTHER_CARD = "9999000033334444";

    private static final LocalDate BASE_DATE = LocalDate.of(2026, 3, 15);
    private static final String BASE_TIME = "143005123";
    private static final String BASE_KEY = "20260315143005123";
    private static final LocalDateTime BASE_AUTH_TS = LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_000_000);

    private static final LocalDate DECLINED_DATE = LocalDate.of(2026, 3, 14);
    private static final String DECLINED_TIME = "101500000";
    private static final String DECLINED_KEY = "20260314101500000";
    private static final LocalDateTime DECLINED_AUTH_TS = LocalDateTime.of(2026, 3, 14, 10, 15, 0, 0);

    /** A data corrente do sistema nos exemplos da spec. */
    private static final LocalDate SYSTEM_DATE = LocalDate.of(2026, 3, 20);
    /** A data de relato dos status de fraude e dos Registros de fraude semeados. */
    private static final LocalDate PREVIOUS_REPORT_DATE = LocalDate.of(2026, 3, 18);

    // Demais dados das autorizações semeadas, já nos tamanhos do Registro de fraude (as regras da 004/005 os copiam)
    private static final String AUTH_TYPE = "0100";
    private static final String MESSAGE_TYPE = "0100";
    private static final String MESSAGE_SOURCE = "POS";
    private static final String PROCESSING_CODE = "000000";
    private static final String MCC = "5411";
    private static final String ACQUIRER_COUNTRY = "076";
    private static final String POS_ENTRY_MODE = "1";
    private static final String MERCHANT_ID = "MERCH0000000001";
    private static final String MERCHANT_NAME = "LOJA EXEMPLO";
    private static final String MERCHANT_CITY = "SAO PAULO";
    private static final String MERCHANT_STATE = "SP";
    private static final String MERCHANT_ZIP = "012345678";
    private static final String TRANSACTION_ID = "TX0000000000001";

    private static final String LIST_TARGET = "pending_authorization_list";
    private static final String LIST_URL = "/pending-authorizations";

    // Mensagens da tela (plano, "Data model", DetailScreenOutcome)
    private static final String MSG_SELECTION_INVALID =
            "Não foi possível identificar a autorização selecionada. Volte à lista e selecione-a novamente.";
    private static final String MSG_INVALID_KEY = "Tecla inválida.";
    private static final String MSG_NOT_FOUND = "Autorização não encontrada.";
    private static final String MSG_LAST = "Esta já é a última autorização.";
    private static final String MSG_FORBIDDEN_FRAUD = "Usuário sem permissão para reportar ou remover fraude.";
    private static final String MSG_UNAVAILABLE = "Erro de sistema ao consultar a autorização. Tente novamente.";
    private static final String MSG_NEXT_UNAVAILABLE =
            "Erro de sistema ao consultar a próxima autorização. Tente novamente.";
    private static final String MSG_FRAUD_FAILED =
            "Erro de sistema ao atualizar a marcação de fraude. Nada foi alterado. Tente novamente.";
    private static final String MSG_UNAUTHENTICATED = "Usuário não autenticado.";
    private static final String MSG_FORBIDDEN =
            "Usuário sem permissão para a consulta de conta e resumo de autorizações.";

    /** Os dados exibidos da autorização-base (AC-1). */
    private static final View BASE_VIEW =
            new View("03/15/26", "A", "green", "0000", "aprovada", "150.00", "1228", null, null);
    /** Os dados exibidos da autorização-recusada (AC-2). */
    private static final View DECLINED_VIEW =
            new View("03/14/26", "D", "red", "4100", "fundos insuficientes", "0.00", "0127", null, null);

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
    MutableClock clock;

    @Autowired
    ScriptedPendingAuthorizationDetailReader reader;

    @Autowired
    ScriptedScreenFraudMarkingWriter writer;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanStateAndSeedBaseAccount() {
        clock.reset();
        clock.setDate(SYSTEM_DATE);
        jdbc.update("DELETE FROM error_log");
        jdbc.update("DELETE FROM authorization_fraud");
        jdbc.update("DELETE FROM pending_authorization_detail");
        jdbc.update("DELETE FROM pending_authorization_summary");
        reader.reset();
        writer.reset();
        seedSummary(ACCOUNT_ID, CUSTOMER_ID);
        seedDetail(ACCOUNT_ID, CARD, BASE_DATE, BASE_TIME, "260315", "00", "0000", "150.00", "150.00", "1228", "P");
        seedDetail(ACCOUNT_ID, CARD, DECLINED_DATE, DECLINED_TIME, "260314", "05", "4100", "80.00", "0.00", "0127",
                "D");
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado a autorização-base, quando o usuário a seleciona na lista de autorizações pendentes da
     * conta-base, então o detalhe exibe a data "03/15/26" (mês, dia e ano com 2 dígitos), o status "A" em verde, o
     * motivo "0000" com a descrição "aprovada", o valor aprovado 150,00, a validade do cartão "1228", como está gravada,
     * e o status de fraude em branco, sem data de relato da fraude e sem mensagem de erro; nenhum outro dado da
     * autorização é exibido (hora, número do cartão, valor da transação, comerciante etc.); e nenhum dado é alterado por
     * exibir o detalhe.
     */
    @Test
    @DisplayName("AC-1 exibe só os dados pedidos da autorização aprovada, sem alterar nada")
    void test_ac1_exibe_so_os_dados_pedidos_da_autorizacao_aprovada_sem_alterar_nada() {
        // Dado
        Snapshot before = snapshot();

        // Quando
        HttpResult result = enter(ACCOUNT, BASE_KEY);

        // Então
        assertDisplays(result, BASE_KEY, BASE_VIEW);
        JsonNode authorization = result.body().path("authorization");
        assertThat(authorization.toString()).as("nenhum outro dado da autorização")
                .doesNotContain(BASE_TIME).doesNotContain("14:30").doesNotContain(CARD)
                .doesNotContain(MERCHANT_NAME).doesNotContain(MERCHANT_ID).doesNotContain(TRANSACTION_ID);
        assertThat(result.raw()).as("o corpo não traz o cartão nem o comerciante").doesNotContain(CARD)
                .doesNotContain(MERCHANT_NAME).doesNotContain(MERCHANT_ID).doesNotContain(TRANSACTION_ID);
        assertThat(reader.findSelectedCalls()).as("uma leitura da autorização selecionada").isEqualTo(1);
        assertThat(writer.totalCalls()).as("nenhuma gravação").isZero();
        assertThat(snapshot()).as("Detalhe, Resumo e Registro de fraude sem nenhuma mudança").isEqualTo(before);
        assertThat(count("authorization_fraud")).isZero();
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-2 (US-1) Dado a autorização-recusada, quando o usuário a seleciona na lista, então o detalhe exibe a data
     * "03/14/26", o status "D" em vermelho, o motivo "4100" com a descrição "fundos insuficientes", o valor aprovado
     * 0,00 e a validade do cartão "0127", como está gravada, e nenhum outro dado da autorização.
     */
    @Test
    @DisplayName("AC-2 exibe a autorização recusada com status D vermelho")
    void test_ac2_exibe_autorizacao_recusada_com_status_d_vermelho() {
        // Quando
        HttpResult result = enter(ACCOUNT, DECLINED_KEY);

        // Então
        assertDisplays(result, DECLINED_KEY, DECLINED_VIEW);
        assertThat(result.body().path("authorization").toString()).as("nenhum outro dado da autorização")
                .doesNotContain(DECLINED_TIME).doesNotContain("80.00").doesNotContain(CARD)
                .doesNotContain(MERCHANT_NAME);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-3 (US-1) Dado a autorização-base com status de fraude "F" e data de relato da fraude 2026-03-18, quando o
     * usuário a seleciona, então o detalhe exibe o status de fraude "F" e a data de relato "03/18/26" (MM/DD/AA, o mesmo
     * formato da data da autorização); e, com status de fraude "R" e a mesma data, exibe "R" e "03/18/26".
     */
    @Test
    @DisplayName("AC-3 exibe o status de fraude F e R com a data de relato")
    void test_ac3_exibe_status_de_fraude_f_e_r_com_data_de_relato() {
        // Dado / Quando / Então: F
        setDetailFraud(BASE_DATE, BASE_TIME, "F", PREVIOUS_REPORT_DATE);
        HttpResult reported = enter(ACCOUNT, BASE_KEY);
        assertDisplays(reported, BASE_KEY, BASE_VIEW.withFraud("F", "03/18/26"));

        // Dado / Quando / Então: R
        setDetailFraud(BASE_DATE, BASE_TIME, "R", PREVIOUS_REPORT_DATE);
        HttpResult removed = enter(ACCOUNT, BASE_KEY);
        assertDisplays(removed, BASE_KEY, BASE_VIEW.withFraud("R", "03/18/26"));

        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-4 (US-1) Dado a autorização-base gravada com o motivo "7777", que não está na tabela de exibição dos motivos
     * (BR-3), quando o usuário a seleciona, então o detalhe exibe o motivo "7777", como está gravado, com a descrição
     * "DESCONHECIDO" e os demais dados normalmente.
     */
    @Test
    @DisplayName("AC-4 motivo fora da tabela exibido como gravado e DESCONHECIDO")
    void test_ac4_motivo_fora_da_tabela_exibido_como_gravado_e_desconhecido() {
        // Dado
        jdbc.update("UPDATE pending_authorization_detail SET auth_response_reason = ?"
                + " WHERE account_id = ? AND authorization_date = ? AND authorization_time = ?",
                "7777", ACCOUNT_ID, Date.valueOf(BASE_DATE), BASE_TIME);

        // Quando
        HttpResult result = enter(ACCOUNT, BASE_KEY);

        // Então
        assertDisplays(result, BASE_KEY, BASE_VIEW.withReason("7777", "DESCONHECIDO"));
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-5 (US-1) Dado que o usuário abre o detalhe sem ter selecionado nenhuma autorização na lista de autorizações
     * pendentes (por exemplo, acessando o detalhe diretamente), quando o detalhe é aberto, então o usuário é levado à
     * lista de autorizações pendentes, sem que nenhuma autorização seja lida.
     */
    @Test
    @DisplayName("AC-5 sem seleção leva à lista sem ler nada")
    void test_ac5_sem_selecao_leva_a_lista_sem_ler() {
        // Dado
        Snapshot before = snapshot();
        List<String> noSelection = new ArrayList<>();
        noSelection.add(null); // campos ausentes
        noSelection.add("");

        for (String action : List.of("ENTER", "PF5", "PF8")) {
            for (String empty : noSelection) {
                // Quando
                HttpResult result = send(action, empty, empty);

                // Então
                assertNavigatesToList(result, LIST_URL);
            }
        }
        assertThat(reader.readCalls()).as("nenhuma autorização lida").isZero();
        assertThat(writer.totalCalls()).as("nenhuma gravação").isZero();
        assertThat(snapshot()).isEqualTo(before);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-6 (US-1) Dado que o detalhe é aberto com a identificação da autorização selecionada incompleta ou inválida, por
     * exemplo o ID da conta "1234567890A" ou sem a identificação da autorização, quando o detalhe é aberto, então ele
     * exibe a mensagem "Não foi possível identificar a autorização selecionada. Volte à lista e selecione-a
     * novamente.", não lê nenhuma autorização e não exibe nenhum dado.
     */
    @Test
    @DisplayName("AC-6 identificação inválida exibe a mensagem sem ler nada")
    void test_ac6_identificacao_invalida_exibe_mensagem_sem_ler() {
        // Dado
        Snapshot before = snapshot();
        List<String[]> invalidSelections = List.of(
                new String[] {"1234567890A", BASE_KEY},
                new String[] {ACCOUNT, null},
                new String[] {ACCOUNT, "2026031514300512X"},
                new String[] {ACCOUNT, "20261315143005123"});

        for (String[] selection : invalidSelections) {
            // Quando
            HttpResult result = enter(selection[0], selection[1]);

            // Então
            assertScreenError(result, 422, "authorization_selection_invalid", MSG_SELECTION_INVALID, false);
            assertSelectionEcho(result, selection[0], selection[1]);
        }
        assertThat(reader.readCalls()).as("nenhuma autorização lida").isZero();
        assertThat(snapshot()).isEqualTo(before);
        assertThat(errorRows()).as("identificação inválida não vai ao Registro de erro").isEmpty();
    }

    /**
     * AC-7 (US-1) Dado que a autorização selecionada não existe mais para a conta-base, quando o detalhe é aberto, então
     * ele exibe a mensagem "Autorização não encontrada.", não exibe nenhum dado e nada é registrado no Registro de
     * erro.
     */
    @Test
    @DisplayName("AC-7 autorização inexistente não é encontrada, sem Registro de erro")
    void test_ac7_autorizacao_inexistente_nao_encontrada_sem_registro_de_erro() {
        // Dado
        Snapshot before = snapshot();
        String missingKey = "20260301000000000";

        // Quando
        HttpResult result = enter(ACCOUNT, missingKey);

        // Então
        assertScreenError(result, 404, "authorization_not_found", MSG_NOT_FOUND, false);
        assertSelectionEcho(result, ACCOUNT, missingKey);
        assertThat(reader.findSelectedCalls()).isEqualTo(1);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(errorRows()).as("nada no Registro de erro").isEmpty();
    }

    /**
     * AC-8 (US-1) Dado a autorização-base, quando o usuário a seleciona e a leitura dela falha por motivo técnico (por
     * exemplo, o armazenamento está indisponível), então o detalhe exibe a mensagem "Erro de sistema ao consultar a
     * autorização. Tente novamente.", sem códigos técnicos, não exibe nenhum dado, e um único erro crítico é registrado
     * no Registro de erro, com os detalhes técnicos da falha.
     */
    @Test
    @DisplayName("AC-8 falha técnica na leitura registra um único erro crítico")
    void test_ac8_falha_tecnica_na_leitura_registra_um_erro_critico() {
        // Dado
        Snapshot before = snapshot();
        reader.failNextFindSelected();

        // Quando
        HttpResult result = enter(ACCOUNT, BASE_KEY);

        // Então
        assertScreenError(result, 503, "authorization_unavailable", MSG_UNAVAILABLE, false);
        assertSelectionEcho(result, ACCOUNT, BASE_KEY);
        assertThat(reader.findSelectedCalls()).as("uma única leitura, sem nova tentativa").isEqualTo(1);
        assertThat(snapshot()).isEqualTo(before);
        assertSingleCriticalError("W001", "AUTH DETAIL VIEW READ FAILED", BASE_KEY, "read-selected-authorization",
                ScriptedPendingAuthorizationDetailReader.SCRIPTED_SQL_STATE,
                ScriptedPendingAuthorizationDetailReader.SCRIPTED_EXCEPTION_CLASS);
    }

    /**
     * AC-9 (US-1) Dado a autorização-base, quando um usuário não autenticado pelo provedor de identidade corporativo, ou
     * autenticado mas sem a permissão de consulta de conta e resumo de autorizações já usada pela funcionalidade 007,
     * tenta abrir o detalhe dela, então o acesso é recusado e nenhum dado da autorização é exibido.
     */
    @Test
    @DisplayName("AC-9 sem autenticação ou sem permissão de consulta é recusado")
    void test_ac9_sem_autenticacao_ou_sem_permissao_de_consulta_recusado() {
        // Não autenticado: sem token e com token que o provedor não reconhece
        assertAccessRejected(send("ENTER", ACCOUNT, BASE_KEY, null), 401, "unauthenticated", MSG_UNAUTHENTICATED);
        assertAccessRejected(send("ENTER", ACCOUNT, BASE_KEY, StubJwtDecoder.INVALID_TOKEN), 401, "unauthenticated",
                MSG_UNAUTHENTICATED);

        // Autenticado sem a permissão de consulta: outra permissão, ou só a de marcação de fraude
        assertAccessRejected(send("ENTER", ACCOUNT, BASE_KEY, StubJwtDecoder.NO_PERMISSION_TOKEN), 403, "forbidden",
                MSG_FORBIDDEN);
        assertAccessRejected(send("ENTER", ACCOUNT, BASE_KEY, StubJwtDecoder.AUTHORIZED_TOKEN), 403, "forbidden",
                MSG_FORBIDDEN);

        assertThat(reader.readCalls()).as("nenhuma autorização lida").isZero();
        assertThat(writer.totalCalls()).isZero();

        // Com a permissão de consulta da 007: como em AC-1
        HttpResult allowed = send("ENTER", ACCOUNT, BASE_KEY, StubJwtDecoder.ACCOUNT_SUMMARY_TOKEN);
        assertDisplays(allowed, BASE_KEY, BASE_VIEW);
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-2

    /**
     * AC-10 (US-2) Dado o detalhe exibindo a autorização-base, quando o usuário pressiona a tecla PF8, então o detalhe
     * passa a exibir a autorização-recusada, com os dados de AC-2, e ela passa a ser a autorização selecionada: um PF5
     * seguinte age sobre a autorização-recusada, e não sobre a autorização-base.
     */
    @Test
    @DisplayName("AC-10 PF8 exibe a próxima e ela passa a ser a selecionada")
    void test_ac10_pf8_exibe_a_proxima_e_ela_passa_a_ser_a_selecionada() {
        // Dado
        Map<String, Object> baseBefore = detailRow(BASE_DATE, BASE_TIME);

        // Quando
        HttpResult next = send("PF8", ACCOUNT, BASE_KEY);

        // Então
        assertDisplays(next, DECLINED_KEY, DECLINED_VIEW);
        assertThat(reader.findNextCalls()).isEqualTo(1);

        // E um PF5 com a seleção devolvida age sobre a autorização-recusada
        HttpResult marked = send("PF5", next.body().path("account_id").asText(),
                next.body().path("authorization_key").asText());
        assertDisplays(marked, DECLINED_KEY, DECLINED_VIEW.withFraud("F", "03/20/26"));
        Map<String, Object> declined = detailRow(DECLINED_DATE, DECLINED_TIME);
        assertThat(text(declined, "auth_fraud")).isEqualTo("F");
        assertThat(declined.get("fraud_report_date")).isEqualTo(SYSTEM_DATE);
        assertThat(detailRow(BASE_DATE, BASE_TIME)).as("a autorização-base não muda").isEqualTo(baseBefore);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-11 (US-2) Dado o detalhe exibindo a autorização-recusada, a última da conta-base, quando o usuário pressiona
     * PF8, então o detalhe exibe a mensagem "Esta já é a última autorização." e continua exibindo a
     * autorização-recusada, com os mesmos dados, que continua sendo a selecionada.
     */
    @Test
    @DisplayName("AC-11 PF8 na última avisa e mantém a seleção")
    void test_ac11_pf8_na_ultima_avisa_e_mantem_a_selecao() {
        // Dado
        Snapshot before = snapshot();

        // Quando
        HttpResult result = send("PF8", ACCOUNT, DECLINED_KEY);

        // Então
        assertLastAuthorization(result);
        assertThat(reader.findNextCalls()).isEqualTo(1);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-12 (US-2) Dado o detalhe exibindo a autorização-recusada, a última da conta-base, e uma outra conta,
     * 10987654321, com autorizações pendentes, quando o usuário pressiona PF8, então nenhuma autorização da conta
     * 10987654321 é exibida e o resultado é o de AC-11: PF8 só percorre as autorizações da mesma conta.
     */
    @Test
    @DisplayName("AC-12 PF8 não passa para outra conta")
    void test_ac12_pf8_nao_passa_para_outra_conta() {
        // Dado: a outra conta, com autorizações mais recentes e mais antigas que as da conta-base
        seedSummary(OTHER_ACCOUNT_ID, OTHER_CUSTOMER_ID);
        seedDetail(OTHER_ACCOUNT_ID, OTHER_CARD, LocalDate.of(2026, 3, 16), "090000000", "260316", "00", "0000",
                "40.00", "40.00", "0329", "P");
        seedDetail(OTHER_ACCOUNT_ID, OTHER_CARD, LocalDate.of(2026, 3, 13), "080000000", "260313", "00", "0000",
                "30.00", "30.00", "0329", "P");

        // Quando
        HttpResult result = send("PF8", ACCOUNT, DECLINED_KEY);

        // Então
        assertLastAuthorization(result);
        assertThat(result.raw()).as("nada da outra conta").doesNotContain(OTHER_ACCOUNT).doesNotContain(OTHER_CARD)
                .doesNotContain("20260313080000000").doesNotContain("03/13/26");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-13 (US-2) Dado o detalhe exibindo a autorização-base, quando o usuário pressiona PF8 e a leitura da próxima
     * autorização falha por motivo técnico, então o detalhe exibe a mensagem "Erro de sistema ao consultar a próxima
     * autorização. Tente novamente.", sem códigos técnicos, continua exibindo a autorização-base, e um único erro
     * crítico é registrado no Registro de erro.
     */
    @Test
    @DisplayName("AC-13 falha técnica no PF8 mantém a autorização e registra um erro")
    void test_ac13_falha_tecnica_no_pf8_mantem_a_autorizacao_e_registra_um_erro() {
        // Dado
        Snapshot before = snapshot();
        reader.failNextFindNext();

        // Quando
        HttpResult result = send("PF8", ACCOUNT, BASE_KEY);

        // Então
        assertScreenError(result, 503, "next_authorization_unavailable", MSG_NEXT_UNAVAILABLE, true);
        assertSelectionEcho(result, ACCOUNT, BASE_KEY);
        assertThat(reader.findNextCalls()).as("uma única leitura, sem nova tentativa").isEqualTo(1);
        assertThat(snapshot()).isEqualTo(before);
        assertSingleCriticalError("W002", "AUTH DETAIL NEXT READ FAILED", BASE_KEY, "read-next-authorization",
                ScriptedPendingAuthorizationDetailReader.SCRIPTED_SQL_STATE,
                ScriptedPendingAuthorizationDetailReader.SCRIPTED_EXCEPTION_CLASS);
    }

    // =================================================================== US-3

    /**
     * AC-14 (US-3) Dado o detalhe exibindo qualquer autorização da conta-base, inclusive depois de um ou mais PF8,
     * quando o usuário pressiona a tecla PF3, então ele volta à lista de autorizações pendentes da conta-base, e nenhum
     * dado é alterado.
     */
    @Test
    @DisplayName("AC-14 PF3 volta à lista da conta sem alterar nada")
    void test_ac14_pf3_volta_a_lista_da_conta_sem_alterar_nada() {
        // Dado
        Snapshot before = snapshot();
        String accountListUrl = LIST_URL + "?account_id=" + ACCOUNT;

        // Quando / Então: a partir da autorização-base
        HttpResult fromBase = send("PF3", ACCOUNT, BASE_KEY);
        assertNavigatesToList(fromBase, accountListUrl);
        assertThat(reader.readCalls()).as("PF3 não lê nada").isZero();

        // Quando / Então: depois de um PF8, com a seleção devolvida
        HttpResult next = send("PF8", ACCOUNT, BASE_KEY);
        assertThat(next.status()).as("PF8; corpo: %s", next.raw()).isEqualTo(200);
        reader.clearCalls();
        HttpResult afterNext = send("PF3", next.body().path("account_id").asText(),
                next.body().path("authorization_key").asText());
        assertNavigatesToList(afterNext, accountListUrl);
        assertThat(reader.readCalls()).as("PF3 não lê nada").isZero();

        assertThat(writer.totalCalls()).isZero();
        assertThat(snapshot()).as("nenhum dado alterado").isEqualTo(before);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-15 (US-3) Dado o detalhe exibindo a autorização-base, quando o usuário pressiona Enter, então o detalhe exibe
     * de novo a autorização-base, com os dados como estão gravados no momento, e não muda de autorização.
     */
    @Test
    @DisplayName("AC-15 Enter exibe de novo os dados como gravados")
    void test_ac15_enter_exibe_de_novo_os_dados_como_gravados() {
        // Dado: o detalhe exibindo a autorização-base
        HttpResult first = enter(ACCOUNT, BASE_KEY);
        assertDisplays(first, BASE_KEY, BASE_VIEW);

        // Quando: Enter de novo
        HttpResult second = enter(ACCOUNT, BASE_KEY);

        // Então: os mesmos dados e a mesma autorização
        assertDisplays(second, BASE_KEY, BASE_VIEW);
        assertThat(second.body().path("authorization")).isEqualTo(first.body().path("authorization"));

        // E, com a autorização alterada no banco, Enter mostra o que está gravado no momento
        setDetailFraud(BASE_DATE, BASE_TIME, "F", PREVIOUS_REPORT_DATE);
        HttpResult third = enter(ACCOUNT, BASE_KEY);
        assertDisplays(third, BASE_KEY, BASE_VIEW.withFraud("F", "03/18/26"));
        assertThat(reader.findSelectedCalls()).as("cada Enter relê do banco").isEqualTo(3);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-16 (US-3) Dado o detalhe exibindo a autorização-base, quando o usuário pressiona uma tecla sem função no
     * detalhe, por exemplo PF1, PF7 ou PF12, então o detalhe exibe a mensagem "Tecla inválida.", continua exibindo a
     * autorização-base e nenhum dado é alterado.
     */
    @Test
    @DisplayName("AC-16 tecla sem função responde Tecla inválida e mantém a tela")
    void test_ac16_tecla_sem_funcao_responde_tecla_invalida_e_mantem_a_tela() {
        // Dado
        Snapshot before = snapshot();
        List<String> actions = new ArrayList<>(List.of("PF1", "PF7", "PF12", "XYZ"));
        actions.add(null); // ação ausente

        for (String action : actions) {
            // Quando
            HttpResult result = send(action, ACCOUNT, BASE_KEY);

            // Então
            assertScreenError(result, 422, "invalid_key", MSG_INVALID_KEY, true);
            assertSelectionEcho(result, ACCOUNT, BASE_KEY);
        }
        assertThat(reader.readCalls()).as("nada lido").isZero();
        assertThat(writer.totalCalls()).as("nada gravado").isZero();
        assertThat(snapshot()).as("nenhum dado alterado").isEqualTo(before);
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-4

    /**
     * AC-17 (US-4) Dado o detalhe exibindo a autorização-base, sem status de fraude, e nenhum Registro de fraude para o
     * cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123000, quando um usuário com a permissão de marcação
     * de fraude pressiona a tecla PF5, então é criado um único Registro de fraude para esse cartão e esse timestamp, com
     * indicador de fraude "Y", data de relato 2026-03-20, conta 12345678901, cliente 123456789 e os demais dados da
     * autorização-base; o Detalhe de autorização pendente passa a ter status de fraude "F" e data de relato da fraude
     * 2026-03-20; e o detalhe exibe o status de fraude "F" e a data "03/20/26", sem nenhuma mensagem, nem de erro nem
     * de confirmação.
     */
    @Test
    @DisplayName("AC-17 PF5 sem fraude reporta: cria o Registro Y e o Detalhe F")
    void test_ac17_pf5_sem_fraude_reporta_cria_registro_y_e_detalhe_f() {
        // Quando
        HttpResult result = send("PF5", ACCOUNT, BASE_KEY);

        // Então: a tela
        assertDisplays(result, BASE_KEY, BASE_VIEW.withFraud("F", "03/20/26"));

        // Então: um único Registro de fraude com os dados da autorização-base
        List<Map<String, Object>> frauds = fraudRows();
        assertThat(frauds).as("um único Registro de fraude").hasSize(1);
        Map<String, Object> fraud = frauds.get(0);
        assertThat(text(fraud, "card_number")).isEqualTo(CARD);
        assertThat(fraud.get("auth_timestamp")).isEqualTo(BASE_AUTH_TS);
        assertThat(text(fraud, "auth_fraud")).isEqualTo("Y");
        assertThat(fraud.get("fraud_report_date")).isEqualTo(SYSTEM_DATE);
        assertThat(((Number) fraud.get("account_id")).longValue()).isEqualTo(ACCOUNT_ID);
        assertThat(((Number) fraud.get("customer_id")).longValue()).as("cliente do Resumo da conta")
                .isEqualTo(CUSTOMER_ID);
        assertThat(text(fraud, "auth_type")).isEqualTo(AUTH_TYPE);
        assertThat(text(fraud, "card_expiry_date")).isEqualTo("1228");
        assertThat(text(fraud, "message_type")).isEqualTo(MESSAGE_TYPE);
        assertThat(text(fraud, "message_source")).isEqualTo(MESSAGE_SOURCE);
        assertThat(text(fraud, "processing_code")).isEqualTo(PROCESSING_CODE);
        assertThat(text(fraud, "merchant_category_code")).isEqualTo(MCC);
        assertThat(text(fraud, "acquirer_country_code")).isEqualTo(ACQUIRER_COUNTRY);
        assertThat(((Number) fraud.get("pos_entry_mode")).intValue()).isEqualTo(Integer.parseInt(POS_ENTRY_MODE));
        assertThat(text(fraud, "merchant_id")).isEqualTo(MERCHANT_ID);
        assertThat(text(fraud, "merchant_name")).isEqualTo(MERCHANT_NAME);
        assertThat(text(fraud, "merchant_city")).isEqualTo(MERCHANT_CITY);
        assertThat(text(fraud, "merchant_state")).isEqualTo(MERCHANT_STATE);
        assertThat(text(fraud, "merchant_zip")).isEqualTo(MERCHANT_ZIP);
        assertThat(text(fraud, "transaction_id")).isEqualTo(TRANSACTION_ID);
        assertThat((BigDecimal) fraud.get("transaction_amount")).isEqualByComparingTo("150.00");
        assertThat((BigDecimal) fraud.get("approved_amount")).isEqualByComparingTo("150.00");
        assertThat(text(fraud, "auth_response_code")).isEqualTo("00");
        assertThat(text(fraud, "match_status")).as("P vira N, pelas regras da 004/005").isEqualTo("N");

        // Então: o Detalhe
        Map<String, Object> detail = detailRow(BASE_DATE, BASE_TIME);
        assertThat(text(detail, "auth_fraud")).isEqualTo("F");
        assertThat(detail.get("fraud_report_date")).isEqualTo(SYSTEM_DATE);
        assertThat(detailRow(DECLINED_DATE, DECLINED_TIME).get("auth_fraud")).as("a recusada não muda").isNull();

        assertThat(writer.insertFraudRecordCalls()).isEqualTo(1);
        assertThat(writer.updateFraudIndicatorCalls()).isZero();
        assertThat(writer.updateDetailFraudStatusCalls()).isEqualTo(1);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-18 (US-4) Dado o detalhe exibindo a autorização-base com status de fraude "F" e data de relato 2026-03-18, e o
     * Registro de fraude dela com indicador "Y" e data de relato 2026-03-18, quando o usuário com a permissão de
     * marcação de fraude pressiona PF5, então o mesmo Registro de fraude passa a ter indicador "N" e data de relato
     * 2026-03-20, sem criar outro e sem mudar os demais campos dele; o Detalhe de autorização pendente passa a ter
     * status de fraude "R" e data de relato 2026-03-20; e o detalhe exibe "R" e "03/20/26", sem nenhuma mensagem.
     */
    @Test
    @DisplayName("AC-18 PF5 com F remove: Registro N e Detalhe R")
    void test_ac18_pf5_com_f_remove_atualiza_registro_n_e_detalhe_r() {
        // Dado: o Registro com outros valores, de propósito diferentes dos da autorização-base
        setDetailFraud(BASE_DATE, BASE_TIME, "F", PREVIOUS_REPORT_DATE);
        seedFraudRecord(BASE_AUTH_TS, "Y", PREVIOUS_REPORT_DATE);
        Map<String, Object> recordBefore = singleFraudRow();

        // Quando
        HttpResult result = send("PF5", ACCOUNT, BASE_KEY);

        // Então
        assertDisplays(result, BASE_KEY, BASE_VIEW.withFraud("R", "03/20/26"));
        assertThat(fraudRows()).as("o mesmo registro, só com o indicador e a data mudados")
                .containsExactly(withFraud(recordBefore, "N", SYSTEM_DATE));
        Map<String, Object> detail = detailRow(BASE_DATE, BASE_TIME);
        assertThat(text(detail, "auth_fraud")).isEqualTo("R");
        assertThat(detail.get("fraud_report_date")).isEqualTo(SYSTEM_DATE);
        assertThat(writer.insertFraudRecordCalls()).as("nenhum registro novo").isZero();
        assertThat(writer.updateFraudIndicatorCalls()).isEqualTo(1);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-19 (US-4) Dado o detalhe exibindo a autorização-base com status de fraude "R" e data de relato 2026-03-18, e o
     * Registro de fraude dela com indicador "N", quando o usuário com a permissão de marcação de fraude pressiona PF5,
     * então a fraude é removida de novo, e não reportada: o Registro de fraude continua com indicador "N" e passa a ter
     * data de relato 2026-03-20, o Detalhe de autorização pendente continua com status de fraude "R" e passa a ter data
     * de relato 2026-03-20, e o detalhe exibe "R" e "03/20/26", sem nenhuma mensagem.
     */
    @Test
    @DisplayName("AC-19 PF5 com R remove de novo e atualiza a data")
    void test_ac19_pf5_com_r_remove_de_novo_e_atualiza_a_data() {
        // Dado
        setDetailFraud(BASE_DATE, BASE_TIME, "R", PREVIOUS_REPORT_DATE);
        seedFraudRecord(BASE_AUTH_TS, "N", PREVIOUS_REPORT_DATE);
        Map<String, Object> recordBefore = singleFraudRow();

        // Quando
        HttpResult result = send("PF5", ACCOUNT, BASE_KEY);

        // Então
        assertDisplays(result, BASE_KEY, BASE_VIEW.withFraud("R", "03/20/26"));
        assertThat(fraudRows()).containsExactly(withFraud(recordBefore, "N", SYSTEM_DATE));
        Map<String, Object> detail = detailRow(BASE_DATE, BASE_TIME);
        assertThat(text(detail, "auth_fraud")).as("continua R, e não volta a F").isEqualTo("R");
        assertThat(detail.get("fraud_report_date")).isEqualTo(SYSTEM_DATE);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-20 (US-4) Dado o detalhe exibindo a autorização-base, sem status de fraude, e nenhum Registro de fraude para a
     * chave dela, quando o usuário com a permissão de marcação de fraude pressiona PF5 e a criação do Registro de
     * fraude falha por motivo técnico, então nenhum Registro de fraude é criado, o Detalhe de autorização pendente
     * continua sem status de fraude e sem data de relato, o detalhe continua exibindo o status de fraude em branco e
     * exibe a mensagem "Erro de sistema ao atualizar a marcação de fraude. Nada foi alterado. Tente novamente.", sem
     * códigos técnicos, e um único erro crítico é registrado no Registro de erro.
     */
    @Test
    @DisplayName("AC-20 falha na criação do Registro: nada muda e um erro crítico")
    void test_ac20_falha_na_criacao_do_registro_nada_muda_e_um_erro_critico() {
        // Dado
        Snapshot before = snapshot();
        writer.failNextInsertFraudRecord();

        // Quando
        HttpResult result = send("PF5", ACCOUNT, BASE_KEY);

        // Então
        assertScreenError(result, 503, "fraud_marking_failed", MSG_FRAUD_FAILED, true);
        assertSelectionEcho(result, ACCOUNT, BASE_KEY);
        assertThat(count("authorization_fraud")).as("nenhum Registro de fraude criado").isZero();
        Map<String, Object> detail = detailRow(BASE_DATE, BASE_TIME);
        assertThat(detail.get("auth_fraud")).as("Detalhe sem status de fraude").isNull();
        assertThat(detail.get("fraud_report_date")).as("Detalhe sem data de relato").isNull();
        assertThat(snapshot()).isEqualTo(before);
        assertThat(writer.insertFraudRecordCalls()).as("uma tentativa só").isEqualTo(1);
        assertThat(writer.updateDetailFraudStatusCalls()).isZero();
        assertSingleCriticalError("W003", "AUTH DETAIL FRAUD MARK FAILED", BASE_KEY, "insert-fraud-record",
                ScriptedScreenFraudMarkingWriter.SCRIPTED_SQL_STATE,
                ScriptedScreenFraudMarkingWriter.SCRIPTED_EXCEPTION_CLASS);
    }

    /**
     * AC-21 (US-4) Dado o detalhe exibindo a autorização-base com status de fraude "F" e data de relato 2026-03-18, e o
     * Registro de fraude dela com indicador "Y" e data de relato 2026-03-18, quando o usuário com a permissão de
     * marcação de fraude pressiona PF5 e a atualização do Registro de fraude falha por motivo técnico, então o Registro
     * de fraude continua com indicador "Y" e data 2026-03-18, o Detalhe de autorização pendente continua com status "F"
     * e data 2026-03-18, o detalhe continua exibindo "F" e "03/18/26" e exibe a mensagem de AC-20, e um único erro
     * crítico é registrado no Registro de erro.
     */
    @Test
    @DisplayName("AC-21 falha na atualização do Registro: nada muda e um erro crítico")
    void test_ac21_falha_na_atualizacao_do_registro_nada_muda_e_um_erro_critico() {
        // Dado
        setDetailFraud(BASE_DATE, BASE_TIME, "F", PREVIOUS_REPORT_DATE);
        seedFraudRecord(BASE_AUTH_TS, "Y", PREVIOUS_REPORT_DATE);
        Snapshot before = snapshot();
        writer.failNextUpdateFraudIndicator();

        // Quando
        HttpResult result = send("PF5", ACCOUNT, BASE_KEY);

        // Então
        assertScreenError(result, 503, "fraud_marking_failed", MSG_FRAUD_FAILED, true);
        assertSelectionEcho(result, ACCOUNT, BASE_KEY);
        Map<String, Object> fraud = singleFraudRow();
        assertThat(text(fraud, "auth_fraud")).isEqualTo("Y");
        assertThat(fraud.get("fraud_report_date")).isEqualTo(PREVIOUS_REPORT_DATE);
        Map<String, Object> detail = detailRow(BASE_DATE, BASE_TIME);
        assertThat(text(detail, "auth_fraud")).isEqualTo("F");
        assertThat(detail.get("fraud_report_date")).isEqualTo(PREVIOUS_REPORT_DATE);
        assertThat(snapshot()).isEqualTo(before);
        assertThat(writer.updateFraudIndicatorCalls()).as("uma tentativa só").isEqualTo(1);
        assertThat(writer.insertFraudRecordCalls()).isZero();
        assertThat(writer.updateDetailFraudStatusCalls()).isZero();
        assertSingleCriticalError("W003", "AUTH DETAIL FRAUD MARK FAILED", BASE_KEY, "update-fraud-record",
                ScriptedScreenFraudMarkingWriter.SCRIPTED_SQL_STATE,
                ScriptedScreenFraudMarkingWriter.SCRIPTED_EXCEPTION_CLASS);
    }

    /**
     * AC-22 (US-4) Dado o detalhe exibindo a autorização-base, sem status de fraude, e nenhum Registro de fraude para a
     * chave dela, quando o usuário com a permissão de marcação de fraude pressiona PF5, o Registro de fraude é gravado
     * com sucesso, mas a gravação do status de fraude no Detalhe de autorização pendente falha por motivo técnico,
     * então a gravação do Registro de fraude também é desfeita (nenhum Registro de fraude existe para a chave), o
     * Detalhe continua sem status de fraude, o detalhe exibe a mensagem de AC-20 e um único erro crítico é registrado
     * no Registro de erro.
     */
    @Test
    @DisplayName("AC-22 falha no Detalhe desfaz o Registro de fraude")
    void test_ac22_falha_no_detalhe_desfaz_o_registro_de_fraude() {
        // Dado
        Snapshot before = snapshot();
        writer.failNextUpdateDetailFraudStatus();

        // Quando
        HttpResult result = send("PF5", ACCOUNT, BASE_KEY);

        // Então
        assertScreenError(result, 503, "fraud_marking_failed", MSG_FRAUD_FAILED, true);
        assertSelectionEcho(result, ACCOUNT, BASE_KEY);
        assertThat(writer.insertFraudRecordCalls()).as("o Registro de fraude foi gravado antes da falha").isEqualTo(1);
        assertThat(writer.updateDetailFraudStatusCalls()).as("uma tentativa só").isEqualTo(1);
        assertThat(count("authorization_fraud")).as("a gravação do Registro de fraude foi desfeita").isZero();
        Map<String, Object> detail = detailRow(BASE_DATE, BASE_TIME);
        assertThat(detail.get("auth_fraud")).as("Detalhe sem status de fraude").isNull();
        assertThat(detail.get("fraud_report_date")).isNull();
        assertThat(snapshot()).isEqualTo(before);
        assertSingleCriticalError("W003", "AUTH DETAIL FRAUD MARK FAILED", BASE_KEY, "update-detail-fraud-status",
                ScriptedScreenFraudMarkingWriter.SCRIPTED_SQL_STATE,
                ScriptedScreenFraudMarkingWriter.SCRIPTED_EXCEPTION_CLASS);
    }

    /**
     * AC-23 (US-4) Dado o detalhe exibindo a autorização-base, sem status de fraude, quando um usuário com a permissão
     * de consulta de conta e resumo de autorizações, mas sem a permissão de marcação de fraude da funcionalidade 005,
     * pressiona PF5, então a marcação é recusada com a mensagem "Usuário sem permissão para reportar ou remover
     * fraude.", nenhum Registro de fraude é criado ou alterado, o Detalhe de autorização pendente não muda e o detalhe
     * continua exibindo a autorização-base.
     */
    @Test
    @DisplayName("AC-23 PF5 sem permissão de marcação é recusado sem gravar")
    void test_ac23_pf5_sem_permissao_de_marcacao_recusado_sem_gravar() {
        // Dado
        Snapshot before = snapshot();

        // Quando
        HttpResult result = send("PF5", ACCOUNT, BASE_KEY, StubJwtDecoder.ACCOUNT_SUMMARY_TOKEN);

        // Então
        assertScreenError(result, 403, "fraud_marking_forbidden", MSG_FORBIDDEN_FRAUD, true);
        assertSelectionEcho(result, ACCOUNT, BASE_KEY);
        assertThat(reader.readCalls()).as("nada lido").isZero();
        assertThat(writer.totalCalls()).as("nada gravado").isZero();
        assertThat(count("authorization_fraud")).isZero();
        assertThat(snapshot()).as("Detalhe e Registro de fraude sem mudança").isEqualTo(before);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-24 (US-4) Dado o detalhe exibindo a autorização-recusada, depois de um PF8 a partir da autorização-base, ambas
     * sem status de fraude, quando o usuário com a permissão de marcação de fraude pressiona PF5, então só a
     * autorização-recusada passa a ter status de fraude "F", com o Registro de fraude da chave dela; a autorização-base
     * continua sem status de fraude e sem Registro de fraude criado por esta ação.
     */
    @Test
    @DisplayName("AC-24 PF5 depois de PF8 marca só a autorização exibida")
    void test_ac24_pf5_depois_de_pf8_marca_so_a_autorizacao_exibida() {
        // Dado: o detalhe exibindo a autorização-recusada depois de um PF8
        HttpResult next = send("PF8", ACCOUNT, BASE_KEY);
        assertThat(next.body().path("authorization_key").asText()).as("PF8; corpo: %s", next.raw())
                .isEqualTo(DECLINED_KEY);

        // Quando
        HttpResult result = send("PF5", next.body().path("account_id").asText(),
                next.body().path("authorization_key").asText());

        // Então
        assertDisplays(result, DECLINED_KEY, DECLINED_VIEW.withFraud("F", "03/20/26"));
        List<Map<String, Object>> frauds = fraudRows();
        assertThat(frauds).as("um único Registro de fraude, o da recusada").hasSize(1);
        assertThat(text(frauds.get(0), "card_number")).isEqualTo(CARD);
        assertThat(frauds.get(0).get("auth_timestamp")).isEqualTo(DECLINED_AUTH_TS);
        assertThat(text(frauds.get(0), "auth_fraud")).isEqualTo("Y");
        assertThat(fraudRows().stream().filter(row -> BASE_AUTH_TS.equals(row.get("auth_timestamp"))))
                .as("nenhum Registro de fraude da autorização-base").isEmpty();
        assertThat(text(detailRow(DECLINED_DATE, DECLINED_TIME), "auth_fraud")).isEqualTo("F");
        Map<String, Object> base = detailRow(BASE_DATE, BASE_TIME);
        assertThat(base.get("auth_fraud")).as("a autorização-base continua sem status de fraude").isNull();
        assertThat(base.get("fraud_report_date")).isNull();
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== apoio: verificações

    /** Os dados exibidos esperados de uma autorização; status e data de relato da fraude nulos = ausentes. */
    private record View(String authDate, String approvalStatus, String approvalStatusColor, String reasonCode,
            String reasonDescription, String approvedAmount, String cardExpiryDate, String fraudStatus,
            String fraudReportDate) {

        View withFraud(String status, String reportDate) {
            return new View(authDate, approvalStatus, approvalStatusColor, reasonCode, reasonDescription,
                    approvedAmount, cardExpiryDate, status, reportDate);
        }

        View withReason(String code, String description) {
            return new View(authDate, approvalStatus, approvalStatusColor, code, description, approvedAmount,
                    cardExpiryDate, fraudStatus, fraudReportDate);
        }
    }

    /**
     * Sucesso com dados (ENTER, PF8 com próxima, PF5 com sucesso): HTTP 200, sem {@code error_code}, sem mensagem,
     * sem {@code keep_display} verdadeiro e sem navegação; a seleção devolvida; {@code authorization} com exatamente os
     * campos de BR-2 (os de fraude só com F ou R) e os valores exatos; nenhum campo nulo serializado; o número do
     * cartão nunca aparece.
     */
    private static void assertDisplays(HttpResult result, String expectedKey, View expected) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(200);
        JsonNode body = result.body();
        assertThat(body.has("error_code")).as("sem error_code; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("message")).as("sem mensagem; corpo: %s", result.raw()).isFalse();
        assertThat(body.path("keep_display").asBoolean(false)).as("sem keep_display; corpo: %s", result.raw())
                .isFalse();
        assertThat(body.has("navigation")).as("sem navigation; corpo: %s", result.raw()).isFalse();
        assertSelectionEcho(result, ACCOUNT, expectedKey);

        JsonNode authorization = body.path("authorization");
        assertThat(authorization.isObject()).as("authorization; corpo: %s", result.raw()).isTrue();
        Set<String> expectedFields = new LinkedHashSet<>(List.of("auth_date", "approval_status",
                "approval_status_color", "reason_code", "reason_description", "approved_amount", "card_expiry_date"));
        if (expected.fraudStatus() != null) {
            expectedFields.add("fraud_status");
            expectedFields.add("fraud_report_date");
        }
        assertThat(fieldNames(authorization)).as("só os dados de BR-2; corpo: %s", result.raw())
                .containsExactlyInAnyOrderElementsOf(expectedFields);

        assertText(result, authorization, "auth_date", expected.authDate());
        assertText(result, authorization, "approval_status", expected.approvalStatus());
        assertText(result, authorization, "approval_status_color", expected.approvalStatusColor());
        assertText(result, authorization, "reason_code", expected.reasonCode());
        assertText(result, authorization, "reason_description", expected.reasonDescription());
        assertDecimal(result, authorization, "approved_amount", expected.approvedAmount());
        assertText(result, authorization, "card_expiry_date", expected.cardExpiryDate());
        if (expected.fraudStatus() != null) {
            assertText(result, authorization, "fraud_status", expected.fraudStatus());
            assertText(result, authorization, "fraud_report_date", expected.fraudReportDate());
        }

        assertThat(result.raw()).as("campos sem valor são omitidos, nunca null").doesNotContain(":null");
        assertThat(result.raw()).as("o número do cartão não é exibido").doesNotContain(CARD);
    }

    /**
     * Erro com a forma da tela: o status HTTP, o {@code error_code} e a mensagem exata da tabela; a mensagem sem
     * códigos técnicos (nem o {@code error_code}, nem "SQL", "DB2" ou "STATE"); o {@code keep_display} da tabela;
     * nenhum dado da autorização nem navegação; nenhum campo nulo; nem o número do cartão nem o texto da exceção.
     */
    private static void assertScreenError(HttpResult result, int httpStatus, String errorCode, String message,
            boolean keepDisplay) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        JsonNode body = result.body();
        assertThat(body.path("error_code").asText()).as("error_code; corpo: %s", result.raw()).isEqualTo(errorCode);
        String shown = body.path("message").asText();
        assertThat(shown).as("mensagem; corpo: %s", result.raw()).isEqualTo(message);
        assertThat(shown).as("mensagem sem códigos técnicos").doesNotContain(errorCode).doesNotContain("SQL")
                .doesNotContain("DB2").doesNotContain("STATE");
        if (keepDisplay) {
            assertThat(body.path("keep_display").isBoolean() && body.path("keep_display").booleanValue())
                    .as("keep_display verdadeiro; corpo: %s", result.raw()).isTrue();
        } else {
            assertThat(body.path("keep_display").asBoolean(false)).as("sem keep_display; corpo: %s", result.raw())
                    .isFalse();
        }
        assertThat(body.has("authorization")).as("nenhum dado da autorização; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("navigation")).as("sem navigation; corpo: %s", result.raw()).isFalse();
        assertThat(result.raw()).as("campos sem valor são omitidos, nunca null").doesNotContain(":null");
        assertThat(result.raw()).as("o número do cartão não aparece").doesNotContain(CARD);
        assertThat(result.raw()).as("o texto da exceção não chega à tela").doesNotContain("roteirizada");
    }

    /** "Esta já é a última autorização." (AC-11, AC-12): 200, sem error_code, com keep_display e a seleção da recusada. */
    private static void assertLastAuthorization(HttpResult result) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(200);
        JsonNode body = result.body();
        assertThat(body.path("message").asText()).as("mensagem; corpo: %s", result.raw()).isEqualTo(MSG_LAST);
        assertThat(body.has("error_code")).as("não é recusa nem falha; corpo: %s", result.raw()).isFalse();
        assertThat(body.path("keep_display").isBoolean() && body.path("keep_display").booleanValue())
                .as("keep_display verdadeiro; corpo: %s", result.raw()).isTrue();
        assertSelectionEcho(result, ACCOUNT, DECLINED_KEY);
        assertThat(body.has("authorization")).as("nenhum dado novo; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("navigation")).as("sem navigation; corpo: %s", result.raw()).isFalse();
        assertThat(result.raw()).doesNotContain(":null").doesNotContain(CARD);
    }

    /** Navegação para a lista de autorizações pendentes (AC-5, AC-14): 200 com o destino e o endereço exatos. */
    private static void assertNavigatesToList(HttpResult result, String url) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(200);
        JsonNode body = result.body();
        JsonNode navigation = body.path("navigation");
        assertThat(navigation.path("target").asText()).as("destino; corpo: %s", result.raw()).isEqualTo(LIST_TARGET);
        assertThat(navigation.path("url").asText()).as("endereço; corpo: %s", result.raw()).isEqualTo(url);
        assertThat(body.has("error_code")).as("sem error_code; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("message")).as("sem mensagem; corpo: %s", result.raw()).isFalse();
        assertThat(body.has("authorization")).as("nenhum dado da autorização; corpo: %s", result.raw()).isFalse();
        assertThat(result.raw()).doesNotContain(":null").doesNotContain(CARD);
    }

    /** Recusa da cadeia de segurança (401/403), na forma da tela: o error_code e a mensagem; nenhum dado. */
    private static void assertAccessRejected(HttpResult result, int httpStatus, String errorCode, String message) {
        assertThat(result.status()).as("status HTTP; corpo: %s", result.raw()).isEqualTo(httpStatus);
        assertThat(result.body().path("error_code").asText()).as("error_code; corpo: %s", result.raw())
                .isEqualTo(errorCode);
        assertThat(result.body().path("message").asText()).as("mensagem; corpo: %s", result.raw()).isEqualTo(message);
        assertThat(result.body().has("authorization")).as("nenhum dado da autorização; corpo: %s", result.raw())
                .isFalse();
        assertThat(result.raw()).doesNotContain(CARD).doesNotContain("03/15/26").doesNotContain("aprovada");
    }

    /** A seleção devolvida: {@code account_id} e {@code authorization_key} como dados (nulo = ausente). */
    private static void assertSelectionEcho(HttpResult result, String accountId, String authorizationKey) {
        assertEchoField(result, "account_id", accountId);
        assertEchoField(result, "authorization_key", authorizationKey);
    }

    private static void assertEchoField(HttpResult result, String field, String expected) {
        if (expected == null) {
            assertThat(result.body().has(field)).as("%s ausente; corpo: %s", field, result.raw()).isFalse();
        } else {
            assertThat(result.body().path(field).asText()).as("%s; corpo: %s", field, result.raw())
                    .isEqualTo(expected);
        }
    }

    /**
     * Um único erro crítico no Registro de erro: o código W00n, {@code CRITICAL}/{@code DB} e a mensagem do catálogo;
     * a chave do evento {@code <conta>|<chave da autorização>}; {@code error_code_1} = a operação; {@code error_code_2}
     * com o SQLState e a classe da exceção. Nenhuma coluna traz o número do cartão nem a mensagem da exceção.
     */
    private void assertSingleCriticalError(String locationCode, String catalogMessage, String authorizationKey,
            String operation, String sqlState, String exceptionClass) {
        List<Map<String, Object>> errors = errorRows();
        assertThat(errors).as("um único registro em error_log (%s)", locationCode).hasSize(1);
        Map<String, Object> error = errors.get(0);
        assertThat(text(error, "location_code").trim()).isEqualTo(locationCode);
        assertThat(text(error, "level")).isEqualTo("CRITICAL");
        assertThat(text(error, "subsystem")).isEqualTo("DB");
        assertThat(text(error, "program_id")).isEqualTo("COPAUA0C");
        assertThat(text(error, "transaction_id")).isEqualTo("CP00");
        assertThat(text(error, "message")).isEqualTo(catalogMessage);
        assertThat(text(error, "event_key")).as("chave do evento = conta|chave, nunca o cartão")
                .isEqualTo(ACCOUNT + "|" + authorizationKey);
        assertThat(text(error, "error_code_1")).as("a operação que falhou").isEqualTo(operation);
        assertThat(text(error, "error_code_2")).as("os detalhes técnicos da falha").isNotNull().contains(sqlState)
                .contains(exceptionClass);
        String allColumns = error.toString();
        assertThat(allColumns).as("sem o número do cartão").doesNotContain(CARD);
        assertThat(allColumns).as("sem a mensagem da exceção").doesNotContain("roteirizada")
                .doesNotContain(ScriptedPendingAuthorizationDetailReader.SCRIPTED_FAILURE_MESSAGE)
                .doesNotContain(ScriptedScreenFraudMarkingWriter.SCRIPTED_FAILURE_MESSAGE);
    }

    private static void assertText(HttpResult result, JsonNode parent, String field, String expected) {
        JsonNode node = parent.path(field);
        assertThat(node.isTextual()).as("%s é texto; corpo: %s", field, result.raw()).isTrue();
        assertThat(node.asText()).as("%s; corpo: %s", field, result.raw()).isEqualTo(expected);
    }

    /** Número JSON decimal com o valor e a escala exatos (duas casas), lido sem ponto flutuante. */
    private static void assertDecimal(HttpResult result, JsonNode parent, String field, String expected) {
        JsonNode node = parent.path(field);
        assertThat(node.isNumber()).as("%s é número JSON; corpo: %s", field, result.raw()).isTrue();
        assertThat(node.decimalValue()).as("%s; corpo: %s", field, result.raw())
                .isEqualByComparingTo(expected)
                .isEqualTo(new BigDecimal(expected));
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        Iterator<String> iterator = node.fieldNames();
        iterator.forEachRemaining(names::add);
        return names;
    }

    // =================================================================== apoio: HTTP

    /** O resultado de uma chamada: status HTTP, corpo cru e corpo lido como JSON (ausente se não for JSON). */
    private record HttpResult(int status, String raw, JsonNode body) {
    }

    /** ENTER com a seleção dada, com o token dos dois escopos. */
    private HttpResult enter(String accountId, String authorizationKey) {
        return send("ENTER", accountId, authorizationKey);
    }

    /** A ação e a seleção dadas (nulo = campo ausente), com o token dos dois escopos. */
    private HttpResult send(String action, String accountId, String authorizationKey) {
        return send(action, accountId, authorizationKey, StubJwtDecoder.ACCOUNT_SUMMARY_FRAUD_MARKING_TOKEN);
    }

    /** Envia a interação por {@code POST /api/authorization-detail/interactions}; sem token quando nulo. */
    private HttpResult send(String action, String accountId, String authorizationKey, String token) {
        Map<String, String> fields = new LinkedHashMap<>();
        if (action != null) {
            fields.put("action", action);
        }
        if (accountId != null) {
            fields.put("account_id", accountId);
        }
        if (authorizationKey != null) {
            fields.put("authorization_key", authorizationKey);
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

    /** Um Resumo de autorizações pendentes da conta, com o cliente dado. */
    private void seedSummary(long accountId, long customerId) {
        jdbc.update("INSERT INTO pending_authorization_summary (account_id, customer_id, credit_limit, cash_limit,"
                + " credit_balance, cash_balance, approved_auth_count, approved_auth_amount, declined_auth_count,"
                + " declined_auth_amount) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                accountId, customerId, new BigDecimal("5000.00"), new BigDecimal("1000.00"),
                new BigDecimal("150.00"), new BigDecimal("0.00"), 1, new BigDecimal("150.00"), 1,
                new BigDecimal("80.00"));
    }

    /** Um Detalhe de autorização pendente, sem fraude, com os demais dados fictícios comuns. */
    private void seedDetail(long accountId, String card, LocalDate date, String time, String origDate,
            String responseCode, String reason, String transactionAmount, String approvedAmount, String expiry,
            String matchStatus) {
        jdbc.update("INSERT INTO pending_authorization_detail (account_id, authorization_date, authorization_time,"
                + " original_auth_date, original_auth_time, card_number, transaction_id, transaction_amount,"
                + " auth_response_code, auth_response_reason, approved_amount, match_status, credit_limit,"
                + " credit_balance, auth_type, card_expiry_date, message_type, message_source, processing_code,"
                + " merchant_category_code, acquirer_country_code, pos_entry_mode, merchant_id, merchant_name,"
                + " merchant_city, merchant_state, merchant_zip)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                accountId, Date.valueOf(date), time, origDate, time, card, TRANSACTION_ID,
                new BigDecimal(transactionAmount), responseCode, reason, new BigDecimal(approvedAmount), matchStatus,
                new BigDecimal("5000.00"), new BigDecimal("0.00"), AUTH_TYPE, expiry, MESSAGE_TYPE, MESSAGE_SOURCE,
                PROCESSING_CODE, MCC, ACQUIRER_COUNTRY, POS_ENTRY_MODE, MERCHANT_ID, MERCHANT_NAME, MERCHANT_CITY,
                MERCHANT_STATE, MERCHANT_ZIP);
    }

    /** Grava por JDBC o status de fraude e a data de relato de um Detalhe da conta-base. */
    private void setDetailFraud(LocalDate date, String time, String authFraud, LocalDate reportDate) {
        int updated = jdbc.update("UPDATE pending_authorization_detail SET auth_fraud = ?, fraud_report_date = ?"
                + " WHERE account_id = ? AND authorization_date = ? AND authorization_time = ?",
                authFraud, Date.valueOf(reportDate), ACCOUNT_ID, Date.valueOf(date), time);
        assertThat(updated).isEqualTo(1);
    }

    /**
     * Um Registro de fraude do cartão-base no timestamp dado, com o indicador e a data dados e os demais campos de
     * propósito diferentes dos da autorização-base (para provar que só o indicador e a data mudam).
     */
    private void seedFraudRecord(LocalDateTime authTimestamp, String authFraud, LocalDate reportDate) {
        jdbc.update("INSERT INTO authorization_fraud (card_number, auth_timestamp, auth_type, card_expiry_date,"
                + " merchant_id, merchant_name, merchant_zip, transaction_id, transaction_amount, approved_amount,"
                + " auth_response_code, match_status, auth_fraud, fraud_report_date, account_id, customer_id)"
                + " VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                CARD, Timestamp.valueOf(authTimestamp), "9999", "0101", "MERCHANTIGO0001", "LOJA ANTIGA",
                "999999999", "TXANTIGO0000001", new BigDecimal("999.99"), new BigDecimal("999.99"), "05", "Y",
                authFraud, Date.valueOf(reportDate), ACCOUNT_ID, CUSTOMER_ID);
    }

    /** As linhas das tabelas que nenhuma falha, recusa ou navegação pode mudar, coluna a coluna. */
    private record Snapshot(List<Map<String, Object>> details, List<Map<String, Object>> summaries,
            List<Map<String, Object>> frauds) {
    }

    private Snapshot snapshot() {
        return new Snapshot(rows("SELECT * FROM pending_authorization_detail ORDER BY id"),
                rows("SELECT * FROM pending_authorization_summary ORDER BY account_id"), fraudRows());
    }

    private Map<String, Object> detailRow(LocalDate date, String time) {
        List<Map<String, Object>> found = rows("SELECT * FROM pending_authorization_detail WHERE account_id = "
                + ACCOUNT_ID + " AND authorization_date = DATE '" + date + "' AND authorization_time = '" + time + "'");
        assertThat(found).as("o Detalhe de %s %s", date, time).hasSize(1);
        return found.get(0);
    }

    private List<Map<String, Object>> fraudRows() {
        return rows("SELECT * FROM authorization_fraud ORDER BY card_number, auth_timestamp");
    }

    private Map<String, Object> singleFraudRow() {
        List<Map<String, Object>> found = fraudRows();
        assertThat(found).as("um único Registro de fraude").hasSize(1);
        return found.get(0);
    }

    private List<Map<String, Object>> errorRows() {
        return rows("SELECT * FROM error_log ORDER BY id");
    }

    private int count(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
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

    /** A mesma linha do Registro de fraude com outro indicador e outra data de relato. */
    private static Map<String, Object> withFraud(Map<String, Object> row, String authFraud, LocalDate reportDate) {
        Map<String, Object> copy = new LinkedHashMap<>(row);
        copy.put("auth_fraud", authFraud);
        copy.put("fraud_report_date", reportDate);
        return copy;
    }

    private static String text(Map<String, Object> row, String column) {
        Object value = row.get(column);
        return value == null ? null : value.toString();
    }
}
