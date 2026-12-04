package com.example.demo.enums;

/**
 * Regras de rejeicao de um evento de fraude, na ordem de avaliacao do UC-1: a primeira violada e a
 * registrada (BR-12). Cada regra traz o campo do evento e a mensagem (ate 50 caracteres) gravados no
 * aviso A006.
 */
public enum FraudRejectionRule {

    CARD_NUMBER_MISSING("card_number", "BR-2 CARD NUMBER MISSING"),
    AUTH_TIMESTAMP_MISSING("auth_timestamp", "BR-2 AUTH TIMESTAMP MISSING"),
    CARD_NUMBER_LENGTH("card_number", "BR-2 CARD NUMBER NOT 16 CHARACTERS"),
    AUTH_TIMESTAMP_NOT_UTC("auth_timestamp", "BR-3 AUTH TIMESTAMP OFFSET NOT UTC"),
    AUTH_TIMESTAMP_INVALID("auth_timestamp", "BR-3 AUTH TIMESTAMP INVALID DATE OR TIME"),
    TRANSACTION_ID_MISSING("transaction_id", "BR-4 TRANSACTION ID MISSING"),
    TRANSACTION_AMOUNT_INVALID("transaction_amount", "BR-7 TRANSACTION AMT NEGATIVE OR NOT NUMERIC"),
    TRANSACTION_AMOUNT_ZERO("transaction_amount", "BR-7 TRANSACTION AMT ZERO"),
    APPROVED_AMOUNT_INVALID("approved_amount", "BR-7 APPROVED AMT MISSING NEGATIVE OR NOT NUMERIC"),
    APPROVED_AMOUNT_EXCEEDS("approved_amount", "BR-7 APPROVED AMT EXCEEDS TRANSACTION AMT"),
    ACCOUNT_ID_MISSING("account_id", "BR-8 ACCOUNT ID MISSING OR WITHOUT DIGITS"),
    ACCOUNT_ID_NEGATIVE("account_id", "BR-8 ACCOUNT ID NEGATIVE"),
    ACCOUNT_ID_TOO_LARGE("account_id", "BR-8 ACCOUNT ID ABOVE 11 DIGITS"),
    CUSTOMER_ID_MISSING("customer_id", "BR-8 CUSTOMER ID MISSING OR WITHOUT DIGITS"),
    CUSTOMER_ID_NEGATIVE("customer_id", "BR-8 CUSTOMER ID NEGATIVE"),
    CUSTOMER_ID_TOO_LARGE("customer_id", "BR-8 CUSTOMER ID ABOVE 9 DIGITS"),
    POS_ENTRY_MODE_INVALID("pos_entry_mode", "BR-6 POS ENTRY MODE OUT OF RANGE OR NOT NUMERIC");

    private final String field;
    private final String message;

    FraudRejectionRule(String field, String message) {
        this.field = field;
        this.message = message;
    }

    public String getField() {
        return field;
    }

    public String getMessage() {
        return message;
    }
}
