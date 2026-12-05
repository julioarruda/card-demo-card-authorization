// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.service;

import com.example.demo.entity.PendingAuthorizationDetail;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Porta de leitura dos Detalhes de autorização pendente (ENT-1) da lista paginada da tela de resumo (plano, D-4 e
 * D-7).
 *
 * <p>Só leitura, sem bloqueio e sem gravação (BR-12). A ordem da lista é a da chave da autorização, a mais recente
 * primeiro: {@code authorization_date DESC, authorization_time DESC} (BR-2). A chave é a data e a hora da autorização
 * registradas pelo sistema ({@code authorizationDate} + {@code authorizationTime}, {@code HHMMSSmmm}). Qualquer falha
 * técnica sobe como exceção (V005).
 */
public interface PendingAuthorizationDetailReader {

    /**
     * Até {@code limit} Detalhes da conta, na ordem da lista, a partir da chave dada, inclusive
     * ({@code authorization_date < fromDate OR (authorization_date = fromDate AND authorization_time <= fromTime)}).
     * Sem chave ({@code fromDate} e {@code fromTime} nulos), a partir do início da lista. Cada página pede no máximo
     * seis (NFR-4).
     */
    List<PendingAuthorizationDetail> readPage(Long accountId, LocalDate fromDate, String fromTime, int limit);

    /** O Detalhe da conta com a chave dada; vazio se a conta não tem Detalhe com essa chave. */
    Optional<PendingAuthorizationDetail> findByKey(Long accountId, LocalDate date, String time);
}
