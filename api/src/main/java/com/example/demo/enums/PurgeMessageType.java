// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.enums;

/** Tipo da mensagem da execução do purge (ENT-6). */
public enum PurgeMessageType {

    /** Rastreio, só com o debug ligado. */
    TRACE,

    /** Sucesso de checkpoint. */
    CHECKPOINT_SUCCESS,

    /** Erro. */
    ERROR
}
