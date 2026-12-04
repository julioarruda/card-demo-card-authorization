# Plan: Estrutura e índice dos registros de fraude

- **Feature:** 006-estrutura-e-indice-dos-registros-de-fraude
- **Spec:** specs/006-estrutura-e-indice-dos-registros-de-fraude/spec.md

## Technical summary
A funcionalidade muda só o componente `api` (Java 21, Spring Boot 3.5, JPA, Flyway); o componente `web` não é afetado, porque a tela para analistas está fora do escopo (DEC-0159). Uma migração nova, `V4`, fecha as diferenças da tabela `authorization_fraud` (ENT-1) em relação ao legado:
- acrescenta `auth_id_code` e `auth_response_reason`, opcionais e sem limite de tamanho;
- tira o limite de 500 dos sete campos "como recebidos";
- troca a constraint `PRIMARY KEY` por um índice único com o mesmo nome atual, `pk_authorization_fraud_xauthfrd`, em `(card_number ASC, auth_timestamp DESC)`;
- documenta no próprio esquema (`COMMENT ON`) o nome do legado de cada coluna, da tabela e do índice.

O registro por evento (004) e a marcação de fraude (005) passam a ler os dois dados opcionais pelo componente que já compartilham (`AuthorizationDataNormalizer`) e a gravá-los inteiros. A gravação continua pela porta existente `AuthorizationFraudStore`, sem mudar o tratamento de chave repetida. Uma operação nova de leitura, `POST /api/fraud-records/search` (API-1), protegida pelo *resource server* JWT já configurado na 005 com um escopo próprio, `fraud-record-query`, devolve páginas fixas de 5 registros do cartão. A leitura usa a ordem do índice (`ORDER BY card_number ASC, auth_timestamp DESC`). A continuação é por chave (`auth_timestamp < último`), sem limite de páginas.

## Constitution compliance
- [x] Spec approved and with no open questions — gate `spec` aprovado; Q-1 a Q-11 respondidas (DEC-0150 a DEC-0160). Em `stories.md`, cada valor cita um elemento da spec ou uma decisão: não há suposição pendente de aprovação. "Who may do it" da US-1 está respondido por DEC-0161: só os fluxos 004 e 005 gravam, por isso não há operação de gravação direta.
- [x] Every AC has a test strategy (table below)
- [x] No new dependency, or justified in Decisions — nenhuma dependência nova, nem de produção nem de teste. O *resource server* JWT já está no `pom.xml` desde a 005. A cifra em repouso do teste de AC-12 e AC-14 usa o H2 (`CIPHER=AES`) e o Flyway, que já estão no projeto.
- [ ] Monetary values in cents — não atendido: a spec exige decimal exato (BR-2, NFR-1, DEC-0048), e o registro já usa `numeric(12,2)` com `BigDecimal`. Segue-se esse padrão (D-10).
- [ ] Inputs validated by Pydantic; correct HTTP status codes — Pydantic não se aplica (componente Java). O corpo da consulta é validado por `FraudRecordQueryService` antes de qualquer leitura. Status: 200 (página, inclusive vazia), 422 (consulta inválida, como pede a constituição), 401 (não autenticado) e 403 (sem a permissão).
- [ ] Testes de aceitação escritos antes e falhando — atendido em parte. Os testes de AC-13, AC-14, AC-16, AC-17 e AC-19 a AC-25 falham antes da implementação. Já os de AC-1 a AC-11, AC-15 e AC-18 verificam comportamento que a tabela da 004 já tem (tipos, NOT NULL, CHECK, unicidade) e podem passar desde o início. Eles ficam como testes de regressão desta spec (ver Riscos).
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido; segue-se o componente `api` declarado em `context.md` e os nomes em inglês do código de 001 a 005 (D-1).
- Segurança: nenhum segredo, token ou cartão real. Os testes usam tokens fictícios e cartões com prefixo 9999 ou 0000. O cartão vai no corpo do POST, nunca na URL nem em log (D-5).
- Simplicidade: só o que a spec pede. Fica fora: tela, consulta por outros critérios, tamanho de página variável, exclusão, expurgo, migração de dados, renomear tabela, colunas ou índice para os nomes físicos do legado, guardar "F"/"R" literalmente e mudar as regras de normalização da 004 e da 005. A porta de gravação, o normalizador compartilhado, a cadeia de segurança e o `Clock` são reaproveitados.

## Affected components
Todos os arquivos são do componente **api**, com o caminho completo a partir da raiz do repositório. O componente **web** não é afetado.

**Arquitetura:** nenhum componente novo, nenhum sistema externo novo. A relação EXT-1 (Gestão de fraude) → `api.controller`, criada na 005, ganha uma segunda operação. O caminho `api.controller` → `api.service` → `api.persistence` segue as camadas existentes. A tabela `authorization_fraud` muda (migração V4, tarefa própria).

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/main/resources/db/migration/V4__Fraud_record_structure_and_xauthfrd_index.sql` | Novo. Faz quatro mudanças na tabela `authorization_fraud`, com sintaxe aceita pelo H2 e pelo PostgreSQL (detalhes em "Data model"): (1) `ADD COLUMN auth_id_code VARCHAR` e `auth_response_reason VARCHAR`; (2) `ALTER COLUMN ... SET DATA TYPE VARCHAR` nos sete campos sem limite; (3) `DROP CONSTRAINT pk_authorization_fraud_xauthfrd` seguido de `CREATE UNIQUE INDEX pk_authorization_fraud_xauthfrd ON authorization_fraud (card_number ASC, auth_timestamp DESC)`; (4) `COMMENT ON TABLE/COLUMN/INDEX` com os nomes do legado |
| api | `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java` | Dois atributos novos, `authIdCode` e `authResponseReason` (`updatable = false`, sem `length`). Sai o `length = 500` dos sete campos sem limite |
| api | `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java` | Dois atributos novos, `authIdCode` e `authResponseReason`, como recebidos |
| api | `api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java` | `texts(...)` lê também `auth_id_code` e `auth_response_reason` como recebidos (`received`), sem truncar nem recusar; vale para a 004 e para a 005 ao mesmo tempo (NFR-2) |
| api | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | `toRecord(...)` copia os dois atributos novos; nada mais muda (a atualização de registro existente continua só do indicador e da data) |
| api | `api/src/main/resources/application.properties` | `spring.jpa.properties.hibernate.type.java_time_use_direct_jdbc=true`: o `LocalDateTime` de AUTHTS vai ao JDBC sem passar por `java.sql.Timestamp` nem pelo fuso da JVM (D-8) |
| api | `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java` | Duas leituras novas, só de consulta: a primeira página e a continuação do cartão, limitadas a 5, em `ORDER BY cardNumber ASC, authTimestamp DESC` (D-4). A interface continua sem `save` |
| api | `api/src/main/java/com/example/demo/enums/FraudRecordQueryRejection.java` | Novo: `INVALID_CARD_NUMBER` e `INVALID_AFTER_AUTH_TIMESTAMP`, cada um com o código técnico e a mensagem |
| api | `api/src/main/java/com/example/demo/dto/FraudRecordDto.java` | Novo: um registro na resposta, com os 26 campos em snake_case. `auth_timestamp` é texto `uuuu-MM-dd'T'HH:mm:ss.SSSSSS'Z'` e os nulos são escritos como `null` |
| api | `api/src/main/java/com/example/demo/dto/FraudRecordPageDto.java` | Novo: `{"records": [...]}` |
| api | `api/src/main/java/com/example/demo/dto/FraudRecordQueryErrorDto.java` | Novo: `{"status":"F","code":...,"message":...}`, a mesma forma `Error` da 005 |
| api | `api/src/main/java/com/example/demo/service/FraudRecordQueryService.java` | Novo: lê o corpo com o leitor exato de `AuthorizationDataNormalizer` e valida o cartão (16 caracteres) e o `after_auth_timestamp` (formato estrito). Depois chama a leitura do repositório, numa transação só de leitura, e monta a página ou a recusa |
| api | `api/src/main/java/com/example/demo/controller/FraudRecordQueryController.java` | Novo: `POST /api/fraud-records/search`. Recebe o corpo cru como `String` opcional e delega ao serviço; responde 200 ou 422 |
| api | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | `/api/fraud-records/search` exige `SCOPE_fraud-record-query`. Para esse caminho, o 403 sai com a mensagem "CALLER WITHOUT FRAUD RECORD QUERY PERMISSION"; o 403 da 005 e todo o resto continuam como estão |
| api | `api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java` | Novo: testes de AC-1 a AC-18 |
| api | `api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java` | Novo: testes de AC-19 a AC-25 |
| api | `api/src/test/java/com/example/demo/authorization/support/FraudRecordQueryJwtDecoder.java` | Novo: `JwtDecoder` de teste com três casos: um token fictício do sistema de Gestão de fraude com `fraud-record-query`, um token fictício de analista autenticado sem esse escopo e qualquer outro token, que é inválido |
| api | `api/src/test/java/com/example/demo/authorization/support/EncryptedFraudRecordDatabase.java` | Novo: um banco H2 em arquivo temporário com `CIPHER=AES`, criado pelas mesmas migrações Flyway. Simula a cifra do armazenamento como um todo (DEC-0155) para AC-12 e AC-14 |

Reaproveitado sem mudança: `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java`, `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java` (a chave repetida continua a ser o SQLState 23505), `api/src/main/java/com/example/demo/entity/AuthorizationFraudId.java`, `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java`, `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java`, `api/src/main/java/com/example/demo/service/FraudMarkingService.java`, `api/src/test/java/com/example/demo/authorization/support/MutableClock.java` e `AuthorizationAcceptanceTest.FakePortsConfiguration`.

**Impacto em funcionalidades entregues.** A tabela `authorization_fraud` e o código compartilhado da 004 e da 005 mudam. Por isso, cada tarefa que os toca roda, na mesma tarefa, os testes dessas funcionalidades (`AuthorizationFraudRecordAcceptanceTest` e `FraudMarkingAcceptanceTest`), que não devem mudar:
- migração V4: T-02;
- entidade, DTO, normalizador e `toRecord`: T-03;
- `SecurityConfig`: T-06.

A propriedade do Hibernate (T-04) muda o *binding* de todos os `LocalDateTime` do sistema, por isso T-04 roda a suíte inteira (001 a 005). A spec não tem a seção "Supersedes" e não contradiz nenhum elemento de outra funcionalidade:
- a BR-6 da 004 já manda gravar como recebido "qualquer outro campo do esquema replicado do legado";
- a 005 não restringe campos adicionais no pedido.

Por isso não há pré-requisito P-n.

## Contracts
Forma técnica completa em `specs/006-estrutura-e-indice-dos-registros-de-fraude/contracts.yaml`. Não há evento nem API consumida.

| Method | Route | Input | Output | Errors |
| --- | --- | --- | --- | --- |
| POST | /api/fraud-records/search | `FraudRecordQueryRequest` (JSON: `card_number`, `after_auth_timestamp` opcional; `Authorization: Bearer <JWT>` com escopo `fraud-record-query`) | 200 `FraudRecordPage` (`records`: 0 a 5 `FraudRecord`, do mais recente para o mais antigo) | 422 `invalid_card_number`; 422 `invalid_after_auth_timestamp`; 401 `unauthenticated`; 403 `forbidden` |

| Tipo | Id | Nome | Uso |
| --- | --- | --- | --- |
| Tabela | ENT-1 | `authorization_fraud` (existente, V3 da 004; muda na V4) | inserção pelos fluxos 004 e 005 (com os dois campos novos); leitura paginada pela consulta |
| Índice único | — | `pk_authorization_fraud_xauthfrd` (`card_number ASC, auth_timestamp DESC`) | unicidade da chave (BR-1, BR-8) e ordem da consulta (BR-7, BR-11) |
| Forma | — | `FraudRecordOptionalInput` | `auth_id_code` e `auth_response_reason`, opcionais, acrescentados ao `FraudAuthorizationEvent` (EVT-1 da 004) e ao `FraudMarkingRequest` (API-1 da 005) |

## Data model
**Migração V4** (`api/src/main/resources/db/migration/V4__Fraud_record_structure_and_xauthfrd_index.sql`):
1. `ALTER TABLE authorization_fraud ADD COLUMN auth_id_code VARCHAR` e `ADD COLUMN auth_response_reason VARCHAR`: opcionais, sem limite (BR-2, BR-3, DEC-0152, DEC-0157). Os registros existentes ficam com os dois campos vazios (`NULL`); nenhum dado é migrado (NFR-1).
2. `ALTER TABLE authorization_fraud ALTER COLUMN <c> SET DATA TYPE VARCHAR` em `message_type`, `message_source`, `processing_code`, `merchant_category_code`, `merchant_city`, `merchant_state` e `auth_response_code` (hoje `varchar(500)`). Com isso, esses campos ficam sem limite de tamanho, como a BR-2 e a DEC-0151 pedem (D-3).
3. `ALTER TABLE authorization_fraud DROP CONSTRAINT pk_authorization_fraud_xauthfrd;` seguido de `CREATE UNIQUE INDEX pk_authorization_fraud_xauthfrd ON authorization_fraud (card_number ASC, auth_timestamp DESC);` (D-2). As duas colunas continuam `NOT NULL`. No PostgreSQL, o Flyway roda a migração numa única transação, então a tabela nunca fica sem unicidade visível.
4. `COMMENT ON TABLE authorization_fraud IS 'Legado: CARDDEMO.AUTHFRDS'`, `COMMENT ON INDEX pk_authorization_fraud_xauthfrd IS 'Legado: CARDDEMO.XAUTHFRD'` e um `COMMENT ON COLUMN` por coluna, com o nome do legado (tabela abaixo). Esse é o mapeamento documentado de AC-13 (D-6).

Os demais CHECK da V3 continuam: `match_status` e `auth_fraud` em ('Y','N'), conta de 0 a 99999999999, cliente de 0 a 999999999, valores ≥ 0 e `pos_entry_mode` na faixa de `smallint`.

**Estrutura final e mapeamento do legado** (a mesma lista que o teste de AC-13 compara campo a campo):

| Legado (ENT-1) | Coluna | Tipo | Tamanho | Obrigatório |
| --- | --- | --- | --- | --- |
| CARDNUM | `card_number` | `char` | 16 | sim |
| AUTHTS | `auth_timestamp` | `timestamp(6)` (UTC, sem fuso) | microssegundos | sim |
| AUTHTYPE | `auth_type` | `char` | 4 | sim |
| CARDEXPIRYDATE | `card_expiry_date` | `char` | 4 | não |
| MESSAGETYPE | `message_type` | `varchar` | sem limite (divergência aceita) | não |
| MESSAGESOURCE | `message_source` | `varchar` | sem limite (divergência aceita) | não |
| AUTHIDCODE | `auth_id_code` (novo) | `varchar` | sem limite (divergência aceita) | não |
| AUTHRESPCODE | `auth_response_code` | `varchar` | sem limite (divergência aceita) | não |
| AUTHRESPREASON | `auth_response_reason` (novo) | `varchar` | sem limite (divergência aceita) | não |
| PROCESSINGCODE | `processing_code` | `varchar` | sem limite (divergência aceita) | não |
| TRANSACTIONAMT | `transaction_amount` | `numeric` | 12,2 | sim |
| APPROVEDAMT | `approved_amount` | `numeric` | 12,2 | sim |
| MERCHANTCATEGORYCODE (grafia física MERCHANTCATAGORYCODE) | `merchant_category_code` | `varchar` | sem limite (divergência aceita) | não |
| ACQRCOUNTRYCODE | `acquirer_country_code` | `char` | 3 | não |
| MERCHANTID | `merchant_id` | `char` | 15 | sim |
| MERCHANTNAME | `merchant_name` | `varchar` | até 22 | não |
| MERCHANTCITY | `merchant_city` | `varchar` | sem limite (divergência aceita) | não |
| MERCHANTSTATE | `merchant_state` | `varchar` | sem limite (divergência aceita) | não |
| MERCHANTZIP | `merchant_zip` | `char` | 9 | sim |
| POSENTRYMODE | `pos_entry_mode` | `smallint` | inteiro pequeno | não |
| TRANSACTIONID | `transaction_id` | `char` | 15 | sim |
| MATCHSTATUS | `match_status` | `char` + CHECK Y/N | 1 | sim |
| AUTHFRAUD | `auth_fraud` | `char` + CHECK Y/N | 1 | sim |
| FRAUDRPTDATE | `fraud_report_date` | `date` | — | sim |
| ACCTID | `account_id` | `bigint` + CHECK 0..99999999999 | até 11 dígitos | sim |
| CUSTID | `customer_id` | `bigint` + CHECK 0..999999999 | até 9 dígitos | sim |

**Entrada da 004 e da 005** (BR-10): `auth_id_code` e `auth_response_reason` são lidos por `AuthorizationDataNormalizer.received`. O valor JSON de texto é guardado sem `trim`; número ou booleano, pelo seu texto; ausente ou `null` fica `NULL`. Nenhum dos dois é truncado, validado ou recusado. Num registro já existente, a atualização continua só de `auth_fraud` e `fraud_report_date` (BR-8, DEC-0006).

**Consulta** (`search-fraud-records`):
- Pedido: `{"card_number": "<16 caracteres>", "after_auth_timestamp": "2026-03-15T14:30:05.123456Z"}`. O `after_auth_timestamp` só vai na continuação.
- O cartão é o texto do valor recebido, com exatamente 16 caracteres (*code points*, como na 004). Ausente, nulo, corpo vazio ou que não é objeto JSON → `invalid_card_number`.
- `after_auth_timestamp`: ausente ou `null` = primeira página. Fora do padrão `^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}\.\d{6}Z$`, ou de uma data e hora inexistentes → `invalid_after_auth_timestamp`.
- Primeira página: `WHERE card_number = :card ORDER BY card_number ASC, auth_timestamp DESC`, limite 5.
- Continuação: `WHERE card_number = :card AND auth_timestamp < :after ORDER BY card_number ASC, auth_timestamp DESC`, limite 5. Nunca passa para outro cartão (AC-24).
- Resposta 200: `{"records": [...]}` com 0 a 5 `FraudRecord`; os 26 campos sempre presentes (nulo = `null`). Página vazia = fim dos resultados ou cartão sem registros.
- Tamanho da página: a constante `PAGE_SIZE = 5` de `FraudRecordQueryService`; o chamador não escolhe (DEC-0160).

## Decisions
- **D-1** Stack e convenções do componente `api`: Java 21, Spring Boot, JPA, Flyway, JUnit 5, AssertJ, MockMvc, nomes em inglês e as camadas do `api/archetype.md` — reason: é o componente declarado em `context.md` e o código de 001 a 005 — rejected alternative: serviço Python/FastAPI da constituição, que não existe no repositório.
- **D-2** A estrutura de unicidade passa a ser um índice único com o nome atual, `pk_authorization_fraud_xauthfrd`, em `(card_number ASC, auth_timestamp DESC)`, e deixa de ser a constraint `PRIMARY KEY`. As duas colunas continuam `NOT NULL`, e o JPA continua com `@IdClass` — reason: AC-14 e BR-7 pedem o timestamp em ordem decrescente na própria estrutura, e nem o PostgreSQL nem o H2 aceitam `DESC` numa constraint `PRIMARY KEY` (o `USING INDEX` do PostgreSQL exige a ordem padrão). Com uma única estrutura, a unicidade e a ordem ficam no mesmo objeto, como o XAUTHFRD do legado (CLM-1065, CLM-1069). A chave repetida continua a dar o SQLState 23505, que a 004 e a 005 já tratam — rejected alternative: manter a `PRIMARY KEY` (renomeada) e criar ao lado o índice `DESC`, que deixaria duas estruturas de unicidade, uma delas sem o nome XAUTHFRD e sem a ordem decrescente.
- **D-3** Os sete campos "como recebidos" e os dois novos ficam `VARCHAR` sem tamanho, e não `TEXT` — reason: BR-2 e DEC-0151/DEC-0157 dizem "sem limite de tamanho"; o `varchar(500)` atual era um limite técnico da 004 (risco registrado no plano da 004). Sem tamanho, o PostgreSQL não impõe limite, e o H2 aceita até o máximo do próprio banco. `TEXT` vira `CLOB` no H2, e o `ddl-auto=validate` do Hibernate recusaria um `String` mapeado nele — rejected alternative: manter `varchar(500)`, que recusaria um valor maior, contra "guardam o valor inteiro".
- **D-4** A consulta lê pelo repositório JPA, com o `ORDER BY` igual à definição do índice (`card_number ASC, auth_timestamp DESC`) e o filtro pelo cartão exato. Assim o banco percorre o índice e não ordena depois (NFR-4). A continuação é por chave (`auth_timestamp < último`): como a chave é única, não repete nem pula registros e não tem limite de páginas (DEC-0055, DEC-0158). A transação é só de leitura — rejected alternative: `OFFSET`/número de página, que relê os registros já devolvidos e pode repetir ou pular registros quando há gravação entre as páginas.
- **D-5** Canal da consulta: `POST /api/fraud-records/search` com o cartão no corpo JSON — reason: o número do cartão é dado pessoal (NFR-3, DEC-0051) e não deve aparecer em URL, log de acesso ou cache. É a mesma regra do D-2 da 005 — rejected alternative: `GET /api/fraud-records?card_number=...`, mais REST, mas com o cartão na URL.
- **D-6** O mapeamento dos nomes do legado (AC-13, DEC-0150) fica documentado em dois lugares: no próprio esquema, com `COMMENT ON` em cada coluna, na tabela e no índice, o que é verificável pelo `INFORMATION_SCHEMA`; e em `contracts.yaml`, com o atributo de cada coluna. Os nomes físicos não mudam — reason: "mapeamento documentado" e verificável campo a campo, sem arquivo fora dos componentes — rejected alternative: um documento à parte, que não é verificado e pode ficar desatualizado.
- **D-7** Proteção do cartão em repouso (NFR-3, DEC-0155 opção A): é a cifra do armazenamento como um todo, fornecida pela infraestrutura do banco, que é transparente para o índice. A aplicação não cifra a coluna. Nos testes de AC-12 e AC-14, um banco H2 em arquivo com `CIPHER=AES`, criado pelas mesmas migrações, simula essa proteção. O teste verifica que o arquivo não contém o número do cartão em claro e que a unicidade e a ordem seguem o número real — reason: a ordem e a unicidade precisam seguir o número real, o que uma cifra por coluna impediria — rejected alternative: cifra por coluna na aplicação (excluída pela DEC-0155).
- **D-8** AUTHTS sem conversão de fuso (BR-5, AC-3): `spring.jpa.properties.hibernate.type.java_time_use_direct_jdbc=true`, para o `LocalDateTime` ir ao JDBC por `setObject`/`getObject`, sem passar por `java.sql.Timestamp` e pelo fuso da JVM. A coluna continua `timestamp(6)` sem fuso — reason: com o *binding* padrão via `Timestamp`, um fuso de JVM diferente do fuso da sessão do banco desloca o valor — rejected alternative: `hibernate.jdbc.time_zone=UTC`, que converteria um valor que já é UTC e sem fuso.
- **D-9** Segurança da consulta (BR-12, DEC-0080, DEC-0159): o *resource server* JWT da 005, com a autoridade nova `SCOPE_fraud-record-query`, dada só ao sistema de Gestão de fraude. Sem token ou com token inválido → 401 `unauthenticated`. Autenticado sem o escopo (por exemplo, o analista ou um chamador só com `fraud-marking`) → 403 `forbidden`. Nos dois casos o corpo não é lido, e isso vale também nas continuações, que são a mesma operação — reason: uma permissão própria por operação (DEC-0080) — rejected alternative: reaproveitar o escopo `fraud-marking`, que juntaria duas permissões diferentes.
- **D-10** Valores em `BigDecimal` e `numeric(12,2)`, como na 004 e na 005. Na resposta, são números JSON com 2 casas — reason: DEC-0048, BR-2 — rejected alternative: centavos inteiros da constituição, que mudariam o esquema da 004.
- **D-11** Formato dos timestamps da consulta: texto `AAAA-MM-DDTHH:MM:SS.ffffffZ`, sempre com 6 dígitos, na resposta e na continuação, com validação estrita na entrada — reason: o Jackson escreveria `LocalDateTime` sem os zeros da fração (09:00:00.000000 viraria 09:00) e sem indicar UTC. Com o mesmo texto na ida e na volta, a continuação é exata no microssegundo — rejected alternative: aceitar qualquer ISO 8601, o que abriria arredondamentos e fusos.
- **D-12** Os testes de estrutura gravam pela porta `AuthorizationFraudStore`, o adaptador JPA real que a 004 e a 005 usam, quando a entidade atual tem os campos. Os casos que nenhum fluxo produz são escritos por JDBC direto no banco: valores acima do tamanho, `NULL` em campo obrigatório, alteração de timestamp, duas transações simultâneas e as colunas novas antes da T-03. Esses casos verificam a imposição pelo próprio armazenamento (NFR-1, CLM-1071). Assim os testes compilam antes da implementação e não quebram a compilação dos testes das outras funcionalidades — reason: regra de "falhar primeiro" sem bloquear a suíte; DEC-0161 (só 004 e 005 gravam) — rejected alternative: chamar métodos novos da entidade nos testes, que não compilariam até a T-03.
- **D-13** Dados de teste de AC-15 e AC-17 pela marcação de fraude (005): a 005 compõe AUTHTS a partir de `auth_orig_time` em milissegundos (HHMMSSmmm), então nenhum pedido da 005 produz as chaves .123456 e .123457 dos critérios. A parte da marcação usa a chave que o pedido produz (`"143005123"` → .123000 e `"143005124"` → .124000). As partes de armazenamento e do evento da 004 usam as chaves exatas dos critérios — reason: o fato verificado é o mapeamento F→"Y" / R→"N" e a gravação dos dois campos novos, não o valor do microssegundo; a composição do timestamp é da 005 e está fora do escopo — rejected alternative: mudar a 005 para aceitar microssegundos, o que a spec exclui.

## Test strategy
Dois arquivos novos, cada um com `// Feature: 006-estrutura-e-indice-dos-registros-de-fraude` na primeira linha e o slug no Javadoc da classe:
- `api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java`: AC-1 a AC-18.
- `api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java`: AC-19 a AC-25.

**Montagem:**
- Spring Boot + H2 (migrações Flyway), perfil `test`.
- `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` e de uma configuração própria com o `MutableClock` fixado em 2026-03-20. A configuração da consulta também registra `FraudRecordQueryJwtDecoder` como `@Primary`, e essa classe usa `@AutoConfigureMockMvc`.
- As tabelas são observadas e semeadas por JDBC e limpas antes de cada teste.
- O registro-base é o de AC-1: cartão 9999000011112222, 2026-03-15 14:30:05.123456, "SALE", "AUTH01", "ACQSYS", 150.00/120.00, "5411", "BRA", "M12345678901234", "LOJA A", "SAO PAULO", "SP", "01310100 ", 2, "TX0000000000001", "N", "Y", 2026-03-20, 12345678901, 123456789.
- Toda rejeição de gravação verifica a falha (`FraudRecordWriteException` não duplicada, ou `DataAccessException` no JDBC) e que a tabela fica idêntica, linha a linha, ao estado anterior.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac1_registro_gravado_devolve_todos_os_campos_exatos_pela_chave | Integração (armazenamento) |
| AC-2 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac2_cartao_preserva_zeros_e_espaco_a_esquerda_nos_16_caracteres | Integração (armazenamento) |
| AC-3 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac3_timestamp_nao_e_deslocado_com_fuso_do_ambiente_utc_menos_3 | Integração (armazenamento e fluxo 004) |
| AC-4 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac4_limites_de_valor_e_conta_aceitos_e_excedidos_rejeitados | Integração (armazenamento) |
| AC-5 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac5_campo_obrigatorio_ausente_rejeita_e_nome_cidade_estado_sao_opcionais | Integração (armazenamento) |
| AC-6 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac6_campo_acima_do_tamanho_do_legado_rejeita_e_no_limite_aceita | Integração (armazenamento) |
| AC-7 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac7_status_de_correspondencia_so_aceita_y_ou_n | Integração (armazenamento) |
| AC-8 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac8_criacao_com_chave_repetida_rejeitada_e_registro_inalterado | Integração (armazenamento) |
| AC-9 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac9_unicidade_e_da_combinacao_cartao_e_timestamp | Integração (armazenamento) |
| AC-10 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac10_alterar_timestamp_para_chave_existente_rejeitado | Integração (armazenamento) |
| AC-11 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac11_duas_criacoes_simultaneas_terminam_com_um_registro | Integração (armazenamento, concorrência) |
| AC-12 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac12_ordem_do_indice_cartao_crescente_e_timestamp_decrescente_com_cifra_em_repouso | Integração (banco cifrado) |
| AC-13 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac13_estrutura_campo_a_campo_igual_ao_legado_com_mapeamento_documentado | Integração (esquema) |
| AC-14 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac14_indice_unico_xauthfrd_com_cartao_asc_e_timestamp_desc_ativo | Integração (esquema, banco cifrado) |
| AC-15 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac15_marcacao_f_e_r_gravam_y_e_n_e_outros_valores_rejeitados | Integração (fluxo 005 e armazenamento) |
| AC-16 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac16_codigo_de_identificacao_e_motivo_opcionais_e_sem_limite | Integração (armazenamento) |
| AC-17 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac17_evento_004_e_pedido_005_gravam_os_dois_campos_inteiros_ou_vazios | Integração (fluxos 004 e 005) |
| AC-18 | api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java::test_ac18_campos_sem_limite_guardam_valores_maiores_que_o_legado | Integração (armazenamento) |
| AC-19 | api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java::test_ac19_consulta_devolve_so_o_cartao_do_mais_recente_ao_mais_antigo | API (integração) |
| AC-20 | api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java::test_ac20_cartao_sem_registros_devolve_resultado_vazio | API (integração) |
| AC-21 | api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java::test_ac21_cartao_comparado_nos_16_caracteres_e_tamanho_invalido_recusado | API (integração) |
| AC-22 | api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java::test_ac22_sem_autenticacao_ou_sem_permissao_recusado_inclusive_na_continuacao | API (integração) |
| AC-23 | api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java::test_ac23_sete_registros_em_paginas_de_5_e_2_sem_repeticao_nem_lacuna | API (integração) |
| AC-24 | api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java::test_ac24_continuacao_nao_passa_para_outro_cartao | API (integração) |
| AC-25 | api/src/test/java/com/example/demo/authorization/FraudRecordQueryAcceptanceTest.java::test_ac25_106_registros_em_22_paginas_sem_limite_de_paginas | API (integração) |

O que alguns testes verificam além do resumo da tabela:
- **AC-1:** o registro é gravado por `JpaAuthorizationFraudStore.insert` e lido por `SELECT ... WHERE card_number = ? AND auth_timestamp = ?`. Todos os campos são comparados um a um, inclusive `approved_amount` 120.00 ≠ `transaction_amount` 150.00 e o CEP "01310100 " com o espaço.
- **AC-2:** os dois cartões voltam com `length() == 16` e iguais caractere a caractere.
- **AC-3:** `TimeZone.setDefault(GMT-03:00)`, restaurado em `finally`. A gravação é feita por dois caminhos: pela porta JPA e pelo evento da 004 (`AuthorizationFraudService.register`) com o mesmo timestamp em outro cartão fictício. Lido como `LocalDateTime`, o valor é 2026-03-15T14:30:05.123456 (nem 11:30:05 nem 17:30:05), com `getNano() == 123_456_000`.
- **AC-4:** 9999999999.99/9999999999.99 e conta 99999999999 aceitos e lidos exatos. Rejeitados, cada um em separado e sem linha criada: valor da transação 10000000000.00, valor aprovado 10000000000.00 e conta 100000000000.
- **AC-5:** um caso por campo obrigatório com `NULL` (os 14 da BR-3). Os casos de colunas que a entidade não aceita nula são escritos por JDBC. Outro caso tem nome, cidade e estado ausentes: aceito, com os três `NULL`.
- **AC-6:** os seis excessos (17, 5, 4, 16, 23, 10 caracteres) são rejeitados, e os seis limites (16, 4, 3, 15, 22, 9) aceitos, em chaves distintas.
- **AC-7:** "Y" e "N" aceitos; "P", "M", "y" e "X" rejeitados.
- **AC-8:** semeia "N" e grava pela porta a mesma chave com "Y". Espera `FraudRecordWriteException.isDuplicateKey()` (SQLState 23505), uma única linha e todos os campos iguais aos semeados.
- **AC-10:** `UPDATE authorization_fraud SET auth_timestamp = '...123456' WHERE ... '...123457'` por JDBC → `DuplicateKeyException` (23505); as duas linhas ficam iguais às anteriores.
- **AC-11:** duas conexões JDBC, cada uma com `autoCommit=false`. A transação A insere a chave sem confirmar. A transação B, numa *thread*, insere a mesma chave e fica bloqueada pelo índice. A confirma antes do tempo de espera de bloqueio do H2, e B termina com SQLState 23505. No fim há uma linha. Uma variante pela porta JPA usa duas *threads* com `CyclicBarrier`: uma inserção é aceita, a outra termina com `isDuplicateKey()`, e sobra uma linha.
- **AC-12:** `EncryptedFraudRecordDatabase` cria o banco cifrado e grava os quatro registros na ordem do critério. O percurso usa a mesma consulta do repositório (`ORDER BY card_number ASC, auth_timestamp DESC`) e dá exatamente a ordem 1–4 do critério. Os bytes do arquivo `.mv.db` não contêm "9999000011112222" nem "9999000011113333" em claro. O mesmo percurso no banco de teste padrão dá a mesma ordem.
- **AC-13:** lê `INFORMATION_SCHEMA.COLUMNS` de `AUTHORIZATION_FRAUD` e compara com a tabela "Estrutura final e mapeamento do legado" deste plano:
  - os mesmos 26 campos, nem um a mais nem um a menos;
  - tipo, tamanho (`CHARACTER_MAXIMUM_LENGTH`, `NUMERIC_PRECISION`/`NUMERIC_SCALE`) e `IS_NULLABLE`;
  - nos nove campos sem limite, o tamanho é o máximo do banco, sem limite declarado;
  - o `REMARKS` de cada coluna nomeia o campo do legado, o da tabela nomeia AUTHFRDS e o do índice nomeia XAUTHFRD;
  - `customer_id` 999999999 aceito e 1000000000 rejeitado.
- **AC-14:** em `INFORMATION_SCHEMA.INDEXES` e `INDEX_COLUMNS` há exatamente uma estrutura única na tabela, `PK_AUTHORIZATION_FRAUD_XAUTHFRD`, com nome que contém "XAUTHFRD" e é diferente de "XAUTHFRD" e de "CARDDEMO.XAUTHFRD". As colunas são exatamente `CARD_NUMBER` (`ASC`, posição 1) e `AUTH_TIMESTAMP` (`DESC`, posição 2), e não há outra constraint `PRIMARY KEY`/`UNIQUE`. Uma inserção repetida é rejeitada, ou seja, o índice está ativo. A mesma inspeção é feita no banco cifrado.
- **AC-15:**
  - Pela marcação (D-13), `FraudMarkingService.mark` com `action` "F" e "R", cartão 9999000011112222, "260315", "143005123" e "143005124" → "Y" e "N".
  - Pela porta, nas chaves .123456 e .123457, `auth_fraud` "X", "F", "R", "" e nulo são rejeitados, sem linha criada.
- **AC-16:**
  - "TRM001"/"A123" e "TRM0012345"/"A12345" voltam inteiros.
  - Sem os dois, eles ficam `NULL`.
  - Escrito por JDBC, com as colunas novas.
- **AC-17:**
  - Evento da 004 na chave .123456 com "TRM001"/"A123", depois com "TRM0012345"/"A12345" em outra chave e depois sem os dois → valores inteiros ou `NULL`, sem nenhum `error_log`.
  - Pedido da 005 com os mesmos casos (chaves de D-13) → resultado `ADDED` ("ADD SUCCESS") e os mesmos valores gravados.
  - Registro semeado com "OLD001"/"R001" e evento repetido com "TRM001"/"A123": os dois campos não mudam; só o indicador e a data mudam.
- **AC-18:** os sete valores maiores que o legado voltam inteiros.
- **AC-19:**
  - Os quatro registros de AC-12 são semeados por JDBC.
  - `POST` com o token do sistema de Gestão de fraude → 200 com exatamente 3 registros na ordem .123457, .123456 e 2026-03-14 09:00:00.000000, cada um com os 26 campos.
  - O cartão 9999000011113333 → só o seu registro.
  - A tabela fica idêntica depois das consultas.
- **AC-21:**
  - " 999900001111222" → só o registro dele (o de "0000000011112222" não vem).
  - Sem `card_number`, corpo vazio, "999900001111222" e "99990000111122223" → 422 `invalid_card_number` sem `records`.
- **AC-22:** sem cabeçalho e com token inválido → 401; com o token do analista sem o escopo → 403. Isso vale na primeira página e na continuação (com `after_auth_timestamp`), sempre sem `records`.
- **AC-23:** 7 registros semeados. A primeira página traz 5, do mais recente ao mais antigo. A continuação com o `auth_timestamp` do 5º traz 2. A continuação com o do 7º traz `[]`. A união das páginas é igual aos 7, sem repetição.
- **AC-24:** a continuação a partir de 2026-03-14T09:00:00.000000Z do cartão 9999000011112222 dá `[]`; o registro de 9999000011113333 não vem.
- **AC-25:** 106 registros semeados em lote. O teste percorre as páginas até a vazia: são 22 páginas com dados (21 de 5 e uma de 1) seguidas de uma vazia. Os 106 vêm uma única vez, em ordem estritamente decrescente.

## Risks
- **Suposições de `stories.md`:** não há nenhuma pendente de aprovação. Cada valor das *story cards* cita um elemento da spec ou uma decisão. "Who may do it" da US-1 está respondido por DEC-0161.
- **A chave deixa de ser uma constraint `PRIMARY KEY` (D-2):** ferramentas que esperam uma PK (replicação lógica do PostgreSQL, alguns ETL e a projeção DDL de `contracts.yaml`, que marca a chave como `primary_key`) podem não reconhecer o índice único como chave — mitigation: as colunas são `NOT NULL` e o índice é único; o comentário de `contracts.yaml` e da migração registram a troca. Se uma ferramenta exigir PK, `REPLICA IDENTITY USING INDEX pk_authorization_fraud_xauthfrd` atende no PostgreSQL.
- **Migração no PostgreSQL com dados:** o `CREATE UNIQUE INDEX` bloqueia a escrita na tabela durante a criação — mitigation: a V4 roda numa transação do Flyway, sem janela sem unicidade. Aplicar na janela de implantação, com a tabela ainda pequena.
- **Campos sem limite (D-3):** um valor muito longo é aceito e devolvido inteiro pela consulta, e rotinas que esperam o tamanho do legado podem receber valores mais longos (NFR-6) — mitigation: divergência aceita (DEC-0151, DEC-0157); o tamanho do corpo do evento e do pedido continua limitado pela infraestrutura de entrada.
- **Ordem entre cartões no PostgreSQL:** a ordem de textos depende do *collation* do banco. Para cartões só de dígitos, todos os *collations* coincidem com a ordem numérica (AC-12). Um cartão com espaço ou letras pode ficar em outra posição relativa — mitigation: a consulta é sempre de um único cartão (igualdade exata), e a ordem dentro do cartão é só pelo timestamp. Se a ordem entre cartões precisar ser exata em PostgreSQL, criar o banco com `LC_COLLATE=C`.
- **Cifra em repouso (D-7)** depende da infraestrutura do PostgreSQL de produção. O teste prova a propriedade com a cifra de arquivo do H2, não com o mecanismo de produção — mitigation: checklist de implantação (volume ou TDE cifrado, TLS obrigatório na rota). O número do cartão volta em claro na resposta da consulta, como o critério exige, e só por TLS.
- **Hibernate com `java_time_use_direct_jdbc` (D-8):** muda o *binding* de todos os `LocalDateTime` do sistema (tabelas da 001 a 003 também) — mitigation: a tarefa T-04 roda a suíte inteira; tanto o H2 2.x quanto o driver PostgreSQL 42 aceitam `LocalDateTime` em `setObject`/`getObject`.
- **Testes que passam desde o início:** AC-1 a AC-11, AC-15 e AC-18 verificam regras que a tabela da 004 já impõe, então a regra "falhar primeiro" da constituição só vale para os demais (Constitution compliance) — mitigation: eles protegem a migração V4 (a troca da PK pelo índice e a remoção dos limites) contra regressões.
- **Dados de teste de AC-15 e AC-17 pela 005 (D-13):** a chave da marcação é .123000/.124000, não .123456/.123457 como no texto dos critérios — mitigation: as partes de armazenamento e do evento da 004 usam as chaves exatas; a diferença fica registrada aqui para a revisão. Se a área quiser a chave literal, a mudança é da 005 (microssegundos no pedido), fora deste escopo.
- **Concorrência de AC-11 no H2:** a transação B espera o bloqueio do índice e, se A demorar mais que o tempo de espera do H2, termina com erro de bloqueio, não de unicidade — mitigation: A confirma logo depois de B começar a esperar, bem abaixo do limite; o teste aceita só 23505 e falha com mensagem clara em qualquer outro estado.
- **Consulta por POST (D-5):** foge do padrão `GET` de leitura, e a equipe da Gestão de fraude precisa saber disso — mitigation: o contrato (OpenAPI projetado de `contracts.yaml`) documenta a operação.
- **Página fixa de 5 (DEC-0160):** um cartão com muitas autorizações exige muitas chamadas (AC-25) — mitigation: decisão de negócio aceita; a continuação por chave mantém cada chamada barata (índice, sem `OFFSET`).
- **Configuração do provedor de identidade:** o escopo `fraud-record-query` precisa ser criado no provedor corporativo e dado só ao sistema de Gestão de fraude — mitigation: incluir no checklist de implantação; o escopo fica numa constante em `SecurityConfig`.
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic) — mitigation: D-1 e D-10; pedir a revisão da constituição.
