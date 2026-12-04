# Tasks: Estrutura e índice dos registros de fraude

- **Feature:** 006-estrutura-e-indice-dos-registros-de-fraude
- **Plan:** specs/006-estrutura-e-indice-dos-registros-de-fraude/plan.md

Tarefas pequenas, na ordem de execução. `[P]` = pode rodar em paralelo com a anterior (não compartilha arquivo com ela).
Marque `[x]` quando concluída. Todas as tarefas são do componente `api`; o componente `web` não é afetado.
Não há pré-requisito P-n: a spec não tem "Supersedes" e não contradiz elemento de outra funcionalidade (ver "Impacto em funcionalidades entregues" no plano). Toda tarefa que muda algo usado pela 004 ou pela 005 roda, nela mesma, os testes dessas funcionalidades.

- [x] **T-01** Escrever os testes de aceitação de AC-1 a AC-25 (os de AC-13, AC-14, AC-16, AC-17 e AC-19 a AC-25 devem falhar). São dois arquivos próprios, cada um com `// Feature: 006-estrutura-e-indice-dos-registros-de-fraude` na primeira linha e o slug no Javadoc da classe:
  - `FraudRecordStructureAcceptanceTest` (AC-1 a AC-18): tabela `authorization_fraud`, índice `pk_authorization_fraud_xauthfrd` e fluxos 004/005.
  - `FraudRecordQueryAcceptanceTest` (AC-19 a AC-25): operação `search-fraud-records` (`POST /api/fraud-records/search`) por MockMvc, com a cadeia de segurança real.

  Os testes só usam código que já existe, para compilarem antes da implementação (D-12 do plano):
  - porta `JpaAuthorizationFraudStore` com a entidade atual;
  - JDBC para as colunas novas e para os casos que nenhum fluxo produz;
  - corpos JSON para `AuthorizationFraudService.register` e `FraudMarkingService.mark`;
  - HTTP para a consulta.

  Dois apoios novos:
  - `FraudRecordQueryJwtDecoder`: implementa `JwtDecoder`, com um token fictício do sistema de Gestão de fraude (escopo `fraud-record-query`), um de analista autenticado sem o escopo e qualquer outro inválido.
  - `EncryptedFraudRecordDatabase`: H2 em arquivo temporário com `CIPHER=AES`, migrado pelo Flyway com `classpath:db/migration`, para AC-12 e AC-14.

  Os testes seguem a tabela "Test strategy" do plano — covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-23, AC-24, AC-25 — component: api — files: api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java, api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java, api/src/test/java/com/example/demo/authorization/support/FraudRecordQueryJwtDecoder.java, api/src/test/java/com/example/demo/authorization/support/EncryptedFraudRecordDatabase.java
- [x] **T-02** Criar a migração V4 da tabela `authorization_fraud` (store ENT-1 de `contracts.yaml`), com sintaxe aceita pelo H2 e pelo PostgreSQL:
  - `ADD COLUMN auth_id_code VARCHAR` e `ADD COLUMN auth_response_reason VARCHAR`;
  - `ALTER COLUMN ... SET DATA TYPE VARCHAR` em `message_type`, `message_source`, `processing_code`, `merchant_category_code`, `merchant_city`, `merchant_state` e `auth_response_code`;
  - `DROP CONSTRAINT pk_authorization_fraud_xauthfrd` e `CREATE UNIQUE INDEX pk_authorization_fraud_xauthfrd ON authorization_fraud (card_number ASC, auth_timestamp DESC)` (D-2);
  - `COMMENT ON TABLE`, `COMMENT ON INDEX` e um `COMMENT ON COLUMN` por coluna, com o nome do legado da tabela "Estrutura final e mapeamento do legado" do plano (D-6).

  No cabeçalho, comentar a feature, a troca da PK pelo índice e a reversão. Rodar, na mesma tarefa, `AuthorizationFraudRecordAcceptanceTest` (004) e `FraudMarkingAcceptanceTest` (005), que devem continuar passando sem mudança (a chave repetida continua a dar 23505) — covers: AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-16, AC-18 — component: api — files: api/src/main/resources/db/migration/V4__Fraud_record_structure_and_xauthfrd_index.sql — depends on: T-01
- [ ] **T-03** Gravar os dois dados opcionais pelos fluxos 004 e 005 ao mesmo tempo (BR-10, NFR-2), sem mudar nenhuma outra regra. As mudanças são:
  - `AuthorizationFraud`: atributos `authIdCode` (`auth_id_code`) e `authResponseReason` (`auth_response_reason`), `updatable = false`; sai o `length = 500` dos sete campos sem limite.
  - `NormalizedFraudEventDto`: os mesmos dois atributos.
  - `AuthorizationDataNormalizer.texts`: lê `auth_id_code` e `auth_response_reason` com `received`, sem truncar nem recusar.
  - `AuthorizationFraudService.toRecord`: copia os dois atributos.

  A atualização de registro existente continua só do indicador e da data. Rodar, na mesma tarefa, `AuthorizationFraudRecordAcceptanceTest` (004) e `FraudMarkingAcceptanceTest` (005), que devem continuar passando sem mudança — covers: AC-16, AC-17, AC-18 — component: api — files: api/src/main/java/com/example/demo/entity/AuthorizationFraud.java, api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java, api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java, api/src/main/java/com/example/demo/service/AuthorizationFraudService.java — depends on: T-02
- [x] **T-04** [P] Ligar o *binding* direto de `java.time` no JDBC: `spring.jpa.properties.hibernate.type.java_time_use_direct_jdbc=true` em `application.properties` (D-8), para que AUTHTS nunca passe pelo fuso da JVM. Rodar a suíte inteira (001 a 005, inclusive `ApplicationDefaultContextTest`), porque a propriedade vale para todos os `LocalDateTime` — covers: AC-3 — component: api — files: api/src/main/resources/application.properties — depends on: T-01
- [ ] **T-05** [P] Acrescentar a `AuthorizationFraudRepository` as duas leituras da consulta sobre a tabela `authorization_fraud`. Elas seguem a ordem do índice `pk_authorization_fraud_xauthfrd` (`ORDER BY cardNumber ASC, authTimestamp DESC`), com no máximo 5 resultados:
  - a primeira página: cartão exato;
  - a continuação: cartão exato e `authTimestamp < :after`.

  Nenhum método de gravação novo (D-4) — covers: AC-12, AC-19, AC-23, AC-24, AC-25 — component: api — files: api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java — depends on: T-02
- [x] **T-06** [P] Proteger a operação `search-fraud-records` no `SecurityConfig` (D-9):
  - `/api/fraud-records/search` exige `SCOPE_fraud-record-query`;
  - o 403 desse caminho sai com `{"status":"F","code":"forbidden","message":"CALLER WITHOUT FRAUD RECORD QUERY PERMISSION"}`;
  - o 401 continua "UNAUTHENTICATED CALLER";
  - a rota da 005 e as demais não mudam.

  Rodar, na mesma tarefa, `FraudMarkingAcceptanceTest` (005) e `ApplicationDefaultContextTest`, que devem continuar passando sem mudança — covers: AC-22 — component: api — files: api/src/main/java/com/example/demo/config/SecurityConfig.java — depends on: T-01
- [ ] **T-07** [P] Implementar a consulta (operação `search-fraud-records`) no serviço:
  - `FraudRecordQueryService` lê o corpo com o leitor exato de `AuthorizationDataNormalizer` e valida o cartão: texto com exatamente 16 caracteres, contados como *code points*; ausente, nulo, corpo vazio ou não objeto → `INVALID_CARD_NUMBER`.
  - Valida o `after_auth_timestamp` (opcional, formato estrito `AAAA-MM-DDTHH:MM:SS.ffffffZ`, data e hora existentes → senão `INVALID_AFTER_AUTH_TIMESTAMP`).
  - Lê a página pelo repositório, numa transação só de leitura, com `PAGE_SIZE = 5`.
  - Monta `FraudRecordPageDto` com `FraudRecordDto`: os 26 campos em snake_case, nulos escritos e `auth_timestamp` com 6 dígitos e `Z`, conforme D-11.
  - Monta `FraudRecordQueryErrorDto` quando há recusa.
  - Cria o catálogo `FraudRecordQueryRejection`, com código e mensagem.

  A consulta nunca grava, e o cartão nunca vai ao log — covers: AC-19, AC-20, AC-21, AC-23, AC-24, AC-25 — component: api — files: api/src/main/java/com/example/demo/service/FraudRecordQueryService.java, api/src/main/java/com/example/demo/dto/FraudRecordDto.java, api/src/main/java/com/example/demo/dto/FraudRecordPageDto.java, api/src/main/java/com/example/demo/dto/FraudRecordQueryErrorDto.java, api/src/main/java/com/example/demo/enums/FraudRecordQueryRejection.java — depends on: T-03, T-05
- [ ] **T-08** Implementar `FraudRecordQueryController`, a operação `search-fraud-records` (`POST /api/fraud-records/search`). O corpo é recebido como `String` opcional e entregue a `FraudRecordQueryService`. A resposta é 200 com `FraudRecordPage` ou 422 com `Error` (`invalid_card_number`, `invalid_after_auth_timestamp`); o 401 e o 403 vêm da cadeia de segurança — covers: AC-19, AC-20, AC-21, AC-22, AC-23, AC-24, AC-25 — component: api — files: api/src/main/java/com/example/demo/controller/FraudRecordQueryController.java — depends on: T-06, T-07
- [ ] **T-09** Rodar a suíte completa (`mvn -q test` em `api`) e confirmar que tudo passa: os testes desta funcionalidade (AC-1 a AC-25) e os das funcionalidades 001 a 005 — depends on: T-01, T-02, T-03, T-04, T-05, T-06, T-07, T-08
