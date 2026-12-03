// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Solicitação de autorização como lida da fila (EVT-1): corpo, destino da resposta e correlação. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class InboundAuthorizationMessageDto {

    /** Texto delimitado por vírgulas, como chegou. */
    private String body;

    /** Destino da resposta (reply-to do cabeçalho). */
    private String replyTo;

    /** Identificador de correlação do cabeçalho. */
    private String correlationId;
}
