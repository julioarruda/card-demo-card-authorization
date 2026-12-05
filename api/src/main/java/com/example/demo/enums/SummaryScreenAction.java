// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.enums;

/**
 * Tecla ou ação da tela de consulta de conta e resumo de autorizações (API-1, D-2), como o EIBAID do legado.
 *
 * <p>{@link #ENTER} consulta; {@link #PF3} e {@link #BACK_TO_MENU} levam ao menu principal; as demais teclas não
 * têm função ("Tecla inválida.").
 */
public enum SummaryScreenAction {

    ENTER,
    PF3,
    BACK_TO_MENU,
    PF1,
    PF2,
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
    public static SummaryScreenAction fromRequest(String value) {
        if (value == null) {
            return null;
        }
        for (SummaryScreenAction action : values()) {
            if (action.name().equals(value)) {
                return action;
            }
        }
        return null;
    }

    /** Se a ação leva ao menu principal (PF3 ou BACK_TO_MENU). */
    public boolean isNavigation() {
        return this == PF3 || this == BACK_TO_MENU;
    }

    /** Se a ação é uma tecla sem função (PF1, PF2 e PF4 a PF12). */
    public boolean isWithoutFunction() {
        return !isNavigation() && this != ENTER;
    }
}
