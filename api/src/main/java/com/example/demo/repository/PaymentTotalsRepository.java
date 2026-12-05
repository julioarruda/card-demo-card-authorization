// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.repository;

import com.example.demo.entity.PaymentTotals;
import java.math.BigDecimal;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Escrita dos Totais de pagamento por chave (ENT-1, tabela {@code payment_totals}) pela totalização (012, D-4). Os
 * dois comandos mudam os quatro totais de uma vez; nenhum lê o Totais existente.
 */
@Repository
public interface PaymentTotalsRepository extends JpaRepository<PaymentTotals, String> {

    /**
     * Soma os quatro totais ao Totais da chave, num {@code UPDATE} relativo que só toca as quatro colunas de totais.
     * Devolve o número de linhas afetadas (0 se a chave ainda não tem Totais).
     */
    @Modifying
    @Query("update PaymentTotals t set t.totalCount = t.totalCount + :count,"
            + " t.creditAmount = t.creditAmount + :creditAmount, t.debitAmount = t.debitAmount + :debitAmount,"
            + " t.netAmount = t.netAmount + :netAmount where t.paymentKey = :paymentKey")
    int addTotals(@Param("paymentKey") String paymentKey, @Param("count") long count,
            @Param("creditAmount") BigDecimal creditAmount, @Param("debitAmount") BigDecimal debitAmount,
            @Param("netAmount") BigDecimal netAmount);

    /** Cria o Totais da chave com os quatro valores, num {@code INSERT} nativo. Devolve as linhas afetadas. */
    @Modifying
    @Query(value = "insert into payment_totals (payment_key, total_count, credit_amount, debit_amount, net_amount)"
            + " values (:paymentKey, :count, :creditAmount, :debitAmount, :netAmount)", nativeQuery = true)
    int insertTotals(@Param("paymentKey") String paymentKey, @Param("count") long count,
            @Param("creditAmount") BigDecimal creditAmount, @Param("debitAmount") BigDecimal debitAmount,
            @Param("netAmount") BigDecimal netAmount);
}
