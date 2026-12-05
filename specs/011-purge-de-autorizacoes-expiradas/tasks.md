# Tasks: Purge de autorizações pendentes expiradas

- **Feature:** 011-purge-de-autorizacoes-expiradas
- **Plan:** specs/011-purge-de-autorizacoes-expiradas/plan.md

Tarefas pequenas, na ordem de execução. `[P]` = pode rodar em paralelo com a anterior.
Marque `[x]` ao concluir. Cada tarefa com arquivos indica o seu componente (`— component: <name>`) e os seus arquivos ficam dentro dele.

Não há pré-requisito P-n:
- A spec não tem a seção "Supersedes".
- Nenhuma spec entregue (001 a 009) tem elemento que a contradiga (plano, "Impacto em funcionalidades entregues").
- As mudanças em arquivos compartilhados são aditivas e não quebram testes de outra funcionalidade. As tarefas que mexem nesses arquivos rodam a suíte inteira.

- [ ] **T-01** Escrever os testes de aceitação de AC-1 a AC-23, que devem falhar, no arquivo próprio da funcionalidade. O arquivo tem `// Feature: 011-purge-de-autorizacoes-expiradas` na primeira linha e o slug no Javadoc da classe (plano, "Test strategy").
  - Criar o substituto `ScriptedPurgeStore` (`@Primary`, D-9):
    - delega ao bean `jpaPurgeStore`;
    - falha uma vez quando roteirizado: leitura do n-ésimo resumo, n-ésima leitura de detalhe de uma conta, exclusão de um detalhe (conta + data), gravação dos totais e exclusão do resumo de uma conta;
    - também roteiriza a falha da confirmação depois do n-ésimo resumo lido, por `TransactionSynchronization.beforeCommit`;
    - conta as chamadas.
  - Criar só a superfície que o teste e o substituto compilam, sem comportamento:
    - a porta `PurgeStore`, com as assinaturas do plano;
    - o `PurgeDetailDto`, com construtor de todos os campos;
    - `ExpiredAuthorizationPurgeService` (`@Service`), com `public int run(String, String, String)` lançando `UnsupportedOperationException` e as constantes 0 e 16.
  - Rodar a suíte inteira:
    - os testes novos falham, porque o contexto não sobe sem `jpaPurgeStore` e o serviço não faz nada;
    - os de 001 a 009 continuam passando.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-23 — component: api — files: api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java, api/src/test/java/com/example/demo/authorization/support/ScriptedPurgeStore.java, api/src/main/java/com/example/demo/service/PurgeStore.java, api/src/main/java/com/example/demo/dto/PurgeDetailDto.java, api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java
- [ ] **T-02** Vocabulário do Registro de erro (tabela `error_log`, ENT-3, sem migração):
  - `ErrorLevel.INFO("Information")`;
  - em `ErrorLogService.emit`, o caso `INFO -> log.info(...)`, sem nenhuma outra mudança;
  - os códigos P001 a P008 em `ErrorLocation`, com mensagem, nível e subsistema da tabela do plano ("Data model").

  Rodar a suíte inteira (os três arquivos são compartilhados).
  - covers: AC-14, AC-15, AC-16, AC-17, AC-18, AC-22, AC-23 — component: api — files: api/src/main/java/com/example/demo/enums/ErrorLevel.java, api/src/main/java/com/example/demo/service/ErrorLogService.java, api/src/main/java/com/example/demo/enums/ErrorLocation.java — depends on: T-01
- [ ] **T-03** [P] Acesso a dados do purge (tabelas `pending_authorization_summary`, ENT-1, e `pending_authorization_detail`, ENT-2; sem mudança de esquema), conforme D-5:
  - Em `PendingAuthorizationSummaryRepository`:
    - `findFirstByAccountIdGreaterThanOrderByAccountIdAsc`;
    - `subtractTotals`: `@Modifying`, `UPDATE` relativo só das quatro colunas de totais;
    - `deleteSummary`: `@Modifying`, por `account_id`.

    O `findByAccountIdForUpdate` e a classe `...Impl` não mudam.
  - Em `PendingAuthorizationDetailRepository`:
    - o primeiro e o próximo detalhe da conta em (`authorization_date`, `authorization_time`) crescente, com JPQL `select new PurgeDetailDto(...)` e `Limit.of(1)`;
    - `deleteDetailById`: `@Modifying`.

    Os métodos da 001 e da 009 não mudam.
  - Criar o adaptador `JpaPurgeStore` (bean `jpaPurgeStore`) da porta `PurgeStore`:
    - todos os métodos em `Propagation.MANDATORY`;
    - exclusões e `UPDATE` com exatamente uma linha, senão exceção;
    - nenhuma exceção engolida;
    - nunca lê o número do cartão.
  - Rodar a suíte inteira (os repositórios são da 001 e da 009).
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-17, AC-18 — component: api — files: api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java, api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java, api/src/main/java/com/example/demo/repository/JpaPurgeStore.java — depends on: T-01
- [ ] **T-04** [P] Parâmetros da execução (D-4):
  - `PurgeParameters.resolve(String, String, String)`: aparar as pontas; só dígitos ASCII, de 1 a 99; senão os padrões 5, 5 e 10; nunca exceção.
  - Em `AuthorizationProperties`, a propriedade aninhada `purge` (`expiryDays`, `commitFrequency`, `progressMessageFrequency`, texto, padrão vazio).
  - Em `application.properties`, a seção da 011 com `authorization.purge.expiry-days=`, `authorization.purge.commit-frequency=` e `authorization.purge.progress-message-frequency=`, vazios.

  Rodar a suíte inteira (`AuthorizationProperties` e `application.properties` são compartilhados).
  - covers: AC-10, AC-11, AC-12, AC-21, AC-22 — component: api — files: api/src/main/java/com/example/demo/service/PurgeParameters.java, api/src/main/java/com/example/demo/config/AuthorizationProperties.java, api/src/main/resources/application.properties — depends on: T-01
- [ ] **T-05** Implementar `ExpiredAuthorizationPurgeService.run` (D-3, D-6, D-7, D-8):
  - resolve os parâmetros e lê a data corrente uma vez, por `LocalDate.now(clock)`;
  - transação programática por grupo (`PlatformTransactionManager`) e o laço resumo → detalhes em ordem crescente;
  - idade em dias corridos, comparada com `>` ao prazo; exclusão dos expirados; acumulação por `ResponseCode.APPROVED` (valor aprovado) ou outro código (valor da transação);
  - no fim de cada resumo, exclui o resumo sem detalhes restantes, ou chama `subtractTotals` se algo foi excluído;
  - confirmação a cada grupo e no fim dos dados; P007 a cada N confirmações de grupo (o fim dos dados não conta), sem mudar o processamento se a gravação falhar;
  - em qualquer falha: *rollback*, um P001 a P006 com conta, `error_code_1` (SQLState e classes, nunca a mensagem) e total, um P008, retorno 16;
  - fim normal: retorno 0.

  Os testes de AC-1 a AC-23 que chamam o serviço passam.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-23 — component: api — files: api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java — depends on: T-02, T-03, T-04
- [ ] **T-06** [P] Ponto de entrada em lote (D-2):
  - `ExpiredAuthorizationPurgeLauncher` (`@Component`, `@Profile("purge")`, `ApplicationRunner` e `ExitCodeGenerator`): chama o serviço com os três textos de `AuthorizationProperties.getPurge()` e guarda o código de retorno para `getExitCode()`.
  - `application-purge.properties` com `spring.main.web-application-type=none`.
  - Em `DemoApplication.main`, com o perfil `purge` ativo, `System.exit(SpringApplication.exit(context))` depois do `run`. Sem o perfil, o comportamento atual não muda.

  Rodar a suíte inteira, inclusive `ApplicationDefaultContextTest` (sem o perfil, o lançador não existe).
  - covers: AC-13, AC-16 — component: api — files: api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeLauncher.java, api/src/main/resources/application-purge.properties, api/src/main/java/com/example/demo/DemoApplication.java — depends on: T-01, T-04
- [ ] **T-07** Rodar a suíte inteira e confirmar que tudo passa: `mvn -q test` no `api`, com os testes de 001 a 009 e os de AC-1 a AC-23 desta funcionalidade — depends on: T-01, T-02, T-03, T-04, T-05, T-06
