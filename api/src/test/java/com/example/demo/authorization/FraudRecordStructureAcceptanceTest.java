// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.authorization;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.example.demo.authorization.support.EncryptedFraudRecordDatabase;
import com.example.demo.authorization.support.MutableClock;
import com.example.demo.dto.FraudMarkingResponseDto;
import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.enums.FraudMarkingOutcome;
import com.example.demo.repository.JpaAuthorizationFraudStore;
import com.example.demo.service.AuthorizationFraudService;
import com.example.demo.service.FraudMarkingService;
import com.example.demo.service.FraudRecordWriteException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Types;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.sql.DataSource;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 006-estrutura-e-indice-dos-registros-de-fraude (AC-1 a AC-18): a estrutura do
 * Registro de fraude (ENT-1, tabela {@code authorization_fraud}), a estrutura de unicidade com o nome que contém
 * XAUTHFRD ({@code pk_authorization_fraud_xauthfrd}, cartão ASC e timestamp DESC) e a gravação dos dois campos
 * opcionais pelos fluxos 004 e 005.
 *
 * <p>Os testes só usam código que já existe (D-12 do plano), para compilarem antes da implementação:
 * <ul>
 *   <li>a porta {@link JpaAuthorizationFraudStore}, o adaptador JPA real que a 004 e a 005 usam, com a entidade
 *       atual;</li>
 *   <li>JDBC direto no banco para as colunas novas ({@code auth_id_code}, {@code auth_response_reason}) e para os
 *       casos que nenhum fluxo produz (campo obrigatório nulo, alteração do timestamp, transações simultâneas), o que
 *       verifica a imposição pelo próprio armazenamento (NFR-1);</li>
 *   <li>os corpos JSON de {@link AuthorizationFraudService#register(String)} (004) e de
 *       {@link FraudMarkingService#mark(String)} (005).</li>
 * </ul>
 *
 * <p>Banco H2 do perfil {@code test}, criado pelas migrações Flyway; as tabelas {@code authorization_fraud} e
 * {@code error_log} são limpas antes de cada teste. AC-12 e AC-14 usam também o {@link EncryptedFraudRecordDatabase},
 * um H2 em arquivo cifrado por inteiro ({@code CIPHER=AES}), criado pelas mesmas migrações (D-7). A data corrente do
 * sistema é 2026-03-20 ({@link MutableClock}).
 *
 * <p>O registro-base é o de AC-1: cartão 9999000011112222, 2026-03-15 14:30:05.123456, "SALE", "AUTH01", "ACQSYS",
 * 150,00/120,00, "5411", "BRA", "M12345678901234", "LOJA A", "SAO PAULO", "SP", "01310100 ", 2, "TX0000000000001",
 * "N", "Y", 2026-03-20, 12345678901, 123456789. Toda rejeição de gravação verifica a falha
 * ({@link FraudRecordWriteException} não duplicada pela porta, ou {@link DataAccessException} no JDBC) e que a tabela
 * fica idêntica, linha a linha, ao estado anterior. Só números de cartão fictícios (prefixo 9999 ou 0000).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class,
        FraudRecordStructureAcceptanceTest.StructureSupportConfiguration.class})
class FraudRecordStructureAcceptanceTest {

    /** Relógio fixável, {@code @Primary}. */
    @TestConfiguration(proxyBeanMethods = false)
    static class StructureSupportConfiguration {

        @Bean
        @Primary
        MutableClock mutableClock() {
            return new MutableClock();
        }
    }

    private static final String CARD = "9999000011112222";
    private static final String OTHER_CARD = "9999000011113333";
    private static final LocalDateTime TS = LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_456_000);
    private static final LocalDateTime TS_NEXT = LocalDateTime.of(2026, 3, 15, 14, 30, 5, 123_457_000);
    private static final String TS_TEXT = "2026-03-15 14:30:05.123456";

    /** A data corrente do sistema e a data de relato do registro-base. */
    private static final LocalDate SYSTEM_DATE = LocalDate.of(2026, 3, 20);
    /** A data de relato dos registros semeados antes de um evento repetido. */
    private static final LocalDate PREVIOUS_REPORT_DATE = LocalDate.of(2026, 3, 15);

    /** O nome atual da estrutura de unicidade, que contém XAUTHFRD (DEC-0153), como o H2 o guarda. */
    private static final String XAUTHFRD_INDEX = "PK_AUTHORIZATION_FRAUD_XAUTHFRD";

    /** As 24 colunas que existiam antes desta feature, na ordem dos inserts por JDBC. */
    private static final List<String> EXISTING_COLUMNS = List.of("card_number", "auth_timestamp", "auth_type",
            "card_expiry_date", "message_type", "message_source", "processing_code", "merchant_category_code",
            "acquirer_country_code", "pos_entry_mode", "merchant_id", "merchant_name", "merchant_city",
            "merchant_state", "merchant_zip", "transaction_id", "transaction_amount", "approved_amount",
            "auth_response_code", "match_status", "auth_fraud", "fraud_report_date", "account_id", "customer_id");

    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    JpaAuthorizationFraudStore fraudStore;

    @Autowired
    AuthorizationFraudService fraudEventService;

    @Autowired
    FraudMarkingService fraudMarkingService;

    @Autowired
    MutableClock clock;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        jdbc.update("DELETE FROM authorization_fraud");
        jdbc.update("DELETE FROM error_log");
        clock.reset();
        clock.setDate(SYSTEM_DATE);
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp
     * 2026-03-15 14:30:05.123456, quando é gravado um Registro de fraude com estes dados: essa chave; tipo de
     * autorização "SALE", tipo de mensagem "AUTH01" e origem da mensagem "ACQSYS"; valor da transação 150,00 e valor
     * aprovado 120,00; MCC "5411" e país do adquirente "BRA"; ID do comerciante "M12345678901234", nome do comerciante
     * "LOJA A", cidade "SAO PAULO", estado "SP" e CEP "01310100·"; modo de entrada do cartão 2 e ID da transação
     * "TX0000000000001"; status de correspondência "N", indicador de fraude "Y" e data de relato 2026-03-20; conta
     * 12345678901 e cliente 123456789; então, lido pela chave, o registro devolve todos esses campos exatamente com
     * esses valores. Isso inclui o valor aprovado diferente do valor da transação (aprovação parcial).
     */
    @Test
    @DisplayName("AC-1 registro gravado devolve todos os campos exatos pela chave")
    void test_ac1_registro_gravado_devolve_todos_os_campos_exatos_pela_chave() {
        // Dado: nenhum registro para a chave (tabela limpa)

        // Quando
        fraudStore.insert(baseRecord(CARD, TS));

        // Então
        Map<String, Object> row = recordAt(CARD, TS);
        assertThat(row.get("card_number")).isEqualTo(CARD);
        assertThat(row.get("auth_timestamp")).isEqualTo(TS);
        assertThat(row.get("auth_type")).isEqualTo("SALE");
        assertThat(row.get("message_type")).isEqualTo("AUTH01");
        assertThat(row.get("message_source")).isEqualTo("ACQSYS");
        assertThat((BigDecimal) row.get("transaction_amount")).isEqualByComparingTo("150.00");
        assertThat((BigDecimal) row.get("approved_amount")).isEqualByComparingTo("120.00");
        assertThat((BigDecimal) row.get("approved_amount"))
                .isNotEqualByComparingTo((BigDecimal) row.get("transaction_amount"));
        assertThat(row.get("merchant_category_code")).isEqualTo("5411");
        assertThat(row.get("acquirer_country_code")).isEqualTo("BRA");
        assertThat(row.get("merchant_id")).isEqualTo("M12345678901234");
        assertThat(row.get("merchant_name")).isEqualTo("LOJA A");
        assertThat(row.get("merchant_city")).isEqualTo("SAO PAULO");
        assertThat(row.get("merchant_state")).isEqualTo("SP");
        assertThat(row.get("merchant_zip")).isEqualTo("01310100 ");
        assertThat(((Number) row.get("pos_entry_mode")).intValue()).isEqualTo(2);
        assertThat(row.get("transaction_id")).isEqualTo("TX0000000000001");
        assertThat(row.get("match_status")).isEqualTo("N");
        assertThat(row.get("auth_fraud")).isEqualTo("Y");
        assertThat(row.get("fraud_report_date")).isEqualTo(SYSTEM_DATE);
        assertThat(((Number) row.get("account_id")).longValue()).isEqualTo(12_345_678_901L);
        assertThat(((Number) row.get("customer_id")).longValue()).isEqualTo(123_456_789L);
    }

    /**
     * AC-2 (US-1) Dado um Registro de fraude gravado com o cartão "0000000011112222" e outro com o cartão
     * "·999900001111222" (16 caracteres, com espaço à esquerda), quando os registros são lidos pela chave, então o
     * número do cartão volta exatamente com os mesmos 16 caracteres: os zeros à esquerda e o espaço são preservados,
     * sem conversão para número, sem remoção de espaços e sem preenchimento.
     */
    @Test
    @DisplayName("AC-2 cartão preserva zeros e espaço à esquerda nos 16 caracteres")
    void test_ac2_cartao_preserva_zeros_e_espaco_a_esquerda_nos_16_caracteres() {
        // Dado
        String leadingZeros = "0000000011112222";
        String leadingSpace = " 999900001111222";
        fraudStore.insert(baseRecord(leadingZeros, TS));
        fraudStore.insert(baseRecord(leadingSpace, TS));

        // Quando
        Object readZeros = recordAt(leadingZeros, TS).get("card_number");
        Object readSpace = recordAt(leadingSpace, TS).get("card_number");

        // Então
        assertThat(readZeros).isInstanceOf(String.class).isEqualTo(leadingZeros);
        assertThat((String) readZeros).hasSize(16);
        assertThat(readSpace).isInstanceOf(String.class).isEqualTo(leadingSpace);
        assertThat((String) readSpace).hasSize(16).startsWith(" ");
        assertThat(rows()).extracting(row -> row.get("card_number"))
                .containsExactlyInAnyOrder(leadingZeros, leadingSpace);
    }

    /**
     * AC-3 (US-1) Dado que o ambiente onde o sistema roda está configurado com um fuso horário diferente de UTC (por
     * exemplo, UTC-3), quando é gravado um Registro de fraude com o timestamp 2026-03-15 14:30:05.123456, então o
     * registro, lido pela chave, devolve 2026-03-15 14:30:05.123456. O valor não é deslocado para 11:30:05 nem para
     * 17:30:05 e mantém os 6 dígitos da fração de segundo.
     */
    @Test
    @DisplayName("AC-3 timestamp não é deslocado com o fuso do ambiente em UTC-3")
    void test_ac3_timestamp_nao_e_deslocado_com_fuso_do_ambiente_utc_menos_3() {
        TimeZone original = TimeZone.getDefault();
        try {
            // Dado: o ambiente em UTC-3
            TimeZone.setDefault(TimeZone.getTimeZone("GMT-03:00"));

            // Quando: gravado pela porta JPA e pelo evento da 004 (outro cartão fictício, mesmo timestamp)
            fraudStore.insert(baseRecord(CARD, TS));
            fraudEventService.register(fraudEvent(OTHER_CARD).json());

            // Então
            assertThat(errorLogCount()).as("nenhum erro no Registro de erro").isZero();
            for (String card : List.of(CARD, OTHER_CARD)) {
                List<LocalDateTime> timestamps = timestampsOf(card);
                assertThat(timestamps).as("timestamp do cartão %s", card).containsExactly(TS);
                assertThat(timestamps.get(0).getNano()).isEqualTo(123_456_000);
                assertThat(timestamps.get(0).getHour()).as("nem 11:30:05 nem 17:30:05").isEqualTo(14);
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    /**
     * AC-4 (US-1) Dado um Registro de fraude a gravar, quando o valor da transação e o valor aprovado são
     * 9.999.999.999,99 e a conta é 99999999999, então o registro é gravado com esses valores exatos. Quando o valor da
     * transação ou o valor aprovado é 10.000.000.000,00, ou a conta é 100000000000, então a gravação é rejeitada e
     * nenhum Registro de fraude é criado ou alterado.
     */
    @Test
    @DisplayName("AC-4 limites de valor e conta aceitos e excedidos rejeitados")
    void test_ac4_limites_de_valor_e_conta_aceitos_e_excedidos_rejeitados() {
        // Quando / Então: no limite, aceito com os valores exatos
        AuthorizationFraud atLimit = baseRecord(CARD, TS);
        atLimit.setTransactionAmount(new BigDecimal("9999999999.99"));
        atLimit.setApprovedAmount(new BigDecimal("9999999999.99"));
        atLimit.setAccountId(99_999_999_999L);
        fraudStore.insert(atLimit);
        Map<String, Object> row = recordAt(CARD, TS);
        assertThat((BigDecimal) row.get("transaction_amount")).isEqualByComparingTo("9999999999.99");
        assertThat((BigDecimal) row.get("approved_amount")).isEqualByComparingTo("9999999999.99");
        assertThat(((Number) row.get("account_id")).longValue()).isEqualTo(99_999_999_999L);

        // Quando / Então: acima do limite, cada um em separado, rejeitado
        assertPortRejects("valor da transação 10.000.000.000,00",
                record(CARD, TS_NEXT, r -> r.setTransactionAmount(new BigDecimal("10000000000.00"))));
        assertPortRejects("valor aprovado 10.000.000.000,00",
                record(CARD, TS_NEXT, r -> r.setApprovedAmount(new BigDecimal("10000000000.00"))));
        assertPortRejects("conta 100000000000", record(CARD, TS_NEXT, r -> r.setAccountId(100_000_000_000L)));
    }

    /**
     * AC-5 (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando falta um destes campos, então a
     * gravação é rejeitada e nenhum Registro de fraude é criado ou alterado: o número do cartão, o timestamp ou o tipo
     * de autorização; o ID do comerciante, o CEP ou o ID da transação; o valor da transação ou o valor aprovado; o
     * status de correspondência, o indicador de fraude ou a data de relato; a conta ou o cliente. Quando faltam só o
     * nome, a cidade ou o estado do comerciante, a gravação é aceita e esses campos ficam vazios.
     */
    @Test
    @DisplayName("AC-5 campo obrigatório ausente rejeita e nome, cidade e estado são opcionais")
    void test_ac5_campo_obrigatorio_ausente_rejeita_e_nome_cidade_estado_sao_opcionais() {
        // Quando / Então: cada campo obrigatório nulo, escrito direto no armazenamento, é rejeitado
        List<String> required = List.of("card_number", "auth_timestamp", "auth_type", "merchant_id", "merchant_zip",
                "transaction_id", "transaction_amount", "approved_amount", "match_status", "auth_fraud",
                "fraud_report_date", "account_id", "customer_id");
        for (String column : required) {
            Map<String, Object> columns = baseColumns(CARD, TS);
            columns.put(column, null);
            assertJdbcRejects(column + " ausente", jdbc, columns);
        }

        // Quando / Então: sem nome, cidade e estado do comerciante, aceito com os três vazios
        fraudStore.insert(record(CARD, TS, r -> {
            r.setMerchantName(null);
            r.setMerchantCity(null);
            r.setMerchantState(null);
        }));
        Map<String, Object> row = recordAt(CARD, TS);
        assertThat(row.get("merchant_name")).isNull();
        assertThat(row.get("merchant_city")).isNull();
        assertThat(row.get("merchant_state")).isNull();
    }

    /**
     * AC-6 (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando um destes campos chega com mais
     * caracteres que o tamanho do legado, então a gravação é rejeitada e nenhum Registro de fraude é criado ou
     * alterado: o número do cartão com 17 caracteres; o tipo de autorização "SALES" (5 caracteres); o país do
     * adquirente "BRAZ" (4 caracteres); o ID do comerciante com 16 caracteres; o nome do comerciante com 23
     * caracteres; o CEP com 10 caracteres. Com 16, 4, 3, 15, 22 e 9 caracteres, respectivamente, a gravação é aceita.
     */
    @Test
    @DisplayName("AC-6 campo acima do tamanho do legado rejeita e no limite aceita")
    void test_ac6_campo_acima_do_tamanho_do_legado_rejeita_e_no_limite_aceita() {
        // Quando / Então: acima do tamanho, rejeitado
        assertPortRejects("cartão com 17 caracteres", baseRecord("99990000111122223", TS));
        assertPortRejects("tipo de autorização com 5 caracteres", record(CARD, TS, r -> r.setAuthType("SALES")));
        assertPortRejects("país do adquirente com 4 caracteres",
                record(CARD, TS, r -> r.setAcquirerCountryCode("BRAZ")));
        assertPortRejects("ID do comerciante com 16 caracteres",
                record(CARD, TS, r -> r.setMerchantId("M123456789012345")));
        assertPortRejects("nome do comerciante com 23 caracteres",
                record(CARD, TS, r -> r.setMerchantName("LOJA DE CONVENIENCIA CE")));
        assertPortRejects("CEP com 10 caracteres", record(CARD, TS, r -> r.setMerchantZip("0131010000")));

        // Quando / Então: no tamanho do legado, aceito, cada um numa chave
        fraudStore.insert(baseRecord("9999000011119999", TS));
        fraudStore.insert(record(CARD, micros(1), r -> r.setAuthType("SALE")));
        fraudStore.insert(record(CARD, micros(2), r -> r.setAcquirerCountryCode("BRA")));
        fraudStore.insert(record(CARD, micros(3), r -> r.setMerchantId("M12345678901234")));
        fraudStore.insert(record(CARD, micros(4), r -> r.setMerchantName("LOJA DE CONVENIENCIA C")));
        fraudStore.insert(record(CARD, micros(5), r -> r.setMerchantZip("013101000")));
        assertThat(recordAt("9999000011119999", TS).get("card_number")).isEqualTo("9999000011119999");
        assertThat(recordAt(CARD, micros(1)).get("auth_type")).isEqualTo("SALE");
        assertThat(recordAt(CARD, micros(2)).get("acquirer_country_code")).isEqualTo("BRA");
        assertThat(recordAt(CARD, micros(3)).get("merchant_id")).isEqualTo("M12345678901234");
        assertThat(recordAt(CARD, micros(4)).get("merchant_name")).isEqualTo("LOJA DE CONVENIENCIA C");
        assertThat(recordAt(CARD, micros(5)).get("merchant_zip")).isEqualTo("013101000");
    }

    /**
     * AC-7 (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando o status de correspondência é "Y"
     * ou "N", então a gravação é aceita. Quando ele é "P", "M", "y" ou "X", então a gravação é rejeitada e nenhum
     * Registro de fraude é criado ou alterado.
     */
    @Test
    @DisplayName("AC-7 status de correspondência só aceita Y ou N")
    void test_ac7_status_de_correspondencia_so_aceita_y_ou_n() {
        // Quando / Então: aceitos
        fraudStore.insert(record(CARD, TS, r -> r.setMatchStatus("Y")));
        fraudStore.insert(record(CARD, TS_NEXT, r -> r.setMatchStatus("N")));
        assertThat(recordAt(CARD, TS).get("match_status")).isEqualTo("Y");
        assertThat(recordAt(CARD, TS_NEXT).get("match_status")).isEqualTo("N");

        // Quando / Então: rejeitados
        for (String value : List.of("P", "M", "y", "X")) {
            assertPortRejects("status de correspondência \"" + value + "\"",
                    record(CARD, micros(10), r -> r.setMatchStatus(value)));
        }
    }

    // =================================================================== US-2

    /**
     * AC-8 (US-2) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456 e
     * indicador de fraude "N", quando uma gravação tenta criar outro Registro de fraude com o mesmo cartão e o mesmo
     * timestamp, com indicador de fraude "Y", então essa criação é rejeitada por violação de unicidade. Continua
     * existindo um único registro para a chave, e ele permanece com indicador "N" e com todos os demais campos
     * inalterados.
     */
    @Test
    @DisplayName("AC-8 criação com chave repetida rejeitada e registro inalterado")
    void test_ac8_criacao_com_chave_repetida_rejeitada_e_registro_inalterado() {
        // Dado
        fraudStore.insert(record(CARD, TS, r -> r.setAuthFraud("N")));
        List<Map<String, Object>> before = rows();

        // Quando / Então
        assertThatThrownBy(() -> fraudStore.insert(record(CARD, TS, r -> r.setAuthFraud("Y"))))
                .isInstanceOfSatisfying(FraudRecordWriteException.class, e -> {
                    assertThat(e.isDuplicateKey()).as("violação de unicidade").isTrue();
                    assertThat(e.getSqlState()).isEqualTo("23505");
                });
        assertThat(rows()).isEqualTo(before);
        assertThat(recordAt(CARD, TS).get("auth_fraud")).isEqualTo("N");
    }

    /**
     * AC-9 (US-2) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456,
     * quando são criados um registro do mesmo cartão com o timestamp 2026-03-15 14:30:05.123457 (um microssegundo
     * depois) e um registro do cartão 9999000011113333 com o timestamp 2026-03-15 14:30:05.123456, então os três
     * registros coexistem. A unicidade vale para a combinação de cartão e timestamp, e não para o cartão sozinho.
     */
    @Test
    @DisplayName("AC-9 unicidade é da combinação de cartão e timestamp")
    void test_ac9_unicidade_e_da_combinacao_cartao_e_timestamp() {
        // Dado
        fraudStore.insert(baseRecord(CARD, TS));

        // Quando
        fraudStore.insert(baseRecord(CARD, TS_NEXT));
        fraudStore.insert(baseRecord(OTHER_CARD, TS));

        // Então
        assertThat(rows()).extracting(row -> row.get("card_number") + "|" + row.get("auth_timestamp"))
                .containsExactlyInAnyOrder(CARD + "|" + TS, CARD + "|" + TS_NEXT, OTHER_CARD + "|" + TS);
    }

    /**
     * AC-10 (US-2) Dado que existem os Registros de fraude do cartão 9999000011112222 com os timestamps
     * 2026-03-15 14:30:05.123456 e 2026-03-15 14:30:05.123457, quando uma gravação tenta alterar o timestamp do
     * segundo para 2026-03-15 14:30:05.123456, então a alteração é rejeitada por violação de unicidade e os dois
     * registros permanecem como estavam.
     */
    @Test
    @DisplayName("AC-10 alterar o timestamp para uma chave existente é rejeitado")
    void test_ac10_alterar_timestamp_para_chave_existente_rejeitado() {
        // Dado
        fraudStore.insert(baseRecord(CARD, TS));
        fraudStore.insert(baseRecord(CARD, TS_NEXT));
        List<Map<String, Object>> before = rows();

        // Quando / Então: alteração escrita direto no armazenamento (nenhum fluxo altera a chave)
        assertThatThrownBy(() -> jdbc.update(
                "UPDATE authorization_fraud SET auth_timestamp = ? WHERE card_number = ? AND auth_timestamp = ?",
                TS, CARD, TS_NEXT))
                .isInstanceOf(DataAccessException.class)
                .satisfies(e -> assertThat(sqlStateOf(e)).as("violação de unicidade").isEqualTo("23505"));
        assertThat(rows()).isEqualTo(before);
    }

    /**
     * AC-11 (US-2) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp
     * 2026-03-15 14:30:05.123456, quando duas gravações tentam criar ao mesmo tempo um registro para essa chave,
     * então uma criação é aceita e a outra é rejeitada por violação de unicidade, e ao final existe um único registro
     * para a chave.
     */
    @Test
    @DisplayName("AC-11 duas criações simultâneas terminam com um registro")
    void test_ac11_duas_criacoes_simultaneas_terminam_com_um_registro() throws Exception {
        // Quando: duas transações JDBC; A insere sem confirmar e B insere a mesma chave enquanto A está aberta
        DataSource dataSource = jdbc.getDataSource();
        assertThat(dataSource).isNotNull();
        try (Connection a = dataSource.getConnection(); Connection b = dataSource.getConnection()) {
            a.setAutoCommit(false);
            b.setAutoCommit(false);
            try (Statement statement = b.createStatement()) {
                // B espera o bloqueio da chave por mais tempo do que o teste leva para confirmar A
                statement.execute("SET LOCK_TIMEOUT 10000");
            }
            insertWith(a, baseColumns(CARD, TS));
            CompletableFuture<String> second = CompletableFuture.supplyAsync(() -> {
                try {
                    insertWith(b, baseColumns(CARD, TS));
                    b.commit();
                    return "ACEITA";
                } catch (SQLException e) {
                    rollbackQuietly(b);
                    return e.getSQLState();
                }
            });
            Thread.sleep(300);
            a.commit();

            // Então
            assertThat(second.get(15, TimeUnit.SECONDS)).as("SQLState da segunda criação").isEqualTo("23505");
        }
        assertThat(rows()).hasSize(1);

        // Quando: pela porta JPA, duas threads ao mesmo tempo na mesma chave (outra chave, ainda livre)
        CyclicBarrier start = new CyclicBarrier(2);
        Callable<String> create = () -> {
            start.await(10, TimeUnit.SECONDS);
            try {
                fraudStore.insert(baseRecord(CARD, TS_NEXT));
                return "ACEITA";
            } catch (FraudRecordWriteException e) {
                return e.isDuplicateKey() ? "DUPLICADA" : "FALHA " + e.getSqlState();
            }
        };
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<String> outcomes = new ArrayList<>();
        try {
            for (Future<String> outcome : pool.invokeAll(List.of(create, create), 30, TimeUnit.SECONDS)) {
                outcomes.add(outcome.get());
            }
        } finally {
            pool.shutdownNow();
        }

        // Então
        assertThat(outcomes).containsExactlyInAnyOrder("ACEITA", "DUPLICADA");
        assertThat(timestampsOf(CARD)).containsExactlyInAnyOrder(TS, TS_NEXT);
    }

    // =================================================================== US-3

    /**
     * AC-12 (US-3) Dados estes Registros de fraude, gravados nesta ordem, com o número do cartão protegido em repouso
     * como exige a NFR-3: cartão 9999000011113333 às 2026-03-15 10:00:00.000000; cartão 9999000011112222 às
     * 2026-03-15 14:30:05.123456; cartão 9999000011112222 às 2026-03-14 09:00:00.000000; cartão 9999000011112222 às
     * 2026-03-15 14:30:05.123457. Quando os registros são percorridos na ordem da estrutura de unicidade, a mesma que
     * a consulta da US-5 usa, então a ordem é esta, independentemente da ordem de gravação: 1. 9999000011112222 às
     * 2026-03-15 14:30:05.123457; 2. 9999000011112222 às 2026-03-15 14:30:05.123456; 3. 9999000011112222 às
     * 2026-03-14 09:00:00.000000; 4. 9999000011113333 às 2026-03-15 10:00:00.000000. Ou seja: cartão em ordem
     * crescente do número real, e não do valor protegido, e, dentro de cada cartão, timestamp em ordem decrescente.
     */
    @Test
    @DisplayName("AC-12 ordem do índice: cartão crescente e timestamp decrescente, com cifra em repouso")
    void test_ac12_ordem_do_indice_cartao_crescente_e_timestamp_decrescente_com_cifra_em_repouso() {
        List<String> expectedOrder = List.of(
                CARD + "|2026-03-15T14:30:05.123457",
                CARD + "|2026-03-15T14:30:05.123456",
                CARD + "|2026-03-14T09:00",
                OTHER_CARD + "|2026-03-15T10:00");

        try (EncryptedFraudRecordDatabase encrypted = EncryptedFraudRecordDatabase.create()) {
            // Dado: os quatro registros, na ordem do critério, no banco cifrado em repouso
            seedAc12Records(encrypted.jdbc());

            // Quando
            List<String> order = indexOrder(encrypted.jdbc());

            // Então: a ordem do critério, e o arquivo em repouso não traz os números dos cartões em claro
            assertThat(order).containsExactlyElementsOf(expectedOrder);
            byte[] file = encrypted.shutdownAndReadFile();
            assertThat(file).as("arquivo do banco").isNotEmpty();
            for (String card : List.of(CARD, OTHER_CARD)) {
                assertThat(contains(file, card.getBytes(StandardCharsets.US_ASCII)))
                        .as("cartão %s em claro no arquivo (ASCII)", card).isFalse();
                assertThat(contains(file, card.getBytes(StandardCharsets.UTF_16BE)))
                        .as("cartão %s em claro no arquivo (UTF-16)", card).isFalse();
            }
        }

        // E: o mesmo percurso no banco de teste padrão dá a mesma ordem
        seedAc12Records(jdbc);
        assertThat(indexOrder(jdbc)).containsExactlyElementsOf(expectedOrder);
    }

    // =================================================================== US-4

    /**
     * AC-13 (US-4) Dado o Registro de fraude do sistema novo, quando sua estrutura é comparada campo a campo com a do
     * registro do legado (lista de ENT-1 e tamanhos de BR-2), então cada campo do legado existe no registro, com nome
     * rastreável ao nome do legado, tipo equivalente, o mesmo tamanho e a mesma obrigatoriedade, salvo a divergência
     * aceita de tamanho dos campos que a BR-2 lista como sem limite de tamanho. Nenhum campo do legado falta,
     * inclusive o código de identificação da autorização e o motivo da resposta, que são opcionais e também sem limite
     * de tamanho, e não há campo que não exista no legado. Existe um mapeamento documentado de cada nome do legado
     * para o nome do campo no sistema novo. Os nomes físicos do legado não são exigidos: o esquema CARDDEMO, a tabela
     * AUTHFRDS e a grafia MERCHANTCATAGORYCODE não precisam aparecer.
     */
    @Test
    @DisplayName("AC-13 estrutura campo a campo igual à do legado, com mapeamento documentado")
    void test_ac13_estrutura_campo_a_campo_igual_ao_legado_com_mapeamento_documentado() {
        // Dado: o tamanho máximo do banco, que é o de um texto declarado sem limite
        long unboundedLength = jdbc.query("SELECT CAST(NULL AS VARCHAR) AS V",
                rs -> (long) rs.getMetaData().getPrecision(1));
        List<LegacyField> legacy = legacyStructure();

        // Quando
        Map<String, Map<String, Object>> columns = new LinkedHashMap<>();
        jdbc.queryForList("SELECT COLUMN_NAME, DATA_TYPE, CHARACTER_MAXIMUM_LENGTH, NUMERIC_PRECISION,"
                + " NUMERIC_SCALE, DATETIME_PRECISION, IS_NULLABLE, REMARKS FROM INFORMATION_SCHEMA.COLUMNS"
                + " WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_NAME = 'AUTHORIZATION_FRAUD' ORDER BY ORDINAL_POSITION")
                .forEach(column -> columns.put(((String) column.get("COLUMN_NAME")).toLowerCase(Locale.ROOT),
                        column));

        // Então: os mesmos 26 campos, nem um a mais nem um a menos
        assertThat(columns.keySet()).as("campos do Registro de fraude")
                .containsExactlyInAnyOrderElementsOf(legacy.stream().map(LegacyField::column).toList());

        // E: cada campo com tipo, tamanho, obrigatoriedade e o nome do legado documentado
        for (LegacyField field : legacy) {
            Map<String, Object> column = columns.get(field.column());
            String description = field.column() + " (legado " + field.legacyNames().get(0) + ")";
            assertThat(column.get("DATA_TYPE")).as("tipo de %s", description).isEqualTo(field.dataType());
            assertThat(column.get("IS_NULLABLE")).as("obrigatoriedade de %s", description)
                    .isEqualTo(field.required() ? "NO" : "YES");
            if (field.unbounded()) {
                assertThat(((Number) column.get("CHARACTER_MAXIMUM_LENGTH")).longValue())
                        .as("%s sem limite de tamanho declarado (divergência aceita)", description)
                        .isEqualTo(unboundedLength);
            } else if (field.length() != null) {
                assertThat(((Number) column.get("CHARACTER_MAXIMUM_LENGTH")).longValue())
                        .as("tamanho de %s", description).isEqualTo(field.length().longValue());
            }
            if (field.precision() != null) {
                assertThat(((Number) column.get("NUMERIC_PRECISION")).intValue()).as("precisão de %s", description)
                        .isEqualTo(field.precision());
                assertThat(((Number) column.get("NUMERIC_SCALE")).intValue()).as("escala de %s", description)
                        .isEqualTo(field.scale());
            }
            if (field.datetimePrecision() != null) {
                assertThat(((Number) column.get("DATETIME_PRECISION")).intValue())
                        .as("fração de segundo de %s", description).isEqualTo(field.datetimePrecision());
            }
            String remarks = String.valueOf(column.get("REMARKS")).toUpperCase(Locale.ROOT);
            assertThat(field.legacyNames()).as("mapeamento documentado de %s; REMARKS: %s", description, remarks)
                    .anyMatch(remarks::contains);
        }

        // E: a tabela e o índice documentam os nomes do legado
        assertThat(jdbc.queryForList("SELECT REMARKS FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_SCHEMA = 'PUBLIC'"
                + " AND TABLE_NAME = 'AUTHORIZATION_FRAUD'", String.class))
                .as("mapeamento documentado da tabela").singleElement().asString().contains("AUTHFRDS");
        assertThat(jdbc.queryForList("SELECT REMARKS FROM INFORMATION_SCHEMA.INDEXES WHERE TABLE_SCHEMA = 'PUBLIC'"
                + " AND TABLE_NAME = 'AUTHORIZATION_FRAUD' AND INDEX_NAME = ?", String.class, XAUTHFRD_INDEX))
                .as("mapeamento documentado do índice").singleElement().asString().contains("XAUTHFRD");

        // E: o cliente tem até 9 dígitos
        fraudStore.insert(record(CARD, TS, r -> r.setCustomerId(999_999_999L)));
        assertThat(((Number) recordAt(CARD, TS).get("customer_id")).longValue()).isEqualTo(999_999_999L);
        assertPortRejects("cliente 1000000000", record(CARD, TS_NEXT, r -> r.setCustomerId(1_000_000_000L)));
    }

    /**
     * AC-14 (US-4) Dado o Registro de fraude do sistema novo, quando sua estrutura de unicidade é inspecionada, então
     * ela atende a estas condições: mantém o nome atual, que contém XAUTHFRD com prefixo e sufixo próprios; não
     * precisa se chamar exatamente XAUTHFRD nem CARDDEMO.XAUTHFRD; é única; é composta exatamente por dois campos,
     * nesta ordem: o número do cartão, em ordem crescente do número real, e o timestamp da autorização, em ordem
     * decrescente; está ativa, sem nenhum modo de gravação que a desabilite ou a contorne, e continua assim com a
     * proteção em repouso do número do cartão.
     */
    @Test
    @DisplayName("AC-14 índice único XAUTHFRD com cartão ASC e timestamp DESC, ativo")
    void test_ac14_indice_unico_xauthfrd_com_cartao_asc_e_timestamp_desc_ativo() {
        // Quando / Então: no banco de teste padrão
        assertXauthfrdUniqueStructure(jdbc, "banco padrão");
        assertThatThrownBy(() -> fraudStore.insert(baseRecord(CARD, TS)))
                .isInstanceOfSatisfying(FraudRecordWriteException.class,
                        e -> assertThat(e.isDuplicateKey()).as("chave repetida pela porta JPA").isTrue());

        // Quando / Então: no banco cifrado em repouso
        try (EncryptedFraudRecordDatabase encrypted = EncryptedFraudRecordDatabase.create()) {
            assertXauthfrdUniqueStructure(encrypted.jdbc(), "banco cifrado");
        }
    }

    /**
     * AC-15 (US-4) Dado que não existem Registros de fraude para a chave do cartão 9999000011112222 com o timestamp
     * 2026-03-15 14:30:05.123456 nem para a do mesmo cartão com o timestamp 2026-03-15 14:30:05.123457, quando a
     * marcação de fraude grava o primeiro com a ação "F" (fraude confirmada) e o segundo com a ação "R" (fraude
     * removida), então o primeiro registro guarda o indicador de fraude confirmada e o segundo o de fraude removida.
     * Esses indicadores são, respectivamente, "Y" e "N", pelo mapeamento decidido. Quando uma gravação tenta guardar
     * no indicador de fraude qualquer outro valor, como "X", "F", "R" ou vazio, a gravação é rejeitada e nenhum
     * Registro de fraude é criado ou alterado: o indicador só admite os dois valores que representam o domínio F/R.
     *
     * <p>Pela marcação (D-13 do plano), a chave é a que o pedido da 005 produz: "143005123" → .123000 e
     * "143005124" → .124000.
     */
    @Test
    @DisplayName("AC-15 marcação F e R gravam Y e N, e outros valores do indicador são rejeitados")
    void test_ac15_marcacao_f_e_r_gravam_y_e_n_e_outros_valores_rejeitados() {
        // Quando: a marcação de fraude com as ações F e R
        FraudMarkingResponseDto confirmed = fraudMarkingService.mark(fraudMarking("F", "143005123").json());
        FraudMarkingResponseDto removed = fraudMarkingService.mark(fraudMarking("R", "143005124").json());

        // Então
        assertThat(confirmed.getOutcome()).isEqualTo(FraudMarkingOutcome.ADDED);
        assertThat(removed.getOutcome()).isEqualTo(FraudMarkingOutcome.ADDED);
        assertThat(recordAt(CARD, millis(123)).get("auth_fraud")).as("ação F").isEqualTo("Y");
        assertThat(recordAt(CARD, millis(124)).get("auth_fraud")).as("ação R").isEqualTo("N");

        // Quando / Então: qualquer outro valor no indicador, nas chaves .123456 e .123457, é rejeitado
        List<String> invalid = Arrays.asList("X", "F", "R", "", null);
        for (String value : invalid) {
            for (LocalDateTime key : List.of(TS, TS_NEXT)) {
                assertPortRejects("indicador de fraude \"" + value + "\"",
                        record(CARD, key, r -> r.setAuthFraud(value)));
            }
        }
    }

    /**
     * AC-16 (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando ele traz também o código de
     * identificação da autorização "TRM001" (6 caracteres) e o motivo da resposta "A123" (4 caracteres), então, lido
     * pela chave, o registro devolve esses dois valores exatamente. Quando ele traz o código de identificação da
     * autorização "TRM0012345" (10 caracteres, mais que os 6 do legado) e o motivo da resposta "A12345" (6
     * caracteres, mais que os 4 do legado), então a gravação é aceita e, lido pela chave, o registro devolve esses
     * valores inteiros, sem truncamento: esses dois campos não têm o limite de tamanho do legado, por divergência
     * aceita. Quando ele não traz esses dois dados, a gravação é aceita e os dois campos ficam vazios.
     */
    @Test
    @DisplayName("AC-16 código de identificação e motivo da resposta opcionais e sem limite")
    void test_ac16_codigo_de_identificacao_e_motivo_opcionais_e_sem_limite() {
        // Quando: escritos direto no armazenamento, com as colunas novas
        Map<String, Object> legacySize = baseColumns(CARD, TS);
        legacySize.put("auth_id_code", "TRM001");
        legacySize.put("auth_response_reason", "A123");
        insertRow(jdbc, legacySize);

        Map<String, Object> longer = baseColumns(CARD, TS_NEXT);
        longer.put("auth_id_code", "TRM0012345");
        longer.put("auth_response_reason", "A12345");
        insertRow(jdbc, longer);

        insertRow(jdbc, baseColumns(CARD, micros(2)));

        // Então
        assertThat(optionalFieldsAt(CARD, TS)).containsExactly("TRM001", "A123");
        assertThat(optionalFieldsAt(CARD, TS_NEXT)).containsExactly("TRM0012345", "A12345");
        assertThat(optionalFieldsAt(CARD, micros(2))).containsExactly(null, null);
    }

    /**
     * AC-17 (US-1) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp
     * 2026-03-15 14:30:05.123456, quando chega um evento válido do registro por evento (004) para essa chave com o
     * código de identificação da autorização "TRM001" e o motivo da resposta "A123", então o Registro de fraude é
     * criado com esses dois valores. O mesmo vale quando a criação vem de um pedido válido da marcação de fraude (005)
     * com esses dados. Quando o evento ou o pedido não traz esses dois dados, ele não é rejeitado por isso, e o
     * Registro de fraude é criado com os dois campos vazios. Quando o evento ou o pedido traz o código de
     * identificação da autorização "TRM0012345" (10 caracteres) e o motivo da resposta "A12345" (6), ele não é
     * rejeitado nem tratado como falha de gravação, e o Registro de fraude é criado com esses valores inteiros, sem
     * truncamento.
     *
     * <p>Pela marcação (D-13 do plano), as chaves são .123000, .124000 e .125000.
     */
    @Test
    @DisplayName("AC-17 evento 004 e pedido 005 gravam os dois campos inteiros ou vazios")
    void test_ac17_evento_004_e_pedido_005_gravam_os_dois_campos_inteiros_ou_vazios() {
        // Quando: eventos da 004
        fraudEventService.register(fraudEvent(CARD).text("auth_id_code", "TRM001")
                .text("auth_response_reason", "A123").json());
        fraudEventService.register(fraudEvent(CARD).text("auth_timestamp", "2026-03-15 14:30:05.123457")
                .text("auth_id_code", "TRM0012345").text("auth_response_reason", "A12345").json());
        fraudEventService.register(fraudEvent(CARD).text("auth_timestamp", "2026-03-15 14:30:05.123458").json());

        // Então
        assertThat(errorLogCount()).as("nenhuma rejeição nem falha de gravação da 004").isZero();
        assertThat(optionalFieldsAt(CARD, TS)).containsExactly("TRM001", "A123");
        assertThat(optionalFieldsAt(CARD, TS_NEXT)).containsExactly("TRM0012345", "A12345");
        assertThat(optionalFieldsAt(CARD, micros(2))).containsExactly(null, null);

        // Quando: pedidos da 005
        FraudMarkingResponseDto legacySize = fraudMarkingService.mark(fraudMarking("F", "143005123")
                .text("auth_id_code", "TRM001").text("auth_response_reason", "A123").json());
        FraudMarkingResponseDto longer = fraudMarkingService.mark(fraudMarking("F", "143005124")
                .text("auth_id_code", "TRM0012345").text("auth_response_reason", "A12345").json());
        FraudMarkingResponseDto without = fraudMarkingService.mark(fraudMarking("F", "143005125").json());

        // Então
        for (FraudMarkingResponseDto response : List.of(legacySize, longer, without)) {
            assertThat(response.getOutcome()).as("resultado da marcação; mensagem: %s", response.getMessage())
                    .isEqualTo(FraudMarkingOutcome.ADDED);
            assertThat(response.getMessage()).isEqualTo("ADD SUCCESS");
        }
        assertThat(errorLogCount()).as("nenhuma falha de gravação da 005").isZero();
        assertThat(optionalFieldsAt(CARD, millis(123))).containsExactly("TRM001", "A123");
        assertThat(optionalFieldsAt(CARD, millis(124))).containsExactly("TRM0012345", "A12345");
        assertThat(optionalFieldsAt(CARD, millis(125))).containsExactly(null, null);
    }

    /**
     * AC-17 (US-1), registro existente: num registro já existente para a chave, o código de identificação da
     * autorização e o motivo da resposta não mudam, como os demais campos fora do indicador de fraude e da data de
     * relato, quando chega um evento da 004 ou um pedido da 005 com "TRM001" e "A123".
     */
    @Test
    @DisplayName("AC-17 registro existente mantém os dois campos e só muda indicador e data")
    void test_ac17_registro_existente_mantem_os_dois_campos_e_so_muda_indicador_e_data() {
        // Dado: registros semeados com "OLD001"/"R001", indicador "N" e data de relato 2026-03-15
        for (LocalDateTime key : List.of(TS, millis(123))) {
            Map<String, Object> existing = baseColumns(CARD, key);
            existing.put("auth_fraud", "N");
            existing.put("fraud_report_date", PREVIOUS_REPORT_DATE);
            existing.put("auth_id_code", "OLD001");
            existing.put("auth_response_reason", "R001");
            insertRow(jdbc, existing);
        }
        Map<String, Object> eventBefore = recordAt(CARD, TS);
        Map<String, Object> markingBefore = recordAt(CARD, millis(123));

        // Quando
        fraudEventService.register(fraudEvent(CARD).text("auth_fraud", "F").text("auth_id_code", "TRM001")
                .text("auth_response_reason", "A123").json());
        FraudMarkingResponseDto marking = fraudMarkingService.mark(fraudMarking("F", "143005123")
                .text("auth_id_code", "TRM001").text("auth_response_reason", "A123").json());

        // Então: só o indicador de fraude e a data de relato mudam
        assertThat(errorLogCount()).isZero();
        assertThat(marking.getOutcome()).isEqualTo(FraudMarkingOutcome.UPDATED);
        assertThat(recordAt(CARD, TS)).isEqualTo(withFraud(eventBefore, "Y", SYSTEM_DATE));
        assertThat(recordAt(CARD, millis(123))).isEqualTo(withFraud(markingBefore, "Y", SYSTEM_DATE));
        assertThat(optionalFieldsAt(CARD, TS)).containsExactly("OLD001", "R001");
        assertThat(optionalFieldsAt(CARD, millis(123))).containsExactly("OLD001", "R001");
    }

    /**
     * AC-18 (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando ele traz tipo de mensagem
     * "AUTHREQ01" (9 caracteres), origem da mensagem "ACQSYSTEM" (9), MCC "54110" (5), cidade do comerciante
     * "SAO JOSE DOS CAMPOS" (19), estado do comerciante "SPX" (3), código de resposta "000" (3) e código de
     * processamento "0000000" (7), então a gravação é aceita e, lido pela chave, o registro devolve esses valores
     * inteiros, sem truncamento: esses campos não têm o limite de tamanho do legado, por divergência aceita.
     */
    @Test
    @DisplayName("AC-18 campos sem limite guardam valores maiores que os do legado")
    void test_ac18_campos_sem_limite_guardam_valores_maiores_que_o_legado() {
        // Quando
        fraudStore.insert(record(CARD, TS, r -> {
            r.setMessageType("AUTHREQ01");
            r.setMessageSource("ACQSYSTEM");
            r.setMerchantCategoryCode("54110");
            r.setMerchantCity("SAO JOSE DOS CAMPOS");
            r.setMerchantState("SPX");
            r.setAuthResponseCode("000");
            r.setProcessingCode("0000000");
        }));

        // Então
        Map<String, Object> row = recordAt(CARD, TS);
        assertThat(row.get("message_type")).isEqualTo("AUTHREQ01");
        assertThat(row.get("message_source")).isEqualTo("ACQSYSTEM");
        assertThat(row.get("merchant_category_code")).isEqualTo("54110");
        assertThat(row.get("merchant_city")).isEqualTo("SAO JOSE DOS CAMPOS");
        assertThat(row.get("merchant_state")).isEqualTo("SPX");
        assertThat(row.get("auth_response_code")).isEqualTo("000");
        assertThat(row.get("processing_code")).isEqualTo("0000000");
    }

    // =================================================================== apoio: verificações

    /** A gravação pela porta JPA é rejeitada sem ser chave repetida, e a tabela fica idêntica. */
    private void assertPortRejects(String description, AuthorizationFraud record) {
        List<Map<String, Object>> before = rows();

        assertThatThrownBy(() -> fraudStore.insert(record)).as("gravação com %s", description)
                .isInstanceOfSatisfying(FraudRecordWriteException.class,
                        e -> assertThat(e.isDuplicateKey()).as("rejeição de %s não é chave repetida", description)
                                .isFalse());

        assertThat(rows()).as("nenhum Registro de fraude criado ou alterado (%s)", description).isEqualTo(before);
    }

    /** A inserção direta no armazenamento é rejeitada, e a tabela fica idêntica. */
    private void assertJdbcRejects(String description, JdbcTemplate target, Map<String, Object> columns) {
        List<Map<String, Object>> before = rows();

        assertThatThrownBy(() -> insertRow(target, columns)).as("gravação com %s", description)
                .isInstanceOf(DataAccessException.class);

        assertThat(rows()).as("nenhum Registro de fraude criado ou alterado (%s)", description).isEqualTo(before);
    }

    /**
     * A estrutura de unicidade da tabela: exatamente uma, única, com o nome atual que contém XAUTHFRD, sobre
     * {@code card_number} ASC e {@code auth_timestamp} DESC, sem outra constraint {@code PRIMARY KEY}/{@code UNIQUE},
     * e ativa (uma inserção repetida é rejeitada com 23505).
     */
    private static void assertXauthfrdUniqueStructure(JdbcTemplate target, String database) {
        List<String> uniqueStructures = target.queryForList("SELECT INDEX_NAME FROM INFORMATION_SCHEMA.INDEXES"
                + " WHERE TABLE_SCHEMA = 'PUBLIC' AND TABLE_NAME = 'AUTHORIZATION_FRAUD'"
                + " AND INDEX_TYPE_NAME IN ('PRIMARY KEY', 'UNIQUE INDEX')", String.class);
        assertThat(uniqueStructures).as("estruturas únicas da tabela (%s)", database).containsExactly(XAUTHFRD_INDEX);
        assertThat(XAUTHFRD_INDEX).contains("XAUTHFRD").isNotEqualTo("XAUTHFRD").isNotEqualTo("CARDDEMO.XAUTHFRD");

        List<String> columns = target.query("SELECT COLUMN_NAME, ORDINAL_POSITION, ORDERING_SPECIFICATION"
                + " FROM INFORMATION_SCHEMA.INDEX_COLUMNS WHERE TABLE_SCHEMA = 'PUBLIC'"
                + " AND TABLE_NAME = 'AUTHORIZATION_FRAUD' AND INDEX_NAME = ? ORDER BY ORDINAL_POSITION",
                (rs, n) -> rs.getInt("ORDINAL_POSITION") + ":" + rs.getString("COLUMN_NAME") + " "
                        + rs.getString("ORDERING_SPECIFICATION"),
                XAUTHFRD_INDEX);
        assertThat(columns).as("campos da estrutura de unicidade (%s)", database)
                .containsExactly("1:CARD_NUMBER ASC", "2:AUTH_TIMESTAMP DESC");

        List<String> keyConstraints = target.queryForList("SELECT CONSTRAINT_NAME FROM"
                + " INFORMATION_SCHEMA.TABLE_CONSTRAINTS WHERE TABLE_SCHEMA = 'PUBLIC'"
                + " AND TABLE_NAME = 'AUTHORIZATION_FRAUD' AND CONSTRAINT_TYPE IN ('PRIMARY KEY', 'UNIQUE')",
                String.class);
        assertThat(keyConstraints).as("outras constraints PRIMARY KEY/UNIQUE (%s)", database).isEmpty();

        insertRow(target, baseColumns(CARD, TS));
        assertThatThrownBy(() -> insertRow(target, baseColumns(CARD, TS)))
                .as("inserção repetida (%s)", database)
                .isInstanceOf(DataAccessException.class)
                .satisfies(e -> assertThat(sqlStateOf(e)).isEqualTo("23505"));
        assertThat(target.queryForObject("SELECT COUNT(*) FROM authorization_fraud WHERE card_number = ?",
                Integer.class, CARD)).as("um único registro para a chave (%s)", database).isEqualTo(1);
    }

    // =================================================================== apoio: estrutura do legado

    /**
     * Um campo do legado (ENT-1) e a coluna esperada (tabela "Estrutura final e mapeamento do legado" do plano).
     *
     * @param legacyNames o nome do legado e as grafias aceitas no mapeamento documentado
     */
    private record LegacyField(String column, List<String> legacyNames, String dataType, Integer length,
            boolean unbounded, Integer precision, Integer scale, Integer datetimePrecision, boolean required) {
    }

    private static LegacyField fixedText(String column, String legacy, int length, boolean required) {
        return new LegacyField(column, List.of(legacy), "CHARACTER", length, false, null, null, null, required);
    }

    private static LegacyField text(String column, String legacy, int length) {
        return new LegacyField(column, List.of(legacy), "CHARACTER VARYING", length, false, null, null, null, false);
    }

    private static LegacyField unboundedText(String column, String... legacy) {
        return new LegacyField(column, List.of(legacy), "CHARACTER VARYING", null, true, null, null, null, false);
    }

    private static LegacyField other(String column, String legacy, String dataType, boolean required) {
        return new LegacyField(column, List.of(legacy), dataType, null, false, null, null, null, required);
    }

    private static List<LegacyField> legacyStructure() {
        return List.of(
                fixedText("card_number", "CARDNUM", 16, true),
                new LegacyField("auth_timestamp", List.of("AUTHTS"), "TIMESTAMP", null, false, null, null, 6, true),
                fixedText("auth_type", "AUTHTYPE", 4, true),
                fixedText("card_expiry_date", "CARDEXPIRYDATE", 4, false),
                unboundedText("message_type", "MESSAGETYPE"),
                unboundedText("message_source", "MESSAGESOURCE"),
                unboundedText("auth_id_code", "AUTHIDCODE"),
                unboundedText("auth_response_code", "AUTHRESPCODE"),
                unboundedText("auth_response_reason", "AUTHRESPREASON"),
                unboundedText("processing_code", "PROCESSINGCODE"),
                new LegacyField("transaction_amount", List.of("TRANSACTIONAMT"), "NUMERIC", null, false, 12, 2,
                        null, true),
                new LegacyField("approved_amount", List.of("APPROVEDAMT"), "NUMERIC", null, false, 12, 2, null,
                        true),
                unboundedText("merchant_category_code", "MERCHANTCATEGORYCODE", "MERCHANTCATAGORYCODE"),
                fixedText("acquirer_country_code", "ACQRCOUNTRYCODE", 3, false),
                fixedText("merchant_id", "MERCHANTID", 15, true),
                text("merchant_name", "MERCHANTNAME", 22),
                unboundedText("merchant_city", "MERCHANTCITY"),
                unboundedText("merchant_state", "MERCHANTSTATE"),
                fixedText("merchant_zip", "MERCHANTZIP", 9, true),
                other("pos_entry_mode", "POSENTRYMODE", "SMALLINT", false),
                fixedText("transaction_id", "TRANSACTIONID", 15, true),
                fixedText("match_status", "MATCHSTATUS", 1, true),
                fixedText("auth_fraud", "AUTHFRAUD", 1, true),
                other("fraud_report_date", "FRAUDRPTDATE", "DATE", true),
                other("account_id", "ACCTID", "BIGINT", true),
                other("customer_id", "CUSTID", "BIGINT", true));
    }

    // =================================================================== apoio: banco

    /** Todas as linhas de {@code authorization_fraud}, com todas as colunas, em ordem estável. */
    private List<Map<String, Object>> rows() {
        return jdbc.query("SELECT * FROM authorization_fraud ORDER BY card_number, auth_timestamp", ROW_MAPPER);
    }

    /** A única linha da chave, lida pela chave. */
    private Map<String, Object> recordAt(String card, LocalDateTime authTimestamp) {
        List<Map<String, Object>> found = jdbc.query(
                "SELECT * FROM authorization_fraud WHERE card_number = ? AND auth_timestamp = ?", ROW_MAPPER, card,
                authTimestamp);
        assertThat(found).as("Registro de fraude de %s em %s", card, authTimestamp).hasSize(1);
        return found.get(0);
    }

    /** Os timestamps gravados para o cartão, lidos como {@code LocalDateTime}, sem passar por fuso. */
    private List<LocalDateTime> timestampsOf(String card) {
        return jdbc.query("SELECT auth_timestamp FROM authorization_fraud WHERE card_number = ? ORDER BY"
                + " auth_timestamp", (rs, n) -> rs.getObject(1, LocalDateTime.class), card);
    }

    /** O código de identificação da autorização e o motivo da resposta da chave (colunas novas). */
    private List<String> optionalFieldsAt(String card, LocalDateTime authTimestamp) {
        List<List<String>> found = jdbc.query("SELECT auth_id_code, auth_response_reason FROM authorization_fraud"
                + " WHERE card_number = ? AND auth_timestamp = ?",
                (rs, n) -> Arrays.asList(rs.getString(1), rs.getString(2)), card, authTimestamp);
        assertThat(found).as("Registro de fraude de %s em %s", card, authTimestamp).hasSize(1);
        return found.get(0);
    }

    private int errorLogCount() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM error_log", Integer.class);
        return count == null ? 0 : count;
    }

    /** Linha como mapa coluna → valor; timestamps como {@code LocalDateTime} e datas como {@code LocalDate}. */
    private static final RowMapper<Map<String, Object>> ROW_MAPPER = (rs, rowNum) -> {
        ResultSetMetaData metaData = rs.getMetaData();
        Map<String, Object> row = new LinkedHashMap<>();
        for (int i = 1; i <= metaData.getColumnCount(); i++) {
            String name = metaData.getColumnLabel(i).toLowerCase(Locale.ROOT);
            Object value = switch (metaData.getColumnType(i)) {
                case Types.TIMESTAMP -> rs.getObject(i, LocalDateTime.class);
                case Types.DATE -> rs.getObject(i, LocalDate.class);
                default -> rs.getObject(i);
            };
            row.put(name, value);
        }
        return row;
    };

    /** A mesma linha com outro indicador de fraude e outra data de relato. */
    private static Map<String, Object> withFraud(Map<String, Object> row, String authFraud, LocalDate reportDate) {
        Map<String, Object> changed = new LinkedHashMap<>(row);
        changed.put("auth_fraud", authFraud);
        changed.put("fraud_report_date", reportDate);
        return changed;
    }

    /** As 24 colunas do registro-base (AC-1) para um INSERT direto; o chamador pode acrescentar ou anular colunas. */
    private static Map<String, Object> baseColumns(String card, LocalDateTime authTimestamp) {
        Map<String, Object> columns = new LinkedHashMap<>();
        columns.put("card_number", card);
        columns.put("auth_timestamp", authTimestamp);
        columns.put("auth_type", "SALE");
        columns.put("card_expiry_date", null);
        columns.put("message_type", "AUTH01");
        columns.put("message_source", "ACQSYS");
        columns.put("processing_code", null);
        columns.put("merchant_category_code", "5411");
        columns.put("acquirer_country_code", "BRA");
        columns.put("pos_entry_mode", 2);
        columns.put("merchant_id", "M12345678901234");
        columns.put("merchant_name", "LOJA A");
        columns.put("merchant_city", "SAO PAULO");
        columns.put("merchant_state", "SP");
        columns.put("merchant_zip", "01310100 ");
        columns.put("transaction_id", "TX0000000000001");
        columns.put("transaction_amount", new BigDecimal("150.00"));
        columns.put("approved_amount", new BigDecimal("120.00"));
        columns.put("auth_response_code", null);
        columns.put("match_status", "N");
        columns.put("auth_fraud", "Y");
        columns.put("fraud_report_date", SYSTEM_DATE);
        columns.put("account_id", 12_345_678_901L);
        columns.put("customer_id", 123_456_789L);
        assertThat(columns.keySet()).containsExactlyElementsOf(EXISTING_COLUMNS);
        return columns;
    }

    /** INSERT direto no armazenamento, com as colunas e valores dados. */
    private static void insertRow(JdbcTemplate target, Map<String, Object> columns) {
        target.update(insertSql(columns), columns.values().toArray());
    }

    private static void insertWith(Connection connection, Map<String, Object> columns) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(insertSql(columns))) {
            int index = 1;
            for (Object value : columns.values()) {
                statement.setObject(index++, value);
            }
            statement.executeUpdate();
        }
    }

    private static String insertSql(Map<String, Object> columns) {
        return "INSERT INTO authorization_fraud (" + String.join(", ", columns.keySet()) + ") VALUES ("
                + String.join(", ", columns.keySet().stream().map(column -> "?").toList()) + ")";
    }

    private static void rollbackQuietly(Connection connection) {
        try {
            connection.rollback();
        } catch (SQLException ignored) {
            // a transação já terminou
        }
    }

    /** O SQLState da primeira {@link SQLException} da cadeia de causas; nulo se não houver. */
    private static String sqlStateOf(Throwable failure) {
        for (Throwable current = failure; current != null; current = current.getCause()) {
            if (current instanceof SQLException sqlException) {
                return sqlException.getSQLState();
            }
            if (current.getCause() == current) {
                break;
            }
        }
        return null;
    }

    /** Os quatro registros de AC-12, gravados nesta ordem. */
    private static void seedAc12Records(JdbcTemplate target) {
        insertRow(target, baseColumns(OTHER_CARD, LocalDateTime.of(2026, 3, 15, 10, 0, 0)));
        insertRow(target, baseColumns(CARD, TS));
        insertRow(target, baseColumns(CARD, LocalDateTime.of(2026, 3, 14, 9, 0, 0)));
        insertRow(target, baseColumns(CARD, TS_NEXT));
    }

    /** O percurso na ordem da estrutura de unicidade (a mesma da consulta da US-5): cartão ASC, timestamp DESC. */
    private static List<String> indexOrder(JdbcTemplate target) {
        return target.query("SELECT card_number, auth_timestamp FROM authorization_fraud"
                + " ORDER BY card_number ASC, auth_timestamp DESC",
                (rs, n) -> rs.getString(1) + "|" + rs.getObject(2, LocalDateTime.class));
    }

    private static boolean contains(byte[] haystack, byte[] needle) {
        outer:
        for (int i = 0; i <= haystack.length - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) {
                if (haystack[i + j] != needle[j]) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    // =================================================================== apoio: registros e corpos

    /** O timestamp-base mais {@code n} microssegundos. */
    private static LocalDateTime micros(int n) {
        return TS.plusNanos(n * 1_000L);
    }

    /** 2026-03-15 14:30:05 e {@code millis} milissegundos: a chave que a marcação da 005 compõe (D-13). */
    private static LocalDateTime millis(int millis) {
        return LocalDateTime.of(2026, 3, 15, 14, 30, 5, millis * 1_000_000);
    }

    /** O registro-base de AC-1, pela entidade atual, na chave dada. */
    private static AuthorizationFraud baseRecord(String card, LocalDateTime authTimestamp) {
        AuthorizationFraud record = new AuthorizationFraud();
        record.setCardNumber(card);
        record.setAuthTimestamp(authTimestamp);
        record.setAuthType("SALE");
        record.setMessageType("AUTH01");
        record.setMessageSource("ACQSYS");
        record.setTransactionAmount(new BigDecimal("150.00"));
        record.setApprovedAmount(new BigDecimal("120.00"));
        record.setMerchantCategoryCode("5411");
        record.setAcquirerCountryCode("BRA");
        record.setMerchantId("M12345678901234");
        record.setMerchantName("LOJA A");
        record.setMerchantCity("SAO PAULO");
        record.setMerchantState("SP");
        record.setMerchantZip("01310100 ");
        record.setPosEntryMode((short) 2);
        record.setTransactionId("TX0000000000001");
        record.setMatchStatus("N");
        record.setAuthFraud("Y");
        record.setFraudReportDate(SYSTEM_DATE);
        record.setAccountId(12_345_678_901L);
        record.setCustomerId(123_456_789L);
        return record;
    }

    /** O registro-base na chave dada, com a mudança dada. */
    private static AuthorizationFraud record(String card, LocalDateTime authTimestamp,
            Consumer<AuthorizationFraud> change) {
        AuthorizationFraud record = baseRecord(card, authTimestamp);
        change.accept(record);
        return record;
    }

    /** Evento válido da 004 (EVT-1) no timestamp-base, com os campos obrigatórios. */
    private static Body fraudEvent(String card) {
        return new Body().text("card_number", card).text("auth_timestamp", TS_TEXT)
                .raw("transaction_amount", "150.00").raw("approved_amount", "120.00")
                .raw("account_id", "12345678901").raw("customer_id", "123456789")
                .text("transaction_id", "TX0000000000001");
    }

    /** Pedido válido da marcação de fraude da 005, com a ação e a hora original dadas, data original "260315". */
    private static Body fraudMarking(String action, String origTime) {
        return new Body().text("card_number", CARD).text("auth_orig_date", "260315")
                .text("auth_orig_time", origTime).raw("transaction_amount", "150.00")
                .raw("approved_amount", "120.00").text("transaction_id", "TX0000000000001")
                .text("merchant_name", "LOJA A").text("match_status", "N").raw("account_id", "12345678901")
                .raw("customer_id", "123456789").text("action", action);
    }

    /**
     * Um corpo JSON montado campo a campo: cada campo é um literal JSON (texto ou número). Números vão como literais,
     * sem passar por ponto flutuante.
     */
    private static final class Body {

        private final Map<String, String> fields = new LinkedHashMap<>();

        Body text(String name, String value) {
            try {
                fields.put(name, JSON.writeValueAsString(value));
            } catch (JsonProcessingException e) {
                throw new IllegalStateException(e);
            }
            return this;
        }

        Body raw(String name, String literal) {
            fields.put(name, literal);
            return this;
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
