package com.example.demo.enums;

import static com.example.demo.enums.ErrorLevel.CRITICAL;
import static com.example.demo.enums.ErrorLevel.INFO;
import static com.example.demo.enums.ErrorLevel.WARNING;
import static com.example.demo.enums.ErrorSubsystem.APP;
import static com.example.demo.enums.ErrorSubsystem.CICS;
import static com.example.demo.enums.ErrorSubsystem.DB;
import static com.example.demo.enums.ErrorSubsystem.IMS;
import static com.example.demo.enums.ErrorSubsystem.MQ;

/**
 * Catalogo de codigos de localizacao do registro de erro (NFR-5): codigo, mensagem literal, nivel e
 * subsistema. Nao ha M002 (fora do escopo, DEC-0114 e DEC-0119).
 */
public enum ErrorLocation {

    A001("A001", "CARD NOT FOUND IN XREF", WARNING, APP),
    A002("A002", "ACCT NOT FOUND IN XREF", WARNING, APP),
    A003("A003", "CUST NOT FOUND IN XREF", WARNING, APP),
    A004("A004", "INVALID AUTH REQUEST", WARNING, APP),
    A005("A005", "CARD NOT FOUND IN MASTER", WARNING, APP),
    A006("A006", "FRAUD EVENT REJECTED", WARNING, APP),

    C001("C001", "FAILED TO READ XREF FILE", CRITICAL, CICS),
    C002("C002", "FAILED TO READ ACCT FILE", CRITICAL, CICS),
    C003("C003", "FAILED TO READ CUST FILE", CRITICAL, CICS),
    C004("C004", "FAILED TO READ CARD FILE", CRITICAL, CICS),

    D001("D001", "FRAUD RECORD WRITE FAILED", CRITICAL, DB),
    D002("D002", "FRAUD MARK WRITE FAILED", CRITICAL, DB),

    I001("I001", "IMS SCHD FAILED", CRITICAL, IMS),
    I002("I002", "IMS GET SUMMARY FAILED", CRITICAL, IMS),
    I003("I003", "IMS UPDATE SUMRY FAILED", CRITICAL, IMS),
    I004("I004", "IMS INSERT DETL FAILED", CRITICAL, IMS),
    I005("I005", "IMS TERM FAILED", WARNING, IMS),

    M001("M001", "REQ MQ OPEN ERROR", CRITICAL, MQ),
    M003("M003", "FAILED TO READ REQUEST MQ", CRITICAL, MQ),
    M004("M004", "FAILED TO PUT ON REPLY MQ", CRITICAL, MQ),
    M005("M005", "FAILED TO CLOSE REQUEST MQ", WARNING, MQ),

    // Feature 007: consulta de conta e resumo de autorizacoes (D-7); mensagem de ate 50 caracteres.
    V001("V001", "SUMMARY VIEW XREF READ FAILED", CRITICAL, CICS),
    V002("V002", "SUMMARY VIEW ACCT READ FAILED", CRITICAL, CICS),
    V003("V003", "SUMMARY VIEW CUST READ FAILED", CRITICAL, CICS),
    V004("V004", "SUMMARY VIEW AUTH SUMMARY FAILED", CRITICAL, DB),

    // Feature 009: detalhe da autorizacao e marcacao de fraude pela tela; mensagem de ate 50 caracteres.
    W001("W001", "AUTH DETAIL VIEW READ FAILED", CRITICAL, DB),
    W002("W002", "AUTH DETAIL NEXT READ FAILED", CRITICAL, DB),
    W003("W003", "AUTH DETAIL FRAUD MARK FAILED", CRITICAL, DB),

    // Feature 011: purge das autorizacoes expiradas (plano, "Data model"); mensagem de ate 50 caracteres.
    P001("P001", "PURGE SUMMARY READ FAILED", CRITICAL, DB),
    P002("P002", "PURGE DETAIL READ FAILED", CRITICAL, DB),
    P003("P003", "PURGE DETAIL DELETE FAILED", CRITICAL, DB),
    P004("P004", "PURGE SUMMARY UPDATE FAILED", CRITICAL, DB),
    P005("P005", "PURGE SUMMARY DELETE FAILED", CRITICAL, DB),
    P006("P006", "PURGE COMMIT FAILED", CRITICAL, DB),
    P007("P007", "PURGE COMMIT PROGRESS", INFO, APP),
    P008("P008", "CBPAUP0C ABENDING", INFO, APP),

    // Feature 012: totalizacao de pagamentos por chave (plano, "Data model"); mensagem de ate 50 caracteres.
    T001("T001", "PAYMENT RECORD READ FAILED", CRITICAL, DB),
    T002("T002", "PAYMENT TOTALS WRITE FAILED", CRITICAL, DB),

    // Feature 013: totalizacao de folha de pagamento (plano, "Data model"); mensagem de ate 50 caracteres.
    F001("F001", "PAYROLL INPUT READ FAILED", CRITICAL, DB),
    F002("F002", "PAYROLL SUMMARY WRITE FAILED", CRITICAL, DB),
    F003("F003", "PAYROLL KEY LONGER THAN 14", CRITICAL, APP),
    F004("F004", "PAYROLL RECORD OVER 999 ENTRIES", CRITICAL, APP);

    private final String code;
    private final String message;
    private final ErrorLevel level;
    private final ErrorSubsystem subsystem;

    ErrorLocation(String code, String message, ErrorLevel level, ErrorSubsystem subsystem) {
        this.code = code;
        this.message = message;
        this.level = level;
        this.subsystem = subsystem;
    }

    public String getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public ErrorLevel getLevel() {
        return level;
    }

    public ErrorSubsystem getSubsystem() {
        return subsystem;
    }
}
