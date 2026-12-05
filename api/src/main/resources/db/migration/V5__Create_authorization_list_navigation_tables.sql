-- Feature: 008-lista-paginada-de-autorizacoes-pendentes
-- Estado de navegação da lista de autorizações pendentes (ENT-3, D-3). Sintaxe aceita pelo H2 e pelo PostgreSQL.
-- Tabelas novas, sem dados anteriores: nenhuma tabela existente muda.
-- Reversão: DROP TABLE authorization_list_navigation_page; DROP TABLE authorization_list_navigation.
--
-- Uma linha por usuário (user_id é o sujeito do token). As chaves das autorizações são texto de 17 dígitos
-- (AAAAMMDD + HHMMSSmmm), a chave do Detalhe na conta. Sem chave estrangeira para pending_authorization_summary
-- nem para pending_authorization_detail: o estado é temporário e não pode impedir a limpeza do Resumo (D-3).

CREATE TABLE authorization_list_navigation (
    user_id             VARCHAR(255) NOT NULL,
    account_id          BIGINT       NOT NULL,
    page_number         INTEGER      NOT NULL,
    has_next_page       BOOLEAN      NOT NULL,
    next_page_start_key CHAR(17),
    row_key_1           CHAR(17),
    row_key_2           CHAR(17),
    row_key_3           CHAR(17),
    row_key_4           CHAR(17),
    row_key_5           CHAR(17),
    CONSTRAINT pk_authorization_list_navigation PRIMARY KEY (user_id),
    CONSTRAINT ck_aln_page_number CHECK (page_number >= 1)
);

-- Chave da primeira autorização de cada página já exibida, sem limite de páginas (DEC-0055).
CREATE TABLE authorization_list_navigation_page (
    user_id     VARCHAR(255) NOT NULL,
    page_number INTEGER      NOT NULL,
    first_key   CHAR(17)     NOT NULL,
    CONSTRAINT pk_authorization_list_navigation_page PRIMARY KEY (user_id, page_number),
    CONSTRAINT fk_alnp_navigation FOREIGN KEY (user_id) REFERENCES authorization_list_navigation (user_id),
    CONSTRAINT ck_alnp_page_number CHECK (page_number >= 1)
);
