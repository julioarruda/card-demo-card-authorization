# Tasks: Consulta de conta e resumo de autorizações pendentes

- **Feature:** 007-consulta-de-conta-e-resumo-de-autorizacoes
- **Plan:** specs/007-consulta-de-conta-e-resumo-de-autorizacoes/plan.md

Tarefas pequenas, na ordem de execução. `[P]` = pode rodar em paralelo com a anterior.
Marque `[x]` ao concluir. Cada tarefa com arquivos indica o seu componente (`— component: <name>`) e os seus arquivos ficam dentro dele.

Não há pré-requisito P-n. A spec não tem a seção "Supersedes" e não contradiz nenhum elemento de outra funcionalidade (plano, "Impacto em funcionalidades entregues").

- [x] **T-01** Escrever os testes de aceitação de AC-1 a AC-14, que devem falhar, no arquivo próprio da funcionalidade. O arquivo tem `// Feature: 007-consulta-de-conta-e-resumo-de-autorizacoes` na primeira linha e o slug no Javadoc da classe (plano, "Test strategy").
  - Estender os substitutos de teste:
    - `FakeMasterDataClient`: `lookupCardXrefByAccount` com contador e falha simulável; `addCustomer` com nome, endereço e telefone.
    - `StubJwtDecoder`: token `ACCOUNT_SUMMARY_TOKEN`, com o escopo `account-authorization-summary`.
  - Criar `ScriptedPendingAuthorizationSummaryReader`.
  - Criar só as assinaturas que os testes precisam para compilar, sem comportamento:
    - os campos `name`, `addressLine1`, `addressLine2` e `phone` do `CustomerDto`, mantendo o construtor `CustomerDto(Long)`;
    - `MasterDataClient.lookupCardXrefByAccount` como método `default` que lança `MasterDataAccessException`;
    - a porta `PendingAuthorizationSummaryReader`.
  - Rodar a suíte inteira: os testes novos falham (rota inexistente) e os de 001 a 005 continuam passando, porque as mudanças nos substitutos e nos DTOs são aditivas.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14 — component: api — files: api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java, api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java, api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java, api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationSummaryReader.java, api/src/main/java/com/example/demo/dto/CustomerDto.java, api/src/main/java/com/example/demo/service/MasterDataClient.java, api/src/main/java/com/example/demo/service/PendingAuthorizationSummaryReader.java
- [x] **T-02** Implementar no substituto em memória da Account & Card Master Data (API-2) as operações `lookup-card-xref-by-account` e `get-customer`.
  - `lookup-card-xref-by-account` devolve o menor número de cartão da conta.
  - `get-customer` devolve o cliente com nome, endereço e telefone.
  - Semear os dados fictícios da consulta.
  - Tornar `lookupCardXrefByAccount` abstrato em `MasterDataClient`.
  - Rodar a suíte inteira, porque a partida do contexto de 001 a 005 usa esse bean (`ApplicationDefaultContextTest`).
  - covers: AC-1, AC-6, AC-7, AC-8, AC-9 — component: api — files: api/src/main/java/com/example/demo/service/MasterDataClient.java, api/src/main/java/com/example/demo/client/StandInMasterDataClient.java — depends on: T-01
- [x] **T-03** [P] Criar o adaptador `JpaPendingAuthorizationSummaryReader` da porta `PendingAuthorizationSummaryReader`. Ele lê a tabela `pending_authorization_summary` (ENT-4) por `account_id` com `findById`, em transação `readOnly`, sem bloqueio e sem gravação (BR-7). "Não encontrado" é `Optional.empty()`; qualquer outra falha sobe como exceção.
  - covers: AC-2, AC-3, AC-10 — component: api — files: api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationSummaryReader.java — depends on: T-01
- [x] **T-04** [P] Criar o vocabulário da tela e a configuração do menu:
  - os códigos V001 a V004 em `ErrorLocation`;
  - os enums `SummaryScreenAction` e `SummaryScreenOutcome`, com status, código, modelo da mensagem e campo para correção (plano, "Data model");
  - os DTOs do pedido e da resposta da operação `interact-account-authorization-summary`, em snake_case e com nulos omitidos;
  - a propriedade `authorization.main-menu-url` (`${MAIN_MENU_URL:/menu}`).
  - covers: AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-12, AC-13 — component: api — files: api/src/main/java/com/example/demo/enums/ErrorLocation.java, api/src/main/java/com/example/demo/enums/SummaryScreenAction.java, api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java, api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java, api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java, api/src/main/java/com/example/demo/config/AuthorizationProperties.java, api/src/main/resources/application.properties — depends on: T-01
- [ ] **T-05** Implementar `AccountAuthorizationSummaryService`:
  - a ação: ENTER, navegação (PF3 e BACK_TO_MENU) ou tecla inválida (D-2, D-9);
  - a validação BR-1, na ordem de D-4;
  - a sequência BR-2 (referência cruzada, conta, cliente, Resumo), com parada no primeiro "não encontrado" ou falha (D-5);
  - a montagem BR-3/BR-4, com os limites da Conta (`setScale(2, UNNECESSARY)`) e os totais só do Resumo (D-10);
  - um único V001 a V004 em `error_log` por falha técnica, com a chave = ID da conta, a operação e as classes da exceção, sem mensagens nem dados pessoais (D-7);
  - as mensagens com o ID da conta como informado e o ID do cliente com 9 dígitos (D-11).
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13 — component: api — files: api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java — depends on: T-02, T-03, T-04
- [ ] **T-06** Expor a operação `interact-account-authorization-summary` (`POST /api/account-authorization-summary/interactions`, API-1) no `AccountAuthorizationSummaryController`. Ele devolve o status HTTP do resultado com a forma `AuthorizationSummaryScreen`.
  - No `SecurityConfig`, exigir `SCOPE_account-authorization-summary` em `/api/account-authorization-summary/**`, com os textos de 401/403 desta rota (D-8). Os textos de `/api/fraud-markings` não mudam.
  - Rodar a suíte inteira, inclusive `FraudMarkingAcceptanceTest` (401/403 da 005) e `ApplicationDefaultContextTest`; os testes AC-1 a AC-14 desta funcionalidade passam.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14 — component: api — files: api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java, api/src/main/java/com/example/demo/config/SecurityConfig.java — depends on: T-05
- [ ] **T-07** [P] No `web`, criar a camada de acesso à operação `interact-account-authorization-summary`:
  - os tipos do pedido e da resposta (API-1);
  - `web/src/lib/auth-middleware.ts`: `forwardAuthRequest`, que repassa o `Authorization` ao `api` em `BACKEND_API_URL`, e `handleAuthApiResponse`, que devolve `{data, status}` (D-14);
  - a rota `POST /api/authorization-summary/interactions`, que devolve o corpo e o status recebidos, inclusive 401, 403, 404, 422 e 503;
  - o serviço `authorizationSummaryService.interact`, que não lança erro nesses status.
  - Rodar `npm run lint`.
  - covers: AC-1, AC-4, AC-7, AC-10, AC-12, AC-13, AC-14 — component: web — files: web/src/types/authorization-summary.ts, web/src/lib/auth-middleware.ts, web/src/app/api/authorization-summary/interactions/route.ts, web/src/services/authorizationSummaryService.ts — depends on: T-01
- [ ] **T-08** No `web`, criar a tela da consulta `/authorization-summary` (D-13), dentro de `ProtectedRoute`.
  - Campo "ID da conta" sem `maxLength`; Enter → ENTER.
  - F1 a F12 capturadas com `preventDefault`: F3 → PF3, as demais → PFn.
  - Botão "Voltar ao menu" sempre renderizado → BACK_TO_MENU.
  - Tratamento da resposta:
    - `navigation` → `router.push(url)`;
    - `invalid_key` → só a mensagem, mantendo o ID e os dados;
    - qualquer outra → substitui a mensagem e os dados, com os ausentes em branco e nunca 0;
    - `focus_field` → foco no campo com o valor mantido.
  - Formatação pt-BR dos valores, ID da conta com 11 dígitos e ID do cliente com 9 (D-11).
  - Criar a página substituta do menu principal `/menu` (D-9), com o atalho para a consulta.
  - Rodar `npm run lint` e fazer a verificação manual:
    - F3 e o botão, com e sem ID e dados → menu;
    - F5, F7, F8 e F12 com dados exibidos → "Tecla inválida." e a tela mantida;
    - conta-base com e sem resumo → valores 5.000,00, 1.800,00 e campos do resumo em branco.
  - covers: AC-1, AC-2, AC-3, AC-11, AC-12, AC-13 — component: web — files: web/src/app/authorization-summary/page.tsx, web/src/app/menu/page.tsx — depends on: T-07
- [ ] **T-09** Rodar a suíte inteira e confirmar que tudo passa: `mvn -q test` no `api` (001 a 005 e os AC-1 a AC-14 desta funcionalidade) e `npm run lint` no `web` — depends on: T-01, T-02, T-03, T-04, T-05, T-06, T-07, T-08
