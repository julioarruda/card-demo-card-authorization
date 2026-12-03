// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.enums;

/**
 * Código do motivo da autorização (EVT-2, ENT-2), com os valores do contrato do legado (CLM-0364).
 *
 * <p>A decisão emite 0000, 3100, 4100, 4200, 4300 e 9000 (003: 4200 cartão inativo, 4300 conta fechada);
 * 5100 e 5200 não são emitidos, existem por serem parte do contrato de saída.
 */
public enum ReasonCode {

    APPROVED("0000"),
    CARD_NOT_FOUND("3100"),
    INSUFFICIENT_FUNDS("4100"),
    CARD_INACTIVE("4200"),
    ACCOUNT_CLOSED("4300"),
    CARD_FRAUD("5100"),
    MERCHANT_FRAUD("5200"),
    OTHER("9000");

    private final String code;

    ReasonCode(String code) {
        this.code = code;
    }

    /** O código como vai na resposta e no detalhe (4 posições). */
    public String getCode() {
        return code;
    }

    public static ReasonCode fromCode(String code) {
        for (ReasonCode value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Código de motivo desconhecido: " + code);
    }
}
