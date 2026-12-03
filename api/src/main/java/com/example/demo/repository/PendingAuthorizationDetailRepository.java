// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.repository;

import com.example.demo.entity.PendingAuthorizationDetail;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Acesso aos detalhes das autorizações pendentes. Um resumo pode ter 100 000 detalhes (AC-33): não há leitura que
 * traga a lista inteira de uma conta; só a gravação de um novo detalhe e a contagem.
 */
@Repository
public interface PendingAuthorizationDetailRepository extends JpaRepository<PendingAuthorizationDetail, Long> {

    long countByAccountId(Long accountId);
}
