// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.dto;

import com.example.demo.enums.SummaryScreenOutcome;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.math.BigDecimal;
import java.util.List;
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

    /** Feature 008: a página da lista exibida; ausente quando não há lista ou a página não muda. */
    private AuthorizationList authorizationList;

    /** Feature 008: só numa seleção válida, a identificação da autorização escolhida. */
    private SelectedAuthorization selectedAuthorization;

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

    /** Página da lista de autorizações pendentes (feature 008): de zero a cinco linhas, já prontas para exibir. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class AuthorizationList {

        /** Número da página atual (1 ou mais), sem limite. */
        private Integer pageNumber;

        /** Se há uma próxima página (sexta autorização lida). */
        private Boolean hasNextPage;

        /** Só as linhas com autorização, na ordem da lista. */
        private List<AuthorizationListRow> rows;
    }

    /** Linha da lista (feature 008): data MM/DD/AA, valor no formato brasileiro e status A/D, sem número de cartão. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class AuthorizationListRow {

        /** Posição na tela, de 1 a 5. */
        private Integer rowNumber;

        /** Chave da autorização, 17 dígitos; só para a seleção. */
        private String authorizationKey;

        private String transactionId;

        /** Data original como MM/DD/AA, ou como guardada se fora do formato. */
        private String originalDate;

        private String originalTime;

        /** Omitido quando ausente. */
        private String authType;

        /** A ou D. */
        private String approvalStatus;

        /** P, D, E ou M. */
        private String matchStatus;

        /** Valor aprovado no formato brasileiro, como {@code 1.250,00}. */
        private String approvedAmount;
    }

    /** Autorização escolhida numa seleção válida (feature 008). */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class SelectedAuthorization {

        private Long accountId;

        private String authorizationKey;

        private String transactionId;
    }
}
