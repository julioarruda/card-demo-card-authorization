# Tasks: Totalização de folha de pagamento

- **Feature:** 013-totalizacao-de-folha-de-pagamento
- **Plan:** specs/013-totalizacao-de-folha-de-pagamento/plan.md

Tarefas pequenas, na ordem de execução. `[P]` = pode rodar em paralelo com a anterior.
Marque `[x]` ao concluir. Cada tarefa com arquivos indica o seu componente (`— component: <name>`), e os seus arquivos ficam dentro dele.

Não há pré-requisito P-n:
- A spec não tem a seção "Supersedes".
- A DEC-0208 substitui a DEC-0009 só para esta totalização, e a DEC-0213 substitui a DEC-0042 só para a folha. Nenhuma spec de 001 a 012 cita a folha em critério ou regra, e nenhum teste depende disso (plano, "Impacto em funcionalidades entregues").
- As mudanças em arquivos compartilhados (`ErrorLocation`, `DemoApplication`) são aditivas. As tarefas que mexem nesses arquivos, ou que acrescentam migração, entidades e beans que sobem em todos os contextos, rodam a suíte inteira.

- [x] **T-01** Escrever os testes de aceitação de AC-1 a AC-19, que devem falhar, no arquivo próprio da funcionalidade. O arquivo tem `// Feature: 013-totalizacao-de-folha-de-pagamento` na primeira linha e o slug no Javadoc da classe (plano, "Test strategy").
  - Criar o substituto `ScriptedPayrollTotalsStore` (`@Primary`, D-7):
    - delega ao bean `jpaPayrollTotalsStore`;
    - falha uma única vez quando roteirizado:
      - na n-ésima chamada de `readNextRecord`, sem chegar ao banco;
      - em `replaceSummary` de uma chave, depois de delegar, para forçar o *rollback*;
    - a exceção é uma `DataAccessResourceFailureException` com `SQLException` como causa, com uma chave e um valor fictícios no texto;
    - conta as chamadas, guarda o maior `limit` pedido a `readEntries` e guarda a ordem das chaves passadas a `replaceSummary`.
  - Criar só a superfície que o teste e o substituto compilam, sem comportamento:
    - a porta `PayrollTotalsStore`, com as assinaturas do plano;
    - os DTOs `PayrollInputRecordDto`, `PayrollInputEntryDto`, `PayrollSummaryDto` e `PayrollDetailDto`, com construtor de todos os campos e a chave e o ID do funcionário fora do `toString`;
    - `PayrollTotalsService` (`@Service`), com `public int run()` lançando `UnsupportedOperationException` e as constantes do plano.
  - Rodar a suíte inteira:
    - os testes novos falham, porque o contexto não sobe sem as tabelas e sem `jpaPayrollTotalsStore`, e o serviço não faz nada;
    - os de 001 a 012 continuam passando.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19 — component: api — files: api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java, api/src/test/java/com/example/demo/authorization/support/ScriptedPayrollTotalsStore.java, api/src/main/java/com/example/demo/service/PayrollTotalsStore.java, api/src/main/java/com/example/demo/dto/PayrollInputRecordDto.java, api/src/main/java/com/example/demo/dto/PayrollInputEntryDto.java, api/src/main/java/com/example/demo/dto/PayrollSummaryDto.java, api/src/main/java/com/example/demo/dto/PayrollDetailDto.java, api/src/main/java/com/example/demo/service/PayrollTotalsService.java
- [x] **T-02** Tabelas e entidades (plano, "Data model"; `contracts.yaml`, tabelas `payroll_input_record` ENT-1, `payroll_input_entry` ENT-2, `payroll_summary` ENT-3 e `payroll_detail` ENT-4).
  - Criar a migração `V5__Create_payroll_tables.sql`, com sintaxe aceita pelo H2 e pelo PostgreSQL:
    - as quatro tabelas com as colunas, os tipos, as chaves primárias e as estrangeiras do plano;
    - todas as colunas `NOT NULL`, menos `payroll_detail.description`;
    - sem `CHECK`;
    - chave em `VARCHAR`: 50 na entrada e 14 no resumo e no detalhe.
  - Criar as entidades JPA `PayrollInputRecord`, `PayrollInputEntry` (com `PayrollInputEntryId`), `PayrollSummary` e `PayrollDetail` (com `PayrollDetailId`):
    - passam no `ddl-auto=validate`, com `lineNumber` em `@JdbcTypeCode(Types.CHAR)`;
    - a chave e o ID do funcionário ficam em `@ToString.Exclude`.
  - Rodar a suíte inteira: a V5 e as entidades entram em todos os contextos, inclusive no `ApplicationDefaultContextTest`.
  - covers: AC-1, AC-10, AC-13, AC-17 — component: api — files: api/src/main/resources/db/migration/V5__Create_payroll_tables.sql, api/src/main/java/com/example/demo/entity/PayrollInputRecord.java, api/src/main/java/com/example/demo/entity/PayrollInputEntry.java, api/src/main/java/com/example/demo/entity/PayrollInputEntryId.java, api/src/main/java/com/example/demo/entity/PayrollSummary.java, api/src/main/java/com/example/demo/entity/PayrollDetail.java, api/src/main/java/com/example/demo/entity/PayrollDetailId.java — depends on: T-01
- [x] **T-03** Acesso a dados (tabelas `payroll_input_record`, `payroll_input_entry`, `payroll_summary` e `payroll_detail`), conforme D-4.
  - `PayrollInputRecordRepository`: o próximo registro com `id` maior que o dado, em `id` crescente, com JPQL `select new PayrollInputRecordDto(...)` e `Limit.of(1)`.
  - `PayrollInputEntryRepository`: os lançamentos de um registro, em `position` crescente, com JPQL `select new PayrollInputEntryDto(...)` e `Limit`.
  - `PayrollSummaryRepository` e `PayrollDetailRepository`:
    - `deleteByPaymentKey`, `@Modifying`;
    - `insertSummary` e `insertDetail`, `@Modifying`, `INSERT` nativo.
  - Adaptador `JpaPayrollTotalsStore` (bean `jpaPayrollTotalsStore`) da porta `PayrollTotalsStore`:
    - todos os métodos em `Propagation.MANDATORY`;
    - `replaceSummary` apaga os detalhes, apaga o resumo, insere o resumo (exige 1 linha) e insere cada detalhe na ordem (exige 1 linha cada);
    - qualquer outro resultado lança exceção sem a chave nem os valores no texto;
    - nenhuma exceção é engolida, e nenhum método escreve nas tabelas de entrada.
  - Rodar a suíte inteira: o bean novo sobe em todos os contextos.
  - covers: AC-1, AC-10, AC-11, AC-13, AC-14, AC-15, AC-19 — component: api — files: api/src/main/java/com/example/demo/repository/PayrollInputRecordRepository.java, api/src/main/java/com/example/demo/repository/PayrollInputEntryRepository.java, api/src/main/java/com/example/demo/repository/PayrollSummaryRepository.java, api/src/main/java/com/example/demo/repository/PayrollDetailRepository.java, api/src/main/java/com/example/demo/repository/JpaPayrollTotalsStore.java — depends on: T-02
- [x] **T-04** [P] Códigos do Registro de erro (tabela `error_log`, ENT-5, sem migração).
  - Acrescentar a `ErrorLocation`:
    - F001 `PAYROLL INPUT READ FAILED` (`CRITICAL`/`DB`);
    - F002 `PAYROLL SUMMARY WRITE FAILED` (`CRITICAL`/`DB`);
    - F003 `PAYROLL KEY LONGER THAN 14` (`CRITICAL`/`APP`);
    - F004 `PAYROLL RECORD OVER 999 ENTRIES` (`CRITICAL`/`APP`).
  - Nenhum outro código muda.
  - Rodar a suíte inteira, porque o arquivo é compartilhado.
  - covers: AC-9, AC-12, AC-16, AC-17 — component: api — files: api/src/main/java/com/example/demo/enums/ErrorLocation.java — depends on: T-01
- [x] **T-05** [P] Tabela estática de tipos de pagamento (D-5).
  - Criar o enum `PayrollPaymentType` com os nove tipos do plano. Cada tipo tem:
    - nome igual à descrição, exatamente como na spec;
    - categoria `GROSS_PAY`, `TAX` ou `DEDUCTION`.
  - Criar `fromName(String)` com comparação exata, que devolve `Optional.empty()` para tipo fora da tabela.
  - covers: AC-1, AC-2, AC-3, AC-10, AC-18 — component: api — files: api/src/main/java/com/example/demo/enums/PayrollPaymentType.java — depends on: T-01
- [ ] **T-06** Implementar `PayrollTotalsService.run` (D-3, D-6).
  - Para cada registro, em `id` crescente:
    1. Ler numa transação `readOnly` (`TransactionTemplate`) o registro e, se a chave tem até 14 code points, até 1.000 lançamentos.
    2. Contar o registro como lido.
    3. Se a chave tem mais de 14 code points, registrar F003 e seguir.
    4. Se vieram mais de 999 lançamentos, registrar F004 e seguir.
    5. Montar o resumo, começando de zero:
       - ID com os primeiros 8 code points e período com os últimos 6, sem transformação;
       - bruto, impostos e deduções por `PayrollPaymentType`, ignorando tipo fora da tabela;
       - líquido `bruto − impostos − deduções`;
       - horas `regulares + extras`, limitadas a 999.99 e com `setScale(2, DOWN)`.
    6. Montar um detalhe por lançamento, na ordem, com `lineNumber` `%03d` a partir de 1, tipo e valor copiados e descrição da tabela ou `null`.
    7. Chamar `replaceSummary` numa transação própria.
  - Na falha de leitura, registrar F001 com `error_code_1` (`ScreenFraudMarkingException.detailOf`) e `error_code_2` = `records_read=<n>`, e devolver 16.
  - Na falha de gravação, registrar F002 com `error_code_1` e seguir.
  - Gravar `event_key` sempre vazio. Uma falha ao gravar no Registro de erro vai só ao log, sem a mensagem da exceção nem a chave.
  - Sem mais registros, devolver 0.

  Os testes de AC-1 a AC-19 que chamam o serviço passam.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19 — component: api — files: api/src/main/java/com/example/demo/service/PayrollTotalsService.java — depends on: T-03, T-04, T-05
- [x] **T-07** [P] Ponto de entrada em lote (D-2).
  - `PayrollTotalsLauncher` (`@Component`, `@Profile("payroll-totals")`, `ApplicationRunner` e `ExitCodeGenerator`): chama `PayrollTotalsService.run()` e guarda o código de retorno para `getExitCode()`.
  - `application-payroll-totals.properties`:
    - `spring.main.web-application-type=none` e `spring.jpa.show-sql=false`;
    - os logs `org.hibernate.SQL`, `org.hibernate.type.descriptor.sql.BasicBinder` e `org.hibernate.orm.jdbc.bind` em `WARN`, para a chave e os valores não irem ao log (NFR-3).
  - Em `DemoApplication.main`, terminar o processo também com o perfil `payroll-totals`: `Profiles.of("purge | payment-totals | payroll-totals")`. Sem os perfis de lote, o comportamento não muda.
  - Rodar a suíte inteira, inclusive o `ApplicationDefaultContextTest` e os testes da 011 e da 012, porque `DemoApplication` é compartilhado.
  - covers: AC-15, AC-16 — component: api — files: api/src/main/java/com/example/demo/service/PayrollTotalsLauncher.java, api/src/main/resources/application-payroll-totals.properties, api/src/main/java/com/example/demo/DemoApplication.java — depends on: T-01
- [ ] **T-08** Rodar a suíte inteira (`mvn -q test` no `api`) e confirmar que tudo passa: os testes de 001 a 012 e os de AC-1 a AC-19 desta funcionalidade — depends on: T-01, T-02, T-03, T-04, T-05, T-06, T-07
