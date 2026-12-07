// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.repository;

import com.example.demo.entity.PayrollSummary;
import java.math.BigDecimal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Escrita dos Resumos de folha (ENT-3, tabela {@code payroll_summary}) pela totalização (013, D-4). Os comandos não
 * leem o resumo existente e não passam pelo contexto de persistência.
 */
@Repository
public interface PayrollSummaryRepository extends JpaRepository<PayrollSummary, String> {

    /** Apaga o resumo da chave, num {@code DELETE}. Devolve as linhas afetadas (0 ou 1). */
    @Modifying
    @Query("delete from PayrollSummary s where s.paymentKey = :paymentKey")
    int deleteByPaymentKey(@Param("paymentKey") String paymentKey);

    /** Cria o resumo da chave, num {@code INSERT} nativo. Devolve as linhas afetadas. */
    @Modifying
    @Query(value = "insert into payroll_summary (payment_key, employee_id, pay_period, gross_pay, taxes_withheld,"
            + " deductions, net_pay, hours_worked) values (:paymentKey, :employeeId, :payPeriod, :grossPay,"
            + " :taxesWithheld, :deductions, :netPay, :hoursWorked)", nativeQuery = true)
    int insertSummary(@Param("paymentKey") String paymentKey, @Param("employeeId") String employeeId,
            @Param("payPeriod") String payPeriod, @Param("grossPay") BigDecimal grossPay,
            @Param("taxesWithheld") BigDecimal taxesWithheld, @Param("deductions") BigDecimal deductions,
            @Param("netPay") BigDecimal netPay, @Param("hoursWorked") BigDecimal hoursWorked);
}
