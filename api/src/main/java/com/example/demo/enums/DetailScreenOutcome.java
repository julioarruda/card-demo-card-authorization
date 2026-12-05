// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.enums;

/**
 * Resultados da tela de detalhe da autorização (API-1, plano "Data model"): status HTTP, código técnico
 * ({@code error_code}; nulo nos sucessos), mensagem e indicador {@code keep_display}.
 *
 * <p>{@code keep_display} manda a tela continuar exibindo a autorização que já exibia e só trocar a mensagem. A
 * mensagem é nula nos resultados sem mensagem (exibição, marcação com sucesso e navegação). Os dados de cada
 * resultado ({@code authorization} ou {@code navigation}) não fazem parte do enum.
 */
public enum DetailScreenOutcome {

    FOUND(200, null, null, false),
    MARKED(200, null, null, false),
    LAST_AUTHORIZATION(200, null, "Esta já é a última autorização.", true),
    NAVIGATE_TO_LIST(200, null, null, false),

    SELECTION_INVALID(422, "authorization_selection_invalid",
            "Não foi possível identificar a autorização selecionada. Volte à lista e selecione-a novamente.", false),
    INVALID_KEY(422, "invalid_key", "Tecla inválida.", true),

    AUTHORIZATION_NOT_FOUND(404, "authorization_not_found", "Autorização não encontrada.", false),

    FRAUD_MARKING_FORBIDDEN(403, "fraud_marking_forbidden",
            "Usuário sem permissão para reportar ou remover fraude.", true),

    AUTHORIZATION_UNAVAILABLE(503, "authorization_unavailable",
            "Erro de sistema ao consultar a autorização. Tente novamente.", false),
    NEXT_AUTHORIZATION_UNAVAILABLE(503, "next_authorization_unavailable",
            "Erro de sistema ao consultar a próxima autorização. Tente novamente.", true),
    FRAUD_MARKING_FAILED(503, "fraud_marking_failed",
            "Erro de sistema ao atualizar a marcação de fraude. Nada foi alterado. Tente novamente.", true);

    private final int httpStatus;
    private final String errorCode;
    private final String message;
    private final boolean keepDisplay;

    DetailScreenOutcome(int httpStatus, String errorCode, String message, boolean keepDisplay) {
        this.httpStatus = httpStatus;
        this.errorCode = errorCode;
        this.message = message;
        this.keepDisplay = keepDisplay;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    /** {@code error_code} da resposta; nulo nos sucessos e em "Esta já é a última autorização.". */
    public String getErrorCode() {
        return errorCode;
    }

    /** Mensagem da tela, em português e sem códigos técnicos; nula quando o resultado não tem mensagem. */
    public String getMessage() {
        return message;
    }

    /** Se a tela deve manter a autorização que exibe e só trocar a mensagem. */
    public boolean isKeepDisplay() {
        return keepDisplay;
    }
}
