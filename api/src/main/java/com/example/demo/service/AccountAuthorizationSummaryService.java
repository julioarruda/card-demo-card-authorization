// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.HashSet;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;

import org.springframework.stereotype.Service;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.AccountDto;
import com.example.demo.dto.AuthorizationSummaryInteractionDto;
import com.example.demo.dto.AuthorizationSummaryScreenDto;
import com.example.demo.dto.CardXrefDto;
import com.example.demo.dto.CustomerDto;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.SummaryScreenAction;
import com.example.demo.enums.SummaryScreenOutcome;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Processa uma interação da consulta de conta e resumo de autorizações pendentes (UC-1, UC-2; API-1
 * {@code interact-account-authorization-summary}), como o CPVS do legado processava a tecla de atenção (D-2).
 *
 * <ul>
 *   <li>PF3 e BACK_TO_MENU → {@link SummaryScreenOutcome#NAVIGATE_TO_MENU}, com o endereço
 *       {@code authorization.main-menu-url}, sem consultar nada (BR-9, D-9);</li>
 *   <li>qualquer outra tecla, ausente ou desconhecida → {@link SummaryScreenOutcome#INVALID_KEY}, sem consultar nada
 *       e sem tocar o estado da lista (BR-9; PF7, PF8, OPEN_SCREEN e RETURN_FROM_DETAIL são da feature 008 e vão ao
 *       {@link AuthorizationListService});</li>
 *   <li>ENTER → valida o ID da conta na ordem de D-4 (BR-1) e só então consulta, nesta ordem, a referência cruzada
 *       pelo ID da conta, a conta, o cliente e o Resumo de autorizações pendentes (BR-2, D-5). O primeiro "não
 *       encontrado" ou a primeira falha técnica param a sequência, sem nova tentativa (BR-6).</li>
 * </ul>
 *
 * <p>Montagem (BR-3, BR-4, D-10): os limites vêm só da Conta, com {@code setScale(2, UNNECESSARY)} (um limite com mais
 * de duas casas não nulas é falha técnica da leitura da conta, V002); as contagens, os valores e os saldos vêm só do
 * Resumo. Sem Resumo, {@code summary} fica nulo (omitido na resposta, nunca zero) e a mensagem de BR-4 é exibida.
 *
 * <p>Registro de erro (BR-6, D-7, NFR-5): cada falha técnica grava um único V001 a V004 com a chave do evento = o ID
 * da conta como informado, {@code error_code_1} = a operação e {@code error_code_2} = as classes da exceção e da sua
 * causa raiz. A mensagem da exceção, o nome, o endereço, o telefone e o número do cartão nunca vão ao Registro de erro
 * nem ao log. ID inválido, tecla inválida, não encontrado, sem resumo e sucesso não gravam nada.
 *
 * <p>Mensagens (D-11): o ID da conta como informado (11 dígitos) e o ID do cliente da referência cruzada com 9
 * dígitos. O serviço não abre transação: as consultas a EXT-1 ficam fora de transação e a leitura do Resumo é
 * {@code readOnly} no adaptador da porta. Nenhuma exceção sai de {@link #interact(AuthorizationSummaryInteractionDto)}.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AccountAuthorizationSummaryService {

    /** Tamanho do ID da conta (BR-1). */
    static final int ACCOUNT_ID_LENGTH = 11;

    /** Destino da navegação de PF3 e BACK_TO_MENU (D-9). */
    static final String MAIN_MENU_TARGET = "main_menu";

    /** Operações registradas em {@code error_code_1} (plano, "Data model"). */
    static final String OP_XREF = "lookup-card-xref-by-account";
    static final String OP_ACCOUNT = "get-account";
    static final String OP_CUSTOMER = "get-customer";
    static final String OP_SUMMARY = "read-pending-authorization-summary";

    private static final String CUSTOMER_ID_FORMAT = "%09d";
    private static final String EXCEPTION_SEPARATOR = "/";
    private static final int MONEY_SCALE = 2;
    private static final char LOW_VALUE = '\u0000';

    private final MasterDataClient masterDataClient;
    private final PendingAuthorizationSummaryReader summaryReader;
    private final ErrorLogService errorLogService;
    private final AuthorizationProperties properties;
    private final AuthorizationListService authorizationListService;

    /**
     * Processa uma interação, como chegou (feature 008: a lista de autorizações pendentes).
     *
     * <ul>
     *   <li>PF3 e BACK_TO_MENU: menu principal, como na 007;</li>
     *   <li>PF7, PF8, OPEN_SCREEN e RETURN_FROM_DETAIL: {@link AuthorizationListService#navigate};</li>
     *   <li>ENTER com linha marcada: a seleção; sem linha marcada: descarta o estado e consulta como na 007, e com
     *       Resumo pede a página 1 da lista;</li>
     *   <li>qualquer outra tecla, ausente ou desconhecida: "Tecla inválida.", sem tocar o estado.</li>
     * </ul>
     *
     * @param userId  o usuário autenticado ({@code Authentication.getName()}), dono do estado de navegação
     * @param request a ação e o ID da conta como digitado; nulo é tratado como ação ausente (tecla inválida)
     * @return a forma da tela, com o resultado que dá o status HTTP; nunca nula
     */
    public AuthorizationSummaryScreenDto interact(String userId, AuthorizationSummaryInteractionDto request) {
        String rawAction = request == null ? null : request.getAction();
        String rawAccountId = request == null ? null : request.getAccountId();

        SummaryScreenAction action = SummaryScreenAction.fromRequest(rawAction);
        if (action != null && action.isNavigation()) {
            return navigateToMenu();
        }
        if (action != null && (action.isListNavigation() || action == SummaryScreenAction.OPEN_SCREEN
                || action == SummaryScreenAction.RETURN_FROM_DETAIL)) {
            return authorizationListService.navigate(userId, action, rawAccountId);
        }
        if (action != SummaryScreenAction.ENTER) {
            return screen(SummaryScreenOutcome.INVALID_KEY, rawAccountId, null);
        }
        Optional<AuthorizationSummaryScreenDto> selection = authorizationListService.select(userId, rawAccountId,
                request.getSelections());
        if (selection.isPresent()) {
            return selection.get();
        }
        authorizationListService.discardOnNewConsultation(userId);
        return consult(userId, rawAccountId);
    }

    // ------------------------------------------------------------------ ação

    /** BR-9, D-9: o endereço do menu principal, sem dado de conta e sem consultar nada. */
    private AuthorizationSummaryScreenDto navigateToMenu() {
        return AuthorizationSummaryScreenDto.builder()
                .navigation(AuthorizationSummaryScreenDto.Navigation.builder()
                        .target(MAIN_MENU_TARGET)
                        .url(properties.getMainMenuUrl())
                        .build())
                .outcome(SummaryScreenOutcome.NAVIGATE_TO_MENU)
                .build();
    }

    // ------------------------------------------------------------------ ENTER

    /** BR-1 e, com o ID válido, a sequência BR-2 com parada no primeiro "não encontrado" ou falha (D-5). */
    private AuthorizationSummaryScreenDto consult(String userId, String rawAccountId) {
        SummaryScreenOutcome invalid = validateAccountId(rawAccountId);
        if (invalid != null) {
            return screen(invalid, rawAccountId, null);
        }
        long accountId = Long.parseLong(rawAccountId);

        try {
            // (1) Referência cruzada pelo ID da conta
            Optional<CardXrefDto> xref = call(ErrorLocation.V001, OP_XREF, SummaryScreenOutcome.XREF_UNAVAILABLE,
                    null, () -> masterDataClient.lookupCardXrefByAccount(accountId));
            if (xref.isEmpty()) {
                return screen(SummaryScreenOutcome.ACCOUNT_NOT_FOUND_IN_XREF, rawAccountId, null);
            }
            Long xrefAccountId = xref.get().getAccountId();
            Long customerId = xref.get().getCustomerId();
            String customerText = formatCustomerId(customerId);

            // (2) Conta pelo ID da conta da referência cruzada; os limites com duas casas, sem arredondar (D-10)
            Optional<AuthorizationSummaryScreenDto.Account> account = call(ErrorLocation.V002, OP_ACCOUNT,
                    SummaryScreenOutcome.ACCOUNT_UNAVAILABLE, null,
                    () -> masterDataClient.getAccount(xrefAccountId).map(found -> toAccount(found, xrefAccountId)));
            if (account.isEmpty()) {
                return screen(SummaryScreenOutcome.ACCOUNT_NOT_FOUND, rawAccountId, null);
            }

            // (3) Cliente pelo ID do cliente da referência cruzada
            Optional<CustomerDto> customer = call(ErrorLocation.V003, OP_CUSTOMER,
                    SummaryScreenOutcome.CUSTOMER_UNAVAILABLE, customerText,
                    () -> masterDataClient.getCustomer(customerId));
            if (customer.isEmpty()) {
                return screen(SummaryScreenOutcome.CUSTOMER_NOT_FOUND, rawAccountId, customerText);
            }

            // (4) Resumo de autorizações pendentes pelo ID da conta; ausente não é erro (BR-4)
            Optional<PendingAuthorizationSummary> summary = call(ErrorLocation.V004, OP_SUMMARY,
                    SummaryScreenOutcome.SUMMARY_UNAVAILABLE, null, () -> summaryReader.findByAccountId(accountId));

            SummaryScreenOutcome outcome = summary.isPresent() ? SummaryScreenOutcome.FOUND
                    : SummaryScreenOutcome.FOUND_WITHOUT_SUMMARY;
            AuthorizationSummaryScreenDto.AuthorizationSummaryScreenDtoBuilder found =
                    AuthorizationSummaryScreenDto.builder()
                            .accountId(rawAccountId)
                            .message(outcome.message(rawAccountId, customerText))
                            .customer(toCustomer(customer.get(), customerId))
                            .account(account.get())
                            .summary(summary.map(AccountAuthorizationSummaryService::toTotals).orElse(null))
                            .outcome(outcome);

            // (5) Feature 008: com Resumo, a página 1 da lista; na falha (V005 já registrado), 503 com os dados da 007
            if (summary.isPresent()) {
                Optional<AuthorizationSummaryScreenDto.AuthorizationList> list =
                        authorizationListService.displayFirstPage(userId, accountId);
                if (list.isPresent()) {
                    found.authorizationList(list.get());
                } else {
                    SummaryScreenOutcome unavailable = SummaryScreenOutcome.AUTHORIZATION_LIST_UNAVAILABLE;
                    found.message(unavailable.message(rawAccountId, customerText))
                            .errorCode(unavailable.getErrorCode())
                            .focusField(unavailable.getFocusField())
                            .outcome(unavailable);
                }
            }
            return found.build();
        } catch (TechnicalFailure failure) {
            recordError(failure, rawAccountId);
            return screen(failure.outcome, rawAccountId, failure.customerText);
        }
    }

    /**
     * BR-1 na ordem de D-4: ausente, vazio ou só de espaços (ou low-values); qualquer caractere fora de {@code 0}–{@code
     * 9} ASCII, inclusive espaço interno ou nas pontas, sinal e dígitos não ASCII; comprimento diferente de 11.
     *
     * @return o resultado da recusa, ou nulo quando o ID é válido
     */
    static SummaryScreenOutcome validateAccountId(String rawAccountId) {
        if (isBlank(rawAccountId)) {
            return SummaryScreenOutcome.ACCOUNT_ID_REQUIRED;
        }
        for (int i = 0; i < rawAccountId.length(); i++) {
            char c = rawAccountId.charAt(i);
            if (c < '0' || c > '9') {
                return SummaryScreenOutcome.ACCOUNT_ID_NOT_NUMERIC;
            }
        }
        if (rawAccountId.length() != ACCOUNT_ID_LENGTH) {
            return SummaryScreenOutcome.ACCOUNT_ID_INVALID_LENGTH;
        }
        return null;
    }

    /** "Em branco" do legado: ausente, vazio ou só espaços/low-values (CLM-0879). */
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

    /**
     * Executa uma consulta; "não encontrado" é {@link Optional#empty()}. Qualquer exceção, ou uma resposta nula que
     * viola o contrato da porta, vira a falha técnica dada (D-5), sem nova tentativa.
     */
    private static <T> Optional<T> call(ErrorLocation location, String operation, SummaryScreenOutcome outcome,
            String customerText, Supplier<Optional<T>> lookup) {
        try {
            return Objects.requireNonNull(lookup.get(), "resposta nula");
        } catch (RuntimeException e) {
            throw new TechnicalFailure(location, operation, outcome, customerText, e);
        }
    }

    // --------------------------------------------------------------- montagem

    /** BR-3, D-10: o ID e os limites só da Conta, com duas casas e sem arredondamento. */
    private static AuthorizationSummaryScreenDto.Account toAccount(AccountDto account, Long xrefAccountId) {
        return AuthorizationSummaryScreenDto.Account.builder()
                .accountId(account.getAccountId() != null ? account.getAccountId() : xrefAccountId)
                .creditLimit(money(account.getCreditLimit()))
                .cashCreditLimit(money(account.getCashCreditLimit()))
                .build();
    }

    /** BR-3: o ID do cliente, o nome, as duas linhas do endereço e o telefone. */
    private static AuthorizationSummaryScreenDto.Customer toCustomer(CustomerDto customer, Long xrefCustomerId) {
        return AuthorizationSummaryScreenDto.Customer.builder()
                .customerId(customer.getCustomerId() != null ? customer.getCustomerId() : xrefCustomerId)
                .name(customer.getName())
                .addressLine1(customer.getAddressLine1())
                .addressLine2(customer.getAddressLine2())
                .phone(customer.getPhone())
                .build();
    }

    /** BR-3: as contagens, os valores e os saldos só do Resumo ({@code numeric(15,2)}). */
    private static AuthorizationSummaryScreenDto.Totals toTotals(PendingAuthorizationSummary summary) {
        return AuthorizationSummaryScreenDto.Totals.builder()
                .approvedAuthCount(summary.getApprovedAuthCount())
                .approvedAuthAmount(summary.getApprovedAuthAmount())
                .declinedAuthCount(summary.getDeclinedAuthCount())
                .declinedAuthAmount(summary.getDeclinedAuthAmount())
                .creditBalance(summary.getCreditBalance())
                .cashBalance(summary.getCashBalance())
                .build();
    }

    /**
     * D-10: escala 2 sem arredondar; um limite ausente ou com mais de duas casas não nulas viola o contrato e lança
     * exceção, tratada como falha técnica da leitura da conta (V002).
     */
    private static BigDecimal money(BigDecimal value) {
        return Objects.requireNonNull(value, "limite ausente").setScale(MONEY_SCALE, RoundingMode.UNNECESSARY);
    }

    /** D-11: o ID do cliente com 9 dígitos, zeros à esquerda. */
    private static String formatCustomerId(Long customerId) {
        return customerId == null ? "" : String.format(Locale.ROOT, CUSTOMER_ID_FORMAT, customerId);
    }

    /** Uma tela sem dados: a mensagem do resultado, o código e o campo para correção, com o ID como recebido. */
    private static AuthorizationSummaryScreenDto screen(SummaryScreenOutcome outcome, String rawAccountId,
            String customerText) {
        return AuthorizationSummaryScreenDto.builder()
                .accountId(rawAccountId)
                .message(outcome.message(rawAccountId, customerText))
                .errorCode(outcome.getErrorCode())
                .focusField(outcome.getFocusField())
                .outcome(outcome)
                .build();
    }

    // ---------------------------------------------------------- Registro de erro

    /**
     * BR-6, D-7: um único V001 a V004, com a chave = o ID da conta como informado, a operação e as classes da exceção.
     * Se a própria gravação falha, só o log fica, sem a mensagem da exceção (a resposta continua a da falha).
     */
    private void recordError(TechnicalFailure failure, String rawAccountId) {
        String exceptionClasses = exceptionClasses(failure.getCause());
        try {
            errorLogService.record(failure.location, rawAccountId, failure.operation, exceptionClasses);
        } catch (RuntimeException e) {
            log.error("error_log_write_failed location_code={} operation={} exception={} event_key={} "
                    + "write_exception={}", failure.location.getCode(), failure.operation, exceptionClasses,
                    ErrorLogService.mask(rawAccountId), e.getClass().getSimpleName());
        }
    }

    /**
     * O nome simples da classe da exceção e, se diferente, o da sua causa raiz (ex.:
     * {@code MasterDataAccessException/ConnectException}); nunca a mensagem.
     */
    static String exceptionClasses(Throwable failure) {
        if (failure == null) {
            return null;
        }
        Throwable root = failure;
        Set<Throwable> seen = new HashSet<>();
        while (root.getCause() != null && seen.add(root)) {
            root = root.getCause();
        }
        String name = failure.getClass().getSimpleName();
        if (root == failure) {
            return name;
        }
        return name + EXCEPTION_SEPARATOR + root.getClass().getSimpleName();
    }

    /** Falha técnica de uma das quatro consultas: o código de localização, a operação e o resultado da tela. */
    private static final class TechnicalFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final ErrorLocation location;
        private final String operation;
        private final SummaryScreenOutcome outcome;
        private final String customerText;

        TechnicalFailure(ErrorLocation location, String operation, SummaryScreenOutcome outcome, String customerText,
                RuntimeException cause) {
            super(operation, cause, false, false);
            this.location = location;
            this.operation = operation;
            this.outcome = outcome;
            this.customerText = customerText;
        }
    }
}
