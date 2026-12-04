-- Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude
-- Registro de fraude (ENT-1). Sintaxe aceita pelo H2 e pelo PostgreSQL.
-- Tabela nova, sem dados anteriores: nenhuma tabela existente muda. Reversão: DROP TABLE authorization_fraud.
--
-- A chave primária composta (card_number, auth_timestamp) é o equivalente rastreável do índice único XAUTHFRD do
-- legado (DEC-0050) e garante no próprio banco um único registro por cartão e timestamp (BR-1, D-10); a inserção
-- de uma chave existente falha com SQLState 23505, que dispara a atualização de BR-13.
-- auth_timestamp guarda o valor UTC com 6 dígitos de fração, sem fuso (BR-3).
-- Valores monetários em NUMERIC(12,2), tamanho do legado S9(10)V99 (D-3); nada em ponto flutuante.
-- Campos registrados como recebidos (BR-6) em VARCHAR(500), o mesmo limite de pending_authorization_detail.

CREATE TABLE authorization_fraud (
    card_number            CHAR(16)       NOT NULL,
    auth_timestamp         TIMESTAMP(6)   NOT NULL,
    auth_type              CHAR(4)        NOT NULL,
    card_expiry_date       CHAR(4),
    message_type           VARCHAR(500),
    message_source         VARCHAR(500),
    processing_code        VARCHAR(500),
    merchant_category_code VARCHAR(500),
    acquirer_country_code  CHAR(3),
    pos_entry_mode         SMALLINT,
    merchant_id            CHAR(15)       NOT NULL,
    merchant_name          VARCHAR(22),
    merchant_city          VARCHAR(500),
    merchant_state         VARCHAR(500),
    merchant_zip           CHAR(9)        NOT NULL,
    transaction_id         CHAR(15)       NOT NULL,
    transaction_amount     NUMERIC(12, 2) NOT NULL,
    approved_amount        NUMERIC(12, 2) NOT NULL,
    auth_response_code     VARCHAR(500),
    match_status           CHAR(1)        NOT NULL,
    auth_fraud             CHAR(1)        NOT NULL,
    fraud_report_date      DATE           NOT NULL,
    account_id             BIGINT         NOT NULL,
    customer_id            BIGINT         NOT NULL,
    CONSTRAINT pk_authorization_fraud_xauthfrd PRIMARY KEY (card_number, auth_timestamp),
    CONSTRAINT ck_af_match_status CHECK (match_status IN ('Y', 'N')),
    CONSTRAINT ck_af_auth_fraud CHECK (auth_fraud IN ('Y', 'N')),
    CONSTRAINT ck_af_pos_entry_mode CHECK (pos_entry_mode BETWEEN -32768 AND 32767),
    CONSTRAINT ck_af_amounts CHECK (transaction_amount >= 0 AND approved_amount >= 0),
    CONSTRAINT ck_af_account_id CHECK (account_id BETWEEN 0 AND 99999999999),
    CONSTRAINT ck_af_customer_id CHECK (customer_id BETWEEN 0 AND 999999999)
);
