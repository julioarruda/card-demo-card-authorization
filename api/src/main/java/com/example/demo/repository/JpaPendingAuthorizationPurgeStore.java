// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.repository;

import com.example.demo.dto.PurgeStoreResultDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.service.PendingAuthorizationPurgeStore;
import java.time.LocalDateTime;
import org.springframework.stereotype.Component;

/**
 * Adaptador JPA da porta {@link PendingAuthorizationPurgeStore} (plano, D-6 e D-7), com a transação de trabalho
 * controlada à mão.
 */
@Component
public class JpaPendingAuthorizationPurgeStore implements PendingAuthorizationPurgeStore {

    @Override
    public PurgeStoreResultDto<Long> start() {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public PurgeStoreResultDto<PendingAuthorizationSummary> readNextSummary(Long afterAccountId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public PurgeStoreResultDto<PendingAuthorizationDetail> readNextDetail(Long accountId, Long afterDetailId) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public PurgeStoreResultDto<Void> writeCheckpoint(String checkpointId, Long lastAccountId,
            LocalDateTime writtenAt) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public PurgeStoreResultDto<Void> finish() {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    @Override
    public void abort() {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}
