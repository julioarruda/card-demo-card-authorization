// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.enums;

/** Resultado de obter o acesso ao banco de autorizações (D-7). */
public enum StoreAccessObtainResult {

    /** O acesso foi obtido agora. */
    OBTAINED,

    /** A thread já tinha o acesso obtido. */
    ALREADY_OBTAINED
}
