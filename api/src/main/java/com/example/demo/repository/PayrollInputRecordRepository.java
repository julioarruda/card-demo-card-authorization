// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.repository;

import com.example.demo.dto.PayrollInputRecordDto;
import com.example.demo.entity.PayrollInputRecord;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Leitura dos Registros de entrada de folha (ENT-1, tabela {@code payroll_input_record}) para a totalização (013, D-4).
 * Só leitura: a totalização nunca grava nessa tabela.
 */
@Repository
public interface PayrollInputRecordRepository extends JpaRepository<PayrollInputRecord, Long> {

    /**
     * Os registros com {@code id} maior que o dado, em {@code id} crescente, projetados em
     * {@link PayrollInputRecordDto} (fora do contexto de persistência). Chamar com {@code Limit.of(1)} para obter o
     * próximo registro; para o primeiro de todos, {@code afterId = Long.MIN_VALUE}.
     */
    @Query("select new com.example.demo.dto.PayrollInputRecordDto(r.id, r.paymentKey, r.regularHours,"
            + " r.overtimeHours) from PayrollInputRecord r where r.id > :afterId order by r.id asc")
    List<PayrollInputRecordDto> findNextAfter(@Param("afterId") Long afterId, Limit limit);
}
