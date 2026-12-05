// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.repository;

import com.example.demo.entity.PendingAuthorizationDetail;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Acesso aos detalhes das autorizações pendentes. Um resumo pode ter 100 000 detalhes (AC-33): não há leitura que
 * traga a lista inteira de uma conta; só a gravação de um novo detalhe e a contagem.
 */
@Repository
public interface PendingAuthorizationDetailRepository extends JpaRepository<PendingAuthorizationDetail, Long> {

    long countByAccountId(Long accountId);

    /**
     * O Detalhe selecionado (009, D-5): o da conta com exatamente a data e a hora dadas. Sem bloqueio.
     */
    @Query("select d from PendingAuthorizationDetail d where d.accountId = :accountId"
            + " and d.authorizationDate = :authorizationDate and d.authorizationTime = :authorizationTime")
    Optional<PendingAuthorizationDetail> findSelected(@Param("accountId") Long accountId,
            @Param("authorizationDate") LocalDate authorizationDate,
            @Param("authorizationTime") String authorizationTime);

    /**
     * O Detalhe seguinte da mesma conta (009, D-6): o primeiro com (data, hora) estritamente menor que a dada, na
     * ordem decrescente (data e depois hora), com {@code LIMIT 1}. No mesmo dia, uma hora menor também qualifica.
     * Usa o índice único (conta, data, hora).
     */
    @Query(value = "select * from pending_authorization_detail d where d.account_id = :accountId"
            + " and (d.authorization_date < :authorizationDate"
            + " or (d.authorization_date = :authorizationDate and d.authorization_time < :authorizationTime))"
            + " order by d.authorization_date desc, d.authorization_time desc limit 1", nativeQuery = true)
    Optional<PendingAuthorizationDetail> findNext(@Param("accountId") Long accountId,
            @Param("authorizationDate") LocalDate authorizationDate,
            @Param("authorizationTime") String authorizationTime);

    /**
     * O Detalhe selecionado, bloqueado para gravação (009, D-7): usado só pela unidade de trabalho de PF5.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select d from PendingAuthorizationDetail d where d.accountId = :accountId"
            + " and d.authorizationDate = :authorizationDate and d.authorizationTime = :authorizationTime")
    Optional<PendingAuthorizationDetail> findSelectedForUpdate(@Param("accountId") Long accountId,
            @Param("authorizationDate") LocalDate authorizationDate,
            @Param("authorizationTime") String authorizationTime);
}
