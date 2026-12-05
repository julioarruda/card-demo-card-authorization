// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.repository;

import com.example.demo.dto.PurgeDetailDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import jakarta.persistence.LockModeType;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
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

    /**
     * O primeiro detalhe da conta para o purge (011, D-5): o de (data, hora) menor, projetado sem o número do cartão.
     * Chamar com {@code Limit.of(1)}. Usa o índice único (conta, data, hora).
     */
    @Query("select new com.example.demo.dto.PurgeDetailDto(d.id, d.authorizationDate, d.authorizationTime,"
            + " d.authResponseCode, d.approvedAmount, d.transactionAmount) from PendingAuthorizationDetail d"
            + " where d.accountId = :accountId order by d.authorizationDate asc, d.authorizationTime asc")
    List<PurgeDetailDto> findFirstForPurge(@Param("accountId") Long accountId, Limit limit);

    /**
     * O próximo detalhe da conta para o purge (011, D-5): o primeiro com (data, hora) estritamente maior que a dada,
     * em ordem crescente. Chamar com {@code Limit.of(1)}.
     */
    @Query("select new com.example.demo.dto.PurgeDetailDto(d.id, d.authorizationDate, d.authorizationTime,"
            + " d.authResponseCode, d.approvedAmount, d.transactionAmount) from PendingAuthorizationDetail d"
            + " where d.accountId = :accountId and (d.authorizationDate > :authorizationDate"
            + " or (d.authorizationDate = :authorizationDate and d.authorizationTime > :authorizationTime))"
            + " order by d.authorizationDate asc, d.authorizationTime asc")
    List<PurgeDetailDto> findNextForPurge(@Param("accountId") Long accountId,
            @Param("authorizationDate") LocalDate authorizationDate,
            @Param("authorizationTime") String authorizationTime, Limit limit);

    /** Exclui o detalhe de {@code id} dado (011, D-5). Devolve o número de linhas afetadas. */
    @Modifying
    @Query("delete from PendingAuthorizationDetail d where d.id = :id")
    int deleteDetailById(@Param("id") Long id);
}
