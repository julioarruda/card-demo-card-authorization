// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.service;

import org.springframework.stereotype.Service;

/**
 * Purge das autorizações pendentes expiradas (spec 011, UC-1; plano, D-3, D-6, D-7 e D-8).
 *
 * <p>Só a superfície por enquanto (T-01): a assinatura e os códigos de retorno do plano. O comportamento vem em T-05.
 */
@Service
public class ExpiredAuthorizationPurgeService {

    /** Código de retorno do fim normal (BR-7). */
    public static final int RETURN_CODE_NORMAL = 0;

    /** Código de retorno do término anormal (BR-8). */
    public static final int RETURN_CODE_ABEND = 16;

    /**
     * Executa o purge uma vez.
     *
     * @param expiryDays               prazo de expiração em dias, como informado ({@code null} = não informado)
     * @param commitFrequency          frequência de confirmação em resumos, como informada
     * @param progressMessageFrequency frequência da mensagem de acompanhamento em confirmações, como informada
     * @return {@link #RETURN_CODE_NORMAL} ou {@link #RETURN_CODE_ABEND}
     */
    public int run(String expiryDays, String commitFrequency, String progressMessageFrequency) {
        throw new UnsupportedOperationException("Purge das autorizações expiradas ainda não implementado (T-05)");
    }
}
