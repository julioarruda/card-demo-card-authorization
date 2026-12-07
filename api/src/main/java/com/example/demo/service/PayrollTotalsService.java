// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.service;

import com.example.demo.dto.PayrollDetailDto;
import com.example.demo.dto.PayrollInputEntryDto;
import com.example.demo.dto.PayrollInputRecordDto;
import com.example.demo.dto.PayrollSummaryDto;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.PayrollPaymentType;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Totalização de folha de pagamento (spec 013, UC-1; plano, D-3, D-4 e D-6).
 *
 * <p>Trata um Registro de entrada de folha por vez, em {@code id} crescente. Numa transação só de leitura, lê o
 * registro e, se a chave tem até 14 caracteres, até 1.000 lançamentos. Recusa a chave com mais de 14 caracteres (F003)
 * e o registro com mais de 999 lançamentos (F004) e segue (BR-1, BR-7, BR-9). Monta o resumo a partir de zero e um
 * detalhe por lançamento (BR-2 a BR-7) e os grava numa transação própria, substituindo o que a chave tinha (BR-8); se
 * a gravação falha, registra F002 e segue. Se a leitura falha, registra F001 com o total de registros lidos e devolve
 * 16; o que já foi gravado fica (BR-10).
 *
 * <p>Os caracteres da chave são contados em code points. O Registro de erro e o log nunca recebem a chave, o ID do
 * funcionário, os valores nem a mensagem da exceção (NFR-3).
 */
@Service
@Slf4j
public class PayrollTotalsService {

    /** Código de retorno do fim normal. */
    public static final int RETURN_CODE_NORMAL = 0;

    /** Código de retorno do término anormal, na falha de leitura (BR-10, DEC-0022). */
    public static final int RETURN_CODE_ABEND = 16;

    /** Tamanho máximo da chave; acima disso o registro é recusado (BR-1). */
    public static final int MAX_KEY_LENGTH = 14;

    /** Número máximo de lançamentos por registro; acima disso o registro é recusado (BR-7). */
    public static final int MAX_ENTRIES = 999;

    /** Limite das horas trabalhadas (BR-6). */
    public static final BigDecimal MAX_HOURS = new BigDecimal("999.99");

    private static final int EMPLOYEE_ID_LENGTH = 8;
    private static final int PAY_PERIOD_LENGTH = 6;
    private static final String LINE_NUMBER_FORMAT = "%03d";
    private static final String RECORDS_READ = "records_read=";

    private final PayrollTotalsStore store;
    private final ErrorLogService errorLogService;
    /** A transação de leitura de cada registro (D-6). */
    private final TransactionTemplate readTransaction;
    /** A transação de gravação de cada chave (D-6). */
    private final TransactionTemplate keyTransaction;

    public PayrollTotalsService(PayrollTotalsStore store, ErrorLogService errorLogService,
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
        Long lastId = null;
        int recordsRead = 0;
        while (true) {
            Optional<InputRecord> next;
            Long afterId = lastId;
            try {
                next = readTransaction.execute(status -> readNext(afterId));
            } catch (RuntimeException failure) {
                // A transação de leitura já foi desfeita; o que foi gravado antes fica gravado (BR-10).
                record(ErrorLocation.F001, ScreenFraudMarkingException.detailOf(failure), RECORDS_READ + recordsRead);
                return RETURN_CODE_ABEND;
            }
            if (next == null || next.isEmpty()) {
                return RETURN_CODE_NORMAL;
            }
            InputRecord input = next.get();
            recordsRead++;
            lastId = input.inputRecord().getId();

            if (input.entries() == null) {
                record(ErrorLocation.F003, null, null);
                continue;
            }
            if (input.entries().size() > MAX_ENTRIES) {
                record(ErrorLocation.F004, null, null);
                continue;
            }
            write(input);
        }
    }

    /**
     * D-3, passo 1: o próximo registro e, se a chave tem até 14 caracteres, até {@code MAX_ENTRIES + 1} lançamentos.
     * Para a chave longa, os lançamentos não são lidos ({@code null}).
     */
    private Optional<InputRecord> readNext(Long afterId) {
        Optional<PayrollInputRecordDto> next = store.readNextRecord(afterId);
        if (next.isEmpty()) {
            return Optional.empty();
        }
        PayrollInputRecordDto inputRecord = next.get();
        List<PayrollInputEntryDto> entries = codePoints(inputRecord.getPaymentKey()) > MAX_KEY_LENGTH
                ? null
                : store.readEntries(inputRecord.getId(), MAX_ENTRIES + 1);
        return Optional.of(new InputRecord(inputRecord, entries));
    }

    /** D-3, passos 5 a 7: monta o resumo e os detalhes e os grava na transação da chave; uma falha desfaz só ela. */
    private void write(InputRecord input) {
        String paymentKey = input.inputRecord().getPaymentKey();
        int keyLength = codePoints(paymentKey);
        String employeeId = paymentKey.substring(0,
                paymentKey.offsetByCodePoints(0, Math.min(EMPLOYEE_ID_LENGTH, keyLength)));
        String payPeriod = paymentKey.substring(
                paymentKey.offsetByCodePoints(paymentKey.length(), -Math.min(PAY_PERIOD_LENGTH, keyLength)));

        BigDecimal grossPay = BigDecimal.ZERO;
        BigDecimal taxesWithheld = BigDecimal.ZERO;
        BigDecimal deductions = BigDecimal.ZERO;
        List<PayrollDetailDto> details = new ArrayList<>(input.entries().size());
        int lineNumber = 0;
        for (PayrollInputEntryDto entry : input.entries()) {
            Optional<PayrollPaymentType> type = PayrollPaymentType.fromName(entry.getPaymentType());
            BigDecimal amount = entry.getAmount();
            if (type.isPresent()) {
                switch (type.get().getCategory()) {
                    case GROSS_PAY -> grossPay = grossPay.add(amount);
                    case TAX -> taxesWithheld = taxesWithheld.add(amount);
                    case DEDUCTION -> deductions = deductions.add(amount);
                }
            }
            lineNumber++;
            details.add(new PayrollDetailDto(String.format(LINE_NUMBER_FORMAT, lineNumber), employeeId, payPeriod,
                    entry.getPaymentType(), amount, type.map(PayrollPaymentType::getDescription).orElse(null)));
        }
        BigDecimal netPay = grossPay.subtract(taxesWithheld).subtract(deductions);

        BigDecimal hoursWorked = input.inputRecord().getRegularHours().add(input.inputRecord().getOvertimeHours());
        if (hoursWorked.compareTo(MAX_HOURS) > 0) {
            hoursWorked = MAX_HOURS;
        }
        hoursWorked = hoursWorked.setScale(2, RoundingMode.DOWN);

        PayrollSummaryDto summary = new PayrollSummaryDto(paymentKey, employeeId, payPeriod, grossPay, taxesWithheld,
                deductions, netPay, hoursWorked);
        try {
            keyTransaction.executeWithoutResult(status -> store.replaceSummary(summary, details));
        } catch (RuntimeException failure) {
            record(ErrorLocation.F002, ScreenFraudMarkingException.detailOf(failure), null);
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

    private static int codePoints(String value) {
        return value.codePointCount(0, value.length());
    }

    /** Um registro lido e os seus lançamentos; {@code entries} é nulo quando a chave passa de 14 caracteres. */
    private record InputRecord(PayrollInputRecordDto inputRecord, List<PayrollInputEntryDto> entries) {
    }
}
