// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.service;

import com.example.demo.enums.FraudRejectionRule;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Lê o timestamp da autorização e o converte em UTC com resolução de microssegundos (BR-3, D-5).
 *
 * <p>O parser é puro: não usa o relógio do sistema e nunca lança por conteúdo da entrada. O resultado traz o
 * valor em UTC ou a regra de rejeição ({@link FraudRejectionRule}), nunca os dois.
 *
 * <p>Formatos aceitos, sobre o texto do valor JSON como recebido (sem {@code trim}):
 * <ul>
 *   <li>só dígitos (inteiro JSON ou texto): microssegundos Unix em UTC; valor cujo ano sai de 0000 a 9999 ou que
 *       não cabe em {@code long} é {@code AUTH_TIMESTAMP_INVALID};</li>
 *   <li>ISO 8601 {@code uuuu-MM-dd}, separador {@code T} ou espaço, {@code HH:mm:ss}, fração opcional (os 6
 *       primeiros dígitos, completada com zeros, sem arredondar) e deslocamento opcional: ausente, {@code Z},
 *       {@code +00:00} ou {@code -00:00} é UTC; outro deslocamento é {@code AUTH_TIMESTAMP_NOT_UTC}.</li>
 * </ul>
 *
 * <p>Ausente, nulo, vazio ou só espaços é {@code AUTH_TIMESTAMP_MISSING}. Data ou hora inexistente (resolução
 * estrita: mês 13, dia 32, 29/02 de ano comum, segundo 60), ano fora de 4 dígitos, deslocamento sem sentido
 * (fora de ±18:00 ou minutos acima de 59) e qualquer outro formato são {@code AUTH_TIMESTAMP_INVALID}.
 * Quando a data é inexistente e o deslocamento não é UTC, vale a data: {@code AUTH_TIMESTAMP_INVALID}.
 */
@Component
public class AuthTimestampParser {

    private static final Pattern DIGITS = Pattern.compile("^[0-9]+$");
    private static final Pattern ISO = Pattern.compile(
            "^([0-9]{4}-[0-9]{2}-[0-9]{2})[T ]([0-9]{2}:[0-9]{2}:[0-9]{2})(?:[.]([0-9]+))?"
                    + "(?:(Z)|([+-])([0-9]{2}):([0-9]{2}))?$");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter
            .ofPattern("uuuu-MM-dd'T'HH:mm:ss")
            .withResolverStyle(ResolverStyle.STRICT);

    private static final int MICRO_DIGITS = 6;
    private static final int MAX_OFFSET_HOURS = 18;
    private static final int MAX_OFFSET_MINUTES = 59;
    private static final long MICROS_PER_SECOND = 1_000_000L;
    private static final long NANOS_PER_MICRO = 1_000L;
    private static final int MAX_YEAR = 9999;

    /**
     * Lê o timestamp.
     *
     * @param raw texto do valor JSON como recebido (texto do número ou da string); {@code null} é ausente ou nulo
     */
    public Result parse(String raw) {
        if (raw == null || raw.isBlank()) {
            return Result.rejected(FraudRejectionRule.AUTH_TIMESTAMP_MISSING);
        }
        try {
            if (DIGITS.matcher(raw).matches()) {
                return parseUnixMicros(raw);
            }
            Matcher iso = ISO.matcher(raw);
            if (iso.matches()) {
                return parseIso(iso);
            }
        } catch (RuntimeException e) {
            return Result.rejected(FraudRejectionRule.AUTH_TIMESTAMP_INVALID);
        }
        return Result.rejected(FraudRejectionRule.AUTH_TIMESTAMP_INVALID);
    }

    private Result parseUnixMicros(String digits) {
        long micros;
        try {
            micros = Long.parseLong(digits);
        } catch (NumberFormatException e) {
            return Result.rejected(FraudRejectionRule.AUTH_TIMESTAMP_INVALID);
        }
        Instant instant = Instant.ofEpochSecond(
                Math.floorDiv(micros, MICROS_PER_SECOND),
                Math.floorMod(micros, MICROS_PER_SECOND) * NANOS_PER_MICRO);
        LocalDateTime value = LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
        if (value.getYear() < 0 || value.getYear() > MAX_YEAR) {
            return Result.rejected(FraudRejectionRule.AUTH_TIMESTAMP_INVALID);
        }
        return Result.valid(value);
    }

    private Result parseIso(Matcher iso) {
        LocalDateTime base;
        try {
            base = LocalDateTime.parse(iso.group(1) + "T" + iso.group(2), DATE_TIME);
        } catch (DateTimeException e) {
            return Result.rejected(FraudRejectionRule.AUTH_TIMESTAMP_INVALID);
        }

        int nanos = fractionToNanos(iso.group(3));

        if (iso.group(5) != null) {
            int hours = Integer.parseInt(iso.group(6));
            int minutes = Integer.parseInt(iso.group(7));
            if (hours > MAX_OFFSET_HOURS || minutes > MAX_OFFSET_MINUTES
                    || (hours == MAX_OFFSET_HOURS && minutes > 0)) {
                return Result.rejected(FraudRejectionRule.AUTH_TIMESTAMP_INVALID);
            }
            if (hours != 0 || minutes != 0) {
                return Result.rejected(FraudRejectionRule.AUTH_TIMESTAMP_NOT_UTC);
            }
        }
        return Result.valid(base.withNano(nanos));
    }

    /** Os 6 primeiros dígitos da fração, completados com zeros à direita, em nanossegundos (sem arredondar). */
    private static int fractionToNanos(String fraction) {
        if (fraction == null) {
            return 0;
        }
        StringBuilder micros = new StringBuilder(fraction.length() > MICRO_DIGITS
                ? fraction.substring(0, MICRO_DIGITS)
                : fraction);
        while (micros.length() < MICRO_DIGITS) {
            micros.append('0');
        }
        return Integer.parseInt(micros.toString()) * (int) NANOS_PER_MICRO;
    }

    /**
     * Resultado da leitura: o valor em UTC ou a regra de rejeição; exatamente um dos dois é não nulo.
     *
     * @param value     timestamp em UTC, com nanossegundos múltiplos de 1000; nulo quando rejeitado
     * @param rejection regra de rejeição; nula quando válido
     */
    public record Result(LocalDateTime value, FraudRejectionRule rejection) {

        public static Result valid(LocalDateTime value) {
            return new Result(value, null);
        }

        public static Result rejected(FraudRejectionRule rejection) {
            return new Result(null, rejection);
        }

        public boolean isValid() {
            return rejection == null;
        }
    }
}
