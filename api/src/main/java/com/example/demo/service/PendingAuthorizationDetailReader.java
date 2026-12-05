// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.service;

import com.example.demo.entity.PendingAuthorizationDetail;
import java.time.LocalDate;
import java.util.Optional;

/**
 * Porta de leitura do Detalhe de autorização pendente (ENT-1, tabela {@code pending_authorization_detail}) do detalhe
 * da autorização (plano, D-5 e D-6). O adaptador é {@code JpaPendingAuthorizationDetailReader} (bean
 * {@code jpaPendingAuthorizationDetailReader}); os testes o trocam por um substituto que pode falhar (D-12).
 *
 * <p>Só leitura, sem bloqueio e sem gravação: exibir não altera nada (AC-1). A identidade do Detalhe é a conta mais a
 * data e a hora da autorização ({@code authorization_date}, {@code authorization_time} no formato {@code HHMMSSmmm}).
 * "Não encontrado" é {@link Optional#empty()}; qualquer falha técnica sobe como exceção (W001, W002).
 */
public interface PendingAuthorizationDetailReader {

    /**
     * O Detalhe selecionado: o da conta com exatamente a data e a hora da autorização dadas.
     *
     * @param accountId         o ID da conta
     * @param authorizationDate a data da autorização ({@code authorization_date})
     * @param authorizationTime a hora da autorização, {@code HHMMSSmmm} ({@code authorization_time})
     * @return o Detalhe; vazio se não existe para a conta
     */
    Optional<PendingAuthorizationDetail> findSelected(Long accountId, LocalDate authorizationDate,
            String authorizationTime);

    /**
     * O Detalhe seguinte ao dado, da mesma conta, na ordem da lista (data e hora da autorização decrescentes): o de
     * (data, hora) imediatamente menor (D-6).
     *
     * @param accountId         o ID da conta
     * @param authorizationDate a data da autorização exibida
     * @param authorizationTime a hora da autorização exibida, {@code HHMMSSmmm}
     * @return o Detalhe seguinte; vazio se a autorização dada é a última da conta
     */
    Optional<PendingAuthorizationDetail> findNext(Long accountId, LocalDate authorizationDate,
            String authorizationTime);
}
