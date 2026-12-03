// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.CycleTriggerDto;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * Esqueleto do lançador que emula o gatilho da fila e inicia ciclos (BR-10, BR-9; D-4, D-5). Implementado em
 * T-07; até lá não inicia sozinho ({@link #isAutoStartup()} é falso) e {@link #start()}, {@link #stop()} e
 * {@link #trigger(CycleTriggerDto)} lançam {@link UnsupportedOperationException}.
 *
 * <p>A porta da fila vem por {@link ObjectProvider}: o adaptador JMS só existe com o receptor ligado.
 */
@Component
public class AuthorizationCycleLauncher implements SmartLifecycle {

    private final AuthorizationCycleService cycleService;
    private final ObjectProvider<RequestQueueConnector> connectorProvider;
    private final AuthorizationProperties properties;

    public AuthorizationCycleLauncher(AuthorizationCycleService cycleService,
            ObjectProvider<RequestQueueConnector> connectorProvider, AuthorizationProperties properties) {
        this.cycleService = cycleService;
        this.connectorProvider = connectorProvider;
        this.properties = properties;
    }

    @Override
    public void start() {
        throw new UnsupportedOperationException("A implementar em T-07");
    }

    @Override
    public void stop() {
        throw new UnsupportedOperationException("A implementar em T-07");
    }

    @Override
    public boolean isRunning() {
        return false;
    }

    /** Não inicia sozinho até T-07. */
    @Override
    public boolean isAutoStartup() {
        return false;
    }

    /** Inicia por último e para primeiro, depois de o resto do contexto estar pronto. */
    @Override
    public int getPhase() {
        return Integer.MAX_VALUE;
    }

    /** Inicia um ciclo para o gatilho dado. */
    public void trigger(CycleTriggerDto trigger) {
        throw new UnsupportedOperationException("A implementar em T-07");
    }
}
