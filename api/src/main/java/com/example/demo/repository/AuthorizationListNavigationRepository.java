// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.repository;

import com.example.demo.entity.AuthorizationListNavigation;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

/**
 * Acesso ao cabeçalho do estado de navegação da lista de autorizações pendentes (ENT-3): uma linha por usuário.
 */
@Repository
public interface AuthorizationListNavigationRepository extends JpaRepository<AuthorizationListNavigation, String> {
}
