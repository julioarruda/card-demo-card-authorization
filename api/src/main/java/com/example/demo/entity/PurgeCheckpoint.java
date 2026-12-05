// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.sql.Types;
import java.time.LocalDateTime;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcTypeCode;

/**
 * Checkpoint do purge (ENT-2, tabela {@code purge_checkpoint}): o identificador ("RMAD" mais 4 dígitos), a conta do
 * último resumo confirmado e a data e hora da gravação. A tabela guarda no máximo uma linha (plano, D-6 e D-7).
 */
@Entity
@Table(name = "purge_checkpoint")
@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurgeCheckpoint {

    /** Identificador do checkpoint, 8 posições: "RMAD" mais 4 dígitos. */
    @Id
    @JdbcTypeCode(Types.CHAR)
    @Column(name = "checkpoint_id", nullable = false, length = 8)
    private String checkpointId;

    /** ID da conta do último resumo confirmado, para a retomada da execução seguinte. */
    @Column(name = "last_account_id", nullable = false)
    private Long lastAccountId;

    /** Data e hora da gravação, do {@code Clock} da aplicação. */
    @Column(name = "written_at", nullable = false)
    private LocalDateTime writtenAt;
}
