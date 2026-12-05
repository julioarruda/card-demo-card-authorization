// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.authorization.support;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Objects;

/**
 * Relógio com data e hora ajustáveis para os testes de aceitação da feature
 * 010-parametros-e-controle-do-purge-de-autorizacoes (plano, D-12).
 *
 * <p>Declarado como {@code @Primary}, substitui o bean {@code Clock} do sistema. Diferente do {@code MutableClock} da
 * feature 004, que fica sempre ao meio-dia, este aceita qualquer data e hora, para o teste de AC-10 pôr o relógio às
 * 23h50 do dia D e, no meio da execução, às 00h10 do dia D+1. Os valores são interpretados no fuso do relógio (o fuso
 * padrão da JVM), de modo que {@code LocalDate.now(clock)} devolve a data ajustada.
 */
public class SettableClock extends Clock {

    /** Data e hora iniciais e as de {@link #reset()}: 2026-03-15 ao meio-dia. */
    public static final LocalDateTime DEFAULT_DATE_TIME = LocalDateTime.of(2026, 3, 15, 12, 0, 0);

    private final ZoneId zone;
    private volatile LocalDateTime dateTime = DEFAULT_DATE_TIME;

    public SettableClock() {
        this(ZoneId.systemDefault());
    }

    private SettableClock(ZoneId zone) {
        this.zone = Objects.requireNonNull(zone, "zone");
    }

    /** Ajusta a data e a hora correntes do sistema. */
    public void set(LocalDateTime newDateTime) {
        this.dateTime = Objects.requireNonNull(newDateTime, "newDateTime");
    }

    /** A data e a hora ajustadas no momento. */
    public LocalDateTime dateTime() {
        return dateTime;
    }

    /** A data ajustada no momento. */
    public LocalDate date() {
        return dateTime.toLocalDate();
    }

    /** Volta à data e hora iniciais ({@link #DEFAULT_DATE_TIME}); chamado antes de cada teste. */
    public void reset() {
        this.dateTime = DEFAULT_DATE_TIME;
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
        return dateTime.atZone(zone).toInstant();
    }
}
