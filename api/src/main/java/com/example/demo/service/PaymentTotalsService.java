// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.service;

import org.springframework.stereotype.Service;

/**
 * Totalização de pagamentos por chave (spec 012, UC-1; plano, D-3, D-4 e D-6).
 *
 * <p>Superfície criada pela tarefa T-01 para os testes de aceitação compilarem; o comportamento é da tarefa T-05.
 */
@Service
public class PaymentTotalsService {

    /** Código de retorno do fim normal. */
    public static final int RETURN_CODE_NORMAL = 0;

    /** Código de retorno do término anormal, na falha de leitura (BR-7, DEC-0022). */
    public static final int RETURN_CODE_ABEND = 16;

    /**
     * Executa a totalização uma vez.
     *
     * @return {@link #RETURN_CODE_NORMAL} ou {@link #RETURN_CODE_ABEND}
     */
    public int run() {
        throw new UnsupportedOperationException("Totalização de pagamentos ainda não implementada (T-05)");
    }
}
