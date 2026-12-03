// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.messaging;

import com.example.demo.service.RequestQueueConnection;
import com.example.demo.service.RequestQueueConnector;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Esqueleto do adaptador JMS da porta {@link RequestQueueConnector} (EXT-1, D-6). Implementado em T-05; até lá os
 * métodos lançam {@link UnsupportedOperationException}. Só existe com {@code authorization.receiver-enabled=true},
 * como o adaptador da 001, para o contexto padrão não exigir broker.
 */
@Component
@ConditionalOnProperty(name = "authorization.receiver-enabled", havingValue = "true")
public class JmsRequestQueueConnector implements RequestQueueConnector {

    @Override
    public RequestQueueConnection open(String queueName) {
        throw new UnsupportedOperationException("A implementar em T-05");
    }

    @Override
    public boolean hasPendingRequests(String queueName) {
        throw new UnsupportedOperationException("A implementar em T-05");
    }
}
