// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Pedido da operação {@code interact-authorization-detail} ({@code AuthorizationDetailInteraction} de API-1): a ação
 * e a identificação da autorização selecionada, exatamente como recebidas.
 *
 * <p>Leitura tolerante: campos desconhecidos são ignorados e os ausentes ficam nulos. A ação chega como texto para que
 * um valor ausente ou desconhecido vire "Tecla inválida." e nunca outro erro; o ID da conta e a chave chegam como
 * texto cru para a validação da seleção (BR-1).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AuthorizationDetailInteractionDto {

    /** ENTER, PF1 a PF12; ausente ou fora da lista é tecla inválida. */
    private String action;

    /** ID da conta da autorização selecionada, como recebido; válido só com 11 dígitos ASCII. */
    private String accountId;

    /** Data e hora da autorização, AAAAMMDDHHMMSSmmm (17 dígitos ASCII), como recebida. */
    private String authorizationKey;
}
