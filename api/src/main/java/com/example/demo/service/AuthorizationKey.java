// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.service;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Objects;

/**
 * Chave da autorização na conta (plano, "Data model"): a data e a hora da autorização registradas pelo sistema
 * ({@code authorization_date} + {@code authorization_time}, {@code HHMMSSmmm}), como texto de 17 dígitos
 * ({@code AAAAMMDD} + {@code HHMMSSmmm}).
 *
 * <p>{@link #parse(String)} aceita só 17 dígitos ASCII com data válida no calendário e rejeita o resto com
 * {@link IllegalArgumentException}; {@link #toText()} faz o caminho inverso.
 */
public record AuthorizationKey(LocalDate date, String time) {

    private static final int DATE_LENGTH = 8;
    private static final int TIME_LENGTH = 9;
    private static final int TEXT_LENGTH = DATE_LENGTH + TIME_LENGTH;
    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("uuuuMMdd").withResolverStyle(ResolverStyle.STRICT);

    public AuthorizationKey {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(time, "time");
        if (time.length() != TIME_LENGTH || !isDigits(time)) {
            throw new IllegalArgumentException("A hora da chave deve ter 9 dígitos.");
        }
    }

    /** Lê o texto de 17 dígitos; rejeita nulo, tamanho diferente, não dígito e data inexistente. */
    public static AuthorizationKey parse(String text) {
        if (text == null || text.length() != TEXT_LENGTH || !isDigits(text)) {
            throw new IllegalArgumentException("A chave da autorização deve ter 17 dígitos.");
        }
        LocalDate date;
        try {
            date = LocalDate.parse(text.substring(0, DATE_LENGTH), DATE_FORMAT);
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("A data da chave da autorização é inválida.", e);
        }
        return new AuthorizationKey(date, text.substring(DATE_LENGTH));
    }

    /** O texto de 17 dígitos: {@code AAAAMMDD} + {@code HHMMSSmmm}. */
    public String toText() {
        return DATE_FORMAT.format(date) + time;
    }

    private static boolean isDigits(String value) {
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }
}
