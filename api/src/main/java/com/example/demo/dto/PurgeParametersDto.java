// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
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

    /** Indicador de debug, {@code Y} (ligado) ou {@code N} (desligado); padrão {@code N}. */
    private String debug = "N";

    /** Construtor com o indicador de debug como booleano: {@code true} vale {@code Y}, {@code false} vale {@code N}. */
    public PurgeParametersDto(int expiryDays, int checkpointFrequency, int checkpointDisplayFrequency,
            boolean debug) {
        this(expiryDays, checkpointFrequency, checkpointDisplayFrequency, debug ? "Y" : "N");
    }

    /** Se o debug está ligado (derivado de {@link #getDebug()}; não faz parte do JSON). */
    @JsonIgnore
    public boolean isDebug() {
        return "Y".equals(debug);
    }
}
