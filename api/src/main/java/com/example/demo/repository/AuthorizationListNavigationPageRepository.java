// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.repository;

import com.example.demo.entity.AuthorizationListNavigationPage;
import com.example.demo.entity.AuthorizationListNavigationPageId;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * Acesso às chaves de página do estado de navegação da lista de autorizações pendentes (ENT-3).
 */
@Repository
public interface AuthorizationListNavigationPageRepository
        extends JpaRepository<AuthorizationListNavigationPage, AuthorizationListNavigationPageId> {

    /**
     * Apaga, numa só instrução, todas as chaves de página do usuário. Deve rodar antes de apagar o cabeçalho
     * ({@code authorization_list_navigation}), a que a tabela se liga por chave estrangeira. Roda na transação do
     * chamador ou, se não houver, em uma própria.
     *
     * @return o número de linhas apagadas
     */
    @Transactional
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("DELETE FROM AuthorizationListNavigationPage p WHERE p.userId = :userId")
    int deleteByUserId(@Param("userId") String userId);
}
