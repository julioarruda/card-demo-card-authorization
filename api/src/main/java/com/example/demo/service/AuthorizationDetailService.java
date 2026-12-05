// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.AuthorizationDetailInteractionDto;
import com.example.demo.dto.AuthorizationDetailScreenDto;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.enums.DetailScreenAction;
import com.example.demo.enums.DetailScreenOutcome;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.ReasonDescription;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Processa uma interação do detalhe da autorização (UC-1 a UC-4; API-1 {@code interact-authorization-detail}), como o
 * CPVD do legado processava a tecla de atenção (plano, D-2).
 *
 * <p>Ordem de avaliação (D-4); nada é lido antes de o passo correspondente passar:
 * <ol>
 *   <li>PF3 → {@link DetailScreenOutcome#NAVIGATE_TO_LIST}, com {@code ?account_id=} só se o ID da conta é válido
 *       (AC-14, D-10);</li>
 *   <li>sem seleção (ID da conta e chave ausentes, vazios ou só de espaços) → a lista, sem conta (AC-5);</li>
 *   <li>tecla sem função, ausente ou desconhecida → {@link DetailScreenOutcome#INVALID_KEY} (AC-16);</li>
 *   <li>seleção inválida → {@link DetailScreenOutcome#SELECTION_INVALID}, sem Registro de erro (AC-6, BR-11);</li>
 *   <li>ENTER (D-5) e PF8 (D-6) pela porta {@link PendingAuthorizationDetailReader}; PF5 (D-7, D-8) exige a permissão
 *       de marcação de fraude e só então chama {@link ScreenFraudMarkingUnit}.</li>
 * </ol>
 *
 * <p>Formatação (D-9): a data original AAMMDD rearranjada por posição para MM/DD/AA (fora de 6 caracteres, como
 * gravada); A/green com resposta 00 e D/red nas demais; o motivo como gravado com a descrição de BR-3; o valor aprovado
 * com escala 2; a validade como gravada; o status de fraude e a data de relato (MM/dd/yy) só com F ou R (BR-4).
 *
 * <p>Registro de erro (NFR-5, plano "Data model"): cada falha técnica grava um único W001 (ENTER), W002 (PF8) ou W003
 * (PF5), com a chave do evento {@code <conta>|<chave>}, {@code error_code_1} = a operação e {@code error_code_2} = o
 * SQLState e as classes da exceção. O W003 é gravado depois do <i>rollback</i> da unidade (este serviço não abre
 * transação; o {@link ErrorLogService} usa transação própria). Nunca o número do cartão nem a mensagem da exceção.
 * Nenhuma exceção sai de {@link #interact(AuthorizationDetailInteractionDto, boolean)}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthorizationDetailService {

    /** Tamanho do ID da conta (BR-1, "Data model"). */
    static final int ACCOUNT_ID_LENGTH = 11;

    /** Tamanho da chave da autorização, AAAAMMDD + HHMMSSmmm ("Data model"). */
    static final int AUTHORIZATION_KEY_LENGTH = 17;

    /** Destino da navegação de PF3 e da abertura sem seleção (D-10). */
    static final String LIST_TARGET = "pending_authorization_list";

    /** Operações das leituras registradas em {@code error_code_1} (plano, "Data model"). */
    static final String OP_READ_SELECTED = "read-selected-authorization";
    static final String OP_READ_NEXT = "read-next-authorization";

    /**
     * Operação registrada quando a unidade de PF5 falha fora dos passos 1 a 6 de D-7 (no <i>commit</i>), em que a
     * falha não chega como {@link ScreenFraudMarkingException}.
     */
    static final String OP_COMMIT_FRAUD_MARKING = "commit-fraud-marking";

    private static final String ACCOUNT_QUERY_PARAMETER = "account_id=";
    private static final String EVENT_KEY_SEPARATOR = "|";
    private static final int KEY_DATE_LENGTH = 8;
    private static final int RECORDED_DATE_LENGTH = 6;
    private static final int MONEY_SCALE = 2;
    private static final String APPROVED_RESPONSE_CODE = "00";
    private static final String APPROVED = "A";
    private static final String DECLINED = "D";
    private static final String GREEN = "green";
    private static final String RED = "red";
    private static final String FRAUD_REPORTED = "F";
    private static final String FRAUD_REMOVED = "R";
    private static final char LOW_VALUE = '\u0000';

    private static final DateTimeFormatter KEY_DATE = DateTimeFormatter.ofPattern("uuuuMMdd", Locale.ROOT)
            .withResolverStyle(ResolverStyle.STRICT);
    private static final DateTimeFormatter KEY_DATE_OUT = DateTimeFormatter.ofPattern("uuuuMMdd", Locale.ROOT);
    private static final DateTimeFormatter SCREEN_DATE = DateTimeFormatter.ofPattern("MM/dd/yy", Locale.ROOT);

    private final PendingAuthorizationDetailReader detailReader;
    private final ScreenFraudMarkingUnit fraudMarkingUnit;
    private final ErrorLogService errorLogService;
    private final AuthorizationProperties properties;

    /**
     * Processa uma interação, como chegou.
     *
     * @param request      a ação e a seleção como recebidas; nulo é tratado como sem seleção
     * @param canMarkFraud se a autenticação tem a permissão de marcação de fraude da 005 ({@code SCOPE_fraud-marking})
     * @return a forma da tela, com o resultado que dá o status HTTP; nunca nula
     */
    public AuthorizationDetailScreenDto interact(AuthorizationDetailInteractionDto request, boolean canMarkFraud) {
        String rawAction = request == null ? null : request.getAction();
        String rawAccountId = request == null ? null : request.getAccountId();
        String rawKey = request == null ? null : request.getAuthorizationKey();

        DetailScreenAction action = DetailScreenAction.fromRequest(rawAction);

        // (1) PF3: a lista, com a conta só se o ID é válido; nada é lido (AC-14)
        if (action != null && action.isNavigation()) {
            return navigateToList(rawAccountId, rawKey, isValidAccountId(rawAccountId));
        }
        // (2) Sem seleção: a lista, sem conta; nada é lido (AC-5)
        if (isBlank(rawAccountId) && isBlank(rawKey)) {
            return navigateToList(rawAccountId, rawKey, false);
        }
        // (3) Tecla sem função, ausente ou desconhecida (AC-16)
        if (action == null || action.isWithoutFunction()) {
            return screen(DetailScreenOutcome.INVALID_KEY, rawAccountId, rawKey);
        }
        // (4) Seleção inválida: nada é lido e nada vai ao Registro de erro (AC-6, BR-11)
        Selection selection = parseSelection(rawAccountId, rawKey);
        if (selection == null) {
            return screen(DetailScreenOutcome.SELECTION_INVALID, rawAccountId, rawKey);
        }
        // (5) ENTER, PF8 ou PF5
        return switch (action) {
            case ENTER -> showSelected(selection, rawAccountId, rawKey);
            case PF8 -> showNext(selection, rawAccountId, rawKey);
            case PF5 -> toggleFraud(selection, rawAccountId, rawKey, canMarkFraud);
            default -> screen(DetailScreenOutcome.INVALID_KEY, rawAccountId, rawKey);
        };
    }

    // ------------------------------------------------------------------ navegação

    /** D-10: o endereço da lista, com {@code ?account_id=<11 dígitos>} só em PF3 com ID válido. */
    private AuthorizationDetailScreenDto navigateToList(String rawAccountId, String rawKey, boolean withAccount) {
        String url = properties.getPendingAuthorizationListUrl();
        if (withAccount) {
            url = url + (url.contains("?") ? "&" : "?") + ACCOUNT_QUERY_PARAMETER + rawAccountId;
        }
        return AuthorizationDetailScreenDto.builder()
                .accountId(rawAccountId)
                .authorizationKey(rawKey)
                .navigation(AuthorizationDetailScreenDto.Navigation.builder()
                        .target(LIST_TARGET)
                        .url(url)
                        .build())
                .outcome(DetailScreenOutcome.NAVIGATE_TO_LIST)
                .build();
    }

    // ------------------------------------------------------------------ ENTER

    /** D-5: relê sempre do banco, sem bloqueio; vazio é "não encontrada", exceção é W001. */
    private AuthorizationDetailScreenDto showSelected(Selection selection, String rawAccountId, String rawKey) {
        Optional<AuthorizationDetailScreenDto.AuthorizationView> view;
        try {
            view = read(() -> detailReader.findSelected(selection.accountId(), selection.date(), selection.time()))
                    .map(AuthorizationDetailService::toView);
        } catch (RuntimeException e) {
            recordError(ErrorLocation.W001, rawAccountId, rawKey, OP_READ_SELECTED,
                    ScreenFraudMarkingException.detailOf(e));
            return screen(DetailScreenOutcome.AUTHORIZATION_UNAVAILABLE, rawAccountId, rawKey);
        }
        if (view.isEmpty()) {
            return screen(DetailScreenOutcome.AUTHORIZATION_NOT_FOUND, rawAccountId, rawKey);
        }
        return found(DetailScreenOutcome.FOUND, rawAccountId, rawKey, view.get());
    }

    // ------------------------------------------------------------------ PF8

    /**
     * D-6: a seguinte da mesma conta na ordem da lista; com ela, a nova chave passa a ser a selecionada. Sem ela, "Esta
     * já é a última autorização." com a seleção inalterada; exceção é W002, com a seleção inalterada.
     */
    private AuthorizationDetailScreenDto showNext(Selection selection, String rawAccountId, String rawKey) {
        Optional<PendingAuthorizationDetail> next;
        AuthorizationDetailScreenDto.AuthorizationView view = null;
        String nextKey = null;
        try {
            next = read(() -> detailReader.findNext(selection.accountId(), selection.date(), selection.time()));
            if (next.isPresent()) {
                view = toView(next.get());
                nextKey = authorizationKey(next.get());
            }
        } catch (RuntimeException e) {
            recordError(ErrorLocation.W002, rawAccountId, rawKey, OP_READ_NEXT,
                    ScreenFraudMarkingException.detailOf(e));
            return screen(DetailScreenOutcome.NEXT_AUTHORIZATION_UNAVAILABLE, rawAccountId, rawKey);
        }
        if (next.isEmpty()) {
            return screen(DetailScreenOutcome.LAST_AUTHORIZATION, rawAccountId, rawKey);
        }
        return found(DetailScreenOutcome.FOUND, rawAccountId, nextKey, view);
    }

    // ------------------------------------------------------------------ PF5

    /**
     * D-7, D-8: sem a permissão de marcação de fraude, recusa antes de qualquer leitura (AC-23). Com ela, a unidade de
     * trabalho; "não encontrada" é resultado; qualquer falha já foi desfeita quando chega aqui, e grava um único W003.
     */
    private AuthorizationDetailScreenDto toggleFraud(Selection selection, String rawAccountId, String rawKey,
            boolean canMarkFraud) {
        if (!canMarkFraud) {
            return screen(DetailScreenOutcome.FRAUD_MARKING_FORBIDDEN, rawAccountId, rawKey);
        }
        Optional<PendingAuthorizationDetail> marked;
        try {
            marked = read(() -> fraudMarkingUnit.toggle(selection.accountId(), selection.date(), selection.time()));
        } catch (ScreenFraudMarkingException e) {
            recordError(ErrorLocation.W003, rawAccountId, rawKey, e.getOperation(), e.getDetail());
            return screen(DetailScreenOutcome.FRAUD_MARKING_FAILED, rawAccountId, rawKey);
        } catch (RuntimeException e) {
            recordError(ErrorLocation.W003, rawAccountId, rawKey, OP_COMMIT_FRAUD_MARKING,
                    ScreenFraudMarkingException.detailOf(e));
            return screen(DetailScreenOutcome.FRAUD_MARKING_FAILED, rawAccountId, rawKey);
        }
        if (marked.isEmpty()) {
            return screen(DetailScreenOutcome.AUTHORIZATION_NOT_FOUND, rawAccountId, rawKey);
        }
        return found(DetailScreenOutcome.MARKED, rawAccountId, rawKey, toView(marked.get()));
    }

    /** Uma leitura pela porta; uma resposta nula viola o contrato da porta e é falha técnica, sem nova tentativa. */
    private static <T> Optional<T> read(Supplier<Optional<T>> lookup) {
        return Objects.requireNonNull(lookup.get(), "resposta nula");
    }

    // ------------------------------------------------------------------ seleção

    /** A seleção validada (D-4, "Data model"): a conta e a identidade do Detalhe (data e hora da autorização). */
    record Selection(long accountId, LocalDate date, String time) {
    }

    /**
     * "Data model": o ID da conta com exatamente 11 dígitos ASCII; a chave com exatamente 17 dígitos ASCII,
     * AAAAMMDD (data existente, resolução estrita) + HHMMSSmmm (HH 00–23, MM e SS 00–59). Sem aparar espaços.
     *
     * @return a seleção, ou nulo quando é incompleta ou inválida
     */
    static Selection parseSelection(String rawAccountId, String rawKey) {
        if (!isValidAccountId(rawAccountId) || !isAsciiDigits(rawKey, AUTHORIZATION_KEY_LENGTH)) {
            return null;
        }
        LocalDate date;
        try {
            date = LocalDate.parse(rawKey.substring(0, KEY_DATE_LENGTH), KEY_DATE);
        } catch (DateTimeException e) {
            return null;
        }
        String time = rawKey.substring(KEY_DATE_LENGTH);
        int hours = Integer.parseInt(time.substring(0, 2));
        int minutes = Integer.parseInt(time.substring(2, 4));
        int seconds = Integer.parseInt(time.substring(4, 6));
        if (hours > 23 || minutes > 59 || seconds > 59) {
            return null;
        }
        return new Selection(Long.parseLong(rawAccountId), date, time);
    }

    /** BR-1: exatamente 11 dígitos ASCII. */
    static boolean isValidAccountId(String rawAccountId) {
        return isAsciiDigits(rawAccountId, ACCOUNT_ID_LENGTH);
    }

    private static boolean isAsciiDigits(String value, int length) {
        if (value == null || value.length() != length) {
            return false;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c < '0' || c > '9') {
                return false;
            }
        }
        return true;
    }

    /** Ausente, vazio ou só espaços/low-values (o EIBCALEN = 0 do legado, CLM-0949). */
    private static boolean isBlank(String value) {
        if (value == null || value.isEmpty()) {
            return true;
        }
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c) && c != LOW_VALUE) {
                return false;
            }
        }
        return true;
    }

    /** A chave da autorização de um Detalhe: AAAAMMDD + HHMMSSmmm, a identidade da seleção (D-6). */
    private static String authorizationKey(PendingAuthorizationDetail detail) {
        return detail.getAuthorizationDate().format(KEY_DATE_OUT) + detail.getAuthorizationTime();
    }

    // ------------------------------------------------------------------ formatação

    /** D-9, BR-2 a BR-4: só os dados pedidos, já formatados; nenhum outro dado da autorização. */
    static AuthorizationDetailScreenDto.AuthorizationView toView(PendingAuthorizationDetail detail) {
        boolean approved = APPROVED_RESPONSE_CODE.equals(detail.getAuthResponseCode());
        String reasonCode = detail.getAuthResponseReason();
        String fraud = detail.getAuthFraud();
        boolean hasFraudStatus = FRAUD_REPORTED.equals(fraud) || FRAUD_REMOVED.equals(fraud);

        return AuthorizationDetailScreenDto.AuthorizationView.builder()
                .authDate(screenDate(detail.getOriginalAuthDate()))
                .approvalStatus(approved ? APPROVED : DECLINED)
                .approvalStatusColor(approved ? GREEN : RED)
                .reasonCode(reasonCode)
                .reasonDescription(ReasonDescription.describe(reasonCode))
                .approvedAmount(money(detail.getApprovedAmount()))
                .cardExpiryDate(detail.getCardExpiryDate())
                .fraudStatus(hasFraudStatus ? fraud : null)
                .fraudReportDate(hasFraudStatus && detail.getFraudReportDate() != null
                        ? detail.getFraudReportDate().format(SCREEN_DATE) : null)
                .build();
    }

    /** D-9: AAMMDD rearranjado por posição para MM/DD/AA; com outro tamanho, como gravado. */
    static String screenDate(String recorded) {
        if (recorded == null || recorded.length() != RECORDED_DATE_LENGTH) {
            return recorded;
        }
        return recorded.substring(2, 4) + "/" + recorded.substring(4, 6) + "/" + recorded.substring(0, 2);
    }

    /** D-9: decimal exato com escala 2, sem arredondar (a coluna já é {@code numeric(12,2)}). */
    private static BigDecimal money(BigDecimal value) {
        return value == null ? null : value.setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);
    }

    // ------------------------------------------------------------------ respostas

    /** Sucesso com dados: sem mensagem, sem {@code error_code} e sem {@code keep_display}. */
    private static AuthorizationDetailScreenDto found(DetailScreenOutcome outcome, String rawAccountId, String key,
            AuthorizationDetailScreenDto.AuthorizationView view) {
        return AuthorizationDetailScreenDto.builder()
                .accountId(rawAccountId)
                .authorizationKey(key)
                .authorization(view)
                .outcome(outcome)
                .build();
    }

    /** Uma tela sem dados: a mensagem, o código e o {@code keep_display} do resultado, com a seleção como recebida. */
    private static AuthorizationDetailScreenDto screen(DetailScreenOutcome outcome, String rawAccountId,
            String rawKey) {
        return AuthorizationDetailScreenDto.builder()
                .accountId(rawAccountId)
                .authorizationKey(rawKey)
                .message(outcome.getMessage())
                .errorCode(outcome.getErrorCode())
                .keepDisplay(outcome.isKeepDisplay() ? Boolean.TRUE : null)
                .outcome(outcome)
                .build();
    }

    // ---------------------------------------------------------- Registro de erro

    /**
     * Um único W001, W002 ou W003, com a chave {@code <conta>|<chave>}, a operação e o detalhe técnico. Se a própria
     * gravação falha, só o log fica, sem a mensagem da exceção (a resposta continua a da falha).
     */
    private void recordError(ErrorLocation location, String rawAccountId, String rawKey, String operation,
            String detail) {
        String eventKey = rawAccountId + EVENT_KEY_SEPARATOR + rawKey;
        try {
            errorLogService.record(location, eventKey, operation, detail);
        } catch (RuntimeException e) {
            log.error("error_log_write_failed location_code={} operation={} detail={} event_key={} "
                    + "write_exception={}", location.getCode(), operation, detail, ErrorLogService.mask(eventKey),
                    e.getClass().getSimpleName());
        }
    }
}
