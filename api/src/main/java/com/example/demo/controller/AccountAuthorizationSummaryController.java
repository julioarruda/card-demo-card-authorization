// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.AuthorizationSummaryInteractionDto;
import com.example.demo.dto.AuthorizationSummaryScreenDto;
import com.example.demo.service.AccountAuthorizationSummaryService;

import lombok.RequiredArgsConstructor;

/**
 * Operação {@code interact-account-authorization-summary} (API-1): processa uma interação da consulta de conta e
 * resumo de autorizações pendentes (ENTER, PF3, BACK_TO_MENU ou PF1 a PF12) e devolve a forma da tela.
 *
 * <p>O controlador só delega ao {@link AccountAuthorizationSummaryService}, que valida e consulta. O status HTTP
 * acompanha o resultado (200, 404, 422 ou 503); o corpo é sempre o {@link AuthorizationSummaryScreenDto}. A
 * autenticação e a permissão (401 e 403, D-8) são da cadeia de segurança, antes deste método.
 */
@RestController
@RequiredArgsConstructor
public class AccountAuthorizationSummaryController {

    private final AccountAuthorizationSummaryService accountAuthorizationSummaryService;

    /**
     * Processa uma interação da consulta.
     *
     * @param request a ação e o ID da conta como digitado; pode ser nulo (tratado como tecla inválida)
     * @return a forma da tela, com o status HTTP do resultado
     */
    @PostMapping(value = "/api/account-authorization-summary/interactions",
            produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<AuthorizationSummaryScreenDto> interactAccountAuthorizationSummary(
            @RequestBody(required = false) AuthorizationSummaryInteractionDto request,
            Authentication authentication) {
        AuthorizationSummaryScreenDto screen = accountAuthorizationSummaryService.interact(authentication.getName(),
                request);
        return ResponseEntity.status(screen.getHttpStatus()).body(screen);
    }
}
