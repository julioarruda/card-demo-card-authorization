// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeRunMessageDto;

/**
 * Porta das mensagens da execução do purge (ENT-6; plano, D-9). A implementação é {@code Slf4jPurgeRunLog}, que
 * escreve no log da aplicação.
 */
public interface PurgeRunLog {

    /**
     * Mostra a mensagem no registro da execução.
     *
     * @param message a mensagem
     */
    void show(PurgeRunMessageDto message);
}
