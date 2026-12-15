# Tasks: Parâmetros de execução do purge de autorizações, com o indicador de depuração

- **Feature:** 015-parametros-de-execucao-do-purge-de-autorizacoes
- **Plan:** specs/015-parametros-de-execucao-do-purge-de-autorizacoes/plan.md

Tarefas pequenas, na ordem de execução. `[P]` = pode rodar em paralelo com a anterior.
Marque `[x]` ao concluir. Cada tarefa com arquivos indica o seu componente (`— component: <name>`) e os seus arquivos ficam dentro dele.

Não há pré-requisito P-n:
- A spec não tem a seção "Supersedes".
- Nenhum critério ou regra entregue é contrariado: a 011 só deixou a depuração fora do escopo (plano, "Impacto em funcionalidades entregues").
- Os testes da 011 continuam válidos sem mudança: o `run` de três argumentos continua (D-6). As tarefas que mexem nos arquivos da 011 rodam a suíte inteira.

- [x] **T-01** Escrever os testes de aceitação de AC-1 a AC-9, que devem falhar, no arquivo próprio da funcionalidade. O arquivo tem `// Feature: 015-parametros-de-execucao-do-purge-de-autorizacoes` na primeira linha e o slug no Javadoc da classe (plano, "Test strategy" e D-7).
  - Montagem:
    - `@SpringBootTest`, `@ActiveProfiles({"test", "purge"})` e `@ExtendWith(OutputCaptureExtension.class)`;
    - `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` e `ExpiredAuthorizationPurgeAcceptanceTest.PurgeSupportConfiguration`, sem mudar esses arquivos;
    - limpeza e semeadura por JDBC como na 011;
    - `@AfterEach` devolve os quatro campos de `AuthorizationProperties.getPurge()` a vazio.
  - Leitura das linhas `purge_debug` do trecho do log capturado e conferência de cada linha contra o formato exato do plano ("Contracts").
  - Criar só a superfície que o teste compila, sem comportamento:
    - em `ExpiredAuthorizationPurgeService`, `public int run(String, String, String, String)` lançando `UnsupportedOperationException`; o `run` de três argumentos não muda;
    - em `AuthorizationProperties.Purge`, o campo `debugFlag` (texto, padrão `""`).
  - Rodar a suíte inteira:
    - os testes novos falham;
    - os de 001 a 012, inclusive os da 011, continuam passando.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9 — component: api — files: api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java, api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java, api/src/main/java/com/example/demo/config/AuthorizationProperties.java
- [x] **T-02** O indicador e as linhas de depuração no purge (D-2 a D-6, D-8):
  - `PurgeParameters`:
    - o componente novo `boolean debugEnabled`;
    - `resolve(String, String, String, String)`, com `debugEnabled = "Y".equals(debugFlag)`, sem aparar e sem ignorar maiúsculas;
    - a regra dos três parâmetros numéricos não muda.
  - `ExpiredAuthorizationPurgeService`:
    - o `run` de quatro argumentos resolve os quatro parâmetros e executa o laço da 011;
    - o `run` de três argumentos delega com o indicador `null`;
    - na `Execution`, com `debugEnabled`, `log.info` de `purge_debug step=summary_read` antes de `readNextSummary`, `purge_debug step=detail_read` antes de `readNextDetail`, `purge_debug step=detail_delete account_id=<id>` antes de `deleteDetail` e `purge_debug step=summary_delete account_id=<id>` antes de `deleteSummary`;
    - nenhuma linha antes de `subtractTotals` nem do `commit`, nem no caminho de falha;
    - nada muda no Registro de erro, nas confirmações nem nos códigos de retorno.
  - Rodar a suíte inteira: os testes de AC-1 a AC-9 que chamam o serviço passam, e os da 011 continuam passando.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9 — component: api — files: api/src/main/java/com/example/demo/service/PurgeParameters.java, api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java — depends on: T-01
- [x] **T-03** [P] O quarto parâmetro no disparo da execução (D-2):
  - `ExpiredAuthorizationPurgeLauncher` passa também `purge.getDebugFlag()` ao `run` de quatro argumentos;
  - em `application.properties`, na seção da 011, `authorization.purge.debug-flag=` vazio, com o comentário: só "Y" liga as linhas de depuração, que vão para o log da aplicação no nível INFO.
  - Rodar a suíte inteira (o lançador e o arquivo de propriedades são da 011). A variante de AC-7 pelo lançador passa depois de T-02.
  - covers: AC-7 — component: api — files: api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeLauncher.java, api/src/main/resources/application.properties — depends on: T-01
- [x] **T-04** Rodar a suíte inteira e confirmar que tudo passa: `mvn -q test` no `api`, com os testes de 001 a 012 e os de AC-1 a AC-9 desta funcionalidade — depends on: T-01, T-02, T-03
