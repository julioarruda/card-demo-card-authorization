# Plan: Consulta de conta e resumo de autorizações pendentes

- **Feature:** 007-consulta-de-conta-e-resumo-de-autorizacoes
- **Spec:** specs/007-consulta-de-conta-e-resumo-de-autorizacoes/spec.md

## Technical summary
A funcionalidade tem uma parte em cada componente.

No componente `api` (Java 21, Spring Boot), uma operação HTTP nova, `POST /api/account-authorization-summary/interactions` (API-1), processa cada interação da consulta, como o legado CPVS processava a tecla de atenção:
- ENTER: valida o ID da conta (BR-1) e consulta, nessa ordem, a referência cruzada pelo ID da conta, a conta e o cliente na Account & Card Master Data (pela porta `MasterDataClient` da 001, estendida), e depois o Resumo de autorizações pendentes (tabela existente, só leitura).
- PF3 e BACK_TO_MENU: devolvem o endereço do menu principal sem consultar nada.
- Qualquer outra tecla: "Tecla inválida.".

A resposta tem sempre a forma da tela: mensagem em português, dados ou nenhum dado, campo pronto para correção e navegação. As falhas técnicas deixam um único erro crítico novo (V001 a V004) no Registro de erro.

A operação é protegida pelo *resource server* JWT já configurado na 005, com o escopo próprio `account-authorization-summary`.

No componente `web` (Next.js), uma página nova `/authorization-summary` mostra a consulta:
- envia ENTER, F1 a F12 e a ação sempre visível "Voltar ao menu" à operação, por uma rota Next.js que repassa o token;
- formata valores e IDs em pt-BR;
- uma página substituta `/menu` honra o contrato do menu principal da Security & Navigation enquanto ele não existe.

## Constitution compliance
- [x] Spec approved and with no open questions — gate `spec` aprovado. Q-1 a Q-6 foram respondidas (DEC-0162 a DEC-0167). `stories.md` não tem nenhum valor marcado como suposição: todos citam a spec ou uma decisão.
- [x] Every AC has a test strategy (table below). Duas partes de comportamento só do navegador não têm teste automático: a ação "Voltar ao menu" sempre visível (AC-12) e a tela que mantém o ID e os dados em "Tecla inválida." (AC-13). O componente `web` não tem executor de testes: o comando de teste é só o `lint`. Ver D-2 e Riscos.
- [x] No new dependency, or justified in Decisions — nenhuma. `spring-boot-starter-oauth2-resource-server` já está no `api/pom.xml` desde a 005. O `web` usa só o que está no `package.json`.
- [ ] Monetary values in cents — não atendido. A spec exige decimal exato com duas casas (NFR-1, DEC-0048), e o Resumo da 001 já guarda `numeric(15,2)` em `BigDecimal`. Segue-se esse padrão (D-10).
- [ ] Inputs validated by Pydantic; correct HTTP status codes — Pydantic não se aplica (componente Java). Toda entrada é validada pelo serviço antes de qualquer consulta (BR-1, NFR-3): a ação e o ID da conta, que chega como texto cru para as três mensagens da BR-1. Status HTTP: 200 sucesso e navegação; 422 entrada inválida e tecla inválida, como pede a constituição; 404 não encontrado, como pede a constituição; 503 falha técnica de uma fonte; 401/403 acesso (D-3).
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido. Segue-se o que `context.md` declara: componente `api` Java Spring Boot (`mvn -q test`) e componente `web` Next.js (`npm run lint`), com os nomes em inglês do código de 001 a 005 (D-1).
- Segurança:
  - Nenhum segredo ou token real; os testes usam o decodificador de token substituto da 005 e dados fictícios.
  - Nome, endereço e telefone não vão ao Registro de erro nem ao log (D-7).
  - O número do cartão da referência cruzada nunca sai do serviço (NFR-3).
- Simplicidade: só o que a spec pede. Fica fora: lista de autorizações e PF7/PF8 com função, detalhe (CPVD), consulta por outro critério, crédito disponível, saldo atual, status e cartão, qualquer gravação, menu real e login. Reaproveita-se a porta de dados mestres, o substituto em memória, a tabela do Resumo, o `ErrorLogService`, a cadeia de segurança e o decodificador de teste.

## Affected components
Os componentes **api** e **web** são afetados. Cada arquivo tem o caminho completo a partir da raiz do repositório.

**Mudança de arquitetura:**
- Primeira relação do `web` com o `api`: `web.services` → rota Next.js → `api.controller`. Hoje o `web` só fala com uma "API HTTP de backend" genérica.
- Primeira leitura da referência cruzada pelo ID da conta em EXT-1 (NFR-2).
- Primeira página substituta de outra aplicação (o menu da Security & Navigation, EXT-2) no `web`.

Nenhum componente novo e nenhuma tabela nova.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java` | Novo: testes de aceitação AC-1 a AC-14 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Mudanças só aditivas, sem mudar o comportamento da 001 a 003: `lookupCardXrefByAccount` (cartão de menor número da conta), com contador e falha simulável; `addCustomer(id, nome, endereço 1, endereço 2, telefone)`, mantendo `addCustomer(id)`; `reset` e `clearCalls` cobrem o novo |
| api | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Mudança aditiva: o token fictício `ACCOUNT_SUMMARY_TOKEN`, com o escopo `account-authorization-summary`; os tokens da 005 não mudam |
| api | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationSummaryReader.java` | Novo: substituto da porta `PendingAuthorizationSummaryReader`. Lê pelo `PendingAuthorizationSummaryRepository` real, falha quando o teste manda e conta as chamadas |
| api | `api/src/main/java/com/example/demo/dto/CustomerDto.java` | Novos campos `name`, `addressLine1`, `addressLine2`, `phone` (Customer da API-2). Construtor `CustomerDto(Long customerId)` mantido para o código da 001 |
| api | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Nova operação `lookupCardXrefByAccount(Long accountId)`. Em T-01 ela é um método `default` que lança `MasterDataAccessException` ("não implementada"), para o código compilar; em T-02 passa a abstrata |
| api | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Implementa `lookupCardXrefByAccount` (menor número de cartão da conta) e devolve o cliente com nome, endereço e telefone fictícios; semeia também os dados fictícios desta consulta |
| api | `api/src/main/java/com/example/demo/service/PendingAuthorizationSummaryReader.java` | Novo: porta de leitura do Resumo pelo ID da conta (`Optional`; falha técnica = exceção) |
| api | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationSummaryReader.java` | Novo: adaptador da porta. `@Transactional(readOnly = true)`, `PendingAuthorizationSummaryRepository.findById`, sem bloqueio e sem gravação (BR-7) |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novos V001 a V004 (`CRITICAL`); os demais não mudam |
| api | `api/src/main/java/com/example/demo/enums/SummaryScreenAction.java` | Novo: ENTER, PF3, BACK_TO_MENU, PF1 a PF12. A leitura de um texto ausente ou desconhecido devolve "tecla inválida" |
| api | `api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java` | Novo: os resultados da tela, cada um com o código técnico, o status HTTP, o modelo da mensagem e o indicador de campo para correção (tabela em "Data model") |
| api | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java` | Novo: pedido (`action`, `account_id` como texto) |
| api | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java` | Novo: resposta (`account_id`, `message`, `error_code`, `focus_field`, `navigation`, `customer`, `account`, `summary`), com as classes internas `Navigation`, `Customer`, `Account` e `Totals`, nomes JSON em snake_case e campos nulos omitidos; `@JsonIgnore` do status HTTP |
| api | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Nova propriedade `mainMenuUrl` (`authorization.main-menu-url`) |
| api | `api/src/main/resources/application.properties` | `authorization.main-menu-url=${MAIN_MENU_URL:/menu}` |
| api | `api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java` | Novo: a interação inteira. Ação; BR-1; sequência BR-2 com parada no primeiro "não encontrado" ou falha; montagem BR-3/BR-4; Registro de erro BR-6; navegação BR-9 |
| api | `api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java` | Novo: `POST /api/account-authorization-summary/interactions`. Corpo lido como DTO tolerante: campos desconhecidos ignorados, ausentes nulos. Delega ao serviço e devolve o status do resultado |
| api | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | `/api/account-authorization-summary/**` exige `SCOPE_account-authorization-summary`. Os textos de 401/403 passam a depender da rota; os da `/api/fraud-markings` não mudam |
| web | `web/src/types/authorization-summary.ts` | Novo: tipos do pedido e da resposta (API-1) |
| web | `web/src/lib/auth-middleware.ts` | Novo (restaura o arquivo que o `web/archetype.md` descreve e que as rotas de widgets já importam): `forwardAuthRequest` repassa o cabeçalho `Authorization` ao `api` (`BACKEND_API_URL`); `handleAuthApiResponse` devolve `{data, status}` sem trocar o status |
| web | `web/src/app/api/authorization-summary/interactions/route.ts` | Novo: `POST`, que repassa o corpo à API-1 e devolve o corpo e o status recebidos, inclusive 4xx/5xx |
| web | `web/src/services/authorizationSummaryService.ts` | Novo: `interact(action, accountId)`, que devolve a resposta e o status sem lançar erro em 401, 403, 404, 422 e 503 |
| web | `web/src/app/authorization-summary/page.tsx` | Novo: a tela da consulta (D-13) |
| web | `web/src/app/menu/page.tsx` | Novo: substituto do menu principal da Security & Navigation (D-9) |

Reaproveitado sem mudança:
- `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java`
- `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java`
- `api/src/main/java/com/example/demo/dto/CardXrefDto.java`
- `api/src/main/java/com/example/demo/dto/AccountDto.java`
- `api/src/main/java/com/example/demo/service/ErrorLogService.java`
- `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java`: só a configuração `FakePortsConfiguration`
- `web/src/components/ProtectedRoute.tsx`
- `web/src/components/ui/Input.tsx`
- `web/src/components/ui/Button.tsx`

**Impacto em funcionalidades entregues.**
- As mudanças em `CustomerDto`, `MasterDataClient`, `FakeMasterDataClient` e `StubJwtDecoder` são aditivas. Mesmo assim, elas compilam junto com os testes de 001 a 005, por isso T-01 roda a suíte inteira.
- A troca do método `default` por abstrato e a mudança no `StandInMasterDataClient` afetam a partida do contexto (`ApplicationDefaultContextTest`): T-02 roda a suíte inteira.
- A mudança no `SecurityConfig` afeta os testes 401/403 da 005 (`FraudMarkingAcceptanceTest`, que verifica os textos "UNAUTHENTICATED CALLER" e "CALLER WITHOUT FRAUD MARKING PERMISSION"). Esses textos são mantidos, e T-06 roda a suíte inteira.
- A spec não tem a seção "Supersedes" e não contradiz nenhum elemento de outra funcionalidade: o Resumo é só lido, o contrato do consumidor só ganha campos e uma operação. Não há pré-requisito P-n.

## Contracts
Forma técnica completa em `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/contracts.yaml`. Não há evento.

**Exposta (API-1)** — `Authorization: Bearer <JWT>` com o escopo `account-authorization-summary`.

| Method | Route | Input | Output | Errors |
| --- | --- | --- | --- | --- |
| POST | /api/account-authorization-summary/interactions | `AuthorizationSummaryInteraction` {`action`: ENTER, PF3, BACK_TO_MENU, PF1..PF12; `account_id`: texto como digitado} | 200 `AuthorizationSummaryScreen` em três casos: ENTER com dados e resumo; ENTER sem resumo, com a mensagem; PF3/BACK_TO_MENU com `navigation` {`target` main_menu, `url`} | 422 `account_id_required`, `account_id_not_numeric`, `account_id_invalid_length`, `invalid_key`; 404 `account_not_found_in_xref`, `account_not_found`, `customer_not_found`; 503 `xref_unavailable`, `account_unavailable`, `customer_unavailable`, `summary_unavailable`; 401 `unauthenticated`; 403 `forbidden` (`AccessError`) |

`AuthorizationSummaryScreen`:
- `account_id`: texto, como recebido.
- `message`.
- `error_code`.
- `focus_field`: "account_id".
- `navigation`.
- `customer`: {`customer_id`, `name`, `address_line_1`, `address_line_2`, `phone`}.
- `account`: {`account_id`, `credit_limit`, `cash_credit_limit`}.
- `summary`: {`approved_auth_count`, `approved_auth_amount`, `declined_auth_count`, `declined_auth_amount`, `credit_balance`, `cash_balance`}.

Os valores são números JSON com duas casas. Um campo sem valor é omitido.

**Consumida (API-2, EXT-1)** — contrato do consumidor da 001, com os mesmos métodos e caminhos:

| Method | Route | Input | Output | Errors |
| --- | --- | --- | --- | --- |
| GET | /accounts/{account_id}/card-xref (nova) | `account_id` inteiro | 200 `CardXref` {`card_number`, `customer_id`, `account_id`} | 404 `card_xref_not_found` |
| GET | /accounts/{account_id} | `account_id` inteiro | 200 `Account` (`credit_limit`, `cash_credit_limit` usados) | 404 `account_not_found` |
| GET | /customers/{customer_id} | `customer_id` inteiro | 200 `Customer` {`customer_id`, `name`, `address_line_1`, `address_line_2`, `phone`} (campos novos) | 404 `customer_not_found` |

| Tipo | Id | Tabela | Uso |
| --- | --- | --- | --- |
| Tabela | ENT-4 | `pending_authorization_summary` (existente, V1, sem mudança de esquema) | só leitura por `account_id`, sem bloqueio |
| Tabela | ENT-5 | `error_log` (existente, V2, sem mudança de esquema) | um V001 a V004 por falha técnica; nada nos demais casos |

## Data model
- **Sem migração.** As duas tabelas são usadas como estão; a funcionalidade não guarda conta, cliente nem referência cruzada (NFR-1).
- **`CustomerDto`:** passa a ter `customerId`, `name`, `addressLine1`, `addressLine2` e `phone`.
- **`SummaryScreenAction`:**
  - `ENTER`.
  - `PF3` e `BACK_TO_MENU`: navegação.
  - `PF1`, `PF2` e `PF4` a `PF12`: sem função.
  - `fromRequest(String)`: valor ausente, vazio ou fora da lista → sem função (tecla inválida). A leitura diferencia maiúsculas e minúsculas: só os nomes exatos.
- **`SummaryScreenOutcome`** (o modelo da mensagem usa `{conta}` = o ID da conta como informado, com 11 dígitos, e `{cliente}` = o ID do cliente da referência cruzada com 9 dígitos, `%09d`):

  | Resultado | HTTP | `error_code` | Mensagem | `focus_field` | Dados |
  | --- | --- | --- | --- | --- | --- |
  | `FOUND` | 200 | — | — | — | cliente, conta, resumo |
  | `FOUND_WITHOUT_SUMMARY` | 200 | — | Não há autorizações pendentes para a conta {conta}. | — | cliente, conta |
  | `NAVIGATE_TO_MENU` | 200 | — | — | — | `navigation` |
  | `ACCOUNT_ID_REQUIRED` | 422 | `account_id_required` | Informe o ID da conta. | account_id | nenhum |
  | `ACCOUNT_ID_NOT_NUMERIC` | 422 | `account_id_not_numeric` | O ID da conta deve ser numérico. | account_id | nenhum |
  | `ACCOUNT_ID_INVALID_LENGTH` | 422 | `account_id_invalid_length` | O ID da conta deve ter 11 dígitos. | account_id | nenhum |
  | `INVALID_KEY` | 422 | `invalid_key` | Tecla inválida. | — | nenhum (a tela mantém os seus) |
  | `ACCOUNT_NOT_FOUND_IN_XREF` | 404 | `account_not_found_in_xref` | Conta {conta} não encontrada. | account_id | nenhum |
  | `ACCOUNT_NOT_FOUND` | 404 | `account_not_found` | Conta {conta} não encontrada no cadastro de contas. | account_id | nenhum |
  | `CUSTOMER_NOT_FOUND` | 404 | `customer_not_found` | Cliente {cliente} não encontrado. | account_id | nenhum |
  | `XREF_UNAVAILABLE` | 503 | `xref_unavailable` | Erro de sistema ao consultar a referência cruzada da conta {conta}. Tente novamente. | — | nenhum |
  | `ACCOUNT_UNAVAILABLE` | 503 | `account_unavailable` | Erro de sistema ao consultar a conta {conta}. Tente novamente. | — | nenhum |
  | `CUSTOMER_UNAVAILABLE` | 503 | `customer_unavailable` | Erro de sistema ao consultar o cliente {cliente}. Tente novamente. | — | nenhum |
  | `SUMMARY_UNAVAILABLE` | 503 | `summary_unavailable` | Erro de sistema ao consultar o resumo de autorizações da conta {conta}. Tente novamente. | — | nenhum |

- **`ErrorLocation`** (novos; nível `CRITICAL`; mensagem até 50 caracteres):

  | Código | Mensagem | Subsistema | Quando |
  | --- | --- | --- | --- |
  | V001 | SUMMARY VIEW XREF READ FAILED | `CICS` (como C001) | falha técnica em `lookupCardXrefByAccount` |
  | V002 | SUMMARY VIEW ACCT READ FAILED | `CICS` (como C002) | falha técnica em `getAccount`, ou limite com mais de duas casas (D-10) |
  | V003 | SUMMARY VIEW CUST READ FAILED | `CICS` (como C003) | falha técnica em `getCustomer` |
  | V004 | SUMMARY VIEW AUTH SUMMARY FAILED | `DB` | falha técnica na leitura do Resumo |

- **Linha do `error_log` de uma falha técnica:**
  - `event_key` = o ID da conta como informado (11 dígitos), também na falha do cliente (AC-10).
  - `error_code_1` = a operação (`lookup-card-xref-by-account`, `get-account`, `get-customer`, `read-pending-authorization-summary`).
  - `error_code_2` = o nome simples da classe da exceção e da sua causa raiz (ex.: `MasterDataAccessException/ConnectException`).
  - Nunca a mensagem da exceção (pode conter dados pessoais, D-7).
  - `program_id`/`transaction_id` continuam os de `ErrorLogService` (`COPAUA0C`/`CP00`).

## Decisions
- **D-1** Stack e convenções dos componentes declarados em `context.md`:
  - `api`: Java 21, Spring Boot, JUnit 5, AssertJ, MockMvc, nomes em inglês e camadas do `api/archetype.md`.
  - `web`: Next.js 15, React 19, TypeScript, os componentes de `web/src/components/ui` sem mudança e os padrões de `web/archetype.md`.
  - Reason: é o código de 001 a 005.
  - Rejected alternative: serviço Python/FastAPI da constituição, que não existe no repositório.
- **D-2** Interação processada no servidor:
  - Uma única operação recebe a ação (ENTER, PF3, BACK_TO_MENU, PF1..PF12) e o ID digitado, e decide tudo: validar, consultar, navegar ou "Tecla inválida.". É o que o legado fazia com o EIBAID (CLM-0884, CLM-0887).
  - A página do `web` só captura a tecla ou o botão, envia e mostra a resposta.
  - Reason: assim AC-12 e AC-13 têm teste automático no `api`. O `web` não tem executor de testes (comando de teste = `lint`), e uma dependência de teste nova contrariaria "sem dependência nova".
  - Rejected alternatives: tratar as teclas só no navegador, que deixaria AC-12 e AC-13 sem teste; duas operações (consulta por GET e teclas por POST), que duplicariam a forma da tela.
- **D-3** Status HTTP e forma única da resposta:
  - Toda resposta da operação, de sucesso ou de erro, tem a forma `AuthorizationSummaryScreen`.
  - O status acompanha o resultado: 200; 422 para entrada ou tecla inválida; 404 para não encontrado; 503 para falha técnica de uma das quatro fontes.
  - 503 porque a mensagem pede "Tente novamente" e a falha é de disponibilidade de uma fonte (BR-6).
  - Reason: a constituição pede 404 e 422, e a tela precisa sempre da mesma forma para limpar ou manter o que exibe (BR-8).
  - Rejected alternative: sempre 200 com o código só no corpo, que esconderia as falhas dos monitores; 500 nas falhas de fonte, que não sinaliza que repetir pode dar certo.
- **D-4** Validação do ID (BR-1), nesta ordem:
  1. Ausente, vazio ou só de espaços → `ACCOUNT_ID_REQUIRED`.
  2. Qualquer caractere fora de `0`–`9` ASCII → `ACCOUNT_ID_NOT_NUMERIC`. Inclui espaço interno ou nas pontas, sinal, letra e dígitos Unicode.
  3. Comprimento diferente de 11 → `ACCOUNT_ID_INVALID_LENGTH`.
  4. Válido: `Long.parseLong` ("00000000001" → 1). As mensagens usam o texto informado (11 dígitos).

  Nada é consultado antes de a validação passar.
  - Reason: AC-4 a AC-6; o "em branco" do legado é espaços ou low-values (CLM-0879).
  - Rejected alternative: aparar espaços antes de validar, que aceitaria " 12345678901" contra a regra "inclusive espaço".
- **D-5** Sequência das consultas (BR-2):
  1. `lookupCardXrefByAccount(id)`.
  2. `getAccount(xref.accountId)`.
  3. `getCustomer(xref.customerId)`.
  4. `PendingAuthorizationSummaryReader.findByAccountId(id)`.

  Regras de parada e de falha:
  - Cada consulta só é feita se a anterior encontrou o que procurava.
  - "Não encontrado" (`Optional.empty()`) e falha técnica (qualquer `RuntimeException`) param a sequência.
  - Sem nova tentativa (BR-6).
  - As consultas a EXT-1 ficam fora de transação. A leitura do Resumo é `readOnly`, sem `FOR UPDATE`: não disputa o bloqueio da unidade de trabalho da 001.

  Reason: BR-2, BR-7 e o padrão `call(...)` de `AuthorizationProcessingService`.

  Rejected alternative: ler o Resumo com `findByAccountIdForUpdate` da 001, que bloquearia autorizações em tempo real durante uma consulta.
- **D-6** Contrato do consumidor com a Account & Card Master Data (NFR-2), estendido sem mudar o que a 001 e a 003 usam:
  - Operação nova `lookup-card-xref-by-account`: `GET /accounts/{account_id}/card-xref`, o índice alternativo pela conta (CLM-0927, CLM-0931). Com mais de um cartão na conta, devolve o de menor número, de forma determinística.
  - O `Customer` ganha `name`, `address_line_1`, `address_line_2` e `phone` (CVCUS01Y, CLM-0896).
  - O substituto em memória (`StandInMasterDataClient`) honra o contrato enquanto a aplicação não existe e não cria tabelas locais.
  - Reason: a spec manda consultar EXT-1 por integração, com substituto (NFR-2, DEC-0165). O contrato da 001 é do consumidor, "a reconciliar".
  - Rejected alternative: tabelas locais de conta e cliente (contraria NFR-1); ler a referência cruzada pelo cartão, que exige um dado que a consulta não tem.
- **D-7** Registro de erro (BR-6, NFR-5, NFR-3):
  - Cada falha técnica grava um único V001 a V004, com o `ErrorLogService` existente, em transação própria. A chave do evento é o ID da conta, e os detalhes técnicos são a operação e as classes da exceção.
  - A mensagem da exceção nunca vai ao Registro de erro nem ao log. Nome, endereço e telefone também não.
  - ID inválido, tecla inválida, não encontrado, sem resumo e sucesso não gravam nada.
  - Códigos novos, e não C001 a C003 e I002, para que a origem (a consulta, e não a autorização da 001) seja identificada pelo código de localização, como na 005 (D-13 da 005).
  - Rejected alternative: reutilizar C001 a C003 e I002, que misturariam as duas origens.
- **D-8** Acesso (BR-10, NFR-3, DEC-0167):
  - A permissão própria é o escopo `account-authorization-summary` (autoridade `SCOPE_account-authorization-summary`), no *resource server* JWT já configurado pela 005. Atribuir o escopo aos perfis da área de autorizações e de atendimento é configuração do provedor corporativo (Out of scope).
  - Sem token, ou com token inválido → 401 `unauthenticated` "Usuário não autenticado.".
  - Com token sem o escopo, inclusive só com `fraud-marking` → 403 `forbidden` "Usuário sem permissão para a consulta de conta e resumo de autorizações.".
  - A rota de fraude mantém os seus textos.
  - Reason: o padrão da 005, sem dependência nova.
  - Rejected alternative: reaproveitar o escopo de outra operação (contraria DEC-0167).
- **D-9** Menu principal (BR-9, NFR-2, DEC-0165):
  - PF3 e BACK_TO_MENU devolvem `navigation` {`target`: `main_menu`, `url`: `authorization.main-menu-url`}, sem consultar nada e sem dado de conta no endereço.
  - O padrão `/menu` é uma página substituta mínima no `web`: título "Menu principal", aviso de que é provisória e o atalho para a consulta. Ela honra o contrato "navegar para o endereço do menu sem dados".
  - Quando a Security & Navigation existir, muda só a variável `MAIN_MENU_URL`.
  - Reason: o menu é de EXT-2 e não é construído aqui (CLM-1596).
  - Rejected alternative: endereço fixo no `web`, que deixaria AC-12 sem teste no `api`.
- **D-10** Valores monetários:
  - `BigDecimal` com escala 2, serializado como número JSON (`5000.00`).
  - Os do Resumo vêm de `numeric(15,2)`.
  - Os limites da Conta passam por `setScale(2, UNNECESSARY)`: um limite com mais de duas casas não nulas viola o contrato e é tratado como falha técnica da leitura da conta (V002). Assim nada é arredondado (BR-3).
  - Reason: DEC-0048, BR-3 e o padrão da 001.
  - Rejected alternative: centavos inteiros da constituição, que mudariam o esquema da 001; arredondar o limite, que BR-3 proíbe.
- **D-11** Formatação:
  - No `api`, a mensagem usa o ID da conta como informado (11 dígitos) e o ID do cliente com 9 dígitos, com zeros à esquerda (DEC-0043).
  - No `web`:
    - ID da conta com 11 dígitos, zeros à esquerda incluídos;
    - ID do cliente com 9 dígitos;
    - valores com `Intl.NumberFormat('pt-BR', {minimumFractionDigits: 2, maximumFractionDigits: 2})` (5.000,00);
    - contagens como inteiros;
    - campos ausentes em branco, nunca 0 (BR-4).
  - Reason: AC-1 a AC-3 e NFR-1.
- **D-12** Testes pela API HTTP (MockMvc com a cadeia de segurança real):
  - `FakeMasterDataClient` (da 001, estendido) e `ScriptedPendingAuthorizationSummaryReader` (`@Primary`) simulam não encontrado e falha técnica.
  - `StubJwtDecoder` (da 005, estendido) dá os tokens.
  - O Resumo é semeado por JDBC.
  - T-01 cria só as assinaturas que os testes precisam para compilar: campos do `CustomerDto`, o método `default` de `MasterDataClient` e a porta `PendingAuthorizationSummaryReader`. Os testes falham por 404/401 da rota inexistente, sem quebrar a compilação da suíte de 001 a 005.
  - Reason: as suposições do padrão da 005 (D-15 da 005) e "os testes falham antes".
  - Rejected alternative: renomear a tabela do Resumo no H2 para simular a falha técnica (DDL num banco compartilhado entre classes de teste); reflexão no substituto, como a 005 fez antes da dependência.
- **D-13** Tela (`web/src/app/authorization-summary/page.tsx`, dentro de `ProtectedRoute`):
  - Campo "ID da conta", sem `maxLength`, para que 10 e 12 dígitos recebam a mensagem da BR-1.
  - Enter no campo ou no formulário → ENTER.
  - Um `keydown` na janela captura F1 a F12 com `preventDefault`: F3 → PF3, as demais → PFn.
  - O botão "Voltar ao menu" é sempre renderizado, fora de qualquer condição → BACK_TO_MENU.
  - Tratamento da resposta:
    - com `navigation` → `router.push(url)`;
    - `invalid_key` → só troca a mensagem e mantém o ID e os dados (AC-13);
    - qualquer outra → substitui a mensagem e todos os dados pelos da resposta, com o que faltar em branco (BR-8, AC-11);
    - com `focus_field` → foco no campo, com o valor digitado mantido;
    - 401 → a tela de login, pelo `ProtectedRoute` e pelo `AuthContext` existentes;
    - 403 → a mensagem recebida, sem dados.

  Reason: BR-8, BR-9, NFR-6, DEC-0165. Rejected alternative: as quatro páginas padrão do archetype (lista, detalhe, edição, criação), que não cabem numa consulta somente de leitura.
- **D-14** Rota Next.js e `auth-middleware`:
  - A página chama `/api/authorization-summary/interactions` (`API_BASE_URL = '/api'`, como o archetype manda). A rota repassa ao `api` com o mesmo cabeçalho `Authorization` e devolve o corpo e o status sem alterar.
  - O `web/src/lib/auth-middleware.ts`, que o archetype descreve e que as rotas de widgets importam mas não existe, é criado com essas duas funções. O endereço do `api` vem de `BACKEND_API_URL`.
  - Reason: padrão do archetype; o token não sai do servidor Next.js para outro domínio.
  - Rejected alternative: chamar o `api` direto do navegador (CORS e endereço do `api` exposto).

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java`, com `// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes` na primeira linha e o slug no Javadoc da classe.

**Montagem:**
- Spring Boot + H2 (migrações Flyway), perfil `test`, `@AutoConfigureMockMvc`.
- `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` (sem mudança) e de uma configuração própria com `ScriptedPendingAuthorizationSummaryReader` `@Primary` e `StubJwtDecoder.Registrar`.
- Conta-base, antes de cada teste:
  - no `FakeMasterDataClient`: referência cruzada 12345678901 → cliente 123456789, com o cartão fictício 9999000000007001;
  - conta 12345678901 com limites "5000.00" e "1000.00";
  - cliente 123456789 "MARIA EXEMPLO", "RUA DAS FLORES 100", "CENTRO SAO PAULO SP", "(11) 90000-0000";
  - Resumo por JDBC: 3 / 1800.00 / 1 / 200.00 / saldo de crédito 1800.00 / saldo de saque 0.00.
- `error_log` e as tabelas do Resumo e do Detalhe são limpos antes de cada teste. Os contadores do substituto e do leitor são zerados.
- Cada teste envia `POST /api/account-authorization-summary/interactions` com o token `ACCOUNT_SUMMARY_TOKEN`, salvo em AC-14.
- Os valores são comparados como `BigDecimal` (`compareTo`) e com escala 2 no JSON lido de forma exata.

**O que todo erro verifica:**
- O status, o `error_code` e a mensagem exata.
- A mensagem sem códigos técnicos: não contém `error_code`, "Resp", "Reas" nem "COPA".
- Nenhum `customer`, `account` nem `summary` na resposta.
- O número de chamadas a cada consulta.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac1_exibe_cliente_e_limites_da_conta_sem_numero_do_cartao | API (integração) |
| AC-2 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac2_exibe_resumo_do_resumo_e_nao_altera_nada | API (integração) |
| AC-3 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac3_sem_resumo_exibe_mensagem_e_campos_do_resumo_em_branco | API (integração) |
| AC-4 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac4_id_em_branco_pede_o_id_sem_consultar | API (integração) |
| AC-5 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac5_id_nao_numerico_recusado_sem_consultar | API (integração) |
| AC-6 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac6_id_sem_11_digitos_recusado_e_zeros_a_esquerda_aceitos | API (integração) |
| AC-7 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac7_conta_fora_da_referencia_cruzada_nao_encontrada | API (integração) |
| AC-8 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac8_conta_fora_do_cadastro_de_contas_nao_encontrada | API (integração) |
| AC-9 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac9_cliente_nao_encontrado_sem_dados | API (integração) |
| AC-10 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac10_falha_tecnica_em_cada_consulta_registra_um_erro_critico | API (integração) |
| AC-11 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac11_nova_consulta_substitui_mensagem_e_dados_anteriores | API (integração) |
| AC-12 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac12_f3_e_voltar_ao_menu_levam_ao_menu_sem_consultar | API (integração) |
| AC-13 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac13_tecla_sem_funcao_responde_tecla_invalida_sem_consultar | API (integração) |
| AC-14 | api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java::test_ac14_sem_autenticacao_ou_sem_permissao_recusado_e_com_permissao_consulta | API (integração) |

O que alguns testes verificam além do resumo da tabela:
- **AC-1:**
  - HTTP 200, sem `message` nem `error_code`.
  - `account.account_id` 12345678901, `customer.customer_id` 123456789, nome, as duas linhas do endereço e o telefone exatos.
  - `credit_limit` 5000.00 e `cash_credit_limit` 1000.00.
  - O corpo inteiro não contém "9999000000007001".
  - Uma chamada a cada consulta, na ordem da BR-2.
  - `error_log` vazio.
- **AC-2:**
  - O `summary` traz 3, 1800.00, 1, 200.00, 1800.00 e 0.00.
  - Os valores do Resumo diferem de propósito dos da Conta: o Resumo semeado tem `credit_limit` 9999.00, e a resposta continua com o limite 5000.00 da Conta.
  - A linha de `pending_authorization_summary` é comparada coluna a coluna antes e depois e não muda; `pending_authorization_detail` continua vazia.
  - O substituto de EXT-1 não tem operação de escrita.
- **AC-3:**
  - HTTP 200 com `customer` e `account`; sem `summary` (o campo é omitido, e não zerado).
  - A mensagem é "Não há autorizações pendentes para a conta 12345678901.".
  - Nenhum `error_code`; `pending_authorization_summary` continua sem linhas; `error_log` vazio.
- **AC-4:** `account_id` ausente, "" e "   " → 422 "Informe o ID da conta.", `focus_field` "account_id"; zero chamadas.
- **AC-5:** "1234567890A", "12345 67890" e "-1234567890" → 422 "O ID da conta deve ser numérico."; zero chamadas.
- **AC-6:**
  - "1234567890" e "123456789012" → 422 "O ID da conta deve ter 11 dígitos."; zero chamadas.
  - "00000000001" é consultado: uma chamada a `lookupCardXrefByAccount(1)`, e a resposta é 404 "Conta 00000000001 não encontrada.".
- **AC-7:**
  - 404 "Conta 99999999999 não encontrada.", `account_id` "99999999999" e `focus_field` "account_id".
  - Uma chamada à referência cruzada; zero à conta, ao cliente e ao Resumo.
  - `error_log` vazio.
- **AC-8:** 404 com a mensagem do critério; zero chamadas ao cliente e ao Resumo; `error_log` vazio.
- **AC-9:** 404 "Cliente 123456789 não encontrado."; zero chamadas ao Resumo; sem `account` nem `customer`; `error_log` vazio.
- **AC-10:** quatro cenários, um por fonte com falha simulada. Em cada um:
  - HTTP 503 e a mensagem exata do critério.
  - Zero chamadas às consultas seguintes; nenhum dado.
  - Exatamente uma linha em `error_log`: `CRITICAL`, código V001/V002/V003/V004, `event_key` "12345678901" e `error_code_1` igual à operação.
  - A linha não contém "MARIA EXEMPLO", "RUA DAS FLORES", "(11) 90000-0000" nem o número do cartão.
- **AC-11:**
  - 99999999999 → 404; depois 12345678901 → 200, sem `message` e com os dados de AC-1 e AC-2.
  - Depois de um 503 simulado e da falha desligada, a mesma consulta volta a 200.
- **AC-12:**
  - PF3 e BACK_TO_MENU, com `account_id` ausente e com "12345678901" → 200 com `navigation` {`main_menu`, `/menu`}.
  - Nenhum dado; zero chamadas a qualquer consulta.
- **AC-13:**
  - PF5, PF7, PF8 e PF12 com "12345678901" → 422 "Tecla inválida.", `error_code` `invalid_key`; zero chamadas.
  - Uma ação desconhecida ("XYZ") tem o mesmo resultado.
- **AC-14:**
  - Sem cabeçalho e com token inválido → 401 `unauthenticated`.
  - Token só com `authorization-read` e token só com `fraud-marking` → 403 `forbidden`.
  - Nas recusas, zero chamadas e nenhum dado.
  - Com `ACCOUNT_SUMMARY_TOKEN` → 200 com os dados de AC-1.

**Fora do teste automático (componente `web`, sem executor de testes):**
- O botão "Voltar ao menu" sempre visível e a tecla F3 no navegador (AC-12).
- A tela que mantém o ID e os dados em "Tecla inválida." (AC-13).
- A formatação pt-BR (AC-1 a AC-3).

São verificados no `lint` (`npm run lint`), na revisão de código e por uma verificação manual descrita em T-08 (ver Riscos).

## Risks
- **Suposições de `stories.md`:** nenhum valor está marcado como suposição a aprovar; não há suposição pendente.
- **Partes de AC-12 e AC-13 só no navegador** (ação sempre visível, F3 capturada, tela mantida em "Tecla inválida.") não têm teste automático, porque o `web` só roda o `lint` — mitigation: a decisão de navegar e de manter a tela é do `api` e é testada (D-2). O botão é renderizado fora de qualquer condição. T-08 descreve a verificação manual (F3, F5, F7, F8, F12 e o botão, com e sem dados). Incluir um executor de testes no `web` exigiria dependência nova e decisão própria.
- **Teclas de função do navegador:** F1, F5, F11 e F12 têm ações próprias do navegador ou do sistema. Algumas, como F12 com as ferramentas de desenvolvedor abertas ou F11 em tela cheia, podem não ser interceptáveis em todos os navegadores — mitigation: `preventDefault` no `keydown`. A ação visível "Voltar ao menu" existe justamente para isso (DEC-0165).
- **Contrato do consumidor com a Account & Card Master Data (D-6):** a operação por conta e os campos do cliente são do lado consumidor e precisam ser reconciliados quando a aplicação existir — mitigation: o contrato está em `contracts.yaml` (API-2) e o substituto o honra; a troca é só do adaptador.
- **Conta com mais de um cartão:** a regra "menor número de cartão" é técnica. Ela não muda nada visível, porque o cartão não é exibido e o cliente é o mesmo em todos os cartões da conta, mas pode divergir se cartões da mesma conta tiverem clientes diferentes — mitigation: está registrada no contrato; levar à spec se acontecer.
- **Textos de 401/403 desta rota (D-8)** ("Usuário não autenticado.", "Usuário sem permissão para a consulta de conta e resumo de autorizações.") não estão na spec, que só diz "a consulta é recusada" — mitigation: textos curtos e sem código técnico, num único lugar (`SecurityConfig`); trocar é uma linha.
- **Login com o provedor corporativo no `web`:** o `AuthContext` do archetype obtém o token de `/api/auth/login`, que não existe no `api`. O login e a sessão são da Security & Navigation (Out of scope), e o token precisa ter o escopo `account-authorization-summary` — mitigation: a página só repassa o cabeçalho `Authorization`. O teste de fumaça com um token real do provedor entra no checklist de implantação.
- **`web/src/lib/auth-middleware.ts` ausente:** as rotas de widgets já o importam e ele não existe. A criação em T-07 pode conflitar com uma versão futura do archetype — mitigation: só as duas funções que o archetype descreve, com as assinaturas dele.
- **Precisão dos valores no navegador:** números JSON viram `double` em JavaScript. `numeric(15,2)` tem até 15 dígitos significativos, que o `double` representa sem perda — mitigation: valores acima disso não cabem nas colunas; a formatação não faz conta.
- **Origem no Registro de erro:** `program_id`/`transaction_id` continuam `COPAUA0C`/`CP00` também para V001 a V004 — mitigation: a origem é identificada pelo código de localização (D-7), como na 005.
- **Mudança no `SecurityConfig` e na porta de dados mestres** afeta a partida de todos os testes (001 a 005) — mitigation: mudanças aditivas; textos da 005 mantidos; T-01, T-02 e T-06 rodam a suíte inteira.
- **Criptografia em trânsito do número do cartão (DEC-0051):** depende do TLS entre o `api` e a Account & Card Master Data, que é infraestrutura, e não tem teste aqui — mitigation: o cartão não sai do serviço nem vai a log; checklist de implantação.
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic) — mitigation: D-1 e D-10; pedir a revisão da constituição.
