// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.repository;

import com.example.demo.entity.PurgeCheckpoint;
import org.springframework.data.jpa.repository.JpaRepository;

/** Acesso ao Checkpoint do purge (ENT-2, tabela {@code purge_checkpoint}). */
public interface PurgeCheckpointRepository extends JpaRepository<PurgeCheckpoint, String> {
}
