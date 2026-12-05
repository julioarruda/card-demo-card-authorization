package com.example.demo.service;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.entity.ErrorLog;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.repository.ErrorLogRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Grava o Registro de erro (ENT-7) em transacao propria, para o registro sobreviver ao rollback da
 * unidade de trabalho da solicitacao (D-5), e emite um log estruturado equivalente, sem o numero do
 * cartao em claro (no log, so os quatro ultimos caracteres da chave do evento aparecem).
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ErrorLogService {

    public static final String PROGRAM_ID = "COPAUA0C";
    public static final String TRANSACTION_ID = "CP00";

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HHmmssSSS");
    private static final int MAX_CODE_LENGTH = 100;
    private static final int MAX_EVENT_KEY_LENGTH = 500;
    private static final int MAX_MESSAGE_LENGTH = 50;
    private static final int VISIBLE_KEY_CHARS = 4;

    private final ErrorLogRepository errorLogRepository;

    /**
     * Registra uma ocorrencia sem codigos de erro de fila.
     */
    public ErrorLog record(ErrorLocation location, String eventKey) {
        return record(location, eventKey, null, null);
    }

    /**
     * Registra uma ocorrencia do catalogo, com a chave do evento (numero do cartao ou ID da conta,
     * como chegou; vazia se ausente) e os dois codigos de erro devolvidos pela fila, se houver.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ErrorLog record(ErrorLocation location, String eventKey, String errorCode1, String errorCode2) {
        return write(location, eventKey, location.getMessage(), errorCode1, errorCode2);
    }

    /**
     * Registra uma ocorrencia do catalogo com a mensagem informada no lugar da mensagem do
     * catalogo (truncada em 50 caracteres), a chave do evento e os dois codigos de erro.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public ErrorLog record(ErrorLocation location, String eventKey, String message, String errorCode1,
            String errorCode2) {
        return write(location, eventKey, truncate(message, MAX_MESSAGE_LENGTH), errorCode1, errorCode2);
    }

    private ErrorLog write(ErrorLocation location, String eventKey, String message, String errorCode1,
            String errorCode2) {
        LocalDateTime now = LocalDateTime.now();

        ErrorLog entry = new ErrorLog();
        entry.setLogDate(now.toLocalDate());
        entry.setLogTime(now.format(TIME_FORMAT));
        entry.setProgramId(PROGRAM_ID);
        entry.setTransactionId(TRANSACTION_ID);
        entry.setLocationCode(location.getCode());
        entry.setLevel(location.getLevel());
        entry.setSubsystem(location.getSubsystem());
        entry.setErrorCode1(truncate(errorCode1, MAX_CODE_LENGTH));
        entry.setErrorCode2(truncate(errorCode2, MAX_CODE_LENGTH));
        entry.setMessage(message);
        entry.setEventKey(truncate(eventKey, MAX_EVENT_KEY_LENGTH));

        ErrorLog saved = errorLogRepository.saveAndFlush(entry);
        emit(saved);
        return saved;
    }

    private void emit(ErrorLog entry) {
        String line = "error_log program_id={} transaction_id={} location_code={} level={} subsystem={} "
                + "error_code_1={} error_code_2={} message=\"{}\" event_key={}";
        Object[] fields = {entry.getProgramId(), entry.getTransactionId(), entry.getLocationCode(),
                entry.getLevel(), entry.getSubsystem(), entry.getErrorCode1(), entry.getErrorCode2(),
                entry.getMessage(), mask(entry.getEventKey())};
        switch (entry.getLevel()) {
            case CRITICAL -> log.error(line, fields);
            case WARNING -> log.warn(line, fields);
            case INFO -> log.info(line, fields);
        }
    }

    /**
     * Esconde a chave do evento (pode ser o numero do cartao): mantem so os ultimos caracteres.
     */
    static String mask(String eventKey) {
        if (eventKey == null || eventKey.isEmpty()) {
            return "";
        }
        if (eventKey.length() <= VISIBLE_KEY_CHARS) {
            return "*".repeat(eventKey.length());
        }
        int hidden = eventKey.length() - VISIBLE_KEY_CHARS;
        return "*".repeat(hidden) + eventKey.substring(hidden);
    }

    private static String truncate(String value, int max) {
        if (value == null || value.length() <= max) {
            return value;
        }
        return value.substring(0, max);
    }
}
