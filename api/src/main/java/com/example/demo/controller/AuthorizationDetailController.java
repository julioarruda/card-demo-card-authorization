// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.AuthorizationDetailInteractionDto;
import com.example.demo.dto.AuthorizationDetailScreenDto;
import com.example.demo.service.AuthorizationDetailService;

import lombok.RequiredArgsConstructor;

/**
 * Operação {@code interact-authorization-detail} (API-1): processa uma interação do detalhe da autorização (ENTER,
 * PF3, PF5, PF8 ou outra tecla) e devolve a forma da tela.
 *
 * <p>O controlador só delega ao {@link AuthorizationDetailService}, informando se a autenticação tem a permissão de
 * marcação de fraude da 005 ({@code SCOPE_fraud-marking}). O status HTTP acompanha o resultado; o corpo é sempre o
 * {@link AuthorizationDetailScreenDto}. A autenticação e a permissão de consulta (401 e 403, D-3) são da cadeia de
 * segurança, antes deste método.
 */
@RestController
@RequiredArgsConstructor
public class AuthorizationDetailController {

    /** Autoridade da permissão de marcação de fraude (a mesma da 005). */
    static final String FRAUD_MARKING_AUTHORITY = "SCOPE_fraud-marking";

    private final AuthorizationDetailService authorizationDetailService;

    /**
     * Processa uma interação do detalhe.
     *
     * @param request        a ação e a seleção como recebidas; pode ser nulo (tratado como sem seleção)
     * @param authentication a autenticação da chamada, com as permissões do chamador
     * @return a forma da tela, com o status HTTP do resultado
     */
    @PostMapping(value = "/api/authorization-detail/interactions", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AuthorizationDetailScreenDto> interactAuthorizationDetail(
            @RequestBody(required = false) AuthorizationDetailInteractionDto request,
            Authentication authentication) {
        boolean canMarkFraud = authentication != null && authentication.getAuthorities().stream()
                .anyMatch(authority -> FRAUD_MARKING_AUTHORITY.equals(authority.getAuthority()));
        AuthorizationDetailScreenDto screen = authorizationDetailService.interact(request, canMarkFraud);
        return ResponseEntity.status(screen.getHttpStatus()).body(screen);
    }
}
