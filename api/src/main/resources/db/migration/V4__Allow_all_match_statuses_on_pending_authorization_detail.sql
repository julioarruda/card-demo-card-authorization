-- Feature: 008-lista-paginada-de-autorizacoes-pendentes
-- Troca a restrição ck_pad_match_status de pending_authorization_detail (V1) para aceitar P, D, E e M (D-12), para que
-- a lista exiba as quatro situações de match (BR-1, AC-23). Sintaxe aceita pelo H2 e pelo PostgreSQL.
-- Só a restrição muda: sem coluna nova e sem alteração de dados. A restrição anterior aceitava P e D, então toda linha
-- existente continua válida. A 001 continua gravando apenas P e D.
-- Reversão: DROP CONSTRAINT ck_pad_match_status e ADD CONSTRAINT ck_pad_match_status CHECK (match_status IN ('P', 'D')),
-- possível enquanto nenhuma linha tiver E ou M.

ALTER TABLE pending_authorization_detail DROP CONSTRAINT ck_pad_match_status;

ALTER TABLE pending_authorization_detail
    ADD CONSTRAINT ck_pad_match_status CHECK (match_status IN ('P', 'D', 'E', 'M'));
