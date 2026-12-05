// Feature: 011-purge-de-autorizacoes-expiradas
package com.example.demo.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Projeção do Detalhe de autorização pendente (ENT-2, tabela {@code pending_authorization_detail}) usada pelo purge
 * das autorizações expiradas (plano, D-5): só o que o purge precisa para decidir a expiração e ajustar o resumo. Não
 * tem o número do cartão (NFR-3).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurgeDetailDto {

    /** Chave técnica do detalhe ({@code id}), usada na exclusão. */
    private Long id;

    /** Data da autorização ({@code authorization_date}); a idade é contada a partir dela (BR-2). */
    private LocalDate authorizationDate;

    /** Hora da autorização, {@code HHMMSSmmm} ({@code authorization_time}); só ordena a leitura, não conta na idade. */
    private String authorizationTime;

    /** Código de resposta ({@code auth_response_code}): 00 aprovada; qualquer outro, recusada (BR-5). */
    private String authResponseCode;

    /** Valor aprovado ({@code approved_amount}), subtraído do valor aprovado do resumo numa aprovada. */
    private BigDecimal approvedAmount;

    /** Valor da transação ({@code transaction_amount}), subtraído do valor recusado do resumo numa recusada. */
    private BigDecimal transactionAmount;
}
