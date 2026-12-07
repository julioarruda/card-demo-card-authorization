// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.enums;

import java.util.Optional;

/**
 * Tipos de pagamento da folha (BR-7): o nome de cada tipo é a sua descrição em português, e cada um pertence a uma
 * categoria que define em qual total ele entra (proventos, impostos ou deduções).
 */
public enum PayrollPaymentType {

    SALARY("salário", Category.GROSS_PAY),
    BONUS("bônus", Category.GROSS_PAY),
    OVERTIME("hora extra", Category.GROSS_PAY),
    ALLOWANCE("adicional", Category.GROSS_PAY),
    FEDERAL_TAX("imposto federal", Category.TAX),
    STATE_TAX("imposto estadual", Category.TAX),
    LOCAL_TAX("imposto local", Category.TAX),
    SOCIAL_SECURITY("seguridade social", Category.TAX),
    DEDUCTION("dedução", Category.DEDUCTION);

    /** Categoria do tipo de pagamento. */
    public enum Category {
        GROSS_PAY,
        TAX,
        DEDUCTION
    }

    private final String description;
    private final Category category;

    PayrollPaymentType(String description, Category category) {
        this.description = description;
        this.category = category;
    }

    /** Nome do tipo como a tabela o escreve (minúsculas, com acentos). */
    public String getDescription() {
        return description;
    }

    public Category getCategory() {
        return category;
    }

    /**
     * Tipo de pagamento pelo nome, comparado exatamente como está: sem remover espaços, sem ajustar maiúsculas e
     * minúsculas e sem normalizar Unicode.
     *
     * @param name nome do tipo como recebido; pode ser nulo
     * @return o tipo da tabela, ou vazio para um nome fora dela (inclusive nulo)
     */
    public static Optional<PayrollPaymentType> fromName(String name) {
        for (PayrollPaymentType value : values()) {
            if (value.description.equals(name)) {
                return Optional.of(value);
            }
        }
        return Optional.empty();
    }
}
