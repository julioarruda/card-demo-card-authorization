// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.enums;

/**
 * Resultados da tela de consulta de conta e resumo de autorizações (API-1, D-3): status HTTP, código técnico
 * ({@code error_code}; nulo nos sucessos), modelo da mensagem e indicador do campo para correção.
 *
 * <p>No modelo da mensagem, {@code {conta}} é o ID da conta como informado (11 dígitos) e {@code {cliente}} é o ID do
 * cliente da referência cruzada com 9 dígitos. {@link #NAVIGATE_TO_MENU} leva a URL no corpo ({@code navigation}) e
 * {@link #INVALID_KEY} só a mensagem, porque a tela mantém os seus dados.
 */
public enum SummaryScreenOutcome {

    FOUND(200, null, null, false),
    FOUND_WITHOUT_SUMMARY(200, null, "Não há autorizações pendentes para a conta {conta}.", false),
    NAVIGATE_TO_MENU(200, null, null, false),

    ACCOUNT_ID_REQUIRED(422, "account_id_required", "Informe o ID da conta.", true),
    ACCOUNT_ID_NOT_NUMERIC(422, "account_id_not_numeric", "O ID da conta deve ser numérico.", true),
    ACCOUNT_ID_INVALID_LENGTH(422, "account_id_invalid_length", "O ID da conta deve ter 11 dígitos.", true),
    INVALID_KEY(422, "invalid_key", "Tecla inválida.", false),

    ACCOUNT_NOT_FOUND_IN_XREF(404, "account_not_found_in_xref", "Conta {conta} não encontrada.", true),
    ACCOUNT_NOT_FOUND(404, "account_not_found", "Conta {conta} não encontrada no cadastro de contas.", true),
    CUSTOMER_NOT_FOUND(404, "customer_not_found", "Cliente {cliente} não encontrado.", true),

    XREF_UNAVAILABLE(503, "xref_unavailable",
            "Erro de sistema ao consultar a referência cruzada da conta {conta}. Tente novamente.", false),
    ACCOUNT_UNAVAILABLE(503, "account_unavailable",
            "Erro de sistema ao consultar a conta {conta}. Tente novamente.", false),
    CUSTOMER_UNAVAILABLE(503, "customer_unavailable",
            "Erro de sistema ao consultar o cliente {cliente}. Tente novamente.", false),
    SUMMARY_UNAVAILABLE(503, "summary_unavailable",
            "Erro de sistema ao consultar o resumo de autorizações da conta {conta}. Tente novamente.", false),

    // Feature 008: lista paginada de autorizações pendentes (plano, "Data model").
    PAGE_DISPLAYED(200, null, null, false),
    NAVIGATE_TO_DETAIL(200, null, null, false),
    SCREEN_OPENED(200, null, null, false),

    END_OF_LIST(409, "end_of_list", "Você já está no fim da lista de autorizações.", false),
    START_OF_LIST(409, "start_of_list", "Você já está no início da lista de autorizações.", false),
    NO_LIST_DISPLAYED(409, "no_list_displayed", "Consulte uma conta para ver as autorizações pendentes.", false),

    INVALID_SELECTION(422, "invalid_selection", "Seleção inválida. Marque S em uma autorização da lista.", false),
    MULTIPLE_SELECTION(422, "multiple_selection", "Selecione apenas uma autorização.", false),

    AUTHORIZATION_LIST_UNAVAILABLE(503, "authorization_list_unavailable",
            "Erro de sistema ao consultar as autorizações pendentes da conta {conta}. Tente novamente.", true);

    /** Nome do campo para correção (único campo da tela). */
    public static final String ACCOUNT_ID_FIELD = "account_id";

    private final int httpStatus;
    private final String errorCode;
    private final String messageTemplate;
    private final boolean focusAccountId;

    SummaryScreenOutcome(int httpStatus, String errorCode, String messageTemplate, boolean focusAccountId) {
        this.httpStatus = httpStatus;
        this.errorCode = errorCode;
        this.messageTemplate = messageTemplate;
        this.focusAccountId = focusAccountId;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    /** {@code error_code} da resposta; nulo nos sucessos. */
    public String getErrorCode() {
        return errorCode;
    }

    /** Modelo da mensagem, com {@code {conta}} e {@code {cliente}}; nulo quando o resultado não tem mensagem. */
    public String getMessageTemplate() {
        return messageTemplate;
    }

    /** {@code focus_field} da resposta ({@code account_id}) ou nulo quando não há campo para correção. */
    public String getFocusField() {
        return focusAccountId ? ACCOUNT_ID_FIELD : null;
    }

    /**
     * Monta a mensagem a partir do modelo.
     *
     * @param account  ID da conta como informado (11 dígitos); pode ser nulo se o modelo não o usa
     * @param customer ID do cliente com 9 dígitos; pode ser nulo se o modelo não o usa
     * @return a mensagem, ou nulo quando o resultado não tem mensagem
     */
    public String message(String account, String customer) {
        if (messageTemplate == null) {
            return null;
        }
        String text = messageTemplate;
        if (account != null) {
            text = text.replace("{conta}", account);
        }
        if (customer != null) {
            text = text.replace("{cliente}", customer);
        }
        return text;
    }
}
