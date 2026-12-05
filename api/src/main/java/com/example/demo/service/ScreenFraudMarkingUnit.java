// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.service;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.util.Optional;
import java.util.function.Supplier;

import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.example.demo.dto.NormalizedFraudEventDto;
import com.example.demo.entity.AuthorizationFraud;
import com.example.demo.entity.PendingAuthorizationDetail;
import com.example.demo.entity.PendingAuthorizationSummary;
import com.example.demo.repository.PendingAuthorizationDetailRepository;
import com.example.demo.repository.PendingAuthorizationSummaryRepository;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import lombok.RequiredArgsConstructor;

/**
 * A unidade de trabalho de PF5 no detalhe da autorização (plano D-7): alterna a marcação de fraude da autorização
 * selecionada numa única transação, em que o Registro de fraude (ENT-3) e o Detalhe (ENT-1) mudam juntos ou nenhum
 * muda (BR-8, BR-9, NFR-1).
 *
 * <ol>
 *   <li>Bloqueia o Detalhe ({@code findSelectedForUpdate}); não encontrado é um resultado ({@link Optional#empty()}),
 *       sem gravar nada e sem falha.</li>
 *   <li>Decide a ação pelo {@code auth_fraud} gravado, e não pelo que a tela exibe (BR-7): nulo ou em branco →
 *       reportar (F no Detalhe, Y no Registro); F ou R → remover (R no Detalhe, N no Registro).</li>
 *   <li>Lê o {@code customer_id} do Resumo da conta (ENT-2).</li>
 *   <li>Monta o pedido da 005 a partir do Detalhe e o passa pelo mesmo {@link FraudMarkingRequestValidator}; o
 *       registro é montado por {@link AuthorizationFraudService#toRecord}, com a data de relato do {@link Clock}.</li>
 *   <li>{@code fraudRecordExists} (com bloqueio): sem registro, insere o registro inteiro; com registro, atualiza só o
 *       indicador e a data (DEC-0006).</li>
 *   <li>Grava o status (F ou R) e a data de relato no Detalhe, exatamente uma linha.</li>
 * </ol>
 *
 * <p>Qualquer falha nos passos 1 a 6 (exceto o "não encontrado") sai como {@link ScreenFraudMarkingException}, com a
 * operação e o detalhe técnico, e desfaz a transação inteira. Não há nova tentativa. O detalhe da falha nunca traz o
 * número do cartão nem a mensagem das exceções (D-8, NFR-3); a unidade não grava log nem Registro de erro: quem chama
 * grava o W003 depois do <i>rollback</i>.
 */
@Service
@RequiredArgsConstructor
public class ScreenFraudMarkingUnit {

    /** Operações registradas em {@code error_code_1} (plano, "Data model"). */
    static final String OP_LOCK = "lock-selected-authorization";
    static final String OP_CUSTOMER = "read-customer";
    static final String OP_BUILD = "build-fraud-record";
    static final String OP_INSERT = "insert-fraud-record";
    static final String OP_UPDATE = "update-fraud-record";
    static final String OP_DETAIL = "update-detail-fraud-status";

    /** Detalhe da falha de {@link #OP_CUSTOMER} quando a conta não tem Resumo (dado inconsistente). */
    static final String SUMMARY_NOT_FOUND = "PendingAuthorizationSummaryNotFound";

    /** Status de fraude do Detalhe (BR-7) e ação do pedido da 005. */
    private static final String REPORT = "F";
    private static final String REMOVE = "R";

    private final PendingAuthorizationDetailRepository detailRepository;
    private final PendingAuthorizationSummaryRepository summaryRepository;
    private final FraudMarkingRequestValidator validator;
    private final ScreenFraudMarkingWriter writer;
    private final Clock clock;

    /**
     * Alterna a marcação de fraude da autorização selecionada.
     *
     * @param accountId         o ID da conta da seleção
     * @param authorizationDate a data da autorização ({@code authorization_date})
     * @param authorizationTime a hora da autorização, {@code HHMMSSmmm} ({@code authorization_time})
     * @return o Detalhe como ficou gravado, com o novo status e a data de relato (uma cópia fora do contexto de
     *         persistência); vazio se a autorização não existe para a conta
     * @throws ScreenFraudMarkingException em qualquer falha, depois da qual nada foi alterado
     */
    @Transactional
    public Optional<PendingAuthorizationDetail> toggle(Long accountId, LocalDate authorizationDate,
            String authorizationTime) {
        // (1) Bloqueia o Detalhe; não encontrado é resultado, não falha
        Optional<PendingAuthorizationDetail> locked = step(OP_LOCK,
                () -> detailRepository.findSelectedForUpdate(accountId, authorizationDate, authorizationTime));
        if (locked.isEmpty()) {
            return Optional.empty();
        }
        PendingAuthorizationDetail detail = locked.get();

        // (2) A ação sai do status gravado (BR-7)
        String action = isBlank(detail.getAuthFraud()) ? REPORT : REMOVE;

        // (3) O cliente do Resumo da conta (ENT-2)
        Long customerId = step(OP_CUSTOMER, () -> summaryRepository.findById(detail.getAccountId()))
                .map(PendingAuthorizationSummary::getCustomerId)
                .orElseThrow(() -> new ScreenFraudMarkingException(OP_CUSTOMER, SUMMARY_NOT_FOUND));

        // (4) O pedido da 005, pelas mesmas regras, e o registro com a data do sistema
        LocalDate today = LocalDate.now(clock);
        AuthorizationFraud record = buildRecord(detail, action, customerId, today);

        // (5) Cria ou atualiza o Registro de fraude; a existência é lida com bloqueio. Uma falha nessa leitura conta
        // como da criação, como na 005, em que a inserção era tentada primeiro.
        boolean exists = step(OP_INSERT,
                () -> writer.fraudRecordExists(record.getCardNumber(), record.getAuthTimestamp()));
        if (exists) {
            step(OP_UPDATE, () -> {
                writer.updateFraudIndicator(record.getCardNumber(), record.getAuthTimestamp(), record.getAuthFraud(),
                        today);
                return null;
            });
        } else {
            step(OP_INSERT, () -> {
                writer.insertFraudRecord(record);
                return null;
            });
        }

        // (6) O status e a data no Detalhe
        step(OP_DETAIL, () -> {
            writer.updateDetailFraudStatus(detail.getId(), action, today);
            return null;
        });

        return Optional.of(updatedCopy(detail, action, today));
    }

    /**
     * BR-8: o pedido da 005 a partir do Detalhe, validado e normalizado pelo {@link FraudMarkingRequestValidator}
     * (AUTHTS com o século corrente, cortes de tamanho, {@code match_status} P/D → N), e o registro inteiro por
     * {@link AuthorizationFraudService#toRecord}. Uma recusa do validador é a falha {@link #OP_BUILD}, com o nome da
     * regra violada.
     */
    private AuthorizationFraud buildRecord(PendingAuthorizationDetail detail, String action, Long customerId,
            LocalDate fraudReportDate) {
        FraudMarkingRequestValidator.Result result = step(OP_BUILD,
                () -> validator.validate(fraudMarkingRequest(detail, action, customerId)));
        if (!result.isValid()) {
            throw new ScreenFraudMarkingException(OP_BUILD, result.rejection().name());
        }
        NormalizedFraudEventDto normalized = result.normalized();
        return step(OP_BUILD, () -> AuthorizationFraudService.toRecord(normalized, fraudReportDate));
    }

    /** O corpo {@code FraudMarkingRequest} da 005 com os dados do Detalhe, a ação, a conta e o cliente. */
    private static String fraudMarkingRequest(PendingAuthorizationDetail detail, String action, Long customerId) {
        ObjectNode request = JsonNodeFactory.instance.objectNode();
        request.put("action", action);
        request.put("card_number", detail.getCardNumber());
        request.put("auth_orig_date", detail.getOriginalAuthDate());
        request.put("auth_orig_time", detail.getOriginalAuthTime());
        request.put("account_id", detail.getAccountId());
        request.put("customer_id", customerId);
        request.put("transaction_id", detail.getTransactionId());
        putAmount(request, "transaction_amount", detail.getTransactionAmount());
        putAmount(request, "approved_amount", detail.getApprovedAmount());
        request.put("pos_entry_mode", detail.getPosEntryMode());
        request.put("auth_type", detail.getAuthType());
        request.put("card_expiry_date", detail.getCardExpiryDate());
        request.put("message_type", detail.getMessageType());
        request.put("message_source", detail.getMessageSource());
        request.put("processing_code", detail.getProcessingCode());
        request.put("merchant_category_code", detail.getMerchantCategoryCode());
        request.put("acquirer_country_code", detail.getAcquirerCountryCode());
        request.put("merchant_id", detail.getMerchantId());
        request.put("merchant_name", detail.getMerchantName());
        request.put("merchant_city", detail.getMerchantCity());
        request.put("merchant_state", detail.getMerchantState());
        request.put("merchant_zip", detail.getMerchantZip());
        request.put("auth_response_code", detail.getAuthResponseCode());
        request.put("match_status", detail.getMatchStatus());
        return request.toString();
    }

    /** O valor como texto decimal exato (sem notação científica), que o validador lê sem ponto flutuante. */
    private static void putAmount(ObjectNode request, String field, BigDecimal amount) {
        if (amount == null) {
            request.putNull(field);
        } else {
            request.put(field, amount.toPlainString());
        }
    }

    /**
     * O Detalhe com o novo status e a data de relato, numa cópia: alterar a entidade gerenciada faria o Hibernate
     * regravar todas as colunas no <i>commit</i>, e a gravação do Detalhe é só de {@code auth_fraud} e
     * {@code fraud_report_date}.
     */
    private static PendingAuthorizationDetail updatedCopy(PendingAuthorizationDetail detail, String authFraud,
            LocalDate fraudReportDate) {
        PendingAuthorizationDetail copy = new PendingAuthorizationDetail();
        BeanUtils.copyProperties(detail, copy);
        copy.setAuthFraud(authFraud);
        copy.setFraudReportDate(fraudReportDate);
        return copy;
    }

    /** Nulo, vazio ou só de espaços (o {@code char(1)} em branco do legado). */
    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /**
     * Executa um passo; qualquer exceção vira a {@link ScreenFraudMarkingException} da operação, com o detalhe técnico
     * e sem a mensagem original. A {@link ScreenFraudMarkingException} já montada passa como está.
     */
    private static <T> T step(String operation, Supplier<T> action) {
        try {
            return action.get();
        } catch (ScreenFraudMarkingException e) {
            throw e;
        } catch (RuntimeException e) {
            throw ScreenFraudMarkingException.of(operation, e);
        }
    }
}
