// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.service;

import com.example.demo.dto.PayrollDetailDto;
import com.example.demo.dto.PayrollInputEntryDto;
import com.example.demo.dto.PayrollInputRecordDto;
import com.example.demo.dto.PayrollSummaryDto;
import java.util.List;
import java.util.Optional;

/**
 * Porta de leitura e gravação da totalização de folha de pagamento (plano, "Contracts" e D-4), sobre as tabelas
 * {@code payroll_input_record} (ENT-1), {@code payroll_input_entry} (ENT-2), {@code payroll_summary} (ENT-3) e
 * {@code payroll_detail} (ENT-4). O adaptador é o bean {@code jpaPayrollTotalsStore}; os testes o trocam por um
 * substituto que pode falhar (D-7).
 *
 * <p>Todos os métodos exigem uma transação aberta pelo serviço. Toda falha técnica sobe como
 * {@link RuntimeException}; "não há mais" é {@link Optional#empty()}.
 */
public interface PayrollTotalsStore {

    /**
     * O próximo Registro de entrada de folha: o de menor {@code id} maior que o dado.
     *
     * @param afterId o {@code id} do último registro lido; {@code null} para o primeiro de todos
     * @return o próximo registro; vazio se não há mais registros
     */
    Optional<PayrollInputRecordDto> readNextRecord(Long afterId);

    /**
     * Até {@code limit} lançamentos do registro de entrada, em {@code position} crescente.
     *
     * @param inputRecordId o {@code id} do registro de entrada
     * @param limit o número máximo de lançamentos devolvidos
     */
    List<PayrollInputEntryDto> readEntries(long inputRecordId, int limit);

    /**
     * Substitui o resumo e os detalhes da chave do resumo, na ordem: apaga os detalhes da chave, apaga o resumo da
     * chave (0 ou 1 linha), insere o resumo (1 linha) e insere cada detalhe na ordem da lista (1 linha cada).
     * Qualquer outro resultado lança exceção.
     */
    void replaceSummary(PayrollSummaryDto summary, List<PayrollDetailDto> details);
}
