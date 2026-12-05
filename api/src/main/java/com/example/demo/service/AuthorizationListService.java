// Feature: 008-lista-paginada-de-autorizacoes-pendentes
package com.example.demo.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Function;

import org.springframework.stereotype.Service;

import com.example.demo.config.AuthorizationProperties;
import com.example.demo.dto.AuthorizationSummaryInteractionDto.RowSelection;
import com.example.demo.dto.AuthorizationSummaryScreenDto;
import com.example.demo.dto.AuthorizationSummaryScreenDto.AuthorizationList;
import com.example.demo.dto.AuthorizationSummaryScreenDto.AuthorizationListRow;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.SummaryScreenAction;
import com.example.demo.enums.SummaryScreenOutcome;
import com.example.demo.service.AuthorizationListNavigationStore.AuthorizationListNavigationState;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Lista paginada de autorizações pendentes da tela de resumo (UC-1 a UC-3; plano, D-4 a D-7, D-10 e D-13).
 *
 * <p>Usa só as portas {@link PendingAuthorizationDetailReader} (Detalhes, ENT-1) e
 * {@link AuthorizationListNavigationStore} (estado de navegação, ENT-3); nunca consulta a conta nem o Resumo.
 * <ul>
 *   <li><b>Página 1</b> ({@link #displayFirstPage(String, long)}): lê do início da lista e guarda o estado na página 1.
 *       O descarte do estado anterior é de {@link #discardOnNewConsultation(String)}, chamado no início do ENTER sem
 *       linha marcada (BR-8).</li>
 *   <li><b>PF8</b> ({@link #nextPage(String, String)}): sem próxima página responde {@code end_of_list} sem leitura;
 *       com próxima, lê a partir da chave guardada de início da próxima página (D-5).</li>
 *   <li><b>PF7</b> ({@link #previousPage(String, String)}): na página 1 responde {@code start_of_list} sem leitura;
 *       nas demais, lê a partir da chave guardada da primeira autorização da página anterior, sem limite de páginas
 *       (D-4).</li>
 *   <li><b>RETURN_FROM_DETAIL</b> ({@link #returnFromDetail(String, String)}): relê a página atual a partir da chave
 *       guardada dela (D-11).</li>
 *   <li><b>OPEN_SCREEN</b> ({@link #openScreen(String)}): descarta o estado e abre a tela sem lista (D-3).</li>
 *   <li><b>Seleção</b> ({@link #select(String, String, List)}): na ordem de D-7, com a releitura do Detalhe só por
 *       conta do estado e chave guardada.</li>
 * </ul>
 * PF7, PF8 e RETURN_FROM_DETAIL sem estado respondem {@code no_list_displayed} sem leitura; sempre usam a conta do
 * estado e devolvem o ID dela, com 11 dígitos, no {@code account_id}; o ID digitado é ignorado (BR-8).
 *
 * <p>Cada leitura de página pede no máximo {@value #PAGE_READ_LIMIT} Detalhes: as cinco linhas e uma sexta, que só diz
 * se há próxima página e de onde ela começa (NFR-4).
 *
 * <p>Falha técnica (BR-11, D-6, D-10): sem nova tentativa, um único V005 com a chave do evento = o ID da conta
 * exibida (11 dígitos), {@code error_code_1} = a operação e {@code error_code_2} = as classes da exceção, nunca a
 * mensagem dela. Ao navegar, a página, as chaves de página e a da próxima ficam como estavam e as chaves das linhas são
 * apagadas, para nenhuma linha ficar selecionável. Uma falha ao ler ou gravar o estado é tratada como falha da leitura
 * da lista; se o estado não pôde ser lido, a conta da mensagem e da chave é o {@code account_id} do pedido. Avisos,
 * recusas e sucessos não gravam nada no Registro de erro.
 *
 * <p>O serviço não abre transação: cada operação das portas roda na sua. Nenhuma exceção sai dos métodos públicos.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class AuthorizationListService {

    /** Linhas exibidas por página (BR-1). */
    static final int ROWS_PER_PAGE = AuthorizationListNavigationStore.ROWS_PER_PAGE;

    /** Detalhes lidos por página: as cinco linhas e uma sexta para saber se há próxima (NFR-4). */
    static final int PAGE_READ_LIMIT = ROWS_PER_PAGE + 1;

    /** Destino da navegação de uma seleção válida (D-11). */
    static final String AUTHORIZATION_DETAIL_TARGET = "authorization_detail";

    /** Operações registradas em {@code error_code_1} (plano, "Data model"). */
    static final String OP_READ_PAGE = "read-authorization-list-page";
    static final String OP_READ_SELECTED = "read-selected-authorization";
    static final String OP_READ_NAVIGATION = "read-authorization-list-navigation";
    static final String OP_SAVE_NAVIGATION = "save-authorization-list-navigation";

    /** Único valor de seleção aceito, sem diferença entre maiúscula e minúscula (BR-10). */
    private static final String SELECT_VALUE = "S";

    private static final String ACCOUNT_ID_FORMAT = "%011d";

    private final PendingAuthorizationDetailReader detailReader;
    private final AuthorizationListNavigationStore navigationStore;
    private final AuthorizationListRowFormatter rowFormatter;
    private final ErrorLogService errorLogService;
    private final AuthorizationProperties properties;

    // ------------------------------------------------------------------ ENTER

    /**
     * Descarta o estado de navegação do usuário no início de um ENTER sem linha marcada (BR-8, D-3). Uma falha só vai
     * ao log, sem dado da conta, e não muda o resultado da consulta (D-10).
     *
     * @param userId o usuário autenticado (sujeito do token)
     */
    public void discardOnNewConsultation(String userId) {
        discardQuietly(userId);
    }

    /**
     * Exibe a página 1 da lista da conta (UC-1, passos 4 a 6): até {@value #PAGE_READ_LIMIT} Detalhes do início da
     * lista, e o estado guardado na página 1 com a chave da página, as chaves das linhas e a da próxima página.
     *
     * <p>Chamado depois da consulta da 007 que encontrou o Resumo, com o estado já descartado. Na falha técnica (da
     * leitura ou da gravação do estado), registra um único V005 com a chave = o ID da conta, não guarda estado e
     * devolve vazio: quem chama responde {@link SummaryScreenOutcome#AUTHORIZATION_LIST_UNAVAILABLE} com os dados da
     * 007 e sem lista (D-6).
     *
     * @param userId    o usuário autenticado
     * @param accountId o ID da conta consultada (validado pela 007)
     * @return a página 1, ou vazio na falha técnica (V005 já registrado)
     */
    public Optional<AuthorizationList> displayFirstPage(String userId, long accountId) {
        try {
            Page page = readPage(accountId, null);
            save(userId, page.toState(accountId, 1), 1, page);
            return Optional.of(page.toList(1));
        } catch (ListFailure failure) {
            recordError(accountText(accountId), failure.operation, failure.getCause());
            return Optional.empty();
        }
    }

    // ------------------------------------------------------------- navegação

    /**
     * Despacha PF7, PF8, RETURN_FROM_DETAIL e OPEN_SCREEN para o método de cada um.
     *
     * @param userId       o usuário autenticado
     * @param action       uma das quatro ações
     * @param rawAccountId o {@code account_id} do pedido, como chegou (só usado se o estado não puder ser lido)
     * @return a forma da tela; nunca nula
     * @throws IllegalArgumentException se a ação não é uma das quatro
     */
    public AuthorizationSummaryScreenDto navigate(String userId, SummaryScreenAction action, String rawAccountId) {
        if (action == null) {
            throw new IllegalArgumentException("ação ausente");
        }
        return switch (action) {
            case PF8 -> nextPage(userId, rawAccountId);
            case PF7 -> previousPage(userId, rawAccountId);
            case RETURN_FROM_DETAIL -> returnFromDetail(userId, rawAccountId);
            case OPEN_SCREEN -> openScreen(userId);
            default -> throw new IllegalArgumentException("ação sem navegação na lista: " + action);
        };
    }

    /**
     * PF8 (UC-2, D-5): sem estado → {@code no_list_displayed}; sem próxima página → {@code end_of_list}, ambos sem
     * leitura. Com próxima página, lê a partir da chave guardada de início dela e exibe a página seguinte. Se essa
     * leitura não trouxer nenhuma linha, responde {@code end_of_list} e passa "há próxima" a falso, sem página vazia.
     *
     * @param userId       o usuário autenticado
     * @param rawAccountId o {@code account_id} do pedido; ignorado, salvo se o estado não puder ser lido
     * @return a forma da tela; nunca nula
     */
    public AuthorizationSummaryScreenDto nextPage(String userId, String rawAccountId) {
        return withState(userId, rawAccountId, state -> {
            if (!state.hasNextPage() || state.nextPageStartKey() == null) {
                return notice(SummaryScreenOutcome.END_OF_LIST, state);
            }
            AuthorizationKey from = storedKey(state.nextPageStartKey());
            Page page = readPage(state.accountId(), from);
            if (page.isEmpty()) {
                save(userId, new AuthorizationListNavigationState(state.accountId(), state.pageNumber(), false, null,
                        state.rowKeys()), state.pageNumber(), null);
                return notice(SummaryScreenOutcome.END_OF_LIST, state);
            }
            int pageNumber = state.pageNumber() + 1;
            save(userId, page.toState(state.accountId(), pageNumber), pageNumber, page);
            return pageDisplayed(state.accountId(), page.toList(pageNumber));
        });
    }

    /**
     * PF7 (UC-2, D-4, D-5): sem estado → {@code no_list_displayed}; na página 1 → {@code start_of_list}, ambos sem
     * leitura. Nas demais páginas, lê a partir da chave guardada da primeira autorização da página anterior e exibe
     * essa página, com as mesmas autorizações que ela mostrou na ida, sem limite de páginas.
     *
     * @param userId       o usuário autenticado
     * @param rawAccountId o {@code account_id} do pedido; ignorado, salvo se o estado não puder ser lido
     * @return a forma da tela; nunca nula
     */
    public AuthorizationSummaryScreenDto previousPage(String userId, String rawAccountId) {
        return withState(userId, rawAccountId, state -> {
            if (state.pageNumber() <= 1) {
                return notice(SummaryScreenOutcome.START_OF_LIST, state);
            }
            int pageNumber = state.pageNumber() - 1;
            return redisplay(userId, state, pageNumber);
        });
    }

    /**
     * RETURN_FROM_DETAIL (D-11): sem estado → {@code no_list_displayed}, sem leitura. Com estado, relê a página atual a
     * partir da chave guardada dela e a exibe de novo, sem consultar a conta nem o Resumo (AC-18).
     *
     * @param userId       o usuário autenticado
     * @param rawAccountId o {@code account_id} do pedido; ignorado, salvo se o estado não puder ser lido
     * @return a forma da tela; nunca nula
     */
    public AuthorizationSummaryScreenDto returnFromDetail(String userId, String rawAccountId) {
        return withState(userId, rawAccountId, state -> redisplay(userId, state, state.pageNumber()));
    }

    /**
     * OPEN_SCREEN (D-3, D-5): descarta o estado do usuário e abre a tela vazia, sem nenhuma leitura. Uma falha ao
     * descartar só vai ao log, como no início do ENTER (D-10): a tela abre do mesmo modo.
     *
     * @param userId o usuário autenticado
     * @return a tela aberta, sem dados; nunca nula
     */
    public AuthorizationSummaryScreenDto openScreen(String userId) {
        discardQuietly(userId);
        return AuthorizationSummaryScreenDto.builder().outcome(SummaryScreenOutcome.SCREEN_OPENED).build();
    }

    // --------------------------------------------------------------- seleção

    /**
     * Se o pedido tem alguma linha marcada: um item de {@code selections} com {@code value} não vazio depois de aparar
     * os espaços (D-7, passo 1). Sem linha marcada, o ENTER é uma nova consulta (UC-3).
     *
     * @param selections as linhas marcadas do pedido; nulo é nenhuma
     * @return verdadeiro se há pelo menos uma linha marcada
     */
    public static boolean hasMarkedRow(List<RowSelection> selections) {
        return !markedRows(selections).isEmpty();
    }

    /**
     * ENTER com linha marcada (UC-3, BR-10, D-7), nesta ordem e sem consultar a conta nem o Resumo:
     * <ol>
     *   <li>nenhuma linha marcada → vazio: quem chama faz uma nova consulta;</li>
     *   <li>mais de uma → {@code multiple_selection};</li>
     *   <li>valor aparado diferente de "S" e "s" → {@code invalid_selection};</li>
     *   <li>sem estado, linha que não é inteiro de 1 a 5, linha sem chave guardada, ou {@code authorization_key}
     *       presente e diferente da chave guardada da linha → {@code invalid_selection};</li>
     *   <li>releitura do Detalhe pela conta do estado e pela chave guardada: ausente → {@code invalid_selection};
     *       falha técnica → {@code authorization_list_unavailable}, como em D-6;</li>
     *   <li>{@code NAVIGATE_TO_DETAIL} com o destino do detalhe e a autorização escolhida; o estado não muda.</li>
     * </ol>
     * As recusas trazem o ID da conta exibida no {@code account_id} quando há lista, nunca o digitado.
     *
     * @param userId       o usuário autenticado
     * @param rawAccountId o {@code account_id} do pedido; ignorado, salvo se o estado não puder ser lido
     * @param selections   as linhas marcadas, como chegaram
     * @return a forma da tela, ou vazio quando não há linha marcada (nova consulta)
     */
    public Optional<AuthorizationSummaryScreenDto> select(String userId, String rawAccountId,
            List<RowSelection> selections) {
        List<RowSelection> marked = markedRows(selections);
        if (marked.isEmpty()) {
            return Optional.empty();
        }

        // Passos 2 e 3: decididos só com o pedido.
        SummaryScreenOutcome refusal = null;
        if (marked.size() > 1) {
            refusal = SummaryScreenOutcome.MULTIPLE_SELECTION;
        } else if (!SELECT_VALUE.equalsIgnoreCase(marked.get(0).getValue().trim())) {
            refusal = SummaryScreenOutcome.INVALID_SELECTION;
        }

        Optional<AuthorizationListNavigationState> found;
        try {
            found = Objects.requireNonNull(navigationStore.find(userId), "resposta nula");
        } catch (RuntimeException e) {
            recordError(rawAccountId, OP_READ_NAVIGATION, e);
            return Optional.of(unavailable(rawAccountId));
        }
        AuthorizationListNavigationState state = found.orElse(null);
        if (refusal != null) {
            return Optional.of(notice(refusal, state));
        }

        // Passo 4: a linha e a chave guardadas no estado.
        if (state == null) {
            return Optional.of(notice(SummaryScreenOutcome.INVALID_SELECTION, null));
        }
        RowSelection selection = marked.get(0);
        Integer row = rowNumber(selection.getRow());
        if (row == null) {
            return Optional.of(notice(SummaryScreenOutcome.INVALID_SELECTION, state));
        }
        String rowKey = state.rowKeys().get(row - 1);
        if (rowKey == null) {
            return Optional.of(notice(SummaryScreenOutcome.INVALID_SELECTION, state));
        }
        String sentKey = selection.getAuthorizationKey();
        if (sentKey != null && !sentKey.isBlank() && !rowKey.equals(sentKey.trim())) {
            return Optional.of(notice(SummaryScreenOutcome.INVALID_SELECTION, state));
        }

        // Passo 5: a releitura pela conta do estado e pela chave guardada.
        try {
            AuthorizationKey key = storedKey(rowKey);
            Optional<PendingAuthorizationDetail> detail;
            try {
                detail = Objects.requireNonNull(detailReader.findByKey(state.accountId(), key.date(), key.time()),
                        "resposta nula");
            } catch (RuntimeException e) {
                throw new ListFailure(OP_READ_SELECTED, e);
            }
            if (detail.isEmpty()) {
                return Optional.of(notice(SummaryScreenOutcome.INVALID_SELECTION, state));
            }

            // Passo 6: o destino do detalhe e a autorização escolhida; o estado não muda.
            return Optional.of(AuthorizationSummaryScreenDto.builder()
                    .accountId(accountText(state.accountId()))
                    .navigation(AuthorizationSummaryScreenDto.Navigation.builder()
                            .target(AUTHORIZATION_DETAIL_TARGET)
                            .url(properties.getAuthorizationDetailUrl())
                            .build())
                    .selectedAuthorization(AuthorizationSummaryScreenDto.SelectedAuthorization.builder()
                            .accountId(state.accountId())
                            .authorizationKey(key.toText())
                            .transactionId(detail.get().getTransactionId())
                            .build())
                    .outcome(SummaryScreenOutcome.NAVIGATE_TO_DETAIL)
                    .build());
        } catch (ListFailure failure) {
            return Optional.of(listUnavailable(userId, state, failure));
        }
    }

    // ------------------------------------------------------------- execução

    /**
     * Lê o estado do usuário e executa a ação sobre ele. Sem estado → {@code no_list_displayed}, sem leitura (AC-16).
     * Falha ao ler o estado → V005 com o {@code account_id} do pedido. Falha dentro da ação → D-6 sobre o estado lido.
     */
    private AuthorizationSummaryScreenDto withState(String userId, String rawAccountId,
            Function<AuthorizationListNavigationState, AuthorizationSummaryScreenDto> action) {
        Optional<AuthorizationListNavigationState> found;
        try {
            found = Objects.requireNonNull(navigationStore.find(userId), "resposta nula");
        } catch (RuntimeException e) {
            recordError(rawAccountId, OP_READ_NAVIGATION, e);
            return unavailable(rawAccountId);
        }
        if (found.isEmpty()) {
            return AuthorizationSummaryScreenDto.builder()
                    .message(SummaryScreenOutcome.NO_LIST_DISPLAYED.message(null, null))
                    .errorCode(SummaryScreenOutcome.NO_LIST_DISPLAYED.getErrorCode())
                    .outcome(SummaryScreenOutcome.NO_LIST_DISPLAYED)
                    .build();
        }
        AuthorizationListNavigationState state = found.get();
        try {
            return action.apply(state);
        } catch (ListFailure failure) {
            return listUnavailable(userId, state, failure);
        }
    }

    /**
     * Exibe de novo uma página já vista (PF7 e RETURN_FROM_DETAIL), a partir da chave guardada da primeira autorização
     * dela. A página 1 sem chave guardada (lista sem nenhuma autorização) é lida do início.
     */
    private AuthorizationSummaryScreenDto redisplay(String userId, AuthorizationListNavigationState state,
            int pageNumber) {
        Optional<String> firstKey;
        try {
            firstKey = Objects.requireNonNull(navigationStore.findPageFirstKey(userId, pageNumber), "resposta nula");
        } catch (RuntimeException e) {
            throw new ListFailure(OP_READ_NAVIGATION, e);
        }
        if (firstKey.isEmpty() && pageNumber > 1) {
            throw new ListFailure(OP_READ_NAVIGATION,
                    new IllegalStateException("chave da página " + pageNumber + " ausente no estado"));
        }
        AuthorizationKey from = firstKey.map(AuthorizationListService::storedKey).orElse(null);
        Page page = readPage(state.accountId(), from);
        save(userId, page.toState(state.accountId(), pageNumber), pageNumber, page);
        return pageDisplayed(state.accountId(), page.toList(pageNumber));
    }

    /**
     * Uma leitura de página: até {@value #PAGE_READ_LIMIT} Detalhes da conta a partir da chave, inclusive, ou do início
     * sem chave. Qualquer falha, inclusive na montagem das linhas, é falha técnica da leitura da lista.
     */
    private Page readPage(long accountId, AuthorizationKey from) {
        try {
            List<PendingAuthorizationDetail> details = Objects.requireNonNull(detailReader.readPage(accountId,
                    from == null ? null : from.date(), from == null ? null : from.time(), PAGE_READ_LIMIT),
                    "resposta nula");
            int shown = Math.min(details.size(), ROWS_PER_PAGE);
            List<AuthorizationListRow> rows = new ArrayList<>(shown);
            List<String> rowKeys = new ArrayList<>(shown);
            for (int i = 0; i < shown; i++) {
                PendingAuthorizationDetail detail = details.get(i);
                String key = keyOf(detail);
                rowKeys.add(key);
                rows.add(toRow(i + 1, key, detail));
            }
            String nextPageStartKey = details.size() > ROWS_PER_PAGE ? keyOf(details.get(ROWS_PER_PAGE)) : null;
            return new Page(Collections.unmodifiableList(rows), Collections.unmodifiableList(rowKeys),
                    nextPageStartKey);
        } catch (RuntimeException e) {
            throw new ListFailure(OP_READ_PAGE, e);
        }
    }

    /**
     * Grava o estado: com linhas, o cabeçalho e a chave da primeira autorização da página (gravada ou regravada), numa
     * só transação; sem linhas, só o cabeçalho.
     */
    private void save(String userId, AuthorizationListNavigationState state, int pageNumber, Page page) {
        try {
            if (page == null || page.isEmpty()) {
                navigationStore.saveRows(userId, state);
            } else {
                navigationStore.saveDisplayedPage(userId, state, pageNumber, page.rowKeys().get(0));
            }
        } catch (RuntimeException e) {
            throw new ListFailure(OP_SAVE_NAVIGATION, e);
        }
    }

    /** Uma chave guardada no estado; texto inválido é falha técnica do estado. */
    private static AuthorizationKey storedKey(String text) {
        try {
            return AuthorizationKey.parse(text);
        } catch (RuntimeException e) {
            throw new ListFailure(OP_READ_NAVIGATION, e);
        }
    }

    /** Descarta o estado; uma falha só vai ao log, sem dado da conta (D-10). */
    private void discardQuietly(String userId) {
        try {
            navigationStore.discard(userId);
        } catch (RuntimeException e) {
            log.error("authorization_list_navigation_discard_failed exception={}",
                    AccountAuthorizationSummaryService.exceptionClasses(e));
        }
    }

    // --------------------------------------------------------------- montagem

    /** A chave da autorização do Detalhe, como texto de 17 dígitos. */
    private static String keyOf(PendingAuthorizationDetail detail) {
        return new AuthorizationKey(detail.getAuthorizationDate(), detail.getAuthorizationTime()).toText();
    }

    /** BR-3, BR-4, D-9: a linha pronta para exibir, sem o número do cartão. */
    private AuthorizationListRow toRow(int rowNumber, String key, PendingAuthorizationDetail detail) {
        return AuthorizationListRow.builder()
                .rowNumber(rowNumber)
                .authorizationKey(key)
                .transactionId(detail.getTransactionId())
                .originalDate(rowFormatter.formatOriginalDate(detail.getOriginalAuthDate()))
                .originalTime(detail.getOriginalAuthTime())
                .authType(detail.getAuthType())
                .approvalStatus(rowFormatter.approvalStatus(detail.getAuthResponseCode()))
                .matchStatus(detail.getMatchStatus())
                .approvedAmount(rowFormatter.formatApprovedAmount(detail.getApprovedAmount()))
                .build();
    }

    /** {@code PAGE_DISPLAYED}: o ID da conta exibida e a página, sem os dados da conta e do Resumo. */
    private static AuthorizationSummaryScreenDto pageDisplayed(Long accountId, AuthorizationList list) {
        return AuthorizationSummaryScreenDto.builder()
                .accountId(accountText(accountId))
                .authorizationList(list)
                .outcome(SummaryScreenOutcome.PAGE_DISPLAYED)
                .build();
    }

    /**
     * Um aviso (início ou fim, 409) ou uma recusa da seleção (422): a mensagem e o código, com o ID da conta exibida
     * quando há lista; a página não muda.
     */
    private static AuthorizationSummaryScreenDto notice(SummaryScreenOutcome outcome,
            AuthorizationListNavigationState state) {
        String account = state == null ? null : accountText(state.accountId());
        return AuthorizationSummaryScreenDto.builder()
                .accountId(account)
                .message(outcome.message(account, null))
                .errorCode(outcome.getErrorCode())
                .focusField(outcome.getFocusField())
                .outcome(outcome)
                .build();
    }

    /** {@code authorization_list_unavailable} (503): a mensagem com a conta, o campo para correção e nenhuma linha. */
    private static AuthorizationSummaryScreenDto unavailable(String account) {
        SummaryScreenOutcome outcome = SummaryScreenOutcome.AUTHORIZATION_LIST_UNAVAILABLE;
        return AuthorizationSummaryScreenDto.builder()
                .accountId(account)
                .message(outcome.message(account == null ? "" : account, null))
                .errorCode(outcome.getErrorCode())
                .focusField(outcome.getFocusField())
                .outcome(outcome)
                .build();
    }

    /**
     * D-6: a falha ao navegar ou ao selecionar. Apaga as chaves das linhas, mantendo a página, as chaves de página e a
     * da próxima; grava um único V005 com a chave = o ID da conta exibida; responde 503 sem linhas.
     */
    private AuthorizationSummaryScreenDto listUnavailable(String userId, AuthorizationListNavigationState state,
            ListFailure failure) {
        try {
            navigationStore.saveRows(userId, new AuthorizationListNavigationState(state.accountId(),
                    state.pageNumber(), state.hasNextPage(), state.nextPageStartKey(), List.of()));
        } catch (RuntimeException e) {
            // O V005 abaixo é o único registro da falha; esta só vai ao log.
            log.error("authorization_list_navigation_row_keys_erase_failed operation={} exception={}",
                    OP_SAVE_NAVIGATION, AccountAuthorizationSummaryService.exceptionClasses(e));
        }
        String account = accountText(state.accountId());
        recordError(account, failure.operation, failure.getCause());
        return unavailable(account);
    }

    /** O ID da conta com 11 dígitos, zeros à esquerda. */
    private static String accountText(Long accountId) {
        return String.format(Locale.ROOT, ACCOUNT_ID_FORMAT, accountId);
    }

    // --------------------------------------------------------------- seleção

    /** As linhas marcadas: itens com {@code value} não vazio depois de aparar os espaços (D-7, passo 1). */
    private static List<RowSelection> markedRows(List<RowSelection> selections) {
        if (selections == null) {
            return List.of();
        }
        List<RowSelection> marked = new ArrayList<>();
        for (RowSelection selection : selections) {
            if (selection != null && selection.getValue() != null && !selection.getValue().trim().isEmpty()) {
                marked.add(selection);
            }
        }
        return marked;
    }

    /** O número da linha, de 1 a 5, a partir do texto do pedido; nulo quando não é um inteiro nesse intervalo. */
    private static Integer rowNumber(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        if (trimmed.isEmpty() || trimmed.length() > 2) {
            return null;
        }
        for (int i = 0; i < trimmed.length(); i++) {
            char c = trimmed.charAt(i);
            if (c < '0' || c > '9') {
                return null;
            }
        }
        int row = Integer.parseInt(trimmed);
        return row >= 1 && row <= ROWS_PER_PAGE ? row : null;
    }

    // ---------------------------------------------------------- Registro de erro

    /**
     * NFR-5, D-10: um único V005, com a chave do evento, a operação e as classes da exceção; nunca a mensagem. Se a
     * própria gravação falha, só o log fica (a resposta continua a da falha).
     */
    private void recordError(String eventKey, String operation, Throwable cause) {
        String exceptionClasses = AccountAuthorizationSummaryService.exceptionClasses(cause);
        try {
            errorLogService.record(ErrorLocation.V005, eventKey, operation, exceptionClasses);
        } catch (RuntimeException e) {
            log.error("error_log_write_failed location_code={} operation={} exception={} event_key={} "
                    + "write_exception={}", ErrorLocation.V005.getCode(), operation, exceptionClasses,
                    ErrorLogService.mask(eventKey), e.getClass().getSimpleName());
        }
    }

    // ------------------------------------------------------------------ tipos

    /** Uma página lida: as linhas exibidas (0 a 5), as chaves delas e a chave de início da próxima, se houver. */
    private record Page(List<AuthorizationListRow> rows, List<String> rowKeys, String nextPageStartKey) {

        boolean isEmpty() {
            return rows.isEmpty();
        }

        boolean hasNextPage() {
            return nextPageStartKey != null;
        }

        AuthorizationListNavigationState toState(Long accountId, int pageNumber) {
            return new AuthorizationListNavigationState(accountId, pageNumber, hasNextPage(), nextPageStartKey,
                    rowKeys);
        }

        AuthorizationList toList(int pageNumber) {
            return AuthorizationList.builder()
                    .pageNumber(pageNumber)
                    .hasNextPage(hasNextPage())
                    .rows(rows)
                    .build();
        }
    }

    /** Falha técnica da lista: a operação registrada em {@code error_code_1} e a exceção original. */
    private static final class ListFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final String operation;

        ListFailure(String operation, Throwable cause) {
            super(operation, cause, false, false);
            this.operation = operation;
        }
    }
}
