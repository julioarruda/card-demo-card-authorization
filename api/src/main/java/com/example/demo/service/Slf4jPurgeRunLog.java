// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeRunMessageDto;
import org.springframework.stereotype.Component;

/** Mensagens da execução do purge no log da aplicação (ENT-6; plano, D-9). */
@Component
public class Slf4jPurgeRunLog implements PurgeRunLog {

    @Override
    public void show(PurgeRunMessageDto message) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
