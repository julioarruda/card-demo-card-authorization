// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.authorization;

import static com.example.demo.authorization.AuthorizationAcceptanceTest.REPLY_TO;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.TIME;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.allDetails;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.cleanDatabase;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.errorLogs;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.errorLogsAt;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.message;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.reply;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.req;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.summary;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.authorization.support.CycleCallJournal;
import com.example.demo.authorization.support.CycleCallJournal.Call;
import com.example.demo.authorization.support.FakeAuthorizationReplySender;
import com.example.demo.authorization.support.FakeAuthorizationStoreAccess;
import com.example.demo.authorization.support.FakeMasterDataClient;
import com.example.demo.authorization.support.FakeRequestQueueConnector;
import com.example.demo.authorization.support.FakeRequestQueueConnector.FakeConnection;
import com.example.demo.authorization.support.FakeRequestQueueConnector.ScriptedRead;
import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.AuthorizationCycleResultDto;
import com.example.demo.dto.CycleTriggerDto;
import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.enums.CycleEndReason;
import com.example.demo.messaging.JmsRequestQueueConnector;
import com.example.demo.repository.JpaAuthorizationStoreAccess;
import com.example.demo.service.AuthorizationCycleLauncher;
import com.example.demo.service.AuthorizationCycleService;
import com.example.demo.service.RequestQueueConnection;
import com.example.demo.service.RequestQueueException;
import com.example.demo.service.StoreAccessException;
import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.ExceptionListener;
import jakarta.jms.InvalidDestinationException;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.Queue;
import jakarta.jms.QueueBrowser;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.AutowireCapableBeanFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 002-ciclo-de-processamento-de-requisicoes-de-autorizacao (AC-1 a AC-22): o ciclo
 * de processamento das solicitações de autorização.
 *
 * <p>Três tipos de teste (plano, "Test strategy"):
 * <ul>
 *   <li><b>Ciclo</b>: {@link AuthorizationCycleService#runCycle(CycleTriggerDto)} chamado direto, na thread do
 *       teste, sobre o substituto em memória da fila ({@link FakeRequestQueueConnector}), o substituto do acesso ao
 *       banco de autorizações ({@link FakeAuthorizationStoreAccess}, que delega ao {@link JpaAuthorizationStoreAccess}
 *       real) e os substitutos da 001 ({@link FakeMasterDataClient}, {@link FakeAuthorizationReplySender});
 *   <li><b>Lançador</b>: {@link AuthorizationCycleLauncher} iniciado e parado pelo teste, com
 *       {@code authorization.trigger-check-interval-ms=100} e {@code authorization.max-concurrent-cycles=1};
 *   <li><b>Adaptador</b>: {@link JmsRequestQueueConnector} sobre mocks da API JMS (Mockito), sem broker real.
 * </ul>
 *
 * <p>A espera de 5 s não é real (plano, D-15): o substituto da fila registra a espera pedida em cada leitura e
 * simula a chegada em 4 s. A ordem das chamadas fica no {@link CycleCallJournal}. Os registros de erro são lidos
 * da tabela {@code error_log}; o resumo e o detalhe, das tabelas da 001. Só números de cartão fictícios
 * (prefixo 999).
 */
@SpringBootTest(properties = {
        "authorization.trigger-check-interval-ms=100",
        "authorization.max-concurrent-cycles=1"
})
@ActiveProfiles("test")
@Import(AuthorizationCycleAcceptanceTest.CycleTestConfiguration.class)
class AuthorizationCycleAcceptanceTest {

    /** Substitutos das portas (todos {@code @Primary}) e a única {@link ConnectionFactory} do contexto (um mock). */
    @TestConfiguration(proxyBeanMethods = false)
    static class CycleTestConfiguration {

        @Bean
        CycleCallJournal cycleCallJournal() {
            return new CycleCallJournal();
        }

        @Bean
        @Primary
        FakeMasterDataClient fakeMasterDataClient() {
            return new FakeMasterDataClient();
        }

        @Bean
        @Primary
        FakeAuthorizationReplySender fakeAuthorizationReplySender() {
            return new FakeAuthorizationReplySender();
        }

        @Bean
        @Primary
        FakeRequestQueueConnector fakeRequestQueueConnector(CycleCallJournal journal) {
            return new FakeRequestQueueConnector(journal);
        }

        @Bean
        @Primary
        FakeAuthorizationStoreAccess fakeAuthorizationStoreAccess(JpaAuthorizationStoreAccess realAccess,
                CycleCallJournal journal) {
            return new FakeAuthorizationStoreAccess(realAccess, journal);
        }

        @Bean
        @Primary
        ConnectionFactory connectionFactory() {
            return Mockito.mock(ConnectionFactory.class);
        }
    }

    private static final Duration FIVE_SECONDS = Duration.ofSeconds(5);
    private static final Duration WAIT = Duration.ofSeconds(20);
    private static final Duration LONG_WAIT = Duration.ofSeconds(180);

    @Autowired
    AuthorizationCycleService cycleService;

    @Autowired
    AuthorizationCycleLauncher launcher;

    @Autowired
    AuthorizationProperties properties;

    @Autowired
    FakeRequestQueueConnector connector;

    @Autowired
    FakeAuthorizationStoreAccess storeAccess;

    @Autowired
    FakeMasterDataClient masterData;

    @Autowired
    FakeAuthorizationReplySender replySender;

    @Autowired
    CycleCallJournal journal;

    @Autowired
    ConnectionFactory connectionFactory;

    @Autowired
    AutowireCapableBeanFactory beanFactory;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        cleanDatabase(jdbc);
        masterData.reset();
        replySender.reset();
        connector.reset();
        storeAccess.reset();
        journal.clear();
        Mockito.reset(connectionFactory);
        replySender.beforeEachSend(() -> journal.record(Call.SEND));
    }

    @AfterEach
    void releaseResources() {
        try {
            if (launcher.isRunning()) {
                launcher.stop();
            }
        } catch (RuntimeException ignored) {
            // a parada do lançador não é o que se verifica aqui
        }
        storeAccess.releaseLeftoverOnCurrentThread();
    }

    // =================================================================== US-1

    /**
     * AC-1 (US-1) Dado um ciclo iniciado com 3 solicitações válidas na fila de requisição, quando o ciclo as
     * processa, então cada uma é decidida e registrada conforme a spec 001 e recebe uma resposta, e elas são
     * processadas uma de cada vez: a solicitação seguinte só é lida depois de a anterior ter sua resposta enviada e
     * seu trabalho confirmado como uma unidade própria.
     */
    @Test
    @DisplayName("AC-1 três solicitações, uma de cada vez, confirmadas antes da leitura seguinte")
    void test_ac1_tres_solicitacoes_uma_de_cada_vez_confirmadas_antes_da_leitura_seguinte() {
        // Dado
        String queue = "AUTH.REQUEST.AC1";
        List<Seeded> requests = seedApprovable(1, 3);
        enqueueAll(queue, requests);
        Map<String, Seeded> byCorrelation = byCorrelation(requests);
        List<String> violations = new CopyOnWriteArrayList<>();
        connector.beforeEachRead(event -> {
            for (InboundAuthorizationMessageDto previous : event.connection().delivered()) {
                Seeded seeded = byCorrelation.get(previous.getCorrelationId());
                int committedDetails = onAnotherThread(() -> jdbc.queryForObject(
                        "SELECT COUNT(*) FROM pending_authorization_detail WHERE transaction_id = ?", Integer.class,
                        seeded.txId()));
                if (committedDetails != 1) {
                    violations.add("leitura " + event.readNumber() + ": detalhe de " + seeded.txId()
                            + " não confirmado antes da leitura");
                }
                boolean replied = replySender.sent().stream()
                        .anyMatch(r -> previous.getCorrelationId().equals(r.correlationId()));
                if (!replied) {
                    violations.add("leitura " + event.readNumber() + ": resposta de " + seeded.txId()
                            + " não enviada antes da leitura");
                }
            }
        });

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então: decididas, registradas e respondidas
        assertThat(result.getRequestsRead()).isEqualTo(3);
        for (Seeded seeded : requests) {
            assertThat(replyBodyFor(seeded)).isEqualTo(reply(seeded.card(), seeded.txId(), TIME, "00", "0000", "10.00"));
            List<Map<String, Object>> details = allDetails(jdbc, seeded.account());
            assertThat(details).as("detalhe de " + seeded.txId()).hasSize(1);
            assertThat(details.get(0).get("auth_response_code")).isEqualTo("00");
            assertThat(summary(jdbc, seeded.account())).as("resumo de " + seeded.txId()).isNotNull();
        }
        // Então: uma de cada vez, cada uma confirmada e respondida antes da leitura seguinte
        assertThat(violations).isEmpty();
        assertThat(journal.callsAmong(Call.RECEIVE, Call.DELIVER, Call.SEND)).containsExactly(
                Call.RECEIVE, Call.DELIVER, Call.SEND,
                Call.RECEIVE, Call.DELIVER, Call.SEND,
                Call.RECEIVE, Call.DELIVER, Call.SEND,
                Call.RECEIVE);
    }

    /**
     * AC-2 (US-1) Dado um ciclo com duas solicitações que indicam destinos de resposta diferentes, quando o ciclo as
     * processa, então a resposta de cada uma vai ao destino indicado por ela, com o identificador de correlação
     * dela, como em 001 AC-5.
     */
    @Test
    @DisplayName("AC-2 resposta no destino e com a correlação de cada solicitação")
    void test_ac2_resposta_no_destino_e_com_a_correlacao_de_cada_solicitacao() {
        // Dado
        String queue = "AUTH.REQUEST.AC2";
        Seeded first = seedRequest(2, 1, "10.00");
        Seeded second = seedRequest(2, 2, "10.00");
        first.message().setReplyTo("AUTH.REPLY.AC2.A");
        first.message().setCorrelationId("CORR-AC2-A");
        second.message().setReplyTo("AUTH.REPLY.AC2.B");
        second.message().setCorrelationId("CORR-AC2-B");
        enqueueAll(queue, List.of(first, second));

        // Quando
        cycleService.runCycle(trigger(queue));

        // Então
        List<FakeAuthorizationReplySender.SentReply> sent = replySender.sent();
        assertThat(sent).hasSize(2);
        assertThat(sent).contains(
                new FakeAuthorizationReplySender.SentReply("AUTH.REPLY.AC2.A", "CORR-AC2-A",
                        reply(first.card(), first.txId(), TIME, "00", "0000", "10.00")),
                new FakeAuthorizationReplySender.SentReply("AUTH.REPLY.AC2.B", "CORR-AC2-B",
                        reply(second.card(), second.txId(), TIME, "00", "0000", "10.00")));
    }

    /**
     * AC-16 (US-1) Dado que nenhum ciclo está em andamento e a fila de requisição está vazia, quando uma solicitação
     * chega à fila, então um ciclo é iniciado por essa chegada e a lê e responde; enquanto a fila permanece vazia e
     * nenhuma solicitação chega, nenhum ciclo é iniciado.
     */
    @Test
    @DisplayName("AC-16 a chegada inicia um ciclo e a fila vazia não inicia")
    void test_ac16_chegada_inicia_ciclo_e_fila_vazia_nao_inicia() throws Exception {
        // Dado: o lançador ligado e a fila monitorada vazia
        String queue = properties.getRequestQueue();
        launcher.start();
        waitUntil(() -> connector.hasPendingCalls() >= 3, WAIT, "verificações do gatilho com a fila vazia");
        assertThat(connector.openCalls()).as("nenhum ciclo com a fila vazia").isZero();
        assertThat(connector.checkedQueueNames()).allMatch(queue::equals);

        // Quando: chega uma solicitação
        Seeded arrived = seedRequest(16, 1, "10.00");
        connector.enqueue(queue, arrived.message());

        // Então: um ciclo é iniciado, lê e responde
        waitUntil(() -> replySender.sent().size() == 1, WAIT, "resposta da solicitação que chegou");
        waitUntil(() -> connector.connections().size() == 1 && connector.connections().get(0).isClosed(), WAIT,
                "fim do ciclo");
        assertThat(connector.openedQueueNames()).containsExactly(queue);
        assertThat(replyBodyFor(arrived)).isEqualTo(reply(arrived.card(), arrived.txId(), TIME, "00", "0000", "10.00"));

        // Então: com a fila de novo vazia, as verificações seguem e nenhum outro ciclo é iniciado
        int checks = connector.hasPendingCalls();
        waitUntil(() -> connector.hasPendingCalls() >= checks + 3, WAIT, "verificações com a fila de novo vazia");
        assertThat(connector.openCalls()).as("nenhum ciclo novo com a fila vazia").isEqualTo(1);
    }

    /**
     * AC-16 (US-1), adaptador JMS: a verificação de que há solicitações na fila, que faz o papel do gatilho, olha a
     * fila sem consumir nenhuma solicitação.
     */
    @Test
    @DisplayName("AC-16 adaptador JMS verifica pendências sem consumir")
    void test_ac16_adaptador_jms_verifica_pendencias_sem_consumir() throws Exception {
        // Dado
        String queue = "AUTH.REQUEST.AC16";
        JmsMocks jms = stubJms(queue);
        List<Message> pending = new CopyOnWriteArrayList<>(List.of(jms.textMessage()));
        when(jms.browser().getEnumeration()).thenAnswer(inv -> Collections.enumeration(new ArrayList<>(pending)));
        JmsRequestQueueConnector adapter = beanFactory.createBean(JmsRequestQueueConnector.class);
        try {
            // Quando / Então: com uma solicitação na fila
            assertThat(adapter.hasPendingRequests(queue)).isTrue();

            // Quando / Então: com a fila vazia
            pending.clear();
            assertThat(adapter.hasPendingRequests(queue)).isFalse();

            // Então: olhou a fila do nome dado, sem consumir
            assertThat(firstArguments(jms.session(), "createBrowser")).as("navegador na fila dada")
                    .isNotEmpty().allMatch(arg -> arg == jms.queue(queue));
            assertThat(invocations(jms.session(), "createConsumer")).as("nenhum consumidor").isEmpty();
            assertThat(invocations(jms.session(), "createDurableConsumer")).isEmpty();
            assertThat(invocations(jms.session(), "createSharedConsumer")).isEmpty();
            assertThat(invocations(jms.consumer(), "receive")).as("nenhuma leitura").isEmpty();
            assertThat(invocations(jms.consumer(), "receiveNoWait")).isEmpty();
        } finally {
            beanFactory.destroyBean(adapter);
        }
    }

    /**
     * AC-16 (US-1), adaptador JMS: ao chegar solicitação, um ciclo é iniciado (BR-10) também depois de uma queda da
     * conexão com o broker. Quando o provedor avisa a queda pelo {@link ExceptionListener} da conexão compartilhada,
     * a conexão antiga é fechada e a abertura seguinte da fila cria uma conexão nova, onde abre a sessão e o
     * consumidor do ciclo (revisão R-2).
     */
    @Test
    @DisplayName("AC-16 adaptador JMS reconecta depois da queda da conexão")
    void test_ac16_adaptador_jms_reconecta_depois_da_queda_da_conexao() throws Exception {
        // Dado: uma primeira conexão (a dos mocks padrão) e uma segunda, para depois da queda
        String queue = "AUTH.REQUEST.AC16.RECONEXAO";
        JmsMocks jms = stubJms(queue);
        Connection newConnection = mock(Connection.class);
        Session newSession = mock(Session.class);
        MessageConsumer newConsumer = mock(MessageConsumer.class);
        Mockito.doReturn(jms.connection(), newConnection).when(connectionFactory).createConnection();
        Mockito.doReturn(jms.connection(), newConnection).when(connectionFactory).createConnection(any(), any());
        when(newConnection.createSession(anyBoolean(), anyInt())).thenReturn(newSession);
        when(newConnection.createSession(anyInt())).thenReturn(newSession);
        when(newConnection.createSession()).thenReturn(newSession);
        when(newSession.createQueue(anyString())).thenAnswer(inv -> jms.queue(queue));
        when(newSession.createConsumer(any())).thenReturn(newConsumer);
        when(newSession.createConsumer(any(), any())).thenReturn(newConsumer);
        when(newSession.createConsumer(any(), any(), anyBoolean())).thenReturn(newConsumer);
        JmsRequestQueueConnector adapter = beanFactory.createBean(JmsRequestQueueConnector.class);
        try {
            adapter.open(queue).close();
            ArgumentCaptor<ExceptionListener> listener = ArgumentCaptor.forClass(ExceptionListener.class);
            verify(jms.connection(), atLeastOnce()).setExceptionListener(listener.capture());
            assertThat(listener.getValue()).as("ouvinte de queda registrado na conexão compartilhada").isNotNull();

            // Quando: o provedor avisa a queda da conexão
            listener.getValue().onException(new JMSException("conexão com o broker perdida", "JMSWMQ2009"));

            // Então: a conexão antiga é fechada
            verify(jms.connection()).close();

            // Quando: o ciclo seguinte abre a fila
            adapter.open(queue).close();

            // Então: uma conexão nova é criada e a sessão e o consumidor do ciclo são abertos nela
            assertThat(invocations(connectionFactory, "createConnection")).as("conexão nova depois da queda")
                    .hasSize(2);
            assertThat(invocations(jms.connection(), "createSession")).as("conexão antiga não é mais usada")
                    .hasSize(1);
            assertThat(invocations(newConnection, "createSession")).as("sessão do ciclo na conexão nova")
                    .hasSize(1);
            assertThat(invocations(newConnection, "start")).as("conexão nova iniciada").hasSize(1);
            assertThat(firstArguments(newSession, "createConsumer")).as("consumidor na fila, pela conexão nova")
                    .isNotEmpty().allMatch(arg -> arg == jms.queue(queue));
            verify(newConnection, never()).close();
        } finally {
            beanFactory.destroyBean(adapter);
        }
    }

    // =================================================================== US-2

    /**
     * AC-3 (US-2) Dado que há 600 solicitações na fila de requisição quando o ciclo inicia, quando o ciclo processa,
     * então ele lê e processa exatamente 500, não lê a 501ª, fecha a fila e encerra o acesso ao banco de
     * autorizações; as 100 restantes não são lidas nem respondidas por este ciclo e, como ainda há solicitações na
     * fila ao fim dele, um novo ciclo é iniciado e as processa.
     */
    @Test
    @DisplayName("AC-3 seiscentas na fila: o ciclo lê 500 e um novo ciclo lê as 100")
    void test_ac3_seiscentas_na_fila_ciclo_le_500_e_novo_ciclo_le_as_100() throws Exception {
        // Dado
        String queue = properties.getRequestQueue();
        List<Seeded> requests = seedApprovable(3, 600);
        enqueueAll(queue, requests);

        // Quando
        launcher.start();

        // Então
        waitUntil(() -> replySender.sent().size() == 600, LONG_WAIT, "600 respostas");
        waitUntil(() -> connector.connections().size() >= 2 && connector.connections().get(1).isClosed(), WAIT,
                "fim do segundo ciclo");
        FakeConnection first = connector.connections().get(0);
        FakeConnection second = connector.connections().get(1);

        assertThat(first.queueName()).isEqualTo(queue);
        assertThat(first.deliveries()).as("o primeiro ciclo processa exatamente 500").isEqualTo(500);
        assertThat(first.reads()).as("nenhuma leitura depois da 500ª: a 501ª não é lida").isEqualTo(500);
        assertThat(first.isClosed()).as("o primeiro ciclo fecha a fila").isTrue();
        assertThat(first.pendingAtClose()).as("as 100 restantes ficam na fila").isEqualTo(100);
        assertThat(correlations(first.delivered())).isEqualTo(correlationsOf(requests.subList(0, 500)));

        List<CycleCallJournal.Entry> entries = journal.entries();
        int firstClose = indexOf(entries, Call.CLOSE, "c1", 0);
        int firstTerminate = indexOf(entries, Call.TERMINATE, null, firstClose);
        int secondOpen = indexOf(entries, Call.OPEN, null, indexOf(entries, Call.OPEN, null, 0) + 1);
        assertThat(firstClose).as("fechamento da fila do primeiro ciclo").isGreaterThanOrEqualTo(0);
        assertThat(firstTerminate).as("acesso encerrado depois de fechar a fila").isGreaterThan(firstClose);
        assertThat(secondOpen).as("o novo ciclo começa depois do fim do primeiro").isGreaterThan(firstTerminate);

        assertThat(second.queueName()).isEqualTo(queue);
        assertThat(correlations(second.delivered())).as("o novo ciclo processa as 100 restantes")
                .isEqualTo(correlationsOf(requests.subList(500, 600)));
        assertThat(connector.pending(queue)).isZero();
        assertThat(replySender.sent().stream().map(FakeAuthorizationReplySender.SentReply::correlationId)
                .collect(Collectors.toSet())).as("cada solicitação respondida uma vez").hasSize(600);
    }

    /**
     * AC-4 (US-2) Dado um ciclo que já processou 120 solicitações e uma fila que ficou vazia, quando a leitura
     * seguinte espera 5 segundos sem que chegue solicitação, então o ciclo termina (fecha a fila e encerra o acesso
     * ao banco de autorizações) e nenhum registro de erro é gravado pela falta de solicitação.
     */
    @Test
    @DisplayName("AC-4 fila vazia depois de 120: termina sem registro de erro")
    void test_ac4_fila_vazia_depois_de_120_termina_sem_registro_de_erro() {
        // Dado
        String queue = "AUTH.REQUEST.AC4";
        enqueueAll(queue, seedApprovable(4, 120));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.deliveries()).isEqualTo(120);
        assertThat(connection.reads()).as("120 leituras com solicitação e uma sem").isEqualTo(121);
        assertThat(connection.outcomes().get(120)).isEqualTo("EMPTY");
        assertThat(connection.requestedWaits().get(120)).as("a leitura seguinte espera 5 s").isEqualTo(FIVE_SECONDS);
        assertThat(result.getRequestsRead()).isEqualTo(120);
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.NO_REQUEST_AVAILABLE);
        assertCycleEndedClosingQueueThenTerminatingAccess(connection);
        assertThat(errorLogs(jdbc)).as("nenhum registro de erro pela falta de solicitação").isEmpty();
    }

    /**
     * AC-5 (US-2) Dado um ciclo esperando por uma solicitação com a fila vazia, quando uma solicitação chega 4
     * segundos depois do início da espera, então ela é lida e processada no mesmo ciclo, e a leitura seguinte volta
     * a esperar até 5 segundos.
     */
    @Test
    @DisplayName("AC-5 solicitação que chega em 4 s é lida e a espera volta a 5 s")
    void test_ac5_solicitacao_em_4s_e_lida_e_a_espera_volta_a_5s() {
        // Dado: a fila vazia e uma solicitação que chega 4 s depois do início da primeira espera
        String queue = "AUTH.REQUEST.AC5";
        Seeded late = seedRequest(5, 1, "10.00");
        connector.scriptRead(1, ScriptedRead.arrivalAfter(Duration.ofSeconds(4), late.message()));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.delivered()).as("lida no mesmo ciclo").containsExactly(late.message());
        assertThat(replyBodyFor(late)).isEqualTo(reply(late.card(), late.txId(), TIME, "00", "0000", "10.00"));
        assertThat(allDetails(jdbc, late.account())).as("processada").hasSize(1);
        assertThat(connection.requestedWaits()).as("cada leitura espera até 5 s").containsExactly(FIVE_SECONDS,
                FIVE_SECONDS);
        assertThat(result.getRequestsRead()).isEqualTo(1);
    }

    /**
     * AC-5 (US-2), adaptador JMS: cada leitura espera até 5 segundos (5 000 ms) por uma solicitação, e a leitura
     * seguinte volta a esperar 5 000 ms.
     */
    @Test
    @DisplayName("AC-5 adaptador JMS lê com espera de 5000 ms")
    void test_ac5_adaptador_jms_le_com_espera_de_5000_ms() throws Exception {
        // Dado
        String queue = "AUTH.REQUEST.AC5.JMS";
        JmsMocks jms = stubJms(queue);
        Queue replyQueue = mock(Queue.class);
        when(replyQueue.getQueueName()).thenReturn("AUTH.REPLY.AC5.JMS");
        String body = req("9990050000000001", "10.00").txId("TX-AC5-JMS").body();
        when(jms.textMessage().getText()).thenReturn(body);
        when(jms.textMessage().getJMSReplyTo()).thenReturn(replyQueue);
        when(jms.textMessage().getJMSCorrelationID()).thenReturn("CORR-AC5-JMS");
        when(jms.consumer().receive(anyLong())).thenReturn(jms.textMessage()).thenReturn(null);
        JmsRequestQueueConnector adapter = beanFactory.createBean(JmsRequestQueueConnector.class);
        try {
            RequestQueueConnection connection = adapter.open(queue);

            // Quando
            Optional<InboundAuthorizationMessageDto> first = connection.receive(FIVE_SECONDS);
            Optional<InboundAuthorizationMessageDto> second = connection.receive(FIVE_SECONDS);
            connection.close();

            // Então
            assertThat(first).isPresent();
            assertThat(first.get().getBody()).isEqualTo(body);
            assertThat(first.get().getReplyTo()).isEqualTo("AUTH.REPLY.AC5.JMS");
            assertThat(first.get().getCorrelationId()).isEqualTo("CORR-AC5-JMS");
            assertThat(second).as("sem solicitação na espera: vazio, não é erro").isEmpty();
            verify(jms.consumer(), times(2)).receive(5000L);
            verify(jms.consumer(), never()).receive();
            verify(jms.consumer(), never()).receiveNoWait();
        } finally {
            beanFactory.destroyBean(adapter);
        }
    }

    /**
     * AC-6 (US-2) Dado um ciclo iniciado cuja fila de requisição está vazia quando ele vai ler a primeira
     * solicitação (por exemplo, porque outro ciclo já leu as solicitações que chegaram), quando 5 segundos passam
     * sem que chegue solicitação, então o ciclo termina sem processar nenhuma solicitação, fecha a fila, encerra o
     * acesso ao banco de autorizações e não grava registro de erro.
     */
    @Test
    @DisplayName("AC-6 fila vazia na primeira leitura: termina sem processar")
    void test_ac6_fila_vazia_na_primeira_leitura_termina_sem_processar() {
        // Dado
        String queue = "AUTH.REQUEST.AC6";

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.reads()).isEqualTo(1);
        assertThat(connection.requestedWaits()).containsExactly(FIVE_SECONDS);
        assertThat(connection.deliveries()).isZero();
        assertThat(result.getRequestsRead()).isZero();
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.NO_REQUEST_AVAILABLE);
        assertThat(replySender.attempts()).isZero();
        assertCycleEndedClosingQueueThenTerminatingAccess(connection);
        assertThat(errorLogs(jdbc)).isEmpty();
    }

    /**
     * AC-7 (US-2) Dado dois ciclos em andamento ao mesmo tempo na mesma fila de requisição, que tem 800
     * solicitações, quando os dois processam, então cada solicitação é lida por um único ciclo e respondida uma
     * única vez, e nenhum dos dois ciclos processa mais de 500 solicitações.
     */
    @Test
    @DisplayName("AC-7 dois ciclos simultâneos: cada solicitação lida uma vez")
    void test_ac7_dois_ciclos_simultaneos_cada_solicitacao_lida_uma_vez() throws Exception {
        // Dado
        String queue = "AUTH.REQUEST.AC7";
        List<Seeded> requests = seedApprovable(7, 800);
        enqueueAll(queue, requests);
        CountDownLatch bothReading = new CountDownLatch(2);
        connector.beforeEachRead(event -> {
            if (event.readNumber() == 1) {
                bothReading.countDown();
                awaitQuietly(bothReading, WAIT);
            }
        });

        // Quando: dois ciclos ao mesmo tempo na mesma fila
        ExecutorService pool = Executors.newFixedThreadPool(2);
        List<AuthorizationCycleResultDto> results = new ArrayList<>();
        try {
            Future<AuthorizationCycleResultDto> a = pool.submit(() -> cycleService.runCycle(trigger(queue)));
            Future<AuthorizationCycleResultDto> b = pool.submit(() -> cycleService.runCycle(trigger(queue)));
            results.add(getUnwrapped(a));
            results.add(getUnwrapped(b));
        } finally {
            pool.shutdownNow();
        }

        // Então
        List<FakeConnection> connections = connector.connections();
        assertThat(connections).as("uma conexão por ciclo").hasSize(2);
        assertThat(connections).allSatisfy(c -> assertThat(c.deliveries()).isLessThanOrEqualTo(500));
        assertThat(results).allSatisfy(r -> assertThat(r.getRequestsRead()).isLessThanOrEqualTo(500));
        List<String> read = correlations(connector.allDelivered());
        assertThat(read).as("cada solicitação lida por um único ciclo").hasSize(800).doesNotHaveDuplicates();
        assertThat(new HashSet<>(read)).isEqualTo(new HashSet<>(correlationsOf(requests)));
        List<String> replied = replySender.sent().stream().map(FakeAuthorizationReplySender.SentReply::correlationId)
                .toList();
        assertThat(replied).as("cada solicitação respondida uma única vez").hasSize(800).doesNotHaveDuplicates();
        assertThat(connector.pending(queue)).isZero();
    }

    /**
     * AC-17 (US-2) Dado que há 600 solicitações na fila de requisição quando o ciclo inicia e que, entre as 500
     * primeiras, uma é aprovada, uma é recusada, uma é inválida e rejeitada, uma tem falha de consulta (C001) e uma
     * tem falha de envio da resposta (M004), quando o ciclo processa, então todas essas contam para o limite: o
     * ciclo lê exatamente 500 solicitações, não lê a 501ª e termina.
     */
    @Test
    @DisplayName("AC-17 todo resultado conta para o limite de 500")
    void test_ac17_todo_resultado_conta_para_o_limite_de_500() {
        // Dado: 1ª aprovada, 2ª recusada (4100), 3ª inválida (A004), 4ª com falha C001, 5ª com falha M004
        String queue = "AUTH.REQUEST.AC17";
        List<Seeded> requests = new ArrayList<>();
        requests.add(seedRequest(17, 1, "10.00"));
        requests.add(seedRequest(17, 2, "9000.00"));
        requests.add(seedRequest(17, 3, "ABC"));
        for (int i = 4; i <= 600; i++) {
            requests.add(seedRequest(17, i, "10.00"));
        }
        enqueueAll(queue, requests);
        connector.onEachDelivery(event -> {
            switch (event.deliveryNumber()) {
                case 4 -> masterData.failLookupCardXref();
                case 5 -> {
                    masterData.clearFailures();
                    replySender.failSends();
                }
                case 6 -> replySender.allowSends();
                default -> {
                    // demais solicitações sem falha simulada
                }
            }
        });

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então: os cinco resultados aconteceram
        assertThat(replyBodyFor(requests.get(0)))
                .isEqualTo(reply(requests.get(0).card(), requests.get(0).txId(), TIME, "00", "0000", "10.00"));
        assertThat(replyBodyFor(requests.get(1)))
                .isEqualTo(reply(requests.get(1).card(), requests.get(1).txId(), TIME, "05", "4100", "0.00"));
        assertThat(errorLogsAt(jdbc, "A004")).as("inválida rejeitada").hasSize(1);
        assertThat(errorLogsAt(jdbc, "C001")).as("falha de consulta").hasSize(1);
        assertThat(errorLogsAt(jdbc, "M004")).as("falha de envio da resposta").hasSize(1);

        // Então: todas contam; lê exatamente 500 e não lê a 501ª
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.deliveries()).isEqualTo(500);
        assertThat(connection.reads()).as("nenhuma leitura depois da 500ª").isEqualTo(500);
        assertThat(connector.pending(queue)).isEqualTo(100);
        assertThat(result.getRequestsRead()).isEqualTo(500);
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.REQUEST_LIMIT);
        assertThat(connection.isClosed()).isTrue();
    }

    /**
     * AC-18 (US-2) Dado um ciclo que já leu 499 solicitações e uma fila com mais solicitações, quando a leitura
     * seguinte falha por motivo diferente da falta de solicitação, sem trazer solicitação, e a leitura depois dela
     * traz uma solicitação, então é gravado o erro crítico M003 "FAILED TO READ REQUEST MQ" como em 001 AC-37, essa
     * falha isolada, abaixo das 3 falhas seguidas que terminam o ciclo, não conta para o limite nem termina o
     * ciclo, e o ciclo lê e processa mais uma solicitação, a 500ª, antes de terminar pelo limite.
     */
    @Test
    @DisplayName("AC-18 falha isolada de leitura não conta e o ciclo lê a 500ª")
    void test_ac18_falha_isolada_de_leitura_nao_conta_e_ciclo_le_a_500a() {
        // Dado
        String queue = "AUTH.REQUEST.AC18";
        List<Seeded> requests = seedApprovable(18, 501);
        enqueueAll(queue, requests);
        connector.scriptRead(500, ScriptedRead.failure("2", "2009"));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        Map<String, Object> critical = singleErrorLog("M003");
        assertErrorRecord(critical, "CRITICAL", "MQ", "FAILED TO READ REQUEST MQ");
        assertThat(critical.get("error_code_1")).isEqualTo("2");
        assertThat(critical.get("error_code_2")).isEqualTo("2009");
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.outcomes().get(499)).as("a leitura depois de 499 falha").isEqualTo("FAILURE");
        assertThat(connection.reads()).as("499 + a falha + a 500ª, e nenhuma outra").isEqualTo(501);
        assertThat(connection.deliveries()).isEqualTo(500);
        assertThat(connection.delivered().get(499).getCorrelationId())
                .isEqualTo(requests.get(499).message().getCorrelationId());
        assertThat(replySender.sent()).as("a 500ª processada").anyMatch(
                r -> r.correlationId().equals(requests.get(499).message().getCorrelationId()));
        assertThat(result.getRequestsRead()).isEqualTo(500);
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.REQUEST_LIMIT);
        assertThat(connector.pending(queue)).isEqualTo(1);
    }

    /**
     * AC-21 (US-2) Dado um ciclo que já confirmou 40 solicitações e uma fila com mais solicitações, quando as 3
     * leituras seguintes falham por motivo diferente da falta de solicitação, sem trazer solicitação, então cada uma
     * dessas 3 falhas grava o erro crítico M003 "FAILED TO READ REQUEST MQ" como em 001 AC-37, nenhuma delas conta
     * para o limite de 500, o ciclo não faz uma 4ª leitura e termina depois da 3ª falha: fecha a fila de requisição
     * e encerra o acesso ao banco de autorizações como em AC-11; as solicitações não lidas permanecem na fila, e o
     * resumo, o detalhe e as respostas das 40 solicitações já confirmadas permanecem inalterados.
     */
    @Test
    @DisplayName("AC-21 três falhas de leitura seguidas terminam o ciclo")
    void test_ac21_tres_falhas_de_leitura_seguidas_terminam_o_ciclo() {
        // Dado
        String queue = "AUTH.REQUEST.AC21";
        enqueueAll(queue, seedApprovable(21, 45));
        connector.scriptRead(41, ScriptedRead.failure("2", "2009"));
        connector.scriptRead(42, ScriptedRead.failure("2", "2009"));
        connector.scriptRead(43, ScriptedRead.failure("2", "2009"));
        AtomicReference<Snapshot> confirmed = new AtomicReference<>();
        connector.beforeEachRead(event -> {
            if (event.readNumber() == 41) {
                confirmed.set(snapshot());
            }
        });

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        List<Map<String, Object>> failures = errorLogsAt(jdbc, "M003");
        assertThat(failures).as("um M003 por falha").hasSize(3);
        failures.forEach(row -> assertErrorRecord(row, "CRITICAL", "MQ", "FAILED TO READ REQUEST MQ"));
        assertThat(errorLogs(jdbc)).hasSize(3);
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.reads()).as("nenhuma 4ª leitura depois das 3 falhas").isEqualTo(43);
        assertThat(result.getRequestsRead()).as("as falhas não contam para o limite").isEqualTo(40);
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.READ_FAILURES);
        assertCycleEndedClosingQueueThenTerminatingAccess(connection);
        assertThat(connector.pending(queue)).as("as não lidas permanecem na fila").isEqualTo(5);
        assertThat(confirmed.get()).as("estado confirmado antes das falhas").isNotNull();
        assertThat(snapshot()).as("resumo, detalhe e respostas das 40 inalterados").isEqualTo(confirmed.get());
        assertThat(confirmed.get().replies()).hasSize(40);
    }

    /**
     * AC-22 (US-2) Dado um ciclo cujas 2 últimas leituras falharam seguidas, sem trazer solicitação, e uma fila com
     * mais solicitações, quando a leitura seguinte traz uma solicitação, então ela é processada, a contagem de
     * falhas seguidas volta a zero e o ciclo não termina por falhas de leitura: se depois disso a leitura falha mais
     * 2 vezes seguidas e a seguinte traz uma solicitação, o ciclo continua, e ele só termina por falhas de leitura
     * depois de 3 novas falhas seguidas.
     */
    @Test
    @DisplayName("AC-22 leitura com solicitação zera as falhas seguidas")
    void test_ac22_leitura_com_solicitacao_zera_as_falhas_seguidas() {
        // Dado: S, F, F, S, F, F, S, F, F, F
        String queue = "AUTH.REQUEST.AC22";
        enqueueAll(queue, seedApprovable(22, 10));
        for (int read : new int[] {2, 3, 5, 6, 8, 9, 10}) {
            connector.scriptRead(read, ScriptedRead.failure("2", "2009"));
        }

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.outcomes()).containsExactly("MESSAGE", "FAILURE", "FAILURE", "MESSAGE", "FAILURE",
                "FAILURE", "MESSAGE", "FAILURE", "FAILURE", "FAILURE");
        assertThat(replySender.sent()).as("as solicitações depois de 2 falhas são processadas").hasSize(3);
        assertThat(errorLogsAt(jdbc, "M003")).hasSize(7);
        assertThat(result.getRequestsRead()).isEqualTo(3);
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.READ_FAILURES);
        assertThat(connector.pending(queue)).isEqualTo(7);
    }

    // =================================================================== US-3

    /**
     * AC-8 (US-3) Dado que chegaram solicitações à fila de requisição e o gatilho dessa chegada identifica a fila de
     * onde ler, quando o ciclo inicia, então ele obtém a identificação da fila e os dados de gatilho, não faz outro
     * uso dos dados de gatilho e lê as solicitações da fila identificada pelo gatilho, e não de uma fila fixa.
     */
    @Test
    @DisplayName("AC-8 lê da fila do gatilho e não da fila fixa")
    void test_ac8_le_da_fila_do_gatilho_e_nao_da_fila_fixa() {
        // Dado: uma solicitação na fila fixa da configuração e outra na fila do gatilho
        String fixedQueue = properties.getRequestQueue();
        String triggerQueue = "AUTH.REQUEST.GATILHO.AC8";
        Seeded inFixedQueue = seedRequest(8, 1, "10.00");
        Seeded inTriggerQueue = seedRequest(8, 2, "10.00");
        connector.enqueue(fixedQueue, inFixedQueue.message());
        connector.enqueue(triggerQueue, inTriggerQueue.message());
        CycleTriggerDto trigger = new CycleTriggerDto(triggerQueue, "MQTM-DADOS-DE-GATILHO-AC8");

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger);

        // Então
        assertThat(connector.openedQueueNames()).as("só a fila do gatilho").containsExactly(triggerQueue);
        assertThat(connector.singleConnection().delivered()).containsExactly(inTriggerQueue.message());
        assertThat(connector.pending(fixedQueue)).as("a fila fixa não é lida").isEqualTo(1);
        assertThat(result.getRequestsRead()).isEqualTo(1);
        List<FakeAuthorizationReplySender.SentReply> sent = replySender.sent();
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).correlationId()).isEqualTo(inTriggerQueue.message().getCorrelationId());
        assertThat(sent.get(0).replyTo()).as("dados de gatilho sem outro uso").isEqualTo(REPLY_TO);
    }

    /**
     * AC-8 (US-3), adaptador JMS: o adaptador lê da fila cujo nome vem do gatilho, e não da fila fixa da
     * configuração.
     */
    @Test
    @DisplayName("AC-8 adaptador JMS abre a fila do gatilho")
    void test_ac8_adaptador_jms_abre_a_fila_do_gatilho() throws Exception {
        // Dado
        String triggerQueue = "AUTH.REQUEST.GATILHO.AC8.JMS";
        JmsMocks jms = stubJms(triggerQueue);
        when(jms.consumer().receive(anyLong())).thenReturn(null);
        JmsRequestQueueConnector adapter = beanFactory.createBean(JmsRequestQueueConnector.class);
        try {
            // Quando
            RequestQueueConnection connection = adapter.open(triggerQueue);
            connection.receive(FIVE_SECONDS);
            connection.close();

            // Então
            verify(jms.session(), atLeastOnce()).createQueue(triggerQueue);
            verify(jms.session(), never()).createQueue(properties.getRequestQueue());
            assertThat(firstArguments(jms.session(), "createConsumer")).as("consumidor na fila do gatilho")
                    .isNotEmpty().allMatch(arg -> arg == jms.queue(triggerQueue));
        } finally {
            beanFactory.destroyBean(adapter);
        }
    }

    /**
     * AC-9 (US-3) Dado que a fila de requisição foi aberta no início do ciclo, quando o ciclo obtém o acesso ao
     * banco de autorizações com sucesso, então só depois disso a primeira solicitação é lida.
     */
    @Test
    @DisplayName("AC-9 acesso obtido depois da abertura e antes da primeira leitura")
    void test_ac9_acesso_obtido_depois_da_abertura_e_antes_da_primeira_leitura() {
        // Dado
        String queue = "AUTH.REQUEST.AC9";
        enqueueAll(queue, seedApprovable(9, 1));
        AtomicBoolean accessHeldAtFirstRead = new AtomicBoolean();
        connector.beforeEachRead(event -> {
            if (event.readNumber() == 1) {
                accessHeldAtFirstRead.set(storeAccess.hasAccessOnCurrentThread());
            }
        });

        // Quando
        cycleService.runCycle(trigger(queue));

        // Então
        assertThat(journal.callsAmong(Call.OPEN, Call.OBTAIN, Call.RECEIVE))
                .as("abrir, obter e só então ler").startsWith(Call.OPEN, Call.OBTAIN, Call.RECEIVE);
        assertThat(journal.entriesOf(Call.OBTAIN).get(0).detail()).isEqualTo("OBTAINED");
        assertThat(storeAccess.obtainCalls()).isEqualTo(1);
        assertThat(accessHeldAtFirstRead.get()).as("o acesso está obtido na primeira leitura").isTrue();
        assertThat(replySender.sent()).hasSize(1);
    }

    /**
     * AC-10 (US-3) Dado que o acesso ao banco de autorizações já consta como obtido quando o ciclo tenta obtê-lo,
     * quando o ciclo inicia, então ele encerra esse acesso e o obtém de novo uma única vez e, se a nova obtenção tem
     * sucesso, segue para a leitura das solicitações sem registro de erro.
     */
    @Test
    @DisplayName("AC-10 acesso já obtido é encerrado e obtido de novo, sem erro")
    void test_ac10_acesso_ja_obtido_e_encerrado_e_obtido_de_novo_sem_erro() {
        // Dado: o acesso real já obtido na thread que vai rodar o ciclo
        String queue = "AUTH.REQUEST.AC10";
        Seeded request = seedRequest(10, 1, "10.00");
        connector.enqueue(queue, request.message());
        storeAccess.obtain();
        journal.clear();
        storeAccess.reset();

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então: encerra, obtém de novo uma única vez e segue para a leitura
        int firstRead = journal.indexOfFirst(Call.RECEIVE);
        assertThat(firstRead).as("o ciclo segue para a leitura").isGreaterThanOrEqualTo(0);
        List<String> beforeFirstRead = journal.entries().subList(0, firstRead).stream()
                .filter(e -> e.call() == Call.OBTAIN || e.call() == Call.TERMINATE)
                .map(e -> e.call() + ":" + e.detail()).toList();
        assertThat(beforeFirstRead).containsExactly("OBTAIN:ALREADY_OBTAINED", "TERMINATE:OK", "OBTAIN:OBTAINED");
        assertThat(storeAccess.obtainCalls()).as("obtido de novo uma única vez").isEqualTo(2);
        assertThat(replyBodyFor(request)).isEqualTo(reply(request.card(), request.txId(), TIME, "00", "0000", "10.00"));
        assertThat(result.getRequestsRead()).isEqualTo(1);
        assertThat(errorLogs(jdbc)).as("sem registro de erro").isEmpty();
    }

    /**
     * AC-11 (US-3) Dado um ciclo que obteve o acesso ao banco de autorizações e terminou, pelo limite de 500, pela
     * falta de solicitação em 5 segundos ou pelas 3 falhas de leitura seguidas de AC-21, quando ele termina, então a
     * fila de requisição é fechada e o acesso ao banco de autorizações é encerrado (a falha desse encerramento segue
     * AC-20), e o resumo, o detalhe e as respostas das solicitações já confirmadas no ciclo permanecem inalterados.
     */
    @ParameterizedTest(name = "AC-11 término por {0}")
    @ValueSource(strings = {"limite", "sem-solicitacao", "tres-falhas"})
    @DisplayName("AC-11 o fim do ciclo fecha a fila e encerra o acesso")
    void test_ac11_fim_do_ciclo_fecha_a_fila_e_encerra_o_acesso(String ending) {
        // Dado
        String queue = "AUTH.REQUEST.AC11";
        int expectedRead;
        CycleEndReason expectedReason;
        switch (ending) {
            case "limite" -> {
                enqueueAll(queue, seedApprovable(11, 501));
                expectedRead = 500;
                expectedReason = CycleEndReason.REQUEST_LIMIT;
            }
            case "sem-solicitacao" -> {
                enqueueAll(queue, seedApprovable(11, 3));
                expectedRead = 3;
                expectedReason = CycleEndReason.NO_REQUEST_AVAILABLE;
            }
            default -> {
                enqueueAll(queue, seedApprovable(11, 6));
                connector.scriptRead(4, ScriptedRead.failure("2", "2009"));
                connector.scriptRead(5, ScriptedRead.failure("2", "2009"));
                connector.scriptRead(6, ScriptedRead.failure("2", "2009"));
                expectedRead = 3;
                expectedReason = CycleEndReason.READ_FAILURES;
            }
        }
        AtomicReference<Snapshot> atClose = new AtomicReference<>();
        connector.beforeEachClose(connection -> atClose.set(snapshot()));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        assertThat(result.getEndReason()).isEqualTo(expectedReason);
        assertThat(result.getRequestsRead()).isEqualTo(expectedRead);
        FakeConnection connection = connector.singleConnection();
        assertCycleEndedClosingQueueThenTerminatingAccess(connection);
        assertThat(atClose.get()).as("estado confirmado ao fechar a fila").isNotNull();
        assertThat(atClose.get().replies()).hasSize(expectedRead);
        assertThat(snapshot()).as("resumo, detalhe e respostas inalterados").isEqualTo(atClose.get());
    }

    /**
     * AC-12 (US-3) Dado que o fechamento da fila de requisição falha ao fim do ciclo, quando o ciclo termina, então
     * é gravado o aviso M005 "FAILED TO CLOSE REQUEST MQ" como em 001 AC-38, e o acesso ao banco de autorizações
     * ainda é encerrado.
     */
    @Test
    @DisplayName("AC-12 falha ao fechar a fila grava M005 e o acesso ainda é encerrado")
    void test_ac12_falha_ao_fechar_a_fila_m005_e_acesso_ainda_encerrado() {
        // Dado
        String queue = "AUTH.REQUEST.AC12";
        enqueueAll(queue, seedApprovable(12, 2));
        connector.failCloseWith(new RequestQueueException("falha simulada no fechamento", "2", "2019"));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        Map<String, Object> warning = singleErrorLog("M005");
        assertErrorRecord(warning, "WARNING", "MQ", "FAILED TO CLOSE REQUEST MQ");
        int close = journal.indexOfLast(Call.CLOSE);
        int terminate = journal.indexOfLast(Call.TERMINATE);
        assertThat(close).isGreaterThanOrEqualTo(0);
        assertThat(terminate).as("o acesso é encerrado depois da falha ao fechar").isGreaterThan(close);
        assertThat(storeAccess.terminateCalls()).isEqualTo(1);
        assertThat(replySender.sent()).hasSize(2);
        assertThat(result.getRequestsRead()).isEqualTo(2);
    }

    /**
     * AC-13 (US-3) Dado que a fila de requisição identificada pelo gatilho não pode ser aberta, quando o ciclo
     * inicia, então é gravado o erro crítico M001 "REQ MQ OPEN ERROR" como em 001 AC-36, o ciclo não tenta obter o
     * acesso ao banco de autorizações, não lê nenhuma solicitação e termina.
     */
    @Test
    @DisplayName("AC-13 fila que não abre: M001, sem acesso e sem leitura")
    void test_ac13_fila_nao_abre_m001_sem_acesso_e_sem_leitura() {
        // Dado
        String queue = "AUTH.REQUEST.AC13";
        enqueueAll(queue, seedApprovable(13, 1));
        connector.failOpenWith(new RequestQueueException("falha simulada na abertura", "2", "2085"));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        Map<String, Object> critical = singleErrorLog("M001");
        assertErrorRecord(critical, "CRITICAL", "MQ", "REQ MQ OPEN ERROR");
        assertThat(critical.get("error_code_1")).isEqualTo("2");
        assertThat(critical.get("error_code_2")).isEqualTo("2085");
        assertThat(connector.openedQueueNames()).containsExactly(queue);
        assertThat(storeAccess.obtainCalls()).as("não tenta obter o acesso").isZero();
        assertThat(storeAccess.terminateCalls()).isZero();
        assertThat(connector.totalReads()).as("nenhuma leitura").isZero();
        assertThat(connector.pending(queue)).isEqualTo(1);
        assertThat(replySender.attempts()).isZero();
        assertThat(result.getRequestsRead()).isZero();
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.QUEUE_OPEN_FAILED);
    }

    /**
     * AC-13 (US-3), adaptador JMS: a fila de requisição identificada pelo gatilho não pode ser aberta
     * ({@link InvalidDestinationException} ao criar o consumidor). A abertura falha com
     * {@link RequestQueueException}, mas a conexão compartilhada não é fechada nem descartada: só a falha de abertura
     * do próprio ciclo o termina (BR-3), e as sessões dos outros ciclos na mesma conexão seguem lendo (AC-7, BR-9).
     * A abertura seguinte reutiliza a mesma conexão (revisão R-3).
     */
    @Test
    @DisplayName("AC-13 adaptador JMS: fila inválida não descarta a conexão compartilhada")
    void test_ac13_adaptador_jms_fila_invalida_nao_descarta_a_conexao_compartilhada() throws Exception {
        // Dado: a primeira criação de consumidor falha por fila inválida; a seguinte dá certo
        String queue = "AUTH.REQUEST.AC13.INEXISTENTE";
        JmsMocks jms = stubJms(queue);
        InvalidDestinationException invalidQueue =
                new InvalidDestinationException("fila de requisição inexistente", "JMSWMQ2085");
        when(jms.session().createConsumer(any())).thenThrow(invalidQueue).thenReturn(jms.consumer());
        when(jms.session().createConsumer(any(), any())).thenThrow(invalidQueue).thenReturn(jms.consumer());
        when(jms.consumer().receive(anyLong())).thenReturn(null);
        JmsRequestQueueConnector adapter = beanFactory.createBean(JmsRequestQueueConnector.class);
        try {
            // Quando: o ciclo tenta abrir a fila inválida
            assertThatThrownBy(() -> adapter.open(queue))
                    .isInstanceOf(RequestQueueException.class)
                    .hasCauseInstanceOf(InvalidDestinationException.class);

            // Então: a conexão compartilhada não é fechada
            verify(jms.connection(), never()).close();

            // Quando: o ciclo seguinte abre a fila
            RequestQueueConnection connection = adapter.open(queue);
            connection.receive(FIVE_SECONDS);
            connection.close();

            // Então: a mesma conexão é reutilizada, sem criar outra
            assertThat(invocations(connectionFactory, "createConnection")).as("uma única conexão").hasSize(1);
            assertThat(invocations(jms.connection(), "createSession")).as("as duas sessões na mesma conexão")
                    .hasSize(2);
            verify(jms.connection(), never()).close();
            verify(jms.consumer()).receive(5000L);
        } finally {
            beanFactory.destroyBean(adapter);
        }
    }

    /**
     * AC-19 (US-3) Dado um gatilho que não identifica a fila de requisição, quando o ciclo inicia, então ele é
     * tratado como falha de abertura da fila: é gravado o erro crítico M001 "REQ MQ OPEN ERROR" como em AC-13, o
     * ciclo não tenta obter o acesso ao banco de autorizações, não lê nenhuma solicitação e termina.
     */
    @ParameterizedTest(name = "AC-19 gatilho com fila \"{0}\"")
    @NullAndEmptySource
    @ValueSource(strings = {"   "})
    @DisplayName("AC-19 gatilho sem fila grava M001")
    void test_ac19_gatilho_sem_fila_grava_m001(String queueName) {
        // Dado: uma solicitação na fila fixa da configuração, que não deve servir de fila padrão
        String fixedQueue = properties.getRequestQueue();
        enqueueAll(fixedQueue, seedApprovable(19, 1));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(new CycleTriggerDto(queueName, "DADOS-AC19"));

        // Então
        Map<String, Object> critical = singleErrorLog("M001");
        assertErrorRecord(critical, "CRITICAL", "MQ", "REQ MQ OPEN ERROR");
        assertThat(critical.get("error_code_1")).isNull();
        assertThat(critical.get("error_code_2")).isEqualTo("MISSING_QUEUE_NAME");
        assertThat(connector.openedQueueNames()).as("nenhuma fila fixa no lugar da do gatilho")
                .doesNotContain(fixedQueue);
        assertThat(storeAccess.obtainCalls()).as("não tenta obter o acesso").isZero();
        assertThat(connector.totalReads()).as("nenhuma leitura").isZero();
        assertThat(connector.pending(fixedQueue)).isEqualTo(1);
        assertThat(replySender.attempts()).isZero();
        assertThat(result.getRequestsRead()).isZero();
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.MISSING_QUEUE_NAME);
    }

    /**
     * AC-20 (US-3) Dado um ciclo que confirmou 30 solicitações e terminou, quando o encerramento do acesso ao banco
     * de autorizações falha, então é gravado no Registro de erro um registro de nível aviso, de subsistema IMS, com
     * código de localização I005, mensagem "IMS TERM FAILED", ID do programa COPAUA0C e ID da transação CP00; o
     * resumo, o detalhe e as respostas das 30 solicitações permanecem inalterados, e o ciclo termina.
     */
    @Test
    @DisplayName("AC-20 falha ao encerrar o acesso grava o aviso I005")
    void test_ac20_falha_ao_encerrar_acesso_grava_aviso_i005() {
        // Dado
        String queue = "AUTH.REQUEST.AC20";
        enqueueAll(queue, seedApprovable(20, 30));
        storeAccess.failNextTerminateWith(
                new StoreAccessException("falha simulada ao encerrar o acesso", "08003", "90121"));
        AtomicReference<Snapshot> atClose = new AtomicReference<>();
        connector.beforeEachClose(connection -> atClose.set(snapshot()));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        Map<String, Object> warning = singleErrorLog("I005");
        assertErrorRecord(warning, "WARNING", "IMS", "IMS TERM FAILED");
        assertThat(warning.get("error_code_1")).isEqualTo("08003");
        assertThat(warning.get("error_code_2")).isEqualTo("90121");
        assertThat(errorLogs(jdbc)).as("só o aviso I005").hasSize(1);
        assertThat(atClose.get()).isNotNull();
        assertThat(atClose.get().replies()).hasSize(30);
        assertThat(snapshot()).as("resumo, detalhe e respostas das 30 inalterados").isEqualTo(atClose.get());
        assertThat(result.getRequestsRead()).isEqualTo(30);
    }

    // =================================================================== US-4

    /**
     * AC-14 (US-4) Dado que a obtenção do acesso ao banco de autorizações falha (inclusive na nova tentativa de
     * AC-10), quando o ciclo inicia, então é gravado um registro de erro de nível crítico, de subsistema IMS, com
     * código de localização I001, mensagem "IMS SCHD FAILED", o código de retorno da falha nos códigos de erro, ID do
     * programa COPAUA0C e ID da transação CP00; nenhuma solicitação é lida, a fila de requisição é fechada, não há
     * tentativa de encerrar um acesso que não foi obtido e o ciclo termina.
     */
    @ParameterizedTest(name = "AC-14 falha na {0}")
    @ValueSource(strings = {"primeira-obtencao", "nova-tentativa"})
    @DisplayName("AC-14 falha ao obter o acesso grava I001 e fecha a fila sem encerrar o acesso")
    void test_ac14_falha_ao_obter_acesso_i001_fecha_a_fila_sem_encerrar_acesso(String attempt) {
        // Dado
        String queue = "AUTH.REQUEST.AC14";
        enqueueAll(queue, seedApprovable(14, 1));
        boolean retry = "nova-tentativa".equals(attempt);
        if (retry) {
            storeAccess.scriptObtainAlreadyObtained();
        }
        storeAccess.scriptObtainFailure(
                new StoreAccessException("falha simulada ao obter o acesso", "08001", "90067"));

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então
        Map<String, Object> critical = singleErrorLog("I001");
        assertErrorRecord(critical, "CRITICAL", "IMS", "IMS SCHD FAILED");
        assertThat(critical.get("error_code_1")).as("código de retorno").isEqualTo("08001");
        assertThat(critical.get("error_code_2")).as("código de retorno").isEqualTo("90067");
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.reads()).as("nenhuma solicitação lida").isZero();
        assertThat(connection.closeCalls()).as("a fila é fechada").isEqualTo(1);
        List<CycleCallJournal.Entry> obtains = journal.entriesOf(Call.OBTAIN);
        assertThat(obtains).isNotEmpty();
        assertThat(obtains.get(obtains.size() - 1).detail()).isEqualTo("FAILED");
        int failedObtain = journal.indexOfLast(Call.OBTAIN);
        assertThat(journal.indexOfLast(Call.TERMINATE)).as("nenhum encerramento depois da obtenção que falhou")
                .isLessThan(failedObtain);
        assertThat(storeAccess.obtainCalls()).isEqualTo(retry ? 2 : 1);
        assertThat(storeAccess.terminateCalls()).isEqualTo(retry ? 1 : 0);
        assertThat(connector.pending(queue)).isEqualTo(1);
        assertThat(replySender.attempts()).isZero();
        assertThat(result.getRequestsRead()).isZero();
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.STORE_ACCESS_FAILED);
    }

    /**
     * AC-15 (US-4) Dado um ciclo que já confirmou 9 solicitações e tem mais solicitações na fila, quando o envio da
     * resposta da 10ª falha, então é gravado o erro crítico M004 "FAILED TO PUT ON REPLY MQ", com o número do cartão
     * como chave do evento, e o trabalho da 10ª é desfeito sem nova tentativa de resposta, como em 001 AC-28; as 9
     * primeiras permanecem confirmadas, com suas respostas já enviadas; o ciclo não termina: ele lê e processa a 11ª
     * solicitação, e a 10ª conta para o limite de 500.
     */
    @Test
    @DisplayName("AC-15 falha de envio da 10ª grava M004, o ciclo segue e ela conta no limite")
    void test_ac15_falha_de_envio_da_10a_m004_ciclo_segue_e_ela_conta_no_limite() {
        // Dado
        String queue = "AUTH.REQUEST.AC15";
        List<Seeded> requests = seedApprovable(15, 501);
        enqueueAll(queue, requests);
        AtomicReference<Snapshot> nineConfirmed = new AtomicReference<>();
        connector.onEachDelivery(event -> {
            if (event.deliveryNumber() == 10) {
                nineConfirmed.set(snapshot());
                replySender.failSends();
            } else if (event.deliveryNumber() == 11) {
                replySender.allowSends();
            }
        });

        // Quando
        AuthorizationCycleResultDto result = cycleService.runCycle(trigger(queue));

        // Então: M004 com o cartão da 10ª, trabalho da 10ª desfeito e sem nova tentativa
        Seeded tenth = requests.get(9);
        Map<String, Object> critical = singleErrorLog("M004");
        assertErrorRecord(critical, "CRITICAL", "MQ", "FAILED TO PUT ON REPLY MQ");
        assertThat(critical.get("event_key")).isEqualTo(tenth.card());
        assertThat(allDetails(jdbc, tenth.account())).as("trabalho da 10ª desfeito").isEmpty();
        assertThat(replySender.sent()).noneMatch(r -> r.correlationId().equals(tenth.message().getCorrelationId()));
        assertThat(replySender.attempts()).as("uma tentativa por solicitação, sem nova tentativa").isEqualTo(500);
        assertThat(replySender.sent()).hasSize(499);

        // Então: as 9 primeiras permanecem confirmadas, com as respostas já enviadas
        Snapshot before = nineConfirmed.get();
        assertThat(before).isNotNull();
        assertThat(before.replies()).hasSize(9);
        for (Seeded confirmed : requests.subList(0, 9)) {
            assertThat(allDetails(jdbc, confirmed.account())).hasSize(1);
            assertThat(replySender.sent().subList(0, 9))
                    .anyMatch(r -> r.correlationId().equals(confirmed.message().getCorrelationId()));
        }
        assertThat(replySender.sent().subList(0, 9)).isEqualTo(before.replies());

        // Então: o ciclo segue com a 11ª e a 10ª conta para o limite
        Seeded eleventh = requests.get(10);
        assertThat(replyBodyFor(eleventh))
                .isEqualTo(reply(eleventh.card(), eleventh.txId(), TIME, "00", "0000", "10.00"));
        FakeConnection connection = connector.singleConnection();
        assertThat(connection.deliveries()).isEqualTo(500);
        assertThat(connection.reads()).isEqualTo(500);
        assertThat(connector.pending(queue)).isEqualTo(1);
        assertThat(result.getRequestsRead()).isEqualTo(500);
        assertThat(result.getEndReason()).isEqualTo(CycleEndReason.REQUEST_LIMIT);
    }

    // ============================================================== apoio

    /** Uma solicitação semeada: cartão e conta fictícios cadastrados, ID da transação e a mensagem da fila. */
    private record Seeded(String card, long account, String txId, InboundAuthorizationMessageDto message) {
    }

    /** O que está confirmado: resumos, detalhes (lidos por JDBC em outra conexão) e respostas enviadas. */
    private record Snapshot(List<Map<String, Object>> summaries, List<Map<String, Object>> details,
            List<FakeAuthorizationReplySender.SentReply> replies) {
    }

    /** Número de cartão fictício de 16 dígitos, prefixo 999, único por cenário e posição. */
    private static String card(int scenario, int index) {
        return String.format("999%03d%010d", scenario, index);
    }

    private static long account(int scenario, int index) {
        return 10_000_000_000L + scenario * 10_000_000L + index;
    }

    private static long customer(int scenario, int index) {
        return 100_000_000L + scenario * 10_000L + index;
    }

    /** Cadastra cartão, conta (limite 5.000,00, saldo 0) e cliente, e monta a solicitação com o valor dado. */
    private Seeded seedRequest(int scenario, int index, String amount) {
        String card = card(scenario, index);
        long account = account(scenario, index);
        long customer = customer(scenario, index);
        masterData.addCardXref(card, customer, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(customer);
        String txId = "TX-AC" + scenario + "-" + index;
        return new Seeded(card, account, txId, message(req(card, amount).txId(txId).body()));
    }

    /** {@code count} solicitações de 10,00 que são aprovadas, cada uma com cartão e conta próprios. */
    private List<Seeded> seedApprovable(int scenario, int count) {
        List<Seeded> seeded = new ArrayList<>(count);
        for (int i = 1; i <= count; i++) {
            seeded.add(seedRequest(scenario, i, "10.00"));
        }
        return seeded;
    }

    private void enqueueAll(String queue, List<Seeded> requests) {
        requests.forEach(r -> connector.enqueue(queue, r.message()));
    }

    private static CycleTriggerDto trigger(String queue) {
        return new CycleTriggerDto(queue, "DADOS-DE-GATILHO");
    }

    private static Map<String, Seeded> byCorrelation(List<Seeded> requests) {
        Map<String, Seeded> map = new ConcurrentHashMap<>();
        requests.forEach(r -> map.put(r.message().getCorrelationId(), r));
        return map;
    }

    private static List<String> correlations(List<InboundAuthorizationMessageDto> messages) {
        return messages.stream().map(InboundAuthorizationMessageDto::getCorrelationId).toList();
    }

    private static List<String> correlationsOf(List<Seeded> requests) {
        return requests.stream().map(r -> r.message().getCorrelationId()).toList();
    }

    /** O corpo da única resposta enviada para a solicitação. */
    private String replyBodyFor(Seeded request) {
        List<FakeAuthorizationReplySender.SentReply> replies = replySender.sent().stream()
                .filter(r -> request.message().getCorrelationId().equals(r.correlationId())).toList();
        assertThat(replies).as("uma resposta para " + request.txId()).hasSize(1);
        return replies.get(0).body();
    }

    /** Fila fechada uma vez e, depois disso, acesso ao banco de autorizações encerrado com sucesso. */
    private void assertCycleEndedClosingQueueThenTerminatingAccess(FakeConnection connection) {
        assertThat(connection.closeCalls()).as("a fila é fechada uma vez").isEqualTo(1);
        assertThat(connection.readsWhenClosed()).as("nenhuma leitura depois do fechamento")
                .isEqualTo(connection.reads());
        assertThat(storeAccess.terminateCalls()).as("o acesso é encerrado uma vez").isEqualTo(1);
        int close = journal.indexOfLast(Call.CLOSE);
        int terminate = journal.indexOfLast(Call.TERMINATE);
        assertThat(terminate).as("o acesso é encerrado depois de fechar a fila").isGreaterThan(close);
        assertThat(journal.entriesOf(Call.TERMINATE).get(0).detail()).isEqualTo("OK");
        assertThat(journal.indexOfLast(Call.RECEIVE)).as("a última leitura vem antes do fechamento")
                .isLessThan(close);
    }

    private Snapshot snapshot() {
        return onAnotherThread(() -> new Snapshot(
                jdbc.queryForList("SELECT * FROM pending_authorization_summary ORDER BY account_id"),
                jdbc.queryForList("SELECT * FROM pending_authorization_detail ORDER BY id"),
                replySender.sent()));
    }

    private Map<String, Object> singleErrorLog(String location) {
        List<Map<String, Object>> rows = errorLogsAt(jdbc, location);
        assertThat(rows).as("um registro de erro " + location + " (todos: " + errorLogs(jdbc) + ")").hasSize(1);
        return rows.get(0);
    }

    private static void assertErrorRecord(Map<String, Object> row, String level, String subsystem, String message) {
        assertThat(row.get("level")).as("nível").isEqualTo(level);
        assertThat(row.get("subsystem")).as("subsistema").isEqualTo(subsystem);
        assertThat(row.get("message")).as("mensagem").isEqualTo(message);
        assertThat(row.get("program_id")).as("ID do programa").isEqualTo("COPAUA0C");
        assertThat(row.get("transaction_id")).as("ID da transação").isEqualTo("CP00");
    }

    /** Posição do primeiro registro do tipo dado (e, se informado, com o detalhe dado) a partir de {@code from}. */
    private static int indexOf(List<CycleCallJournal.Entry> entries, Call call, String detail, int from) {
        for (int i = Math.max(from, 0); i < entries.size(); i++) {
            CycleCallJournal.Entry entry = entries.get(i);
            if (entry.call() == call && (detail == null || detail.equals(entry.detail()))) {
                return i;
            }
        }
        return -1;
    }

    /** Executa numa outra thread (outra conexão do banco, que só vê o que está confirmado). */
    private static <T> T onAnotherThread(Supplier<T> supplier) {
        try {
            return CompletableFuture.supplyAsync(supplier).get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static <T> T getUnwrapped(Future<T> future) throws Exception {
        try {
            return future.get(LONG_WAIT.toSeconds(), TimeUnit.SECONDS);
        } catch (ExecutionException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            if (e.getCause() instanceof Error error) {
                throw error;
            }
            throw e;
        }
    }

    private static void awaitQuietly(CountDownLatch latch, Duration timeout) {
        try {
            latch.await(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private static void waitUntil(BooleanSupplier condition, Duration timeout, String description)
            throws InterruptedException {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("tempo esgotado esperando: " + description);
            }
            Thread.sleep(50);
        }
    }

    // --------------------------------------------------------- mocks JMS

    /** Os mocks da API JMS clássica por onde o adaptador lê a fila. */
    private record JmsMocks(Connection connection, Session session, MessageConsumer consumer, QueueBrowser browser,
            TextMessage textMessage, Map<String, Queue> queues) {

        Queue queue(String name) {
            return queues.get(name);
        }
    }

    private JmsMocks stubJms(String... queueNames) throws JMSException {
        Connection connection = mock(Connection.class);
        Session session = mock(Session.class);
        MessageConsumer consumer = mock(MessageConsumer.class);
        QueueBrowser browser = mock(QueueBrowser.class);
        TextMessage textMessage = mock(TextMessage.class);
        Map<String, Queue> queues = new ConcurrentHashMap<>();
        for (String name : queueNames) {
            Queue queue = mock(Queue.class);
            when(queue.getQueueName()).thenReturn(name);
            queues.put(name, queue);
        }
        Queue otherQueue = mock(Queue.class);
        when(connectionFactory.createConnection()).thenReturn(connection);
        when(connectionFactory.createConnection(any(), any())).thenReturn(connection);
        when(connection.createSession(anyBoolean(), anyInt())).thenReturn(session);
        when(connection.createSession(anyInt())).thenReturn(session);
        when(connection.createSession()).thenReturn(session);
        when(session.createQueue(anyString())).thenAnswer(inv -> queues.getOrDefault(inv.getArgument(0), otherQueue));
        when(session.createConsumer(any())).thenReturn(consumer);
        when(session.createConsumer(any(), any())).thenReturn(consumer);
        when(session.createConsumer(any(), any(), anyBoolean())).thenReturn(consumer);
        when(session.createBrowser(any())).thenReturn(browser);
        when(session.createBrowser(any(), any())).thenReturn(browser);
        when(browser.getEnumeration()).thenAnswer(inv -> Collections.emptyEnumeration());
        return new JmsMocks(connection, session, consumer, browser, textMessage, queues);
    }

    private static List<Invocation> invocations(Object mock, String methodName) {
        return Mockito.mockingDetails(mock).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals(methodName))
                .toList();
    }

    /** O primeiro argumento de cada chamada ao método dado. */
    private static List<Object> firstArguments(Object mock, String methodName) {
        List<Object> args = new ArrayList<>();
        for (Invocation invocation : invocations(mock, methodName)) {
            args.add(invocation.getArguments().length > 0 ? invocation.getArguments()[0] : null);
        }
        return args;
    }
}
