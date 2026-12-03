// Feature: 001-autorizar-ou-recusar-cartao-em-tempo-real
package com.example.demo.dto;

import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Conta (API-1 {@code Account}). */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class AccountDto {

    private Long accountId;

    private String accountStatus;

    private BigDecimal currentBalance;

    private BigDecimal creditLimit;

    private BigDecimal cashCreditLimit;
}
