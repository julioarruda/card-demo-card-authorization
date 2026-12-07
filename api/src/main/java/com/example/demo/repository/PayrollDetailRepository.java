// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.repository;

import com.example.demo.entity.PayrollDetail;
import com.example.demo.entity.PayrollDetailId;
import java.math.BigDecimal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Escrita dos Detalhes de folha (ENT-4, tabela {@code payroll_detail}) pela totalização (013, D-4). Os comandos não
 * leem os detalhes existentes e não passam pelo contexto de persistência.
 */
@Repository
public interface PayrollDetailRepository extends JpaRepository<PayrollDetail, PayrollDetailId> {

    /** Apaga os detalhes da chave, num {@code DELETE}. Devolve as linhas afetadas. */
    @Modifying
    @Query("delete from PayrollDetail d where d.paymentKey = :paymentKey")
    int deleteByPaymentKey(@Param("paymentKey") String paymentKey);

    /**
     * Cria um detalhe da chave, num {@code INSERT} nativo. A descrição pode ser nula; o {@code cast} dá o tipo ao
     * parâmetro nulo. Devolve as linhas afetadas.
     */
    @Modifying
    @Query(value = "insert into payroll_detail (payment_key, line_number, employee_id, pay_period, payment_type,"
            + " amount, description) values (:paymentKey, :lineNumber, :employeeId, :payPeriod, :paymentType,"
            + " :amount, cast(:description as varchar(50)))", nativeQuery = true)
    int insertDetail(@Param("paymentKey") String paymentKey, @Param("lineNumber") String lineNumber,
            @Param("employeeId") String employeeId, @Param("payPeriod") String payPeriod,
            @Param("paymentType") String paymentType, @Param("amount") BigDecimal amount,
            @Param("description") String description);
}
