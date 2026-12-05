// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.enums;

/**
 * Tecla ou ação da tela de detalhe da autorização (API-1, D-4), como o EIBAID do legado.
 *
 * <p>{@link #ENTER} exibe a autorização selecionada; {@link #PF3} volta à lista de autorizações pendentes;
 * {@link #PF5} alterna a marcação de fraude; {@link #PF8} exibe a próxima autorização da mesma conta. As demais
 * teclas não têm função ("Tecla inválida.").
 */
public enum DetailScreenAction {

    ENTER,
    PF1,
    PF2,
    PF3,
    PF4,
    PF5,
    PF6,
    PF7,
    PF8,
    PF9,
    PF10,
    PF11,
    PF12;

    /**
     * Lê o texto do pedido: só os nomes exatos, com diferença entre maiúsculas e minúsculas. Valor ausente, vazio ou
     * fora da lista devolve {@code null}, que a regra trata como tecla sem função.
     */
    public static DetailScreenAction fromRequest(String value) {
        if (value == null) {
            return null;
        }
        for (DetailScreenAction action : values()) {
            if (action.name().equals(value)) {
                return action;
            }
        }
        return null;
    }

    /** Se a ação volta à lista de autorizações pendentes (PF3). */
    public boolean isNavigation() {
        return this == PF3;
    }

    /** Se a ação tem função na tela (ENTER, PF3, PF5 e PF8). */
    public boolean hasFunction() {
        return this == ENTER || this == PF3 || this == PF5 || this == PF8;
    }

    /** Se a ação é uma tecla sem função (PF1, PF2, PF4, PF6, PF7 e PF9 a PF12). */
    public boolean isWithoutFunction() {
        return !hasFunction();
    }
}
