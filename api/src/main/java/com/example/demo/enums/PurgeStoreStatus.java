// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.enums;

/** Resultado de uma operação de banco do purge (BR-12; plano, D-6). */
public enum PurgeStoreStatus {

    /** Um registro foi lido. */
    RECORD_READ,

    /** Não há mais detalhes sob o resumo corrente. */
    NO_MORE_DETAILS,

    /** Fim dos dados. */
    END_OF_DATA,

    /** A operação terminou com sucesso. */
    SUCCESS,

    /** Registro não encontrado. */
    NOT_FOUND,

    /** Banco indisponível. */
    UNAVAILABLE,

    /** A operação falhou. */
    FAILED
}
