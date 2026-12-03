// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

import com.example.demo.dto.InboundAuthorizationMessageDto;
import java.time.Duration;
import java.util.Optional;

/** Conexão de um ciclo com a fila de requisição (EVT-2): lê uma solicitação por vez e fecha só o que é do ciclo. */
public interface RequestQueueConnection {

    /**
     * Lê a próxima solicitação, esperando até {@code wait}; vazio se nenhuma chegou na espera (não é erro).
     *
     * @throws RequestQueueException se a leitura falha (M003)
     */
    Optional<InboundAuthorizationMessageDto> receive(Duration wait);

    /**
     * Fecha a conexão do ciclo.
     *
     * @throws RequestQueueException se o fechamento falha (M005)
     */
    void close();
}
