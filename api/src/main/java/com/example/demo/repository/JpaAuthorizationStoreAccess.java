// Feature: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
package com.example.demo.repository;

import com.example.demo.enums.StoreAccessObtainResult;
import com.example.demo.service.AuthorizationStoreAccess;
import org.springframework.stereotype.Component;

/**
 * Esqueleto do acesso ao banco de autorizações como sessão de persistência (JPA) do ciclo (D-7). Implementado
 * em T-04; até lá os métodos lançam {@link UnsupportedOperationException}.
 */
@Component
public class JpaAuthorizationStoreAccess implements AuthorizationStoreAccess {

    @Override
    public StoreAccessObtainResult obtain() {
        throw new UnsupportedOperationException("A implementar em T-04");
    }

    @Override
    public void terminate() {
        throw new UnsupportedOperationException("A implementar em T-04");
    }

    @Override
    public void resetBetweenUnits() {
        throw new UnsupportedOperationException("A implementar em T-04");
    }
}
