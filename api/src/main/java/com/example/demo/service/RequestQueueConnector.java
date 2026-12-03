// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

/**
 * Porta de EXT-1 (fila de requisição de autorização) por ciclo: abre a fila identificada pelo gatilho e verifica,
 * sem consumir, se há solicitações (D-6). Cada ciclo tem a sua própria {@link RequestQueueConnection}, o que
 * permite ciclos simultâneos (BR-9).
 *
 * <p>Falhas técnicas são {@link RequestQueueException}, com os dois códigos de erro da fila.
 */
public interface RequestQueueConnector {

    /**
     * Abre a fila pelo nome e devolve a conexão do ciclo.
     *
     * @throws RequestQueueException se a fila não abre (M001)
     */
    RequestQueueConnection open(String queueName);

    /**
     * Verifica, sem consumir, se há solicitações na fila.
     *
     * @throws RequestQueueException se a verificação falha
     */
    boolean hasPendingRequests(String queueName);
}
