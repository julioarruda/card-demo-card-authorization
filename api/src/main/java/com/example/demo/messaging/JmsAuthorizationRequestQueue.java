// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.messaging;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.service.AuthorizationRequestQueue;
import jakarta.jms.BytesMessage;
import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Destination;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.Queue;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Adaptador JMS da porta {@link AuthorizationRequestQueue} (EXT-1, EVT-1): abre, lê e fecha a fila de requisição.
 *
 * <p>Só existe com {@code authorization.receiver-enabled=true}; com o receptor desligado (padrão) não há broker
 * nem {@link ConnectionFactory} exigidos. A conexão é única e compartilhada; cada thread consumidora cria na
 * primeira leitura a sua própria sessão e o seu consumidor (sessão JMS não é thread-safe), e o fechamento
 * encerra todos. A confirmação é automática, sem reentrega. Fila sem solicitação não é erro. Falhas de
 * abertura, leitura e fechamento saem como {@link AuthorizationRequestQueue.RequestQueueException}.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "authorization.receiver-enabled", havingValue = "true")
public class JmsAuthorizationRequestQueue implements AuthorizationRequestQueue {

    /** Espera máxima, em ms, de uma leitura; passado esse tempo sem mensagem a fila é tratada como vazia. */
    static final long READ_WAIT_MS = 1_000L;

    private final ConnectionFactory connectionFactory;
    private final AuthorizationProperties properties;

    private final Object lifecycleLock = new Object();
    private volatile Connection connection;
    private final ThreadLocal<ThreadConsumer> consumers = new ThreadLocal<>();
    private final Set<ThreadConsumer> openConsumers = ConcurrentHashMap.newKeySet();

    public JmsAuthorizationRequestQueue(ConnectionFactory connectionFactory, AuthorizationProperties properties) {
        this.connectionFactory = connectionFactory;
        this.properties = properties;
    }

    @Override
    public void open() {
        synchronized (lifecycleLock) {
            if (connection != null) {
                return;
            }
            Connection created = null;
            try {
                created = connectionFactory.createConnection();
                // Valida a fila já na abertura (M001): sessão e consumidor de prova, fechados em seguida.
                try (Session probe = created.createSession(false, Session.AUTO_ACKNOWLEDGE)) {
                    Queue queue = probe.createQueue(properties.getRequestQueue());
                    probe.createConsumer(queue).close();
                }
                created.start();
                connection = created;
            } catch (JMSException | RuntimeException e) {
                closeQuietly(created);
                throw failure("Falha ao abrir a fila de requisição " + properties.getRequestQueue(), e);
            }
        }
    }

    @Override
    public Optional<InboundAuthorizationMessageDto> receive() {
        try {
            MessageConsumer consumer = consumerOfThisThread();
            Message message = consumer.receive(READ_WAIT_MS);
            if (message == null) {
                return Optional.empty();
            }
            return Optional.of(toDto(message));
        } catch (JMSException | RuntimeException e) {
            throw failure("Falha ao ler a fila de requisição " + properties.getRequestQueue(), e);
        }
    }

    @Override
    public void close() {
        synchronized (lifecycleLock) {
            Connection current = connection;
            connection = null;
            JMSException first = null;
            for (ThreadConsumer tc : openConsumers) {
                try {
                    tc.session().close();
                } catch (JMSException e) {
                    first = first == null ? e : first;
                }
            }
            openConsumers.clear();
            if (current != null) {
                try {
                    current.close();
                } catch (JMSException e) {
                    first = first == null ? e : first;
                }
            }
            if (first != null) {
                throw failure("Falha ao fechar a fila de requisição " + properties.getRequestQueue(), first);
            }
        }
    }

    /** Consumidor da thread atual; cria sessão e consumidor na primeira leitura da thread, após a abertura. */
    private MessageConsumer consumerOfThisThread() throws JMSException {
        ThreadConsumer existing = consumers.get();
        if (existing != null && openConsumers.contains(existing)) {
            return existing.consumer();
        }
        Connection current = connection;
        if (current == null) {
            throw new IllegalStateException("A fila de requisição não está aberta");
        }
        Session session = current.createSession(false, Session.AUTO_ACKNOWLEDGE);
        try {
            Queue queue = session.createQueue(properties.getRequestQueue());
            ThreadConsumer created = new ThreadConsumer(session, session.createConsumer(queue));
            consumers.set(created);
            openConsumers.add(created);
            return created.consumer();
        } catch (JMSException | RuntimeException e) {
            try {
                session.close();
            } catch (JMSException ignored) {
                // a falha original é a que importa
            }
            throw e;
        }
    }

    private static InboundAuthorizationMessageDto toDto(Message message) throws JMSException {
        String body;
        if (message instanceof TextMessage text) {
            body = text.getText();
        } else if (message instanceof BytesMessage bytes) {
            byte[] content = new byte[(int) bytes.getBodyLength()];
            bytes.readBytes(content);
            body = new String(content, StandardCharsets.UTF_8);
        } else {
            throw new IllegalStateException("Tipo de mensagem não suportado: " + message.getClass().getName());
        }
        return new InboundAuthorizationMessageDto(body, replyToName(message.getJMSReplyTo()),
                message.getJMSCorrelationID());
    }

    private static String replyToName(Destination destination) throws JMSException {
        if (destination == null) {
            return null;
        }
        if (destination instanceof Queue queue) {
            return queue.getQueueName();
        }
        return destination.toString();
    }

    /** Os dois códigos de erro da fila: código do provedor JMS e classe da causa (ou da exceção ligada). */
    private static RequestQueueException failure(String message, Exception cause) {
        String code1 = "JMS";
        String code2 = cause.getClass().getSimpleName();
        if (cause instanceof JMSException jms) {
            if (jms.getErrorCode() != null && !jms.getErrorCode().isBlank()) {
                code1 = jms.getErrorCode();
            }
            Exception linked = jms.getLinkedException();
            if (linked != null) {
                code2 = linked.getClass().getSimpleName();
            }
        }
        log.debug("{}: {} / {}", message, code1, code2);
        return new RequestQueueException(message + ": " + cause.getMessage(), code1, code2, cause);
    }

    private static void closeQuietly(Connection connection) {
        if (connection != null) {
            try {
                connection.close();
            } catch (JMSException ignored) {
                // a falha de abertura é a que importa
            }
        }
    }

    /** Sessão e consumidor de uma thread leitora. */
    private record ThreadConsumer(Session session, MessageConsumer consumer) {
    }
}
