// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeRunContextDto;
import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;

/**
 * Porta da regra do purge (expiração, expurgo de detalhe e de resumo), que pertence a outra funcionalidade (DEC-0184;
 * plano, D-8). A implementação padrão é {@code NoPendingAuthorizationPurgeRule}, que não expurga nada.
 *
 * <p>A implementação grava na transação de trabalho da execução, vinculada à thread, para que o desfazer valha.
 */
public interface PendingAuthorizationPurgeRule {

    /**
     * Se o detalhe deve ser expurgado.
     *
     * @param detail  o detalhe lido
     * @param context os dias de expiração efetivos e a data de referência
     * @return {@code true} se deve ser expurgado
     */
    boolean isDetailToPurge(PendingAuthorizationDetail detail, PurgeRunContextDto context);

    /**
     * Expurga o detalhe.
     *
     * @param detail o detalhe
     * @return o resultado; só {@code SUCCESS} é sucesso
     */
    PurgeStoreResultDto<Void> purgeDetail(PendingAuthorizationDetail detail);

    /**
     * Se o resumo deve ser expurgado, depois do último detalhe dele.
     *
     * @param summary o resumo lido
     * @param context os dias de expiração efetivos e a data de referência
     * @return {@code true} se deve ser expurgado
     */
    boolean isSummaryToPurge(PendingAuthorizationSummary summary, PurgeRunContextDto context);

    /**
     * Expurga o resumo.
     *
     * @param summary o resumo
     * @return o resultado; só {@code SUCCESS} é sucesso
     */
    PurgeStoreResultDto<Void> purgeSummary(PendingAuthorizationSummary summary);
}
