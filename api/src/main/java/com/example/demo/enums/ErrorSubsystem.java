package com.example.demo.enums;

/**
 * Subsistema de origem de um registro de erro, como no legado.
 */
public enum ErrorSubsystem {

    APP("Application"),
    CICS("CICS"),
    DB("Database"),
    IMS("IMS"),
    MQ("MQ");

    private final String displayName;

    ErrorSubsystem(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
