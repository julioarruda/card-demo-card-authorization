// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.repository;

import com.example.demo.entity.PendingAuthorizationDetail;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

/**
 * Acesso aos detalhes das autorizações pendentes. Um resumo pode ter 100 000 detalhes (AC-33): não há leitura que
 * traga a lista inteira de uma conta; só a gravação de um novo detalhe, a contagem e, na 008, a leitura de uma
 * página por chave, sempre com limite (a ordem é {@code authorization_date DESC, authorization_time DESC}).
 */
@Repository
public interface PendingAuthorizationDetailRepository extends JpaRepository<PendingAuthorizationDetail, Long> {

    long countByAccountId(Long accountId);

    /** Feature 008: a página do início da lista; o limite vem do {@code Pageable} (página 0). */
    @Query("SELECT d FROM PendingAuthorizationDetail d WHERE d.accountId = :accountId"
            + " ORDER BY d.authorizationDate DESC, d.authorizationTime DESC")
    List<PendingAuthorizationDetail> findPageFromStart(@Param("accountId") Long accountId, Pageable limit);

    /**
     * Feature 008: a página a partir da chave, inclusive: data menor que a da chave, ou data igual e hora menor ou
     * igual. O limite vem do {@code Pageable} (página 0).
     */
    @Query("SELECT d FROM PendingAuthorizationDetail d WHERE d.accountId = :accountId"
            + " AND (d.authorizationDate < :fromDate"
            + " OR (d.authorizationDate = :fromDate AND d.authorizationTime <= :fromTime))"
            + " ORDER BY d.authorizationDate DESC, d.authorizationTime DESC")
    List<PendingAuthorizationDetail> findPageFromKey(
            @Param("accountId") Long accountId,
            @Param("fromDate") LocalDate fromDate,
            @Param("fromTime") String fromTime,
            Pageable limit);

    /** Feature 008: o Detalhe da conta com a chave dada. */
    Optional<PendingAuthorizationDetail> findByAccountIdAndAuthorizationDateAndAuthorizationTime(
            Long accountId, LocalDate authorizationDate, String authorizationTime);
}
