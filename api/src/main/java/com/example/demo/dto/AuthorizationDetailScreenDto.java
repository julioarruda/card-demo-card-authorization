// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.dto;

import com.example.demo.enums.DetailScreenOutcome;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Resposta da operação {@code interact-authorization-detail} ({@code AuthorizationDetailScreen} de API-1): a forma da
 * tela, com a seleção, a mensagem, os dados exibidos ou a navegação.
 *
 * <p>Nomes JSON em snake_case e campos sem valor omitidos: a tela trata o ausente como branco. {@code keep_display}
 * só sai quando verdadeiro (ausente equivale a falso). Os valores monetários são {@link BigDecimal} e saem como
 * números JSON com duas casas. O resultado interno ({@link DetailScreenOutcome}) não sai no corpo: dá o status HTTP.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AuthorizationDetailScreenDto {

    /** O ID da conta da seleção, como recebido, para a tela reenviá-lo na próxima interação. */
    private String accountId;

    /** A chave da autorização selecionada depois da interação: a recebida ou, depois de PF8 com sucesso, a nova. */
    private String authorizationKey;

    /** Mensagem da tela, em português e sem códigos técnicos; ausente na exibição e na marcação com sucesso. */
    private String message;

    /** Código técnico do resultado, para a tela decidir o comportamento; ausente nos sucessos. */
    private String errorCode;

    /** Verdadeiro quando a tela mantém a autorização exibida e só troca a mensagem; ausente caso contrário. */
    private Boolean keepDisplay;

    /** Só em PF3 e na abertura sem seleção: o destino da navegação. */
    private Navigation navigation;

    /** Dados exibidos da autorização; presente só em ENTER, PF8 com próxima e PF5 com sucesso. */
    private AuthorizationView authorization;

    /** Resultado interno, para o status HTTP; não faz parte do corpo. */
    @JsonIgnore
    private DetailScreenOutcome outcome;

    /** Status HTTP do resultado (200, 403, 404, 422 ou 503); não faz parte do corpo. */
    @JsonIgnore
    public int getHttpStatus() {
        return outcome.getHttpStatus();
    }

    /** Destino da navegação: a lista de autorizações pendentes, com a conta no endereço quando há ID válido. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class Navigation {

        /** Sempre {@code pending_authorization_list}. */
        private String target;

        /** Endereço da lista ({@code authorization.pending-authorization-list-url}), com {@code ?account_id=} se há conta. */
        private String url;
    }

    /** Dados exibidos da autorização selecionada (BR-2 a BR-4), já formatados para a tela. */
    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public static class AuthorizationView {

        /** Data original da autorização em MM/DD/AA; fora de 6 caracteres sai como gravada. */
        private String authDate;

        /** {@code A} com código de resposta 00; {@code D} nos demais. */
        private String approvalStatus;

        /** {@code green} com A e {@code red} com D. */
        private String approvalStatusColor;

        /** Código do motivo exatamente como gravado, mesmo fora da tabela. */
        private String reasonCode;

        /** Descrição da tabela de BR-3; {@code DESCONHECIDO} fora dela. */
        private String reasonDescription;

        /** Valor aprovado, decimal exato com duas casas. */
        private BigDecimal approvedAmount;

        /** Validade do cartão como gravada, sem reformatação; ausente quando não gravada. */
        private String cardExpiryDate;

        /** {@code F} reportada ou {@code R} removida; ausente quando nunca houve marcação. */
        private String fraudStatus;

        /** Data de relato da fraude em MM/DD/AA; presente só com {@code fraud_status} F ou R. */
        private String fraudReportDate;
    }
}
