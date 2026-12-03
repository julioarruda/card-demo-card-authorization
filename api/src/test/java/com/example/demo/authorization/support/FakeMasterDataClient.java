// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.authorization.support;

import com.example.demo.dto.AccountDto;
import com.example.demo.dto.CardXrefDto;
import com.example.demo.dto.CustomerDto;
import com.example.demo.service.MasterDataClient;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Substituto em memória da porta {@link MasterDataClient} (EXT-4, Account &amp; Card Master Data) para os
 * testes de aceitação da feature 001-autorizar-ou-recusar-cartao-em-tempo-real.
 *
 * <p>Honra o contrato API-1: "não encontrado" é {@link Optional#empty()} e a falha técnica é
 * {@link MasterDataClient.MasterDataAccessException}, simulável por operação
 * ({@code lookup-card-xref}, {@code get-account}, {@code get-customer}). Só guarda dados fictícios.
 */
public class FakeMasterDataClient implements MasterDataClient {

    private record XrefData(long customerId, long accountId) {
    }

    private record AccountData(String accountStatus, BigDecimal currentBalance, BigDecimal creditLimit,
            BigDecimal cashCreditLimit) {
    }

    private final Map<String, XrefData> cardXrefs = new ConcurrentHashMap<>();
    private final Map<Long, AccountData> accounts = new ConcurrentHashMap<>();
    private final Map<Long, Boolean> customers = new ConcurrentHashMap<>();

    private volatile boolean failLookupCardXref;
    private volatile boolean failGetAccount;
    private volatile boolean failGetCustomer;

    private final AtomicInteger lookupCardXrefCalls = new AtomicInteger();
    private final AtomicInteger getAccountCalls = new AtomicInteger();
    private final AtomicInteger getCustomerCalls = new AtomicInteger();

    // ---------------------------------------------------------------- porta

    @Override
    public Optional<CardXrefDto> lookupCardXref(String cardNumber) {
        lookupCardXrefCalls.incrementAndGet();
        if (failLookupCardXref) {
            throw new MasterDataClient.MasterDataAccessException("falha técnica simulada em lookup-card-xref");
        }
        XrefData data = cardNumber == null ? null : cardXrefs.get(cardNumber);
        if (data == null) {
            return Optional.empty();
        }
        CardXrefDto dto = new CardXrefDto();
        dto.setCardNumber(cardNumber);
        dto.setCustomerId(data.customerId());
        dto.setAccountId(data.accountId());
        return Optional.of(dto);
    }

    @Override
    public Optional<AccountDto> getAccount(Long accountId) {
        getAccountCalls.incrementAndGet();
        if (failGetAccount) {
            throw new MasterDataClient.MasterDataAccessException("falha técnica simulada em get-account");
        }
        AccountData data = accountId == null ? null : accounts.get(accountId);
        if (data == null) {
            return Optional.empty();
        }
        AccountDto dto = new AccountDto();
        dto.setAccountId(accountId);
        dto.setAccountStatus(data.accountStatus());
        dto.setCurrentBalance(data.currentBalance());
        dto.setCreditLimit(data.creditLimit());
        dto.setCashCreditLimit(data.cashCreditLimit());
        return Optional.of(dto);
    }

    @Override
    public Optional<CustomerDto> getCustomer(Long customerId) {
        getCustomerCalls.incrementAndGet();
        if (failGetCustomer) {
            throw new MasterDataClient.MasterDataAccessException("falha técnica simulada em get-customer");
        }
        if (customerId == null || !customers.containsKey(customerId)) {
            return Optional.empty();
        }
        CustomerDto dto = new CustomerDto();
        dto.setCustomerId(customerId);
        return Optional.of(dto);
    }

    // ------------------------------------------------------- dados de teste

    /** Cadastra a referência cruzada de um cartão fictício (ID do cliente e ID da conta). */
    public FakeMasterDataClient addCardXref(String cardNumber, long customerId, long accountId) {
        cardXrefs.put(cardNumber, new XrefData(customerId, accountId));
        return this;
    }

    /** Cadastra uma conta; os valores monetários chegam como texto decimal com ponto ("2000.00"). */
    public FakeMasterDataClient addAccount(long accountId, String accountStatus, String currentBalance,
            String creditLimit, String cashCreditLimit) {
        accounts.put(accountId, new AccountData(accountStatus, new BigDecimal(currentBalance),
                new BigDecimal(creditLimit), new BigDecimal(cashCreditLimit)));
        return this;
    }

    /** Cadastra um cliente. */
    public FakeMasterDataClient addCustomer(long customerId) {
        customers.put(customerId, Boolean.TRUE);
        return this;
    }

    // ------------------------------------------------------ falhas técnicas

    /** A partir de agora, {@code lookup-card-xref} falha por motivo técnico (C001). */
    public void failLookupCardXref() {
        failLookupCardXref = true;
    }

    /** A partir de agora, {@code get-account} falha por motivo técnico (C002). */
    public void failGetAccount() {
        failGetAccount = true;
    }

    /** A partir de agora, {@code get-customer} falha por motivo técnico (C003). */
    public void failGetCustomer() {
        failGetCustomer = true;
    }

    /** Desliga as falhas técnicas simuladas, mantendo os dados cadastrados. */
    public void clearFailures() {
        failLookupCardXref = false;
        failGetAccount = false;
        failGetCustomer = false;
    }

    // ------------------------------------------------------------ evidências

    public int lookupCardXrefCalls() {
        return lookupCardXrefCalls.get();
    }

    public int getAccountCalls() {
        return getAccountCalls.get();
    }

    public int getCustomerCalls() {
        return getCustomerCalls.get();
    }

    /** Zera só os contadores de chamadas. */
    public void clearCalls() {
        lookupCardXrefCalls.set(0);
        getAccountCalls.set(0);
        getCustomerCalls.set(0);
    }

    /** Zera todo o estado (dados, falhas e contadores) entre testes. */
    public void reset() {
        cardXrefs.clear();
        accounts.clear();
        customers.clear();
        clearFailures();
        clearCalls();
    }
}
