// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.dto;

import com.example.demo.enums.PurgeMessageType;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Mensagem da execução do purge (ENT-6, {@code PurgeRunMessage}), mostrada no registro da execução e não guardada.
 * Nunca traz número do cartão nem valores de transação (NFR-3).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurgeRunMessageDto {

    /** Tipo: rastreio, sucesso de checkpoint ou erro. */
    private PurgeMessageType type;

    /** Texto da mensagem. */
    private String text;

    /** ID da conta; opcional. */
    private Long accountId;

    /** Código do resultado; opcional. */
    private String resultCode;

    /** Total de resumos lidos ou de detalhes lidos; opcional. */
    private Long count;
}
