// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.repository;

import com.example.demo.dto.PaymentRecordDto;
import com.example.demo.entity.PaymentRecord;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Leitura dos Registros de pagamento (ENT-2, tabela {@code payment_record}) para a totalização (012, D-4). Só
 * leitura: a totalização nunca grava nessa tabela.
 */
@Repository
public interface PaymentRecordRepository extends JpaRepository<PaymentRecord, Long> {

    /**
     * Os registros com {@code id} maior que o dado, em {@code id} crescente, projetados em {@link PaymentRecordDto}
     * (fora do contexto de persistência). Chamar com {@code Limit.of(1)} para obter o próximo registro; para o
     * primeiro de todos, {@code afterId = Long.MIN_VALUE}.
     */
    @Query("select new com.example.demo.dto.PaymentRecordDto(r.id, r.paymentKey, r.transactionAmount,"
            + " r.transactionType) from PaymentRecord r where r.id > :afterId order by r.id asc")
    List<PaymentRecordDto> findNextAfter(@Param("afterId") Long afterId, Limit limit);
}
