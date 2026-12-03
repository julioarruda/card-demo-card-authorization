// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.dto;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Gatilho de um ciclo (ENT-1, EVT-1 {@code CycleTrigger}): a fila de requisição e os dados de gatilho. */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class CycleTriggerDto {

    /** Nome da fila de requisição do ciclo; obrigatório (nulo, vazio ou só espaços = ausente). */
    private String queueName;

    /** Dados de gatilho; opcionais, guardados sem outro uso. */
    private String triggerData;
}
