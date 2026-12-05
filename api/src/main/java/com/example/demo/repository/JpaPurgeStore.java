// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.repository;

import com.example.demo.dto.PurgeDetailDto;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.service.PurgeStore;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptador JPA da porta {@link PurgeStore} (011, D-5). Todos os métodos exigem a transação do grupo de resumos
 * aberta pelo purge ({@link Propagation#MANDATORY}). Exclusões e {@code UPDATE} afetam exatamente uma linha, senão
 * falham; nenhuma exceção é engolida. O número do cartão nunca é lido.
 */
@Component("jpaPurgeStore")
@Transactional(propagation = Propagation.MANDATORY)
public class JpaPurgeStore implements PurgeStore {

    private static final Limit ONE = Limit.of(1);

    private final PendingAuthorizationSummaryRepository summaries;
    private final PendingAuthorizationDetailRepository details;

    public JpaPurgeStore(PendingAuthorizationSummaryRepository summaries,
            PendingAuthorizationDetailRepository details) {
        this.summaries = summaries;
        this.details = details;
    }

    @Override
    public Optional<Long> readNextSummary(Long afterAccountId) {
        long after = afterAccountId == null ? Long.MIN_VALUE : afterAccountId;
        return summaries.findFirstByAccountIdGreaterThanOrderByAccountIdAsc(after)
                .map(PendingAuthorizationSummary::getAccountId);
    }

    @Override
    public Optional<PurgeDetailDto> readNextDetail(long accountId, PurgeDetailDto after) {
        return (after == null
                ? details.findFirstForPurge(accountId, ONE)
                : details.findNextForPurge(accountId, after.getAuthorizationDate(), after.getAuthorizationTime(), ONE))
                .stream().findFirst();
    }

    @Override
    public void deleteDetail(long detailId) {
        requireOneRow(details.deleteDetailById(detailId), "exclusão do detalhe");
    }

    @Override
    public void subtractTotals(long accountId, int approvedCount, BigDecimal approvedAmount, int declinedCount,
            BigDecimal declinedAmount) {
        requireOneRow(summaries.subtractTotals(accountId, approvedCount, approvedAmount, declinedCount,
                declinedAmount), "ajuste dos totais do resumo");
    }

    @Override
    public void deleteSummary(long accountId) {
        requireOneRow(summaries.deleteSummary(accountId), "exclusão do resumo");
    }

    private static void requireOneRow(int affected, String operation) {
        if (affected != 1) {
            throw new IllegalStateException(
                    "Esperada exatamente uma linha afetada na " + operation + ", mas foram " + affected);
        }
    }
}
