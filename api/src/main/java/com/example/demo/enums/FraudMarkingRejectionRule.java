// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao
package com.example.demo.enums;

/**
 * Regras de recusa de um pedido de marcacao ou remocao de fraude, na ordem de avaliacao do UC-1 e de
 * BR-10: a primeira violada e a da resposta. Cada regra traz o campo do pedido (nulo quando a regra
 * nao e de um campo) e o texto que vem depois de "INVALID INPUT: " na mensagem.
 */
public enum FraudMarkingRejectionRule {

    REQUEST_NOT_JSON_OBJECT(null, "REQUEST BODY NOT A JSON OBJECT"),
    ACTION_INVALID("action", "ACTION MUST BE F OR R"),
    AUTH_FRAUD_INVALID("auth_fraud", "NO ACTION AND AUTH FRAUD NOT F OR R"),
    CARD_NUMBER_INVALID("card_number", "CARD NUMBER MUST HAVE 16 CHARACTERS"),
    AUTH_ORIG_DATE_INVALID("auth_orig_date", "AUTH ORIG DATE NOT A VALID YYMMDD"),
    AUTH_ORIG_TIME_INVALID("auth_orig_time", "AUTH ORIG TIME NOT A VALID HHMMSSMMM"),
    ACCOUNT_ID_INVALID("account_id", "ACCOUNT ID NOT NUMERIC UP TO 11 DIGITS"),
    CUSTOMER_ID_INVALID("customer_id", "CUSTOMER ID NOT NUMERIC UP TO 9 DIGITS"),
    TRANSACTION_ID_MISSING("transaction_id", "TRANSACTION ID MISSING"),
    TRANSACTION_AMOUNT_INVALID("transaction_amount", "TRANSACTION AMT NEGATIVE OR NOT NUMERIC"),
    TRANSACTION_AMOUNT_ZERO("transaction_amount", "TRANSACTION AMT ZERO"),
    APPROVED_AMOUNT_INVALID("approved_amount", "APPROVED AMT MISSING NEGATIVE OR NOT NUMERIC"),
    APPROVED_AMOUNT_EXCEEDS("approved_amount", "APPROVED AMT EXCEEDS TRANSACTION AMT"),
    POS_ENTRY_MODE_INVALID("pos_entry_mode", "POS ENTRY MODE OUT OF RANGE OR NOT NUMERIC");

    private final String field;
    private final String message;

    FraudMarkingRejectionRule(String field, String message) {
        this.field = field;
        this.message = message;
    }

    /** Campo do pedido a que a regra se refere; nulo em {@link #REQUEST_NOT_JSON_OBJECT}. */
    public String getField() {
        return field;
    }

    /** Texto que vem depois de "INVALID INPUT: " na mensagem da resposta. */
    public String getMessage() {
        return message;
    }
}
