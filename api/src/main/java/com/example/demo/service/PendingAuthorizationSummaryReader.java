// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes
package com.example.demo.service;

import com.example.demo.entity.PendingAuthorizationSummary;
import java.util.Optional;

/**
 * Porta de leitura do Resumo de autorizações pendentes (ENT-4) da consulta de conta e resumo (plano, D-5).
 *
 * <p>Só leitura, sem bloqueio e sem gravação (BR-7). "Não encontrado" é {@link Optional#empty()}; qualquer falha
 * técnica sobe como exceção (V004).
 */
public interface PendingAuthorizationSummaryReader {

    /** O Resumo de autorizações pendentes da conta; vazio se a conta não tem resumo. */
    Optional<PendingAuthorizationSummary> findByAccountId(Long accountId);
}
