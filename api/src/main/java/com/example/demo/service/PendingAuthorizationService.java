// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Objects;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.enums.MatchStatus;
import com.example.demo.repository.PendingAuthorizationDetailRepository;
import com.example.demo.repository.PendingAuthorizationSummaryRepository;

import lombok.RequiredArgsConstructor;

/**
 * Registra a autorização decidida: bloqueia e atualiza (ou cria) o resumo da conta e grava o detalhe sob ele
 * (BR-9 a BR-12).
 *
 * <p>Grava dentro da transação de quem chama (D-4): exige transação ativa ({@code MANDATORY}), não abre outra e não
 * confirma nada; a unidade de trabalho da solicitação é quem faz o {@code flush}, o envio e o commit. As falhas de
 * leitura (inclusive a de espera do bloqueio) e de gravação se propagam sem tradução, para a unidade de trabalho
 * distinguir I002, I003 e I004. Não há limite de quantidade de detalhes por conta (BR-18, AC-33): o serviço nunca
 * conta nem lê os detalhes existentes.
 */
@Service
@RequiredArgsConstructor
public class PendingAuthorizationService {

    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter.ofPattern("HHmmssSSS");
    private static final int MONEY_SCALE = 2;

    private final PendingAuthorizationSummaryRepository summaryRepository;
    private final PendingAuthorizationDetailRepository detailRepository;

    /**
     * Dados da conta lidos de EXT-4 (API-1), para limites do resumo e para o resumo ainda não existente.
     *
     * @param accountId       ID da conta
     * @param customerId      ID do cliente da referência cruzada
     * @param creditLimit     limite de crédito da conta
     * @param cashCreditLimit limite de crédito de saque da conta
     * @param currentBalance  saldo atual da conta
     */
    public record AccountData(Long accountId, Long customerId, BigDecimal creditLimit, BigDecimal cashCreditLimit,
            BigDecimal currentBalance) {
    }

    /**
     * Campos da solicitação copiados para o detalhe, como chegaram (D-6, D-8): sem {@code trim} e sem conversão.
     */
    public record RequestData(String authDate, String authTime, String cardNumber, String authType,
            String cardExpiryDate, String messageType, String messageSource, String processingCode,
            String merchantCategoryCode, String acquirerCountryCode, String posEntryMode, String merchantId,
            String merchantName, String merchantCity, String merchantState, String merchantZip,
            String transactionId) {
    }

    /**
     * A decisão tomada.
     *
     * @param approved          verdadeiro se aprovada
     * @param transactionAmount valor da solicitação
     * @param approvedAmount    valor aprovado (zero na recusa)
     * @param responseCode      código de resposta (00 ou 05)
     * @param reasonCode        código do motivo (4 posições)
     */
    public record DecisionData(boolean approved, BigDecimal transactionAmount, BigDecimal approvedAmount,
            String responseCode, String reasonCode) {
    }

    /**
     * Lê o resumo da conta com bloqueio, atualiza ou cria o resumo e grava o detalhe. O detalhe fica com o limite e o
     * saldo de crédito usados na decisão, antes da atualização do resumo (AC-17): os do resumo, se existia; o limite
     * e o saldo atual da conta, se não existia. Devolve o detalhe gravado (sem {@code flush}).
     */
    @Transactional(propagation = Propagation.MANDATORY)
    public PendingAuthorizationDetail register(AccountData account, RequestData request, DecisionData decision) {
        Objects.requireNonNull(account, "account");
        Objects.requireNonNull(request, "request");
        Objects.requireNonNull(decision, "decision");

        PendingAuthorizationSummary summary = summaryRepository.findByAccountIdForUpdate(account.accountId())
                .orElse(null);

        BigDecimal creditLimitUsed;
        BigDecimal creditBalanceUsed;
        if (summary == null) {
            creditLimitUsed = money(account.creditLimit());
            creditBalanceUsed = money(account.currentBalance());
            summary = newSummary(account);
        } else {
            creditLimitUsed = money(summary.getCreditLimit());
            creditBalanceUsed = money(summary.getCreditBalance());
        }

        applyDecision(summary, account, decision);
        summaryRepository.save(summary);

        LocalDateTime now = LocalDateTime.now();
        PendingAuthorizationDetail detail = buildDetail(account, request, decision, now, creditLimitUsed,
                creditBalanceUsed);
        return detailRepository.save(detail);
    }

    private PendingAuthorizationSummary newSummary(AccountData account) {
        PendingAuthorizationSummary summary = new PendingAuthorizationSummary();
        summary.setAccountId(account.accountId());
        summary.setCustomerId(account.customerId());
        summary.setCreditBalance(money(BigDecimal.ZERO));
        summary.setApprovedAuthCount(0);
        summary.setApprovedAuthAmount(money(BigDecimal.ZERO));
        summary.setDeclinedAuthCount(0);
        summary.setDeclinedAuthAmount(money(BigDecimal.ZERO));
        return summary;
    }

    private void applyDecision(PendingAuthorizationSummary summary, AccountData account, DecisionData decision) {
        // Limites sempre os da conta (AC-31); saldo de saque sempre zero (BR-10).
        summary.setCreditLimit(money(account.creditLimit()));
        summary.setCashLimit(money(account.cashCreditLimit()));
        summary.setCashBalance(money(BigDecimal.ZERO));

        if (decision.approved()) {
            BigDecimal approved = money(decision.approvedAmount());
            summary.setApprovedAuthCount(summary.getApprovedAuthCount() + 1);
            summary.setApprovedAuthAmount(money(summary.getApprovedAuthAmount()).add(approved));
            summary.setCreditBalance(money(summary.getCreditBalance()).add(approved));
        } else {
            summary.setDeclinedAuthCount(summary.getDeclinedAuthCount() + 1);
            summary.setDeclinedAuthAmount(
                    money(summary.getDeclinedAuthAmount()).add(money(decision.transactionAmount())));
        }
    }

    private PendingAuthorizationDetail buildDetail(AccountData account, RequestData request, DecisionData decision,
            LocalDateTime now, BigDecimal creditLimitUsed, BigDecimal creditBalanceUsed) {
        PendingAuthorizationDetail detail = new PendingAuthorizationDetail();
        detail.setAccountId(account.accountId());
        detail.setAuthorizationDate(now.toLocalDate());
        detail.setAuthorizationTime(now.format(TIME_FORMAT));
        detail.setOriginalAuthDate(request.authDate());
        detail.setOriginalAuthTime(request.authTime());
        detail.setCardNumber(request.cardNumber());
        detail.setTransactionId(request.transactionId());
        detail.setTransactionAmount(money(decision.transactionAmount()));
        detail.setAuthResponseCode(decision.responseCode());
        detail.setAuthResponseReason(decision.reasonCode());
        detail.setApprovedAmount(money(decision.approvedAmount()));
        detail.setMatchStatus((decision.approved() ? MatchStatus.APPROVED : MatchStatus.DECLINED).getCode());
        detail.setCreditLimit(creditLimitUsed);
        detail.setCreditBalance(creditBalanceUsed);
        detail.setAuthType(request.authType());
        detail.setCardExpiryDate(request.cardExpiryDate());
        detail.setMessageType(request.messageType());
        detail.setMessageSource(request.messageSource());
        detail.setProcessingCode(request.processingCode());
        detail.setMerchantCategoryCode(request.merchantCategoryCode());
        detail.setAcquirerCountryCode(request.acquirerCountryCode());
        detail.setPosEntryMode(request.posEntryMode());
        detail.setMerchantId(request.merchantId());
        detail.setMerchantName(request.merchantName());
        detail.setMerchantCity(request.merchantCity());
        detail.setMerchantState(request.merchantState());
        detail.setMerchantZip(request.merchantZip());
        return detail;
    }

    /** Valor monetário com escala 2; arredondamento só aqui, na gravação (D-3). Nulo vira zero. */
    private static BigDecimal money(BigDecimal value) {
        return (value == null ? BigDecimal.ZERO : value).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
