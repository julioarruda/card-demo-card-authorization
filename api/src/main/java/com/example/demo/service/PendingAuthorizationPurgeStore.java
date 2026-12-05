// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import java.time.LocalDateTime;

/**
 * Porta das operações de banco do purge e da unidade de trabalho (BR-8, BR-12; plano, D-6 e D-7). O adaptador é
 * {@code JpaPendingAuthorizationPurgeStore} (bean {@code jpaPendingAuthorizationPurgeStore}).
 *
 * <p>Cada operação devolve um {@link PurgeStoreResultDto} com o status; o serviço avalia o status e trata qualquer
 * resultado inesperado como falha.
 */
public interface PendingAuthorizationPurgeStore {

    /**
     * Abre a transação de trabalho e lê a conta de retomada guardada em {@code purge_checkpoint}.
     *
     * @return o resultado; o registro é a conta do último resumo confirmado, ou {@code null} sem checkpoint guardado
     */
    PurgeStoreResultDto<Long> start();

    /**
     * Lê o resumo seguinte, em ordem crescente de conta.
     *
     * @param afterAccountId a conta depois da qual ler; {@code null} para o primeiro
     * @return o resultado com o resumo lido, ou {@code END_OF_DATA}
     */
    PurgeStoreResultDto<PendingAuthorizationSummary> readNextSummary(Long afterAccountId);

    /**
     * Lê o detalhe seguinte da conta, em ordem crescente de {@code id}.
     *
     * @param accountId     a conta do resumo corrente
     * @param afterDetailId o detalhe depois do qual ler; {@code null} para o primeiro
     * @return o resultado com o detalhe lido, ou {@code NO_MORE_DETAILS}
     */
    PurgeStoreResultDto<PendingAuthorizationDetail> readNextDetail(Long accountId, Long afterDetailId);

    /**
     * Troca a linha de {@code purge_checkpoint}, confirma a transação de trabalho e abre a seguinte.
     *
     * @param checkpointId  o identificador, "RMAD" mais 4 dígitos
     * @param lastAccountId a conta do último resumo confirmado
     * @param writtenAt     a data e hora da gravação
     * @return o resultado da gravação
     */
    PurgeStoreResultDto<Void> writeCheckpoint(String checkpointId, Long lastAccountId, LocalDateTime writtenAt);

    /**
     * Fim normal: apaga a linha de {@code purge_checkpoint} e confirma a transação de trabalho.
     *
     * @return o resultado da confirmação
     */
    PurgeStoreResultDto<Void> finish();

    /** Desfaz a transação de trabalho aberta; nunca lança. */
    void abort();
}
