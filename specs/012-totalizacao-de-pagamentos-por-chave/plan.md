# Plan: Totalização de pagamentos por chave

- **Feature:** 012-totalizacao-de-pagamentos-por-chave
- **Spec:** specs/012-totalizacao-de-pagamentos-por-chave/spec.md

## Technical summary
A totalização é uma execução em lote dentro do componente `api` (Java 21, Spring Boot), disparada ao iniciar a aplicação com o perfil Spring `payment-totals`, do mesmo jeito que o purge da 011 (DEC-0203). Nesse perfil a aplicação sobe sem servidor web, roda a totalização uma vez e termina o processo com o código de retorno (0 ou 16). Não há parâmetros.

O serviço `PaymentTotalsService` faz duas fases:
1. **Leitura** (uma transação só de leitura): lê os Registros de pagamento um a um, em ordem crescente de `id`, e acumula em memória, por chave, a contagem, os créditos, os débitos e o líquido (BR-1, BR-2). Se uma leitura falha, registra T001 e devolve 16 sem gravar nada (BR-7).
2. **Gravação** (uma transação por chave): para cada chave acumulada, um `UPDATE` relativo soma os quatro totais ao Totais existente; se nenhuma linha muda, um `INSERT` cria o Totais (BR-3). Se a gravação de uma chave falha, a transação dela é desfeita, registra T002 e segue com a próxima (BR-6). No fim, devolve 0.

Duas tabelas novas (`payment_totals` e `payment_record`) numa migração Flyway V4. O acesso passa por uma porta nova (`PaymentTotalsStore`) com adaptador JPA, como na 011, para os testes simularem as falhas.

## Constitution compliance
- [x] Spec approved and with no open questions: gate `spec` aprovado. Q-1 a Q-8 respondidas (DEC-0200 a DEC-0207). `stories.md` não marca nenhum valor como suposição a aprovar: todos citam um elemento da spec ou uma decisão.
- [x] Every AC has a test strategy (table below). Os 11 critérios são testados no `api`.
- [x] No new dependency, or justified in Decisions: nenhuma. Spring Boot, Spring Data JPA, Spring TX, Flyway e Lombok já estão em `api/pom.xml`.
- [ ] Monetary values in cents: não atendido. A spec exige decimal exato com 2 casas (NFR-1, DEC-0048), e o projeto guarda valores em `numeric` com `BigDecimal` desde a 001. Toda a soma é feita em `BigDecimal`, nunca em ponto flutuante.
- [ ] Inputs validated by Pydantic; correct HTTP status codes: não se aplica (componente Java, sem HTTP, sem entrada externa). A spec proíbe validar os registros (BR-5, DEC-0068). O sinal do resultado é o código de retorno do processo, 0 ou 16 (DEC-0022).
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido. Segue-se `context.md`: `api` Java Spring Boot (`mvn -q test`), com nomes em inglês, como em 001 a 011 (D-1).
- Segurança (NFR-3):
  - A chave de pagamento é dado pessoal: o Registro de erro e o log da aplicação nunca a recebem, nem os valores. `event_key` fica vazio, e `error_code_1` traz só SQLState e nomes de classes, nunca a mensagem da exceção.
  - O perfil `payment-totals` baixa o log de parâmetros de SQL do Hibernate, que no `application.properties` está em TRACE e escreveria a chave no log (D-2).
  - Testes só com as chaves e valores fictícios da spec.
- Simplicidade:
  - Fica fora tudo o que a spec lista em "Out of scope": validação, cadastro ou carga de Registros de pagamento, marcação de registros já totalizados, limite e estouro, consulta ou relatório, auditoria, agendamento, tela, execuções simultâneas e o nome PAUTBUNL.
  - Reaproveita-se o que existe: o padrão de lote da 011 (perfil, lançador, `ExitCodeGenerator`), o `ErrorLogService`, a descrição técnica de `ScreenFraudMarkingException.detailOf`, o padrão porta/adaptador com substituto roteirizável e a `FakePortsConfiguration` dos testes.

## Affected components
Só o componente **api** é afetado. O `web` não muda. Cada arquivo tem o caminho completo a partir da raiz do repositório.

**Mudança de arquitetura:** nenhuma camada nova e nenhum sistema externo novo. Há duas tabelas novas no banco relacional que o `api.persistence` já escreve. O ponto de entrada novo é o lançador `PaymentTotalsLauncher` (`api.service`), ativo só no perfil `payment-totals`, ao lado do `ExpiredAuthorizationPurgeLauncher` da 011.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java` | Novo: testes de aceitação de AC-1 a AC-11 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/ScriptedPaymentTotalsStore.java` | Novo: substituto `@Primary` da porta `PaymentTotalsStore`. Delega ao adaptador real (bean `jpaPaymentTotalsStore`), falha quando o teste manda e conta as chamadas (D-7) |
| api | `api/src/main/java/com/example/demo/service/PaymentTotalsStore.java` | Novo: a porta de leitura e gravação da totalização (seção "Contracts") |
| api | `api/src/main/java/com/example/demo/dto/PaymentRecordDto.java` | Novo: projeção do Registro de pagamento: `id`, `paymentKey`, `transactionAmount`, `transactionType` |
| api | `api/src/main/java/com/example/demo/service/PaymentTotalsService.java` | Novo: a totalização inteira (D-3, D-4, D-5, D-6) |
| api | `api/src/main/resources/db/migration/V4__Create_payment_tables.sql` | Novo: tabelas `payment_totals` (ENT-1) e `payment_record` (ENT-2) (seção "Data model") |
| api | `api/src/main/java/com/example/demo/entity/PaymentTotals.java` | Novo: entidade JPA de `payment_totals` |
| api | `api/src/main/java/com/example/demo/entity/PaymentRecord.java` | Novo: entidade JPA de `payment_record` |
| api | `api/src/main/java/com/example/demo/repository/PaymentRecordRepository.java` | Novo: o próximo registro depois de um `id`, projetado em `PaymentRecordDto` com `Limit.of(1)` |
| api | `api/src/main/java/com/example/demo/repository/PaymentTotalsRepository.java` | Novo: `addTotals` (`UPDATE` relativo das quatro colunas) e `insertTotals` (`INSERT`) |
| api | `api/src/main/java/com/example/demo/repository/JpaPaymentTotalsStore.java` | Novo: adaptador da porta, bean `jpaPaymentTotalsStore`, todos os métodos em `Propagation.MANDATORY` (D-4) |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novos T001 e T002 (seção "Data model"); os demais não mudam |
| api | `api/src/main/java/com/example/demo/service/PaymentTotalsLauncher.java` | Novo: `ApplicationRunner` e `ExitCodeGenerator`, `@Profile("payment-totals")`. Chama o serviço e guarda o código de retorno (D-2) |
| api | `api/src/main/resources/application-payment-totals.properties` | Novo: sem servidor web e sem log de SQL nem de parâmetros (D-2) |
| api | `api/src/main/java/com/example/demo/DemoApplication.java` | Com o perfil `purge` ou `payment-totals` ativo, termina o processo com o código do lançador. Sem esses perfis, nada muda (D-2) |

Reaproveitado sem mudança:
- `api/src/main/java/com/example/demo/service/ErrorLogService.java`
- `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` (`detailOf`, do mesmo pacote do serviço)
- `api/src/main/java/com/example/demo/entity/ErrorLog.java`
- `api/src/main/resources/db/migration/V2__Create_error_log_table.sql`
- `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java`: só a configuração `FakePortsConfiguration`

**Impacto em funcionalidades entregues.**
- **Supersedes:** a spec não tem a seção. A DEC-0207 substitui a DEC-0009 só para esta totalização, e a DEC-0200 substitui a DEC-0066. A spec da 001 cita o domínio de pagamentos só em "Out of scope" (DEC-0009); não é critério nem regra, e nenhum teste da 001 a 011 verifica a ausência dessas tabelas. Não há pré-requisito P-n.
- **Mudanças aditivas em arquivos compartilhados:** `ErrorLocation` (novos códigos) e `DemoApplication` (mais um perfil de lote). Nenhum teste de outra funcionalidade verifica a lista de códigos, e o `main` não roda nos testes. As tarefas que mexem nesses arquivos rodam a suíte inteira.
- **Novos beans e tabelas:** `JpaPaymentTotalsStore` e `PaymentTotalsService` sobem em todos os contextos, inclusive em `ApplicationDefaultContextTest`, e a V4 roda em todos os bancos de teste. O Hibernate valida as duas entidades novas contra a V4 (`ddl-auto=validate`). O lançador só existe com o perfil `payment-totals`, que nenhum outro teste ativa.

## Contracts
Forma técnica em `specs/012-totalizacao-de-pagamentos-por-chave/contracts.yaml`. A totalização não tem API, evento nem sistema externo (NFR-2).

**Disparo da execução** (a operação; agendamento fora do escopo):

```
java -jar demo.jar --spring.profiles.active=payment-totals
```

Código de saída do processo: 0 no fim normal, inclusive com falha na gravação de alguma chave (AC-9); 16 na falha de leitura (AC-10). Uma exceção inesperada fora das falhas da spec sobe pelo Spring Boot com o código 1.

**Assinaturas** (pacote `com.example.demo`):
- `service.PaymentTotalsService`:
  - `public int run()` devolve 0 ou 16;
  - constantes `RETURN_CODE_NORMAL = 0` e `RETURN_CODE_ABEND = 16`.
- `service.PaymentTotalsStore` (porta; exige uma transação aberta pelo serviço; toda falha técnica é `RuntimeException`; "não há mais" é `Optional.empty()`):
  - `Optional<PaymentRecordDto> readNextRecord(Long afterId)`: o registro de menor `id` maior que o dado (`null` = o primeiro de todos).
  - `void addTotals(String paymentKey, long count, BigDecimal creditAmount, BigDecimal debitAmount, BigDecimal netAmount)`: `UPDATE` relativo das quatro colunas do Totais da chave; se nenhuma linha muda, `INSERT` do Totais com os quatro valores; qualquer outro número de linhas falha.
- `service.PaymentTotalsLauncher implements ApplicationRunner, ExitCodeGenerator`, com `@Component` e `@Profile("payment-totals")`.

| Tipo | Id | Tabela | Uso |
| --- | --- | --- | --- |
| Tabela | ENT-1 | `payment_totals` (V4, nova) | `UPDATE` relativo de `total_count`, `credit_amount`, `debit_amount`, `net_amount` por `payment_key`; `INSERT` quando a chave não tem Totais |
| Tabela | ENT-2 | `payment_record` (V4, nova) | só leitura, um a um, em `id` crescente; nunca alterada |
| Tabela | ENT-3 | `error_log` (V2, sem mudança) | um T001 na falha de leitura; um T002 por chave cuja gravação falha |

## Data model
- **Migração `V4__Create_payment_tables.sql`** (sintaxe aceita pelo H2 e pelo PostgreSQL, como V1 a V3):
  - `payment_totals`: `payment_key VARCHAR(14) NOT NULL` (chave primária), `total_count BIGINT NOT NULL`, `credit_amount NUMERIC(31,2) NOT NULL`, `debit_amount NUMERIC(31,2) NOT NULL`, `net_amount NUMERIC(31,2) NOT NULL`. Sem `CHECK`: os totais não são conferidos (BR-5) e o líquido pode ser negativo (BR-3).
  - `payment_record`: `id BIGINT GENERATED BY DEFAULT AS IDENTITY` (chave primária), `payment_key VARCHAR(14) NOT NULL`, `transaction_amount NUMERIC(12,2) NOT NULL`, `transaction_type CHAR(1) NOT NULL`. Sem `CHECK` (BR-5) e sem chave estrangeira para `payment_totals` (D-5).
  - `VARCHAR` na chave, e não `CHAR`: a comparação é exata, sem completar com espaços (BR-1).
- **Entidades** `PaymentTotals` (`paymentKey`, `totalCount` `Long`, `creditAmount`, `debitAmount`, `netAmount` `BigDecimal`) e `PaymentRecord` (`id`, `paymentKey`, `transactionAmount` `BigDecimal`, `transactionType` `String` com `@JdbcTypeCode(Types.CHAR)`, como em `ErrorLog`).
- **`ErrorLocation`** (novos; mensagem até 50 caracteres):

  | Código | Mensagem | Nível | Subsistema | Quando | `event_key` | `error_code_2` |
  | --- | --- | --- | --- | --- | --- | --- |
  | T001 | PAYMENT RECORD READ FAILED | CRITICAL | DB | falha ao ler o próximo Registro de pagamento (AC-10) | vazio | `records_read=<n>`: registros lidos com sucesso até a falha |
  | T002 | PAYMENT TOTALS WRITE FAILED | CRITICAL | DB | falha ao gravar os totais de uma chave (AC-9) | vazio | vazio |

  - `error_code_1` é a descrição técnica da falha, por `ScreenFraudMarkingException.detailOf`: o SQLState da primeira `SQLException` da cadeia, se houver, e os nomes simples das classes da exceção e da causa raiz, cortados em 100 caracteres. Nunca a mensagem da exceção, a chave nem os valores (NFR-3).
  - `program_id`/`transaction_id` são os de `ErrorLogService`, sem mudança (Riscos).

## Decisions
- **D-1** Stack e convenções de `context.md`: `api` em Java 21 e Spring Boot, com JUnit 5, AssertJ, `JdbcTemplate` nos testes e nomes em inglês nas camadas existentes (`service`, `repository`, `entity`, `dto`, `enums`). Reason: é o código de 001 a 011. Rejected alternative: Python/FastAPI da constituição, que não existe no repositório.
- **D-2** Ponto de entrada em lote: o perfil Spring `payment-totals`, como o `purge` da 011 (DEC-0203).
  - `application-payment-totals.properties`: `spring.main.web-application-type=none`; `spring.jpa.show-sql=false`; `logging.level.org.hibernate.SQL`, `logging.level.org.hibernate.type.descriptor.sql.BasicBinder` e `logging.level.org.hibernate.orm.jdbc.bind` em `WARN`. Sem isso, o `application.properties` escreveria no log os parâmetros de cada consulta, isto é, a chave de pagamento (NFR-3).
  - `PaymentTotalsLauncher` (`@Profile("payment-totals")`) roda a totalização uma vez ao subir e expõe o código de retorno como `ExitCodeGenerator`.
  - `DemoApplication.main` passa a terminar o processo também com esse perfil (`Profiles.of("purge | payment-totals")`).
  - O processo da API e as suas verificações de saúde não são tocados: o lote roda em outro processo, sem web.
  - Rejected alternatives: endpoint HTTP ou tela (fora do escopo, DEC-0203); Spring Batch (dependência nova, com tabelas de metadados que a NFR-1 não permite).
- **D-3** Laço da totalização (UC-1):
  1. Abre uma transação só de leitura.
  2. Lê o próximo registro pela porta, depois do último `id` lido. Sem mais registros, fecha a transação de leitura.
  3. Acumula num `LinkedHashMap<String, …>` pela chave exatamente como veio (`String.equals`, sem `trim` nem maiúsculas, BR-1): contagem + 1; se o tipo é exatamente `"C"` (`"C".equals(tipo)`), soma o valor aos créditos e ao líquido; senão, soma aos débitos e subtrai do líquido (BR-2). Valor zero também entra (BR-5). Volta ao passo 2.
  4. Sem nenhuma chave acumulada, devolve 0 sem gravar (AC-8, BR-7).
  5. Para cada chave, na ordem em que apareceu pela primeira vez, grava os quatro acumulados (D-4) na sua própria transação. Uma falha desfaz só essa chave, registra T002 e passa à seguinte (BR-6).
  6. Devolve 0.

  A ordem de leitura é a de `id` crescente: a ordem em que os registros foram gravados (BR-1). O total por chave não depende da ordem (AC-3).
  Reason: BR-1, BR-2, BR-3, BR-7 e UC-1. Rejected alternative: somar com `GROUP BY` no banco, que não deixa registrar o total de registros lidos até a falha (AC-10).
- **D-4** Acesso a dados (porta `PaymentTotalsStore`, adaptador `JpaPaymentTotalsStore`, todos os métodos em `Propagation.MANDATORY`):
  - **Próximo registro:** JPQL `select new PaymentRecordDto(...) from PaymentRecord r where r.id > :afterId order by r.id` com `Limit.of(1)`; para o primeiro, `afterId = Long.MIN_VALUE`. A projeção não fica no contexto de persistência, de modo que a transação de leitura não acumula entidades.
  - **Gravação dos totais:** `update PaymentTotals t set t.totalCount = t.totalCount + :count, t.creditAmount = t.creditAmount + :credit, t.debitAmount = t.debitAmount + :debit, t.netAmount = t.netAmount + :net where t.paymentKey = :key`. Com 1 linha, termina. Com 0 linhas, `INSERT` nativo do Totais com os quatro acumulados, que precisa afetar 1 linha. Qualquer outro resultado lança exceção.
  - Os quatro totais mudam num único comando (`UPDATE` ou `INSERT`), dentro da transação da chave: ou mudam todos, ou nenhum (BR-6, NFR-1). Não se lê nem se confere o Totais existente (BR-5).
  - Rejected alternatives: entidade gerenciada com `save` (lê antes de gravar e regrava a linha inteira); `MERGE`/`ON CONFLICT` (sintaxes diferentes no H2 e no PostgreSQL).
- **D-5** Hierarquia resumo e detalhe (BR-4, AC-6): o Registro de pagamento pertence ao Totais da mesma `payment_key`, pelo valor da chave, sem chave estrangeira. Reason: o registro existe antes do seu Totais (AC-1, AC-2, AC-3), e uma chave estrangeira impediria isso. A totalização nunca grava em `payment_record`: a porta não tem nenhum método de escrita nessa tabela.
- **D-6** Falhas (BR-6, BR-7, NFR-3, DEC-0022, DEC-0073, DEC-0206):
  - **Leitura** (qualquer `RuntimeException` de `readNextRecord`, ou da transação de leitura): desfaz a transação de leitura, registra um T001 com `records_read=<registros lidos com sucesso>`, não grava nenhum total e devolve 16. Uma nova execução recomeça do primeiro registro.
  - **Gravação de uma chave** (qualquer `RuntimeException` de `addTotals` ou do `commit` da chave): a transação da chave é desfeita, registra um T002 e segue. O retorno continua 0.
  - As transações são programáticas, por `TransactionTemplate` sobre o `PlatformTransactionManager` (uma de leitura `readOnly`, uma por chave). O `ErrorLogService` grava em transação própria (`REQUIRES_NEW`), e o registro sobrevive ao *rollback*.
  - Uma falha ao gravar no Registro de erro vai só ao log da aplicação, só com o código e o nome da classe da exceção, e o retorno não muda (como na 011).
- **D-7** Testes pelo serviço, com o banco real (H2 + Flyway) e falhas roteirizadas:
  - `ScriptedPaymentTotalsStore` (`@Primary`) delega ao bean `jpaPaymentTotalsStore`. Por roteiro, falha uma vez:
    - na n-ésima leitura de registro, sem chegar ao banco;
    - na gravação de uma chave, **depois** de delegar: a gravação real acontece e a exceção força o *rollback* da transação da chave. Isso prova que nenhum dos quatro totais muda (AC-9).
  - A exceção simulada é uma `DataAccessResourceFailureException` com uma `SQLException` como causa. O texto das duas traz a chave e um valor fictícios, que não podem chegar ao Registro de erro nem ao log.
  - Conta as chamadas e guarda a ordem das chaves gravadas.
  - T-01 cria a porta, o DTO e o serviço com a assinatura final e corpo `UnsupportedOperationException`, para o teste compilar sem quebrar a suíte. Até a V4 e o adaptador existirem, o contexto desta classe não sobe; depois, os testes falham no serviço.
  - Reason: o padrão da 011 e "os testes falham antes". Rejected alternative: simular falhas com DDL no H2 compartilhado.

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java`, com `// Feature: 012-totalizacao-de-pagamentos-por-chave` na primeira linha e o slug no Javadoc da classe.

**Montagem:**
- `@SpringBootTest` com `@ActiveProfiles({"test", "payment-totals"})`. O lançador existe no contexto e roda uma vez na subida, com as tabelas vazias (retorno 0, nada gravado).
- `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` e de uma configuração própria com `ScriptedPaymentTotalsStore` (`@Primary`).
- A classe não é `@Transactional`: a totalização confirma de verdade, e o teste lê o resultado por `JdbcTemplate`.
- Antes de cada teste: limpar `error_log`, `payment_record` e `payment_totals`; zerar os roteiros e os contadores do substituto.
- Semeado por JDBC, só com as chaves fictícias da spec (`FUNC0001202603`, `FUNC0002202603`, `FUNC0003202603`) e os seus valores, na ordem de cada critério.
- Os valores são comparados como `BigDecimal` com 2 casas (`120.00`, `-18.00`).

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac1_cria_totais_da_chave_com_contagem_creditos_debitos_e_liquido | Integração (serviço + banco) |
| AC-2 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac2_tipo_diferente_de_C_maiusculo_conta_como_debito | Integração (serviço + banco) |
| AC-3 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac3_cada_registro_entra_so_nos_totais_da_sua_chave | Integração (serviço + banco) |
| AC-4 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac4_soma_aos_totais_existentes_sem_criar_outro | Integração (serviço + banco) |
| AC-5 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac5_chave_sem_registros_mantem_os_totais | Integração (serviço + banco) |
| AC-6 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac6_registros_de_pagamento_continuam_como_estavam | Integração (serviço + banco) |
| AC-7 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac7_sem_validacao_soma_valor_zero_e_nao_corrige_totais | Integração (serviço + banco) |
| AC-8 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac8_sem_registros_termina_normalmente_sem_gravar | Integração (serviço, lançador + banco) |
| AC-9 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac9_falha_na_gravacao_de_uma_chave_registra_erro_e_segue | Integração (serviço + banco) |
| AC-10 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac10_falha_na_leitura_registra_erro_nao_grava_e_retorna_16 | Integração (serviço, lançador + banco) |
| AC-11 | api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java::test_ac11_nova_execucao_soma_os_mesmos_registros_de_novo | Integração (serviço + banco) |

O que alguns testes verificam além do nome:
- **AC-1:** retorno 0; uma única linha em `payment_totals`: `FUNC0001202603`, 3, 120.00, 30.00, 90.00; `error_log` vazio.
- **AC-2:** tipos `D`, `X`, branco e `c` minúsculo; 4, 0.00, 18.00, -18.00.
- **AC-3:** semeados na ordem do critério; `FUNC0001202603` 2/50.00/10.00/40.00 e `FUNC0002202603` 1/0.00/20.00/-20.00.
- **AC-4:** Totais semeado 5/200.00/50.00/150.00 → 8/320.00/80.00/240.00; uma única linha com essa chave.
- **AC-5:** `FUNC0003202603` semeado 3/30.00/0.00/30.00 junto com os registros da AC-1: continua igual, coluna a coluna; `FUNC0001202603` fica como na AC-1.
- **AC-6:** depois da execução da AC-4, as linhas de `payment_record` (`id`, chave, tipo, valor) são iguais, coluna a coluna, às lidas antes da execução, e a contagem de linhas não muda; o Totais de `FUNC0001202603` existe.
- **AC-7:** Totais semeado 0/100.00/40.00/0.00 e registros `C` 0.00 e 10.00 → 2/110.00/40.00/10.00; `error_log` vazio.
- **AC-8:** sem registros e com `FUNC0003202603` semeado: retorno 0, `payment_totals` igual ao semeado, `error_log` vazio, nenhuma chamada de gravação no substituto. O mesmo cenário pelo lançador dá `getExitCode()` 0.
- **AC-9:**
  - Registros da AC-3; a gravação de `FUNC0001202603` falha depois de aplicada.
  - Retorno 0. `FUNC0001202603` não tem Totais; `FUNC0002202603` tem 1/0.00/20.00/-20.00, gravado depois da falha (ordem das chaves no substituto).
  - Variante com o Totais de `FUNC0001202603` semeado (5/200.00/50.00/150.00): os quatro totais ficam iguais ao semeado.
  - Exatamente uma linha T002, `CRITICAL`, `event_key` vazio, `error_code_1` com o nome da classe simulada; nenhuma coluna de `error_log` contém a chave nem os valores, e a saída capturada do log (`OutputCaptureExtension`) não contém a chave.
- **AC-10:**
  - Registros da AC-3; a 2ª leitura de registro falha.
  - Retorno 16. `payment_totals` vazio, nenhuma chamada de gravação no substituto.
  - Exatamente uma linha T001, `CRITICAL`, `event_key` vazio, `error_code_2` = `records_read=1`; nenhuma coluna contém a chave, e a saída capturada do log não contém a chave.
  - O mesmo cenário pelo lançador dá `getExitCode()` 16.
- **AC-11:** duas execuções seguidas sobre os registros da AC-1: depois da primeira, 3/120.00/30.00/90.00; depois da segunda, 6/240.00/60.00/180.00.

## Risks
- **Suposições de `stories.md`:** nenhum valor está marcado como suposição a aprovar; não há suposição pendente.
- **Nenhuma funcionalidade grava Registros de pagamento** (receber, registrar ou carregar está fora do escopo, DEC-0201):
  - O que está em jogo: em produção, `payment_record` nasce vazia, e a totalização só soma o que alguém gravar nela por fora. O formato da tabela (seção "Data model") passa a ser o contrato de quem carregar os dados.
  - Mitigação: nenhuma neste plano. Sugestão (não feita): uma funcionalidade de carga, com a sua própria spec.
- **Uma nova execução soma os mesmos registros de novo** (AC-11, DEC-0201): executar duas vezes por engano duplica os totais, e nada no sistema impede. É a decisão aprovada; fica registrado para a operação.
- **Pontos que a spec não decide, seguidos como descrito aqui** (se o negócio quiser outro, volta à spec):
  - Os códigos e mensagens T001 e T002 e o nível `CRITICAL` dos dois, inclusive do T002, que não muda o retorno 0.
  - Não há mensagem de término anormal depois do T001 (a 011 grava P008): a AC-10 pede "um erro".
  - A ordem de gravação das chaves: a da primeira aparição na leitura. Nenhum critério depende dela.
- **Capacidade técnica** (a spec não tem limite de negócio nem verificação de estouro, DEC-0202): contagem em `BIGINT` e totais em `NUMERIC(31,2)`, muito acima dos 9 dígitos do legado; o valor do registro em `NUMERIC(12,2)`, acima dos 9 dígitos da DEC-0076. Se um total passar da capacidade da coluna, o banco recusa a gravação dessa chave, e o resultado é um T002 (BR-6), sem verificação própria.
- **Memória e volume** (NFR-4 sem meta): os acumulados ficam em memória, um por chave distinta, até o fim da leitura (BR-7 não deixa gravar antes). A leitura faz uma consulta por registro pela chave primária e usa uma projeção não gerenciada. Com muitos milhões de chaves distintas ou de registros, a execução fica lenta ou sem memória. Mitigação: nenhuma pedida pela spec; medir com o volume real antes de produção.
- **Registros gravados durante a execução:** um registro gravado depois do início, com `id` maior que o último lido, entra na mesma execução. A spec diz "os que existem no momento da execução", mas nada grava registros (fora do escopo), e execuções simultâneas também estão fora do escopo.
- **Chave de pagamento em texto puro no banco:** a chave é dado pessoal (NFR-3) e precisa ser comparada exatamente (BR-1). A DEC-0051 pede criptografia em repouso para os dados de autorização, mas não fala da chave de pagamento. Fica como a infraestrutura do banco já protege as demais tabelas.
- **ID do programa no Registro de erro:** o `ErrorLogService` grava sempre `COPAUA0C`/`CP00`, como já acontece com 007, 009 e 011. As linhas da totalização se distinguem pelos códigos T001 e T002.
- **`DemoApplication.main` sem teste automático:** o `System.exit` não roda nos testes. O lançador e o `ExitCodeGenerator` são testados (AC-8, AC-10); a ligação no `main` é verificada na revisão de código.
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic). Mitigação: D-1 e o decimal exato da spec.
