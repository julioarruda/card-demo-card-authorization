// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
package com.example.demo.authorization.support;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Relógio fixável em uma data para os testes de aceitação da feature
 * 004-registro-de-autorizacao-com-indicadores-de-fraude (D-12).
 *
 * <p>Declarado como {@code @Primary}, substitui o bean {@code Clock} do sistema, de modo que
 * {@code LocalDate.now(clock)} devolve a data fixada e os testes controlam a data de relato do Registro de fraude
 * (AC-18, AC-29, AC-30). O instante é sempre o meio-dia da data fixada no fuso do relógio, longe da meia-noite,
 * para a data não mudar por diferença de fuso. A data inicial é {@link #DEFAULT_DATE}.
 */
public class MutableClock extends Clock {

    /** Data inicial e a data de {@link #reset()}: 2026-03-15, a "data corrente do sistema" de AC-1 e AC-18. */
    public static final LocalDate DEFAULT_DATE = LocalDate.of(2026, 3, 15);

    private final ZoneId zone;
    private volatile LocalDate date;

    public MutableClock() {
        this(ZoneId.systemDefault());
    }

    private MutableClock(ZoneId zone) {
        this.zone = Objects.requireNonNull(zone, "zone");
        this.date = DEFAULT_DATE;
    }

    /** Fixa a data corrente do sistema. */
    public void setDate(LocalDate newDate) {
        this.date = Objects.requireNonNull(newDate, "newDate");
    }

    /** A data fixada no momento. */
    public LocalDate date() {
        return date;
    }

    /** Volta à data inicial ({@link #DEFAULT_DATE}); chamado antes de cada teste. */
    public void reset() {
        this.date = DEFAULT_DATE;
    }

    @Override
    public ZoneId getZone() {
        return zone;
    }

    @Override
    public Clock withZone(ZoneId newZone) {
        return Clock.fixed(instant(), newZone);
    }

    @Override
    public Instant instant() {
        return date.atTime(LocalTime.NOON).atZone(zone).toInstant();
    }
}
