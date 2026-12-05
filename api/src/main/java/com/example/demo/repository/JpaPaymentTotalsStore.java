// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.repository;

import com.example.demo.dto.PaymentRecordDto;
import com.example.demo.service.PaymentTotalsStore;
import java.math.BigDecimal;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptador JPA da porta {@link PaymentTotalsStore} (012, D-4). Todos os métodos exigem a transação aberta pelo
 * serviço ({@link Propagation#MANDATORY}). Nenhuma exceção é engolida e nenhum método escreve em
 * {@code payment_record}. As mensagens de falha não trazem a chave de pagamento nem os valores (NFR-3).
 */
@Component("jpaPaymentTotalsStore")
@Transactional(propagation = Propagation.MANDATORY)
public class JpaPaymentTotalsStore implements PaymentTotalsStore {

    private static final Limit ONE = Limit.of(1);

    private final PaymentRecordRepository records;
    private final PaymentTotalsRepository totals;

    public JpaPaymentTotalsStore(PaymentRecordRepository records, PaymentTotalsRepository totals) {
        this.records = records;
        this.totals = totals;
    }

    @Override
    public Optional<PaymentRecordDto> readNextRecord(Long afterId) {
        long after = afterId == null ? Long.MIN_VALUE : afterId;
        return records.findNextAfter(after, ONE).stream().findFirst();
    }

    @Override
    public void addTotals(String paymentKey, long count, BigDecimal creditAmount, BigDecimal debitAmount,
            BigDecimal netAmount) {
        int updated = totals.addTotals(paymentKey, count, creditAmount, debitAmount, netAmount);
        if (updated == 0) {
            requireOneRow(totals.insertTotals(paymentKey, count, creditAmount, debitAmount, netAmount),
                    "criação dos totais");
        } else {
            requireOneRow(updated, "atualização dos totais");
        }
    }

    private static void requireOneRow(int affected, String operation) {
        if (affected != 1) {
            throw new IllegalStateException(
                    "Esperada exatamente uma linha afetada na " + operation + ", mas foram " + affected);
        }
    }
}
