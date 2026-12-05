// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.enums;

/**
 * Tabela de exibição dos motivos do detalhe da autorização (BR-3): a descrição em português do termo "Motivo da
 * recusa" do modelo de domínio. Não muda o código gravado nem o {@link ReasonCode} da feature 001.
 */
public enum ReasonDescription {

    APPROVED("0000", "aprovada"),
    CARD_NOT_FOUND("3100", "cartão não encontrado"),
    INSUFFICIENT_FUNDS("4100", "fundos insuficientes"),
    CARD_INACTIVE("4200", "cartão inativo"),
    ACCOUNT_CLOSED("4300", "conta encerrada"),
    CARD_FRAUD("5100", "fraude de cartão"),
    MERCHANT_FRAUD("5200", "fraude de comerciante"),
    OTHER("9000", "outra condição");

    /** Descrição de qualquer código fora da tabela. */
    public static final String UNKNOWN = "DESCONHECIDO";

    private final String code;
    private final String description;

    ReasonDescription(String code, String description) {
        this.code = code;
        this.description = description;
    }

    public String getCode() {
        return code;
    }

    public String getDescription() {
        return description;
    }

    /**
     * Descrição do código gravado, comparado como está (sem ajuste).
     *
     * @param code código do motivo como gravado; pode ser nulo
     * @return a descrição da tabela, ou {@value #UNKNOWN} para um código fora dela (inclusive nulo)
     */
    public static String describe(String code) {
        for (ReasonDescription value : values()) {
            if (value.code.equals(code)) {
                return value.description;
            }
        }
        return UNKNOWN;
    }
}
