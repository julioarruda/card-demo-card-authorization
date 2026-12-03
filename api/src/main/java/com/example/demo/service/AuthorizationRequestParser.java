// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.AuthorizationRequestDto;
import java.math.BigDecimal;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

/**
 * Separa a solicitação de autorização (EVT-1) nas 18 posições do contrato de entrada e a valida (BR-14, D-6).
 *
 * <p>O layout fica só aqui. Os valores são copiados sem {@code trim}; campo "ausente" é vazio, só espaços ou
 * faltando na mensagem, e sai como texto vazio. O parser não decide e não grava nada: uma solicitação inválida
 * volta com {@code valid = false} e com os campos lidos, para quem a processa registrar o aviso A004 e responder
 * 05/9000.
 */
@Component
public class AuthorizationRequestParser {

    /** Quantidade de posições da solicitação (D-6). */
    static final int FIELD_COUNT = 18;

    private static final String SEPARATOR = ",";
    private static final Pattern AMOUNT = Pattern.compile("^[0-9]{1,10}([.][0-9]{1,2})?$");
    private static final Pattern CARD = Pattern.compile("^[0-9]{16}$");

    private final AuthorizationProperties properties;

    public AuthorizationRequestParser(AuthorizationProperties properties) {
        this.properties = properties;
    }

    /** Separa e valida o corpo de uma solicitação; nunca lança por conteúdo do corpo (nulo vale vazio). */
    public AuthorizationRequestDto parse(String body) {
        String text = body == null ? "" : body;
        String[] parts = text.split(SEPARATOR, -1);

        AuthorizationRequestDto request = AuthorizationRequestDto.builder()
                .date(field(parts, 0))
                .time(field(parts, 1))
                .cardNumber(field(parts, 2))
                .authType(field(parts, 3))
                .cardExpiry(field(parts, 4))
                .messageType(field(parts, 5))
                .messageSource(field(parts, 6))
                .processingCode(field(parts, 7))
                .amountText(field(parts, 8))
                .mcc(field(parts, 9))
                .country(field(parts, 10))
                .posEntryMode(field(parts, 11))
                .merchantId(field(parts, 12))
                .merchantName(field(parts, 13))
                .merchantCity(field(parts, 14))
                .merchantState(field(parts, 15))
                .merchantZip(field(parts, 16))
                .transactionId(field(parts, 17))
                .build();

        BigDecimal amount = parseAmount(request.getAmountText());
        request.setAmount(amount);
        request.setValid(text.length() <= properties.getAcceptedSize()
                && amount != null
                && !request.getTransactionId().isEmpty()
                && !request.getDate().isEmpty()
                && !request.getTime().isEmpty()
                && CARD.matcher(request.getCardNumber()).matches());
        return request;
    }

    /** O valor da posição, como chegou; vazio quando falta ou tem só espaços. */
    private static String field(String[] parts, int index) {
        if (index >= parts.length) {
            return "";
        }
        String value = parts[index];
        return value.isBlank() ? "" : value;
    }

    /** O valor numérico, ou nulo se não segue o formato aceito ou não é maior que zero. */
    private static BigDecimal parseAmount(String text) {
        if (!AMOUNT.matcher(text).matches()) {
            return null;
        }
        BigDecimal value = new BigDecimal(text);
        return value.signum() > 0 ? value : null;
    }
}
