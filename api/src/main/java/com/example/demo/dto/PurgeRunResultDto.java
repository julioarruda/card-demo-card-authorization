// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.dto;

import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Resultado de uma execução do purge: código de término, parâmetros efetivos, data de referência e contadores. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurgeRunResultDto {

    /** Código de término: 0 (fim normal) ou 16 (falha). */
    private int exitCode;

    /** Parâmetros efetivos da execução (ENT-1). */
    private PurgeParametersDto parameters;

    /** Data de referência da execução. */
    private LocalDate referenceDate;

    /** Contadores ao fim da execução (ENT-3). */
    private PurgeCountersDto counters;
}
