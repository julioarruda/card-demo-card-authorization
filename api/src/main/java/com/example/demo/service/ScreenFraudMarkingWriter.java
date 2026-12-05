// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.service;

import com.example.demo.entity.AuthorizationFraud;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Porta das gravações da marcação de fraude pela tela (PF5, plano D-7). O adaptador é {@code JpaScreenFraudMarkingWriter}
 * (bean {@code jpaScreenFraudMarkingWriter}); os testes o trocam por um substituto que pode falhar (D-12).
 *
 * <p>Todas as operações rodam na transação de quem chama (a unidade de trabalho de PF5): o Registro de fraude (ENT-3,
 * {@code authorization_fraud}) e o Detalhe (ENT-1, {@code pending_authorization_detail}) mudam juntos ou nenhum muda
 * (BR-9, NFR-1). Nenhuma operação engole exceção: qualquer falha sobe e desfaz a transação inteira.
 */
public interface ScreenFraudMarkingWriter {

    /**
     * Se existe Registro de fraude para a chave (cartão, timestamp da autorização), lido com bloqueio na transação
     * corrente.
     */
    boolean fraudRecordExists(String cardNumber, LocalDateTime authTimestamp);

    /** Insere o Registro de fraude inteiro, na transação corrente (nunca mescla um registro existente). */
    void insertFraudRecord(AuthorizationFraud record);

    /**
     * Atualiza só o indicador de fraude e a data de relato do Registro de fraude da chave exata, na transação corrente
     * (DEC-0006).
     *
     * @throws RuntimeException se a atualização falha, inclusive quando não afeta exatamente uma linha
     */
    void updateFraudIndicator(String cardNumber, LocalDateTime authTimestamp, String authFraud,
            LocalDate fraudReportDate);

    /**
     * Grava só o status de fraude ({@code auth_fraud}, F ou R) e a data de relato ({@code fraud_report_date}) do
     * Detalhe de id dado, na transação corrente.
     *
     * @throws RuntimeException se a gravação falha, inclusive quando não afeta exatamente uma linha
     */
    void updateDetailFraudStatus(Long detailId, String authFraud, LocalDate fraudReportDate);
}
