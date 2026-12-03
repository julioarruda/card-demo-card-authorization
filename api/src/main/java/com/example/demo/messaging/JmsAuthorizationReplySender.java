// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.messaging;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.service.AuthorizationReplySender;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.DeliveryMode;
import jakarta.jms.TextMessage;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jms.core.JmsTemplate;
import org.springframework.stereotype.Component;

/**
 * Adaptador JMS da porta {@link AuthorizationReplySender} (EXT-2, EVT-2): envia o corpo da resposta à fila
 * indicada no reply-to da solicitação, com o mesmo JMSCorrelationID, não persistente (AC-5) e com validade de
 * {@code authorization.reply-validity-ms} (50 000 ms por padrão, AC-6).
 *
 * <p>Só existe com {@code authorization.receiver-enabled=true}; com o receptor desligado não exige broker nem
 * {@link ConnectionFactory}. Falha de envio é {@link AuthorizationReplySender.ReplySendException}.
 */
@Component
@ConditionalOnProperty(name = "authorization.receiver-enabled", havingValue = "true")
public class JmsAuthorizationReplySender implements AuthorizationReplySender {

    private final ConnectionFactory connectionFactory;
    private final AuthorizationProperties properties;

    public JmsAuthorizationReplySender(ConnectionFactory connectionFactory, AuthorizationProperties properties) {
        this.connectionFactory = connectionFactory;
        this.properties = properties;
    }

    @Override
    public void send(String replyTo, String correlationId, String body) {
        if (replyTo == null || replyTo.isBlank()) {
            throw new ReplySendException("Solicitação sem destino de resposta (reply-to)");
        }
        try {
            // Gabarito por envio: a validade vem da configuração no momento do envio; a QoS explícita é
            // o que faz o modo de entrega e o tempo de vida valerem no produtor.
            JmsTemplate template = new JmsTemplate(connectionFactory);
            template.setExplicitQosEnabled(true);
            template.setDeliveryMode(DeliveryMode.NON_PERSISTENT);
            template.setTimeToLive(properties.getReplyValidityMs());
            template.send(replyTo, session -> {
                TextMessage message = session.createTextMessage(body);
                message.setJMSCorrelationID(correlationId);
                return message;
            });
        } catch (Exception e) {
            throw new ReplySendException("Falha ao enviar a resposta para " + replyTo + ": " + e.getMessage(), e);
        }
    }
}
