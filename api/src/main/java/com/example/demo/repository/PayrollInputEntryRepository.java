// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.repository;

import com.example.demo.dto.PayrollInputEntryDto;
import com.example.demo.entity.PayrollInputEntry;
import com.example.demo.entity.PayrollInputEntryId;
import java.util.List;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Leitura dos Lançamentos de entrada (ENT-2, tabela {@code payroll_input_entry}) para a totalização (013, D-4). Só
 * leitura: a totalização nunca grava nessa tabela.
 */
@Repository
public interface PayrollInputEntryRepository extends JpaRepository<PayrollInputEntry, PayrollInputEntryId> {

    /**
     * Os lançamentos do registro de entrada, em {@code position} crescente, projetados em
     * {@link PayrollInputEntryDto} (fora do contexto de persistência), em no máximo o número de linhas do
     * {@code limit}.
     */
    @Query("select new com.example.demo.dto.PayrollInputEntryDto(e.position, e.paymentType, e.amount)"
            + " from PayrollInputEntry e where e.inputRecordId = :inputRecordId order by e.position asc")
    List<PayrollInputEntryDto> findByInputRecord(@Param("inputRecordId") Long inputRecordId, Limit limit);
}
