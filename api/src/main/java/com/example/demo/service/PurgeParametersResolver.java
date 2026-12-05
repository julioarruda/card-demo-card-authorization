// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.service;

import com.example.demo.dto.PurgeParametersDto;
import org.springframework.stereotype.Component;

/**
 * Determina os parâmetros efetivos do purge (ENT-1) a partir dos valores brutos da configuração: o valor que falta ou é
 * inválido recebe o padrão, sem mensagem (BR-1 a BR-5; plano, D-4).
 */
@Component
public class PurgeParametersResolver {

    /** Dias de expiração padrão. */
    public static final int DEFAULT_EXPIRY_DAYS = 5;

    /** Frequência de checkpoint padrão. */
    public static final int DEFAULT_CHECKPOINT_FREQUENCY = 5;

    /** Frequência de exibição padrão. */
    public static final int DEFAULT_CHECKPOINT_DISPLAY_FREQUENCY = 10;

    /**
     * Os parâmetros efetivos dos valores brutos dados.
     *
     * @param expiryDays                 dias de expiração, como informados
     * @param checkpointFrequency        frequência de checkpoint, como informada
     * @param checkpointDisplayFrequency frequência de exibição, como informada
     * @param debug                      indicador de debug, como informado
     * @return os parâmetros efetivos
     */
    public PurgeParametersDto resolve(String expiryDays, String checkpointFrequency,
            String checkpointDisplayFrequency, String debug) {
        return new PurgeParametersDto(
                parse(expiryDays, "[0-9]{1,2}", 99, DEFAULT_EXPIRY_DAYS),
                parse(checkpointFrequency, "[0-9]{1,5}", 99_999, DEFAULT_CHECKPOINT_FREQUENCY),
                parse(checkpointDisplayFrequency, "[0-9]{1,5}", 99_999, DEFAULT_CHECKPOINT_DISPLAY_FREQUENCY),
                "Y".equals(debug) ? "Y" : "N");
    }

    /** O número de {@code raw} se ele casa com o formato e vai de 1 a {@code max}; senão o padrão. */
    private static int parse(String raw, String format, int max, int defaultValue) {
        if (raw == null || !raw.matches(format)) {
            return defaultValue;
        }
        int value = Integer.parseInt(raw);
        return value >= 1 && value <= max ? value : defaultValue;
    }
}
