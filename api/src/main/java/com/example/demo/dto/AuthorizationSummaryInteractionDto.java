// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.core.JsonToken;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.PropertyNamingStrategies;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonNaming;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import java.io.IOException;
import java.util.List;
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

    /**
     * Feature 008: as linhas da lista marcadas pelo usuário, só em ENTER; ausente ou vazio é uma nova consulta.
     */
    private List<RowSelection> selections;

    /**
     * Linha marcada ({@code RowSelection} de API-1). O número da linha chega como texto, para que um valor que não é
     * inteiro de 1 a 5 vire {@code invalid_selection} e nunca um erro de leitura do pedido.
     */
    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
    @JsonInclude(JsonInclude.Include.NON_NULL)
    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RowSelection {

        /** Número da linha marcada (1 a 5), como texto. */
        @JsonDeserialize(using = ScalarAsTextDeserializer.class)
        private String row;

        /** Valor marcado; só S ou s seleciona. */
        private String value;

        /** Chave da autorização exibida na linha; quando presente, deve ser a guardada para a linha. */
        private String authorizationKey;
    }

    /** Lê número, texto ou booleano JSON como texto; objeto e lista viram texto vazio sem erro de leitura. */
    public static class ScalarAsTextDeserializer extends StdDeserializer<String> {

        private static final long serialVersionUID = 1L;

        public ScalarAsTextDeserializer() {
            super(String.class);
        }

        @Override
        public String deserialize(JsonParser parser, DeserializationContext context) throws IOException {
            JsonToken token = parser.currentToken();
            if (token == JsonToken.START_OBJECT || token == JsonToken.START_ARRAY) {
                parser.skipChildren();
                return "";
            }
            return parser.getText();
        }
    }
}
