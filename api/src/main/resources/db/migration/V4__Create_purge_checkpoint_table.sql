-- Feature: 010-parametros-e-controle-do-purge-de-autorizacoes
-- Checkpoint do purge (ENT-2). Sintaxe aceita pelo H2 e pelo PostgreSQL.
-- Tabela nova, sem dados anteriores: nenhuma tabela existente muda. Reversão: DROP TABLE purge_checkpoint.
--
-- Guarda no máximo uma linha: o último checkpoint da execução corrente, ou o da execução interrompida enquanto a
-- seguinte não grava o seu (BR-8, BR-14, NFR-1). checkpoint_id = "RMAD" mais 4 dígitos. Sem chave estrangeira para o
-- resumo: a conta pode deixar de ter resumo depois de expurgada pela regra de outra funcionalidade.

CREATE TABLE purge_checkpoint (
    checkpoint_id   CHAR(8)   NOT NULL,
    last_account_id BIGINT    NOT NULL,
    written_at      TIMESTAMP NOT NULL,
    CONSTRAINT pk_purge_checkpoint PRIMARY KEY (checkpoint_id)
);
