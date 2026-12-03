// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.enums;

/** Código de resposta da autorização (EVT-2, ENT-2): 00 aprovada, 05 recusada. */
public enum ResponseCode {

    APPROVED("00"),
    DECLINED("05");

    private final String code;

    ResponseCode(String code) {
        this.code = code;
    }

    /** O código como vai na resposta e no detalhe (2 posições). */
    public String getCode() {
        return code;
    }

    public static ResponseCode fromCode(String code) {
        for (ResponseCode value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Código de resposta desconhecido: " + code);
    }
}
