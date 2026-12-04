// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.enums;

/**
 * Resultado de um pedido de marcacao ou remocao de fraude: status S/F, mensagem, codigo tecnico
 * (`error_code` da resposta; nulo nos sucessos) e status HTTP.
 *
 * <p>A mensagem dos sucessos e completa. Nas falhas ela e o prefixo fixo; o servico acrescenta o texto
 * da regra em {@link #INVALID_INPUT} ("INVALID INPUT: " + regra) e o codigo e o estado do banco em
 * {@link #INSERT_FAILED} e {@link #UPDATE_FAILED} ("... DB2 CODE " + codigo + ", STATE " + estado).
 */
public enum FraudMarkingOutcome {

    ADDED("S", "ADD SUCCESS", null, 201),
    UPDATED("S", "UPDT SUCCESS", null, 200),
    INVALID_INPUT("F", "INVALID INPUT: ", "invalid_input", 422),
    INSERT_FAILED("F", "SYSTEM ERROR DB2 CODE ", "insert_failed", 500),
    UPDATE_FAILED("F", "UPDT ERROR DB2 CODE ", "update_failed", 500);

    private final String status;
    private final String message;
    private final String errorCode;
    private final int httpStatus;

    FraudMarkingOutcome(String status, String message, String errorCode, int httpStatus) {
        this.status = status;
        this.message = message;
        this.errorCode = errorCode;
        this.httpStatus = httpStatus;
    }

    /** "S" (sucesso) ou "F" (falha). */
    public String getStatus() {
        return status;
    }

    /** Mensagem completa nos sucessos; prefixo fixo nas falhas. */
    public String getMessage() {
        return message;
    }

    /** `error_code` da resposta; nulo nos sucessos. */
    public String getErrorCode() {
        return errorCode;
    }

    public int getHttpStatus() {
        return httpStatus;
    }

    public boolean isSuccess() {
        return "S".equals(status);
    }
}
