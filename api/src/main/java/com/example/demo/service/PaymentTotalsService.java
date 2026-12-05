// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.service;

import com.example.demo.dto.PaymentRecordDto;
import com.example.demo.enums.ErrorLocation;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Totalização de pagamentos por chave (spec 012, UC-1; plano, D-3, D-4 e D-6).
 *
 * <p>Fase de leitura, numa transação só de leitura: lê os Registros de pagamento um a um, em {@code id} crescente,
 * pela porta {@link PaymentTotalsStore}, e acumula por chave, exatamente como veio, a contagem, os créditos (tipo
 * exatamente "C"), os débitos (qualquer outro tipo) e o líquido (BR-1, BR-2, BR-5). Se uma leitura falha, grava um
 * T001 com o total de registros lidos e devolve 16 sem gravar nada (BR-7).
 *
 * <p>Fase de gravação, uma transação por chave, na ordem da primeira aparição: soma os quatro acumulados ao Totais de
 * pagamento da chave, ou o cria (BR-3). Se a gravação de uma chave falha, a transação dela é desfeita, grava um T002 e
 * segue com a próxima (BR-6).
 *
 * <p>O Registro de erro e o log nunca recebem a chave, os valores nem a mensagem da exceção (NFR-3).
 */
@Service
@Slf4j
public class PaymentTotalsService {

    /** Código de retorno do fim normal. */
    public static final int RETURN_CODE_NORMAL = 0;

    /** Código de retorno do término anormal, na falha de leitura (BR-7, DEC-0022). */
    public static final int RETURN_CODE_ABEND = 16;

    private static final String CREDIT_TYPE = "C";
    private static final String RECORDS_READ = "records_read=";

    private final PaymentTotalsStore store;
    private final ErrorLogService errorLogService;
    /** A transação da fase de leitura (D-6). */
    private final TransactionTemplate readTransaction;
    /** A transação de cada chave na fase de gravação (D-6). */
    private final TransactionTemplate keyTransaction;

    public PaymentTotalsService(PaymentTotalsStore store, ErrorLogService errorLogService,
            PlatformTransactionManager transactionManager) {
        this.store = store;
        this.errorLogService = errorLogService;
        this.readTransaction = new TransactionTemplate(transactionManager);
        this.readTransaction.setReadOnly(true);
        this.keyTransaction = new TransactionTemplate(transactionManager);
    }

    /**
     * Executa a totalização uma vez.
     *
     * @return {@link #RETURN_CODE_NORMAL} ou {@link #RETURN_CODE_ABEND}
     */
    public int run() {
        Accumulation accumulation = new Accumulation();
        try {
            readTransaction.executeWithoutResult(status -> readAll(accumulation));
        } catch (RuntimeException failure) {
            // A transação de leitura já foi desfeita pelo TransactionTemplate; nada foi gravado (BR-7).
            record(ErrorLocation.T001, ScreenFraudMarkingException.detailOf(failure),
                    RECORDS_READ + accumulation.recordsRead);
            return RETURN_CODE_ABEND;
        }

        // Sem nenhuma chave acumulada, nada a gravar (AC-8, BR-7).
        accumulation.totalsByKey.forEach(this::write);
        return RETURN_CODE_NORMAL;
    }

    /** D-3, passos 2 e 3: lê até não haver mais registros e acumula cada um na sua chave. */
    private void readAll(Accumulation accumulation) {
        Long lastId = null;
        while (true) {
            Optional<PaymentRecordDto> next = store.readNextRecord(lastId);
            if (next.isEmpty()) {
                return;
            }
            PaymentRecordDto paymentRecord = next.get();
            accumulation.recordsRead++;
            lastId = paymentRecord.getId();
            accumulation.totalsByKey.computeIfAbsent(paymentRecord.getPaymentKey(), key -> new KeyTotals())
                    .add(paymentRecord);
        }
    }

    /** D-3, passo 5: os quatro acumulados da chave na sua própria transação; uma falha desfaz só essa chave. */
    private void write(String paymentKey, KeyTotals totals) {
        try {
            keyTransaction.executeWithoutResult(status -> store.addTotals(paymentKey, totals.count,
                    totals.creditAmount, totals.debitAmount, totals.netAmount));
        } catch (RuntimeException failure) {
            record(ErrorLocation.T002, ScreenFraudMarkingException.detailOf(failure), null);
        }
    }

    /**
     * Grava no Registro de erro, sem chave ({@code event_key} vazio); se a própria gravação falha, só o log fica, sem
     * a mensagem da exceção nem a chave (D-6).
     */
    private void record(ErrorLocation location, String errorCode1, String errorCode2) {
        try {
            errorLogService.record(location, "", errorCode1, errorCode2);
        } catch (RuntimeException e) {
            log.error("error_log_write_failed location_code={} error_code_1={} error_code_2={} write_exception={}",
                    location.getCode(), errorCode1, errorCode2, e.getClass().getSimpleName());
        }
    }

    /** O que a fase de leitura acumula: os totais por chave, na ordem da primeira aparição, e os registros lidos. */
    private static final class Accumulation {

        private final Map<String, KeyTotals> totalsByKey = new LinkedHashMap<>();
        /** Registros lidos com sucesso até agora ({@code records_read} do T001). */
        private int recordsRead;
    }

    /** Os quatro acumulados de uma chave (BR-2). */
    private static final class KeyTotals {

        private long count;
        private BigDecimal creditAmount = BigDecimal.ZERO;
        private BigDecimal debitAmount = BigDecimal.ZERO;
        private BigDecimal netAmount = BigDecimal.ZERO;

        /** Contagem + 1; tipo exatamente "C" credita; qualquer outro debita. Valor zero também entra (BR-5). */
        private void add(PaymentRecordDto paymentRecord) {
            BigDecimal amount = paymentRecord.getTransactionAmount();
            count++;
            if (CREDIT_TYPE.equals(paymentRecord.getTransactionType())) {
                creditAmount = creditAmount.add(amount);
                netAmount = netAmount.add(amount);
            } else {
                debitAmount = debitAmount.add(amount);
                netAmount = netAmount.subtract(amount);
            }
        }
    }
}
