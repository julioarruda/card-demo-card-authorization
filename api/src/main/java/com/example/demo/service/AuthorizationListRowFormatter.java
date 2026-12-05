// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.stereotype.Component;

/**
 * Formatação dos campos de cada linha da lista de autorizações pendentes (BR-3, BR-4; plano, D-9).
 *
 * <p>Trabalha só sobre valores simples, sem acesso a entidade ou a banco. Não depende do {@link java.util.Locale} da
 * JVM: os separadores são montados explicitamente e nenhum {@code double} é usado.
 */
@Component
public class AuthorizationListRowFormatter {

    /** Código de resposta da autorização aprovada (BR-4). */
    private static final String APPROVED_RESPONSE_CODE = "00";

    /** Status de aprovação exibido para código "00" (BR-4). */
    private static final String APPROVED_STATUS = "A";

    /** Status de aprovação exibido para qualquer outro código (BR-4). */
    private static final String DECLINED_STATUS = "D";

    /**
     * Data original da autorização para exibição (BR-3, DEC-0174).
     *
     * <p>Com exatamente seis dígitos ASCII (0 a 9), mês de 01 a 12 e dia de 01 a 31, o texto AAMMDD vira MM/DD/AA
     * (261203 vira 12/03/26). Qualquer outro texto, inclusive vazio, sai como guardado, sem exceção; nulo devolve nulo.
     *
     * @param storedDate a data como guardada (AAMMDD)
     * @return a data em MM/DD/AA ou o texto como guardado
     */
    public String formatOriginalDate(String storedDate) {
        if (storedDate == null || storedDate.length() != 6 || !isAsciiDigits(storedDate)) {
            return storedDate;
        }
        int month = twoDigits(storedDate, 2);
        int day = twoDigits(storedDate, 4);
        if (month < 1 || month > 12 || day < 1 || day > 31) {
            return storedDate;
        }
        return storedDate.substring(2, 4) + "/" + storedDate.substring(4, 6) + "/" + storedDate.substring(0, 2);
    }

    /**
     * Status de aprovação exibido (BR-4, DEC-0052): "A" só com o código de resposta "00"; "D" com qualquer outro
     * código, inclusive nulo.
     *
     * @param responseCode o código de resposta da autorização
     * @return "A" ou "D"
     */
    public String approvalStatus(String responseCode) {
        return APPROVED_RESPONSE_CODE.equals(responseCode) ? APPROVED_STATUS : DECLINED_STATUS;
    }

    /**
     * Valor aprovado no formato brasileiro (BR-3, DEC-0048, DEC-0170): milhar ".", decimal ",", duas casas e sem
     * sinal (valor absoluto), como 12.345.678,90, 0,50 e 1.250,00.
     *
     * <p>Valor nulo sai como "0,00". O valor nunca é arredondado: com mais de duas casas significativas o
     * {@link BigDecimal#setScale(int, RoundingMode)} com {@link RoundingMode#UNNECESSARY} lança
     * {@link ArithmeticException}.
     *
     * @param amount o valor aprovado
     * @return o valor formatado
     */
    public String formatApprovedAmount(BigDecimal amount) {
        BigDecimal scaled = (amount == null ? BigDecimal.ZERO : amount.abs()).setScale(2, RoundingMode.UNNECESSARY);
        String plain = scaled.toPlainString();
        int point = plain.indexOf('.');
        String integerPart = plain.substring(0, point);
        String decimalPart = plain.substring(point + 1);
        StringBuilder grouped = new StringBuilder();
        int length = integerPart.length();
        for (int i = 0; i < length; i++) {
            if (i > 0 && (length - i) % 3 == 0) {
                grouped.append('.');
            }
            grouped.append(integerPart.charAt(i));
        }
        return grouped.append(',').append(decimalPart).toString();
    }

    /** Verdadeiro se todos os caracteres são dígitos ASCII de 0 a 9 (não aceita dígitos de outros alfabetos). */
    private static boolean isAsciiDigits(String text) {
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** O número de dois dígitos ASCII que começa na posição indicada. */
    private static int twoDigits(String text, int start) {
        return (text.charAt(start) - '0') * 10 + (text.charAt(start + 1) - '0');
    }
}
