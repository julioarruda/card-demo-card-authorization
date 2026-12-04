// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;

import com.example.demo.authorization.support.FakeAuthorizationFraudStore;
import com.example.demo.authorization.support.MutableClock;
import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.enums.FraudRejectionRule;
import com.example.demo.repository.JpaAuthorizationFraudStore;
import com.example.demo.service.AuthorizationFraudService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 004-registro-de-autorizacao-com-indicadores-de-fraude (AC-1 a AC-34): o Registro de
 * fraude de cada evento de autorização, normalizado, validado e atualizado em evento repetido.
 *
 * <p>Cada teste entrega o corpo JSON de EVT-1 ({@code FraudAuthorizationEvent}) a
 * {@link AuthorizationFraudService#register(String)} e observa só as tabelas {@code authorization_fraud} (ENT-1) e
 * {@code error_log} (ENT-2), por JDBC, limpas antes de cada teste. O relógio é o {@link MutableClock} (data de
 * relato) e a gravação passa pelo {@link FakeAuthorizationFraudStore}, que delega ao adaptador JPA real e só falha
 * ou simula a corrida de inserção quando o teste manda.
 *
 * <p>O evento base é o de AC-1 (cartão 9999000011112222, timestamp 2026-03-15 14:30:05.123456, valor da transação e
 * valor aprovado 150,00, conta 12345678901, cliente 123456789, ID da transação "TX0000000000001"); cada caso varia só
 * o campo testado, com timestamps distintos (em microssegundos a partir do base) quando o mesmo teste grava vários
 * registros. Toda rejeição verifica: nenhuma linha criada ou alterada em {@code authorization_fraud}, exatamente uma
 * linha em {@code error_log}, aviso A006 {@code WARNING}/{@code APP}, a mensagem da regra violada
 * ({@link FraudRejectionRule}) e a chave do evento {@code <cartão>|<timestamp>} como recebidos.
 *
 * <p>Contrato usado com as classes de produção: {@code AuthorizationFraudService.register(String)}; a porta
 * {@code AuthorizationFraudStore} e {@code FraudRecordWriteException}; o erro crítico de falha de gravação é D001
 * ({@code CRITICAL}/{@code DB}) com a mensagem "FRAUD RECORD INSERT FAILED" ou "FRAUD RECORD UPDATE FAILED", o
 * SQLState em {@code error_code_1} e o código do banco em {@code error_code_2}. Só números de cartão fictícios
 * (prefixo 9999).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        AuthorizationFraudRecordAcceptanceTest.FraudSupportConfiguration.class})
class AuthorizationFraudRecordAcceptanceTest {

    /** Relógio fixável e porta de gravação substituível, ambos {@code @Primary}. */
    @TestConfiguration(proxyBeanMethods = false)
    static class FraudSupportConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }

        @Bean
        @Primary
        FakeAuthorizationFraudStore fakeAuthorizationFraudStore(JpaAuthorizationFraudStore jpaStore) {
            return new FakeAuthorizationFraudStore(jpaStore);
        }
    }

    private static final String CARD = "9999000011112222";
    private static final String BASE_TIMESTAMP = "2026-03-15 14:30:05.123456";
    private static final String BASE_KEY = CARD + "|" + BASE_TIMESTAMP;
    private static final LocalDate DAY_1 = LocalDate.of(2026, 3, 15);
    private static final LocalDate DAY_2 = LocalDate.of(2026, 3, 20);
    private static final LocalDate DAY_3 = LocalDate.of(2026, 3, 22);

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    AuthorizationFraudService service;

    @Autowired
    MutableClock clock;

    @Autowired
    FakeAuthorizationFraudStore fraudStore;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        jdbc.update("DELETE FROM authorization_fraud");
        jdbc.update("DELETE FROM error_log");
        fraudStore.reset();
        clock.reset();
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp
     * 2026-03-15 14:30:05.123456, quando chega um evento válido com esse cartão, esse timestamp, valor da transação
     * 150,00, valor aprovado 150,00, conta 12345678901, cliente 123456789 e ID da transação "TX0000000000001", então
     * é criado um único Registro de fraude identificado por esse cartão e esse timestamp, com os campos normalizados
     * pelas regras desta spec, e nenhum erro é registrado no Registro de erro.
     */
    @Test
    @DisplayName("AC-1 evento válido cria um único Registro de fraude normalizado, sem erro")
    void test_ac1_evento_valido_cria_um_registro_de_fraude_normalizado_sem_erro() {
        // Dado: nenhum registro para a chave (tabelas limpas) e a data corrente do sistema em 2026-03-15
        clock.setDate(DAY_1);

        // Quando
        service.register(base().json());

        // Então: um único registro, com as 24 colunas normalizadas, e nenhum erro
        assertThat(fraudRows()).containsExactly(expectedBaseRow());
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-2 (US-1) Dado o Registro de fraude de AC-1, quando chega um evento válido para o mesmo cartão com o timestamp
     * 2026-03-15 14:30:05.123457, um microssegundo depois, então é criado um segundo Registro de fraude para esse
     * novo timestamp, e o registro de AC-1 permanece sem nenhuma mudança.
     */
    @Test
    @DisplayName("AC-2 timestamp um microssegundo depois cria um segundo registro")
    void test_ac2_timestamp_um_microssegundo_depois_cria_segundo_registro() {
        // Dado
        service.register(base().json());
        FraudRow first = rowAt(0);

        // Quando
        service.register(base().timestamp(1).json());

        // Então
        assertThat(fraudRows()).hasSize(2);
        assertThat(rowAt(0)).isEqualTo(first);
        assertThat(rowAt(1).authTimestamp()).isEqualTo(LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_457_000));
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-3 (US-1) Dado um evento válido cujo timestamp chega como texto ISO 8601 com milissegundos,
     * "2026-03-15T14:30:05.123Z", quando o evento é registrado, então o timestamp do registro é
     * 2026-03-15 14:30:05.123000, com ano de 4 dígitos e a fração de segundo completada com zeros à direita até 6
     * dígitos.
     */
    @Test
    @DisplayName("AC-3 ISO com milissegundos completa a fração com zeros")
    void test_ac3_iso_com_milissegundos_completa_a_fracao_com_zeros() {
        // Quando
        service.register(base().text("auth_timestamp", "2026-03-15T14:30:05.123Z").json());

        // Então
        assertThat(singleRow().authTimestamp()).isEqualTo(LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_000_000));
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-4 (US-1) Dado um evento válido cujo timestamp chega como "2026-03-15T14:30:05.9999999Z", com 7 dígitos de
     * fração de segundo, quando o evento é registrado, então o timestamp do registro é 2026-03-15 14:30:05.999999: os
     * dígitos além do sexto são descartados, sem arredondar para o segundo seguinte.
     */
    @Test
    @DisplayName("AC-4 fração com sete dígitos descarta além do sexto, sem arredondar")
    void test_ac4_fracao_com_sete_digitos_descarta_alem_do_sexto_sem_arredondar() {
        // Quando
        service.register(base().text("auth_timestamp", "2026-03-15T14:30:05.9999999Z").json());

        // Então
        assertThat(singleRow().authTimestamp()).isEqualTo(LocalDateTime.of(2026, 3, 15, 14, 30, 5, 999_999_000));
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-5 (US-1) Dado um evento válido cujo timestamp chega sem fração de segundo, "2026-03-15T14:30:05Z", quando o
     * evento é registrado, então o timestamp do registro é 2026-03-15 14:30:05.000000.
     */
    @Test
    @DisplayName("AC-5 ISO sem fração registra microssegundos zero")
    void test_ac5_iso_sem_fracao_registra_microssegundos_zero() {
        // Quando
        service.register(base().text("auth_timestamp", "2026-03-15T14:30:05Z").json());

        // Então
        assertThat(singleRow().authTimestamp()).isEqualTo(LocalDateTime.of(2026, 3, 15, 14, 30, 5, 0));
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-6 (US-1) Dado um evento válido cujo timestamp chega como Unix timestamp em microssegundos,
     * 1773585005123456, quando o evento é registrado, então o timestamp do registro é 2026-03-15 14:30:05.123456 em
     * UTC, sem conversão para horário local.
     */
    @Test
    @DisplayName("AC-6 Unix em microssegundos registrado em UTC")
    void test_ac6_unix_em_microssegundos_registrado_em_utc() {
        // Quando
        service.register(base().raw("auth_timestamp", "1773585005123456").json());

        // Então
        assertThat(singleRow().authTimestamp()).isEqualTo(LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_456_000));
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-7 (US-1) Dado um evento válido para uma chave cartão e timestamp sem registro, quando a gravação do Registro
     * de fraude falha por motivo técnico, então nenhum Registro de fraude é criado ou alterado, e é registrado no
     * Registro de erro um único erro crítico, com um código de localização próprio da falha de gravação, diferente
     * do código usado na rejeição, e com o número do cartão e o timestamp como recebidos na chave do evento.
     */
    @Test
    @DisplayName("AC-7 falha técnica na inserção: nada criado e um erro crítico próprio")
    void test_ac7_falha_tecnica_na_insercao_nada_criado_e_um_erro_critico_proprio() {
        // Dado
        fraudStore.failNextInsert();

        // Quando
        service.register(base().json());

        // Então
        assertThat(fraudRows()).isEmpty();
        assertSingleCriticalWriteError("FRAUD RECORD INSERT FAILED", BASE_KEY);
    }

    /**
     * AC-7 (US-1), na atualização: dado o registro de AC-1 e um evento válido repetido para a mesma chave, quando a
     * gravação falha por motivo técnico, então o registro existente não é alterado e é registrado um único erro
     * crítico, com código de localização próprio da falha de gravação, diferente do da rejeição, e a chave do evento
     * com o cartão e o timestamp como recebidos.
     */
    @Test
    @DisplayName("AC-7 falha técnica na atualização: nada alterado e um erro crítico próprio")
    void test_ac7_falha_tecnica_na_atualizacao_nada_alterado_e_um_erro_critico_proprio() {
        // Dado: o registro de AC-1 existe, com indicador de fraude "N"
        service.register(base().json());
        FraudRow existing = singleRow();
        assertThat(errorRows()).isEmpty();
        fraudStore.failNextUpdate();
        clock.setDate(DAY_2);

        // Quando
        service.register(base().text("auth_fraud", "F").json());

        // Então
        assertThat(fraudRows()).containsExactly(existing);
        assertSingleCriticalWriteError("FRAUD RECORD UPDATE FAILED", BASE_KEY);
    }

    // =================================================================== US-2

    /**
     * AC-8 (US-2) Dado um evento válido, quando o tipo de autorização chega nulo, como "AB" ou como "ABCDEF", então o
     * tipo de autorização registrado é, respectivamente, "····" (quatro espaços), "AB··" (completado com espaços à
     * direita) e "ABCD" (truncado em 4 caracteres).
     */
    @Test
    @DisplayName("AC-8 tipo de autorização completado ou truncado em 4")
    void test_ac8_tipo_de_autorizacao_completado_ou_truncado_em_4() {
        // Quando
        service.register(base().timestamp(1).nul("auth_type").json());
        service.register(base().timestamp(2).text("auth_type", "AB").json());
        service.register(base().timestamp(3).text("auth_type", "ABCDEF").json());

        // Então
        assertThat(rowAt(1).authType()).isEqualTo("    ");
        assertThat(rowAt(2).authType()).isEqualTo("AB  ");
        assertThat(rowAt(3).authType()).isEqualTo("ABCD");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-9 (US-2) Dado um evento válido, quando o ID do comerciante chega nulo, como "M123" ou com 20 caracteres
     * "M12345678901234567XY", então o ID do comerciante registrado tem sempre 15 caracteres: quinze espaços, "M123"
     * seguido de 11 espaços, e "M12345678901234" (os 15 primeiros).
     */
    @Test
    @DisplayName("AC-9 ID do comerciante sempre com 15 caracteres")
    void test_ac9_id_do_comerciante_sempre_com_15_caracteres() {
        // Quando
        service.register(base().timestamp(1).nul("merchant_id").json());
        service.register(base().timestamp(2).text("merchant_id", "M123").json());
        service.register(base().timestamp(3).text("merchant_id", "M12345678901234567XY").json());

        // Então
        assertThat(rowAt(1).merchantId()).isEqualTo(" ".repeat(15));
        assertThat(rowAt(2).merchantId()).isEqualTo("M123" + " ".repeat(11));
        assertThat(rowAt(3).merchantId()).isEqualTo("M12345678901234");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-10 (US-2) Dado um evento válido, quando o ID da transação chega como "T1" ou com 18 caracteres
     * "TX0000000000000001", então o ID da transação registrado tem 15 caracteres: "T1" seguido de 13 espaços, e
     * "TX0000000000000" (os 15 primeiros).
     */
    @Test
    @DisplayName("AC-10 ID da transação completado ou truncado em 15")
    void test_ac10_id_da_transacao_completado_ou_truncado_em_15() {
        // Quando
        service.register(base().timestamp(1).text("transaction_id", "T1").json());
        service.register(base().timestamp(2).text("transaction_id", "TX0000000000000001").json());

        // Então
        assertThat(rowAt(1).transactionId()).isEqualTo("T1" + " ".repeat(13));
        assertThat(rowAt(2).transactionId()).isEqualTo("TX0000000000000");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-11 (US-2) Dado um evento válido, quando o CEP do comerciante chega nulo, como "12345", como "123456789012"
     * ou como "ABCDE-XYZ", então o CEP registrado é, respectivamente, "·········" (nove espaços), "12345····"
     * (completado com espaços até 9 caracteres), "123456789" (os 9 primeiros) e "ABCDE-XYZ", sem validação do
     * formato do CEP.
     */
    @Test
    @DisplayName("AC-11 CEP completado ou truncado em 9, sem validar o formato")
    void test_ac11_cep_completado_ou_truncado_em_9_sem_validar_formato() {
        // Quando
        service.register(base().timestamp(1).nul("merchant_zip").json());
        service.register(base().timestamp(2).text("merchant_zip", "12345").json());
        service.register(base().timestamp(3).text("merchant_zip", "123456789012").json());
        service.register(base().timestamp(4).text("merchant_zip", "ABCDE-XYZ").json());

        // Então
        assertThat(rowAt(1).merchantZip()).isEqualTo(" ".repeat(9));
        assertThat(rowAt(2).merchantZip()).isEqualTo("12345" + " ".repeat(4));
        assertThat(rowAt(3).merchantZip()).isEqualTo("123456789");
        assertThat(rowAt(4).merchantZip()).isEqualTo("ABCDE-XYZ");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-12 (US-2) Dado um evento válido, quando o nome do comerciante chega com 30 caracteres,
     * "LOJA DE CONVENIENCIA CENTRO 01", ou como "··LOJA·A··" (com espaços à esquerda, no meio e à direita), então o
     * nome registrado é, respectivamente, "LOJA DE CONVENIENCIA C" (os 22 primeiros) e "··LOJA·A··", com os espaços
     * preservados como recebidos e sem completar até 22 caracteres.
     */
    @Test
    @DisplayName("AC-12 nome do comerciante truncado em 22, preservando os espaços")
    void test_ac12_nome_do_comerciante_truncado_em_22_preservando_espacos() {
        // Quando
        service.register(base().timestamp(1).text("merchant_name", "LOJA DE CONVENIENCIA CENTRO 01").json());
        service.register(base().timestamp(2).text("merchant_name", "  LOJA A  ").json());

        // Então
        assertThat(rowAt(1).merchantName()).isEqualTo("LOJA DE CONVENIENCIA C");
        assertThat(rowAt(2).merchantName()).isEqualTo("  LOJA A  ");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-13 (US-2) Dado um evento válido com validade do cartão "13AB", código do país adquirente "XYZ", estado do
     * comerciante "ZZ", modo de entrada do cartão 9 (dentro da faixa de -32768 a 32767, mas fora da tabela de 7
     * valores) e código de resposta da autorização "05", quando o evento é registrado, então esses cinco campos são
     * registrados exatamente como recebidos, sem validação de mês ou ano da validade, sem verificação contra a lista
     * ISO de países, sem correlação entre país e estado e sem verificação do modo de entrada contra a tabela de 7
     * valores.
     */
    @Test
    @DisplayName("AC-13 validade, país, estado, modo de entrada e código de resposta como recebidos")
    void test_ac13_validade_pais_estado_modo_e_codigo_de_resposta_como_recebidos() {
        // Quando
        service.register(base().text("card_expiry_date", "13AB").text("acquirer_country_code", "XYZ")
                .text("merchant_state", "ZZ").raw("pos_entry_mode", "9").text("auth_response_code", "05").json());

        // Então
        FraudRow row = singleRow();
        assertThat(row.cardExpiryDate()).isEqualTo("13AB");
        assertThat(row.acquirerCountryCode()).isEqualTo("XYZ");
        assertThat(row.merchantState()).isEqualTo("ZZ");
        assertThat(row.posEntryMode()).isEqualTo(9);
        assertThat(row.authResponseCode()).isEqualTo("05");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-14 (US-2) Dado um evento válido, quando o valor da transação chega como 123,456 e o valor aprovado como
     * 10,005, então são registrados valor da transação 123,46 e valor aprovado 10,01 (arredondamento half-up para o
     * centavo, em decimal exato); e quando o valor aprovado chega como 10,004, é registrado 10,00.
     */
    @Test
    @DisplayName("AC-14 valores arredondados half-up para o centavo")
    void test_ac14_valores_arredondados_half_up_para_o_centavo() {
        // Quando
        service.register(base().timestamp(1).raw("transaction_amount", "123.456").raw("approved_amount", "10.005")
                .json());
        service.register(base().timestamp(2).raw("transaction_amount", "123.456").raw("approved_amount", "10.004")
                .json());

        // Então
        assertThat(rowAt(1).transactionAmount()).isEqualByComparingTo("123.46");
        assertThat(rowAt(1).approvedAmount()).isEqualByComparingTo("10.01");
        assertThat(rowAt(2).transactionAmount()).isEqualByComparingTo("123.46");
        assertThat(rowAt(2).approvedAmount()).isEqualByComparingTo("10.00");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-15 (US-2) Dado um evento válido, quando a conta chega como o texto "00123", como o texto "AC 000123", como o
     * texto "123.45" ou como o número 98765,99, então a conta registrada é, respectivamente, o número 123, o número
     * 123, o número 123 e o número 98765: o ponto decimal e o sinal do texto são interpretados antes de remover os
     * demais caracteres não numéricos, a parte decimal é descartada em direção a zero e os zeros à esquerda não são
     * preservados; e quando o cliente chega como o texto "CL 000042" ou como o texto "42.7", o cliente registrado é o
     * número 42 nos dois casos, pela mesma limpeza da conta.
     */
    @Test
    @DisplayName("AC-15 conta e cliente limpos para inteiro")
    void test_ac15_conta_e_cliente_limpos_para_inteiro() {
        // Quando
        service.register(base().timestamp(1).text("account_id", "00123").json());
        service.register(base().timestamp(2).text("account_id", "AC 000123").json());
        service.register(base().timestamp(3).text("account_id", "123.45").json());
        service.register(base().timestamp(4).raw("account_id", "98765.99").json());
        service.register(base().timestamp(5).text("customer_id", "CL 000042").json());
        service.register(base().timestamp(6).text("customer_id", "42.7").json());

        // Então
        assertThat(rowAt(1).accountId()).isEqualTo(123L);
        assertThat(rowAt(2).accountId()).isEqualTo(123L);
        assertThat(rowAt(3).accountId()).isEqualTo(123L);
        assertThat(rowAt(4).accountId()).isEqualTo(98765L);
        assertThat(rowAt(5).customerId()).isEqualTo(42L);
        assertThat(rowAt(6).customerId()).isEqualTo(42L);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-16 (US-2) Dado um evento válido, quando o indicador de fraude chega como "Y", "y", "Flagged", "FRAUD",
     * "true", "TRUE", "1", "yes" ou "F", então o indicador de fraude registrado é "Y"; e quando chega como "R", "N",
     * "no", "X", vazio, só com espaço ou ausente, é registrado "N".
     */
    @Test
    @DisplayName("AC-16 indicador de fraude normalizado para Y ou N")
    void test_ac16_indicador_de_fraude_normalizado_para_y_ou_n() {
        // Dado
        List<String> yes = List.of("Y", "y", "Flagged", "FRAUD", "true", "TRUE", "1", "yes", "F");
        List<String> no = new ArrayList<>(List.of("R", "N", "no", "X", "", " "));
        no.add(null); // ausente

        // Quando
        int n = 0;
        Map<Integer, String> received = new LinkedHashMap<>();
        for (String value : yes) {
            n++;
            received.put(n, value);
            service.register(base().timestamp(n).text("auth_fraud", value).json());
        }
        for (String value : no) {
            n++;
            received.put(n, value);
            Event event = base().timestamp(n);
            service.register((value == null ? event.absent("auth_fraud") : event.text("auth_fraud", value)).json());
        }

        // Então
        for (int i = 1; i <= yes.size(); i++) {
            assertThat(rowAt(i).authFraud()).as("indicador de fraude \"%s\"", received.get(i)).isEqualTo("Y");
        }
        for (int i = yes.size() + 1; i <= n; i++) {
            assertThat(rowAt(i).authFraud()).as("indicador de fraude \"%s\"", received.get(i)).isEqualTo("N");
        }
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-17 (US-2) Dado um evento válido, quando o status de correspondência chega como "Y", "y", "Match", "MATCH",
     * "TRUE", "true", "1" ou "yes", então o status de correspondência registrado é "Y"; e quando chega como "N", "P",
     * "D", "E", "M", "no", vazio, só com espaço ou ausente, é registrado "N".
     */
    @Test
    @DisplayName("AC-17 status de correspondência normalizado para Y ou N")
    void test_ac17_status_de_correspondencia_normalizado_para_y_ou_n() {
        // Dado
        List<String> yes = List.of("Y", "y", "Match", "MATCH", "TRUE", "true", "1", "yes");
        List<String> no = new ArrayList<>(List.of("N", "P", "D", "E", "M", "no", "", " "));
        no.add(null); // ausente

        // Quando
        int n = 0;
        Map<Integer, String> received = new LinkedHashMap<>();
        for (String value : yes) {
            n++;
            received.put(n, value);
            service.register(base().timestamp(n).text("match_status", value).json());
        }
        for (String value : no) {
            n++;
            received.put(n, value);
            Event event = base().timestamp(n);
            service.register((value == null ? event.absent("match_status") : event.text("match_status", value)).json());
        }

        // Então
        for (int i = 1; i <= yes.size(); i++) {
            assertThat(rowAt(i).matchStatus()).as("status de correspondência \"%s\"", received.get(i)).isEqualTo("Y");
        }
        for (int i = yes.size() + 1; i <= n; i++) {
            assertThat(rowAt(i).matchStatus()).as("status de correspondência \"%s\"", received.get(i)).isEqualTo("N");
        }
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-18 (US-2) Dado que a data corrente do sistema é 2026-03-15, quando chega um evento válido sem data de
     * relato, com a data de relato "20250101" ou com a data de relato inválida "20241345", então o Registro de fraude
     * é criado com a data de relato 2026-03-15 nos três casos: a data de relato informada no evento não é usada.
     */
    @Test
    @DisplayName("AC-18 data de relato é sempre a data do sistema")
    void test_ac18_data_de_relato_e_sempre_a_data_do_sistema() {
        // Dado
        clock.setDate(DAY_1);

        // Quando
        service.register(base().timestamp(1).json());
        service.register(base().timestamp(2).text("fraud_report_date", "20250101").json());
        service.register(base().timestamp(3).text("fraud_report_date", "20241345").json());

        // Então
        assertThat(rowAt(1).fraudReportDate()).isEqualTo(DAY_1);
        assertThat(rowAt(2).fraudReportDate()).isEqualTo(DAY_1);
        assertThat(rowAt(3).fraudReportDate()).isEqualTo(DAY_1);
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-3

    /**
     * AC-19 (US-3) Dado um evento com o timestamp 2026-03-15 14:30:05.123456 e os demais campos válidos, quando o
     * número do cartão chega ausente ou nulo, então o evento é rejeitado, nenhum Registro de fraude é criado ou
     * alterado, nenhuma outra validação ou normalização é feita e é registrado um único aviso no Registro de erro,
     * com uma mensagem que nomeia a regra violada e o timestamp como recebido na chave do evento.
     */
    @Test
    @DisplayName("AC-19 cartão ausente ou nulo rejeita com um aviso, sem outras validações")
    void test_ac19_cartao_ausente_ou_nulo_rejeita_com_um_aviso_sem_outras_validacoes() {
        // Dado: o valor aprovado também excede o da transação, mas só a regra do cartão é registrada
        String key = "|" + BASE_TIMESTAMP;

        // Quando / Então
        assertRejected(base().absent("card_number").raw("approved_amount", "200.00"),
                FraudRejectionRule.CARD_NUMBER_MISSING, key);
        assertRejected(base().nul("card_number").raw("approved_amount", "200.00"),
                FraudRejectionRule.CARD_NUMBER_MISSING, key);
    }

    /**
     * AC-20 (US-3) Dado um evento com o cartão 9999000011112222 e os demais campos válidos, quando o timestamp chega
     * ausente ou nulo, então o evento é rejeitado, o sistema não usa a hora do próprio relógio no lugar dele, nenhum
     * Registro de fraude é criado ou alterado e é registrado um único aviso no Registro de erro, com uma mensagem que
     * nomeia a regra violada e o número do cartão como recebido na chave do evento.
     */
    @Test
    @DisplayName("AC-20 timestamp ausente ou nulo rejeita, sem usar o relógio")
    void test_ac20_timestamp_ausente_ou_nulo_rejeita_sem_usar_o_relogio() {
        // Dado: o relógio do sistema está fixado, e sua data não pode substituir o timestamp
        clock.setDate(DAY_1);
        String key = CARD + "|";

        // Quando / Então
        assertRejected(base().absent("auth_timestamp"), FraudRejectionRule.AUTH_TIMESTAMP_MISSING, key);
        assertRejected(base().nul("auth_timestamp"), FraudRejectionRule.AUTH_TIMESTAMP_MISSING, key);
        assertThat(fraudRows()).isEmpty();
    }

    /**
     * AC-21 (US-3) Dado um evento com o cartão 9999000011112222 e os demais campos válidos, quando o timestamp chega
     * com data ou hora inexistente, em cada um destes casos: mês 13 (2026-13-01 10:00:00), dia 32
     * (2026-01-32 10:00:00), hora 25 (2026-01-15 25:00:00), minuto 60 (2026-01-15 10:60:00), segundo 60
     * (2026-01-15 10:00:60) ou 29 de fevereiro de ano não bissexto (2026-02-29 10:00:00), ou quando chega em
     * ISO 8601 com deslocamento diferente de UTC, "2026-03-15T11:30:05.123456-03:00", então o evento é rejeitado, o
     * timestamp não é convertido para UTC nem registrado com o deslocamento ignorado, nenhum Registro de fraude é
     * criado ou alterado e é registrado um único aviso no Registro de erro, com uma mensagem que nomeia a regra
     * violada.
     */
    @Test
    @DisplayName("AC-21 timestamp inexistente ou com deslocamento rejeita")
    void test_ac21_timestamp_inexistente_ou_com_deslocamento_rejeita() {
        // Quando / Então: data ou hora inexistente
        for (String timestamp : List.of("2026-13-01 10:00:00", "2026-01-32 10:00:00", "2026-01-15 25:00:00",
                "2026-01-15 10:60:00", "2026-01-15 10:00:60", "2026-02-29 10:00:00")) {
            assertRejected(base().text("auth_timestamp", timestamp), FraudRejectionRule.AUTH_TIMESTAMP_INVALID,
                    CARD + "|" + timestamp);
        }

        // Quando / Então: deslocamento diferente de UTC
        String offset = "2026-03-15T11:30:05.123456-03:00";
        assertRejected(base().text("auth_timestamp", offset), FraudRejectionRule.AUTH_TIMESTAMP_NOT_UTC,
                CARD + "|" + offset);
        assertThat(fraudRows()).isEmpty();
    }

    /**
     * AC-22 (US-3) Dado um evento com valor da transação 150,00 e os demais campos válidos, quando o valor aprovado
     * chega como 150,01 ou como 150,005 (150,01 depois do arredondamento), então o evento é rejeitado, nenhum
     * Registro de fraude é criado ou alterado e é registrado um único aviso no Registro de erro, com uma mensagem que
     * nomeia a regra violada; e com o valor aprovado igual a 150,00 (AC-1) ou 150,004 (150,00 depois do
     * arredondamento) o evento é registrado, porque a comparação usa os valores já arredondados, que são os
     * registrados.
     */
    @Test
    @DisplayName("AC-22 aprovado arredondado acima da transação rejeita")
    void test_ac22_aprovado_arredondado_acima_da_transacao_rejeita() {
        // Quando / Então: rejeitados
        assertRejected(base().raw("approved_amount", "150.01"), FraudRejectionRule.APPROVED_AMOUNT_EXCEEDS, BASE_KEY);
        assertRejected(base().raw("approved_amount", "150.005"), FraudRejectionRule.APPROVED_AMOUNT_EXCEEDS,
                BASE_KEY);

        // Quando / Então: aceitos
        service.register(base().timestamp(1).raw("approved_amount", "150.00").json());
        service.register(base().timestamp(2).raw("approved_amount", "150.004").json());
        assertThat(rowAt(1).approvedAmount()).isEqualByComparingTo("150.00");
        assertThat(rowAt(2).approvedAmount()).isEqualByComparingTo("150.00");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-23 (US-3) Dado um evento com os demais campos válidos, quando a conta chega como 100000000000 (12 dígitos,
     * acima de 99999999999), como o número -1, como o texto "-123", ausente, nula ou como o texto "ABC", sem nenhum
     * dígito, então o evento é rejeitado, nenhum Registro de fraude é criado ou alterado e é registrado um único
     * aviso no Registro de erro, com uma mensagem que nomeia a regra violada; e a conta 99999999999 é aceita.
     */
    @Test
    @DisplayName("AC-23 conta inválida rejeita e 99999999999 é aceita")
    void test_ac23_conta_invalida_rejeita_e_99999999999_aceita() {
        // Quando / Então: rejeitadas
        assertRejected(base().raw("account_id", "100000000000"), FraudRejectionRule.ACCOUNT_ID_TOO_LARGE, BASE_KEY);
        assertRejected(base().raw("account_id", "-1"), FraudRejectionRule.ACCOUNT_ID_NEGATIVE, BASE_KEY);
        assertRejected(base().text("account_id", "-123"), FraudRejectionRule.ACCOUNT_ID_NEGATIVE, BASE_KEY);
        assertRejected(base().absent("account_id"), FraudRejectionRule.ACCOUNT_ID_MISSING, BASE_KEY);
        assertRejected(base().nul("account_id"), FraudRejectionRule.ACCOUNT_ID_MISSING, BASE_KEY);
        assertRejected(base().text("account_id", "ABC"), FraudRejectionRule.ACCOUNT_ID_MISSING, BASE_KEY);

        // Quando / Então: aceita
        service.register(base().raw("account_id", "99999999999").json());
        assertThat(singleRow().accountId()).isEqualTo(99_999_999_999L);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-24 (US-3) Dado um evento com os demais campos válidos, quando o cliente chega como 1000000000 (10 dígitos,
     * acima de 999999999), como o número -1, como o texto "-7", ausente, nulo ou como o texto "XYZ", sem nenhum
     * dígito, então o evento é rejeitado, nenhum Registro de fraude é criado ou alterado e é registrado um único
     * aviso no Registro de erro, com uma mensagem que nomeia a regra violada; e o cliente 999999999 é aceito.
     */
    @Test
    @DisplayName("AC-24 cliente inválido rejeita e 999999999 é aceito")
    void test_ac24_cliente_invalido_rejeita_e_999999999_aceito() {
        // Quando / Então: rejeitados
        assertRejected(base().raw("customer_id", "1000000000"), FraudRejectionRule.CUSTOMER_ID_TOO_LARGE, BASE_KEY);
        assertRejected(base().raw("customer_id", "-1"), FraudRejectionRule.CUSTOMER_ID_NEGATIVE, BASE_KEY);
        assertRejected(base().text("customer_id", "-7"), FraudRejectionRule.CUSTOMER_ID_NEGATIVE, BASE_KEY);
        assertRejected(base().absent("customer_id"), FraudRejectionRule.CUSTOMER_ID_MISSING, BASE_KEY);
        assertRejected(base().nul("customer_id"), FraudRejectionRule.CUSTOMER_ID_MISSING, BASE_KEY);
        assertRejected(base().text("customer_id", "XYZ"), FraudRejectionRule.CUSTOMER_ID_MISSING, BASE_KEY);

        // Quando / Então: aceito
        service.register(base().raw("customer_id", "999999999").json());
        assertThat(singleRow().customerId()).isEqualTo(999_999_999L);
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-25 (US-3) Dado um evento com os demais campos válidos, quando o valor da transação chega negativo (-10,00)
     * ou não numérico ("ABC"), ou o valor aprovado chega negativo (-0,01), ausente ou nulo, então o evento é
     * rejeitado, nenhum Registro de fraude é criado ou alterado e é registrado um único aviso no Registro de erro,
     * com uma mensagem que nomeia a regra violada.
     */
    @Test
    @DisplayName("AC-25 valores negativos, não numéricos ou aprovado ausente rejeitam")
    void test_ac25_valores_negativos_nao_numericos_ou_aprovado_ausente_rejeitam() {
        assertRejected(base().raw("transaction_amount", "-10.00"), FraudRejectionRule.TRANSACTION_AMOUNT_INVALID,
                BASE_KEY);
        assertRejected(base().text("transaction_amount", "ABC"), FraudRejectionRule.TRANSACTION_AMOUNT_INVALID,
                BASE_KEY);
        assertRejected(base().raw("approved_amount", "-0.01"), FraudRejectionRule.APPROVED_AMOUNT_INVALID, BASE_KEY);
        assertRejected(base().absent("approved_amount"), FraudRejectionRule.APPROVED_AMOUNT_INVALID, BASE_KEY);
        assertRejected(base().nul("approved_amount"), FraudRejectionRule.APPROVED_AMOUNT_INVALID, BASE_KEY);
    }

    /**
     * AC-26 (US-3) Dado um evento com os demais campos válidos, quando o valor da transação chega como 0,00, então o
     * evento é rejeitado, nenhum Registro de fraude é criado ou alterado e é registrado um único aviso no Registro de
     * erro, com uma mensagem que nomeia a regra violada; e quando o valor da transação é 150,00 e o valor aprovado
     * chega como 0,00 (autorização recusada), o evento é registrado com valor aprovado 0,00.
     */
    @Test
    @DisplayName("AC-26 transação zero rejeita e aprovado zero é aceito")
    void test_ac26_transacao_zero_rejeita_e_aprovado_zero_aceito() {
        // Quando / Então: rejeitado
        assertRejected(base().raw("transaction_amount", "0.00").raw("approved_amount", "0.00"),
                FraudRejectionRule.TRANSACTION_AMOUNT_ZERO, BASE_KEY);

        // Quando / Então: aceito
        service.register(base().raw("transaction_amount", "150.00").raw("approved_amount", "0.00").json());
        FraudRow row = singleRow();
        assertThat(row.transactionAmount()).isEqualByComparingTo("150.00");
        assertThat(row.approvedAmount()).isEqualByComparingTo("0.00");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-27 (US-3) Dado um evento com os demais campos válidos, quando o ID da transação chega ausente, nulo ou
     * vazio, então o evento é rejeitado, nenhum Registro de fraude é criado ou alterado e é registrado um único aviso
     * no Registro de erro, com uma mensagem que nomeia a regra violada.
     */
    @Test
    @DisplayName("AC-27 ID da transação ausente, nulo ou vazio rejeita")
    void test_ac27_id_da_transacao_ausente_nulo_ou_vazio_rejeita() {
        assertRejected(base().absent("transaction_id"), FraudRejectionRule.TRANSACTION_ID_MISSING, BASE_KEY);
        assertRejected(base().nul("transaction_id"), FraudRejectionRule.TRANSACTION_ID_MISSING, BASE_KEY);
        assertRejected(base().text("transaction_id", ""), FraudRejectionRule.TRANSACTION_ID_MISSING, BASE_KEY);
    }

    /**
     * AC-28 (US-3) Dado o Registro de fraude de AC-1, com indicador de fraude "N", quando chega para o mesmo cartão e
     * o mesmo timestamp um evento com indicador de fraude "F" e valor aprovado 900,00 maior que o valor da transação
     * 150,00, então o evento é rejeitado, o registro existente permanece sem nenhuma mudança (indicador de fraude "N"
     * e a mesma data de relato) e é registrado um único aviso no Registro de erro, com uma mensagem que nomeia a regra
     * violada e o número do cartão e o timestamp como recebidos na chave do evento.
     */
    @Test
    @DisplayName("AC-28 evento repetido inválido não altera o registro existente")
    void test_ac28_evento_repetido_invalido_nao_altera_o_registro_existente() {
        // Dado: o registro de AC-1, com indicador de fraude "N", criado em 2026-03-15
        clock.setDate(DAY_1);
        service.register(base().json());
        FraudRow existing = singleRow();
        assertThat(existing.authFraud()).isEqualTo("N");
        clock.setDate(DAY_2);

        // Quando / Então
        assertRejected(base().text("auth_fraud", "F").raw("approved_amount", "900.00"),
                FraudRejectionRule.APPROVED_AMOUNT_EXCEEDS, BASE_KEY);
        assertThat(fraudRows()).containsExactly(existing);
        assertThat(existing.authFraud()).isEqualTo("N");
        assertThat(existing.fraudReportDate()).isEqualTo(DAY_1);
    }

    // =================================================================== US-4

    /**
     * AC-29 (US-4) Dado o Registro de fraude de AC-1, com indicador de fraude "N", data de relato 2026-03-15, valor da
     * transação 150,00 e nome do comerciante "LOJA A", e dado que a data corrente do sistema é 2026-03-20, quando
     * chega um evento válido para o mesmo cartão e o mesmo timestamp com indicador de fraude "F", valor da transação
     * 200,00 e nome do comerciante "LOJA B", então continua existindo um único Registro de fraude para essa chave,
     * com indicador de fraude "Y" e data de relato 2026-03-20, e todos os demais campos mantêm os valores anteriores
     * (valor da transação 150,00 e nome do comerciante "LOJA A").
     */
    @Test
    @DisplayName("AC-29 evento repetido atualiza só o indicador e a data de relato")
    void test_ac29_evento_repetido_atualiza_so_indicador_e_data_de_relato() {
        // Dado
        clock.setDate(DAY_1);
        service.register(base().text("merchant_name", "LOJA A").json());
        FraudRow before = singleRow();
        assertThat(before.authFraud()).isEqualTo("N");
        assertThat(before.fraudReportDate()).isEqualTo(DAY_1);
        assertThat(before.transactionAmount()).isEqualByComparingTo("150.00");
        clock.setDate(DAY_2);

        // Quando
        service.register(base().text("auth_fraud", "F").raw("transaction_amount", "200.00")
                .text("merchant_name", "LOJA B").json());

        // Então: um único registro, só com o indicador e a data de relato novos
        assertThat(fraudRows()).containsExactly(before.withFraud("Y", DAY_2));
        assertThat(singleRow().transactionAmount()).isEqualByComparingTo("150.00");
        assertThat(singleRow().merchantName()).isEqualTo("LOJA A");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-29 (US-4, NFR-4), corrida: dado o Registro de fraude da mesma chave gravado por um evento concorrente logo
     * antes da inserção deste evento, dois eventos válidos para a mesma chave cartão e timestamp, processados ao mesmo
     * tempo, terminam com um único Registro de fraude para a chave, sem duplicidade e sem nova tentativa: o evento
     * que perde a corrida atualiza o indicador de fraude e a data de relato, sem erro.
     */
    @Test
    @DisplayName("AC-29 corrida de inserção na mesma chave termina com um registro")
    void test_ac29_corrida_de_insercao_na_mesma_chave_termina_com_um_registro() {
        // Dado: o evento concorrente já gravou o registro (fraude "N", LOJA A, 2026-03-15) antes da inserção
        clock.setDate(DAY_2);
        fraudStore.insertBeforeNextInsert(competingRecord());

        // Quando
        service.register(base().text("auth_fraud", "F").raw("transaction_amount", "200.00")
                .text("merchant_name", "LOJA B").json());

        // Então: um único registro, com o indicador e a data de relato do evento, e o resto do registro concorrente
        List<FraudRow> rows = fraudRows();
        assertThat(rows).hasSize(1);
        FraudRow row = rows.get(0);
        assertThat(row.cardNumber()).isEqualTo(CARD);
        assertThat(row.authTimestamp()).isEqualTo(at(0));
        assertThat(row.authFraud()).isEqualTo("Y");
        assertThat(row.fraudReportDate()).isEqualTo(DAY_2);
        assertThat(row.merchantName()).isEqualTo("LOJA A");
        assertThat(row.transactionAmount()).isEqualByComparingTo("150.00");
        assertThat(errorRows()).isEmpty();
    }

    /**
     * AC-30 (US-4) Dado o Registro de fraude de AC-29, com indicador de fraude "Y", e dado que a data corrente do
     * sistema é 2026-03-22, quando chega um evento válido para o mesmo cartão e o mesmo timestamp com indicador de
     * fraude "R", então o mesmo registro passa a ter indicador de fraude "N" e data de relato 2026-03-22, sem criar
     * outro registro e sem mudar os demais campos.
     */
    @Test
    @DisplayName("AC-30 evento repetido com R passa o indicador para N")
    void test_ac30_evento_repetido_com_r_passa_o_indicador_para_n() {
        // Dado: o registro de AC-29, com indicador de fraude "Y"
        clock.setDate(DAY_1);
        service.register(base().text("merchant_name", "LOJA A").json());
        clock.setDate(DAY_2);
        service.register(base().text("auth_fraud", "F").raw("transaction_amount", "200.00")
                .text("merchant_name", "LOJA B").json());
        FraudRow before = singleRow();
        assertThat(before.authFraud()).isEqualTo("Y");
        assertThat(before.fraudReportDate()).isEqualTo(DAY_2);
        clock.setDate(DAY_3);

        // Quando
        service.register(base().text("auth_fraud", "R").text("merchant_name", "LOJA C").json());

        // Então
        assertThat(fraudRows()).containsExactly(before.withFraud("N", DAY_3));
        assertThat(errorRows()).isEmpty();
    }

    // ============================================================ US-3 (cont.)

    /**
     * AC-31 (US-3) Dado um evento com o timestamp 2026-03-15 14:30:05.123456 e os demais campos válidos, quando o
     * número do cartão chega com 15 caracteres, "999900001111222", ou com 17 caracteres, "99990000111122223", então o
     * evento é rejeitado, nenhum Registro de fraude é criado ou alterado e é registrado um único aviso no Registro de
     * erro, com uma mensagem que nomeia a regra violada e o número do cartão e o timestamp como recebidos na chave do
     * evento; e o cartão de 16 caracteres 9999000011112222 é aceito (AC-1).
     */
    @Test
    @DisplayName("AC-31 cartão com tamanho diferente de 16 rejeita")
    void test_ac31_cartao_com_tamanho_diferente_de_16_rejeita() {
        // Quando / Então: rejeitados
        assertRejected(base().text("card_number", "999900001111222"), FraudRejectionRule.CARD_NUMBER_LENGTH,
                "999900001111222|" + BASE_TIMESTAMP);
        assertRejected(base().text("card_number", "99990000111122223"), FraudRejectionRule.CARD_NUMBER_LENGTH,
                "99990000111122223|" + BASE_TIMESTAMP);

        // Quando / Então: aceito
        service.register(base().json());
        assertThat(singleRow().cardNumber()).isEqualTo(CARD);
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-2 (cont.)

    /**
     * AC-32 (US-2) Dado um evento válido, quando a validade do cartão chega como "126" ou como "12345" e o código do
     * país adquirente chega como "BR" ou como "BRAZ", então a validade registrada é, respectivamente, "126·"
     * (completada com espaço à direita) e "1234" (truncada em 4 caracteres), e o código do país registrado é "BR·" e
     * "BRA" (truncado em 3 caracteres), sem validação de conteúdo.
     */
    @Test
    @DisplayName("AC-32 validade e país completados ou truncados")
    void test_ac32_validade_e_pais_completados_ou_truncados() {
        // Quando
        service.register(base().timestamp(1).text("card_expiry_date", "126").text("acquirer_country_code", "BR").json());
        service.register(
                base().timestamp(2).text("card_expiry_date", "12345").text("acquirer_country_code", "BRAZ").json());

        // Então
        assertThat(rowAt(1).cardExpiryDate()).isEqualTo("126 ");
        assertThat(rowAt(1).acquirerCountryCode()).isEqualTo("BR ");
        assertThat(rowAt(2).cardExpiryDate()).isEqualTo("1234");
        assertThat(rowAt(2).acquirerCountryCode()).isEqualTo("BRA");
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-3 (cont.)

    /**
     * AC-33 (US-3) Dado um evento com os demais campos válidos, quando o modo de entrada do cartão chega como 32768,
     * como -32769 ou como o texto "AB", então o evento é rejeitado, nenhum Registro de fraude é criado ou alterado e
     * é registrado um único aviso no Registro de erro, com uma mensagem que nomeia a regra violada; e os modos de
     * entrada -32768 e 32767 são aceitos e registrados como recebidos.
     */
    @Test
    @DisplayName("AC-33 modo de entrada fora da faixa ou não numérico rejeita")
    void test_ac33_modo_de_entrada_fora_da_faixa_ou_nao_numerico_rejeita() {
        // Quando / Então: rejeitados
        assertRejected(base().raw("pos_entry_mode", "32768"), FraudRejectionRule.POS_ENTRY_MODE_INVALID, BASE_KEY);
        assertRejected(base().raw("pos_entry_mode", "-32769"), FraudRejectionRule.POS_ENTRY_MODE_INVALID, BASE_KEY);
        assertRejected(base().text("pos_entry_mode", "AB"), FraudRejectionRule.POS_ENTRY_MODE_INVALID, BASE_KEY);

        // Quando / Então: aceitos
        service.register(base().timestamp(1).raw("pos_entry_mode", "-32768").json());
        service.register(base().timestamp(2).raw("pos_entry_mode", "32767").json());
        assertThat(rowAt(1).posEntryMode()).isEqualTo(-32768);
        assertThat(rowAt(2).posEntryMode()).isEqualTo(32767);
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== US-2 (cont.)

    /**
     * AC-34 (US-2) Dado um evento válido com tipo de mensagem "0100", origem da mensagem "POS", código de
     * processamento "000000", MCC "5411" e cidade do comerciante "··SAO PAULO·", quando o evento é registrado, então
     * esses campos são registrados exatamente como recebidos, sem normalização nem validação.
     */
    @Test
    @DisplayName("AC-34 campos sem regra registrados como recebidos")
    void test_ac34_campos_sem_regra_registrados_como_recebidos() {
        // Quando
        service.register(base().text("message_type", "0100").text("message_source", "POS")
                .text("processing_code", "000000").text("merchant_category_code", "5411")
                .text("merchant_city", "  SAO PAULO ").json());

        // Então
        FraudRow row = singleRow();
        assertThat(row.messageType()).isEqualTo("0100");
        assertThat(row.messageSource()).isEqualTo("POS");
        assertThat(row.processingCode()).isEqualTo("000000");
        assertThat(row.merchantCategoryCode()).isEqualTo("5411");
        assertThat(row.merchantCity()).isEqualTo("  SAO PAULO ");
        assertThat(errorRows()).isEmpty();
    }

    // =================================================================== apoio: verificações

    /**
     * Entrega o evento e verifica a rejeição: nenhuma linha criada ou alterada em {@code authorization_fraud},
     * exatamente uma linha em {@code error_log} (aviso A006, {@code WARNING}/{@code APP}) com a mensagem da regra e a
     * chave do evento dadas. Limpa {@code error_log} ao fim, para o teste verificar vários casos em sequência.
     */
    private void assertRejected(Event event, FraudRejectionRule rule, String expectedEventKey) {
        List<FraudRow> before = fraudRows();

        service.register(event.json());

        assertThat(fraudRows()).as("nenhuma linha criada ou alterada em authorization_fraud (%s)", rule)
                .isEqualTo(before);
        List<ErrorRow> errors = errorRows();
        assertThat(errors).as("um único registro em error_log (%s)", rule).hasSize(1);
        ErrorRow error = errors.get(0);
        assertThat(error.locationCode()).isEqualTo("A006");
        assertThat(error.level()).isEqualTo("WARNING");
        assertThat(error.subsystem()).isEqualTo("APP");
        assertThat(error.message()).isEqualTo(rule.getMessage());
        assertThat(error.errorCode1()).isEqualTo(rule.getField());
        assertThat(error.eventKey()).isEqualTo(expectedEventKey);
        jdbc.update("DELETE FROM error_log");
    }

    /** Verifica o único erro crítico de falha de gravação (D001), próprio e diferente do aviso de rejeição. */
    private void assertSingleCriticalWriteError(String expectedMessage, String expectedEventKey) {
        List<ErrorRow> errors = errorRows();
        assertThat(errors).hasSize(1);
        ErrorRow error = errors.get(0);
        assertThat(error.locationCode()).isEqualTo("D001").isNotEqualTo("A006");
        assertThat(error.level()).isEqualTo("CRITICAL");
        assertThat(error.subsystem()).isEqualTo("DB");
        assertThat(error.message()).isEqualTo(expectedMessage);
        assertThat(error.errorCode1()).isEqualTo(FakeAuthorizationFraudStore.SIMULATED_SQL_STATE);
        assertThat(error.errorCode2()).isEqualTo(FakeAuthorizationFraudStore.SIMULATED_DATABASE_CODE);
        assertThat(error.eventKey()).isEqualTo(expectedEventKey);
    }

    // =================================================================== apoio: banco

    private List<FraudRow> fraudRows() {
        return jdbc.query("SELECT * FROM authorization_fraud ORDER BY auth_timestamp", FRAUD_ROW_MAPPER);
    }

    private List<ErrorRow> errorRows() {
        return jdbc.query("SELECT * FROM error_log ORDER BY id", ERROR_ROW_MAPPER);
    }

    private FraudRow singleRow() {
        List<FraudRow> rows = fraudRows();
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }

    /** O registro do timestamp base mais {@code n} microssegundos (o evento de {@link Event#timestamp(int)}). */
    private FraudRow rowAt(int n) {
        List<FraudRow> found = fraudRows().stream().filter(row -> row.authTimestamp().equals(at(n))).toList();
        assertThat(found).as("registro do timestamp base + %d microssegundo(s)", n).hasSize(1);
        return found.get(0);
    }

    private static LocalDateTime at(int n) {
        return LocalDateTime.of(2026, 3, 15, 14, 30, 5).plusNanos((123_456L + n) * 1_000L);
    }

    private static String timestampText(int n) {
        return String.format("2026-03-15 14:30:05.%06d", 123_456 + n);
    }

    /** O registro de AC-1: o evento base, com todos os campos sem valor no evento nulos ou em espaços. */
    private static FraudRow expectedBaseRow() {
        return new FraudRow(CARD, at(0), "    ", null, null, null, null, null, null, null, " ".repeat(15), null,
                null, null, " ".repeat(9), "TX0000000000001", new BigDecimal("150.00"), new BigDecimal("150.00"),
                null, "N", "N", DAY_1, 12_345_678_901L, 123_456_789L);
    }

    /** O registro gravado pelo evento concorrente da corrida de AC-29 (mesma chave do evento base). */
    private static AuthorizationFraud competingRecord() {
        AuthorizationFraud record = new AuthorizationFraud();
        record.setCardNumber(CARD);
        record.setAuthTimestamp(at(0));
        record.setAuthType("    ");
        record.setMerchantId("MERCH0000000001");
        record.setMerchantName("LOJA A");
        record.setMerchantZip("123456789");
        record.setTransactionId("TX0000000000001");
        record.setTransactionAmount(new BigDecimal("150.00"));
        record.setApprovedAmount(new BigDecimal("150.00"));
        record.setMatchStatus("N");
        record.setAuthFraud("N");
        record.setFraudReportDate(DAY_1);
        record.setAccountId(12_345_678_901L);
        record.setCustomerId(123_456_789L);
        return record;
    }

    private static String padRight(String value, int length) {
        if (value == null) {
            return null;
        }
        return value + " ".repeat(Math.max(0, length - value.length()));
    }

    private static final RowMapper<FraudRow> FRAUD_ROW_MAPPER = (rs, rowNum) -> new FraudRow(
            padRight(rs.getString("card_number"), 16),
            rs.getObject("auth_timestamp", LocalDateTime.class),
            padRight(rs.getString("auth_type"), 4),
            padRight(rs.getString("card_expiry_date"), 4),
            rs.getString("message_type"),
            rs.getString("message_source"),
            rs.getString("processing_code"),
            rs.getString("merchant_category_code"),
            padRight(rs.getString("acquirer_country_code"), 3),
            nullableInt(rs, "pos_entry_mode"),
            padRight(rs.getString("merchant_id"), 15),
            rs.getString("merchant_name"),
            rs.getString("merchant_city"),
            rs.getString("merchant_state"),
            padRight(rs.getString("merchant_zip"), 9),
            padRight(rs.getString("transaction_id"), 15),
            rs.getBigDecimal("transaction_amount"),
            rs.getBigDecimal("approved_amount"),
            rs.getString("auth_response_code"),
            padRight(rs.getString("match_status"), 1),
            padRight(rs.getString("auth_fraud"), 1),
            rs.getObject("fraud_report_date", LocalDate.class),
            rs.getLong("account_id"),
            rs.getLong("customer_id"));

    private static final RowMapper<ErrorRow> ERROR_ROW_MAPPER = (rs, rowNum) -> new ErrorRow(
            rs.getString("location_code"),
            rs.getString("level"),
            rs.getString("subsystem"),
            rs.getString("error_code_1"),
            rs.getString("error_code_2"),
            rs.getString("message"),
            rs.getString("event_key"));

    private static Integer nullableInt(ResultSet rs, String column) throws SQLException {
        int value = rs.getInt(column);
        return rs.wasNull() ? null : value;
    }

    /**
     * Uma linha de {@code authorization_fraud} (as 24 colunas). As colunas {@code char} vêm completadas com espaços
     * até o tamanho da coluna, qualquer que seja a forma como o banco as devolve.
     */
    private record FraudRow(String cardNumber, LocalDateTime authTimestamp, String authType, String cardExpiryDate,
            String messageType, String messageSource, String processingCode, String merchantCategoryCode,
            String acquirerCountryCode, Integer posEntryMode, String merchantId, String merchantName,
            String merchantCity, String merchantState, String merchantZip, String transactionId,
            BigDecimal transactionAmount, BigDecimal approvedAmount, String authResponseCode, String matchStatus,
            String authFraud, LocalDate fraudReportDate, Long accountId, Long customerId) {

        /** O mesmo registro com outro indicador de fraude e outra data de relato (BR-13). */
        FraudRow withFraud(String newAuthFraud, LocalDate newFraudReportDate) {
            return new FraudRow(cardNumber, authTimestamp, authType, cardExpiryDate, messageType, messageSource,
                    processingCode, merchantCategoryCode, acquirerCountryCode, posEntryMode, merchantId,
                    merchantName, merchantCity, merchantState, merchantZip, transactionId, transactionAmount,
                    approvedAmount, authResponseCode, matchStatus, newAuthFraud, newFraudReportDate, accountId,
                    customerId);
        }
    }

    /** Uma linha de {@code error_log} (as colunas que o teste verifica). */
    private record ErrorRow(String locationCode, String level, String subsystem, String errorCode1,
            String errorCode2, String message, String eventKey) {
    }

    // =================================================================== apoio: o evento EVT-1

    /** Um evento base, com só os campos obrigatórios do evento de AC-1. */
    private static Event base() {
        return new Event().text("card_number", CARD).text("auth_timestamp", BASE_TIMESTAMP)
                .raw("transaction_amount", "150.00").raw("approved_amount", "150.00")
                .raw("account_id", "12345678901").raw("customer_id", "123456789")
                .text("transaction_id", "TX0000000000001");
    }

    /**
     * O corpo JSON de EVT-1 montado campo a campo: cada campo é um literal JSON (texto, número, nulo) ou fica ausente.
     * Números vão como literais, sem passar por ponto flutuante.
     */
    private static final class Event {

        private final Map<String, String> fields = new LinkedHashMap<>();

        /** O campo como texto JSON. */
        Event text(String name, String value) {
            try {
                fields.put(name, JSON.writeValueAsString(value));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        /** O campo como literal JSON dado (número, por exemplo {@code 150.00}). */
        Event raw(String name, String literal) {
            fields.put(name, literal);
            return this;
        }

        /** O campo presente, com o valor nulo. */
        Event nul(String name) {
            fields.put(name, "null");
            return this;
        }

        /** O campo ausente do evento. */
        Event absent(String name) {
            fields.remove(name);
            return this;
        }

        /** O timestamp do evento base mais {@code n} microssegundos, como texto. */
        Event timestamp(int n) {
            return text("auth_timestamp", timestampText(n));
        }

        String json() {
            StringBuilder body = new StringBuilder("{");
            boolean first = true;
            for (Map.Entry<String, String> field : fields.entrySet()) {
                if (!first) {
                    body.append(',');
                }
                first = false;
                body.append('"').append(field.getKey()).append("\":").append(field.getValue());
            }
            return body.append('}').toString();
        }
    }
}
