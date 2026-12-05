# Tasks: Detalhe da autorização e marcação de fraude pela tela

- **Feature:** 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
- **Plan:** specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/plan.md

Tarefas pequenas, na ordem de execução. `[P]` = pode rodar em paralelo com a anterior.
Marque `[x]` ao concluir. Cada tarefa com arquivos indica o seu componente (`— component: <name>`) e os seus arquivos ficam dentro dele.

Não há pré-requisito P-n:
- O único elemento substituído, BR-13 da 005, está listado em "Supersedes" da spec.
- Nenhum teste da 005 verifica a parte substituída; os `test_ac18_*` de `FraudMarkingAcceptanceTest` continuam valendo sem ajuste.
- A spec não contradiz outro elemento de funcionalidade entregue (plano, "Impacto em funcionalidades entregues").

A entrega depende da funcionalidade 008 (lista paginada), que deve ser entregue antes desta (DEC-0179; plano, Riscos).

- [x] **T-01** Escrever os testes de aceitação de AC-1 a AC-24, que devem falhar, no arquivo próprio da funcionalidade. O arquivo tem `// Feature: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela` na primeira linha e o slug no Javadoc da classe (plano, "Test strategy").
  - Estender o `StubJwtDecoder`, só de forma aditiva, com o token `ACCOUNT_SUMMARY_FRAUD_MARKING_TOKEN` e os escopos `account-authorization-summary fraud-marking`.
  - Criar os substitutos `ScriptedPendingAuthorizationDetailReader` e `ScriptedScreenFraudMarkingWriter` (D-12):
    - delegam pelo nome do bean (`jpaPendingAuthorizationDetailReader`, `jpaScreenFraudMarkingWriter`);
    - falham uma vez quando roteirizados;
    - contam as chamadas.
  - Criar só as duas portas (interfaces, sem comportamento) que os substitutos implementam: `PendingAuthorizationDetailReader` (`findSelected`, `findNext`) e `ScreenFraudMarkingWriter` (`fraudRecordExists`, `insertFraudRecord`, `updateFraudIndicator`, `updateDetailFraudStatus`).
  - Rodar a suíte inteira:
    - os testes novos falham, porque o contexto não sobe sem os adaptadores e a rota não existe;
    - os de 001 a 007 continuam passando.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-23, AC-24 — component: api — files: api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java, api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java, api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java, api/src/test/java/com/example/demo/authorization/support/ScriptedScreenFraudMarkingWriter.java, api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java, api/src/main/java/com/example/demo/service/ScreenFraudMarkingWriter.java
- [x] **T-02** Leitura do Detalhe (tabela `pending_authorization_detail`, ENT-1).
  - Acrescentar ao `PendingAuthorizationDetailRepository`:
    - `findSelected(accountId, authorizationDate, authorizationTime)`;
    - `findNext(accountId, authorizationDate, authorizationTime)`: o primeiro da mesma conta com (data, hora) menor, na ordem decrescente, `LIMIT 1` (D-6);
    - `findSelectedForUpdate(...)`, com `@Lock(PESSIMISTIC_WRITE)`.

    O `countByAccountId` da 001 não muda.
  - Criar o adaptador `JpaPendingAuthorizationDetailReader` da porta `PendingAuthorizationDetailReader`: `@Transactional(readOnly = true)`, sem bloqueio. Vazio = `Optional.empty()`; falha = exceção.
  - Rodar a suíte inteira (o repositório é da 001).
  - covers: AC-1, AC-2, AC-3, AC-4, AC-7, AC-8, AC-10, AC-11, AC-12, AC-13, AC-15 — component: api — files: api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java, api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java — depends on: T-01
- [x] **T-03** [P] Criar o vocabulário da tela e a configuração da lista:
  - `DetailScreenAction`;
  - `DetailScreenOutcome`, com status, `error_code`, mensagem e `keep_display` (plano, "Data model");
  - `ReasonDescription` (BR-3);
  - os códigos W001 a W003 em `ErrorLocation`;
  - os DTOs do pedido e da resposta da operação `interact-authorization-detail`, em snake_case e com nulos omitidos;
  - a propriedade `authorization.pending-authorization-list-url` (`${PENDING_AUTHORIZATION_LIST_URL:/pending-authorizations}`).

  Rodar a suíte inteira (`ErrorLocation` e `AuthorizationProperties` são compartilhados).
  - covers: AC-1, AC-2, AC-4, AC-5, AC-6, AC-7, AC-8, AC-11, AC-13, AC-14, AC-16, AC-20, AC-23 — component: api — files: api/src/main/java/com/example/demo/enums/DetailScreenAction.java, api/src/main/java/com/example/demo/enums/DetailScreenOutcome.java, api/src/main/java/com/example/demo/enums/ReasonDescription.java, api/src/main/java/com/example/demo/enums/ErrorLocation.java, api/src/main/java/com/example/demo/dto/AuthorizationDetailInteractionDto.java, api/src/main/java/com/example/demo/dto/AuthorizationDetailScreenDto.java, api/src/main/java/com/example/demo/config/AuthorizationProperties.java, api/src/main/resources/application.properties — depends on: T-01
- [x] **T-04** [P] Criar o adaptador `JpaScreenFraudMarkingWriter` da porta `ScreenFraudMarkingWriter`. Todas as operações são `Propagation.MANDATORY`, na transação de quem chama:
  - `fraudRecordExists`: `find` com `PESSIMISTIC_WRITE` em `authorization_fraud` (ENT-3).
  - `insertFraudRecord`: `persist` + `flush`, nunca `merge`.
  - `updateFraudIndicator`: pelo `AuthorizationFraudRepository.updateFraudIndicator` existente; uma linha, senão falha.
  - `updateDetailFraudStatus`: `UPDATE` só de `auth_fraud` e `fraud_report_date` de `pending_authorization_detail` (ENT-1) pelo `id`, com `flush`; uma linha, senão falha.
  - Nenhuma operação engole exceção.
  - covers: AC-17, AC-18, AC-19, AC-20, AC-21, AC-22 — component: api — files: api/src/main/java/com/example/demo/repository/JpaScreenFraudMarkingWriter.java — depends on: T-01
- [ ] **T-05** Criar a unidade de trabalho de PF5, `ScreenFraudMarkingUnit.toggle` (`@Transactional`), e `ScreenFraudMarkingException` (D-7):
  - bloqueia o Detalhe (`findSelectedForUpdate`); "não encontrado" é um resultado, não uma falha;
  - decide a ação pelo `auth_fraud` gravado: em branco → F/Y; F ou R → R/N;
  - lê o `customer_id` de `pending_authorization_summary` (ENT-2);
  - monta o pedido da 005 a partir do Detalhe e o passa pelo `FraudMarkingRequestValidator`; monta o registro com `AuthorizationFraudService.toRecord` e a data do `Clock`;
  - insere ou atualiza o Registro de fraude e grava o status e a data no Detalhe;
  - qualquer falha sai como `ScreenFraudMarkingException(operação, detalhe)` e desfaz tudo; sem nova tentativa;
  - nunca põe o número do cartão nem a mensagem das exceções no detalhe da falha.
  - covers: AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-24 — component: api — files: api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java, api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java — depends on: T-02, T-04
- [ ] **T-06** Implementar `AuthorizationDetailService.interact(request, canMarkFraud)`:
  - a ordem de avaliação de D-4: PF3, sem seleção, tecla, seleção;
  - ENTER (D-5) e PF8 (D-6) pela porta de leitura;
  - PF5 (D-7, D-8): a permissão e depois a unidade;
  - a formatação de D-9: MM/DD/AA por posição, A/green e D/red, a descrição de BR-3, o valor com escala 2, a validade como gravada e o status de fraude e a data só com F ou R;
  - a navegação para a lista de D-10;
  - um único W001, W002 ou W003 por falha técnica, gravado depois do *rollback*, com a chave `<conta>|<chave>`, a operação e as classes da exceção, sem cartão e sem mensagem (plano, "Data model").
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-23, AC-24 — component: api — files: api/src/main/java/com/example/demo/service/AuthorizationDetailService.java — depends on: T-02, T-03, T-05
- [ ] **T-07** Expor a operação `interact-authorization-detail` (`POST /api/authorization-detail/interactions`, API-1) no `AuthorizationDetailController`:
  - informa ao serviço se a autenticação tem `SCOPE_fraud-marking`;
  - devolve o status HTTP do resultado com a forma `AuthorizationDetailScreen`.

  No `SecurityConfig`:
  - exigir `SCOPE_account-authorization-summary` em `/api/authorization-detail/**`;
  - nessa rota, 401/403 na forma da tela, com `error_code` `unauthenticated`/`forbidden` e os textos da 007 (D-3);
  - as rotas `/api/fraud-markings` e `/api/account-authorization-summary/**` não mudam.

  Rodar a suíte inteira, inclusive `FraudMarkingAcceptanceTest`, `AccountAuthorizationSummaryAcceptanceTest` e `ApplicationDefaultContextTest`. Os testes AC-1 a AC-24 desta funcionalidade passam.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-23, AC-24 — component: api — files: api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java, api/src/main/java/com/example/demo/config/SecurityConfig.java — depends on: T-06
- [x] **T-08** [P] No `web`, criar a camada de acesso à operação `interact-authorization-detail`:
  - os tipos do pedido e da resposta (API-1);
  - a rota `POST /api/authorization-detail/interactions`, que repassa ao `api` pelo `forwardAuthRequest`/`handleAuthApiResponse` existentes e devolve o corpo e o status recebidos, inclusive 401, 403, 404, 422 e 503;
  - o serviço `authorizationDetailService.interact`, que não lança erro nesses status.

  Rodar `npm run lint`.
  - covers: AC-1, AC-5, AC-6, AC-7, AC-8, AC-9, AC-13, AC-14, AC-16, AC-20, AC-23 — component: web — files: web/src/types/authorization-detail.ts, web/src/app/api/authorization-detail/interactions/route.ts, web/src/services/authorizationDetailService.ts — depends on: T-01
- [ ] **T-09** No `web`, criar a tela `/authorization-detail` (D-11), dentro de `ProtectedRoute`:
  - Lê `account_id` e `authorization_key` do endereço e envia ENTER ao abrir.
  - `keydown` na janela com `preventDefault`: Enter → ENTER, F3 → PF3, F5 → PF5, F8 → PF8, as demais F → PFn. Sem botões de ação.
  - Campos somente leitura:
    - Data;
    - Status, em verde ou vermelho pelo `approval_status_color`;
    - Motivo, com código e descrição;
    - Valor aprovado, em pt-BR (150,00);
    - Validade do cartão;
    - Status de fraude e data do relato, em branco quando ausentes.
  - Tratamento da resposta:
    - `navigation` → `router.push(url)`;
    - `keep_display` → só a mensagem;
    - qualquer outra → substitui mensagem e dados;
    - nova `authorization_key` → guarda a seleção e faz `router.replace` do endereço.

  Rodar `npm run lint` e a verificação manual:
  - abrir a base → os dados de AC-1, com "A" verde e 150,00;
  - F8 → a recusada, com "D" vermelho;
  - F8 de novo → "Esta já é a última autorização." e a recusada mantida;
  - F5 → "F" e a data do dia;
  - F1, F7 e F12 → "Tecla inválida." e a tela mantida;
  - F3 → a lista da conta;
  - endereço sem parâmetros → a lista.
  - covers: AC-1, AC-2, AC-3, AC-5, AC-10, AC-11, AC-14, AC-15, AC-16, AC-17, AC-20, AC-23 — component: web — files: web/src/app/authorization-detail/page.tsx — depends on: T-08
- [ ] **T-10** Rodar a suíte inteira e confirmar que tudo passa: `mvn -q test` no `api` (001 a 007 e os AC-1 a AC-24 desta funcionalidade) e `npm run lint` no `web` — depends on: T-01, T-02, T-03, T-04, T-05, T-06, T-07, T-08, T-09
