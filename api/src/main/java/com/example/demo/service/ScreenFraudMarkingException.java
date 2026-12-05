// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
package com.example.demo.service;

import java.sql.SQLException;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/**
 * Falha da unidade de trabalho de PF5 ({@link ScreenFraudMarkingUnit}, plano D-7): a operação que falhou e o detalhe
 * técnico da falha, que o serviço grava no W003 depois do <i>rollback</i>.
 *
 * <ul>
 *   <li>{@link #getOperation()} vai para {@code error_code_1}: {@code lock-selected-authorization},
 *       {@code read-customer}, {@code build-fraud-record}, {@code insert-fraud-record}, {@code update-fraud-record} ou
 *       {@code update-detail-fraud-status}.
 *   <li>{@link #getDetail()} vai para {@code error_code_2}: o SQLState da primeira {@link SQLException} da cadeia, se
 *       houver, e os nomes simples da classe da exceção e da sua causa raiz (ex.:
 *       {@code 40001/CannotAcquireLockException/SQLException}); em {@code build-fraud-record}, o nome da regra da 005
 *       violada.
 * </ul>
 *
 * <p>É {@link RuntimeException}: ao sair do método {@code @Transactional} da unidade, desfaz a transação inteira (BR-9,
 * NFR-1). A mensagem tem só a operação e o detalhe; nunca o número do cartão nem a mensagem da exceção original, que
 * pode trazê-lo (D-8, NFR-3). Pelo mesmo motivo, a exceção original não é guardada como causa.
 */
public class ScreenFraudMarkingException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private static final String SEPARATOR = "/";

    private final String operation;
    private final String detail;

    public ScreenFraudMarkingException(String operation, String detail) {
        super(operation + " " + detail);
        this.operation = operation;
        this.detail = detail;
    }

    /**
     * A falha de uma operação a partir da exceção que a interrompeu, com o detalhe técnico de {@link #detailOf}.
     */
    public static ScreenFraudMarkingException of(String operation, Throwable failure) {
        return new ScreenFraudMarkingException(operation, detailOf(failure));
    }

    /** A operação que falhou ({@code error_code_1}). */
    public String getOperation() {
        return operation;
    }

    /** O detalhe técnico da falha ({@code error_code_2}), sem o número do cartão e sem mensagem de exceção. */
    public String getDetail() {
        return detail;
    }

    /**
     * O SQLState da primeira {@link SQLException} da cadeia, se houver, e os nomes simples da classe da exceção e, se
     * diferente, da sua causa raiz, separados por "/" (ex.: {@code 40001/CannotAcquireLockException/SQLException}).
     * Nunca a mensagem.
     */
    static String detailOf(Throwable failure) {
        if (failure == null) {
            return null;
        }
        Set<Throwable> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        String sqlState = null;
        Throwable root = failure;
        for (Throwable current = failure; current != null && seen.add(current); current = current.getCause()) {
            if (sqlState == null && current instanceof SQLException sql && sql.getSQLState() != null
                    && !sql.getSQLState().isBlank()) {
                sqlState = sql.getSQLState();
            }
            root = current;
        }
        StringBuilder detail = new StringBuilder();
        if (sqlState != null) {
            detail.append(sqlState).append(SEPARATOR);
        }
        detail.append(failure.getClass().getSimpleName());
        if (root != failure) {
            detail.append(SEPARATOR).append(root.getClass().getSimpleName());
        }
        return detail.toString();
    }
}
