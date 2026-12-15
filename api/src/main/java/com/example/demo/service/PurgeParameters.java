// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.service;

/**
 * Parâmetros resolvidos de uma execução do purge de autorizações pendentes expiradas (D-4).
 *
 * @param expiryDays               prazo de expiração, em dias (BR-4); padrão 5
 * @param commitFrequency          frequência de confirmação, em resumos (BR-9); padrão 5
 * @param progressMessageFrequency frequência da mensagem de acompanhamento, em confirmações (BR-10); padrão 10
 * @param debugEnabled             indicador de depuração (feature 015, BR-3); ligado só com "Y"
 */
public record PurgeParameters(int expiryDays, int commitFrequency, int progressMessageFrequency,
        boolean debugEnabled) {

    private static final String DEBUG_ON = "Y";
    private static final int DEFAULT_EXPIRY_DAYS = 5;
    private static final int DEFAULT_COMMIT_FREQUENCY = 5;
    private static final int DEFAULT_PROGRESS_MESSAGE_FREQUENCY = 10;
    private static final int MAX_VALUE = 99;

    /**
     * Resolve os quatro parâmetros, que chegam como texto. Cada um dos três numéricos é aparado nas pontas e só vale se tiver apenas
     * dígitos ASCII e ficar de 1 a 99; senão vale o padrão (5, 5 e 10). O indicador de depuração liga só com o
     * texto exato "Y", sem aparar e sem ignorar maiúsculas; {@code null} ou qualquer outro texto desliga (feature
     * 015, D-2). Nunca lança exceção.
     */
    public static PurgeParameters resolve(String expiryDays, String commitFrequency, String progressMessageFrequency,
            String debugFlag) {
        return new PurgeParameters(
                resolveOne(expiryDays, DEFAULT_EXPIRY_DAYS),
                resolveOne(commitFrequency, DEFAULT_COMMIT_FREQUENCY),
                resolveOne(progressMessageFrequency, DEFAULT_PROGRESS_MESSAGE_FREQUENCY),
                DEBUG_ON.equals(debugFlag));
    }

    private static int resolveOne(String text, int defaultValue) {
        if (text == null) {
            return defaultValue;
        }
        String trimmed = text.strip();
        if (trimmed.isEmpty()) {
            return defaultValue;
        }
        int value = 0;
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                return defaultValue;
            }
            value = value * 10 + (c - '0');
            if (value > MAX_VALUE) {
                // acima de 99 (inclusive um texto longo demais para int): o padrão, sem erro e sem estouro
                return defaultValue;
            }
        }
        return value >= 1 ? value : defaultValue;
    }
}
