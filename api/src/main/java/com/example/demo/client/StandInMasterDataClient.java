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
    private final Map<Long, Boolean> customers = new ConcurrentHashMap<>();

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
            if (customerId == null || !customers.containsKey(customerId)) {
                return Optional.empty();
            }
            return Optional.of(new CustomerDto(customerId));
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
        customers.put(900000001L, Boolean.TRUE);
    }
}
