// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.service;

import com.example.demo.dto.PurgeDetailDto;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * Porta de leitura e gravação do purge das autorizações expiradas (plano, "Contracts" e D-5), sobre as tabelas
 * {@code pending_authorization_summary} (ENT-1) e {@code pending_authorization_detail} (ENT-2). O adaptador é
 * {@code JpaPurgeStore} (bean {@code jpaPurgeStore}); os testes o trocam por um substituto que pode falhar (D-9).
 *
 * <p>Todos os métodos exigem a transação do grupo de resumos aberta pelo purge. Toda falha técnica sobe como
 * {@link RuntimeException}; "não há mais" é {@link Optional#empty()}.
 */
public interface PurgeStore {

    /**
     * O próximo resumo: o {@code account_id} do primeiro resumo com conta maior que a dada.
     *
     * @param afterAccountId a conta do último resumo lido; {@code null} para o primeiro de todos
     * @return a conta do próximo resumo; vazio se não há mais resumos
     */
    Optional<Long> readNextSummary(Long afterAccountId);

    /**
     * O próximo detalhe da conta, em ({@code authorization_date}, {@code authorization_time}) crescente.
     *
     * @param accountId a conta do resumo em processamento
     * @param after     o último detalhe lido da conta; {@code null} para o primeiro
     * @return o próximo detalhe; vazio se não há mais detalhes da conta
     */
    Optional<PurgeDetailDto> readNextDetail(long accountId, PurgeDetailDto after);

    /** Exclui o detalhe de {@code id} dado: exatamente uma linha, senão falha. */
    void deleteDetail(long detailId);

    /**
     * Subtrai, num {@code UPDATE} relativo, a contagem e o valor de aprovadas e de recusadas do resumo da conta:
     * exatamente uma linha, senão falha. Nenhuma outra coluna muda.
     */
    void subtractTotals(long accountId, int approvedCount, BigDecimal approvedAmount, int declinedCount,
            BigDecimal declinedAmount);

    /** Exclui o resumo da conta: exatamente uma linha, senão falha. */
    void deleteSummary(long accountId);
}
