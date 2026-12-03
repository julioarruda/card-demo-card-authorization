// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.enums;

/** Status de correspondência do detalhe de autorização pendente (CLM-0380): P se aprovada, D se recusada. */
public enum MatchStatus {

    APPROVED("P"),
    DECLINED("D");

    private final String code;

    MatchStatus(String code) {
        this.code = code;
    }

    /** O código como é gravado na coluna {@code match_status} (1 posição). */
    public String getCode() {
        return code;
    }

    public static MatchStatus fromCode(String code) {
        for (MatchStatus value : values()) {
            if (value.code.equals(code)) {
                return value;
            }
        }
        throw new IllegalArgumentException("Status de correspondência desconhecido: " + code);
    }
}
