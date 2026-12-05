// Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
package com.example.demo.repository;

import com.example.demo.entity.PurgeCheckpoint;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

/**
 * Acesso ao Checkpoint do purge (ENT-2, tabela {@code purge_checkpoint}). A tabela guarda no máximo uma linha
 * (plano, D-6 e D-7). Os dois métodos exigem a transação de trabalho do purge ativa.
 */
public interface PurgeCheckpointRepository extends JpaRepository<PurgeCheckpoint, String> {

    /**
     * A conta do último resumo confirmado de cada linha guardada, sem carregar a entidade na sessão.
     *
     * @return vazia sem checkpoint guardado; no máximo um elemento
     */
    @Query("select c.lastAccountId from PurgeCheckpoint c")
    List<Long> findLastAccountIds();

    /**
     * Apaga as linhas guardadas, depois de gravar no banco as alterações pendentes da sessão.
     *
     * @return o número de linhas apagadas
     */
    @Modifying(flushAutomatically = true)
    @Query("delete from PurgeCheckpoint c")
    int deleteAllRows();
}
