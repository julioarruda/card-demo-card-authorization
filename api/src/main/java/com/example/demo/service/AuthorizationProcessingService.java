// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

import java.math.BigDecimal;
import java.sql.SQLException;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

import org.hibernate.JDBCException;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.example.demo.dto.AccountDto;
import com.example.demo.dto.AuthorizationRequestDto;
import com.example.demo.dto.AuthorizationResponseDto;
import com.example.demo.dto.CardDto;
import com.example.demo.dto.CardXrefDto;
import com.example.demo.dto.CustomerDto;
import com.example.demo.dto.InboundAuthorizationMessageDto;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.enums.ErrorLocation;
import com.example.demo.enums.ReasonCode;
import com.example.demo.enums.ResponseCode;
import com.example.demo.repository.PendingAuthorizationSummaryRepository;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.extern.slf4j.Slf4j;

/**
 * Unidade de trabalho de uma solicitação de autorização (UC-1, passos 2 a 10; D-4).
 *
 * <p>Ordem: separar e validar (aviso A004 se inválida) → referência cruzada, registro do cartão, conta e cliente
 * (avisos A001, A005, A002, A003; falhas técnicas C001, C004, C002, C003) → ler o resumo com bloqueio (I002, inclusive a espera além de
 * {@code authorization.lock-wait-ms}) → decidir pela ordem de prioridade 4100, 4200, 4300 (003: D-5) → gravar resumo
 * e detalhe (I003, I004) → {@code flush} → enviar a
 * resposta → confirmar. Leitura do resumo, gravação, {@code flush} e envio correm numa só transação
 * ({@link TransactionTemplate}): o {@code flush} vem antes do envio para que um erro de gravação apareça antes de
 * responder, e a confirmação só acontece depois do envio (BR-16).
 *
 * <ul>
 *   <li>Falha técnica (consulta, leitura do resumo ou gravação): a transação é desfeita, o erro crítico é registrado
 *       e o solicitante recebe 05/9000 com valor aprovado 0 (AC-26, AC-27, AC-30).
 *   <li>Falha no envio da resposta: erro crítico M004 com o número do cartão como chave do evento, a transação é
 *       desfeita e nenhuma outra resposta é tentada (AC-28). Solicitação sem reply-to é tratada da mesma forma
 *       (D-10). A falta do adaptador de envio (fila de resposta desligada) também é falha de envio.
 *   <li>Falha na confirmação depois do envio: a transação é desfeita pelo gerenciador de transação, o erro crítico
 *       I003 é registrado com a chave da conta e nenhuma outra resposta é tentada, porque uma já foi enviada.
 *   <li>Cartão (referência cruzada ou registro do cartão) ou conta não reconhecidos: recusa 05/3100 sem abrir a
 *       transação de gravação; nada é gravado no resumo nem no detalhe, mesmo que exista resumo para a conta
 *       (AC-8, AC-9, AC-18, AC-32; 003: AC-3, AC-18).
 * </ul>
 *
 * <p>O Registro de erro é gravado pelo {@link ErrorLogService}, em transação própria, sempre depois de a
 * transação da solicitação ter sido desfeita (ou fora dela), para sobreviver ao rollback. Cada chamada de
 * {@link #process(InboundAuthorizationMessageDto)} é uma unidade própria: uma solicitação com falha não afeta o que
 * outra já confirmou (AC-29).
 *
 * <p>Criação concorrente do primeiro resumo de uma conta (D-7): se a gravação do resumo novo esbarra em chave
 * duplicada, a transação é desfeita e reexecutada uma vez, agora lendo com bloqueio o resumo criado pelo outro
 * processamento.
 */
@Service
@Slf4j
public class AuthorizationProcessingService {

    private static final String SUMMARY_TABLE = "pending_authorization_summary";
    private static final String DETAIL_TABLE = "pending_authorization_detail";
    private static final String UNIQUE_VIOLATION_SQL_STATE = "23505";

    private final AuthorizationRequestParser requestParser;
    private final AuthorizationResponseFormatter responseFormatter;
    private final MasterDataClient masterDataClient;
    private final AuthorizationDecisionService decisionService;
    private final PendingAuthorizationService pendingAuthorizationService;
    private final PendingAuthorizationSummaryRepository summaryRepository;
    /**
     * Porta de EXT-2 resolvida só no envio: o adaptador JMS só existe com {@code authorization.receiver-enabled=true}
     * e o contexto precisa subir sem ele (padrão {@code false}). Sem adaptador no envio, a falha é M004.
     */
    private final ObjectProvider<AuthorizationReplySender> replySenderProvider;
    private final ErrorLogService errorLogService;
    private final TransactionTemplate transactionTemplate;

    @PersistenceContext
    private EntityManager entityManager;

    public AuthorizationProcessingService(AuthorizationRequestParser requestParser,
            AuthorizationResponseFormatter responseFormatter, MasterDataClient masterDataClient,
            AuthorizationDecisionService decisionService, PendingAuthorizationService pendingAuthorizationService,
            PendingAuthorizationSummaryRepository summaryRepository,
            ObjectProvider<AuthorizationReplySender> replySenderProvider, ErrorLogService errorLogService,
            PlatformTransactionManager transactionManager) {
        this.requestParser = requestParser;
        this.responseFormatter = responseFormatter;
        this.masterDataClient = masterDataClient;
        this.decisionService = decisionService;
        this.pendingAuthorizationService = pendingAuthorizationService;
        this.summaryRepository = summaryRepository;
        this.replySenderProvider = replySenderProvider;
        this.errorLogService = errorLogService;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /**
     * Processa uma solicitação recebida da fila de requisição: decide, registra, responde e confirma como uma
     * unidade. As falhas previstas pela spec são tratadas aqui (registro de erro e, quando possível, resposta
     * 05/9000) e não se propagam.
     */
    public void process(InboundAuthorizationMessageDto message) {
        AuthorizationRequestDto request = requestParser.parse(message.getBody());

        // Passo 2: solicitação inválida não segue para a decisão (BR-14, AC-19, AC-20, AC-22, AC-34, AC-35).
        if (!request.isValid()) {
            log.warn("Solicitação de autorização inválida rejeitada (correlação {})", message.getCorrelationId());
            errorLogService.record(ErrorLocation.A004, request.getCardNumber());
            replyOutsideUnit(message, request, responseFormatter.toRejection(request));
            return;
        }

        // Passos 3 e 4: referência cruzada, conta e cliente em EXT-4.
        MasterData masterData;
        try {
            masterData = lookUpMasterData(request);
        } catch (TechnicalFailure failure) {
            handleTechnicalFailure(message, request, failure);
            return;
        }
        if (masterData == null) {
            // Cartão ou conta não reconhecidos: recusa 3100, nada gravado (AC-8, AC-9, AC-18, AC-32).
            replyOutsideUnit(message, request, responseFormatter.toResponse(request, ResponseCode.DECLINED,
                    ReasonCode.CARD_NOT_FOUND, BigDecimal.ZERO));
            return;
        }

        // Passos 5 a 10: resumo com bloqueio, decisão, gravação, flush, envio e confirmação.
        AtomicBoolean replySent = new AtomicBoolean();
        try {
            runUnitWithRetry(message, request, masterData, replySent);
        } catch (TechnicalFailure failure) {
            handleTechnicalFailure(message, request, failure);
        } catch (ReplyFailure failure) {
            log.error("Falha ao enviar a resposta; a unidade da solicitação foi desfeita (correlação {})",
                    message.getCorrelationId(), failure.getCause());
            errorLogService.record(ErrorLocation.M004, request.getCardNumber());
        } catch (RuntimeException failure) {
            if (!replySent.get()) {
                throw failure;
            }
            // Falha na confirmação depois do envio: o gerenciador de transação já desfez a unidade. A resposta já
            // foi entregue, então nenhuma outra é tentada (como em AC-28); só o erro crítico I003 (AC-27).
            String accountKey = String.valueOf(masterData.xref().getAccountId());
            log.error("Falha ao confirmar a unidade da solicitação depois do envio da resposta; nada foi gravado "
                    + "(correlação {})", message.getCorrelationId(), failure);
            errorLogService.record(ErrorLocation.I003, accountKey);
        }
    }

    // ------------------------------------------------------------------ consultas

    /**
     * Consulta a referência cruzada, o registro do cartão, a conta e o cliente. Devolve {@code null} quando o cartão
     * ou a conta não são reconhecidos (avisos A001, A005, A002 já registrados); cliente não encontrado só gera o aviso A003 (AC-25).
     */
    private MasterData lookUpMasterData(AuthorizationRequestDto request) {
        String cardNumber = request.getCardNumber();

        Optional<CardXrefDto> xref = call(ErrorLocation.C001, cardNumber,
                () -> masterDataClient.lookupCardXref(cardNumber));
        if (xref.isEmpty()) {
            errorLogService.record(ErrorLocation.A001, cardNumber);
            return null;
        }

        // Registro do cartão logo depois da referência cruzada e antes da conta (003, D-4): não encontrado é o aviso
        // A005 e a recusa 3100; falha técnica é C004 com o número do cartão como chave do evento.
        Optional<CardDto> card = call(ErrorLocation.C004, cardNumber, () -> masterDataClient.lookupCard(cardNumber));
        if (card.isEmpty()) {
            errorLogService.record(ErrorLocation.A005, cardNumber);
            return null;
        }

        Long accountId = xref.get().getAccountId();
        Long customerId = xref.get().getCustomerId();
        String accountKey = String.valueOf(accountId);

        Optional<AccountDto> account = call(ErrorLocation.C002, accountKey,
                () -> masterDataClient.getAccount(accountId));
        if (account.isEmpty()) {
            errorLogService.record(ErrorLocation.A002, accountKey);
            return null;
        }

        Optional<CustomerDto> customer = call(ErrorLocation.C003, accountKey,
                () -> masterDataClient.getCustomer(customerId));
        if (customer.isEmpty()) {
            // O cliente não entra na decisão nem no motivo (BR-8): só o aviso.
            errorLogService.record(ErrorLocation.A003, accountKey);
        }
        return new MasterData(xref.get(), card.get(), account.get());
    }

    /** Executa uma consulta de EXT-4; qualquer falha que não seja "não encontrado" vira a falha técnica dada. */
    private static <T> T call(ErrorLocation location, String eventKey, Supplier<T> lookup) {
        try {
            return lookup.get();
        } catch (RuntimeException e) {
            throw new TechnicalFailure(location, eventKey, e, false);
        }
    }

    // ---------------------------------------------------------- unidade de trabalho

    /** Executa a unidade; reexecuta uma vez quando dois processamentos criam ao mesmo tempo o resumo (D-7). */
    private void runUnitWithRetry(InboundAuthorizationMessageDto message, AuthorizationRequestDto request,
            MasterData masterData, AtomicBoolean replySent) {
        try {
            transactionTemplate.executeWithoutResult(status -> runUnit(message, request, masterData, replySent));
        } catch (TechnicalFailure failure) {
            if (!failure.concurrentSummaryCreation()) {
                throw failure;
            }
            log.warn("Resumo criado por outro processamento ao mesmo tempo; a unidade é reexecutada uma vez "
                    + "(correlação {})", message.getCorrelationId());
            transactionTemplate.executeWithoutResult(status -> runUnit(message, request, masterData, replySent));
        }
    }

    /**
     * Corpo da transação: qualquer exceção lançada daqui desfaz tudo o que a solicitação gravou. Marca
     * {@code replySent} quando a resposta foi entregue, para distinguir uma falha na confirmação que vem depois.
     */
    private void runUnit(InboundAuthorizationMessageDto message, AuthorizationRequestDto request,
            MasterData masterData, AtomicBoolean replySent) {
        replySent.set(false);
        CardXrefDto xref = masterData.xref();
        AccountDto account = masterData.account();
        Long accountId = xref.getAccountId();
        String accountKey = String.valueOf(accountId);

        // Passo 5: resumo com bloqueio e espera limitada (D-7); estouro da espera é falha técnica (AC-30).
        PendingAuthorizationSummary summary;
        try {
            summary = summaryRepository.findByAccountIdForUpdate(accountId).orElse(null);
        } catch (RuntimeException e) {
            throw new TechnicalFailure(ErrorLocation.I002, accountKey, e, false);
        }

        // Passos 6 e 7: decisão pela ordem de prioridade 4100 → 4200 → 4300 → aprovação (003: D-5, D-6), com o
        // indicador de cartão ativo do registro do cartão.
        AuthorizationDecisionService.Decision decision = decisionService.decide(request.getAmount(), summary,
                account, masterData.card().isActive());

        // Passo 8: gravação do resumo e do detalhe, com flush antes do envio; as recusas 4200 e 4300 seguem o
        // caminho de qualquer recusa (003: D-7).
        try {
            pendingAuthorizationService.register(accountData(xref, account), requestData(request),
                    decisionData(request, decision));
            entityManager.flush();
        } catch (RuntimeException e) {
            ErrorLocation location = writeFailureLocation(e);
            boolean concurrentCreation = summary == null && location == ErrorLocation.I003
                    && isUniqueViolation(e);
            throw new TechnicalFailure(location, accountKey, e, concurrentCreation);
        }

        // Passo 9: envio dentro da transação; falha desfaz a gravação (AC-28, BR-16).
        AuthorizationResponseDto response = responseFormatter.toResponse(request, decision.responseCode(),
                decision.reasonCode(), decision.approvedAmount());
        send(message, response);
        replySent.set(true);
        // Passo 10: a confirmação é feita pelo TransactionTemplate ao sair daqui.
    }

    private static PendingAuthorizationService.AccountData accountData(CardXrefDto xref, AccountDto account) {
        return new PendingAuthorizationService.AccountData(xref.getAccountId(), xref.getCustomerId(),
                account.getCreditLimit(), account.getCashCreditLimit(), account.getCurrentBalance());
    }

    private static PendingAuthorizationService.RequestData requestData(AuthorizationRequestDto request) {
        return new PendingAuthorizationService.RequestData(request.getDate(), request.getTime(),
                request.getCardNumber(), request.getAuthType(), request.getCardExpiry(), request.getMessageType(),
                request.getMessageSource(), request.getProcessingCode(), request.getMcc(), request.getCountry(),
                request.getPosEntryMode(), request.getMerchantId(), request.getMerchantName(),
                request.getMerchantCity(), request.getMerchantState(), request.getMerchantZip(),
                request.getTransactionId());
    }

    private static PendingAuthorizationService.DecisionData decisionData(AuthorizationRequestDto request,
            AuthorizationDecisionService.Decision decision) {
        return new PendingAuthorizationService.DecisionData(decision.isApproved(), request.getAmount(),
                decision.approvedAmount(), decision.responseCode().getCode(), decision.reasonCode().getCode());
    }

    // ------------------------------------------------------------------- respostas

    /**
     * Envia a resposta; qualquer falha (inclusive a falta de reply-to, D-10, ou a falta do adaptador de envio) vira
     * {@link ReplyFailure}.
     */
    private void send(InboundAuthorizationMessageDto message, AuthorizationResponseDto response) {
        String replyTo = message.getReplyTo();
        if (replyTo == null || replyTo.isBlank()) {
            throw new ReplyFailure(new AuthorizationReplySender.ReplySendException(
                    "solicitação sem destino de resposta (reply-to)"));
        }
        try {
            AuthorizationReplySender replySender = replySenderProvider.getIfAvailable();
            if (replySender == null) {
                throw new AuthorizationReplySender.ReplySendException(
                        "nenhum adaptador de envio de resposta disponível (authorization.receiver-enabled)");
            }
            replySender.send(replyTo, message.getCorrelationId(), responseFormatter.format(response));
        } catch (RuntimeException e) {
            throw new ReplyFailure(e);
        }
    }

    /** Envia uma resposta fora da transação de gravação; em falha registra M004 e não tenta outra. */
    private void replyOutsideUnit(InboundAuthorizationMessageDto message, AuthorizationRequestDto request,
            AuthorizationResponseDto response) {
        try {
            send(message, response);
        } catch (ReplyFailure failure) {
            log.error("Falha ao enviar a resposta (correlação {})", message.getCorrelationId(), failure.getCause());
            errorLogService.record(ErrorLocation.M004, request.getCardNumber());
        }
    }

    /**
     * Falha técnica: a transação já foi desfeita (ou nem foi aberta). Registra o erro crítico e responde 05/9000
     * com valor aprovado 0 (BR-15).
     */
    private void handleTechnicalFailure(InboundAuthorizationMessageDto message, AuthorizationRequestDto request,
            TechnicalFailure failure) {
        log.error("Falha técnica {} no processamento da solicitação; nada foi gravado (correlação {})",
                failure.location().getCode(), message.getCorrelationId(), failure.getCause());
        errorLogService.record(failure.location(), failure.eventKey());
        replyOutsideUnit(message, request, responseFormatter.toRejection(request));
    }

    // ------------------------------------------------------ classificação de falhas

    /**
     * I004 se o comando que falhou grava o detalhe; I003 se grava o resumo ou se não dá para saber (a gravação do
     * resumo é a primeira da unidade). Vale o comando SQL da exceção do Hibernate; sem ele, o texto das mensagens.
     * O resumo novo é inserido antes do detalhe, mesmo quando a falha aparece ao gravar o detalhe, por isso a
     * tabela do comando, e não o método que falhou, decide o código.
     */
    private static ErrorLocation writeFailureLocation(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof JDBCException jdbc && jdbc.getSQL() != null) {
                ErrorLocation location = locationOfTable(jdbc.getSQL());
                if (location != null) {
                    return location;
                }
            }
        }
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            ErrorLocation location = locationOfTable(cause.getMessage());
            if (location != null) {
                return location;
            }
        }
        return ErrorLocation.I003;
    }

    private static ErrorLocation locationOfTable(String text) {
        if (text == null) {
            return null;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        if (lower.contains(DETAIL_TABLE)) {
            return ErrorLocation.I004;
        }
        if (lower.contains(SUMMARY_TABLE)) {
            return ErrorLocation.I003;
        }
        return null;
    }

    /** Se a falha é violação de chave única (estado SQL 23505, o mesmo no H2 e no PostgreSQL). */
    private static boolean isUniqueViolation(Throwable failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && UNIQUE_VIOLATION_SQL_STATE.equals(sql.getSQLState())) {
                return true;
            }
        }
        return false;
    }

    // ------------------------------------------------------------------- tipos

    /** Referência cruzada, registro do cartão e conta reconhecidos (o registro do cartão segue para a decisão). */
    private record MasterData(CardXrefDto xref, CardDto card, AccountDto account) {
    }

    /** Falha técnica com o código de localização e a chave do evento do registro de erro. */
    private static final class TechnicalFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        private final transient ErrorLocation location;
        private final String eventKey;
        private final boolean concurrentSummaryCreation;

        TechnicalFailure(ErrorLocation location, String eventKey, Throwable cause,
                boolean concurrentSummaryCreation) {
            super(location.getMessage(), cause);
            this.location = location;
            this.eventKey = eventKey;
            this.concurrentSummaryCreation = concurrentSummaryCreation;
        }

        ErrorLocation location() {
            return location;
        }

        String eventKey() {
            return eventKey;
        }

        boolean concurrentSummaryCreation() {
            return concurrentSummaryCreation;
        }
    }

    /** Falha ao entregar a resposta (M004). */
    private static final class ReplyFailure extends RuntimeException {

        private static final long serialVersionUID = 1L;

        ReplyFailure(Throwable cause) {
            super(ErrorLocation.M004.getMessage(), cause);
        }
    }
}
