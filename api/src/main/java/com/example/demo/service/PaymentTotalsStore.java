// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.service;

import com.example.demo.dto.PaymentRecordDto;
import java.math.BigDecimal;
import java.util.Optional;

/**
 * Porta de leitura e gravação da totalização de pagamentos por chave (plano, "Contracts" e D-4), sobre as tabelas
 * {@code payment_record} (ENT-2) e {@code payment_totals} (ENT-1). O adaptador é o bean {@code jpaPaymentTotalsStore};
 * os testes o trocam por um substituto que pode falhar (D-7).
 *
 * <p>Todos os métodos exigem uma transação aberta pelo serviço. Toda falha técnica sobe como
 * {@link RuntimeException}; "não há mais" é {@link Optional#empty()}.
 */
public interface PaymentTotalsStore {

    /**
     * O próximo Registro de pagamento: o de menor {@code id} maior que o dado.
     *
     * @param afterId o {@code id} do último registro lido; {@code null} para o primeiro de todos
     * @return o próximo registro; vazio se não há mais registros
     */
    Optional<PaymentRecordDto> readNextRecord(Long afterId);

    /**
     * Soma, num {@code UPDATE} relativo, os quatro totais ao Totais de pagamento da chave; se nenhuma linha muda,
     * cria o Totais com os quatro valores ({@code INSERT}); qualquer outro número de linhas falha.
     */
    void addTotals(String paymentKey, long count, BigDecimal creditAmount, BigDecimal debitAmount,
            BigDecimal netAmount);
}
