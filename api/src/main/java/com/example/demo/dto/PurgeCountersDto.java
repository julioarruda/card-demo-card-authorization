// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Contadores da execução do purge (ENT-3): só em memória, zerados no início de cada execução e nunca mostrados em
 * mensagem (BR-11).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurgeCountersDto {

    /** Resumos lidos. */
    private long summariesRead;

    /** Resumos expurgados. */
    private long summariesPurged;

    /** Detalhes lidos. */
    private long detailsRead;

    /** Detalhes expurgados. */
    private long detailsPurged;

    /** Resumos desde o último checkpoint. */
    private int summariesSinceCheckpoint;

    /** Checkpoints desde a última mensagem de sucesso. */
    private int checkpointsSinceMessage;

    /** Contador do identificador do checkpoint, de 0 a 9999. */
    private int checkpointIdCounter;
}
