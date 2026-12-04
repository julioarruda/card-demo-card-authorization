// Feature: 006-estrutura-e-indice-dos-registros-de-fraude
package com.example.demo.controller;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.example.demo.service.FraudRecordQueryService;

import lombok.RequiredArgsConstructor;

/**
 * Operação {@code search-fraud-records} (API-1): consulta uma página de Registros de fraude de um cartão, do mais
 * recente para o mais antigo.
 *
 * <p>O controlador não valida nada e não deixa o Spring converter o JSON: o corpo chega como texto cru (nulo ou vazio
 * também, entregue como está) e o {@link FraudRecordQueryService} o lê e valida. O status HTTP acompanha o resultado:
 * 200 com o {@code FraudRecordPage} ou 422 com o {@code Error} ({@code invalid_card_number},
 * {@code invalid_after_auth_timestamp}). A autenticação e a permissão (401 e 403) são da cadeia de segurança, antes
 * deste método.
 */
@RestController
@RequiredArgsConstructor
public class FraudRecordQueryController {

    private final FraudRecordQueryService fraudRecordQueryService;

    /**
     * Consulta os Registros de fraude de um cartão.
     *
     * @param body corpo do pedido, como chegou; pode ser nulo ou vazio
     * @return a página (200) ou o erro (422)
     */
    @PostMapping(value = "/api/fraud-records/search", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Object> searchFraudRecords(@RequestBody(required = false) String body) {
        FraudRecordQueryService.Result result = fraudRecordQueryService.search(body);
        return ResponseEntity.status(result.httpStatus()).body(result.body());
    }
}
