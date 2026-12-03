// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.service;

import com.example.demo.enums.StoreAccessObtainResult;

/**
 * Porta do acesso ao banco de autorizações do ciclo (D-7): obtido no início, usado por todas as unidades e
 * encerrado no fim. Falhas são {@link StoreAccessException}, com os dois códigos que formam o "código de retorno"
 * gravado em I001 e I005.
 */
public interface AuthorizationStoreAccess {

    /**
     * Obtém o acesso para a thread do ciclo; {@link StoreAccessObtainResult#ALREADY_OBTAINED} se a thread já o tem.
     *
     * @throws StoreAccessException se o acesso não pode ser obtido (I001)
     */
    StoreAccessObtainResult obtain();

    /**
     * Encerra o acesso da thread do ciclo.
     *
     * @throws StoreAccessException se o encerramento falha (I005)
     */
    void terminate();

    /** Limpa o estado em memória do acesso depois de cada unidade, para a próxima decidir só com o banco. */
    void resetBetweenUnits();
}
