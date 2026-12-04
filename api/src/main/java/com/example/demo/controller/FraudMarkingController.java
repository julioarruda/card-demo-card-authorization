// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.dto.FraudMarkingResponseDto;
import com.example.demo.service.FraudMarkingService;

import lombok.RequiredArgsConstructor;

/**
 * Operação {@code mark-authorization-fraud} (API-1): a Gestão de fraude reporta (F) ou remove (R) a fraude de uma
 * autorização e recebe o resultado na mesma chamada.
 *
 * <p>O controlador não valida nada e não deixa o Spring converter o JSON: o corpo chega como texto cru (nulo ou vazio
 * também, entregue como está) e o {@link FraudMarkingService} o lê com decimais exatos, valida e grava (D-4). O status
 * HTTP acompanha o resultado: 201 (criado), 200 (atualizado), 422 (dado inválido) ou 500 (falha de sistema); o corpo
 * é sempre o {@link FraudMarkingResponseDto}. A autenticação e a permissão (401 e 403, BR-13) são da cadeia de
 * segurança, antes deste método.
 */
@RestController
@RequiredArgsConstructor
public class FraudMarkingController {

    private final FraudMarkingService fraudMarkingService;

    /**
     * Marca ou remove a fraude de uma autorização.
     *
     * @param body corpo do pedido, como chegou; pode ser nulo ou vazio
     * @return a resposta com o status HTTP do resultado
     */
    @PostMapping(value = "/api/fraud-markings", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<FraudMarkingResponseDto> markAuthorizationFraud(
            @RequestBody(required = false) String body) {
        FraudMarkingResponseDto response = fraudMarkingService.mark(body);
        return ResponseEntity.status(response.getHttpStatus()).body(response);
    }
}
