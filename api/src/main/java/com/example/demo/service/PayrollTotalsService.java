// Feature: 013-totalizacao-de-folha-de-pagamento
package com.example.demo.service;

import java.math.BigDecimal;
import org.springframework.stereotype.Service;

/**
 * Totalização de folha de pagamento (spec 013, UC-1; plano, D-3, D-4 e D-6).
 *
 * <p>Superfície criada pela tarefa T-01 para os testes de aceitação compilarem; o comportamento é da tarefa T-06.
 */
@Service
public class PayrollTotalsService {

    /** Código de retorno do fim normal. */
    public static final int RETURN_CODE_NORMAL = 0;

    /** Código de retorno do término anormal, na falha de leitura (BR-10, DEC-0022). */
    public static final int RETURN_CODE_ABEND = 16;

    /** Tamanho máximo da chave; acima disso o registro é recusado (BR-1). */
    public static final int MAX_KEY_LENGTH = 14;

    /** Número máximo de lançamentos por registro; acima disso o registro é recusado (BR-7). */
    public static final int MAX_ENTRIES = 999;

    /** Limite das horas trabalhadas (BR-6). */
    public static final BigDecimal MAX_HOURS = new BigDecimal("999.99");

    /**
     * Executa a totalização uma vez.
     *
     * @return {@link #RETURN_CODE_NORMAL} ou {@link #RETURN_CODE_ABEND}
     */
    public int run() {
        throw new UnsupportedOperationException("Totalização de folha ainda não implementada (T-06)");
    }
}
