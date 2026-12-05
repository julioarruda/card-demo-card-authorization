// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Pedido da operação {@code interact-account-authorization-summary} ({@code AuthorizationSummaryInteraction} de
 * API-1): a ação e o ID da conta exatamente como digitado.
 *
 * <p>Leitura tolerante: campos desconhecidos são ignorados e os ausentes ficam nulos. A ação chega como texto para que
 * um valor ausente ou desconhecido vire "Tecla inválida." e nunca outro erro; o ID da conta chega como texto cru para
 * as três mensagens da BR-1.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public class AuthorizationSummaryInteractionDto {

    /** ENTER, PF3, BACK_TO_MENU, PF1 a PF12; ausente ou fora da lista é tecla inválida. */
    private String action;

    /** ID da conta como digitado, sem ajuste; só é lido em ENTER. */
    private String accountId;
}
