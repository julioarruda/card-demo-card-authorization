// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.enums;

/** Motivo do término de um ciclo de processamento (BR-3). */
public enum CycleEndReason {

    /** Chegou ao limite de solicitações do ciclo. */
    REQUEST_LIMIT,

    /** A espera terminou sem solicitação disponível. */
    NO_REQUEST_AVAILABLE,

    /** Falhas de leitura seguidas atingiram o máximo (M003). */
    READ_FAILURES,

    /** A fila não abriu (M001). */
    QUEUE_OPEN_FAILED,

    /** O acesso ao banco de autorizações não foi obtido (I001). */
    STORE_ACCESS_FAILED,

    /** Gatilho sem nome de fila (M001 com {@code error_code_2 = MISSING_QUEUE_NAME}, D-10). */
    MISSING_QUEUE_NAME
}
