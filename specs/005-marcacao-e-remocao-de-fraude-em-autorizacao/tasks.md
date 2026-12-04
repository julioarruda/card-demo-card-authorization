# Tasks: Marcação e remoção de fraude em autorização

- **Feature:** 005-marcacao-e-remocao-de-fraude-em-autorizacao
- **Plan:** specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/plan.md

Tarefas pequenas, na ordem de execução. `[P]` = pode rodar em paralelo com a anterior (não compartilha arquivo com ela).
Marque `[x]` quando concluída. Todas as tarefas são do componente `api`; o componente `web` não é afetado.
Não há pré-requisito P-n: a spec não tem "Supersedes" e não contradiz elemento de outra funcionalidade.

- [x] **T-01** Escrever os testes de aceitação de AC-1 a AC-18 (devem falhar), pela operação `mark-authorization-fraud` (`POST /api/fraud-markings`), observando as tabelas `authorization_fraud` e `error_log`. O arquivo de teste é próprio, com `// Feature: 005-marcacao-e-remocao-de-fraude-em-autorizacao` na primeira linha e o slug no Javadoc da classe. Os testes usam MockMvc com a cadeia de segurança real, o `MutableClock` da 004 fixado em 2026-03-20 e dois substitutos novos: o armazenamento roteirizável (falha com -911/"40001" ou sem código, ação antes da próxima inserção, contagem de chamadas) e o decodificador de token (um token com o escopo `fraud-marking`, outro sem ele). Os testes seguem a tabela "Test strategy" do plano — covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18 — component: api — files: api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java, api/src/test/java/com/example/demo/authorization/support/ScriptedFraudMarkingStore.java, api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java
- [x] **T-02** Extrair de `FraudEventNormalizer` as regras da 004 para os demais dados da autorização: ID da transação, valores, modo de entrada, textos de tamanho fixo, nome do comerciante até 22, campos como recebidos e status de correspondência. Elas vão para o componente novo `AuthorizationDataNormalizer`, sem mudar a ordem nem as mensagens da 004 (D-10). `AuthorizationFraudService.toRecord` passa a ser visível no pacote. Rodar `AuthorizationFraudRecordAcceptanceTest` (testes da 004), que deve continuar passando sem mudança — covers: AC-8, AC-16 — component: api — files: api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java, api/src/main/java/com/example/demo/service/FraudEventNormalizer.java, api/src/main/java/com/example/demo/service/AuthorizationFraudService.java — depends on: T-01
- [x] **T-03** [P] Criar os catálogos da funcionalidade e o código novo do Registro de erro:
  - `FraudMarkingRejectionRule`: as regras da tabela "Data model" do plano, na ordem, com o campo e o texto depois de "INVALID INPUT: ".
  - `FraudMarkingOutcome`: `ADDED`, `UPDATED`, `INVALID_INPUT`, `INSERT_FAILED` e `UPDATE_FAILED`, com status S/F, mensagem fixa, `error_code` e status HTTP.
  - D002 "FRAUD MARK WRITE FAILED" (`CRITICAL`/`DB`) em `ErrorLocation`; os códigos existentes não mudam.

  — covers: AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15 — component: api — files: api/src/main/java/com/example/demo/enums/FraudMarkingRejectionRule.java, api/src/main/java/com/example/demo/enums/FraudMarkingOutcome.java, api/src/main/java/com/example/demo/enums/ErrorLocation.java — depends on: T-01
- [x] **T-04** Implementar `FraudMarkingRequestValidator`. Ele lê o corpo com o leitor JSON exato (D-4) e avalia, na ordem:
  - a ação efetiva (BR-1, D-5);
  - o cartão com 16 caracteres;
  - a data e a hora originais e a composição de AUTHTS com o século do `Clock` (BR-3, D-6);
  - a conta e o cliente (BR-5, D-6);
  - os demais dados, por `AuthorizationDataNormalizer`, traduzindo a regra da 004 para `FraudMarkingRejectionRule`.

  O validador devolve o `NormalizedFraudEventDto` (com `authFraud` Y/N pela ação efetiva, BR-2, e `matchStatus` pela regra da 004, BR-11) ou a primeira regra violada. Nos dois casos devolve também o objeto JSON recebido e a chave do erro `<cartão>|<data> <hora>` como recebidos. Ele nunca toca no banco nem usa o relógio para a data ou a hora da autorização — covers: AC-2, AC-7, AC-8, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16 — component: api — files: api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java — depends on: T-02, T-03
- [x] **T-05** [P] Proteger a operação `mark-authorization-fraud` (D-3):
  - adicionar `spring-boot-starter-oauth2-resource-server` ao `pom.xml`, sem versão própria;
  - no `SecurityConfig`, configurar o *resource server* JWT: `/api/fraud-markings` exige `SCOPE_fraud-marking`, sem sessão, e as respostas 401 `unauthenticated` e 403 `forbidden` saem em JSON (`status` "F", `code`, `message`); as demais rotas continuam `permitAll`;
  - no `application.properties`, definir `spring.security.oauth2.resourceserver.jwt.jwk-set-uri=${FRAUD_MARKING_JWK_SET_URI:<padrão não resolvível>}`.

  Rodar a suíte inteira das funcionalidades 001 a 004, inclusive `ApplicationDefaultContextTest`: o contexto deve subir e esses testes devem continuar passando — covers: AC-18 — component: api — files: api/pom.xml, api/src/main/java/com/example/demo/config/SecurityConfig.java, api/src/main/resources/application.properties — depends on: T-01
- [x] **T-06** [P] Implementar `FraudMarkingService.mark(String)` e `FraudMarkingResponseDto` sobre a tabela `authorization_fraud` (pela porta `AuthorizationFraudStore`) e a tabela `error_log` (D-8, D-13). O fluxo é:
  - recusa → `INVALID_INPUT`, sem gravar nada e sem Registro de erro;
  - inserção do registro completo com a data de relato do `Clock` → `ADDED`;
  - chave duplicada → atualização só do indicador e da data → `UPDATED`;
  - outra falha → `INSERT_FAILED` ou `UPDATE_FAILED`, com a mensagem "SYSTEM ERROR"/"UPDT ERROR DB2 CODE `%+06d`, STATE `<5 caracteres>`" (D-7) e um único D002 com a chave do erro, sem nova tentativa.

  A resposta traz `status`, `message`, `error_code` e `request` = objeto recebido. Nenhuma exceção sai do serviço, e o cartão nunca aparece em claro no log — covers: AC-1, AC-3, AC-4, AC-5, AC-6, AC-9, AC-10, AC-17 — component: api — files: api/src/main/java/com/example/demo/service/FraudMarkingService.java, api/src/main/java/com/example/demo/dto/FraudMarkingResponseDto.java — depends on: T-04
- [ ] **T-07** Implementar `FraudMarkingController`, a operação `mark-authorization-fraud` (`POST /api/fraud-markings`). O corpo é recebido como `String` opcional (vazio = não é objeto JSON) e entregue a `FraudMarkingService.mark`. A resposta é o `FraudMarkingResponseDto`, com o status HTTP de `FraudMarkingOutcome` (201, 200, 422 ou 500) — covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18 — component: api — files: api/src/main/java/com/example/demo/controller/FraudMarkingController.java — depends on: T-05, T-06
- [ ] **T-08** Rodar a suíte completa (`mvn -q test` em `api`) e confirmar que tudo passa: os testes desta funcionalidade (AC-1 a AC-18) e os das funcionalidades 001 a 004 — depends on: T-01, T-02, T-03, T-04, T-05, T-06, T-07
