-- Feature: 006-estrutura-e-indice-dos-registros-de-fraude
-- Estrutura final do Registro de fraude (ENT-1) e do seu índice único XAUTHFRD. Sintaxe aceita pelo H2 e pelo
-- PostgreSQL. Nenhum dado é migrado nem apagado (NFR-1): os registros existentes ficam com os dois campos novos
-- vazios (NULL) e mantêm todos os outros valores.
--
-- 1. auth_id_code e auth_response_reason (AUTHIDCODE e AUTHRESPREASON do legado) entram como opcionais e sem
--    limite de tamanho (BR-2, BR-3, DEC-0152, DEC-0157).
-- 2. Os sete campos gravados como recebidos deixam o varchar(500) técnico da 004 e passam a VARCHAR sem tamanho
--    (BR-2, DEC-0151, D-3). Sem tamanho, o PostgreSQL não impõe limite e o H2 aceita até o máximo do banco; TEXT
--    não é usado porque vira CLOB no H2 e o Hibernate (ddl-auto=validate) recusaria o String mapeado nele.
-- 3. Troca da PK pelo índice (D-2, DEC-0153): a chave (card_number, auth_timestamp) deixa de ser a constraint
--    PRIMARY KEY e passa a ser imposta pelo índice único com o mesmo nome atual, pk_authorization_fraud_xauthfrd,
--    em (card_number ASC, auth_timestamp DESC), porque nem o H2 nem o PostgreSQL aceitam DESC numa constraint
--    PRIMARY KEY. As duas colunas continuam NOT NULL (V3), o JPA continua com @IdClass e a chave repetida continua
--    a falhar com o SQLState 23505 que a 004 e a 005 tratam. Nenhuma chave estrangeira referencia a tabela. No
--    PostgreSQL, o Flyway roda esta migração numa única transação: a tabela nunca fica sem unicidade visível.
-- 4. Mapeamento documentado do legado (AC-13, DEC-0150, D-6): COMMENT ON na tabela (AUTHFRDS), no índice
--    (XAUTHFRD) e em cada coluna, com o nome do campo do legado. Os nomes físicos não mudam.
--
-- Reversão (manual; o Flyway deste projeto não tem undo), na ordem:
--   DROP INDEX pk_authorization_fraud_xauthfrd;
--   ALTER TABLE authorization_fraud ADD CONSTRAINT pk_authorization_fraud_xauthfrd
--       PRIMARY KEY (card_number, auth_timestamp);
--   ALTER TABLE authorization_fraud ALTER COLUMN <c> SET DATA TYPE VARCHAR(500); -- nos sete campos do item 2; falha
--       se algum valor gravado depois desta migração tiver mais de 500 caracteres (precisa ser tratado antes);
--   ALTER TABLE authorization_fraud DROP COLUMN auth_id_code;          -- perde os valores gravados nesses campos
--   ALTER TABLE authorization_fraud DROP COLUMN auth_response_reason;
--   COMMENT ON TABLE authorization_fraud IS NULL; -- e o mesmo em cada COMMENT ON COLUMN (o do índice sai com ele)
--   DELETE FROM flyway_schema_history WHERE version = '4';

-- 1. Campos novos, opcionais e sem limite de tamanho
ALTER TABLE authorization_fraud ADD COLUMN auth_id_code VARCHAR;
ALTER TABLE authorization_fraud ADD COLUMN auth_response_reason VARCHAR;

-- 2. Campos gravados como recebidos, sem limite de tamanho (divergência aceita do legado)
ALTER TABLE authorization_fraud ALTER COLUMN message_type SET DATA TYPE VARCHAR;
ALTER TABLE authorization_fraud ALTER COLUMN message_source SET DATA TYPE VARCHAR;
ALTER TABLE authorization_fraud ALTER COLUMN processing_code SET DATA TYPE VARCHAR;
ALTER TABLE authorization_fraud ALTER COLUMN merchant_category_code SET DATA TYPE VARCHAR;
ALTER TABLE authorization_fraud ALTER COLUMN merchant_city SET DATA TYPE VARCHAR;
ALTER TABLE authorization_fraud ALTER COLUMN merchant_state SET DATA TYPE VARCHAR;
ALTER TABLE authorization_fraud ALTER COLUMN auth_response_code SET DATA TYPE VARCHAR;

-- 3. A PRIMARY KEY dá lugar ao índice único XAUTHFRD, com o timestamp em ordem decrescente (D-2)
ALTER TABLE authorization_fraud DROP CONSTRAINT pk_authorization_fraud_xauthfrd;
CREATE UNIQUE INDEX pk_authorization_fraud_xauthfrd ON authorization_fraud (card_number ASC, auth_timestamp DESC);

-- 4. Mapeamento documentado dos nomes do legado (D-6)
COMMENT ON TABLE authorization_fraud IS 'Legado: CARDDEMO.AUTHFRDS';
COMMENT ON INDEX pk_authorization_fraud_xauthfrd IS 'Legado: CARDDEMO.XAUTHFRD';

COMMENT ON COLUMN authorization_fraud.card_number IS 'Legado: CARDNUM';
COMMENT ON COLUMN authorization_fraud.auth_timestamp IS 'Legado: AUTHTS';
COMMENT ON COLUMN authorization_fraud.auth_type IS 'Legado: AUTHTYPE';
COMMENT ON COLUMN authorization_fraud.card_expiry_date IS 'Legado: CARDEXPIRYDATE';
COMMENT ON COLUMN authorization_fraud.message_type IS 'Legado: MESSAGETYPE';
COMMENT ON COLUMN authorization_fraud.message_source IS 'Legado: MESSAGESOURCE';
COMMENT ON COLUMN authorization_fraud.auth_id_code IS 'Legado: AUTHIDCODE';
COMMENT ON COLUMN authorization_fraud.auth_response_code IS 'Legado: AUTHRESPCODE';
COMMENT ON COLUMN authorization_fraud.auth_response_reason IS 'Legado: AUTHRESPREASON';
COMMENT ON COLUMN authorization_fraud.processing_code IS 'Legado: PROCESSINGCODE';
COMMENT ON COLUMN authorization_fraud.transaction_amount IS 'Legado: TRANSACTIONAMT';
COMMENT ON COLUMN authorization_fraud.approved_amount IS 'Legado: APPROVEDAMT';
COMMENT ON COLUMN authorization_fraud.merchant_category_code IS 'Legado: MERCHANTCATEGORYCODE (grafia física MERCHANTCATAGORYCODE)';
COMMENT ON COLUMN authorization_fraud.acquirer_country_code IS 'Legado: ACQRCOUNTRYCODE';
COMMENT ON COLUMN authorization_fraud.merchant_id IS 'Legado: MERCHANTID';
COMMENT ON COLUMN authorization_fraud.merchant_name IS 'Legado: MERCHANTNAME';
COMMENT ON COLUMN authorization_fraud.merchant_city IS 'Legado: MERCHANTCITY';
COMMENT ON COLUMN authorization_fraud.merchant_state IS 'Legado: MERCHANTSTATE';
COMMENT ON COLUMN authorization_fraud.merchant_zip IS 'Legado: MERCHANTZIP';
COMMENT ON COLUMN authorization_fraud.pos_entry_mode IS 'Legado: POSENTRYMODE';
COMMENT ON COLUMN authorization_fraud.transaction_id IS 'Legado: TRANSACTIONID';
COMMENT ON COLUMN authorization_fraud.match_status IS 'Legado: MATCHSTATUS';
COMMENT ON COLUMN authorization_fraud.auth_fraud IS 'Legado: AUTHFRAUD';
COMMENT ON COLUMN authorization_fraud.fraud_report_date IS 'Legado: FRAUDRPTDATE';
COMMENT ON COLUMN authorization_fraud.account_id IS 'Legado: ACCTID';
COMMENT ON COLUMN authorization_fraud.customer_id IS 'Legado: CUSTID';
