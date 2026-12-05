// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.repository;

import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.service.PendingAuthorizationDetailReader;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptador JPA da porta {@link PendingAuthorizationDetailReader} (plano, D-5 e D-6). Só leitura: transação
 * {@code readOnly}, sem bloqueio e sem gravação. Vazio é {@link Optional#empty()}; qualquer falha sobe como exceção
 * para o serviço da tela registrar (W001, W002).
 */
@Component
@Transactional(readOnly = true)
public class JpaPendingAuthorizationDetailReader implements PendingAuthorizationDetailReader {

    private final PendingAuthorizationDetailRepository repository;

    public JpaPendingAuthorizationDetailReader(PendingAuthorizationDetailRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<PendingAuthorizationDetail> findSelected(Long accountId, LocalDate authorizationDate,
            String authorizationTime) {
        return repository.findSelected(accountId, authorizationDate, authorizationTime);
    }

    @Override
    public Optional<PendingAuthorizationDetail> findNext(Long accountId, LocalDate authorizationDate,
            String authorizationTime) {
        return repository.findNext(accountId, authorizationDate, authorizationTime);
    }
}
