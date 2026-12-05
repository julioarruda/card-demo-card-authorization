// Feature: 012-totalizacao-de-pagamentos-por-chave
package com.example.demo.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Projeção do Registro de pagamento (ENT-2, tabela {@code payment_record}) lida pela totalização de pagamentos por
 * chave (plano, D-4). O construtor de todos os campos é o usado pela consulta JPQL {@code select new}.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PaymentRecordDto {

    /** Chave técnica do registro ({@code id}); a leitura segue o {@code id} crescente (BR-1). */
    private Long id;

    /** Chave de pagamento de 14 caracteres ({@code payment_key}); dado pessoal (NFR-3). */
    private String paymentKey;

    /** Valor do registro, sem sinal ({@code transaction_amount}). */
    private BigDecimal transactionAmount;

    /** Tipo do registro ({@code transaction_type}): exatamente "C" é crédito; qualquer outro, débito (BR-2). */
    private String transactionType;
}
