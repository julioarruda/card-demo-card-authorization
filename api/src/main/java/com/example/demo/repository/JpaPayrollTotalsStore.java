// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.repository;

import com.example.demo.dto.PayrollDetailDto;
import com.example.demo.dto.PayrollInputEntryDto;
import com.example.demo.dto.PayrollInputRecordDto;
import com.example.demo.dto.PayrollSummaryDto;
import com.example.demo.service.PayrollTotalsStore;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adaptador JPA da porta {@link PayrollTotalsStore} (013, D-4). Todos os métodos exigem a transação aberta pelo
 * serviço ({@link Propagation#MANDATORY}). Nenhuma exceção é engolida e nenhum método escreve em
 * {@code payroll_input_record} nem em {@code payroll_input_entry}. As mensagens de falha não trazem a chave de
 * pagamento nem os valores (NFR-3).
 */
@Component("jpaPayrollTotalsStore")
@Transactional(propagation = Propagation.MANDATORY)
public class JpaPayrollTotalsStore implements PayrollTotalsStore {

    private static final Limit ONE = Limit.of(1);

    private final PayrollInputRecordRepository records;
    private final PayrollInputEntryRepository entries;
    private final PayrollSummaryRepository summaries;
    private final PayrollDetailRepository details;

    public JpaPayrollTotalsStore(PayrollInputRecordRepository records, PayrollInputEntryRepository entries,
            PayrollSummaryRepository summaries, PayrollDetailRepository details) {
        this.records = records;
        this.entries = entries;
        this.summaries = summaries;
        this.details = details;
    }

    @Override
    public Optional<PayrollInputRecordDto> readNextRecord(Long afterId) {
        long after = afterId == null ? Long.MIN_VALUE : afterId;
        return records.findNextAfter(after, ONE).stream().findFirst();
    }

    @Override
    public List<PayrollInputEntryDto> readEntries(long inputRecordId, int limit) {
        return entries.findByInputRecord(inputRecordId, Limit.of(limit));
    }

    @Override
    public void replaceSummary(PayrollSummaryDto summary, List<PayrollDetailDto> detailList) {
        String paymentKey = summary.getPaymentKey();
        details.deleteByPaymentKey(paymentKey);
        int deleted = summaries.deleteByPaymentKey(paymentKey);
        if (deleted > 1) {
            throw new IllegalStateException(
                    "Esperada no máximo uma linha afetada na remoção do resumo, mas foram " + deleted);
        }
        requireOneRow(summaries.insertSummary(paymentKey, summary.getEmployeeId(), summary.getPayPeriod(),
                summary.getGrossPay(), summary.getTaxesWithheld(), summary.getDeductions(), summary.getNetPay(),
                summary.getHoursWorked()), "criação do resumo");
        for (PayrollDetailDto detail : detailList) {
            requireOneRow(details.insertDetail(paymentKey, detail.getLineNumber(), detail.getEmployeeId(),
                    detail.getPayPeriod(), detail.getPaymentType(), detail.getAmount(), detail.getDescription()),
                    "criação do detalhe");
        }
    }

    private static void requireOneRow(int affected, String operation) {
        if (affected != 1) {
            throw new IllegalStateException(
                    "Esperada exatamente uma linha afetada na " + operation + ", mas foram " + affected);
        }
    }
}
