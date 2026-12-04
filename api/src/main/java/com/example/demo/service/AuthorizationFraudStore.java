// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.service;

import com.example.demo.entity.AuthorizationFraud;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Porta da gravação do Registro de fraude (ENT-1). O adaptador é {@code JpaAuthorizationFraudStore}; os testes o
 * trocam por um substituto que pode falhar (D-14).
 *
 * <p>Cada operação roda na sua própria transação e, ao falhar, não deixa nada criado nem alterado (D-10, D-11).
 */
public interface AuthorizationFraudStore {

    /**
     * Insere o registro inteiro, numa transação própria.
     *
     * @throws FraudRecordWriteException se a inserção falha; {@link FraudRecordWriteException#isDuplicateKey()} é
     *         verdadeiro quando a chave (cartão, timestamp) já existe
     */
    void insert(AuthorizationFraud record);

    /**
     * Atualiza só o indicador de fraude e a data de relato do registro da chave exata, numa transação própria
     * (BR-13).
     *
     * @throws FraudRecordWriteException se a atualização falha, inclusive quando nenhuma linha é afetada
     */
    void updateFraudIndicator(String cardNumber, LocalDateTime authTimestamp, String authFraud,
            LocalDate fraudReportDate);
}
