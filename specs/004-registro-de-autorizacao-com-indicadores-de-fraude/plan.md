# Plan: Registro de autorização com indicadores de fraude

- **Feature:** 004-registro-de-autorizacao-com-indicadores-de-fraude
- **Spec:** specs/004-registro-de-autorizacao-com-indicadores-de-fraude/spec.md

## Technical summary
A funcionalidade muda só o componente `api` (Java 21, Spring Boot, JPA, Flyway); o componente `web` não é afetado, porque a spec não tem tela nem consulta. O evento de EXT-1 chega como objeto JSON numa fila própria (EVT-1), lido por um adaptador JMS que só existe com `authorization.receiver-enabled=true`, como os da 001 e da 002, e que entrega o corpo a uma unidade nova, `AuthorizationFraudService.register(String)`. Essa unidade normaliza e valida o evento sem tocar no banco (`FraudEventNormalizer`, com o timestamp em `AuthTimestampParser`), pela ordem do UC-1; na primeira regra violada, grava um único aviso A006 no Registro de erro, com a mensagem da regra e a chave do evento (cartão e timestamp como recebidos), e termina. Sem rejeição, tenta inserir o Registro de fraude na tabela nova `authorization_fraud` (chave primária composta `card_number`, `auth_timestamp`); se a chave já existe, atualiza só `auth_fraud` e `fraud_report_date`, como o fallback do legado (SQLCODE 803 → UPDATE); qualquer falha técnica vira um único erro crítico D001, sem nada criado ou alterado. A data de relato vem de um `Clock` do sistema, o que permite fixá-la nos testes.

## Constitution compliance
- [x] Spec approved and with no open questions — gate `spec` aprovado; Q-1 a Q-11 respondidas (DEC-0132 a DEC-0142); "who may do it" respondido em DEC-0143 e DEC-0144.
- [x] Every AC has a test strategy (table below)
- [x] No new dependency, or justified in Decisions — nenhuma dependência nova: JSON com o Jackson do `spring-boot-starter-web`, JMS com `spring-jms` e `jakarta.jms-api` já no `pom.xml`.
- [ ] Monetary values in cents — não atendido: a spec exige decimal exato com duas casas (NFR-1, BR-7, DEC-0048); segue-se o `BigDecimal` escala 2 e `numeric(12,2)` já usados na 001 a 003; ver D-3.
- [ ] Inputs validated by Pydantic; correct HTTP status codes — não se aplica: o componente é Java e a entrada é um evento de fila, sem resposta ao remetente (DEC-0142); toda entrada é validada pelo `FraudEventNormalizer` antes de qualquer gravação (NFR-3, BR-12); não há status HTTP; ver D-1 e D-2.
- Stack da constituição (Python, FastAPI, pytest; nomes de domínio em português): não atendido; segue-se o componente `api` declarado em `context.md` (Java Spring Boot, `mvn -q test`) e a convenção de nomes em inglês do código existente; ver D-1 e Riscos.
- Segurança (nenhum dado real): os testes usam só cartões fictícios (prefixo 9999) e contas e clientes inventados.
- Simplicidade: só o que a spec pede; consulta, exclusão, expurgo, resposta S/F ao remetente, uso na decisão (5100/5200) e mudanças nas funcionalidades 001 a 003 ficam fora (Out of scope).

## Affected components
Todos os arquivos são do componente **api**, com o caminho completo a partir da raiz do repositório. O componente **web** não é afetado. Mudança de arquitetura: uma relação nova de entrada, EXT-1 → `api` por uma fila própria (EVT-1), no mesmo broker e na mesma camada de adaptadores `messaging/` da 001 e da 002; nenhum componente novo e nenhuma relação que cruze camadas. A tabela nova `authorization_fraud` fica no banco relacional existente (`relational-db`).

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/main/resources/db/migration/V3__Create_authorization_fraud_table.sql` | Novo: tabela `authorization_fraud` (ENT-1) com chave primária composta nomeada `pk_authorization_fraud_xauthfrd` (equivalente rastreável do índice único XAUTHFRD, DEC-0050) e restrições de domínio (`match_status`/`auth_fraud` em Y/N, faixas de conta, cliente e modo de entrada, valores não negativos) |
| api | `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java` | Novo: entidade JPA do Registro de fraude; só `authFraud` e `fraudReportDate` são atualizáveis (`updatable = false` nos demais, BR-13, BR-14) |
| api | `api/src/main/java/com/example/demo/entity/AuthorizationFraudId.java` | Novo: chave composta (`cardNumber`, `authTimestamp`) para `@IdClass` |
| api | `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java` | Novo: repositório JPA com a atualização em lote só do indicador e da data de relato pela chave exata |
| api | `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java` | Novo: porta da gravação (`insert`, `updateFraudIndicator`), para o substituto que falha nos testes (suposição aprovada de `stories.md`) |
| api | `api/src/main/java/com/example/demo/service/FraudRecordWriteException.java` | Novo: falha de gravação com SQLState, código do banco e indicador de chave duplicada |
| api | `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java` | Novo: adaptador JPA da porta; insere com `persist` + `flush` em transação própria (nunca `save`, que mesclaria o registro inteiro); chave duplicada é SQLState 23505 |
| api | `api/src/main/java/com/example/demo/enums/FraudRejectionRule.java` | Novo: catálogo das regras de rejeição, na ordem de avaliação, com a mensagem (até 50 caracteres) e o campo |
| api | `api/src/main/java/com/example/demo/service/AuthTimestampParser.java` | Novo: leitura do timestamp (ISO 8601 ou Unix em microssegundos) para UTC com 6 dígitos de fração (BR-3) |
| api | `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java` | Novo: o evento já normalizado, pronto para gravar |
| api | `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java` | Novo: leitura do JSON (decimais exatos) e todas as normalizações e validações de BR-2 a BR-10, na ordem do UC-1; devolve o evento normalizado ou a primeira regra violada, com a chave do evento |
| api | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | Novo: unidade de um evento: rejeição (A006), inserção, atualização por chave existente (BR-13), falha técnica (D001), data de relato pelo `Clock` |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novos códigos A006 "FRAUD EVENT REJECTED" (WARNING, APP) e D001 "FRAUD RECORD WRITE FAILED" (CRITICAL, DB) |
| api | `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java` | Novo subsistema `DB` (banco relacional), para D001 |
| api | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Nova sobrecarga `record(location, eventKey, message, errorCode1, errorCode2)` com a mensagem informada (truncada em 50); as existentes não mudam |
| api | `api/src/main/java/com/example/demo/config/ClockConfig.java` | Novo: bean `Clock` do sistema (fuso padrão da JVM) para a data de relato |
| api | `api/src/main/java/com/example/demo/messaging/JmsFraudEventListener.java` | Novo: adaptador JMS de EVT-1 (contêiner de listener próprio, confirmação automática, sem reentrega), só com `authorization.receiver-enabled=true` |
| api | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Nova propriedade `fraudEventQueue` (padrão `AUTH.FRAUD.EVENT`) |
| api | `api/src/main/resources/application.properties` | `authorization.fraud-event-queue=AUTH.FRAUD.EVENT` |
| api | `api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java` | Novo: testes de aceitação AC-1 a AC-34 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationFraudStore.java` | Novo: substituto da porta que delega ao adaptador JPA e pode falhar na próxima inserção ou atualização, ou simular a corrida de inserção |
| api | `api/src/test/java/com/example/demo/authorization/support/MutableClock.java` | Novo: relógio fixável para a data corrente do sistema |

Reaproveitado sem mudança: `api/src/main/java/com/example/demo/entity/ErrorLog.java`, `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java`, a migração `V2__Create_error_log_table.sql` e o padrão de adaptador JMS condicionado de `api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java`. Nenhum teste de outra funcionalidade muda ou quebra: a tabela, os códigos, o subsistema, a sobrecarga e o bean `Clock` são acréscimos (não há pré-requisito P-n).

## Contracts
Forma técnica completa em `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/contracts.yaml`. Não há API exposta nem consumida.

| Tipo | Id | Direção / contraparte | Canal ou tabela | Conteúdo | Erros |
| --- | --- | --- | --- | --- | --- |
| Evento | EVT-1 | consumido / EXT-1 | Fila `authorization.fraud-event-queue` (padrão `AUTH.FRAUD.EVENT`) | `FraudAuthorizationEvent` (objeto JSON, UTF-8) | sem resposta ao remetente; rejeição → aviso A006; falha de gravação → erro crítico D001 |
| Tabela | ENT-1 | gravada (nova, V3) | `authorization_fraud` | Registro de fraude, chave (`card_number`, `auth_timestamp`) | — |
| Tabela | ENT-2 | gravada (existente, V2, sem mudança de esquema) | `error_log` | um registro por evento rejeitado ou com falha de gravação | — |

## Data model
- **`authorization_fraud`** (nova, `V3__Create_authorization_fraud_table.sql`, sintaxe aceita pelo H2 e pelo PostgreSQL):
  - Chave primária `pk_authorization_fraud_xauthfrd (card_number, auth_timestamp)`: `card_number char(16)`, `auth_timestamp timestamp(6)` com o valor UTC (sem fuso, sem arredondamento; `LocalDateTime` truncado em microssegundos).
  - Tamanho fixo (BR-4): `auth_type char(4) not null`, `merchant_id char(15) not null`, `merchant_zip char(9) not null`, `transaction_id char(15) not null`, `card_expiry_date char(4)` e `acquirer_country_code char(3)` (opcionais: nulos continuam nulos).
  - `merchant_name varchar(22)` (BR-5, espaços preservados).
  - Como recebidos (BR-6, DEC-0139): `message_type`, `message_source`, `processing_code`, `merchant_category_code`, `merchant_city`, `merchant_state`, `auth_response_code` em `varchar(500)` (mesmo tamanho dos campos como recebidos de `pending_authorization_detail`); `pos_entry_mode smallint` com `CHECK` de -32768 a 32767 (o próprio tipo).
  - `transaction_amount numeric(12,2) not null`, `approved_amount numeric(12,2) not null` (legado S9(10)V99; `CHECK` ≥ 0).
  - `match_status char(1) not null`, `auth_fraud char(1) not null`, ambos com `CHECK IN ('Y','N')`; `fraud_report_date date not null`.
  - `account_id bigint not null` (`CHECK` 0 a 99999999999), `customer_id bigint not null` (`CHECK` 0 a 999999999).
- **`error_log`** (sem migração): códigos novos no catálogo `ErrorLocation`, que cabem nas colunas existentes:
  - A006 `WARNING`/`APP`, mensagem do catálogo "FRAUD EVENT REJECTED", substituída na gravação pela mensagem da regra violada; `error_code_1` = nome do campo do evento (ex.: `approved_amount`).
  - D001 `CRITICAL`/`DB`, mensagem "FRAUD RECORD INSERT FAILED" ou "FRAUD RECORD UPDATE FAILED"; `error_code_1` = SQLState (ou `JPA` sem SQLState, como em `JpaAuthorizationStoreAccess`), `error_code_2` = código do banco.
  - `event_key` = `<cartão como recebido>|<timestamp como recebido>` (ausente ou nulo = vazio; número Unix = seus dígitos; corpo que não é objeto JSON = vazio).
  - `program_id`/`transaction_id` continuam os de `ErrorLogService` (`COPAUA0C`/`CP00`); a origem é identificada pelo código de localização.
- **`FraudRejectionRule`** (ordem de avaliação = ordem do UC-1; a primeira violada é a registrada, BR-12):

  | Regra | Campo | Mensagem |
  | --- | --- | --- |
  | `CARD_NUMBER_MISSING` | `card_number` | BR-2 CARD NUMBER MISSING |
  | `AUTH_TIMESTAMP_MISSING` | `auth_timestamp` | BR-2 AUTH TIMESTAMP MISSING |
  | `CARD_NUMBER_LENGTH` | `card_number` | BR-2 CARD NUMBER NOT 16 CHARACTERS |
  | `AUTH_TIMESTAMP_NOT_UTC` | `auth_timestamp` | BR-3 AUTH TIMESTAMP OFFSET NOT UTC |
  | `AUTH_TIMESTAMP_INVALID` | `auth_timestamp` | BR-3 AUTH TIMESTAMP INVALID DATE OR TIME |
  | `TRANSACTION_ID_MISSING` | `transaction_id` | BR-4 TRANSACTION ID MISSING |
  | `TRANSACTION_AMOUNT_INVALID` | `transaction_amount` | BR-7 TRANSACTION AMT NEGATIVE OR NOT NUMERIC |
  | `TRANSACTION_AMOUNT_ZERO` | `transaction_amount` | BR-7 TRANSACTION AMT ZERO |
  | `APPROVED_AMOUNT_INVALID` | `approved_amount` | BR-7 APPROVED AMT MISSING NEGATIVE OR NOT NUMERIC |
  | `APPROVED_AMOUNT_EXCEEDS` | `approved_amount` | BR-7 APPROVED AMT EXCEEDS TRANSACTION AMT |
  | `ACCOUNT_ID_MISSING` | `account_id` | BR-8 ACCOUNT ID MISSING OR WITHOUT DIGITS |
  | `ACCOUNT_ID_NEGATIVE` | `account_id` | BR-8 ACCOUNT ID NEGATIVE |
  | `ACCOUNT_ID_TOO_LARGE` | `account_id` | BR-8 ACCOUNT ID ABOVE 11 DIGITS |
  | `CUSTOMER_ID_MISSING` | `customer_id` | BR-8 CUSTOMER ID MISSING OR WITHOUT DIGITS |
  | `CUSTOMER_ID_NEGATIVE` | `customer_id` | BR-8 CUSTOMER ID NEGATIVE |
  | `CUSTOMER_ID_TOO_LARGE` | `customer_id` | BR-8 CUSTOMER ID ABOVE 9 DIGITS |
  | `POS_ENTRY_MODE_INVALID` | `pos_entry_mode` | BR-6 POS ENTRY MODE OUT OF RANGE OR NOT NUMERIC |

## Decisions
- **D-1** Stack e convenções do componente `api` (Java 21, Spring Boot, JUnit 5, AssertJ, nomes em inglês, camadas do `api/archetype.md` mais `messaging/` da 001) — reason: é o componente declarado em `context.md` e o código entregue de 001 a 003; a constituição descreve Python/FastAPI, que não existe neste repositório — rejected alternative: serviço Python ao lado.
- **D-2** Canal de EVT-1: fila própria no broker da 001/002, corpo JSON, sem resposta, adaptador `JmsFraudEventListener` com confirmação automática e sem reentrega (nada é tentado de novo, BR-12, NFR-4) — reason: EXT-1 "nos chama" e nada volta a ele (DEC-0142); a spec distingue texto e número, ausente e nulo (AC-15, AC-6, AC-19), o que pede um formato tipado como JSON; a fila mantém o padrão de entrada do sistema — rejected alternative: endpoint HTTP, que sempre devolve um status ao remetente (fora do escopo) e exigiria dependência nova de OAuth2; texto delimitado da 001, que não distingue texto de número nem ausente de nulo.
- **D-3** Valores em `BigDecimal` lidos sem ponto flutuante (leitor JSON com `USE_BIG_DECIMAL_FOR_FLOATS` e `USE_BIG_INTEGER_FOR_INTS`, só neste leitor), arredondados com `setScale(2, HALF_UP)`; o sinal é verificado no valor recebido e o zero e a comparação aprovado ≤ transação nos valores já arredondados (BR-7, DEC-0133); colunas `numeric(12,2)` — reason: NFR-1, DEC-0048 e o padrão da 001 — rejected alternative: centavos inteiros da constituição.
- **D-4** Leitura tolerante do evento: o contrato dá o tipo canônico de cada campo, e o normalizador aceita também as formas citadas pela spec (conta, cliente, valores e modo de entrada como texto; timestamp como número). O valor de um campo como recebido (BR-6) é o texto do valor JSON (texto sem `trim`; número ou booleano pelo seu texto). Um corpo que não é objeto JSON é tratado como evento sem cartão e sem timestamp: rejeitado por `CARD_NUMBER_MISSING` — reason: CLM-1011 e CLM-1013 dizem que os dados chegam sem padronização; nenhuma forma da spec é perdida — rejected alternative: validar o evento contra o JSON Schema, que rejeitaria entradas que a spec manda normalizar.
- **D-5** Timestamp (BR-3): número inteiro JSON ou texto só de dígitos = Unix em microssegundos (`Instant` em UTC); texto ISO 8601 `AAAA-MM-DD[T| ]HH:MM:SS[.f…][Z|±HH:MM]`, com resolução estrita (`ResolverStyle.STRICT`, segundo 60 inválido); sem deslocamento, `Z`, `+00:00` ou `-00:00` = UTC; outro deslocamento → `AUTH_TIMESTAMP_NOT_UTC`; fração: 6 primeiros dígitos, completados com zeros à direita; ano fora de 0000–9999 ou qualquer outro formato → `AUTH_TIMESTAMP_INVALID`; ausente, nulo ou só espaços → `AUTH_TIMESTAMP_MISSING` — reason: AC-3 a AC-6, AC-20, AC-21 e os exemplos sem zona de AC-1 e AC-21 — rejected alternative: `Instant.parse`/`OffsetDateTime.parse`, que exigem zona, aceitam qualquer deslocamento e o converteriam para UTC (contraria DEC-0134).
- **D-6** Textos (BR-4, BR-5): completar ou truncar por caracteres; nulo ou ausente vira espaços em `auth_type`, `merchant_id` e `merchant_zip`, e continua nulo em `card_expiry_date`, `acquirer_country_code` e `merchant_name` (atributos opcionais sem regra de nulo); `transaction_id` vazio inclui o texto só de espaços (mesma convenção de "ausente" da 001, D-6 da 001); o cartão é contado em caracteres, sem exigir dígitos (AC-31 só fixa o tamanho) — reason: BR-4, BR-5, AC-8 a AC-12, AC-27, AC-32 — rejected alternative: completar com espaços também os opcionais nulos, que a spec não pede.
- **D-7** Conta e cliente (BR-8, DEC-0132): número JSON → sinal negativo rejeita, parte decimal descartada (`RoundingMode.DOWN`); texto → um `-` antes do primeiro dígito rejeita (negativo), o texto é cortado no primeiro ponto decimal e dele ficam só os dígitos (sem dígito → `*_MISSING`), zeros à esquerda não preservados; o limite é sobre o valor (acima de 99999999999 ou 999999999 → `*_TOO_LARGE`) — reason: AC-15, AC-23, AC-24 — rejected alternative: limitar a quantidade de caracteres, que rejeitaria "000000000000123".
- **D-8** Modo de entrada (BR-6): número inteiro JSON ou texto de inteiro (`^[+-]?[0-9]+$`) de -32768 a 32767 → registrado como recebido; fora da faixa, com parte decimal ou outro texto → `POS_ENTRY_MODE_INVALID`; ausente, nulo ou vazio → nulo (opcional) — reason: AC-13, AC-33 — rejected alternative: verificar a tabela de 7 valores, fora do escopo.
- **D-9** Indicadores (BR-9, BR-10): comparação exata, sem `trim` nem caixa, do texto do valor com as listas da spec; qualquer outro valor → "N" — reason: AC-16, AC-17, NFR-6 — rejected alternative: comparação sem caixa, que transformaria "True" ou "Yes" em "Y" sem a spec pedir.
- **D-10** Gravação (BR-1, BR-13, NFR-4): como o legado (CLM-0509), primeiro `INSERT` em transação própria; chave duplicada (SQLState 23505, também quando outro evento da mesma chave acabou de inserir) → `UPDATE authorization_fraud SET auth_fraud, fraud_report_date WHERE card_number = ? AND auth_timestamp = ?` em outra transação; cada evento faz no máximo uma inserção e uma atualização, sem repetir operação — reason: a unicidade fica no próprio banco (NFR-1) e a corrida entre dois eventos termina num só registro sem nova tentativa (NFR-4) — rejected alternative: `save` do Spring Data, que mescla o registro inteiro (contraria BR-13); "consultar e depois inserir", que não resolve a corrida.
- **D-11** Falha técnica (BR-15): qualquer exceção na inserção que não seja chave duplicada, ou na atualização (inclusive nenhuma linha afetada), desfaz a transação e grava um único D001 com a chave do evento; o serviço nunca propaga a exceção ao adaptador (sem reentrega) — reason: AC-7, BR-15, DEC-0137 — rejected alternative: deixar a exceção voltar ao broker, que reentregaria o evento.
- **D-12** Data de relato: `LocalDate.now(clock)` com o bean `Clock` do sistema (fuso padrão da JVM), gravada na inserção e na atualização; a data do evento não é lida (BR-11, DEC-0135) — reason: "data corrente do sistema" e a necessidade de fixá-la nos testes (AC-18, AC-29, AC-30) — rejected alternative: `CURRENT_DATE` do banco, que não pode ser fixada no H2 dos testes.
- **D-13** Criptografia do número do cartão em repouso e em trânsito (NFR-3, DEC-0051) e o acesso só dos sistemas a montante autenticados pelo provedor de identidade corporativo (DEC-0080, DEC-0143, DEC-0144) ficam na infraestrutura (criptografia do banco, TLS, autenticação e autorização no broker da fila), como na 001 (D-12 da 001); o log da aplicação mostra só os 4 últimos caracteres da chave do evento (`ErrorLogService.mask`) — reason: nenhum critério pede operação de acesso; cifrar a coluna da chave primária impediria a busca exata por chave — rejected alternative: criptografia por coluna na aplicação.
- **D-14** Os testes simulam a falha de gravação e a corrida de inserção com o substituto `FakeAuthorizationFraudStore` (`@Primary`), que delega ao adaptador JPA real — reason: suposição aprovada em `stories.md` (US-1, "What the tests need") — rejected alternative: derrubar o banco H2 no meio do teste.

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java`, com `// Feature: 004-registro-de-autorizacao-com-indicadores-de-fraude` na primeira linha e o slug no Javadoc da classe. Spring Boot + H2 (migrações Flyway), perfil `test`, `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` (sem mudança) e de uma configuração própria com `MutableClock` e `FakeAuthorizationFraudStore` como `@Primary`. Cada teste entrega o corpo JSON a `AuthorizationFraudService.register(String)` e observa só as tabelas `authorization_fraud` e `error_log` por JDBC (limpas antes de cada teste). Evento base de AC-1 (cartão fictício 9999000011112222, timestamp 2026-03-15 14:30:05.123456, 150.00/150.00, conta 12345678901, cliente 123456789, ID "TX0000000000001"); cada caso varia só o campo testado, com timestamps distintos quando o mesmo teste grava vários registros. Toda rejeição verifica: nenhuma linha criada ou alterada em `authorization_fraud`, exatamente uma linha em `error_log`, A006 `WARNING`/`APP`, a mensagem da regra do "Data model" e, quando o critério pede, a chave do evento.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac1_evento_valido_cria_um_registro_de_fraude_normalizado_sem_erro | Integração |
| AC-2 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac2_timestamp_um_microssegundo_depois_cria_segundo_registro | Integração |
| AC-3 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac3_iso_com_milissegundos_completa_a_fracao_com_zeros | Integração |
| AC-4 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac4_fracao_com_sete_digitos_descarta_alem_do_sexto_sem_arredondar | Integração |
| AC-5 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac5_iso_sem_fracao_registra_microssegundos_zero | Integração |
| AC-6 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac6_unix_em_microssegundos_registrado_em_utc | Integração |
| AC-7 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac7_falha_tecnica_na_insercao_nada_criado_e_um_erro_critico_proprio | Integração |
| AC-7 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac7_falha_tecnica_na_atualizacao_nada_alterado_e_um_erro_critico_proprio | Integração |
| AC-8 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac8_tipo_de_autorizacao_completado_ou_truncado_em_4 | Integração |
| AC-9 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac9_id_do_comerciante_sempre_com_15_caracteres | Integração |
| AC-10 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac10_id_da_transacao_completado_ou_truncado_em_15 | Integração |
| AC-11 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac11_cep_completado_ou_truncado_em_9_sem_validar_formato | Integração |
| AC-12 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac12_nome_do_comerciante_truncado_em_22_preservando_espacos | Integração |
| AC-13 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac13_validade_pais_estado_modo_e_codigo_de_resposta_como_recebidos | Integração |
| AC-14 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac14_valores_arredondados_half_up_para_o_centavo | Integração |
| AC-15 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac15_conta_e_cliente_limpos_para_inteiro | Integração |
| AC-16 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac16_indicador_de_fraude_normalizado_para_y_ou_n | Integração |
| AC-17 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac17_status_de_correspondencia_normalizado_para_y_ou_n | Integração |
| AC-18 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac18_data_de_relato_e_sempre_a_data_do_sistema | Integração |
| AC-19 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac19_cartao_ausente_ou_nulo_rejeita_com_um_aviso_sem_outras_validacoes | Integração |
| AC-20 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac20_timestamp_ausente_ou_nulo_rejeita_sem_usar_o_relogio | Integração |
| AC-21 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac21_timestamp_inexistente_ou_com_deslocamento_rejeita | Integração |
| AC-22 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac22_aprovado_arredondado_acima_da_transacao_rejeita | Integração |
| AC-23 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac23_conta_invalida_rejeita_e_99999999999_aceita | Integração |
| AC-24 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac24_cliente_invalido_rejeita_e_999999999_aceito | Integração |
| AC-25 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac25_valores_negativos_nao_numericos_ou_aprovado_ausente_rejeitam | Integração |
| AC-26 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac26_transacao_zero_rejeita_e_aprovado_zero_aceito | Integração |
| AC-27 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac27_id_da_transacao_ausente_nulo_ou_vazio_rejeita | Integração |
| AC-28 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac28_evento_repetido_invalido_nao_altera_o_registro_existente | Integração |
| AC-29 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac29_evento_repetido_atualiza_so_indicador_e_data_de_relato | Integração |
| AC-29 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac29_corrida_de_insercao_na_mesma_chave_termina_com_um_registro | Integração |
| AC-30 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac30_evento_repetido_com_r_passa_o_indicador_para_n | Integração |
| AC-31 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac31_cartao_com_tamanho_diferente_de_16_rejeita | Integração |
| AC-32 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac32_validade_e_pais_completados_ou_truncados | Integração |
| AC-33 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac33_modo_de_entrada_fora_da_faixa_ou_nao_numerico_rejeita | Integração |
| AC-34 | api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java::test_ac34_campos_sem_regra_registrados_como_recebidos | Integração |

O que alguns testes verificam além do registro:
- AC-1: todas as 24 colunas de `authorization_fraud` (inclusive `auth_type` "····", `merchant_id` de 15 espaços, `merchant_zip` de 9 espaços quando nulos, `match_status`/`auth_fraud` "N" quando ausentes, `fraud_report_date` = data do `MutableClock`), e `error_log` vazio.
- AC-2, AC-28: a linha anterior comparada coluna a coluna antes e depois.
- AC-7: `FakeAuthorizationFraudStore` falha na próxima inserção (chave sem registro) ou na próxima atualização (registro de AC-1 existente); nenhuma linha criada ou alterada; um único D001 `CRITICAL`/`DB` com a chave `9999000011112222|<timestamp como recebido>`, com código diferente de A006.
- AC-19: cartão ausente e nulo com o valor aprovado também acima do valor da transação: a mensagem é a de `CARD_NUMBER_MISSING` (nenhuma outra validação), chave `|<timestamp>`.
- AC-20: nenhuma linha criada mesmo com o `MutableClock` fixado (a hora do relógio não substitui o timestamp); chave `9999000011112222|`.
- AC-29 (corrida): o substituto insere, logo antes da inserção do evento, outro registro com a mesma chave (simulando o evento concorrente já gravado); o evento termina numa atualização, com um único registro e sem erro (NFR-4).
- AC-18, AC-29, AC-30: `MutableClock` em 2026-03-15, 2026-03-20 e 2026-03-22.

## Risks
- Suposições de `stories.md`: há uma só, já aprovada (os testes simulam a falha de gravação com um armazenamento substituto que falha, D-14); não há suposição pendente de aprovação.
- O canal de EVT-1 (fila própria, JSON, nomes de campos em snake_case) é proposta do consumidor (D-2); os sistemas a montante não publicaram contrato — mitigation: o leitor é tolerante (D-4) e o formato fica isolado no `FraudEventNormalizer`; validar `contracts.yaml` com os processadores, adquirentes e bandeiras antes de ligar a fila.
- O JSON Schema projetado de `FraudAuthorizationEvent` é mais estrito que o leitor (conta, cliente, valores e modo de entrada como texto, timestamp como número são aceitos, D-4) — mitigation: as descrições dos campos documentam as formas aceitas; os testes de AC-6, AC-15, AC-25 e AC-33 fixam o comportamento.
- NFR-1 pede os tamanhos do registro do legado, mas as fontes não dão o tamanho dos campos guardados como recebidos (tipo e origem da mensagem, código de processamento, MCC, cidade, estado, código de resposta); eles ficam em `varchar(500)`, e um valor maior faria a gravação falhar (D001) — mitigation: mesmo limite já usado em `pending_authorization_detail`; ajustar a coluna, numa migração própria, se o esquema do legado for obtido.
- Valor da transação ou aprovado acima de 9999999999.99 não cabe em `numeric(12,2)` (tamanho do legado) e vira falha de gravação D001, não rejeição A006; a spec não dá limite superior — mitigation: registrado no erro crítico com o SQLState; levar à spec se acontecer.
- A data de relato usa o fuso padrão da JVM (D-12); um servidor em UTC e outro em horário de Brasília dariam datas diferentes perto da meia-noite — mitigation: fixar o fuso da JVM na implantação (`-Duser.timezone`).
- A corrida de inserção é testada de forma determinística pelo substituto, não com duas transações reais simultâneas no PostgreSQL (D-10, D-14) — mitigation: a detecção usa o SQLState 23505, comum a H2 e PostgreSQL; repetir o cenário no PostgreSQL antes da implantação.
- Cada evento repetido gera uma violação de chave primária registrada no log do servidor do banco (inserção primeiro, D-10) — mitigation: comportamento igual ao legado; filtrar o SQLState 23505 da tabela `authorization_fraud` nos alertas do banco.
- Criptografia do cartão (no Registro de fraude e em `error_log.event_key`) e autenticação dos remetentes pelo provedor de identidade dependem da infraestrutura (D-13) e não têm teste aqui — mitigation: checklist de implantação; o cartão não aparece em claro nos logs da aplicação.
- `error_log.program_id`/`transaction_id` continuam `COPAUA0C`/`CP00` também para A006 e D001 (ENT-2 não tem esses atributos) — mitigation: a origem é identificada pelo código de localização.
- Constituição desatualizada para este projeto (stack, centavos, Pydantic, status HTTP) — mitigation: D-1 e D-3; pedir a revisão da constituição.
