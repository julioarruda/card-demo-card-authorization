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
 * Decisão de uma solicitação de autorização (BR-2 a BR-7): calcula o crédito disponível e aprova pelo valor total
 * ou recusa por fundos insuficientes.
 *
 * <p>É uma decisão pura: não lê nem grava nada e não envia resposta. Quem a usa passa o resumo (se existe) e a
 * conta já consultados.
 *
 * <ul>
 *   <li>Crédito disponível: limite de crédito do resumo menos o saldo de crédito do resumo, se o resumo existe;
 *       senão, limite de crédito da conta menos o saldo atual da conta (BR-2, AC-1, AC-2, AC-12).
 *   <li>Só há recusa quando o valor excede o disponível; valor igual ao disponível é aprovado (BR-3, AC-3). Não há
 *       aprovação parcial.
 *   <li>Toda solicitação é tratada como débito: tipo de autorização e código de processamento não entram (BR-7,
 *       AC-7).
 *   <li>O status da conta não entra na decisão e os motivos 4200, 4300, 5100 e 5200 nunca são emitidos (BR-6,
 *       AC-13).
 * </ul>
 *
 * <p>Valores monetários em {@link BigDecimal} com escala 2 (BR-17, D-3); comparações com
 * {@link BigDecimal#compareTo(BigDecimal)}, nunca com {@code equals}.
 */
@Service
public class AuthorizationDecisionService {

    private static final int MONEY_SCALE = 2;

    /**
     * Resultado da decisão.
     *
     * @param responseCode    00 se aprovada, 05 se recusada
     * @param reasonCode      0000 se aprovada, 4100 se recusada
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
     * @param account           conta encontrada; usada só quando não há resumo (o status dela não é lido)
     */
    public Decision decide(BigDecimal transactionAmount, PendingAuthorizationSummary summary, AccountDto account) {
        Objects.requireNonNull(transactionAmount, "transactionAmount");

        BigDecimal creditLimit;
        BigDecimal creditBalance;
        if (summary != null) {
            creditLimit = summary.getCreditLimit();
            creditBalance = summary.getCreditBalance();
        } else {
            Objects.requireNonNull(account, "account (obrigatória quando não há resumo)");
            creditLimit = account.getCreditLimit();
            creditBalance = account.getCurrentBalance();
        }
        Objects.requireNonNull(creditLimit, "creditLimit");
        Objects.requireNonNull(creditBalance, "creditBalance");

        BigDecimal limit = money(creditLimit);
        BigDecimal balance = money(creditBalance);
        BigDecimal available = limit.subtract(balance);
        BigDecimal amount = money(transactionAmount);

        // Só recusa quando o valor excede o disponível; igual ao disponível é aprovado (AC-3).
        if (amount.compareTo(available) > 0) {
            return new Decision(ResponseCode.DECLINED, ReasonCode.INSUFFICIENT_FUNDS, money(BigDecimal.ZERO),
                    limit, balance, available);
        }
        return new Decision(ResponseCode.APPROVED, ReasonCode.APPROVED, amount, limit, balance, available);
    }

    private static BigDecimal money(BigDecimal value) {
        return value.setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
