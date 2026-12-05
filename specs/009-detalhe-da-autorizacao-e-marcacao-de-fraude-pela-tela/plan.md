# Plan: Detalhe da autorização e marcação de fraude pela tela

- **Feature:** 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
- **Spec:** specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/spec.md

## Technical summary
A funcionalidade tem uma parte em cada componente e segue o padrão já entregue pela 007 (uma operação de interação por tela, decidida no servidor).

No componente `api` (Java 21, Spring Boot), uma operação HTTP nova, `POST /api/authorization-detail/interactions` (API-1, `interact-authorization-detail`), processa cada interação do detalhe, como o legado CPVD (COPAUS1C) processava a tecla de atenção:
- ENTER: valida a seleção (ID da conta + chave da autorização, BR-1) e lê o Detalhe de autorização pendente (`pending_authorization_detail`, tabela existente) por conta, data e hora da autorização.
- PF8: lê o Detalhe seguinte da mesma conta na ordem da lista (data e hora da autorização decrescentes) e devolve a nova seleção.
- PF5: exige também o escopo `fraud-marking` (005). Numa única transação, bloqueia o Detalhe, decide a ação pelo status de fraude gravado (BR-7), monta o Registro de fraude pelas regras da 005 (o mesmo `FraudMarkingRequestValidator` e o mesmo `AuthorizationFraudService.toRecord`), cria ou atualiza `authorization_fraud` e grava `auth_fraud`/`fraud_report_date` no Detalhe. Qualquer falha desfaz tudo (BR-9, NFR-1).
- PF3 e a abertura sem seleção: devolvem o endereço da lista de autorizações pendentes, sem ler nada.
- Outra tecla: "Tecla inválida.".

A resposta tem sempre a forma da tela: mensagem em português, dados exibidos já formatados (data MM/DD/AA, status A/D com a cor, motivo com a descrição de BR-3), seleção, navegação e o indicador `keep_display`, que manda a tela manter o que já exibe. Cada falha técnica deixa um único erro crítico novo (W001 a W003) no Registro de erro.

A operação usa o *resource server* JWT já configurado e a permissão já existente da 007 (`account-authorization-summary`); nenhuma permissão nova.

No componente `web` (Next.js), uma página nova `/authorization-detail?account_id=…&authorization_key=…` mostra o detalhe:
- envia ENTER ao abrir e Enter/F1 a F12 à operação, por uma rota Next.js que repassa o token;
- não tem ações visíveis (DEC-0176);
- formata o valor em pt-BR;
- navega para a lista quando a resposta manda.

## Constitution compliance
- [x] Spec approved and with no open questions — gate `spec` aprovado em 2026-12-05. Q-1 a Q-9 respondidas (DEC-0175 a DEC-0183). `stories.md` não marca nenhum valor como suposição a aprovar: todos citam a spec ou uma decisão.
- [x] Every AC has a test strategy (table below). Comportamentos só do navegador (captura das teclas F, cor na tela, manter a tela em `keep_display`, formatação pt-BR) não têm teste automático: o componente `web` não tem executor de testes (o comando é só o `lint`). A decisão de cada um é tomada e testada no `api` (D-2). Ver Riscos.
- [x] No new dependency, or justified in Decisions — nenhuma. O `api` usa Spring Data JPA, Spring Security OAuth2 *resource server* e Jackson, já no `api/pom.xml`. O `web` usa só o que está no `package.json`.
- [ ] Monetary values in cents — não atendido. A spec exige decimal exato (NFR-1, DEC-0048), e o Detalhe e o Registro de fraude já guardam `numeric(12,2)` em `BigDecimal` (001, 004). O valor aprovado sai como número JSON com duas casas (D-9), como na 007.
- [ ] Inputs validated by Pydantic; correct HTTP status codes — Pydantic não se aplica (componente Java). Toda entrada é validada pelo serviço antes de qualquer leitura (BR-1, NFR-3): a ação, o ID da conta e a chave da autorização chegam como texto cru (D-4). Status HTTP: 200 sucesso, navegação e "última autorização"; 422 identificação inválida e tecla inválida; 404 autorização não encontrada; 403 PF5 sem permissão; 503 falha técnica; 401/403 da cadeia de segurança (D-3).
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido. Segue-se o que `context.md` declara: `api` Java Spring Boot (`mvn -q test`) e `web` Next.js (`npm run lint`), com nomes em inglês como no código de 001 a 007 (D-1).
- Segurança:
  - Nenhum segredo nem token real; os testes usam o `StubJwtDecoder` da 005/007 e só dados fictícios (cartão 9999000011112222).
  - O número do cartão nunca sai do `api`: não está na resposta, não vai ao Registro de erro (a chave do evento é conta e chave da autorização) nem ao log (NFR-3, D-8).
  - Nenhuma permissão nova; o PF5 exige a permissão já existente da 005 (BR-10).
- Simplicidade: só o que a spec pede. Fica fora: a lista de autorizações pendentes (008), PF7 no detalhe, ações visíveis, mensagem de confirmação, histórico das marcações, notificação à Gestão de fraude e qualquer mudança na operação da 005.
  - Reaproveita-se: as tabelas existentes sem migração; o `FraudMarkingRequestValidator` e o `AuthorizationFraudService.toRecord` da 004/005; o `AuthorizationFraudRepository.updateFraudIndicator`; o `ErrorLogService`; o `Clock`; a cadeia de segurança; o `auth-middleware` do `web`; e os substitutos de teste `StubJwtDecoder` e `MutableClock`.

## Affected components
Os componentes **api** e **web** são afetados. Cada arquivo tem o caminho completo a partir da raiz do repositório.

**Mudança de arquitetura:** nenhuma camada nova, nenhum componente novo, nenhum sistema externo novo. A relação `web.services` → rota Next.js → `api.controller` já existe desde a 007. Nenhuma tabela nova, nenhuma coluna nova, nenhuma migração.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java` | Novo: testes de aceitação AC-1 a AC-24 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Mudança aditiva: token fictício `ACCOUNT_SUMMARY_FRAUD_MARKING_TOKEN`, com os escopos `account-authorization-summary fraud-marking`; os tokens da 005 e da 007 não mudam |
| api | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java` | Novo: substituto da porta `PendingAuthorizationDetailReader`. Delega ao adaptador real (bean `jpaPendingAuthorizationDetailReader`), falha quando o teste manda e conta as leituras |
| api | `api/src/test/java/com/example/demo/authorization/support/ScriptedScreenFraudMarkingWriter.java` | Novo: substituto da porta `ScreenFraudMarkingWriter`. Delega ao adaptador real (bean `jpaScreenFraudMarkingWriter`) e falha, dentro da transação corrente, na próxima inserção, atualização do Registro de fraude ou atualização do Detalhe, quando o teste manda |
| api | `api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java` | Novo: porta de leitura do Detalhe: `findSelected(accountId, date, time)` e `findNext(accountId, date, time)` (`Optional`; falha técnica = exceção) |
| api | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingWriter.java` | Novo: porta das gravações da marcação pela tela, todas na transação corrente: `fraudRecordExists`, `insertFraudRecord`, `updateFraudIndicator`, `updateDetailFraudStatus` |
| api | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Novos métodos: `findSelected` (conta, data, hora), `findNext` (o seguinte da mesma conta, D-6) e `findSelectedForUpdate` (`@Lock(PESSIMISTIC_WRITE)`). O `countByAccountId` da 001 não muda |
| api | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java` | Novo: adaptador da porta de leitura, `@Transactional(readOnly = true)`, sem bloqueio e sem gravação |
| api | `api/src/main/java/com/example/demo/repository/JpaScreenFraudMarkingWriter.java` | Novo: adaptador da porta de gravação, `Propagation.MANDATORY`. A existência da chave é lida com `PESSIMISTIC_WRITE`. A inserção é `persist` + `flush` (nunca `merge`). A atualização do Registro reusa `AuthorizationFraudRepository.updateFraudIndicator` (uma linha, senão falha). A atualização do Detalhe é um `UPDATE` só de `auth_fraud` e `fraud_report_date` pelo `id` (uma linha, senão falha) |
| api | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java` | Novo: a unidade de trabalho de PF5 (`@Transactional`), descrita em D-7 |
| api | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` | Novo: falha da unidade, com a operação que falhou (`error_code_1`) e o detalhe técnico (`error_code_2`). É `RuntimeException`, portanto desfaz a transação |
| api | `api/src/main/java/com/example/demo/enums/DetailScreenAction.java` | Novo: ENTER, PF1 a PF12. A leitura de um texto ausente ou desconhecido devolve "tecla inválida" |
| api | `api/src/main/java/com/example/demo/enums/DetailScreenOutcome.java` | Novo: os resultados da tela, cada um com o status HTTP, o `error_code`, a mensagem e o `keep_display` (tabela em "Data model") |
| api | `api/src/main/java/com/example/demo/enums/ReasonDescription.java` | Novo: a tabela de exibição dos motivos de BR-3 e "DESCONHECIDO" fora dela. O `ReasonCode` da 001 não muda |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novos W001 a W003 (`CRITICAL`, `DB`); os demais não mudam |
| api | `api/src/main/java/com/example/demo/dto/AuthorizationDetailInteractionDto.java` | Novo: pedido (`action`, `account_id`, `authorization_key`, todos como texto) |
| api | `api/src/main/java/com/example/demo/dto/AuthorizationDetailScreenDto.java` | Novo: resposta (`account_id`, `authorization_key`, `message`, `error_code`, `keep_display`, `navigation`, `authorization`). Tem as classes internas `Navigation` e `AuthorizationView`, nomes JSON em snake_case, campos nulos omitidos e `@JsonIgnore` no status HTTP |
| api | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Nova propriedade `pendingAuthorizationListUrl` (`authorization.pending-authorization-list-url`) |
| api | `api/src/main/resources/application.properties` | `authorization.pending-authorization-list-url=${PENDING_AUTHORIZATION_LIST_URL:/pending-authorizations}` |
| api | `api/src/main/java/com/example/demo/service/AuthorizationDetailService.java` | Novo: a interação inteira (D-2 a D-9) |
| api | `api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java` | Novo: `POST /api/authorization-detail/interactions`. Lê o corpo como DTO tolerante e passa ao serviço se a autenticação tem `SCOPE_fraud-marking`. Devolve o status do resultado |
| api | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | `/api/authorization-detail/**` exige `SCOPE_account-authorization-summary`. Nessa rota, 401/403 respondem na forma da tela (`error_code` e `message`), com os textos da 007 (D-3). As rotas da 005 e da 007 não mudam |
| web | `web/src/types/authorization-detail.ts` | Novo: tipos do pedido e da resposta (API-1) |
| web | `web/src/app/api/authorization-detail/interactions/route.ts` | Novo: `POST`, que repassa o corpo à API-1 com o `Authorization` e devolve o corpo e o status recebidos |
| web | `web/src/services/authorizationDetailService.ts` | Novo: `interact(action, accountId, authorizationKey)`. Não lança erro em 401, 403, 404, 422 e 503 |
| web | `web/src/app/authorization-detail/page.tsx` | Novo: a tela do detalhe (D-11) |

Reaproveitado sem mudança:
- `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java`
- `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java`
- `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java`
- `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java`
- `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java`
- `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java`
- `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java`: só o `toRecord` estático
- `api/src/main/java/com/example/demo/service/ErrorLogService.java`
- `api/src/main/java/com/example/demo/config/ClockConfig.java`
- `api/src/test/java/com/example/demo/authorization/support/MutableClock.java`
- `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java`: só a configuração `FakePortsConfiguration`
- `web/src/lib/auth-middleware.ts`
- `web/src/components/ProtectedRoute.tsx`

**Impacto em funcionalidades entregues.**
- **Supersedes (BR-13 da 005):** a 009 só passa a aceitar, numa operação própria, usuários com o escopo `fraud-marking`. A operação `/api/fraud-markings` da 005 continua com a mesma permissão, os mesmos textos e a mesma recusa. Nenhum teste da 005 verifica que só a Gestão de fraude tem o escopo; `test_ac18_*` de `FraudMarkingAcceptanceTest` continuam valendo sem ajuste. Atribuir o escopo aos perfis humanos é configuração do provedor (Riscos).
- **Mudanças aditivas:** `StubJwtDecoder`, `ErrorLocation`, `AuthorizationProperties`, `application.properties` e `PendingAuthorizationDetailRepository` compilam com os testes de 001 a 007. Por isso T-01, T-02 e T-03 rodam a suíte inteira.
- **`SecurityConfig`:** afeta os testes 401/403 da 005 (`FraudMarkingAcceptanceTest`) e da 007 (`AccountAuthorizationSummaryAcceptanceTest`). Os textos e a forma dessas rotas são mantidos, e T-07 roda a suíte inteira.
- **Novos beans:** os novos adaptadores e a unidade de PF5 sobem em todos os contextos (`ApplicationDefaultContextTest`); T-07 roda a suíte inteira.
- **Contradições:** a spec não contradiz nenhum elemento de outra funcionalidade fora do que "Supersedes" lista. O BR-12 da 005 ("não altera o Detalhe") é da operação da 005, que continua sem alterar o Detalhe. A atualização do Registro de fraude segue a atualização parcial da 004/005 (DEC-0006). Não há pré-requisito P-n.

## Contracts
Forma técnica completa em `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/contracts.yaml`. Não há evento nem API consumida.

**Exposta (API-1)** — `Authorization: Bearer <JWT>` com o escopo `account-authorization-summary`; PF5 exige também `fraud-marking`.

| Method | Route | Input | Output | Errors |
| --- | --- | --- | --- | --- |
| POST | /api/authorization-detail/interactions | `AuthorizationDetailInteraction` {`action`: ENTER, PF1..PF12; `account_id`: texto; `authorization_key`: texto AAAAMMDDHHMMSSmmm} | 200 `AuthorizationDetailScreen` em três casos: com `authorization` (ENTER, PF8 com próxima, PF5 com sucesso); com `navigation` {`target` pending_authorization_list, `url`} (PF3, abertura sem seleção); com a mensagem "Esta já é a última autorização." e `keep_display` | 422 `authorization_selection_invalid`, `invalid_key`; 404 `authorization_not_found`; 403 `fraud_marking_forbidden`; 503 `authorization_unavailable`, `next_authorization_unavailable`, `fraud_marking_failed`; 401 `unauthenticated`; 403 `forbidden` (todos na forma `AuthorizationDetailScreen`) |

`AuthorizationDetailView` (o `authorization` da resposta):
- `auth_date`: "03/15/26".
- `approval_status`: A ou D.
- `approval_status_color`: green ou red.
- `reason_code`: como gravado.
- `reason_description`.
- `approved_amount`: número com duas casas.
- `card_expiry_date`: como gravada.
- `fraud_status`: F ou R; ausente quando em branco.
- `fraud_report_date`: "03/18/26"; só com F ou R.

Nenhum outro dado da autorização vai na resposta (BR-2): nem hora, nem cartão, nem valor da transação, nem comerciante.

| Tipo | Id | Tabela | Uso |
| --- | --- | --- | --- |
| Tabela | ENT-1 | `pending_authorization_detail` (V1, sem mudança de esquema) | leitura por (`account_id`, `authorization_date`, `authorization_time`) e a seguinte na ordem decrescente; em PF5, `SELECT … FOR UPDATE` e `UPDATE` só de `auth_fraud` e `fraud_report_date` |
| Tabela | ENT-2 | `pending_authorization_summary` (V1, sem mudança) | em PF5, só leitura do `customer_id` da conta |
| Tabela | ENT-3 | `authorization_fraud` (V3, sem mudança) | em PF5, `INSERT` do registro inteiro ou `UPDATE` só de `auth_fraud` e `fraud_report_date`, na mesma transação do Detalhe |
| Tabela | ENT-4 | `error_log` (V2, sem mudança) | um W001, W002 ou W003 por falha técnica; nada nos demais casos |

## Data model
- **Sem migração.** As quatro tabelas são usadas como estão. `auth_fraud` (`char(1)`, sem restrição) passa a receber F ou R, e `fraud_report_date` a data do sistema, só por PF5.
- **Seleção** (D-4):
  - `account_id`: exatamente 11 dígitos ASCII.
  - `authorization_key`: exatamente 17 dígitos ASCII, `AAAAMMDD` + `HHMMSSmmm`. A data precisa existir (resolução estrita) e a hora precisa ter HH 00–23, MM e SS 00–59. A chave é a identidade do Detalhe (`authorization_date` + `authorization_time`).
- **`DetailScreenAction`:** `ENTER`, `PF3`, `PF5` e `PF8` com função; `PF1`, `PF2`, `PF4`, `PF6`, `PF7` e `PF9` a `PF12` sem função. `fromRequest(String)`: valor ausente, vazio ou fora da lista → sem função. Só os nomes exatos.
- **`ReasonDescription`** (BR-3): 0000 aprovada, 3100 cartão não encontrado, 4100 fundos insuficientes, 4200 cartão inativo, 4300 conta encerrada, 5100 fraude de cartão, 5200 fraude de comerciante, 9000 outra condição. Qualquer outro código gravado (inclusive "7777") → "DESCONHECIDO", com o código como está gravado.
- **`DetailScreenOutcome`:**

  | Resultado | HTTP | `error_code` | Mensagem | `keep_display` | Dados |
  | --- | --- | --- | --- | --- | --- |
  | `FOUND` | 200 | — | — | não | `authorization` |
  | `MARKED` | 200 | — | — (DEC-0182) | não | `authorization` com o novo status |
  | `LAST_AUTHORIZATION` | 200 | — | Esta já é a última autorização. | sim | nenhum |
  | `NAVIGATE_TO_LIST` | 200 | — | — | — | `navigation` |
  | `SELECTION_INVALID` | 422 | `authorization_selection_invalid` | Não foi possível identificar a autorização selecionada. Volte à lista e selecione-a novamente. | não | nenhum |
  | `INVALID_KEY` | 422 | `invalid_key` | Tecla inválida. | sim | nenhum |
  | `AUTHORIZATION_NOT_FOUND` | 404 | `authorization_not_found` | Autorização não encontrada. | não | nenhum |
  | `FRAUD_MARKING_FORBIDDEN` | 403 | `fraud_marking_forbidden` | Usuário sem permissão para reportar ou remover fraude. | sim | nenhum |
  | `AUTHORIZATION_UNAVAILABLE` | 503 | `authorization_unavailable` | Erro de sistema ao consultar a autorização. Tente novamente. | não | nenhum |
  | `NEXT_AUTHORIZATION_UNAVAILABLE` | 503 | `next_authorization_unavailable` | Erro de sistema ao consultar a próxima autorização. Tente novamente. | sim | nenhum |
  | `FRAUD_MARKING_FAILED` | 503 | `fraud_marking_failed` | Erro de sistema ao atualizar a marcação de fraude. Nada foi alterado. Tente novamente. | sim | nenhum |

  Todas as respostas devolvem `account_id` como recebido e `authorization_key`: a recebida ou, em `FOUND` depois de PF8, a nova.
- **`ErrorLocation`** (novos; nível `CRITICAL`; subsistema `DB`; mensagem até 50 caracteres):

  | Código | Mensagem | Quando |
  | --- | --- | --- |
  | W001 | AUTH DETAIL VIEW READ FAILED | falha técnica na leitura da autorização selecionada (ENTER) |
  | W002 | AUTH DETAIL NEXT READ FAILED | falha técnica na leitura da próxima autorização (PF8) |
  | W003 | AUTH DETAIL FRAUD MARK FAILED | qualquer falha da unidade de PF5 (D-7) |

- **Linha do `error_log`:**
  - `event_key` = `<account_id>|<authorization_key>` (ex.: `12345678901|20260315143005123`), nunca o número do cartão.
  - `error_code_1` = a operação que falhou: `read-selected-authorization`, `read-next-authorization`, `lock-selected-authorization`, `read-customer`, `build-fraud-record`, `insert-fraud-record`, `update-fraud-record` ou `update-detail-fraud-status`.
  - `error_code_2` = o SQLState da primeira `SQLException` da cadeia, se houver, e os nomes simples da classe da exceção e da causa raiz (ex.: `40001/CannotAcquireLockException/SQLException`). Em `build-fraud-record`, é o nome da regra da 005 violada.
  - Nunca a mensagem da exceção.
  - `program_id`/`transaction_id` continuam os de `ErrorLogService`.

## Decisions
- **D-1** Stack e convenções dos componentes de `context.md`:
  - `api`: Java 21, Spring Boot, JUnit 5, AssertJ, MockMvc, nomes em inglês e as camadas do `api/archetype.md`.
  - `web`: Next.js 15, React 19, TypeScript, os padrões do `web/archetype.md` e os da tela da 007.
  - Reason: é o código de 001 a 007.
  - Rejected alternative: Python/FastAPI da constituição, que não existe no repositório.
- **D-2** Interação decidida no servidor, como na 007:
  - Uma única operação recebe a ação e a seleção e decide tudo: navegar, validar, ler, marcar ou "Tecla inválida.".
  - A resposta diz à tela o que fazer: substituir os dados, só trocar a mensagem (`keep_display`) ou navegar.
  - A seleção (conta e chave) fica com a tela e volta em cada interação, como a COMMAREA do legado. O servidor não guarda estado e revalida a seleção a cada vez.
  - Reason: AC-10, AC-11, AC-13, AC-14, AC-16 e AC-20 a AC-23 ficam testáveis no `api`. O `web` só roda `lint`, e um executor de testes seria dependência nova.
  - Rejected alternatives: teclas tratadas só no navegador (sem teste); seleção guardada em sessão no servidor (a cadeia é *stateless*, `SessionCreationPolicy.STATELESS`).
- **D-3** Status HTTP e forma única:
  - Toda resposta da rota, inclusive 401/403 da cadeia de segurança, tem a forma `AuthorizationDetailScreen`.
  - Os textos de 401/403 são os da 007 ("Usuário não autenticado.", "Usuário sem permissão para a consulta de conta e resumo de autorizações."), porque a permissão é a mesma.
  - O 403 de PF5 sem `fraud-marking` vem do serviço, com `error_code` `fraud_marking_forbidden` e `keep_display`, para a tela continuar exibindo a autorização (AC-23).
  - "Esta já é a última autorização." responde 200: não é recusa nem falha (BR-5).
  - Reason: um mesmo status (403) com duas formas não cabe no contrato, e a tela precisa de uma única forma.
  - Rejected alternative: manter o `AccessError` da 005/007 nesta rota (403 com duas formas); 200 em tudo (esconderia as falhas dos monitores).
- **D-4** Ordem de avaliação de uma interação (nada é lido antes de o passo correspondente passar):
  1. `PF3` → `NAVIGATE_TO_LIST`, com `?account_id=` só se o ID da conta é válido; nada é lido (AC-14).
  2. `account_id` e `authorization_key` ambos ausentes, vazios ou só de espaços → `NAVIGATE_TO_LIST` sem conta; nada é lido (AC-5; equivale ao EIBCALEN = 0 do legado, CLM-0949).
  3. Ação sem função, ausente ou desconhecida → `INVALID_KEY` (AC-16).
  4. Seleção inválida (Data model) → `SELECTION_INVALID`; nada é lido e nada vai ao Registro de erro (AC-6, BR-11).
  5. ENTER, PF8 ou PF5.

  Reason: BR-1, BR-6, CLM-0949, CLM-0960. Rejected alternative: aparar espaços da seleção (a lista entrega a chave exata).
- **D-5** ENTER (AC-1 a AC-4, AC-7, AC-8, AC-15):
  - `findSelected`: vazio → `AUTHORIZATION_NOT_FOUND`, sem Registro de erro; exceção → `AUTHORIZATION_UNAVAILABLE` e um W001.
  - Sempre relê do banco, de modo que Enter mostra os dados como estão gravados no momento (AC-15).
  - Leitura `readOnly`, sem bloqueio: exibir não altera nada (AC-1).
- **D-6** PF8 e a ordem da lista (BR-5, AC-10 a AC-13):
  - A próxima é o Detalhe da mesma conta com (`authorization_date`, `authorization_time`) imediatamente menor que a chave da seleção, na ordem decrescente: a mais recente primeiro.
  - É a ordem da chave do legado, que guarda o complemento da data e da hora (CLM-0414, DEC-0004), percorrida por GNP (CLM-0955, CLM-0972). Também é a ordem do exemplo da spec: a autorização-base, de 15/03, vem antes da recusada, de 14/03.
  - Usa o índice único (`account_id`, `authorization_date`, `authorization_time`) da V1, com `LIMIT 1`.
  - Com próxima → `FOUND`, com a nova `authorization_key`.
  - Sem próxima → `LAST_AUTHORIZATION` com a seleção inalterada (AC-11, AC-12: a consulta filtra a conta).
  - Exceção → `NEXT_AUTHORIZATION_UNAVAILABLE`, um W002 e a seleção inalterada (AC-13).
  - Reason: BR-5 manda seguir a ordem da lista. A lista é da 008 (DEC-0179), e esta ordem precisa ser a mesma dela (Riscos).
  - Rejected alternative: ordem pelo `id` técnico (não é a ordem do legado nem a do exemplo).
- **D-7** PF5: a unidade de trabalho `ScreenFraudMarkingUnit.toggle(accountId, date, time)`, `@Transactional`, na ordem:
  1. Bloqueia o Detalhe com `findSelectedForUpdate`. Vazio → `AUTHORIZATION_NOT_FOUND`, sem gravar e sem Registro de erro.
  2. Decide a ação pelo `auth_fraud` gravado, e não pelo que a tela exibe (BR-7): nulo ou branco → reportar (F/Y); F ou R → remover (R/N). Assim, AC-19 remove de novo.
  3. Lê o `customer_id` do Resumo da conta (BR-8).
  4. Monta o pedido da 005 a partir do Detalhe e passa pelo mesmo `FraudMarkingRequestValidator`. O pedido tem a ação, o cartão, as data e hora originais, os demais dados, o `match_status`, a conta e o cliente.
     - O resultado é o mesmo da 005: AUTHTS com o século corrente, cortes de tamanho e `match_status` P/D → N.
     - O registro é montado por `AuthorizationFraudService.toRecord`, com a data de relato `LocalDate.now(clock)`.
     - Se o validador recusar, a unidade falha (`build-fraud-record`).
  5. `fraudRecordExists` (leitura com bloqueio). Sem registro → `insertFraudRecord`. Com registro → `updateFraudIndicator`, só do indicador e da data (DEC-0006).
  6. `updateDetailFraudStatus(id, F|R, hoje)`, exatamente uma linha.
  7. *Commit* → `MARKED`, com o Detalhe atualizado e sem mensagem (DEC-0182).

  Regras de falha:
  - Qualquer exceção nos passos 1 a 6, exceto o "não encontrado", vira `ScreenFraudMarkingException(operação, detalhe)`, e a transação é desfeita por inteiro: nem o Registro de fraude nem o Detalhe mudam (AC-20, AC-21, AC-22, NFR-1).
  - Depois do *rollback*, o serviço grava um único W003 (o `ErrorLogService` usa transação própria) e responde `FRAUD_MARKING_FAILED`, com `keep_display`. Sem nova tentativa.

  Reason: BR-8, BR-9, NFR-1, DEC-0057. O `AuthorizationFraudStore` da 004/005 confirma cada gravação na sua própria transação (`REQUIRES_NEW`) e não serve para "os dois juntos ou nenhum". A inserção "tenta e, se duplicar, atualiza" da 005 também não serve dentro de uma transação, porque no PostgreSQL a violação de chave aborta a transação inteira. Por isso a existência é verificada antes.

  Rejected alternatives: chamar a operação HTTP da 005 (outra transação, mensagens com "DB2", não desfaz com o Detalhe); reusar `AuthorizationFraudStore` com `REQUIRES_NEW` (não atômico); mudar a porta da 004/005 (mexeria em duas funcionalidades entregues e nos seus substitutos de teste).
- **D-8** Permissões e segurança (BR-10, NFR-3, DEC-0178):
  - A rota exige `SCOPE_account-authorization-summary`.
  - O controlador informa ao serviço se a autenticação tem `SCOPE_fraud-marking`. Sem ele, PF5 → `FRAUD_MARKING_FORBIDDEN` antes de qualquer leitura (AC-23).
  - Nenhum escopo novo.
  - O número do cartão só existe dentro da unidade de PF5. Não vai na resposta, na chave do evento nem no log, e a mensagem das exceções nunca é registrada.
- **D-9** Formatação no `api`, para os critérios serem testados na API:
  - `auth_date`: a data original, gravada AAMMDD, é rearranjada por posição para MM/DD/AA ("260315" → "03/15/26", CLM-0976). Um valor gravado sem exatamente 6 caracteres sai como está gravado (BR-2, "sem valor padrão").
  - `fraud_report_date`: em `MM/dd/yy`.
  - `approval_status`: "A" e "green" quando `auth_response_code` = "00"; senão "D" e "red".
  - `card_expiry_date`: como gravada.
  - `approved_amount`: `BigDecimal` com escala 2, como número JSON.
  - `fraud_status` e `fraud_report_date`: só quando `auth_fraud` é F ou R (BR-4).
  - No `web`, o valor é formatado com `Intl.NumberFormat('pt-BR', {minimumFractionDigits: 2})` (150,00), e a cor vem de `approval_status_color`.
  - Rejected alternative: formatar as datas no `web` (sem teste automático).
- **D-10** Navegação para a lista (AC-5, AC-14, DEC-0179):
  - O endereço vem da propriedade `authorization.pending-authorization-list-url` (padrão `/pending-authorizations`).
  - Em PF3, ganha `?account_id=<11 dígitos>`. Na abertura sem seleção, vai sem conta.
  - A lista é da funcionalidade 008 e não é construída aqui. Quando a rota real da 008 for conhecida, muda só a variável `PENDING_AUTHORIZATION_LIST_URL`.
  - Rejected alternative: página substituta da lista no `web` (seria construir parte da lista, fora do escopo).
- **D-11** Tela (`web/src/app/authorization-detail/page.tsx`, dentro de `ProtectedRoute`):
  - Lê `account_id` e `authorization_key` do endereço (acesso direto permitido, BR-1) e envia ENTER ao abrir.
  - Um `keydown` na janela captura Enter e F1 a F12 com `preventDefault`: F3 → PF3, F5 → PF5, F8 → PF8, as demais → PFn. Sem botões de ação (DEC-0176).
  - Campos somente leitura: Data, Status (A em verde, D em vermelho), Motivo (código e descrição), Valor aprovado, Validade do cartão, Status de fraude e Data do relato.
  - Tratamento da resposta:
    - com `navigation` → `router.push(url)`;
    - `keep_display` → só troca a mensagem;
    - qualquer outra → substitui a mensagem e os dados, com o que faltar em branco;
    - com nova `authorization_key` → guarda a seleção e atualiza o endereço com `router.replace`;
    - 401 → o login, pelo `ProtectedRoute`/`AuthContext` existentes.
  - Rejected alternative: as páginas padrão do archetype (lista, edição, criação), que não cabem numa tela de detalhe com teclas.
- **D-12** Testes pela API HTTP (MockMvc com a cadeia de segurança real):
  - `@Primary`:
    - `ScriptedPendingAuthorizationDetailReader` e `ScriptedScreenFraudMarkingWriter`, que delegam aos adaptadores reais pelo nome do bean e falham quando o teste manda;
    - `MutableClock` (2026-03-20);
    - `StubJwtDecoder`.
  - Os dados são semeados por JDBC.
  - T-01 cria só as duas portas (interfaces), para os substitutos compilarem. Até os adaptadores existirem, o contexto desta classe de teste não sobe, e os testes falham. As outras classes de teste não importam esta configuração e continuam passando.
  - Reason: o padrão da 005 e da 007 e "os testes falham antes".
  - Rejected alternative: simular a falha com DDL no H2 compartilhado.

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java`, com `// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela` na primeira linha e o slug no Javadoc da classe.

**Montagem:**
- Spring Boot + H2 (migrações Flyway), `@AutoConfigureMockMvc`.
- `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` (sem mudança) e de uma configuração própria com os substitutos de D-12 e `StubJwtDecoder.Registrar`.
- Antes de cada teste:
  - `MutableClock` em 2026-03-20;
  - limpar `error_log`, `authorization_fraud`, `pending_authorization_detail` e `pending_authorization_summary`, nessa ordem;
  - zerar os roteiros e contadores dos substitutos.
- Semeado por JDBC:
  - Resumo da conta-base 12345678901 com o cliente 123456789.
  - Autorização-base: `authorization_date` 2026-03-15, `authorization_time` "143005123", chave `20260315143005123`, original "260315"/"143005123", cartão 9999000011112222, resposta 00, motivo 0000, transação e aprovado 150.00, validade "1228", `match_status` P, tipo, comerciante e ID da transação fictícios, sem fraude.
  - Autorização-recusada: 2026-03-14 "101500000", chave `20260314101500000`, original "260314", resposta 05, motivo 4100, transação 80.00, aprovado 0.00, validade "0127", `match_status` D, sem fraude.
  - Conta 10987654321 (AC-12), com um Resumo e dois Detalhes mais recentes e mais antigos que os da conta-base.
- Tokens:
  - `ACCOUNT_SUMMARY_FRAUD_MARKING_TOKEN` (os dois escopos) em todas as ações;
  - `ACCOUNT_SUMMARY_TOKEN` em AC-23;
  - sem token, `INVALID_TOKEN`, `NO_PERMISSION_TOKEN` e `AUTHORIZED_TOKEN` (só `fraud-marking`) em AC-9.

**O que todo erro verifica:**
- O status, o `error_code`, a mensagem exata e o `keep_display` da tabela.
- A mensagem sem códigos técnicos: não contém o `error_code`, "SQL", "DB2" nem "STATE".
- Nenhum `authorization` na resposta.
- O número de leituras e gravações tentadas nos substitutos.
- Antes e depois, as linhas de `pending_authorization_detail` e `authorization_fraud`, comparadas coluna a coluna.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac1_exibe_so_os_dados_pedidos_da_autorizacao_aprovada_sem_alterar_nada | API (integração) |
| AC-2 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac2_exibe_autorizacao_recusada_com_status_d_vermelho | API (integração) |
| AC-3 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac3_exibe_status_de_fraude_f_e_r_com_data_de_relato | API (integração) |
| AC-4 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac4_motivo_fora_da_tabela_exibido_como_gravado_e_desconhecido | API (integração) |
| AC-5 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac5_sem_selecao_leva_a_lista_sem_ler | API (integração) |
| AC-6 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac6_identificacao_invalida_exibe_mensagem_sem_ler | API (integração) |
| AC-7 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac7_autorizacao_inexistente_nao_encontrada_sem_registro_de_erro | API (integração) |
| AC-8 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac8_falha_tecnica_na_leitura_registra_um_erro_critico | API (integração) |
| AC-9 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac9_sem_autenticacao_ou_sem_permissao_de_consulta_recusado | API (integração) |
| AC-10 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac10_pf8_exibe_a_proxima_e_ela_passa_a_ser_a_selecionada | API (integração) |
| AC-11 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac11_pf8_na_ultima_avisa_e_mantem_a_selecao | API (integração) |
| AC-12 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac12_pf8_nao_passa_para_outra_conta | API (integração) |
| AC-13 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac13_falha_tecnica_no_pf8_mantem_a_autorizacao_e_registra_um_erro | API (integração) |
| AC-14 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac14_pf3_volta_a_lista_da_conta_sem_alterar_nada | API (integração) |
| AC-15 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac15_enter_exibe_de_novo_os_dados_como_gravados | API (integração) |
| AC-16 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac16_tecla_sem_funcao_responde_tecla_invalida_e_mantem_a_tela | API (integração) |
| AC-17 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac17_pf5_sem_fraude_reporta_cria_registro_y_e_detalhe_f | API (integração) |
| AC-18 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac18_pf5_com_f_remove_atualiza_registro_n_e_detalhe_r | API (integração) |
| AC-19 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac19_pf5_com_r_remove_de_novo_e_atualiza_a_data | API (integração) |
| AC-20 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac20_falha_na_criacao_do_registro_nada_muda_e_um_erro_critico | API (integração) |
| AC-21 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac21_falha_na_atualizacao_do_registro_nada_muda_e_um_erro_critico | API (integração) |
| AC-22 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac22_falha_no_detalhe_desfaz_o_registro_de_fraude | API (integração) |
| AC-23 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac23_pf5_sem_permissao_de_marcacao_recusado_sem_gravar | API (integração) |
| AC-24 | api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java::test_ac24_pf5_depois_de_pf8_marca_so_a_autorizacao_exibida | API (integração) |

O que alguns testes verificam além do nome:
- **AC-1:**
  - HTTP 200, sem `message`, `error_code` nem `keep_display`.
  - `authorization` tem exatamente as chaves `auth_date` "03/15/26", `approval_status` "A", `approval_status_color` "green", `reason_code` "0000", `reason_description` "aprovada", `approved_amount` 150.00 e `card_expiry_date` "1228". Não tem `fraud_status` nem `fraud_report_date`.
  - O corpo inteiro não contém "9999000011112222", "143005123" nem o comerciante.
  - As linhas do Detalhe e do Resumo não mudam; `authorization_fraud` e `error_log` continuam vazios.
- **AC-2:** "03/14/26", "D", "red", "4100", "fundos insuficientes", 0.00 e "0127".
- **AC-3:** com `auth_fraud` F e `fraud_report_date` 2026-03-18 → "F" e "03/18/26"; com R → "R" e "03/18/26".
- **AC-4:** motivo "7777" → `reason_code` "7777", `reason_description` "DESCONHECIDO", e os demais campos como em AC-1.
- **AC-5:**
  - ENTER, PF5 e PF8 sem `account_id` e sem `authorization_key` (ausentes e "") → 200 com `navigation` {`pending_authorization_list`, `/pending-authorizations`}.
  - Zero leituras; nenhum `authorization`.
- **AC-6:**
  - Os casos: `account_id` "1234567890A" com a chave da base; "12345678901" sem `authorization_key`; a chave "2026031514300512X"; a chave "20261315143005123" (mês 13).
  - Todos → 422 com a mensagem exata, zero leituras e `error_log` vazio.
- **AC-7:** a chave `20260301000000000`, que não existe → 404 "Autorização não encontrada.", sem `authorization` e com `error_log` vazio.
- **AC-8:**
  - `findSelected` roteirizado para falhar → 503 com a mensagem exata.
  - Exatamente uma linha em `error_log`: W001, `CRITICAL`, `event_key` "12345678901|20260315143005123", `error_code_1` "read-selected-authorization".
  - A linha não contém o número do cartão.
- **AC-9:**
  - Sem cabeçalho e com `INVALID_TOKEN` → 401 `unauthenticated`.
  - `NO_PERMISSION_TOKEN` e `AUTHORIZED_TOKEN` (só `fraud-marking`) → 403 `forbidden`.
  - Zero leituras e nenhum `authorization`.
  - Com `ACCOUNT_SUMMARY_TOKEN` → 200 com os dados de AC-1.
- **AC-10:**
  - PF8 a partir da base → 200, `authorization_key` "20260314101500000" e os dados de AC-2.
  - Em seguida, PF5 com a seleção devolvida → só a recusada fica com `auth_fraud` F, e a base não muda.
- **AC-11:** PF8 a partir da recusada → 200, a mensagem exata, `keep_display` true, `authorization_key` igual à da recusada e nenhum `authorization`.
- **AC-12:** com os Detalhes da conta 10987654321 semeados antes e depois na ordem, o resultado é o de AC-11, e o corpo não contém "10987654321".
- **AC-13:** `findNext` roteirizado para falhar → 503 com a mensagem exata, `keep_display` true, a seleção da base e um único W002.
- **AC-14:**
  - PF3 a partir da base, e PF3 depois de um PF8 (com a seleção devolvida) → `navigation.url` "/pending-authorizations?account_id=12345678901".
  - Zero leituras no PF3; tabelas inalteradas.
- **AC-15:**
  - Dois ENTER na base com os mesmos dados.
  - Depois, `auth_fraud` muda para F por JDBC; um novo ENTER mostra "F", sempre com a mesma `authorization_key`.
- **AC-16:**
  - PF1, PF7, PF12, "XYZ" e ação ausente → 422 "Tecla inválida.", `keep_display` true e a seleção ecoada.
  - Zero leituras; tabelas inalteradas.
- **AC-17:**
  - Resposta 200 sem `message`, com `fraud_status` "F" e `fraud_report_date` "03/20/26".
  - Uma linha em `authorization_fraud`:
    - cartão 9999000011112222, `auth_timestamp` 2026-03-15 14:30:05.123000;
    - `auth_fraud` Y, `fraud_report_date` 2026-03-20, `account_id` 12345678901, `customer_id` 123456789;
    - `match_status` N;
    - valores 150.00, e os demais pelas regras da 005.
  - Detalhe com `auth_fraud` F e `fraud_report_date` 2026-03-20; `error_log` vazio.
- **AC-18:**
  - Registro prévio Y/2026-03-18, com outros valores semeados de propósito diferentes da base.
  - Resultado: a mesma linha com N/2026-03-20 e as demais colunas iguais; nenhuma linha nova.
  - Detalhe R/2026-03-20; resposta "R" e "03/20/26".
- **AC-19:** Detalhe R/2026-03-18 e Registro N → Registro N/2026-03-20, Detalhe R/2026-03-20 e resposta "R" e "03/20/26".
- **AC-20:**
  - `insertFraudRecord` roteirizado para falhar → 503 com a mensagem exata e `keep_display` true.
  - `authorization_fraud` vazio; Detalhe sem `auth_fraud` e sem data.
  - Exatamente uma linha W003 com `error_code_1` "insert-fraud-record"; uma tentativa só.
- **AC-21:**
  - `updateFraudIndicator` roteirizado para falhar → Registro Y/2026-03-18 e Detalhe F/2026-03-18 inalterados.
  - Um W003 com "update-fraud-record".
- **AC-22:**
  - `updateDetailFraudStatus` roteirizado para falhar, depois de uma inserção que chegou ao banco (contador de inserções = 1) → `authorization_fraud` vazio depois da resposta.
  - Detalhe sem status; um W003 com "update-detail-fraud-status".
- **AC-23:**
  - `ACCOUNT_SUMMARY_TOKEN` + PF5 → 403 `fraud_marking_forbidden` com a mensagem exata e `keep_display` true.
  - Zero leituras e zero gravações; tabelas inalteradas; `error_log` vazio.
- **AC-24:**
  - PF8 e depois PF5 com a seleção devolvida → um Registro para a chave da recusada (2026-03-14 10:15:00.000000) e nenhum para a da base.
  - A base continua sem `auth_fraud`.

**Fora do teste automático (componente `web`, sem executor de testes):**
- A captura de F3, F5 e F8 e de Enter no navegador.
- A cor exibida.
- A tela mantida em `keep_display`.
- A formatação 150,00.
- A navegação até a lista.

São verificados no `lint` (`npm run lint`), na revisão de código e pela verificação manual de T-09.

## Risks
- **Suposições de `stories.md`:** nenhum valor está marcado como suposição a aprovar; não há suposição pendente.
- **Dependência da funcionalidade 008 (lista paginada):**
  - O que está em jogo: ela existe só no seu próprio ramo (`feature/008-lista-paginada-de-autorizacoes-pendentes`), fora desta árvore, e o seu código não pôde ser lido. O detalhe depende dela para abrir (seleção), voltar (PF3) e percorrer (ordem de PF8). A rota da lista, o formato da seleção que ela entrega e a sua ordem podem divergir de D-6 e D-10.
  - Mitigação:
    - a 009 é entregue depois da 008 (DEC-0179);
    - o endereço da lista é configuração (`PENDING_AUTHORIZATION_LIST_URL`);
    - a seleção é a identidade do Detalhe (conta + data + hora), que a lista já tem;
    - a ordem decrescente é a da chave do legado.
  - Na integração, conferir com a 008: a rota da lista, o parâmetro da conta, o envio de `account_id` e `authorization_key` para `/authorization-detail` e a mesma ordem. Uma divergência é ajuste do lado do detalhe (`findNext` e configuração), sem mexer na 008.
- **Detalhe que não passa pelas regras da 005 em PF5** (ex.: data ou hora original gravada fora de AAMMDD/HHMMSSmmm, modo de entrada não numérico ou valor da transação zero, que a 001 grava como recebidos):
  - O que está em jogo: a spec não trata esse caso. O plano responde `fraud_marking_failed` ("Nada foi alterado") e grava um W003 com a regra violada, sem gravar nada.
  - Mitigação: o caso é dado inconsistente do próprio sistema; registro e mensagem permitem a correção. Se o negócio quiser outra mensagem, ela volta à spec.
- **Data original fora de AAMMDD na exibição:** a spec só define o formato para AAMMDD. Um valor com outro tamanho sai como está gravado (D-9).
- **Concorrência com a Gestão de fraude** (005, 004) na mesma chave do Registro de fraude:
  - O que está em jogo: uma inserção simultânea pela outra operação pode fazer a inserção da tela falhar com chave duplicada. A tela mostra a mensagem de falha e nada muda. A spec deixa isso fora do escopo.
  - Mitigação: o Detalhe é bloqueado (`FOR UPDATE`), o que serializa duas marcações pela tela. Repetir resolve.
- **Espera pelo bloqueio do Detalhe:** com outra marcação em curso, `findSelectedForUpdate` espera até o tempo de bloqueio do banco e, se passar, a marcação falha (W003). A 001 não bloqueia Detalhes já gravados.
- **Permissão de marcação para perfis humanos (BR-10, Supersedes):** atribuir `fraud-marking` aos perfis que marcam fraude é configuração do provedor corporativo, não código.
  - Mitigação: checklist de implantação. Sem ela, PF5 responde "Usuário sem permissão…" (AC-23), sem efeito colateral.
- **Teclas de função no navegador:** F5 recarrega a página, F3 abre a busca e F12 as ferramentas de desenvolvedor. Algumas podem não ser interceptáveis em todo navegador ou sistema.
  - Mitigação: `preventDefault` no `keydown`. A decisão de não ter ações visíveis é do negócio (DEC-0176). Se F5 não for capturável em algum navegador da empresa, levar à spec.
- **Partes só do navegador sem teste automático** (cor, tela mantida, formatação pt-BR):
  - Mitigação: a decisão de cada uma vem do `api` e é testada (D-2, D-9). T-09 descreve a verificação manual.
- **Mudança no `SecurityConfig`:** afeta a partida de todos os testes com segurança (005, 007).
  - Mitigação: as regras e os textos das rotas existentes são mantidos, e T-07 roda a suíte inteira.
- **Criptografia do número do cartão em repouso e em trânsito (DEC-0051):** é infraestrutura do banco e do TLS e não tem teste aqui.
  - Mitigação: o cartão não sai do `api` nem vai a log ou ao Registro de erro.
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic).
  - Mitigação: D-1 e o decimal exato da spec; pedir a revisão da constituição.
