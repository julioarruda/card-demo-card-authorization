// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.repository;

import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.service.PendingAuthorizationSummaryReader;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptador JPA da porta {@link PendingAuthorizationSummaryReader} (ENT-4, {@code pending_authorization_summary}).
 *
 * <p>Leitura por {@code account_id} com {@code findById}, em transação {@code readOnly}, sem bloqueio e sem
 * gravação (BR-7). Linha ausente é {@link Optional#empty()}; qualquer outra falha de acesso sobe como exceção,
 * sem ser engolida nem virar vazio, pois o serviço a converte em V004.
 */
@Component
public class JpaPendingAuthorizationSummaryReader implements PendingAuthorizationSummaryReader {

    private final PendingAuthorizationSummaryRepository repository;

    public JpaPendingAuthorizationSummaryReader(PendingAuthorizationSummaryRepository repository) {
        this.repository = repository;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PendingAuthorizationSummary> findByAccountId(Long accountId) {
        Objects.requireNonNull(accountId, "accountId");
        return repository.findById(accountId);
    }
}
