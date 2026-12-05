// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.service;

import com.example.demo.dto.AccountDto;
import com.example.demo.dto.CardDto;
import com.example.demo.dto.CardXrefDto;
import com.example.demo.dto.CustomerDto;
import java.util.Optional;

/**
 * Porta de EXT-4 (Account &amp; Card Master Data), contrato API-1 do lado consumidor.
 *
 * <p>"Não encontrado" é {@link Optional#empty()}; qualquer outra falha é {@link MasterDataAccessException}
 * (falha técnica: C001, C002, C003).
 */
public interface MasterDataClient {

    /** {@code lookup-card-xref}: referência cruzada do cartão (ID do cliente e ID da conta). */
    Optional<CardXrefDto> lookupCardXref(String cardNumber);

    /**
     * {@code lookup-card-xref-by-account} (007, API-2): referência cruzada procurada pelo ID da conta (índice
     * alternativo da conta); com mais de um cartão na conta, a de menor número de cartão. Não encontrado é vazio;
     * qualquer outra falha é {@link MasterDataAccessException} (V001).
     *
     * <p>Ainda sem implementação: até a tarefa que a implementa, responde sempre como falha técnica.
     */
    default Optional<CardXrefDto> lookupCardXrefByAccount(Long accountId) {
        throw new MasterDataAccessException("lookup-card-xref-by-account não implementada");
    }

    /**
     * {@code lookup-card} (003): registro do cartão (número e indicador de ativo). Não encontrado é vazio;
     * qualquer outra falha, inclusive resposta sem o indicador, é {@link MasterDataAccessException} (C004).
     */
    Optional<CardDto> lookupCard(String cardNumber);

    /** {@code get-account}: conta pelo ID. */
    Optional<AccountDto> getAccount(Long accountId);

    /** {@code get-customer}: cliente pelo ID. */
    Optional<CustomerDto> getCustomer(Long customerId);

    /** Falha técnica no acesso aos dados mestres (diferente de "não encontrado"). */
    class MasterDataAccessException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        public MasterDataAccessException(String message) {
            super(message);
        }

        public MasterDataAccessException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
