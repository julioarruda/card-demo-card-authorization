// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.authorization;

import static com.example.demo.authorization.AuthorizationAcceptanceTest.allDetails;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.cleanDatabase;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.errorLogs;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.errorLogsAt;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.message;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.reply;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.req;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.seedSummary;
import static com.example.demo.authorization.AuthorizationAcceptanceTest.summary;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.example.demo.authorization.support.FakeAuthorizationReplySender;
import com.example.demo.authorization.support.FakeAuthorizationRequestQueue;
import com.example.demo.authorization.support.FakeMasterDataClient;
import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.messaging.JmsAuthorizationReplySender;
import com.example.demo.service.AuthorizationProcessingService;
import com.example.demo.service.AuthorizationRequestQueue;
import com.example.demo.service.AuthorizationRequestReceiver;
import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.DeliveryMode;
import jakarta.jms.JMSException;
import jakarta.jms.MessageProducer;
import jakarta.jms.Queue;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import java.time.Duration;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;
import org.mockito.invocation.Invocation;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

/**
 * Testes de aceitação da feature 001-autorizar-ou-recusar-cartao-em-tempo-real ligados às filas (AC-5, AC-6,
 * AC-36, AC-37 e AC-38).
 *
 * <p>AC-5 e AC-6 verificam a resposta (EVT-2) em duas partes: a unidade de trabalho entrega a resposta à porta
 * {@code AuthorizationReplySender} com o reply-to e a correlação da solicitação, e o adaptador
 * {@link JmsAuthorizationReplySender} a publica pela API JMS clássica ({@code ConnectionFactory} →
 * {@code Connection} → {@code Session} → {@code MessageProducer}, como faz o {@code JmsTemplate}), observada por
 * mocks do Mockito: nenhum broker real. AC-36 a AC-38 verificam o receptor ({@link AuthorizationRequestReceiver},
 * um {@code SmartLifecycle} iniciado e parado pelo teste) sobre o substituto em memória da fila de requisição.
 *
 * <p>Contrato usado com as classes de produção: {@code AuthorizationReplySender.send(replyTo, correlationId,
 * body)}; {@code AuthorizationRequestQueue.open()/receive()/close()}, com
 * {@code AuthorizationRequestQueue.RequestQueueException(message, errorCode1, errorCode2)}; o receptor com
 * {@code start()}, {@code stop()} e {@code isRunning()}; os registros de erro na tabela {@code error_log}.
 * Só números de cartão fictícios (prefixo 999).
 */
@SpringBootTest
@ActiveProfiles("test")
@Import(AuthorizationAcceptanceTest.FakePortsConfiguration.class)
class AuthorizationMessagingAcceptanceTest {

    /**
     * O adaptador JMS sob teste em AC-5 e AC-6. Em produção ele só existe com o receptor ligado; aqui ele é
     * declarado sobre o mock de {@link ConnectionFactory} do contexto, sem ligar o receptor. O
     * {@link FakeAuthorizationReplySender} continua {@code @Primary} e é a porta que o processamento recebe.
     */
    @TestConfiguration(proxyBeanMethods = false)
    static class JmsReplySenderConfiguration {

        @Bean
        JmsAuthorizationReplySender jmsAuthorizationReplySender(ConnectionFactory cf, AuthorizationProperties p) {
            return new JmsAuthorizationReplySender(cf, p);
        }
    }

    private static final Duration WAIT = Duration.ofSeconds(10);

    @Autowired
    AuthorizationProcessingService processingService;

    @Autowired
    AuthorizationRequestReceiver receiver;

    @Autowired
    JmsAuthorizationReplySender jmsReplySender;

    @Autowired
    ConnectionFactory connectionFactory;

    @Autowired
    FakeMasterDataClient masterData;

    @Autowired
    FakeAuthorizationRequestQueue requestQueue;

    @Autowired
    FakeAuthorizationReplySender replySender;

    @Autowired
    JdbcTemplate jdbc;

    @BeforeEach
    void cleanState() {
        cleanDatabase(jdbc);
        masterData.reset();
        requestQueue.reset();
        replySender.reset();
        Mockito.reset(connectionFactory);
    }

    @AfterEach
    void stopReceiver() {
        if (receiver.isRunning()) {
            try {
                receiver.stop();
            } catch (RuntimeException ignored) {
                // o encerramento é verificado nos próprios testes
            }
        }
    }

    // =================================================================== US-1

    /**
     * AC-5 (US-1) Dado que uma solicitação indica o destino da resposta e traz um identificador de correlação,
     * quando a decisão é tomada, então a resposta é enviada ao destino indicado na própria solicitação, como
     * mensagem de resposta, com o mesmo identificador de correlação da solicitação.
     */
    @Test
    @DisplayName("AC-5 resposta no reply-to com a mesma correlação")
    void test_ac5_resposta_no_reply_to_com_mesma_correlacao() throws Exception {
        // Dado
        String card = "9990000000000501";
        long account = 10000000501L;
        masterData.addCardXref(card, 100000501L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100000501L);
        InboundAuthorizationMessageDto request = message(req(card, "100.00").txId("TX-AC5").body());
        request.setReplyTo("AUTH.REPLY.AC5");
        request.setCorrelationId("CORR-AC5-0001");

        // Quando: a decisão é tomada
        processingService.process(request);

        // Então: a unidade de trabalho entrega a resposta ao destino e com a correlação da solicitação
        List<FakeAuthorizationReplySender.SentReply> sent = replySender.sent();
        assertThat(sent).hasSize(1);
        assertThat(sent.get(0).replyTo()).isEqualTo("AUTH.REPLY.AC5");
        assertThat(sent.get(0).correlationId()).isEqualTo("CORR-AC5-0001");
        String body = sent.get(0).body();
        assertThat(body).isEqualTo(reply(card, "TX-AC5", AuthorizationAcceptanceTest.TIME, "00", "0000", "100.00"));

        // Quando: o adaptador JMS publica essa resposta
        JmsMocks jms = stubJms();
        jmsReplySender.send("AUTH.REPLY.AC5", "CORR-AC5-0001", body);

        // Então: na fila do reply-to, com a mesma correlação e o corpo da resposta
        verify(jms.session(), atLeastOnce()).createQueue("AUTH.REPLY.AC5");
        Invocation send = singleSend(jms);
        boolean producerForReplyQueue = invocations(jms.session(), "createProducer").stream()
                .anyMatch(i -> i.getArguments().length == 1 && i.getArguments()[0] == jms.replyQueue());
        boolean sentToReplyQueue = send.getArguments().length > 0 && send.getArguments()[0] == jms.replyQueue();
        assertThat(producerForReplyQueue || sentToReplyQueue).as("enviada à fila indicada no reply-to").isTrue();
        assertThat(Arrays.asList(send.getArguments())).as("a mensagem enviada").contains(jms.textMessage());
        verify(jms.textMessage()).setJMSCorrelationID("CORR-AC5-0001");
        boolean bodyOnCreate = invocations(jms.session(), "createTextMessage").stream()
                .anyMatch(i -> i.getArguments().length == 1 && body.equals(i.getArguments()[0]));
        boolean bodyOnSetText = invocations(jms.textMessage(), "setText").stream()
                .anyMatch(i -> body.equals(i.getArguments()[0]));
        assertThat(bodyOnCreate || bodyOnSetText).as("corpo da resposta na mensagem").isTrue();
    }

    /**
     * AC-6 (US-1) Dado que uma resposta foi enviada, quando ninguém a consome em 50 segundos, então ela expira e
     * deixa de estar disponível; a resposta não é persistente.
     */
    @Test
    @DisplayName("AC-6 resposta não persistente e com validade de 50 s")
    void test_ac6_resposta_nao_persistente_validade_50s() throws Exception {
        // Dado
        JmsMocks jms = stubJms();
        String body = reply("9990000000000601", "TX-AC6", "143015", "00", "0000", "10.00");

        // Quando
        jmsReplySender.send("AUTH.REPLY.AC6", "CORR-AC6-0001", body);

        // Então: entregue como não persistente e com validade de 50 000 ms
        Invocation send = singleSend(jms);
        Object[] args = send.getArguments();
        int messageIndex = Arrays.asList(args).indexOf(jms.textMessage());
        assertThat(messageIndex).as("a mensagem enviada").isGreaterThanOrEqualTo(0);
        int deliveryMode;
        long timeToLive;
        if (args.length >= messageIndex + 4 && args[messageIndex + 1] instanceof Integer mode) {
            deliveryMode = mode;
            timeToLive = (Long) args[messageIndex + 3];
        } else {
            deliveryMode = (Integer) lastArgument(jms.producer(), "setDeliveryMode");
            timeToLive = (Long) lastArgument(jms.producer(), "setTimeToLive");
        }
        assertThat(deliveryMode).as("modo de entrega").isEqualTo(DeliveryMode.NON_PERSISTENT);
        assertThat(timeToLive).as("validade da resposta em ms").isEqualTo(50_000L);
    }

    // =================================================================== US-5

    /**
     * AC-36 (US-5) Dado que a Fila MQ de requisição de autorização não pode ser aberta, quando o sistema inicia a
     * recepção de solicitações, então é gravado um registro de erro de nível crítico, de subsistema MQ, com
     * código de localização M001, mensagem "REQ MQ OPEN ERROR" e os dois códigos de erro devolvidos pela fila, e
     * a recepção de solicitações é encerrada.
     */
    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    @DisplayName("AC-36 falha ao abrir a fila grava M001 e encerra a recepção")
    void test_ac36_falha_ao_abrir_fila_m001_encerra_recepcao() throws Exception {
        // Dado
        String card = "9990000000003601";
        long account = 10000003601L;
        masterData.addCardXref(card, 100003601L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100003601L);
        requestQueue.enqueue(message(req(card, "10.00").txId("TX-AC36").body()));
        requestQueue.failOpenWith(
                new AuthorizationRequestQueue.RequestQueueException("falha simulada na abertura", "2", "2085"));

        // Quando
        startReceiver();

        // Então
        waitUntil(() -> !errorLogsAt(jdbc, "M001").isEmpty(), "registro de erro M001");
        List<Map<String, Object>> rows = errorLogsAt(jdbc, "M001");
        assertThat(rows).hasSize(1);
        Map<String, Object> critical = rows.get(0);
        assertThat(critical.get("level")).isEqualTo("CRITICAL");
        assertThat(critical.get("subsystem")).isEqualTo("MQ");
        assertThat(critical.get("message")).isEqualTo("REQ MQ OPEN ERROR");
        assertThat(critical.get("error_code_1")).isEqualTo("2");
        assertThat(critical.get("error_code_2")).isEqualTo("2085");
        waitUntil(() -> !receiver.isRunning(), "recepção encerrada");
        Thread.sleep(300);
        assertThat(requestQueue.receiveCalls()).as("nenhuma leitura depois da falha de abertura").isZero();
        assertThat(requestQueue.pendingMessages()).isEqualTo(1);
        assertThat(replySender.attempts()).isZero();
    }

    /**
     * AC-37 (US-5) Dado que a leitura de uma solicitação na Fila MQ de requisição de autorização falha por
     * motivo diferente de "não há solicitação disponível", quando o sistema tenta receber a solicitação, então é
     * gravado um registro de erro de nível crítico, com código de localização M003 e mensagem "FAILED TO READ
     * REQUEST MQ"; a ausência de solicitação disponível não é erro e não gera registro de erro.
     */
    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    @DisplayName("AC-37 falha de leitura grava M003 e fila vazia não é erro")
    void test_ac37_falha_de_leitura_m003_e_fila_vazia_sem_erro() throws Exception {
        // Dado: três leituras sem solicitação disponível e, depois, uma leitura que falha
        requestQueue.scriptEmptyRead();
        requestQueue.scriptEmptyRead();
        requestQueue.scriptEmptyRead();
        requestQueue.scriptReadFailure(
                new AuthorizationRequestQueue.RequestQueueException("falha simulada na leitura", "2", "2009"));

        // Quando
        startReceiver();

        // Então
        waitUntil(() -> !errorLogsAt(jdbc, "M003").isEmpty(), "registro de erro M003");
        Thread.sleep(300);
        assertThat(requestQueue.emptyReads()).as("leituras sem solicitação disponível").isGreaterThanOrEqualTo(3);
        List<Map<String, Object>> all = errorLogs(jdbc);
        assertThat(all).as("só a falha de leitura gera registro de erro").hasSize(1);
        Map<String, Object> critical = all.get(0);
        assertThat(critical.get("location_code")).isEqualTo("M003");
        assertThat(critical.get("level")).isEqualTo("CRITICAL");
        assertThat(critical.get("message")).isEqualTo("FAILED TO READ REQUEST MQ");
    }

    /**
     * AC-38 (US-5) Dado que o fechamento da Fila MQ de requisição de autorização falha, quando o sistema encerra
     * a recepção de solicitações, então é gravado um registro de erro de nível aviso, de subsistema MQ, com
     * código de localização M005 e mensagem "FAILED TO CLOSE REQUEST MQ", e o resumo e o detalhe já confirmados
     * das solicitações anteriores permanecem inalterados.
     */
    @Test
    @DirtiesContext(methodMode = DirtiesContext.MethodMode.AFTER_METHOD)
    @DisplayName("AC-38 falha ao fechar a fila grava aviso M005")
    void test_ac38_falha_ao_fechar_fila_aviso_m005() throws Exception {
        // Dado: uma solicitação anterior já decidida e confirmada
        String card = "9990000000003801";
        long account = 10000003801L;
        masterData.addCardXref(card, 100003801L, account).addAccount(account, "Y", "0.00", "5000.00", "500.00")
                .addCustomer(100003801L);
        seedSummary(jdbc, account, 100003801L, "5000.00", "500.00", "1000.00", "0.00", 2, "1000.00", 0, "0.00");
        requestQueue.failCloseWith(
                new AuthorizationRequestQueue.RequestQueueException("falha simulada no fechamento", "2", "2019"));
        requestQueue.enqueue(message(req(card, "10.00").txId("TX-AC38").body()));
        startReceiver();
        waitUntil(() -> replySender.sent().size() == 1, "resposta da solicitação anterior");
        waitUntil(() -> allDetails(jdbc, account).size() == 1, "detalhe confirmado");
        assertThat(replySender.sent().get(0).body())
                .isEqualTo(reply(card, "TX-AC38", AuthorizationAcceptanceTest.TIME, "00", "0000", "10.00"));
        Map<String, Object> summaryBefore = summary(jdbc, account);
        List<Map<String, Object>> detailsBefore = allDetails(jdbc, account);

        // Quando
        receiver.stop();

        // Então
        waitUntil(() -> !errorLogsAt(jdbc, "M005").isEmpty(), "registro de erro M005");
        List<Map<String, Object>> rows = errorLogsAt(jdbc, "M005");
        assertThat(rows).hasSize(1);
        Map<String, Object> warning = rows.get(0);
        assertThat(warning.get("level")).isEqualTo("WARNING");
        assertThat(warning.get("subsystem")).isEqualTo("MQ");
        assertThat(warning.get("message")).isEqualTo("FAILED TO CLOSE REQUEST MQ");
        assertThat(requestQueue.closeCalls()).isGreaterThanOrEqualTo(1);
        assertThat(summary(jdbc, account)).isEqualTo(summaryBefore);
        assertThat(allDetails(jdbc, account)).isEqualTo(detailsBefore);
    }

    // ============================================================== apoio

    /** Os mocks da API JMS clássica por onde o adaptador publica a resposta. */
    private record JmsMocks(Connection connection, Session session, MessageProducer producer,
            TextMessage textMessage, Queue replyQueue) {
    }

    private JmsMocks stubJms() throws JMSException {
        Connection connection = mock(Connection.class);
        Session session = mock(Session.class);
        MessageProducer producer = mock(MessageProducer.class);
        TextMessage textMessage = mock(TextMessage.class);
        Queue replyQueue = mock(Queue.class);
        when(connectionFactory.createConnection()).thenReturn(connection);
        when(connectionFactory.createConnection(any(), any())).thenReturn(connection);
        when(connection.createSession(anyBoolean(), anyInt())).thenReturn(session);
        when(connection.createSession(anyInt())).thenReturn(session);
        when(connection.createSession()).thenReturn(session);
        when(session.createQueue(anyString())).thenReturn(replyQueue);
        when(session.createProducer(any())).thenReturn(producer);
        when(session.createTextMessage(anyString())).thenReturn(textMessage);
        when(session.createTextMessage()).thenReturn(textMessage);
        return new JmsMocks(connection, session, producer, textMessage, replyQueue);
    }

    private static Invocation singleSend(JmsMocks jms) {
        List<Invocation> sends = invocations(jms.producer(), "send");
        assertThat(sends).as("um envio da resposta").hasSize(1);
        return sends.get(0);
    }

    private static List<Invocation> invocations(Object mock, String methodName) {
        return Mockito.mockingDetails(mock).getInvocations().stream()
                .filter(i -> i.getMethod().getName().equals(methodName))
                .sorted(Comparator.comparingInt(Invocation::getSequenceNumber))
                .toList();
    }

    private static Object lastArgument(Object mock, String methodName) {
        List<Invocation> calls = invocations(mock, methodName);
        assertThat(calls).as(methodName + " chamado no produtor").isNotEmpty();
        return calls.get(calls.size() - 1).getArguments()[0];
    }

    private void startReceiver() {
        try {
            receiver.start();
        } catch (RuntimeException ignored) {
            // o efeito verificado é o registro de erro e o estado da recepção
        }
    }

    private static void waitUntil(BooleanSupplier condition, String description) throws InterruptedException {
        long deadline = System.nanoTime() + WAIT.toNanos();
        while (!condition.getAsBoolean()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("tempo esgotado esperando: " + description);
            }
            Thread.sleep(50);
        }
    }
}
