package com.example.demo.enums;

/**
 * Nivel de um registro de erro: aviso ou erro critico.
 */
public enum ErrorLevel {

    WARNING("Warning"),
    CRITICAL("Critical"),
    INFO("Information");

    private final String displayName;

    ErrorLevel(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
