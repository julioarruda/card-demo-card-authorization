// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeRunMessageDto;
import com.example.demo.enums.PurgeMessageType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * Mensagens da execução do purge no log da aplicação (ENT-6; plano, D-9). O texto da mensagem só traz ID da conta,
 * contagens e código do resultado (NFR-3); nada além do texto é escrito.
 */
@Slf4j
@Component
public class Slf4jPurgeRunLog implements PurgeRunLog {

    @Override
    public void show(PurgeRunMessageDto message) {
        if (message.getType() == PurgeMessageType.ERROR) {
            log.error("{}", message.getText());
        } else {
            log.info("{}", message.getText());
        }
    }
}
