// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeRunContextDto;
import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.enums.PurgeStoreStatus;
import org.springframework.stereotype.Component;

/**
 * Implementação padrão da regra do purge, até a funcionalidade que a define ser entregue: não expurga nada
 * (DEC-0184; plano, D-8).
 */
@Component
public class NoPendingAuthorizationPurgeRule implements PendingAuthorizationPurgeRule {

    @Override
    public boolean isDetailToPurge(PendingAuthorizationDetail detail, PurgeRunContextDto context) {
        return false;
    }

    /** Nunca é chamado, pois nenhum detalhe é para expurgar; nada é expurgado, então não responde sucesso. */
    @Override
    public PurgeStoreResultDto<Void> purgeDetail(PendingAuthorizationDetail detail) {
        return new PurgeStoreResultDto<>(PurgeStoreStatus.FAILED, PurgeStoreStatus.FAILED.name(), null);
    }

    @Override
    public boolean isSummaryToPurge(PendingAuthorizationSummary summary, PurgeRunContextDto context) {
        return false;
    }

    /** Nunca é chamado, pois nenhum resumo é para expurgar; nada é expurgado, então não responde sucesso. */
    @Override
    public PurgeStoreResultDto<Void> purgeSummary(PendingAuthorizationSummary summary) {
        return new PurgeStoreResultDto<>(PurgeStoreStatus.FAILED, PurgeStoreStatus.FAILED.name(), null);
    }
}
