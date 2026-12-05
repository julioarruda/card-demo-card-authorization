// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.dto;

import com.example.demo.enums.PurgeStoreStatus;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Resultado de uma operação de banco do purge (BR-12; plano, D-6): o status, o código do resultado (o nome do status,
 * seguido do SQLState quando a falha vem do banco; nunca a mensagem da exceção) e o registro lido, se houver.
 *
 * @param <T> o tipo do registro devolvido pela operação
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurgeStoreResultDto<T> {

    /** Status da operação. */
    private PurgeStoreStatus status;

    /** Código do resultado. */
    private String resultCode;

    /** Registro lido; {@code null} se a operação não devolve registro. */
    private T record;
}
