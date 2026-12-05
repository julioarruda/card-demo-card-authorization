// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Parâmetros efetivos de uma execução do purge (ENT-1, {@code PurgeEffectiveParameters}); só em memória (NFR-1). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurgeParametersDto {

    /** Dias de expiração, de 1 a 99; padrão 5. */
    private int expiryDays;

    /** Frequência de checkpoint, de 1 a 99999 resumos; padrão 5. */
    private int checkpointFrequency;

    /** Frequência de exibição, de 1 a 99999 checkpoints; padrão 10. */
    private int checkpointDisplayFrequency;

    /** Indicador de debug: ligado só com o valor {@code Y}; padrão desligado. */
    private boolean debug;
}
