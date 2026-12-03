// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

import com.example.demo.dto.AuthorizationCycleResultDto;
import com.example.demo.dto.CycleTriggerDto;
import java.time.Duration;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Esqueleto do serviço que executa um ciclo de processamento de forma síncrona a partir de um gatilho (UC-1, D-3
 * e D-9). Implementado em T-03; até lá {@link #runCycle} lança {@link UnsupportedOperationException}.
 *
 * <p>A porta da fila vem por {@link ObjectProvider}: o adaptador JMS só existe com o receptor ligado.
 */
@Service
public class AuthorizationCycleService {

    /** Limite de solicitações lidas por ciclo (não configurável, D-3). */
    public static final int REQUEST_LIMIT = 500;

    /** Espera máxima por uma solicitação (não configurável, D-3). */
    public static final Duration READ_WAIT = Duration.ofSeconds(5);

    /** Falhas de leitura seguidas que terminam o ciclo (não configurável, D-3). */
    public static final int MAX_CONSECUTIVE_READ_FAILURES = 3;

    private final ObjectProvider<RequestQueueConnector> connectorProvider;
    private final AuthorizationStoreAccess storeAccess;
    private final AuthorizationProcessingService processingService;
    private final ErrorLogService errorLogService;

    public AuthorizationCycleService(ObjectProvider<RequestQueueConnector> connectorProvider,
            AuthorizationStoreAccess storeAccess, AuthorizationProcessingService processingService,
            ErrorLogService errorLogService) {
        this.connectorProvider = connectorProvider;
        this.storeAccess = storeAccess;
        this.processingService = processingService;
        this.errorLogService = errorLogService;
    }

    /** Executa um ciclo completo para o gatilho e só retorna quando ele termina. */
    public AuthorizationCycleResultDto runCycle(CycleTriggerDto trigger) {
        throw new UnsupportedOperationException("A implementar em T-03");
    }
}
