// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.repository;

import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.entity.AuthorizationFraudId;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/**
 * Acesso ao Registro de fraude (ENT-1).
 *
 * <p>Estende só {@link Repository}, não {@code JpaRepository}: o registro não pode ser gravado por {@code save}, que
 * mescla o registro inteiro (D-10, BR-13). A inserção é feita com {@code persist} por
 * {@link JpaAuthorizationFraudStore}; aqui fica apenas a atualização do indicador de fraude e da data de relato.
 */
public interface AuthorizationFraudRepository extends Repository<AuthorizationFraud, AuthorizationFraudId> {

    /**
     * Atualiza só {@code auth_fraud} e {@code fraud_report_date} do registro da chave exata (cartão e timestamp),
     * sem tocar nas demais colunas (BR-13, BR-14). Exige uma transação ativa.
     *
     * @return o número de linhas afetadas (0 se a chave não existe)
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("UPDATE AuthorizationFraud f SET f.authFraud = :authFraud, f.fraudReportDate = :fraudReportDate"
            + " WHERE f.cardNumber = :cardNumber AND f.authTimestamp = :authTimestamp")
    int updateFraudIndicator(@Param("cardNumber") String cardNumber,
            @Param("authTimestamp") LocalDateTime authTimestamp, @Param("authFraud") String authFraud,
            @Param("fraudReportDate") LocalDate fraudReportDate);

    /**
     * Primeira página da consulta: até 5 registros do cartão exato, na ordem do índice
     * {@code pk_authorization_fraud_xauthfrd} ({@code cardNumber ASC, authTimestamp DESC}). Só leitura (D-4).
     */
    List<AuthorizationFraud> findTop5ByCardNumberOrderByCardNumberAscAuthTimestampDesc(String cardNumber);

    /**
     * Continuação da consulta: até 5 registros do cartão exato com {@code authTimestamp} estritamente anterior a
     * {@code after}, na ordem do índice ({@code cardNumber ASC, authTimestamp DESC}). Só leitura (D-4).
     */
    List<AuthorizationFraud> findTop5ByCardNumberAndAuthTimestampLessThanOrderByCardNumberAscAuthTimestampDesc(
            String cardNumber, LocalDateTime after);
}
