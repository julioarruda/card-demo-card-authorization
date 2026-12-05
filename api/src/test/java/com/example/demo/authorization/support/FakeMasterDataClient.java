// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.authorization.support;

import com.example.demo.dto.AccountDto;
import com.example.demo.dto.CardDto;
import com.example.demo.dto.CardXrefDto;
import com.example.demo.dto.CustomerDto;
import com.example.demo.service.MasterDataClient;
import java.math.BigDecimal;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Substituto em memória da porta {@link MasterDataClient} (EXT-4, Account &amp; Card Master Data) para os
 * testes de aceitação da feature 001-autorizar-ou-recusar-cartao-em-tempo-real.
 *
 * <p>Honra o contrato API-1: "não encontrado" é {@link Optional#empty()} e a falha técnica é
 * {@link MasterDataClient.MasterDataAccessException}, simulável por operação
 * ({@code lookup-card-xref}, {@code lookup-card}, {@code get-account}, {@code get-customer}). Só guarda dados
 * fictícios.
 *
 * <p>Feature 003-decisao-de-autorizacao-e-registro-do-resultado (D-8): a operação {@code lookup-card} (registro
 * do cartão, ENT-9) devolve o indicador de cartão ativo. {@link #addCardXref} cadastra também um registro do cartão
 * ativo, para os testes da 001 e da 002 seguirem válidos; {@link #markCardInactive}, {@link #removeCard} e
 * {@link #failLookupCard} montam os cenários novos.
 *
 * <p>Feature 007-consulta-de-conta-e-resumo-de-autorizacoes (plano, D-6 e D-12), só acréscimos: a operação
 * {@code lookup-card-xref-by-account} ({@link #lookupCardXrefByAccount}) procura a referência cruzada pelo ID da conta
 * e, com mais de um cartão na conta, devolve a de menor número de cartão; tem contador e falha simulável
 * ({@link #failLookupCardXrefByAccount}). {@link #addCustomer(long, String, String, String, String)} cadastra o cliente
 * com nome, endereço e telefone; {@link #addCustomer(long)} continua cadastrando só o ID. {@link #operationLog()}
 * guarda, na ordem, as chamadas às operações ({@code operação:argumento}), para os testes verificarem a sequência.
 */
public class FakeMasterDataClient implements MasterDataClient {

    private record XrefData(long customerId, long accountId) {
    }

    private record AccountData(String accountStatus, BigDecimal currentBalance, BigDecimal creditLimit,
            BigDecimal cashCreditLimit) {
    }

    /** Nome, endereço e telefone do cliente (007); ausente para o cliente cadastrado só com o ID. */
    private record CustomerData(String name, String addressLine1, String addressLine2, String phone) {
    }

    private final Map<String, XrefData> cardXrefs = new ConcurrentHashMap<>();
    private final Map<String, Boolean> cards = new ConcurrentHashMap<>();
    private final Map<Long, AccountData> accounts = new ConcurrentHashMap<>();
    private final Map<Long, Boolean> customers = new ConcurrentHashMap<>();
    private final Map<Long, CustomerData> customerDetails = new ConcurrentHashMap<>();

    private volatile boolean failLookupCardXref;
    private volatile boolean failLookupCard;
    private volatile boolean failGetAccount;
    private volatile boolean failGetCustomer;
    private volatile boolean failLookupCardXrefByAccount;

    private final AtomicInteger lookupCardXrefCalls = new AtomicInteger();
    private final AtomicInteger lookupCardCalls = new AtomicInteger();
    private final AtomicInteger getAccountCalls = new AtomicInteger();
    private final AtomicInteger getCustomerCalls = new AtomicInteger();
    private final AtomicInteger lookupCardXrefByAccountCalls = new AtomicInteger();
    private final List<String> operationLog = new CopyOnWriteArrayList<>();

    // ---------------------------------------------------------------- porta

    @Override
    public Optional<CardXrefDto> lookupCardXref(String cardNumber) {
        lookupCardXrefCalls.incrementAndGet();
        operationLog.add("lookup-card-xref:" + cardNumber);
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
    public Optional<CardDto> lookupCard(String cardNumber) {
        lookupCardCalls.incrementAndGet();
        operationLog.add("lookup-card:" + cardNumber);
        if (failLookupCard) {
            throw new MasterDataClient.MasterDataAccessException("falha técnica simulada em lookup-card");
        }
        Boolean active = cardNumber == null ? null : cards.get(cardNumber);
        if (active == null) {
            return Optional.empty();
        }
        return Optional.of(new CardDto(cardNumber, active));
    }

    @Override
    public Optional<AccountDto> getAccount(Long accountId) {
        getAccountCalls.incrementAndGet();
        operationLog.add("get-account:" + accountId);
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
        operationLog.add("get-customer:" + customerId);
        if (failGetCustomer) {
            throw new MasterDataClient.MasterDataAccessException("falha técnica simulada em get-customer");
        }
        if (customerId == null || !customers.containsKey(customerId)) {
            return Optional.empty();
        }
        CustomerDto dto = new CustomerDto();
        dto.setCustomerId(customerId);
        CustomerData details = customerDetails.get(customerId);
        if (details != null) {
            dto.setName(details.name());
            dto.setAddressLine1(details.addressLine1());
            dto.setAddressLine2(details.addressLine2());
            dto.setPhone(details.phone());
        }
        return Optional.of(dto);
    }

    /**
     * {@code lookup-card-xref-by-account} (007): a referência cruzada da conta; com mais de um cartão na conta, a de
     * menor número de cartão. Não encontrada é vazio; a falha simulada é {@link MasterDataAccessException}.
     */
    @Override
    public Optional<CardXrefDto> lookupCardXrefByAccount(Long accountId) {
        lookupCardXrefByAccountCalls.incrementAndGet();
        operationLog.add("lookup-card-xref-by-account:" + accountId);
        if (failLookupCardXrefByAccount) {
            throw new MasterDataClient.MasterDataAccessException(
                    "falha técnica simulada em lookup-card-xref-by-account");
        }
        if (accountId == null) {
            return Optional.empty();
        }
        return cardXrefs.entrySet().stream()
                .filter(entry -> entry.getValue().accountId() == accountId)
                .min(Map.Entry.comparingByKey(Comparator.naturalOrder()))
                .map(entry -> {
                    CardXrefDto dto = new CardXrefDto();
                    dto.setCardNumber(entry.getKey());
                    dto.setCustomerId(entry.getValue().customerId());
                    dto.setAccountId(entry.getValue().accountId());
                    return dto;
                });
    }

    // ------------------------------------------------------- dados de teste

    /**
     * Cadastra a referência cruzada de um cartão fictício (ID do cliente e ID da conta) e, junto, o registro do
     * cartão, ativo (D-8).
     */
    public FakeMasterDataClient addCardXref(String cardNumber, long customerId, long accountId) {
        cardXrefs.put(cardNumber, new XrefData(customerId, accountId));
        cards.put(cardNumber, Boolean.TRUE);
        return this;
    }

    /** Marca como não ativo o registro do cartão (cartão inativo, 4200). */
    public FakeMasterDataClient markCardInactive(String cardNumber) {
        cards.put(cardNumber, Boolean.FALSE);
        return this;
    }

    /** Remove o registro do cartão: {@code lookup-card} passa a não o encontrar (A005, 3100). */
    public FakeMasterDataClient removeCard(String cardNumber) {
        cards.remove(cardNumber);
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

    /** Cadastra um cliente com nome, as duas linhas do endereço e o telefone (007; só dados fictícios). */
    public FakeMasterDataClient addCustomer(long customerId, String name, String addressLine1, String addressLine2,
            String phone) {
        customers.put(customerId, Boolean.TRUE);
        customerDetails.put(customerId, new CustomerData(name, addressLine1, addressLine2, phone));
        return this;
    }

    // ------------------------------------------------------ falhas técnicas

    /** A partir de agora, {@code lookup-card-xref} falha por motivo técnico (C001). */
    public void failLookupCardXref() {
        failLookupCardXref = true;
    }

    /** A partir de agora, {@code lookup-card} falha por motivo técnico (C004). */
    public void failLookupCard() {
        failLookupCard = true;
    }

    /** A partir de agora, {@code get-account} falha por motivo técnico (C002). */
    public void failGetAccount() {
        failGetAccount = true;
    }

    /** A partir de agora, {@code get-customer} falha por motivo técnico (C003). */
    public void failGetCustomer() {
        failGetCustomer = true;
    }

    /** A partir de agora, {@code lookup-card-xref-by-account} falha por motivo técnico (007, V001). */
    public void failLookupCardXrefByAccount() {
        failLookupCardXrefByAccount = true;
    }

    /** Desliga as falhas técnicas simuladas, mantendo os dados cadastrados. */
    public void clearFailures() {
        failLookupCardXref = false;
        failLookupCard = false;
        failGetAccount = false;
        failGetCustomer = false;
        failLookupCardXrefByAccount = false;
    }

    // ------------------------------------------------------------ evidências

    public int lookupCardXrefCalls() {
        return lookupCardXrefCalls.get();
    }

    public int lookupCardCalls() {
        return lookupCardCalls.get();
    }

    public int getAccountCalls() {
        return getAccountCalls.get();
    }

    public int getCustomerCalls() {
        return getCustomerCalls.get();
    }

    public int lookupCardXrefByAccountCalls() {
        return lookupCardXrefByAccountCalls.get();
    }

    /** As chamadas às operações, na ordem em que foram feitas, como {@code operação:argumento} (007). */
    public List<String> operationLog() {
        return List.copyOf(operationLog);
    }

    /** Zera só os contadores de chamadas. */
    public void clearCalls() {
        lookupCardXrefCalls.set(0);
        lookupCardCalls.set(0);
        getAccountCalls.set(0);
        getCustomerCalls.set(0);
        lookupCardXrefByAccountCalls.set(0);
        operationLog.clear();
    }

    /** Zera todo o estado (dados, falhas e contadores) entre testes. */
    public void reset() {
        cardXrefs.clear();
        cards.clear();
        accounts.clear();
        customers.clear();
        customerDetails.clear();
        clearFailures();
        clearCalls();
    }
}
