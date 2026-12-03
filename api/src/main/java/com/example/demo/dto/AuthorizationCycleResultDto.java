// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.dto;

import com.example.demo.enums.CycleEndReason;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Resultado de um ciclo: quantas solicitações foram lidas e por que o ciclo terminou. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AuthorizationCycleResultDto {

    /** Solicitações lidas no ciclo (conta toda solicitação lida, BR-1). */
    private int requestsRead;

    /** Motivo do término do ciclo. */
    private CycleEndReason endReason;
}
