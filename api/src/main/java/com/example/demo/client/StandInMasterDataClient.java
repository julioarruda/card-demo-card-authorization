// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.client;

import com.example.demo.dto.AccountDto;
import com.example.demo.dto.CardDto;
import com.example.demo.dto.CardXrefDto;
import com.example.demo.dto.CustomerDto;
import com.example.demo.service.MasterDataClient;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Substituto em memória de EXT-4 (Account &amp; Card Master Data) atrás da porta {@link MasterDataClient}.
 *
 * <p>Honra o contrato API-1 do lado consumidor, sem rede: "não encontrado" (404 {@code card_xref_not_found},
 * {@code card_not_found}, {@code account_not_found}, {@code customer_not_found}) é {@link Optional#empty()}; qualquer falha técnica
 * é {@link MasterDataClient.MasterDataAccessException}. Existe enquanto o adaptador real de EXT-4 não existe
 * (plano, D-11) e não cria tabelas locais de conta, cartão ou cliente (NFR-2).
 *
 * <p>Os dados são só fictícios (cartões com prefixo 999). O número do cartão nunca vai para o registro de log
 * (NFR-3). Nos testes de aceitação a porta é trocada por um substituto {@code @Primary}, então este bean
 * nunca concorre com ele.
 */
@Component
public class StandInMasterDataClient implements MasterDataClient {

    private static final Logger LOG = LoggerFactory.getLogger(StandInMasterDataClient.class);

    /** Formato do número do cartão em {@code CardXrefLookup} (API-1). */
    private static final Pattern CARD_NUMBER = Pattern.compile("^[0-9]{16}$");

    private record XrefData(long customerId, long accountId) {
    }

    private record AccountData(String accountStatus, BigDecimal currentBalance, BigDecimal creditLimit,
            BigDecimal cashCreditLimit) {
    }

    private final Map<String, XrefData> cardXrefs = new ConcurrentHashMap<>();
    /** Registro do cartão (ENT-9): número do cartão para o indicador de ativo. */
    private final Map<String, Boolean> cards = new ConcurrentHashMap<>();
    private final Map<Long, AccountData> accounts = new ConcurrentHashMap<>();
    /** Cliente (ENT-3): nome, endereço e telefone fictícios, devolvidos por {@code get-customer} (007). */
    private final Map<Long, CustomerData> customers = new ConcurrentHashMap<>();

    private record CustomerData(String name, String addressLine1, String addressLine2, String phone) {
    }

    public StandInMasterDataClient() {
        seedFictitiousData();
    }

    @Override
    public Optional<CardXrefDto> lookupCardXref(String cardNumber) {
        try {
            if (cardNumber == null || !CARD_NUMBER.matcher(cardNumber).matches()) {
                return Optional.empty();
            }
            XrefData data = cardXrefs.get(cardNumber);
            if (data == null) {
                return Optional.empty();
            }
            return Optional.of(new CardXrefDto(cardNumber, data.customerId(), data.accountId()));
        } catch (RuntimeException e) {
            // Sem o número do cartão na mensagem nem no log.
            LOG.warn("Falha técnica em lookup-card-xref: {}", e.getClass().getSimpleName());
            throw new MasterDataAccessException("falha técnica em lookup-card-xref", e);
        }
    }

    /**
     * {@code lookup-card-xref-by-account} (007, API-2): referência cruzada procurada pelo ID da conta. Com mais de
     * um cartão na conta, devolve o de menor número, de forma determinística (plano, D-6). Os números têm 16
     * dígitos, então a ordem do texto é a ordem numérica.
     */
    @Override
    public Optional<CardXrefDto> lookupCardXrefByAccount(Long accountId) {
        try {
            if (accountId == null) {
                return Optional.empty();
            }
            return cardXrefs.entrySet().stream()
                    .filter(entry -> entry.getValue().accountId() == accountId)
                    .min(Map.Entry.comparingByKey())
                    .map(entry -> new CardXrefDto(entry.getKey(), entry.getValue().customerId(),
                            entry.getValue().accountId()));
        } catch (RuntimeException e) {
            // Sem o número do cartão na mensagem nem no log.
            LOG.warn("Falha técnica em lookup-card-xref-by-account: {}", e.getClass().getSimpleName());
            throw new MasterDataAccessException("falha técnica em lookup-card-xref-by-account", e);
        }
    }

    @Override
    public Optional<CardDto> lookupCard(String cardNumber) {
        try {
            if (cardNumber == null || !CARD_NUMBER.matcher(cardNumber).matches()) {
                return Optional.empty();
            }
            Boolean active = cards.get(cardNumber);
            if (active == null) {
                return Optional.empty();
            }
            return Optional.of(new CardDto(cardNumber, active));
        } catch (RuntimeException e) {
            LOG.warn("Falha técnica em lookup-card: {}", e.getClass().getSimpleName());
            throw new MasterDataAccessException("falha técnica em lookup-card", e);
        }
    }

    @Override
    public Optional<AccountDto> getAccount(Long accountId) {
        try {
            if (accountId == null) {
                return Optional.empty();
            }
            AccountData data = accounts.get(accountId);
            if (data == null) {
                return Optional.empty();
            }
            return Optional.of(new AccountDto(accountId, data.accountStatus(), data.currentBalance(),
                    data.creditLimit(), data.cashCreditLimit()));
        } catch (RuntimeException e) {
            LOG.warn("Falha técnica em get-account: {}", e.getClass().getSimpleName());
            throw new MasterDataAccessException("falha técnica em get-account", e);
        }
    }

    @Override
    public Optional<CustomerDto> getCustomer(Long customerId) {
        try {
            if (customerId == null) {
                return Optional.empty();
            }
            CustomerData data = customers.get(customerId);
            if (data == null) {
                return Optional.empty();
            }
            // Nome, endereço e telefone são dados pessoais: nunca vão ao log (NFR-3).
            return Optional.of(new CustomerDto(customerId, data.name(), data.addressLine1(), data.addressLine2(),
                    data.phone()));
        } catch (RuntimeException e) {
            LOG.warn("Falha técnica em get-customer: {}", e.getClass().getSimpleName());
            throw new MasterDataAccessException("falha técnica em get-customer", e);
        }
    }

    /** Dados fictícios de partida do substituto; nenhum corresponde a pessoa ou cartão reais. */
    private void seedFictitiousData() {
        cardXrefs.put("9990000000000001", new XrefData(900000001L, 80000000001L));
        cards.put("9990000000000001", Boolean.TRUE);
        accounts.put(80000000001L, new AccountData("Y", new BigDecimal("500.00"), new BigDecimal("2000.00"),
                new BigDecimal("500.00")));
        customers.put(900000001L, new CustomerData("CLIENTE FICTICIO UM", "RUA DOS TESTES 1", "BAIRRO FICTICIO SP",
                "(11) 90000-0001"));

        // Conta-base da consulta de conta e resumo (007): conta 12345678901, cliente 123456789, limites 5.000,00 e
        // 1.000,00. Com dois cartões, a referência cruzada por conta devolve o de menor número (9999000000007001).
        // O Resumo de autorizações pendentes não é daqui: vem da tabela local; contas sem Resumo não têm linha.
        cardXrefs.put("9999000000007001", new XrefData(123456789L, 12345678901L));
        cardXrefs.put("9999000000007002", new XrefData(123456789L, 12345678901L));
        cards.put("9999000000007001", Boolean.TRUE);
        cards.put("9999000000007002", Boolean.TRUE);
        accounts.put(12345678901L, new AccountData("Y", new BigDecimal("1800.00"), new BigDecimal("5000.00"),
                new BigDecimal("1000.00")));
        customers.put(123456789L, new CustomerData("MARIA EXEMPLO", "RUA DAS FLORES 100", "CENTRO SAO PAULO SP",
                "(11) 90000-0000"));
    }
}
