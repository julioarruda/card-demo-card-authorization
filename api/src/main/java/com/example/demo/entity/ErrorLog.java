package com.example.demo.entity;

import java.sql.Types;
import java.time.LocalDate;

import org.hibernate.annotations.JdbcTypeCode;

import com.example.demo.enums.ErrorLevel;
import com.example.demo.enums.ErrorSubsystem;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Registro de erro (ENT-7): aviso ou erro critico, com programa, transacao, codigo de localizacao,
 * nivel, subsistema, dois codigos de erro, mensagem e chave do evento.
 */
@Entity
@Table(name = "error_log")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ErrorLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "log_date", nullable = false)
    private LocalDate logDate;

    /** Hora no formato HHMMSSmmm. */
    @JdbcTypeCode(Types.CHAR)
    @Column(name = "log_time", nullable = false, length = 9)
    private String logTime;

    @Column(name = "program_id", nullable = false, length = 8)
    private String programId;

    @Column(name = "transaction_id", nullable = false, length = 4)
    private String transactionId;

    @JdbcTypeCode(Types.CHAR)
    @Column(name = "location_code", nullable = false, length = 4)
    private String locationCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "level", nullable = false, length = 8)
    private ErrorLevel level;

    @Enumerated(EnumType.STRING)
    @Column(name = "subsystem", nullable = false, length = 4)
    private ErrorSubsystem subsystem;

    @Column(name = "error_code_1", length = 100)
    private String errorCode1;

    @Column(name = "error_code_2", length = 100)
    private String errorCode2;

    @Column(name = "message", nullable = false, length = 50)
    private String message;

    @Column(name = "event_key", length = 500)
    private String eventKey;
}
