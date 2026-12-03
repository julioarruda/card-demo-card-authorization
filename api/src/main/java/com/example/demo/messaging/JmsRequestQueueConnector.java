// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.messaging;

import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.service.RequestQueueConnection;
import com.example.demo.service.RequestQueueConnector;
import com.example.demo.service.RequestQueueException;
import jakarta.annotation.PreDestroy;
import jakarta.jms.BytesMessage;
import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Destination;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.Queue;
import jakarta.jms.QueueBrowser;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Adaptador JMS da porta {@link RequestQueueConnector} (EVT-1, EVT-2, D-6): uma {@link Connection} compartilhada,
 * aberta na primeira chamada e fechada ao destruir o bean, e por ciclo uma {@link Session} com confirmação
 * automática e um {@link MessageConsumer} na fila do gatilho. O fechamento da conexão do ciclo fecha só a sessão
 * do ciclo. A verificação de pendências usa {@link QueueBrowser}, sem consumir.
 *
 * <p>Só existe com {@code authorization.receiver-enabled=true}, como o adaptador da 001, para o contexto padrão
 * não exigir broker nem {@link ConnectionFactory}. Falhas saem como {@link RequestQueueException}, com o código
 * do provedor JMS e a classe da causa.
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "authorization.receiver-enabled", havingValue = "true")
public class JmsRequestQueueConnector implements RequestQueueConnector {

    private final ConnectionFactory connectionFactory;

    private final Object connectionLock = new Object();
    private volatile Connection connection;

    public JmsRequestQueueConnector(ConnectionFactory connectionFactory) {
        this.connectionFactory = connectionFactory;
    }

    @Override
    public RequestQueueConnection open(String queueName) {
        String message = "Falha ao abrir a fila de requisição " + queueName;
        Session session = cycleSession(message);
        try {
            Queue queue = session.createQueue(queueName);
            MessageConsumer consumer = session.createConsumer(queue);
            return new CycleConnection(queueName, session, consumer);
        } catch (JMSException | RuntimeException e) {
            // falha da fila (ex.: InvalidDestinationException): fecha só a sessão deste ciclo, sem descartar a
            // conexão compartilhada, para não derrubar as sessões dos outros ciclos (BR-3, BR-9)
            closeQuietly(session);
            throw failure(message, e);
        }
    }

    @Override
    public boolean hasPendingRequests(String queueName) {
        String message = "Falha ao verificar as solicitações da fila " + queueName;
        Session session = cycleSession(message);
        QueueBrowser browser = null;
        try {
            Queue queue = session.createQueue(queueName);
            browser = session.createBrowser(queue);
            return browser.getEnumeration().hasMoreElements();
        } catch (JMSException | RuntimeException e) {
            // falha da fila ou do browser: não descarta a conexão compartilhada (BR-3, BR-9)
            throw failure(message, e);
        } finally {
            closeQuietly(browser);
            closeQuietly(session);
        }
    }

    /**
     * Abre a sessão própria de um ciclo na conexão compartilhada. Só aqui uma {@link JMSException} descarta a
     * conexão compartilhada (BR-10): a falha vem da própria conexão ({@link #sharedConnection()} ou
     * {@code createSession}), não de uma fila.
     */
    private Session cycleSession(String message) {
        Connection shared = null;
        try {
            shared = sharedConnection();
            return shared.createSession(false, Session.AUTO_ACKNOWLEDGE);
        } catch (JMSException | RuntimeException e) {
            if (e instanceof JMSException) {
                discard(shared);
            }
            throw failure(message, e);
        }
    }

    /** Fecha a conexão compartilhada ao destruir o bean. */
    @PreDestroy
    void shutdown() {
        Connection current;
        synchronized (connectionLock) {
            current = connection;
            connection = null;
        }
        if (current != null) {
            try {
                current.close();
            } catch (JMSException e) {
                log.warn("Falha ao fechar a conexão JMS compartilhada: {}", e.getMessage());
            }
        }
    }

    /** Conexão compartilhada, criada e iniciada sob demanda na primeira chamada (thread-safe). */
    private Connection sharedConnection() throws JMSException {
        Connection current = connection;
        if (current != null) {
            return current;
        }
        synchronized (connectionLock) {
            if (connection == null) {
                Connection created = connectionFactory.createConnection();
                try {
                    created.setExceptionListener(e -> {
                        log.warn("Conexão JMS compartilhada perdida: {}", e.getMessage());
                        discard(created);
                    });
                    created.start();
                } catch (JMSException | RuntimeException e) {
                    closeQuietly(created);
                    throw e;
                }
                connection = created;
            }
            return connection;
        }
    }

    /**
     * Descarta a conexão compartilhada após uma falha: zera o campo só se ainda for a mesma instância (sob o
     * {@code connectionLock}) e a fecha em silêncio, para a próxima chamada abrir uma nova (BR-10).
     */
    private void discard(Connection failed) {
        if (failed == null) {
            return;
        }
        synchronized (connectionLock) {
            if (connection == failed) {
                connection = null;
            }
        }
        closeQuietly(failed);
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

    private static void closeQuietly(AutoCloseable closeable) {
        if (closeable != null) {
            try {
                closeable.close();
            } catch (Exception ignored) {
                // a falha original é a que importa
            }
        }
    }

    /** Conexão de um ciclo: sessão e consumidor próprios, na fila do gatilho. */
    private static final class CycleConnection implements RequestQueueConnection {

        private final String queueName;
        private final Session session;
        private final MessageConsumer consumer;

        CycleConnection(String queueName, Session session, MessageConsumer consumer) {
            this.queueName = queueName;
            this.session = session;
            this.consumer = consumer;
        }

        @Override
        public Optional<InboundAuthorizationMessageDto> receive(Duration wait) {
            try {
                Message message = consumer.receive(wait.toMillis());
                if (message == null) {
                    return Optional.empty();
                }
                return Optional.of(toDto(message));
            } catch (JMSException | RuntimeException e) {
                throw failure("Falha ao ler a fila de requisição " + queueName, e);
            }
        }

        @Override
        public void close() {
            try {
                session.close();
            } catch (JMSException e) {
                throw failure("Falha ao fechar a fila de requisição " + queueName, e);
            }
        }
    }
}
