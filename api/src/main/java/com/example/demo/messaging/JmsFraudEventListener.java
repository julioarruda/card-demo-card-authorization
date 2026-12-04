// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.messaging;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.service.AuthorizationFraudService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import jakarta.jms.BytesMessage;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.JMSException;
import jakarta.jms.Message;
import jakarta.jms.MessageListener;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import java.nio.charset.StandardCharsets;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jms.listener.DefaultMessageListenerContainer;
import org.springframework.stereotype.Component;

/**
 * Adaptador JMS de entrada de EVT-1 (D-2): um contêiner de listener próprio sobre a {@link ConnectionFactory},
 * na fila {@code authorization.fraud-event-queue}, com confirmação automática ({@link Session#AUTO_ACKNOWLEDGE}),
 * sem sessão transacionada e sem reentrega. O corpo, {@link TextMessage} ou {@link BytesMessage} em UTF-8, é
 * entregue a {@link AuthorizationFraudService#register(String)}; nada volta ao remetente.
 *
 * <p>Só existe com {@code authorization.receiver-enabled=true}, como {@link JmsRequestQueueConnector}, para o
 * contexto padrão não exigir broker nem {@link ConnectionFactory}. Nenhuma exceção sai do listener: o evento já
 * foi confirmado e nada é tentado de novo. O corpo nunca vai ao log (pode trazer o número do cartão).
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "authorization.receiver-enabled", havingValue = "true")
public class JmsFraudEventListener implements MessageListener {

    private final ConnectionFactory connectionFactory;
    private final AuthorizationProperties properties;
    private final AuthorizationFraudService fraudService;

    private DefaultMessageListenerContainer container;

    public JmsFraudEventListener(ConnectionFactory connectionFactory, AuthorizationProperties properties,
            AuthorizationFraudService fraudService) {
        this.connectionFactory = connectionFactory;
        this.properties = properties;
        this.fraudService = fraudService;
    }

    /** Cria e inicia o contêiner próprio na fila de EVT-1. */
    @PostConstruct
    void start() {
        DefaultMessageListenerContainer created = new DefaultMessageListenerContainer();
        created.setConnectionFactory(connectionFactory);
        created.setDestinationName(properties.getFraudEventQueue());
        created.setPubSubDomain(false);
        created.setSessionTransacted(false);
        created.setSessionAcknowledgeMode(Session.AUTO_ACKNOWLEDGE);
        created.setMessageListener(this);
        created.afterPropertiesSet();
        created.start();
        container = created;
        log.info("Listener de eventos de fraude iniciado na fila {}", properties.getFraudEventQueue());
    }

    /** Para o contêiner e libera a conexão ao destruir o bean. */
    @PreDestroy
    void shutdown() {
        DefaultMessageListenerContainer current = container;
        container = null;
        if (current != null) {
            current.shutdown();
        }
    }

    @Override
    public void onMessage(Message message) {
        try {
            fraudService.register(bodyOf(message));
        } catch (JMSException | RuntimeException e) {
            // o evento não é reentregue (D-2); só a classe da falha vai ao log, sem o corpo nem a mensagem
            log.error("fraud_event_listener_failure exception={}", e.getClass().getName());
        }
    }

    private static String bodyOf(Message message) throws JMSException {
        if (message instanceof TextMessage text) {
            return text.getText();
        }
        if (message instanceof BytesMessage bytes) {
            byte[] content = new byte[(int) bytes.getBodyLength()];
            bytes.readBytes(content);
            return new String(content, StandardCharsets.UTF_8);
        }
        throw new IllegalStateException("Tipo de mensagem não suportado: " + message.getClass().getName());
    }
}
