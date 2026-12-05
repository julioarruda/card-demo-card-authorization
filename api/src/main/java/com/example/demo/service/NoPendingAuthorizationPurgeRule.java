// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeRunContextDto;
import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import org.springframework.stereotype.Component;

/**
 * Implementação padrão da regra do purge, até a funcionalidade que a define ser entregue: não expurga nada
 * (DEC-0184; plano, D-8).
 */
@Component
public class NoPendingAuthorizationPurgeRule implements PendingAuthorizationPurgeRule {

    @Override
    public boolean isDetailToPurge(PendingAuthorizationDetail detail, PurgeRunContextDto context) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public PurgeStoreResultDto<Void> purgeDetail(PendingAuthorizationDetail detail) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public boolean isSummaryToPurge(PendingAuthorizationSummary summary, PurgeRunContextDto context) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public PurgeStoreResultDto<Void> purgeSummary(PendingAuthorizationSummary summary) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
