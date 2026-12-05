# Plan: Lista paginada de autorizações pendentes

- **Feature:** 008-lista-paginada-de-autorizacoes-pendentes
- **Spec:** specs/008-lista-paginada-de-autorizacoes-pendentes/spec.md

## Technical summary
A funcionalidade estende a operação HTTP da 007, `POST /api/account-authorization-summary/interactions` (API-1), sem rota nova. A operação continua recebendo cada interação da tela de resumo, como o CPVS do legado recebia a tecla de atenção.

No componente `api` (Java, Spring Boot):
- **ENTER sem linha marcada:** descarta o estado de navegação do usuário e consulta como na 007. Se a consulta encontra o Resumo, lê até seis Detalhes de autorização pendente da conta (paginação por chave, a mais recente primeiro), devolve a página 1 e guarda o estado (ENT-3).
- **PF8 e PF7:** avançam e voltam a partir das chaves guardadas, sem limite de páginas.
- **ENTER com uma linha marcada:** valida a seleção contra as linhas guardadas e devolve o destino do detalhe com a identificação da autorização.
- **Ações novas:** `RETURN_FROM_DETAIL` exibe de novo a página atual; `OPEN_SCREEN` abre a tela sem lista.

O estado de navegação fica em duas tabelas novas, uma linha por usuário (o sujeito do token). As linhas chegam prontas para exibir: data MM/DD/AA, valor no formato brasileiro e status A/D. Uma falha técnica de leitura grava um único erro crítico novo (V005).

No componente `web` (Next.js):
- a tela `/authorization-summary` ganha a lista de cinco linhas com o campo de seleção, PF7/PF8 e a volta do detalhe;
- uma página substituta `/authorization-detail` mostra a identificação da autorização escolhida enquanto a tela de detalhe não existe (DEC-0169).

## Constitution compliance
- [x] Spec approved and with no open questions — gate `spec` aprovado. Q-1 a Q-7 foram respondidas (DEC-0168 a DEC-0174). Em `stories.md`, nenhum valor está marcado como suposição a aprovar: todos citam a spec ou uma decisão.
- [x] Every AC has a test strategy (table below). AC-1 a AC-24 têm teste automático no `api`. Algumas partes só do navegador não têm teste automático, porque o `web` só roda o `lint`:
  - linhas 4 e 5 vazias e sem campo de seleção (AC-3, AC-8);
  - o ID mostrado de novo no campo (AC-16);
  - a página substituta e a volta dela (AC-18).

  Ver D-15 e Riscos.
- [x] No new dependency, or justified in Decisions — nenhuma. Usa-se JPA, Flyway, Spring Security e o que já está no `package.json`.
- [ ] Monetary values in cents — não atendido. O valor aprovado é `numeric(12,2)` em `BigDecimal` desde a 001, e a spec pede decimal exato com duas casas (NFR-1, DEC-0048). O valor é formatado sem arredondar (D-9).
- [ ] Inputs validated by Pydantic; correct HTTP status codes — Pydantic não se aplica (componente Java). Toda entrada é validada pelo serviço antes de qualquer leitura: ação, linhas marcadas, valor, número da linha e chave (NFR-3). Status HTTP:
  - 200 sucesso;
  - 409 conflito de estado (`end_of_list`, `start_of_list`, `no_list_displayed`), como pede a constituição;
  - 422 entrada inválida (`invalid_key`, `invalid_selection`, `multiple_selection`);
  - 503 falha técnica da leitura;
  - 401/403 acesso (D-8).
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido. Segue-se o que `context.md` declara: `api` Java Spring Boot (`mvn -q test`) e `web` Next.js (`npm run lint`), com os nomes em inglês do código de 001 a 007 (D-1).
- Segurança:
  - a lista nunca traz o número do cartão (NFR-3);
  - a seleção só abre uma autorização guardada nas linhas exibidas da conta exibida, relida pela conta e pela chave (D-7);
  - só dados fictícios nos testes.
- Simplicidade: só o que a spec pede. Fica fora:
  - a tela de detalhe completa (HH:MM:SS, motivo, fraude, F5);
  - filtro, outra ordem ou outra quantidade por página;
  - o limite de 20 páginas;
  - qualquer gravação de Detalhe ou Resumo.

  Reaproveitam-se a operação, o serviço, os DTOs, a cadeia de segurança e o `ErrorLogService` da 007, e a rota Next.js de repasse.

## Affected components
Os componentes **api** e **web** são afetados. Cada arquivo tem o caminho completo a partir da raiz do repositório.

**Mudança de arquitetura:**
- Primeiro estado de tela guardado no servidor: duas tabelas novas (ENT-3).
- Primeira página substituta de uma tela futura deste sistema (o detalhe da autorização) no `web`.
- Nenhum componente novo, nenhum sistema externo novo e nenhuma relação nova entre camadas.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java` | Novo: testes de aceitação AC-1 a AC-24 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java` | Novo: decorador da porta `PendingAuthorizationDetailReader` sobre o adaptador JPA real. Falha quando o teste manda, conta as leituras e guarda o limite pedido e quantas linhas cada leitura trouxe (NFR-4) |
| api | `api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java` | Novo: porta de leitura. `readPage(accountId, fromDate, fromTime, limit)`, a partir da chave inclusive, sem chave do início, na ordem da lista; `findByKey(accountId, date, time)` |
| api | `api/src/main/resources/db/migration/V4__Allow_all_match_statuses_on_pending_authorization_detail.sql` | Novo: troca `ck_pad_match_status` de `('P','D')` para `('P','D','E','M')`. Sem coluna nova (D-12) |
| api | `api/src/main/resources/db/migration/V5__Create_authorization_list_navigation_tables.sql` | Novo: `authorization_list_navigation` e `authorization_list_navigation_page` (ENT-3, D-3) |
| api | `api/src/main/java/com/example/demo/entity/AuthorizationListNavigation.java` | Novo: entidade do estado (cabeçalho e as cinco chaves das linhas) |
| api | `api/src/main/java/com/example/demo/entity/AuthorizationListNavigationPage.java` | Novo: entidade da chave da primeira autorização de cada página |
| api | `api/src/main/java/com/example/demo/entity/AuthorizationListNavigationPageId.java` | Novo: chave composta (`userId`, `pageNumber`) |
| api | `api/src/main/java/com/example/demo/repository/AuthorizationListNavigationRepository.java` | Novo |
| api | `api/src/main/java/com/example/demo/repository/AuthorizationListNavigationPageRepository.java` | Novo: inclui `deleteByUserId` |
| api | `api/src/main/java/com/example/demo/service/AuthorizationListNavigationStore.java` | Novo: porta do estado. `find(userId)`, `findPageFirstKey(userId, page)`, `saveDisplayedPage(userId, state, pageNumber, firstKey)`, `saveRows(userId, state)`, `discard(userId)` |
| api | `api/src/main/java/com/example/demo/repository/JpaAuthorizationListNavigationStore.java` | Novo: adaptador da porta, com cada operação em uma transação |
| api | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Mudança aditiva: duas consultas de página (do início; a partir da chave inclusive), ordenadas por `authorization_date DESC, authorization_time DESC` e com limite, e `findByAccountIdAndAuthorizationDateAndAuthorizationTime`. `countByAccountId` da 001 não muda |
| api | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java` | Novo: adaptador da porta (bean `jpaPendingAuthorizationDetailReader`), `@Transactional(readOnly = true)` |
| api | `api/src/main/java/com/example/demo/service/AuthorizationKey.java` | Novo: a chave da autorização, a data e a hora do sistema. Texto de 17 dígitos (`AAAAMMDD` + `HHMMSSmmm`), com `parse` que valida e `toText` |
| api | `api/src/main/java/com/example/demo/service/AuthorizationListRowFormatter.java` | Novo: BR-3/BR-4. Data original para MM/DD/AA ou como guardada, valor no formato brasileiro, status A/D |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novo V005 `SUMMARY VIEW AUTH LIST READ FAILED` (`CRITICAL`, `DB`); os demais não mudam |
| api | `api/src/main/java/com/example/demo/enums/SummaryScreenAction.java` | Novos `OPEN_SCREEN` e `RETURN_FROM_DETAIL`; novo `isListNavigation()` (PF7, PF8). `isNavigation()` continua só PF3/BACK_TO_MENU |
| api | `api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java` | Novos resultados (tabela em "Data model") |
| api | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java` | Novo `selections` (lista de `RowSelection`: `row` lido como texto, `value`, `authorization_key`) |
| api | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java` | Novos `authorizationList` (`AuthorizationList` com `AuthorizationListRow`) e `selectedAuthorization` (`SelectedAuthorization`), em snake_case e com nulos omitidos |
| api | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Nova propriedade `authorizationDetailUrl` |
| api | `api/src/main/resources/application.properties` | `authorization.authorization-detail-url=${AUTHORIZATION_DETAIL_URL:/authorization-detail}` |
| api | `api/src/main/java/com/example/demo/service/AuthorizationListService.java` | Novo: página 1, PF8, PF7, volta do detalhe, abertura, seleção e Registro de erro V005 (D-4 a D-7, D-10) |
| api | `api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java` | Despacha as ações novas. ENTER sem linha marcada descarta o estado e, com Resumo, pede a página 1. ENTER com linha marcada vai à seleção. Recebe o usuário |
| api | `api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java` | Passa ao serviço o usuário autenticado (`Authentication.getName()`, o sujeito do token) |
| api | `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java` | Teste da 007: `test_ac13_...` deixa de enviar PF7 e PF8 como teclas sem função, porque o critério foi substituído (ver "Impacto") |
| web | `web/src/types/authorization-summary.ts` | Ações, `selections`, `authorization_list`, `selected_authorization`, os novos `error_code` e o `target` `authorization_detail` |
| web | `web/src/app/authorization-summary/page.tsx` | Lista de cinco linhas com o campo de seleção, PF7/PF8, a seleção no ENTER, `OPEN_SCREEN` ao abrir e `RETURN_FROM_DETAIL` na volta (D-15) |
| web | `web/src/app/authorization-detail/page.tsx` | Novo: substituto da tela de detalhe (D-11) |

Reaproveitado sem mudança:
- `api/src/main/java/com/example/demo/config/SecurityConfig.java`: o prefixo `/api/account-authorization-summary/**` já exige o escopo.
- `api/src/main/java/com/example/demo/service/ErrorLogService.java`.
- `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java`.
- Os substitutos de teste `FakeMasterDataClient`, `ScriptedPendingAuthorizationSummaryReader` e `StubJwtDecoder`, e `AuthorizationAcceptanceTest.FakePortsConfiguration`.
- No `web`: `web/src/app/api/authorization-summary/interactions/route.ts` (repassa corpo e status, inclusive 409), `web/src/services/authorizationSummaryService.ts`, `web/src/lib/auth-middleware.ts`, `web/src/components/ProtectedRoute.tsx` e `web/src/components/ui/*`.

**Impacto em funcionalidades entregues.**
- **007 (Supersedes: AC-13 e BR-9):** PF7 e PF8 deixam de responder "Tecla inválida.". O teste `test_ac13_tecla_sem_funcao_responde_tecla_invalida_sem_consultar` envia PF5, PF7, PF8, PF12 e "XYZ" e passaria a falhar com PF7 e PF8.
  - A tarefa que muda o comportamento (T-09) tira PF7 e PF8 desse teste e do seu Javadoc, que passa a citar AC-7, AC-11, AC-16 e AC-17 desta funcionalidade.
  - PF5, PF12 e "XYZ" continuam verificados como a 007 define.
  - Nenhum outro teste da 007 cita PF7 ou PF8.
- **007, demais testes:**
  - A resposta de ENTER ganha `authorization_list` (aditivo, sem campo nulo). Os testes da 007 não proíbem campos novos.
  - O Resumo continua lido uma única vez, pela porta da 007; a lista usa outra porta.
  - O ENTER passa a gravar o estado de navegação, em tabelas sem chave estrangeira para o Resumo. Assim a limpeza `DELETE FROM pending_authorization_summary` dos testes continua funcionando (D-3).
  - T-09 roda a suíte inteira.
- **001 (V4):** a restrição de `match_status` fica mais larga, e a 001 continua gravando só P e D. A spec da 001 já declara P | D | E | M (BR-12 e Data da 001), e nenhum teste da 001 a 005 verifica que E ou M sejam recusados. T-02 roda a suíte inteira.
- **`PendingAuthorizationDetailRepository` (001):** só ganha métodos de leitura.
- Não há pré-requisito P-n. O único elemento contrariado (007 AC-13, BR-9) está listado em "Supersedes".

## Contracts
Forma técnica completa em `specs/008-lista-paginada-de-autorizacoes-pendentes/contracts.yaml`. Não há evento nem API consumida nova.

**Exposta (API-1)** — mesma operação da 007 (`interact-account-authorization-summary`), estendida. `Authorization: Bearer <JWT>` com o escopo `account-authorization-summary`.

| Method | Route | Input | Output | Errors |
| --- | --- | --- | --- | --- |
| POST | /api/account-authorization-summary/interactions | `AuthorizationSummaryInteraction` {`action`: ENTER, PF7, PF8, OPEN_SCREEN, RETURN_FROM_DETAIL, PF3, BACK_TO_MENU, PF1..PF12; `account_id`; `selections`: [{`row` 1..5, `value`, `authorization_key`}]} | 200 `AuthorizationSummaryScreen`: ENTER com os dados da 007 e `authorization_list` (página 1); PF7/PF8/RETURN_FROM_DETAIL com `account_id` e `authorization_list`; seleção válida com `navigation` {`authorization_detail`, `url`} e `selected_authorization`; OPEN_SCREEN vazio | 409 `end_of_list`, `start_of_list`, `no_list_displayed`; 422 `invalid_selection`, `multiple_selection`, `invalid_key`; 503 `authorization_list_unavailable`; os da 007 (422, 404, 503) no ENTER sem linha marcada; 401 `unauthenticated`; 403 `forbidden` |

`AuthorizationList`: `page_number`, `has_next_page` e `rows`, com 0 a 5 linhas. Cada linha (`AuthorizationListRow`) tem:
- `row_number` e `authorization_key` (17 dígitos, só para a seleção);
- `transaction_id`;
- `original_date` ("12/03/26", ou como guardada);
- `original_time`;
- `auth_type`, omitido quando ausente;
- `approval_status` (A/D) e `match_status` (P/D/E/M);
- `approved_amount` ("1.250,00").

`SelectedAuthorization`: `account_id` (inteiro), `authorization_key` e `transaction_id`.

| Tipo | Id | Tabela | Uso |
| --- | --- | --- | --- |
| Tabela | ENT-3 | `authorization_list_navigation` (nova, V5) | uma linha por usuário: conta exibida, página atual, há próxima página, chave de início da próxima página e as cinco chaves das linhas exibidas |
| Tabela | ENT-3 | `authorization_list_navigation_page` (nova, V5) | chave da primeira autorização de cada página exibida, sem limite; FK para `authorization_list_navigation.user_id` |
| Tabela | ENT-1 | `pending_authorization_detail` (existente, V1; V4 só troca a restrição `ck_pad_match_status`) | só leitura, por conta e chave, com até 6 linhas por página |
| Tabela | ENT-4 | `error_log` (existente, V2, sem mudança) | um V005 por falha técnica de leitura da lista; nada nos demais casos |

## Data model
- **Chave da autorização (`AuthorizationKey`):** a identidade do Detalhe na conta (CLM-0414), `authorization_date` + `authorization_time`, como texto de 17 dígitos (`20261203` + `143015123`).
  - A ordem da lista é `authorization_date DESC, authorization_time DESC` (a mais recente primeiro, BR-2, DEC-0168). `authorization_time` é `CHAR(9)` de dígitos, gravado pela 001: a comparação de texto é a cronológica.
  - "A partir da chave, inclusive" = `authorization_date < d OR (authorization_date = d AND authorization_time <= t)`.
  - O índice da restrição única `uq_pad_account_date_time` da 001 atende a leitura.
- **ENT-3, V5** (sintaxe aceita pelo H2 e pelo PostgreSQL):
  - `authorization_list_navigation`:
    - `user_id VARCHAR(255)` PK;
    - `account_id BIGINT NOT NULL`;
    - `page_number INTEGER NOT NULL CHECK (page_number >= 1)`;
    - `has_next_page BOOLEAN NOT NULL`;
    - `next_page_start_key CHAR(17)`;
    - `row_key_1` a `row_key_5 CHAR(17)`, nulos nas linhas vazias.
  - `authorization_list_navigation_page`: `user_id`, `page_number`, `first_key CHAR(17) NOT NULL`, com PK (`user_id`, `page_number`) e FK para `authorization_list_navigation (user_id)`.
  - Sem FK para `pending_authorization_summary` (D-3).
- **V4:** `ALTER TABLE pending_authorization_detail DROP CONSTRAINT ck_pad_match_status;` e `ADD CONSTRAINT ck_pad_match_status CHECK (match_status IN ('P', 'D', 'E', 'M'))`.
- **`SummaryScreenAction`:**
  - Os valores da 007 mais `OPEN_SCREEN` e `RETURN_FROM_DETAIL`.
  - `isListNavigation()` = PF7 ou PF8.
  - "Sem função" passa a ser PF1, PF2, PF4 a PF6 e PF9 a PF12, ou um valor ausente ou desconhecido.
- **`SummaryScreenOutcome`**, novos resultados. `{conta}` é o ID da conta exibida, com 11 dígitos (`%011d`). Os da 007 não mudam.

  | Resultado | HTTP | `error_code` | Mensagem | `focus_field` | Corpo |
  | --- | --- | --- | --- | --- | --- |
  | `FOUND` (da 007) | 200 | — | — | — | dados da 007 + `authorization_list` (página 1) |
  | `PAGE_DISPLAYED` | 200 | — | — | — | `account_id` + `authorization_list` |
  | `NAVIGATE_TO_DETAIL` | 200 | — | — | — | `account_id` + `navigation` + `selected_authorization` |
  | `SCREEN_OPENED` | 200 | — | — | — | vazio |
  | `END_OF_LIST` | 409 | `end_of_list` | Você já está no fim da lista de autorizações. | — | `account_id` |
  | `START_OF_LIST` | 409 | `start_of_list` | Você já está no início da lista de autorizações. | — | `account_id` |
  | `NO_LIST_DISPLAYED` | 409 | `no_list_displayed` | Consulte uma conta para ver as autorizações pendentes. | — | — |
  | `INVALID_SELECTION` | 422 | `invalid_selection` | Seleção inválida. Marque S em uma autorização da lista. | — | `account_id` quando há lista |
  | `MULTIPLE_SELECTION` | 422 | `multiple_selection` | Selecione apenas uma autorização. | — | `account_id` quando há lista |
  | `AUTHORIZATION_LIST_UNAVAILABLE` | 503 | `authorization_list_unavailable` | Erro de sistema ao consultar as autorizações pendentes da conta {conta}. Tente novamente. | `account_id` | no ENTER, os dados da 007 sem lista; nas demais ações, `account_id` |

- **`ErrorLocation`:** V005 `SUMMARY VIEW AUTH LIST READ FAILED`, `CRITICAL`, `DB`. A linha do `error_log`:
  - `event_key` = o ID da conta com 11 dígitos;
  - `error_code_1` = a operação: `read-authorization-list-page`, `read-selected-authorization`, `read-authorization-list-navigation` ou `save-authorization-list-navigation`;
  - `error_code_2` = as classes da exceção e da causa raiz (`AccountAuthorizationSummaryService.exceptionClasses`);
  - nunca a mensagem da exceção.
- **Estado (ENT-3) por ação** (D-5, D-6):

  | Ação | Lê | Estado depois |
  | --- | --- | --- |
  | ENTER sem linha marcada | 007 e, com Resumo, até 6 do início | descartado no início; com Resumo e leitura bem-sucedida: página 1, chave da página 1, linhas, próxima |
  | PF8 com próxima | até 6 da chave de início da próxima | página + 1, chave dessa página gravada ou regravada, linhas, próxima |
  | PF7 em página > 1 | até 6 da chave guardada da página − 1 | página − 1, linhas, próxima |
  | RETURN_FROM_DETAIL | até 6 da chave guardada da página atual | mesma página, linhas, próxima |
  | PF8 sem próxima, PF7 na página 1, tecla inválida, seleção recusada ou válida | nada (a seleção válida lê 1 por chave) | sem mudança |
  | Falha técnica de leitura (lista aberta) | — | página, chaves de página e próxima sem mudança; as cinco chaves das linhas apagadas (nenhuma linha selecionável) |
  | OPEN_SCREEN | nada | descartado |

## Decisions
- **D-1** Stack e convenções dos componentes declarados em `context.md`, como na 007 (D-1 da 007):
  - `api`: Java, Spring Boot, JPA, Flyway, JUnit 5, AssertJ, MockMvc, nomes em inglês.
  - `web`: Next.js 15, React 19 e TypeScript.

  Reason: é o código de 001 a 007. Rejected alternative: Python/FastAPI da constituição, que não existe no repositório.
- **D-2** Uma única operação, a da 007, estendida, e não rotas novas:
  - PF7 e PF8 passam a navegar (Supersedes);
  - ENTER com `selections` seleciona;
  - `OPEN_SCREEN` e `RETURN_FROM_DETAIL` são ações novas;
  - as demais teclas continuam "Tecla inválida.".

  Reason: a tela continua com uma única forma de resposta, e a decisão de cada tecla fica no `api`, testável (D-2 da 007); a seleção é um ENTER com linha marcada (UC-3, CLM-0873). Rejected alternative: `GET .../authorization-list?page=` e `POST .../selections`, que separariam a tela em várias formas e deixariam a regra das teclas no navegador.
- **D-3** Estado de navegação (ENT-3) no servidor, em duas tabelas, uma linha por usuário:
  - O usuário é `Authentication.getName()`, o sujeito do token do provedor corporativo.
  - As chaves das páginas ficam numa tabela filha, sem limite (DEC-0055).
  - Sem FK para o Resumo, porque o estado é temporário e não pode impedir a limpeza do Resumo, nos testes ou num processo futuro.
  - O estado é descartado a cada ENTER sem linha marcada e a cada `OPEN_SCREEN` (BR-8).

  Reason: NFR-3 pede que a seleção só abra uma autorização da lista exibida da conta exibida. Só um estado que o navegador não altera garante isso. O banco sobrevive a reinício e a mais de uma instância do `api`.

  Rejected alternatives:
  - estado no navegador, como a COMMAREA do legado: a conta e as chaves viriam da tela e poderiam ser trocadas;
  - mapa em memória: perde-se em reinício e não é compartilhado entre instâncias;
  - token assinado: exige gestão de segredo.
- **D-4** Paginação por chave (DEC-0055, NFR-4):
  - Cada página lê no máximo seis Detalhes: as cinco linhas e uma sexta, que só indica a próxima página e guarda a chave de onde ela começa (CLM-0840, CLM-0911).
  - PF7 relê a partir da chave guardada da primeira autorização da página anterior (CLM-0841, CLM-0912), com a mesma ordem nos dois sentidos (BR-2).
  - Autorizações gravadas pela 001 durante a navegação não deslocam as páginas já vistas, porque a chave é fixa. Elas aparecem numa nova consulta.

  Reason: custo constante com até 100.000 detalhes (DEC-0075). Rejected alternatives: `OFFSET` (lê e descarta as linhas anteriores, mais de seis por página, e desloca as páginas quando chega autorização nova); o vetor de 20 chaves do legado (DEC-0055).
- **D-5** Navegação:
  - PF8 sem próxima página não lê nada e responde `end_of_list`, inclusive com um múltiplo exato de cinco: a sexta leitura já disse que não há mais (AC-10).
  - PF7 na página 1 não lê nada (`start_of_list`).
  - Se uma leitura de PF8 trouxer zero linhas (não ocorre sem exclusão, DEC-0005), a resposta é `end_of_list` e "há próxima" passa a falso, sem página vazia.
  - PF7, PF8 e `RETURN_FROM_DETAIL` sempre usam a conta do estado e devolvem o ID dela no `account_id`. O `account_id` digitado é ignorado (BR-8, AC-16).
  - Sem estado → `no_list_displayed`, sem leitura (AC-16).
  - Tecla inválida não toca o estado (AC-17).
  - PF3 e BACK_TO_MENU seguem como na 007 e não mudam o estado: a reabertura da tela envia `OPEN_SCREEN`.
- **D-6** Falha técnica de leitura (BR-11):
  - Na página 1, a resposta é 503 com os dados da conta e do Resumo já lidos e sem lista. Nenhum estado é guardado, e PF7/PF8 depois respondem `no_list_displayed` (AC-6, AC-16).
  - Ao navegar (e em `RETURN_FROM_DETAIL`), o número da página, as chaves das páginas e a da próxima não mudam, e as chaves das linhas são apagadas. Assim, quando a leitura volta, PF8 vai à página seguinte e PF7 à anterior (AC-15), e nenhuma linha fica selecionável.
  - Nos dois casos: sem nova tentativa, `focus_field` `account_id` e um único V005.
- **D-7** Seleção (BR-10, NFR-3, DEC-0171), nesta ordem, sem consultar a conta nem o Resumo (AC-18):
  1. Linhas marcadas = itens de `selections` com `value` não vazio depois de aparar espaços. Nenhuma → é uma nova consulta (UC-3).
  2. Mais de uma → `multiple_selection`.
  3. `value` aparado diferente de "S" e "s" → `invalid_selection`.
  4. Sem estado, `row` que não é inteiro de 1 a 5, linha sem chave guardada, ou `authorization_key` presente e diferente da chave guardada da linha → `invalid_selection` (AC-20, AC-22).
  5. Releitura do Detalhe por (conta do estado, chave). Ausente → `invalid_selection`. Falha técnica → `authorization_list_unavailable`, como em D-6.
  6. Resposta `NAVIGATE_TO_DETAIL`, com `selected_authorization` {conta, chave, ID da transação}. O estado não muda, e a volta encontra a mesma página.

  Reason: a releitura dá o ID da transação ao substituto e confirma, no banco, que a chave é da conta exibida. Rejected alternative: guardar os IDs de transação no estado, que dobraria as colunas sem ganho.
- **D-8** Acesso (BR-14, DEC-0080): a mesma permissão da 007, o escopo `account-authorization-summary` no prefixo `/api/account-authorization-summary/**`, que já cobre todas as ações. 401/403 com os textos da 007, sem mudança no `SecurityConfig`. Rejected alternative: escopo próprio da lista, que a spec não pede.
- **D-9** Formatação no `api` (BR-3, BR-4):
  - Data original: com exatamente 6 dígitos ASCII, mês de 01 a 12 e dia de 01 a 31, vira `MM/DD/AA` (261203 → 12/03/26). Qualquer outro texto sai como guardado (DEC-0174, AC-24).
  - Hora original, tipo, ID da transação e status de correspondência saem como guardados. Tipo nulo é omitido.
  - Status A quando `auth_response_code` = "00", D em qualquer outro caso (DEC-0052).
  - Valor aprovado: `BigDecimal` com `setScale(2, UNNECESSARY)`, valor absoluto, separador de milhar "." e decimal ",", sem `double` (DEC-0048, DEC-0170).

  Reason: AC-1, AC-2, AC-5, AC-23 e AC-24 ficam testáveis no `api`; o `web` não tem executor de testes. Rejected alternative: formatar no navegador com `Intl`, como a 007 faz no cabeçalho, que deixaria esses critérios sem teste automático.
- **D-10** Registro de erro (NFR-5, DEC-0022): um único V005 por falha, com o `ErrorLogService` existente (transação própria), a chave = o ID da conta exibida e a operação em `error_code_1`.
  - Uma falha ao ler ou gravar o estado (ENT-3) é tratada como falha da leitura da lista (mesma mensagem e V005). Se o estado não pôde ser lido, a conta da mensagem e da chave é o `account_id` do pedido.
  - Uma falha ao descartar o estado no início do ENTER só vai ao log (sem dado da conta) e não muda o resultado da consulta.
  - Avisos de início e de fim, tecla inválida, seleções recusadas e sucesso não gravam nada.

  Reason: a spec só prevê a falha de leitura das autorizações. O estado é o meio dessa leitura (Riscos). Rejected alternative: reutilizar V004, que confundiria com a falha do Resumo.
- **D-11** Detalhe da autorização (DEC-0169):
  - A seleção válida devolve `navigation` {`target`: `authorization_detail`, `url`: `authorization.authorization-detail-url`, padrão `/authorization-detail`}, sem dado no endereço, e `selected_authorization`.
  - O `web` guarda a seleção e o cabeçalho exibido em `sessionStorage` e vai ao endereço.
  - A página substituta mostra a conta (11 dígitos), a chave e o ID da transação, com um aviso de que é provisória. "Voltar à lista" leva a `/authorization-summary?resume=1`.
  - Na volta, a tela restaura o cabeçalho guardado, sem consultar a conta e o Resumo, e envia `RETURN_FROM_DETAIL`, que relê a página atual (AC-18).
  - Quando a tela real existir, muda só a variável `AUTHORIZATION_DETAIL_URL`.

  Rejected alternative: a identificação num painel dentro da própria tela, que não é "levar ao detalhe" e não serve à tela futura.
- **D-12** Esquema:
  - V4 alarga a restrição `ck_pad_match_status` da 001 para P, D, E e M, para que a lista possa exibir E e M (BR-1, AC-23, DEC-0173), em tarefa própria. É uma mudança de restrição, sem coluna nova, e a 001 continua gravando só P e D.
  - V5 cria as tabelas de ENT-3.

  Rejected alternative: simular E e M só no substituto de teste, o que deixaria a leitura real sem prova e o banco recusando dados que a spec da 001 admite.
- **D-13** Montagem das linhas: só as linhas com autorização vão em `rows` (de 1 a 5). A tela sempre desenha cinco linhas e oferece o campo de seleção só nas preenchidas (BR-9). Antes de cada página, a tela limpa as cinco linhas e as marcas.
- **D-14** Testes pela API HTTP (MockMvc com a cadeia de segurança real), como na 007:
  - `ScriptedPendingAuthorizationDetailReader` (`@Primary`) envolve o bean `jpaPendingAuthorizationDetailReader` (por `@Qualifier`), simula a falha técnica e guarda o limite pedido e as linhas trazidas.
  - O Resumo e os Detalhes são semeados por JDBC; a Account & Card Master Data vem do `FakeMasterDataClient`.
  - T-01 cria só a porta `PendingAuthorizationDetailReader`. Até T-05, o contexto desta classe não sobe (falta o bean); os testes falham sem afetar a compilação nem os contextos de 001 a 007.

  Rejected alternative: falha simulada com DDL no H2 compartilhado.
- **D-15** Tela (`web/src/app/authorization-summary/page.tsx`):
  - **Abertura:** sem `?resume=1`, envia `OPEN_SCREEN`. Com ele, restaura do `sessionStorage` o ID e o cabeçalho e envia `RETURN_FROM_DETAIL`.
  - **Lista:** cinco linhas fixas com ID da transação, data, hora, tipo, A/D, correspondência e valor, como recebidos. O campo de seleção (1 caractere) só aparece nas linhas com autorização. As linhas vazias ficam em branco.
  - **ENTER:** com marcas não vazias, envia `selections` ({`row`, `value`, `authorization_key`}). Sem marcas, é a consulta da 007.
  - **F7/F8:** enviados como PF7/PF8, como as demais teclas da 007.
  - **Resposta:**
    - ENTER sem marcas: substitui tudo, como na 007, mais as linhas.
    - Com `authorization_list`: troca só as linhas, limpa as marcas e põe `account_id` no campo.
    - `authorization_list_unavailable` fora do ENTER: limpa as linhas e mantém o cabeçalho.
    - `end_of_list`, `start_of_list`, `invalid_key`, `invalid_selection` e `multiple_selection`: só a mensagem, mais `account_id` no campo quando vier.
    - `navigation` `authorization_detail`: guarda e navega (D-11). `navigation` `main_menu`: como na 007.
  - Uma interação por vez: as teclas e o ENTER são ignorados enquanto há pedido em curso, para o estado do servidor seguir a ordem da tela.

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java`, com `// Feature: 008-lista-paginada-de-autorizacoes-pendentes` na primeira linha e o slug no Javadoc da classe.

**Montagem:**
- Spring Boot + H2 (Flyway), perfil `test`, `@AutoConfigureMockMvc`.
- `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` e de uma configuração própria com:
  - `ScriptedPendingAuthorizationSummaryReader` (da 007);
  - `ScriptedPendingAuthorizationDetailReader`;
  - `StubJwtDecoder.Registrar`.
- Antes de cada teste:
  - limpa `authorization_list_navigation_page`, `authorization_list_navigation`, `error_log`, `pending_authorization_detail` e `pending_authorization_summary`;
  - zera os substitutos.
- **Conta-base:** a mesma da 007 no `FakeMasterDataClient`. O Resumo e os Detalhes A1 a A12 são semeados por JDBC:
  - A1 com a chave mais recente, e cada An seguinte com uma chave menor;
  - IDs da transação TX0000000001 a TX0000000012;
  - A1 com "261203", "143015", tipo "01", "00", "P" e 1250.00;
  - A2 com "261203", "120501", "01", "05", "D" e 0.00.
- **Conta-dois:** 10987654321, com referência cruzada, conta, cliente, Resumo e B1 a B7.
- Cada pedido usa o token `ACCOUNT_SUMMARY_TOKEN`, salvo em AC-22. Usa-se um único usuário, o sujeito do token.

**O que toda página verifica:**
- `page_number` e `has_next_page`.
- Os `transaction_id` exatos, na ordem.
- Nenhum `card_number` nem o número do cartão no corpo.
- Cada leitura da porta com limite 6 e no máximo 6 linhas (NFR-4).

**O que todo erro verifica:**
- O status, o `error_code` e a mensagem exata, sem códigos técnicos.
- O número de leituras.
- `error_log` vazio, salvo nas falhas técnicas.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac1_consulta_exibe_dados_da_007_e_pagina_1_com_cinco_autorizacoes | API (integração) |
| AC-2 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac2_status_d_valor_aprovado_e_nada_alterado | API (integração) |
| AC-3 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac3_tres_autorizacoes_sem_proxima_pagina | API (integração) |
| AC-4 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac4_sem_dados_da_conta_ou_sem_resumo_nao_exibe_lista | API (integração) |
| AC-5 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac5_valores_no_formato_brasileiro | API (integração) |
| AC-6 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac6_falha_na_pagina_1_mantem_conta_e_registra_um_erro_critico | API (integração) |
| AC-7 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac7_pf8_exibe_pagina_2 | API (integração) |
| AC-8 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac8_pf8_exibe_pagina_3_com_duas_linhas | API (integração) |
| AC-9 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac9_pf8_na_ultima_pagina_avisa_fim_sem_avancar | API (integração) |
| AC-10 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac10_cinco_autorizacoes_pf8_avisa_fim_sem_pagina_vazia | API (integração) |
| AC-11 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac11_pf7_na_pagina_1_avisa_inicio | API (integração) |
| AC-12 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac12_pf7_volta_as_mesmas_paginas | API (integração) |
| AC-13 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac13_cento_e_dez_autorizacoes_sem_limite_de_paginas | API (integração) |
| AC-14 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac14_nova_consulta_recomeca_na_pagina_1 | API (integração) |
| AC-15 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac15_falha_ao_navegar_mantem_a_pagina_atual | API (integração) |
| AC-16 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac16_sem_lista_pede_consulta_e_id_mudado_navega_na_conta_exibida | API (integração) |
| AC-17 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac17_tecla_sem_funcao_mantem_a_pagina_e_f3_vai_ao_menu | API (integração) |
| AC-18 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac18_selecao_s_leva_ao_detalhe_e_volta_a_mesma_pagina | API (integração) |
| AC-19 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac19_valor_diferente_de_s_e_recusado | API (integração) |
| AC-20 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac20_linha_sem_autorizacao_e_recusada | API (integração) |
| AC-21 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac21_mais_de_uma_linha_marcada_e_recusada | API (integração) |
| AC-22 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac22_sem_permissao_recusado_e_selecao_de_outra_conta_recusada | API (integração) |
| AC-23 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac23_correspondencia_e_e_m_entram_na_lista | API (integração) |
| AC-24 | api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java::test_ac24_data_fora_do_formato_exibida_como_guardada | API (integração) |

O que alguns testes verificam além do resumo da tabela:
- **AC-1:**
  - 200 sem `message`, com os dados da 007 (cliente, conta, resumo) e `authorization_list` página 1 com A1 a A5.
  - Linha 1 = "TX0000000001", "12/03/26", "143015", "01", "A", "P" e "1.250,00".
  - Uma única leitura da lista (limite 6) e `has_next_page` verdadeiro.
- **AC-2:**
  - Linha 2 = "D", "D", "0,00". A2 tem `transaction_amount` 80.00, para provar que o valor é o aprovado.
  - As linhas de `pending_authorization_detail` e `pending_authorization_summary` são comparadas coluna a coluna antes e depois de ENTER, PF8, PF7 e uma seleção, e não mudam.
- **AC-3:** 3 linhas (`row_number` 1 a 3) e `has_next_page` falso. PF8 → `end_of_list`.
- **AC-4:**
  - Casos: ID inválido (422), conta fora da referência cruzada (404), falha da conta (503) e Resumo ausente. No caso sem Resumo, a mensagem é a da 007 e não há `authorization_list`.
  - Zero leituras da lista.
  - Uma seleção depois de cada caso → `invalid_selection`.
- **AC-5:** valores 12345678.90 e 0.50 → "12.345.678,90" e "0,50". O corpo não contém "12345678.90".
- **AC-6:**
  - 503 `authorization_list_unavailable` com a mensagem exata, `focus_field` `account_id`, `customer`, `account` e `summary` presentes e sem `authorization_list`.
  - Um único V005 `CRITICAL`, com `event_key` "12345678901" e `error_code_1` `read-authorization-list-page`.
  - Depois, PF8 → `no_list_displayed`, e uma seleção → `invalid_selection`.
- **AC-7:**
  - Página 2 com A6 a A10, sem nenhuma de A1 a A5 e sem `message`.
  - Sem `customer`, `account` nem `summary`.
  - Zero chamadas à Account & Card Master Data e ao Resumo.
- **AC-9:** dois PF8 → 409 `end_of_list` e zero leituras. Depois, PF7 → página 2 (prova que continuava na 3).
- **AC-10:** PF8 → `end_of_list` e zero leituras. PF7 → `start_of_list` (continua na 1).
- **AC-11:** PF7 → 409 `start_of_list`, zero leituras. PF8 → página 2 (prova que continuava na 1).
- **AC-12:** de 1 a 3 com PF8, depois PF7 → página 2 com exatamente A6 a A10, e PF7 → página 1 com A1 a A5, sem `message`.
- **AC-13:**
  - 110 detalhes; PF8 21 vezes → página 22 com A106 a A110.
  - PF7 até a página 1: cada página igual à da ida, sem limite de 20.
  - Toda leitura com limite 6 e no máximo 6 linhas.
- **AC-14:**
  - Na página 3 da conta-base, ENTER 10987654321 → B1 a B5; PF7 → `start_of_list`; PF8 → B6 e B7.
  - Depois, na página 3 da conta-base, ENTER 12345678901 → página 1 com A1 a A5.
- **AC-15:**
  - Na página 2, com a leitura falhando: PF8 → 503 e um único V005. Leitura restabelecida: PF7 → página 1 (A1 a A5).
  - De novo na página 2, falha em PF7 → 503 e um V005. Restabelecida: PF8 → página 3.
  - Uma seleção logo depois da falha → `invalid_selection`.
- **AC-16:**
  - `OPEN_SCREEN` e PF7/PF8 → 409 `no_list_displayed` e zero leituras; o mesmo depois de ENTER com ID inválido e depois de AC-6.
  - Na página 2, PF8 com `account_id` "" e com "99999999999" → página 3 da conta-base e `account_id` "12345678901". Zero chamadas para 99999999999.
- **AC-17:**
  - Na página 2, PF5 e PF12 → 422 `invalid_key` e zero leituras.
  - PF8 → página 3 (a 2 estava mantida).
  - PF3 e BACK_TO_MENU → `navigation` `main_menu`.
- **AC-18:**
  - Na página 2, ENTER com `selections` [{2, "S"}] → 200 com `navigation` {`authorization_detail`, `/authorization-detail`} e `selected_authorization` {12345678901, chave de A7, "TX0000000007"}.
  - Zero chamadas à Account & Card Master Data e ao Resumo.
  - `RETURN_FROM_DETAIL` → página 2 com A6 a A10.
  - O mesmo com "s".
- **AC-19/AC-20/AC-21:** 422 com a mensagem exata, sem `navigation`. `RETURN_FROM_DETAIL` mostra que a página continua a mesma.
- **AC-22:**
  - ENTER, PF8 e uma seleção sem token, com token inválido, com `NO_PERMISSION_TOKEN` e com `AUTHORIZED_TOKEN` (fraude) → 401/403, zero leituras e nenhuma linha.
  - Seleção na linha 2 com a `authorization_key` de B2 → `invalid_selection`. O corpo não contém "10987654321" nem o ID da transação de B2.
- **AC-23:** A3 com "E" e A4 com "M" (permitidos por V4) → página 1 com A1 a A5 e correspondências "E" e "M".
- **AC-24:** A1 com "2612" → "2612"; A2 → "12/03/26".

**Teste da 007 ajustado (T-09):** `AccountAuthorizationSummaryAcceptanceTest.test_ac13_tecla_sem_funcao_responde_tecla_invalida_sem_consultar` passa a enviar PF5, PF12 e "XYZ".

**Fora do teste automático (componente `web`, sem executor de testes):**
- O desenho das cinco linhas, com o campo de seleção só nas preenchidas (AC-3, AC-8).
- O campo do ID preenchido de novo (AC-16).
- A página substituta e a volta com o cabeçalho restaurado (AC-18).

São verificados no `lint`, na revisão e pela verificação manual descrita em T-11 e T-12.

## Risks
- **Suposições de `stories.md`:** nenhum valor está marcado como suposição a aprovar; não há suposição pendente.
- **Estado por usuário, e não por aba:** duas abas do mesmo usuário compartilham a lista, e abrir a tela numa aba (`OPEN_SCREEN`) fecha a lista da outra. A spec define "um por usuário com a tela de resumo aberta" (ENT-3) — mitigation: comportamento documentado. A outra aba recebe "Consulte uma conta para ver as autorizações pendentes." e nunca vê a lista de outra conta.
- **Falhas do estado (ler, gravar, descartar) e da releitura na seleção não estão na spec.** Elas recebem o tratamento da BR-11, com a mesma mensagem e V005 (D-6, D-7, D-10) — mitigation: decisão técnica isolada no `AuthorizationListService`. Levar à spec se o negócio quiser outra mensagem.
- **Partes só do navegador sem teste automático** (AC-3, AC-8, AC-16, AC-18) — mitigation: a decisão de cada tecla, as linhas e a seleção são do `api` e testadas (D-2, D-9, D-13). T-11 e T-12 descrevem a verificação manual.
- **Mudança de restrição em tabela da 001 (V4)** — mitigation: tarefa própria (T-02), que roda a suíte inteira. Só alarga os valores aceitos, que a spec da 001 já declara.
- **Desempenho com 100.000 detalhes em PostgreSQL:** a leitura em ordem decrescente usa o índice único (`account_id`, `authorization_date`, `authorization_time`) percorrido ao contrário. O H2 dos testes não prova o plano de execução — mitigation: NFR-4 verificado pelo limite e pelas linhas lidas. Um `EXPLAIN` no PostgreSQL entra no checklist de implantação.
- **Regra "AAMMDD válido"** (6 dígitos, mês 01–12, dia 01–31) é técnica. Uma data como "260231" é reformatada — mitigation: a spec só pede o formato. Uma regra de calendário exata pode ser trocada no `AuthorizationListRowFormatter`.
- **409 para os avisos de início, fim e sem lista** pode aparecer em monitores como erro de cliente — mitigation: é o status da constituição para conflito de estado; os monitores filtram por `error_code`.
- **Linhas de estado esquecidas** (um usuário que não volta à tela): até uma linha por usuário e até 20.000 chaves de página no pior caso — mitigation: descartadas a cada `OPEN_SCREEN` ou ENTER. Uma limpeza periódica pode vir depois, sem mudar o contrato.
- **Sujeito do token como identificador do usuário:** depende de o provedor corporativo dar um `sub` estável — mitigation: um único ponto (`Authentication.getName()` no controlador). O teste de fumaça com token real entra no checklist (como na 007).
- **`sessionStorage` na volta do detalhe:** o cabeçalho restaurado é o que estava na tela, e não é consultado de novo — mitigation: é o que AC-18 pede ("sem que a conta e o resumo sejam consultados de novo"). Uma nova consulta continua a um ENTER.
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic) — mitigation: D-1 e D-9; pedir a revisão da constituição.
