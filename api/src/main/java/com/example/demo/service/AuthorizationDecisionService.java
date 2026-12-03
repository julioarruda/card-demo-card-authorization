// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

import org.springframework.stereotype.Service;

import com.example.demo.dto.AccountDto;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.enums.ReasonCode;
import com.example.demo.enums.ResponseCode;

/**
 * Decisão de uma solicitação de autorização (001: BR-2 a BR-7; 003: BR-2 a BR-4, D-5, D-6): calcula o crédito
 * disponível e escolhe o motivo pela ordem de prioridade, ou aprova pelo valor total.
 *
 * <p>É uma decisão pura: não lê nem grava nada e não envia resposta. Quem a usa passa o resumo (se existe), a conta
 * e o indicador de cartão ativo já consultados. O cartão fora da referência cruzada, o registro do cartão ou a conta
 * não encontrados (3100) e as falhas técnicas (9000) são decididos antes, na unidade de trabalho, e prevalecem
 * (003: BR-3, BR-5).
 *
 * <ul>
 *   <li>Crédito disponível: limite de crédito do resumo menos o saldo de crédito do resumo, se o resumo existe;
 *       senão, limite de crédito da conta menos o saldo atual da conta (001: BR-2; 003: BR-2).
 *   <li>Ordem de prioridade (003: BR-3, BR-4, D-5): valor maior que o disponível → 4100; senão, cartão inativo →
 *       4200; senão, conta com status diferente de {@code Y} (inclusive vazio ou nulo) → 4300; senão aprova 00/0000
 *       pelo valor total. Valor igual ao disponível não é fundos insuficientes. Não há aprovação parcial.
 *   <li>Conta ativa é só a de status exatamente {@code Y} (003: D-6, DEC-0124, DEC-0128).
 *   <li>Toda solicitação é tratada como débito: tipo de autorização e código de processamento não entram (001: BR-7,
 *       AC-7).
 *   <li>Fraude não é avaliada: 5100 e 5200 nunca são emitidos e nenhum Registro de fraude entra na decisão (003:
 *       BR-4, AC-14, DEC-0125). Esta ordem substitui o AC-13 e a BR-6 da 001, que deixavam o status da conta fora
 *       da decisão (DEC-0122).
 * </ul>
 *
 * <p>Valores monetários em {@link BigDecimal} com escala 2 (BR-17, D-3); comparações com
 * {@link BigDecimal#compareTo(BigDecimal)}, nunca com {@code equals}.
 */
@Service
public class AuthorizationDecisionService {

    private static final int MONEY_SCALE = 2;

    /** Status de conta ativa; qualquer outro valor, vazio ou nulo é conta encerrada (003: D-6). */
    private static final String ACTIVE_ACCOUNT_STATUS = "Y";

    /**
     * Resultado da decisão.
     *
     * @param responseCode    00 se aprovada, 05 se recusada
     * @param reasonCode      0000 se aprovada; 4100, 4200 ou 4300 se recusada
     * @param approvedAmount  valor total da transação se aprovada, zero se recusada (escala 2)
     * @param creditLimit     limite de crédito usado na decisão (o do resumo ou o da conta), antes de qualquer
     *                        atualização (AC-17)
     * @param creditBalance   saldo de crédito usado na decisão (o do resumo ou o saldo atual da conta), antes de
     *                        qualquer atualização (AC-17)
     * @param availableCredit limite menos saldo, usado na comparação
     */
    public record Decision(
            ResponseCode responseCode,
            ReasonCode reasonCode,
            BigDecimal approvedAmount,
            BigDecimal creditLimit,
            BigDecimal creditBalance,
            BigDecimal availableCredit) {

        public boolean isApproved() {
            return responseCode == ResponseCode.APPROVED;
        }
    }

    /**
     * Decide a solicitação.
     *
     * @param transactionAmount valor da transação, já validado (maior que zero, até 2 casas decimais)
     * @param summary           resumo de autorizações pendentes da conta, ou {@code null} se não existe
     * @param account           conta encontrada: dá o crédito quando não há resumo e, sempre, o status (4300)
     * @param cardActive        indicador de cartão ativo do registro do cartão (4200)
     */
    public Decision decide(BigDecimal transactionAmount, PendingAuthorizationSummary summary, AccountDto account,
            boolean cardActive) {
        Objects.requireNonNull(transactionAmount, "transactionAmount");
        Objects.requireNonNull(account, "account");

        BigDecimal creditLimit;
        BigDecimal creditBalance;
        if (summary != null) {
            creditLimit = summary.getCreditLimit();
            creditBalance = summary.getCreditBalance();
        } else {
            creditLimit = account.getCreditLimit();
            creditBalance = account.getCurrentBalance();
        }
        Objects.requireNonNull(creditLimit, "creditLimit");
        Objects.requireNonNull(creditBalance, "creditBalance");

        BigDecimal limit = money(creditLimit);
        BigDecimal balance = money(creditBalance);
        BigDecimal available = limit.subtract(balance);
        BigDecimal amount = money(transactionAmount);

        // Ordem de prioridade (003: BR-3, BR-4, D-5): o primeiro motivo que se aplica é o único informado.
        // Fundos insuficientes só quando o valor excede o disponível; igual ao disponível não é (001: AC-3).
        if (amount.compareTo(available) > 0) {
            return declined(ReasonCode.INSUFFICIENT_FUNDS, limit, balance, available);
        }
        if (!cardActive) {
            return declined(ReasonCode.CARD_INACTIVE, limit, balance, available);
        }
        // Comparação exata e segura contra nulo: vazio ou nulo é conta encerrada (003: AC-19, D-6).
        if (!ACTIVE_ACCOUNT_STATUS.equals(account.getAccountStatus())) {
            return declined(ReasonCode.ACCOUNT_CLOSED, limit, balance, available);
        }
        return new Decision(ResponseCode.APPROVED, ReasonCode.APPROVED, amount, limit, balance, available);
    }

    private static Decision declined(ReasonCode reason, BigDecimal limit, BigDecimal balance, BigDecimal available) {
        return new Decision(ResponseCode.DECLINED, reason, money(BigDecimal.ZERO), limit, balance, available);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
