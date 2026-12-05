// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.dto;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Contexto entregue à regra do purge (plano, D-5): os dias de expiração efetivos e a data de referência capturada uma
 * vez no início da execução.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurgeRunContextDto {

    /** Dias de expiração efetivos (ENT-1). */
    private int expiryDays;

    /** Data de referência da execução. */
    private LocalDate referenceDate;

    /**
     * Se a autorização da data dada excede o prazo: dias corridos de {@code authorizationDate} até a data de referência
     * maiores que os dias de expiração (BR-6).
     *
     * @param authorizationDate a data da autorização
     * @return {@code true} se excede o prazo
     */
    public boolean exceedsExpiry(LocalDate authorizationDate) {
        return ChronoUnit.DAYS.between(authorizationDate, referenceDate) > expiryDays;
    }
}
