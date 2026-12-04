# Plan: Marcação e remoção de fraude em autorização

- **Feature:** 005-marcacao-e-remocao-de-fraude-em-autorizacao
- **Spec:** specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/spec.md

## Technical summary
A funcionalidade muda só o componente `api` (Java 21, Spring Boot, JPA); o componente `web` não é afetado (a tela de detalhe está fora do escopo). A Gestão de fraude (EXT-1) chama uma operação HTTP síncrona nova, `POST /api/fraud-markings` (API-1), protegida pelo Spring Security como *resource server* JWT do provedor de identidade corporativo e restrita ao escopo `fraud-marking` (BR-13). O controlador entrega o corpo cru a `FraudMarkingService.mark(String)`. O `FraudMarkingRequestValidator` lê o JSON com decimais exatos, determina a ação efetiva (BR-1) e valida e normaliza o pedido sem tocar no banco (BR-3, BR-5, BR-10), na ordem do UC-1. As regras dos demais dados da autorização são as da 004, extraídas de `FraudEventNormalizer` para um componente compartilhado, `AuthorizationDataNormalizer`, sem mudar o comportamento da 004. Sem recusa, o serviço reaproveita a porta da 004 (`AuthorizationFraudStore`): primeiro a inserção completa e, se a chave já existe, a atualização só do indicador e da data de relato. A resposta traz o status S/F, a mensagem padronizada (com o literal "DB2" e o código de 6 posições, BR-9) e o objeto JSON recebido, sem alteração. Só as falhas de sistema deixam um erro crítico novo, D002, no Registro de erro.

## Constitution compliance
- [x] Spec approved and with no open questions — gate `spec` aprovado; Q-1 a Q-5 respondidas (DEC-0145 a DEC-0149). `stories.md` tem uma só suposição, a data do sistema fixada em 2026-03-20 nos testes, e ela já está aprovada.
- [x] Every AC has a test strategy (table below)
- [x] No new dependency, or justified in Decisions — uma dependência nova, `spring-boot-starter-oauth2-resource-server` (versão gerida pelo parent do Spring Boot), justificada em D-3; ela contraria o "DO NOT change the pom.xml" do `api/archetype.md` (ver Riscos).
- [ ] Monetary values in cents — não atendido: a spec exige decimal exato (NFR-1, DEC-0048) e o Registro de fraude da 004 já usa `numeric(12,2)` com `BigDecimal` escala 2; segue-se esse padrão (D-9).
- [ ] Inputs validated by Pydantic; correct HTTP status codes — Pydantic não se aplica (componente Java). Todo campo é validado pelo `FraudMarkingRequestValidator` antes de qualquer gravação (BR-10, NFR-3). Status HTTP: 201 criado, 200 atualizado, 422 dado inválido (como pede a constituição), 500 falha de sistema, 401 não autenticado, 403 sem permissão (D-2).
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido; segue-se o componente `api` declarado em `context.md` (Java Spring Boot, `mvn -q test`) e os nomes em inglês do código de 001 a 004 (D-1).
- Segurança: nenhum segredo ou token real no código nem nos testes. Os testes usam um decodificador de token substituto e cartões fictícios (prefixo 9999). O número do cartão não aparece em claro nos logs da aplicação (D-14).
- Simplicidade: só o que a spec pede. Fica fora: tela, histórico, exclusão, consulta, uso na decisão de autorização, nova tentativa, mudança no caminho por evento da 004 e no domínio de MATCHSTATUS (Out of scope). O código da 004 é reaproveitado (porta de gravação, regras de normalização, `Clock`, Registro de erro) em vez de duplicado.

## Affected components
Todos os arquivos são do componente **api**, com o caminho completo a partir da raiz do repositório. O componente **web** não é afetado.

**Mudança de arquitetura:** a funcionalidade cria a primeira relação HTTP de entrada, EXT-1 (Gestão de fraude) → `api`, e com ela a camada `controller/` do `api/archetype.md`, que ainda não existia no código. O componente `api.config` passa a validar os tokens do provedor de identidade corporativo, uma dependência externa nova de infraestrutura (JWKS). Nenhum componente novo e nenhuma tabela nova.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/main/java/com/example/demo/controller/FraudMarkingController.java` | Novo: `POST /api/fraud-markings`, corpo lido como `String` (sem o `ObjectMapper` da aplicação, para não perder precisão decimal), delega a `FraudMarkingService.mark` e converte o resultado em status HTTP (201, 200, 422, 500) |
| api | `api/src/main/java/com/example/demo/dto/FraudMarkingResponseDto.java` | Novo: resposta (`status`, `message`, `error_code`, `request` = objeto JSON recebido) mais o resultado interno (`@JsonIgnore`) |
| api | `api/src/main/java/com/example/demo/enums/FraudMarkingOutcome.java` | Novo: `ADDED`, `UPDATED`, `INVALID_INPUT`, `INSERT_FAILED`, `UPDATE_FAILED`, com o status S/F, o código técnico e o status HTTP |
| api | `api/src/main/java/com/example/demo/enums/FraudMarkingRejectionRule.java` | Novo: catálogo das regras de recusa, na ordem de avaliação, com o campo e o texto que vem depois de "INVALID INPUT: " |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novo código D002 "FRAUD MARK WRITE FAILED" (`CRITICAL`, `DB`); os demais não mudam |
| api | `api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java` | Novo: as regras da 004 para os demais dados da autorização, extraídas de `FraudEventNormalizer` sem mudar o comportamento: ID da transação, valores, modo de entrada, textos de tamanho fixo, nome do comerciante, campos como recebidos e status de correspondência |
| api | `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java` | Refatorado: passa a usar `AuthorizationDataNormalizer`, mantendo a ordem de avaliação e as mensagens da 004 |
| api | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | `toRecord(NormalizedFraudEventDto, LocalDate)` passa de `private` a visível no pacote, para ser reaproveitado; nada mais muda |
| api | `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java` | Novo: leitura exata do JSON, ação efetiva (BR-1), cartão, data e hora originais → AUTHTS (BR-3, século pelo `Clock`), conta e cliente (BR-5), demais dados por `AuthorizationDataNormalizer` (BR-10, BR-11); devolve o pedido normalizado (com AUTHFRAUD Y/N, BR-2) ou a primeira regra violada, sempre com o objeto recebido e a chave do erro |
| api | `api/src/main/java/com/example/demo/service/FraudMarkingService.java` | Novo: unidade de um pedido: recusa (422, sem Registro de erro), inserção (`ADD SUCCESS`), chave existente → atualização (`UPDT SUCCESS`), falha técnica → mensagem DB2 + um D002; data de relato pelo `Clock` |
| api | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | `/api/fraud-markings` exige a autoridade `SCOPE_fraud-marking` (JWT do provedor corporativo); sem sessão; respostas 401 e 403 em JSON (`Error`); as demais rotas continuam como hoje (`permitAll`) |
| api | `api/pom.xml` | Nova dependência `spring-boot-starter-oauth2-resource-server` (D-3) |
| api | `api/src/main/resources/application.properties` | `spring.security.oauth2.resourceserver.jwt.jwk-set-uri=${FRAUD_MARKING_JWK_SET_URI:...}`, com um valor padrão não resolvível (decodificador preguiçoso, nenhuma chamada na partida) |
| api | `api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java` | Novo: testes de aceitação AC-1 a AC-18 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/ScriptedFraudMarkingStore.java` | Novo: substituto da porta `AuthorizationFraudStore` que delega ao adaptador JPA real e, quando o teste manda, falha na próxima inserção ou atualização com um código e um estado dados (-911/"40001", ou sem código), executa uma ação logo antes da próxima inserção (corrida de AC-17) e conta as chamadas (nenhuma nova tentativa) |
| api | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Novo: `JwtDecoder` de teste: um token fictício com o escopo `fraud-marking`, outro autenticado sem o escopo; qualquer outro é inválido |

Reaproveitado sem mudança: `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java`, `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java`, `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java`, `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java`, `api/src/main/java/com/example/demo/service/FraudRecordWriteException.java`, `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java`, `api/src/main/java/com/example/demo/service/ErrorLogService.java` (sobrecarga com mensagem), `api/src/main/java/com/example/demo/config/ClockConfig.java` e `api/src/test/java/com/example/demo/authorization/support/MutableClock.java`.

**Impacto em funcionalidades entregues.** A extração de `AuthorizationDataNormalizer` toca código da 004 e é feita na mesma tarefa que roda os testes da 004 (`AuthorizationFraudRecordAcceptanceTest`), que não mudam. A mudança no `SecurityConfig` e a dependência nova afetam a partida do contexto de todos os testes (001 a 004, inclusive `ApplicationDefaultContextTest`). Por isso a mesma tarefa roda a suíte inteira. A spec não tem a seção "Supersedes" e não contradiz nenhum elemento de outra funcionalidade: não há pré-requisito P-n.

## Contracts
Forma técnica completa em `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/contracts.yaml`. Não há evento nem API consumida.

| Method | Route | Input | Output | Errors |
| --- | --- | --- | --- | --- |
| POST | /api/fraud-markings | `FraudMarkingRequest` (JSON; `Authorization: Bearer <JWT>` com escopo `fraud-marking`) | 201 `FraudMarkingResponse` (S, "ADD SUCCESS"); 200 `FraudMarkingResponse` (S, "UPDT SUCCESS") | 422 `invalid_input` (F, "INVALID INPUT: <regra>"); 500 `insert_failed` (F, "SYSTEM ERROR DB2 CODE <código>, STATE <estado>"); 500 `update_failed` (F, "UPDT ERROR DB2 CODE <código>, STATE <estado>"); 401 `unauthenticated`; 403 `forbidden` |

| Tipo | Id | Tabela | Uso |
| --- | --- | --- | --- |
| Tabela | ENT-1 | `authorization_fraud` (existente, V3 da 004, sem mudança de esquema) | inserção completa; atualização só de `auth_fraud` e `fraud_report_date` pela chave exata |
| Tabela | ENT-2 | `error_log` (existente, V2, sem mudança de esquema) | um D002 por falha de sistema; nada nas recusas nem nos 401/403 |

## Data model
- **Sem migração.** `authorization_fraud` e `error_log` são usadas como estão.
- **Pedido** (`FraudMarkingRequest`): os campos do evento da 004 (`card_number`, `auth_type`, ..., `match_status`, `auth_fraud`, `account_id`, `customer_id`), sem `auth_timestamp` e `fraud_report_date`, mais `action`, `auth_orig_date` (AAMMDD) e `auth_orig_time` (HHMMSSmmm).
- **AUTHTS** (BR-3): `LocalDateTime.of(século corrente × 100 + AA, MM, DD, HH, MM, SS, mmm × 1 000 000)`. O século vem de `LocalDate.now(clock).getYear() / 100`. A data é resolvida de forma estrita (30 de fevereiro e mês 13 são inválidos). A hora vai de 00 a 23, o minuto e o segundo de 00 a 59. Não há conversão de fuso. Exemplo: "260315" + "143005123" → 2026-03-15 14:30:05.123000.
- **Registro gravado:** o `NormalizedFraudEventDto` da 004, com `authFraud` = "Y" (ação efetiva F) ou "N" (R) (BR-2) e `matchStatus` pela regra da 004 (BR-11). O registro é montado por `AuthorizationFraudService.toRecord`, com `fraud_report_date` = `LocalDate.now(clock)` (BR-6).
- **`FraudMarkingOutcome`:**

  | Resultado | `status` | `message` | `error_code` | HTTP |
  | --- | --- | --- | --- | --- |
  | `ADDED` | S | ADD SUCCESS | — | 201 |
  | `UPDATED` | S | UPDT SUCCESS | — | 200 |
  | `INVALID_INPUT` | F | INVALID INPUT: `<texto da regra>` | `invalid_input` | 422 |
  | `INSERT_FAILED` | F | SYSTEM ERROR DB2 CODE `<código>`, STATE `<estado>` | `insert_failed` | 500 |
  | `UPDATE_FAILED` | F | UPDT ERROR DB2 CODE `<código>`, STATE `<estado>` | `update_failed` | 500 |

- **`<código>` e `<estado>`** (BR-9, D-7):
  - O código vem de `FraudRecordWriteException.getDatabaseCode()` quando é um inteiro; sem código numérico, vale 0. Ele é formatado como `String.format("%+06d", código)`: -911 → "-00911", 0 → "+00000", 90067 → "+90067".
  - O estado vem de `getSqlState()`, ajustado a 5 caracteres; sem SQLState (o valor `JPA` da 004), vale "HY000".
- **`FraudMarkingRejectionRule`** (ordem de avaliação = ordem do UC-1 e de BR-10; a primeira violada é a da resposta):

  | Regra | Campo | Texto depois de "INVALID INPUT: " |
  | --- | --- | --- |
  | `REQUEST_NOT_JSON_OBJECT` | — | REQUEST BODY NOT A JSON OBJECT |
  | `ACTION_INVALID` | `action` | ACTION MUST BE F OR R |
  | `AUTH_FRAUD_INVALID` | `auth_fraud` | NO ACTION AND AUTH FRAUD NOT F OR R |
  | `CARD_NUMBER_INVALID` | `card_number` | CARD NUMBER MUST HAVE 16 CHARACTERS |
  | `AUTH_ORIG_DATE_INVALID` | `auth_orig_date` | AUTH ORIG DATE NOT A VALID YYMMDD |
  | `AUTH_ORIG_TIME_INVALID` | `auth_orig_time` | AUTH ORIG TIME NOT A VALID HHMMSSMMM |
  | `ACCOUNT_ID_INVALID` | `account_id` | ACCOUNT ID NOT NUMERIC UP TO 11 DIGITS |
  | `CUSTOMER_ID_INVALID` | `customer_id` | CUSTOMER ID NOT NUMERIC UP TO 9 DIGITS |
  | `TRANSACTION_ID_MISSING` | `transaction_id` | TRANSACTION ID MISSING |
  | `TRANSACTION_AMOUNT_INVALID` | `transaction_amount` | TRANSACTION AMT NEGATIVE OR NOT NUMERIC |
  | `TRANSACTION_AMOUNT_ZERO` | `transaction_amount` | TRANSACTION AMT ZERO |
  | `APPROVED_AMOUNT_INVALID` | `approved_amount` | APPROVED AMT MISSING NEGATIVE OR NOT NUMERIC |
  | `APPROVED_AMOUNT_EXCEEDS` | `approved_amount` | APPROVED AMT EXCEEDS TRANSACTION AMT |
  | `POS_ENTRY_MODE_INVALID` | `pos_entry_mode` | POS ENTRY MODE OUT OF RANGE OR NOT NUMERIC |

- **`error_log` (D002):**
  - `CRITICAL`/`DB`; `message` = a própria mensagem da resposta (ex.: "SYSTEM ERROR DB2 CODE -00911, STATE 40001", até 50 caracteres).
  - `error_code_1` = SQLState; `error_code_2` = código do banco.
  - `event_key` = `<card_number como recebido>|<auth_orig_date como recebida> <auth_orig_time como recebida>` (BR-12); campo ausente = vazio.
  - `program_id`/`transaction_id` continuam os de `ErrorLogService` (`COPAUA0C`/`CP00`).

## Decisions
- **D-1** Stack e convenções do componente `api` (Java 21, Spring Boot, JUnit 5, AssertJ, MockMvc, nomes em inglês, camadas do `api/archetype.md`) — reason: é o componente declarado em `context.md` e o código de 001 a 004 — rejected alternative: serviço Python/FastAPI da constituição, que não existe no repositório.
- **D-2** Canal: operação HTTP síncrona `POST /api/fraud-markings` com JSON. O status HTTP acompanha o resultado (201/200/422/500), e o corpo sempre traz `status` S/F, `message` e o objeto recebido. O corpo vem no POST, nunca na URL, porque traz o número do cartão — reason: EXT-1 chama e recebe a resposta na mesma chamada (NFR-2, CLM-0498, CLM-0518). O status HTTP dá ao chamador e à infraestrutura um sinal padrão (constituição: 422 para dado inválido), e o corpo preserva o contrato S/F do legado — rejected alternative: fila com resposta (reply-to) como na 001, que não é "na mesma chamada"; sempre HTTP 200 com o S/F só no corpo, que esconderia as falhas dos monitores.
- **D-3** Autenticação e permissão (BR-13, DEC-0080, DEC-0149): Spring Security como *resource server* JWT. O token é emitido pelo provedor de identidade corporativo e validado pela JWKS (`spring.security.oauth2.resourceserver.jwt.jwk-set-uri`). A permissão própria da operação é o escopo `fraud-marking` (autoridade `SCOPE_fraud-marking`). Sem token, ou com token inválido → 401 `unauthenticated`. Com token sem o escopo → 403 `forbidden`. Nos dois casos o corpo não é lido. As demais rotas não mudam. A dependência nova é `spring-boot-starter-oauth2-resource-server`, sem versão própria — reason: o `spring-boot-starter-security` já presente não valida tokens de um provedor externo; implementar a verificação de assinatura à mão seria código de segurança sem necessidade — rejected alternative: cabeçalhos de identidade confiados de um gateway (`RequestHeaderAuthenticationFilter`), que dependeria só da rede para não ser forjado; deixar o acesso só na infraestrutura, como na 004, que não tornaria AC-18 testável.
- **D-4** Leitura do corpo: o controlador recebe `String` e o validador o lê com o leitor exato da 004 (`USE_BIG_DECIMAL_FOR_FLOATS`, `USE_BIG_INTEGER_FOR_INTS`, sem remover zeros à direita). A resposta devolve em `request` esse mesmo objeto JSON, sem nenhuma normalização (BR-8, AC-8). Um corpo vazio ou que não é objeto JSON é recusado com `REQUEST_NOT_JSON_OBJECT`, sem `request` — reason: "exatamente como recebidos" e valores em decimal exato (NFR-1). O `ObjectMapper` da aplicação leria decimais como `double` — rejected alternative: DTO tipado com Bean Validation, que recusaria ou converteria os tipos antes das regras da spec e não devolveria o recebido sem alteração.
- **D-5** Ação efetiva (BR-1):
  - `action` ausente, nula, vazia ou só de espaços = não informada; então `auth_fraud` precisa ser exatamente o texto "F" ou "R", e senão vale `AUTH_FRAUD_INVALID`.
  - `action` informada precisa ser exatamente o texto "F" ou "R" (sem `trim` nem caixa); senão vale `ACTION_INVALID`, sem recorrer a `auth_fraud`.
  - Com `action` válida, `auth_fraud` não é lido nem validado.
  - Reason: CLM-0551 ("só é usado se WSFRDACTION não for informado"). No legado, um campo não informado da COMMAREA chega em espaços.
  - Rejected alternative: tratar "" como ação informada inválida (ver Riscos).
- **D-6** Validações próprias desta spec, antes das regras da 004 (BR-10):
  - Cartão: o texto do valor recebido com exatamente 16 caracteres, como na 004, sem exigir dígitos.
  - Data e hora: textos JSON com exatamente 6 e 9 dígitos ASCII, de uma data e uma hora existentes. Um número JSON é recusado, porque perderia os zeros à esquerda.
  - Conta e cliente: um número JSON inteiro e não negativo, ou um texto só de dígitos, com valor até 99999999999 ou 999999999. Ausente, nulo, com parte decimal, negativo ou com qualquer outro caractere → recusado. Essa regra é mais estrita que a limpeza da 004, porque BR-5 manda recusar o "não numérico".
  - Reason: BR-3, BR-5, AC-12 a AC-14.
  - Rejected alternative: reutilizar a limpeza de conta e cliente da 004, que aceitaria "12A45".
- **D-7** Mensagens de erro de sistema (BR-9, DEC-0147): o literal "DB2" é mantido. O código é formatado com `%+06d`: o sinal é sempre escrito (-911 → "-00911"; zero, quando o armazenamento não informa código → "+00000"). O estado é o SQLState em 5 caracteres; sem SQLState, "HY000" (erro geral do padrão SQL). O PostgreSQL não informa código numérico (`getErrorCode()` = 0), então em produção o código será "+00000" e a causa estará no estado — reason: "com sinal e zeros à esquerda até 6 posições" e o exemplo de AC-9 — rejected alternative: espaço no lugar do sinal positivo (convenção de exibição COBOL `-9(5)`), que a spec não descreve.
- **D-8** Gravação (BR-4, BR-7, NFR-1, NFR-4): o fluxo reaproveita a porta `AuthorizationFraudStore` da 004, com o mesmo padrão do legado.
  - Primeiro `insert` em transação própria. Chave duplicada (SQLState 23505), inclusive quando outro pedido da mesma chave acabou de inserir → `updateFraudIndicator` em outra transação, só de `auth_fraud` e `fraud_report_date` pela chave exata.
  - No máximo uma inserção e uma atualização por pedido, sem nova tentativa.
  - Qualquer outra falha na inserção vira `INSERT_FAILED`; qualquer falha na atualização, inclusive nenhuma linha afetada, vira `UPDATE_FAILED`. Nos dois casos a transação é desfeita e um único D002 é gravado. A exceção não sai do serviço.
  - Reason: DEC-0006, CLM-0509, AC-17; a unicidade fica no banco.
  - Rejected alternative: "consultar e depois inserir", que não resolve a corrida; `save`/`merge`, que reescreveria o registro inteiro (contraria BR-7).
- **D-9** Valores em `BigDecimal` com as regras e o arredondamento da 004 (`setScale(2, HALF_UP)`, colunas `numeric(12,2)`) — reason: BR-10, NFR-1, DEC-0048 — rejected alternative: centavos inteiros da constituição, que mudariam o esquema da 004.
- **D-10** Reaproveitamento das regras da 004: as regras dos demais dados da autorização saem de `FraudEventNormalizer` para `AuthorizationDataNormalizer`. São métodos públicos por grupo (ID da transação, valores, modo de entrada, textos e status de correspondência) que devolvem o valor ou a `FraudRejectionRule` violada. O normalizador da 004 os chama na sua ordem atual, com as mesmas mensagens. O validador da 005 os chama depois das suas próprias regras e traduz a regra da 004 para a sua (`FraudMarkingRejectionRule`), sem as referências "BR-n" da 004 — reason: "pelas mesmas regras do registro por evento da 004" (BR-10, DEC-0145) e a constituição, que prefere estender o que existe — rejected alternative: chamar `FraudEventNormalizer.normalize` com um JSON adaptado, que exigiria um timestamp ISO e aplicaria as regras de conta e cliente e o mapeamento livre de `auth_fraud` da 004, diferentes dos desta spec.
- **D-11** Status de correspondência (BR-11, DEC-0148): a lista de valores "Y" da 004 é usada como está (Y, y, Match, MATCH, TRUE, true, 1, yes → "Y"; qualquer outro, inclusive P, D, E, M, nulo ou ausente → "N") — reason: "segue a regra já existente do registro por evento da 004" — rejected alternative: aceitar só "Y", que criaria um segundo domínio.
- **D-12** Data de relato e século: `LocalDate.now(clock)` com o bean `Clock` da 004, na inserção e na atualização (BR-6). O mesmo relógio dá só o século do ano de 2 dígitos (AC-2), nunca a data ou a hora da autorização (AC-13, DEC-0040) — reason: "data corrente do sistema" fixável nos testes (suposição aprovada de `stories.md`) — rejected alternative: `CURRENT_DATE` do banco, que não pode ser fixada no H2.
- **D-13** Registro de erro (BR-12, DEC-0146): o código D002 é novo, separado do D001 do caminho por evento, para que a origem seja identificada pelo código de localização. As recusas (422) e os 401/403 não gravam nada no Registro de erro — reason: NFR-5 e a rastreabilidade por origem — rejected alternative: reutilizar D001, que misturaria as duas origens.
- **D-14** Proteção do cartão (NFR-3, DEC-0051): a criptografia em repouso (banco) e em trânsito (TLS até a aplicação) fica na infraestrutura, como na 004 (D-13 da 004). O log da aplicação mostra só os 4 últimos caracteres da chave (`ErrorLogService.mask`), e o serviço nunca registra o corpo do pedido nem a mensagem das exceções — reason: nenhum critério pede cifra na aplicação; cifrar a coluna da chave primária impediria a busca exata — rejected alternative: criptografia por coluna na aplicação.
- **D-15** Testes pela API HTTP (MockMvc com a cadeia de segurança real), com `StubJwtDecoder` e `ScriptedFraudMarkingStore` como `@Primary` e o `MutableClock` da 004. A corrida de AC-17 é simulada de forma determinística: logo antes da inserção do pedido A, o substituto executa o pedido B inteiro por `FraudMarkingService.mark`. B cria o registro (ADD SUCCESS) e A cai na chave duplicada (UPDT SUCCESS). A dependência `spring-security-test` não é necessária — reason: a suposição aprovada de `stories.md` (armazenamento simulado), o padrão da 004 (D-14 da 004) e nenhuma dependência de teste nova — rejected alternative: duas threads reais contra o H2, sujeitas a bloqueio e a resultados não determinísticos.

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java`, com `// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao` na primeira linha e o slug no Javadoc da classe.

**Montagem:**
- Spring Boot + H2 (migrações Flyway), perfil `test`, `@AutoConfigureMockMvc`.
- `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` (sem mudança) e de uma configuração própria, com `MutableClock` fixado em 2026-03-20, `ScriptedFraudMarkingStore` e `StubJwtDecoder` como `@Primary`.
- Cada teste envia o pedido-base da spec por `POST /api/fraud-markings` com o token fictício autorizado, mudando só o campo testado. O pedido-base é: cartão 9999000011112222, "260315", "143005123", 150.00/150.00, "TX0000000000001", "LOJA A", `match_status` "N", conta 12345678901, cliente 123456789.
- Os testes observam o status HTTP, o corpo e as tabelas `authorization_fraud` e `error_log` por JDBC, limpas antes de cada teste.
- Os registros prévios de AC-3, AC-4, AC-5, AC-10 e AC-15 são semeados por JDBC.

**O que toda resposta e toda recusa verificam:**
- Toda resposta: `request` igual, como árvore JSON, ao corpo enviado.
- Toda recusa (AC-11 a AC-15): HTTP 422, `status` "F", `message` começando por "INVALID INPUT: ", `authorization_fraud` sem mudança e `error_log` vazio.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac1_reportar_sem_registro_cria_registro_y_e_responde_add_success | API (integração) |
| AC-2 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac2_timestamp_composto_da_data_e_hora_originais_com_microssegundos | API (integração) |
| AC-3 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac3_reportar_com_registro_existente_atualiza_so_indicador_e_data | API (integração) |
| AC-4 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac4_um_milissegundo_depois_cria_segundo_registro_sem_tocar_o_primeiro | API (integração) |
| AC-5 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac5_remover_com_registro_existente_passa_indicador_para_n | API (integração) |
| AC-6 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac6_remover_sem_registro_cria_registro_com_n | API (integração) |
| AC-7 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac7_acao_prevalece_e_indicador_da_autorizacao_so_vale_sem_acao | API (integração) |
| AC-8 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac8_nome_truncado_no_registro_e_resposta_com_dados_como_recebidos | API (integração) |
| AC-9 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac9_falha_tecnica_na_criacao_responde_system_error_sem_gravar | API (integração) |
| AC-9 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac9_armazenamento_sem_codigo_responde_codigo_zero | API (integração) |
| AC-10 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac10_falha_tecnica_na_atualizacao_responde_updt_error_sem_alterar | API (integração) |
| AC-11 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac11_acao_ou_indicador_invalido_recusa_sem_gravar_nem_registrar_erro | API (integração) |
| AC-12 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac12_cartao_ausente_ou_sem_16_caracteres_recusa | API (integração) |
| AC-13 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac13_data_ou_hora_original_invalida_recusa_sem_usar_o_relogio | API (integração) |
| AC-14 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac14_conta_ou_cliente_invalido_recusa_e_limites_sao_aceitos | API (integração) |
| AC-15 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac15_pedido_invalido_nao_altera_registro_existente | API (integração) |
| AC-16 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac16_status_de_correspondencia_gravado_so_como_y_ou_n | API (integração) |
| AC-17 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac17_dois_pedidos_simultaneos_terminam_com_um_registro_add_e_updt | API (integração) |
| AC-18 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac18_chamador_nao_autenticado_e_recusado_sem_gravar | API (integração) |
| AC-18 | api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java::test_ac18_chamador_sem_permissao_e_recusado_sem_gravar | API (integração) |

O que alguns testes verificam além do resumo da tabela:
- **AC-1:** HTTP 201, "S", "ADD SUCCESS"; as 24 colunas do registro (`auth_fraud` "Y", `fraud_report_date` 2026-03-20, `account_id` 12345678901, `customer_id` 123456789, `match_status` "N", `merchant_name` "LOJA A"); `error_log` vazio. Também verifica que o Detalhe e o Resumo de autorizações pendentes não mudam (BR-12): as tabelas `pending_authorization_*` continuam vazias.
- **AC-2:** `auth_timestamp` = 2026-03-15 14:30:05.123000, comparado como `LocalDateTime` com os nanos.
- **AC-3 e AC-5:** a linha comparada coluna a coluna antes e depois; só `auth_fraud` e `fraud_report_date` mudam (`transaction_amount` 150.00 e `merchant_name` "LOJA A" ficam); HTTP 200, "UPDT SUCCESS".
- **AC-4:** duas linhas; a de .123000 continua idêntica à semeada.
- **AC-7:** dois cenários em chaves distintas. Sem `action` e com `auth_fraud` "F" → "Y". Com `action` "R" e `auth_fraud` "F" → "N".
- **AC-8:** `merchant_name` gravado com "LOJA DE CONVENIENCIA C"; `request.merchant_name` com os 30 caracteres.
- **AC-9:**
  - O substituto falha na inserção com -911 e "40001": HTTP 500, "F", "SYSTEM ERROR DB2 CODE -00911, STATE 40001", nenhuma linha em `authorization_fraud`, uma única inserção tentada e nenhuma atualização.
  - Exatamente um `error_log` D002 `CRITICAL`/`DB`, com `event_key` "9999000011112222|260315 143005123".
  - Variante sem código numérico: "SYSTEM ERROR DB2 CODE +00000, STATE 40001".
- **AC-10:** o substituto falha na atualização com -911 e "40001": "UPDT ERROR DB2 CODE -00911, STATE 40001"; o registro continua com "N" e 2026-03-15; um único D002; uma inserção e uma atualização tentadas.
- **AC-11:** um caso por valor: `action` "X", "Y", "f" e "r"; sem `action` com `auth_fraud` ausente, "" e "X".
- **AC-12 a AC-14:** um caso por valor do critério. AC-14 também verifica que conta 99999999999 e cliente 999999999 são aceitos (201).
- **AC-13:** nenhuma linha criada mesmo com o `MutableClock` fixado.
- **AC-16:** "P", "D", "E" e "M" → "N"; "Y" → "Y", em chaves distintas.
- **AC-17:** um único registro "Y"; as duas respostas "S", uma "ADD SUCCESS" (pedido B) e outra "UPDT SUCCESS" (pedido A); `error_log` vazio.
- **AC-18:** sem cabeçalho e com token inválido → 401 `unauthenticated`; token autenticado sem o escopo → 403 `forbidden`; nenhuma linha criada.

## Risks
- **Suposições de `stories.md`:** há uma só (data do sistema fixada em 2026-03-20 nos testes), e ela já está aprovada. Não há suposição pendente de aprovação.
- **Formato do código com sinal para zero e positivos ("+00000", D-7):** a spec só dá o exemplo negativo. No PostgreSQL o código será sempre "+00000" — mitigation: confirmar o formato com a equipe da Gestão de fraude antes de ligar a integração; a formatação fica num único método de `FraudMarkingService`.
- **Estado "HY000" quando o armazenamento não informa SQLState (D-7):** a spec não diz o que enviar — mitigation: o caso só ocorre em falhas sem `SQLException` (por exemplo, nenhuma linha atualizada); o D002 guarda a classe da falha em `error_code_2`.
- **Ação vazia tratada como não informada (D-5):** com `action` "" e `auth_fraud` "F", o registro é criado com "Y" e não recusado — mitigation: segue CLM-0551 e a semântica de espaços do legado; se a área de negócio preferir recusar, é uma mudança de uma linha no validador e de um teste.
- **Dependência nova (D-3):** `api/archetype.md` diz "DO NOT change the pom.xml", e a constituição pede justificativa — mitigation: a justificativa está em D-3; a versão é gerida pelo parent do Spring Boot; nenhuma dependência de teste nova.
- **Configuração do provedor de identidade:** a URL da JWKS, o nome do escopo `fraud-marking` e a emissão do token para o sistema da Gestão de fraude dependem do provedor corporativo. Os testes usam um decodificador substituto, e a validação real da assinatura não é testada aqui — mitigation: a URL vem de variável de ambiente (`FRAUD_MARKING_JWK_SET_URI`); incluir no checklist de implantação um teste de fumaça com um token real; o escopo fica numa constante em `SecurityConfig`.
- **Mudança na cadeia de segurança afeta a partida de todos os testes (001 a 004):** a configuração do *resource server* exige um `JwtDecoder` — mitigation: o valor padrão da propriedade cria um decodificador preguiçoso (sem rede na partida); a tarefa da segurança roda a suíte inteira, inclusive `ApplicationDefaultContextTest`.
- **Refatoração do normalizador da 004 (D-10)** pode mudar sem querer o comportamento do caminho por evento — mitigation: extração sem mudança de ordem nem de mensagens, na mesma tarefa que roda `AuthorizationFraudRecordAcceptanceTest` (AC-1 a AC-34 da 004).
- **Concorrência real:** a corrida de AC-17 é simulada pelo substituto, não com duas transações simultâneas no PostgreSQL (D-15) — mitigation: a detecção usa o SQLState 23505, comum a H2 e PostgreSQL, como na 004; repetir o cenário no PostgreSQL antes da implantação.
- **Eco com tipos fora do contrato:** um campo enviado com outro tipo (conta "ABC") volta em `request` como chegou e não segue o JSON Schema projetado — mitigation: é o comportamento pedido por BR-8; as descrições do contrato o documentam.
- **Valores acima de 9999999999.99** não cabem em `numeric(12,2)` e viram "SYSTEM ERROR ..." (500), não "INVALID INPUT" (mesmo risco da 004) — mitigation: o D002 registra o SQLState; levar à spec se acontecer.
- **Fuso da data de relato:** a data de relato e o século usam o fuso padrão da JVM (D-12, como na 004) — mitigation: fixar o fuso na implantação (`-Duser.timezone`).
- **Origem no Registro de erro:** `error_log.program_id`/`transaction_id` continuam `COPAUA0C`/`CP00` também para D002, embora o programa do legado fosse o COPAUS2C — mitigation: a origem é identificada pelo código de localização D002.
- **Criptografia do cartão** (no registro, no `event_key` e em trânsito) depende da infraestrutura (D-14) e não tem teste aqui — mitigation: checklist de implantação (TLS obrigatório na rota, cifra do banco).
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic) — mitigation: D-1 e D-9; pedir a revisão da constituição.
