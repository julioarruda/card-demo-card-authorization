// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.dto;

import com.example.demo.enums.SummaryScreenOutcome;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Resposta da operação {@code interact-account-authorization-summary} ({@code AuthorizationSummaryScreen} de API-1):
 * a forma da tela, com mensagem, dados ou nenhum dado, campo para correção e navegação.
 *
 * <p>Nomes JSON em snake_case e campos sem valor omitidos: a tela trata o ausente como branco e nunca como 0 (BR-4).
 * Os valores monetários são {@link BigDecimal} e saem como números JSON com duas casas. O resultado interno
 * ({@link SummaryScreenOutcome}) não sai no corpo: dá o status HTTP.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuthorizationSummaryScreenDto {

    /** O ID da conta como recebido no pedido, para a tela manter o campo. */
    private String accountId;

    /** Mensagem da tela, em português e sem códigos técnicos; ausente quando há todos os dados com resumo. */
    private String message;

    /** Código técnico do resultado, para a tela decidir o comportamento; ausente nos sucessos. */
    private String errorCode;

    /** Campo pronto para correção ({@code account_id}); ausente quando não há. */
    private String focusField;

    /** Só em PF3 e BACK_TO_MENU: o destino da navegação. */
    private Navigation navigation;

    /** Dados do cliente; ausente em qualquer erro. */
    private Customer customer;

    /** ID e limites da Conta; ausente em qualquer erro. */
    private Account account;

    /** Totais do Resumo; ausente quando não há resumo e em qualquer erro. */
    private Totals summary;

    /** Resultado interno, para o status HTTP; não faz parte do corpo. */
    @JsonIgnore
    private SummaryScreenOutcome outcome;

    /** Status HTTP do resultado (200, 404, 422 ou 503); não faz parte do corpo. */
    @JsonIgnore
    public int getHttpStatus() {
        return outcome.getHttpStatus();
    }

    /** Destino da navegação: o menu principal (ou o seu substituto), sem dado de conta no endereço. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Navigation {

        /** Sempre {@code main_menu}. */
        private String target;

        /** Endereço do menu principal ({@code authorization.main-menu-url}). */
        private String url;
    }

    /** Dados do cliente (ENT-3); a tela exibe o ID com 9 dígitos. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Customer {

        private Long customerId;

        private String name;

        /** Nome explícito: a estratégia snake_case não separa o dígito final ({@code address_line1}). */
        @JsonProperty("address_line_1")
        private String addressLine1;

        @JsonProperty("address_line_2")
        private String addressLine2;

        private String phone;
    }

    /** ID e limites da Conta (ENT-1); decimais exatos com duas casas. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Account {

        private Long accountId;

        private BigDecimal creditLimit;

        private BigDecimal cashCreditLimit;
    }

    /** Totais do Resumo de autorizações pendentes (ENT-4); valores decimais exatos com duas casas. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Totals {

        private Integer approvedAuthCount;

        private BigDecimal approvedAuthAmount;

        private Integer declinedAuthCount;

        private BigDecimal declinedAuthAmount;

        private BigDecimal creditBalance;

        private BigDecimal cashBalance;
    }
}
