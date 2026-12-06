# Plan: Totalização de folha de pagamento

- **Feature:** 013-totalizacao-de-folha-de-pagamento
- **Spec:** specs/013-totalizacao-de-folha-de-pagamento/spec.md

## Technical summary
A totalização de folha é uma execução em lote dentro do componente `api` (Java 21, Spring Boot). Ela é disparada ao iniciar a aplicação com o perfil Spring `payroll-totals`, como o `purge` da 011 e o `payment-totals` da 012 (DEC-0210). Nesse perfil a aplicação sobe sem servidor web, roda a totalização uma vez e termina o processo com o código de retorno, 0 ou 16 (DEC-0022). Não há parâmetros.

O serviço `PayrollTotalsService` trata **um registro de entrada por vez**, em `id` crescente:
1. **Leitura** (transação só de leitura): o próximo Registro de entrada de folha e até 1.000 dos seus lançamentos, em `position` crescente. Se a leitura falha, registra F001 com o total de registros lidos e devolve 16. O que já foi gravado fica (BR-10).
2. **Recusa**: chave com mais de 14 caracteres (F003) ou mais de 999 lançamentos (F004). O serviço registra o erro sem a chave e segue com o próximo registro (BR-1, BR-7, BR-9).
3. **Cálculo** em memória, com `BigDecimal`:
   - bruto, impostos e deduções pela tabela estática de tipos; o líquido;
   - horas limitadas a 999.99;
   - um detalhe por lançamento, numerado de `001` em diante (BR-2 a BR-7).
4. **Gravação** (uma transação por registro): apaga os detalhes e o resumo da chave e insere o resumo e os detalhes novos (BR-8). Se falha, a transação é desfeita, o serviço registra F002 e segue (BR-10).

Há quatro tabelas novas, numa migração Flyway V5. O acesso passa por uma porta nova (`PayrollTotalsStore`) com adaptador JPA, como na 012, para os testes simularem as falhas.

## Constitution compliance
- [x] Spec approved and with no open questions:
  - gate `spec` aprovado;
  - Q-1 a Q-10 respondidas (DEC-0208 a DEC-0217);
  - nenhum valor de `stories.md` está marcado como suposição a aprovar: todos citam um elemento da spec ou uma decisão.
- [x] Every AC has a test strategy (tabela abaixo). Os 19 critérios são testados no `api`.
- [x] No new dependency, or justified in Decisions: nenhuma dependência nova. Spring Boot, Spring Data JPA, Spring TX, Flyway e Lombok já estão em `api/pom.xml`.
- [ ] Monetary values in cents: não atendido.
  - A spec exige decimal exato com 2 casas (NFR-1, DEC-0048).
  - O projeto guarda valores em `numeric` com `BigDecimal` desde a 001.
  - Toda soma e todo limite são feitos em `BigDecimal`, nunca em ponto flutuante.
- [ ] Inputs validated by Pydantic; correct HTTP status codes: não se aplica.
  - O componente é Java, sem HTTP.
  - A única validação é a que a spec manda: chave com mais de 14 caracteres e mais de 999 lançamentos (BR-1, BR-7). O resto não é validado (DEC-0068, DEC-0213).
  - O sinal do resultado é o código de retorno do processo, 0 ou 16 (DEC-0022).
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido. O plano segue `context.md`: `api` em Java Spring Boot (`mvn -q test`), com nomes em inglês, como de 001 a 012 (D-1).
- Segurança (NFR-3):
  - a chave e o ID do funcionário são dados pessoais: o Registro de erro e o log nunca recebem a chave, o ID nem os valores;
  - `event_key` fica vazio, e `error_code_1` traz só SQLState e nomes de classes, nunca a mensagem da exceção;
  - o perfil baixa o log de SQL e de parâmetros do Hibernate (D-2);
  - os testes usam só as chaves e os valores fictícios da spec.
- Simplicidade:
  - fica fora tudo o que a spec lista em "Out of scope": carga ou marcação de registros de entrada, cálculo de impostos, consulta, relatório, agendamento, tela, execuções simultâneas, aviso de horas e numeração com 4 dígitos;
  - reaproveita-se o padrão de lote da 012: perfil, lançador, `ExitCodeGenerator`, porta e adaptador com substituto roteirizável, `ErrorLogService` e `ScreenFraudMarkingException.detailOf`.

## Affected components
Só o componente **api** é afetado; o `web` não muda. Cada arquivo tem o caminho completo a partir da raiz do repositório.

**Mudança de arquitetura:** nenhuma. Não há camada nova nem sistema externo novo.
- Há quatro tabelas novas no banco relacional que o `api.persistence` já escreve.
- O ponto de entrada novo é o lançador `PayrollTotalsLauncher` (`api.service`), ativo só no perfil `payroll-totals`, ao lado dos lançadores da 011 e da 012.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java` | Novo: testes de aceitação de AC-1 a AC-19 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/ScriptedPayrollTotalsStore.java` | Novo: substituto `@Primary` da porta `PayrollTotalsStore`. Delega ao bean `jpaPayrollTotalsStore`, falha quando o teste manda e conta as chamadas (D-7) |
| api | `api/src/main/java/com/example/demo/service/PayrollTotalsStore.java` | Novo: a porta de leitura e gravação (seção "Contracts") |
| api | `api/src/main/java/com/example/demo/dto/PayrollInputRecordDto.java` | Novo: `id`, `paymentKey`, `regularHours`, `overtimeHours` |
| api | `api/src/main/java/com/example/demo/dto/PayrollInputEntryDto.java` | Novo: `position`, `paymentType`, `amount` |
| api | `api/src/main/java/com/example/demo/dto/PayrollSummaryDto.java` | Novo: `paymentKey`, `employeeId`, `payPeriod`, `grossPay`, `taxesWithheld`, `deductions`, `netPay`, `hoursWorked` |
| api | `api/src/main/java/com/example/demo/dto/PayrollDetailDto.java` | Novo: `lineNumber`, `employeeId`, `payPeriod`, `paymentType`, `amount`, `description` |
| api | `api/src/main/java/com/example/demo/service/PayrollTotalsService.java` | Novo: a totalização inteira (D-3, D-4, D-6) |
| api | `api/src/main/java/com/example/demo/enums/PayrollPaymentType.java` | Novo: a tabela estática dos nove tipos, com o nome, a descrição e a categoria de cada um (D-5) |
| api | `api/src/main/resources/db/migration/V5__Create_payroll_tables.sql` | Novo: as quatro tabelas (seção "Data model") |
| api | `api/src/main/java/com/example/demo/entity/PayrollInputRecord.java` | Novo: entidade JPA de `payroll_input_record` |
| api | `api/src/main/java/com/example/demo/entity/PayrollInputEntry.java` | Novo: entidade JPA de `payroll_input_entry` (`@IdClass`) |
| api | `api/src/main/java/com/example/demo/entity/PayrollInputEntryId.java` | Novo: chave composta (`inputRecordId`, `position`), como `AuthorizationFraudId` |
| api | `api/src/main/java/com/example/demo/entity/PayrollSummary.java` | Novo: entidade JPA de `payroll_summary` |
| api | `api/src/main/java/com/example/demo/entity/PayrollDetail.java` | Novo: entidade JPA de `payroll_detail` (`@IdClass`) |
| api | `api/src/main/java/com/example/demo/entity/PayrollDetailId.java` | Novo: chave composta (`paymentKey`, `lineNumber`) |
| api | `api/src/main/java/com/example/demo/repository/PayrollInputRecordRepository.java` | Novo: o próximo registro depois de um `id`, projetado em `PayrollInputRecordDto`, com `Limit.of(1)` |
| api | `api/src/main/java/com/example/demo/repository/PayrollInputEntryRepository.java` | Novo: os lançamentos de um registro em `position` crescente, projetados em `PayrollInputEntryDto`, com `Limit` |
| api | `api/src/main/java/com/example/demo/repository/PayrollSummaryRepository.java` | Novo: `deleteByPaymentKey` e `insertSummary` (`INSERT` nativo) |
| api | `api/src/main/java/com/example/demo/repository/PayrollDetailRepository.java` | Novo: `deleteByPaymentKey` e `insertDetail` (`INSERT` nativo) |
| api | `api/src/main/java/com/example/demo/repository/JpaPayrollTotalsStore.java` | Novo: adaptador da porta, bean `jpaPayrollTotalsStore`, todos os métodos em `Propagation.MANDATORY` (D-4) |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novos F001 a F004 (seção "Data model"); os demais códigos não mudam |
| api | `api/src/main/java/com/example/demo/service/PayrollTotalsLauncher.java` | Novo: `ApplicationRunner` e `ExitCodeGenerator`, `@Profile("payroll-totals")` (D-2) |
| api | `api/src/main/resources/application-payroll-totals.properties` | Novo: sem servidor web e sem log de SQL nem de parâmetros (D-2) |
| api | `api/src/main/java/com/example/demo/DemoApplication.java` | O processo também termina com o código do lançador quando o perfil `payroll-totals` está ativo. Sem os perfis de lote, nada muda (D-2) |

Reaproveitados sem mudança:
- `api/src/main/java/com/example/demo/service/ErrorLogService.java`;
- `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` (`detailOf`, do mesmo pacote do serviço);
- `api/src/main/java/com/example/demo/entity/ErrorLog.java` e `api/src/main/resources/db/migration/V2__Create_error_log_table.sql`;
- `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java`: só a `FakePortsConfiguration`.

**Impacto em funcionalidades entregues:**
- **Supersedes:** a spec não tem essa seção, e não há pré-requisito P-n.
  - A DEC-0208 substitui a DEC-0009 só para esta totalização, e a DEC-0213 substitui a DEC-0042 só para a folha.
  - Nenhuma spec de 001 a 012 cita a folha em critério ou regra, e nenhum teste verifica a ausência dessas tabelas.
- **Mudanças aditivas em arquivos compartilhados:**
  - `ErrorLocation` ganha códigos novos, e `DemoApplication` ganha mais um perfil de lote;
  - nenhum teste de outra funcionalidade verifica a lista de códigos, e o `main` não roda nos testes;
  - as tarefas que mexem nesses arquivos rodam a suíte inteira.
- **Novos beans e tabelas:**
  - `JpaPayrollTotalsStore` e `PayrollTotalsService` sobem em todos os contextos, inclusive no `ApplicationDefaultContextTest`;
  - a V5 roda em todos os bancos de teste, e o Hibernate valida as quatro entidades novas contra ela (`ddl-auto=validate`);
  - o lançador só existe com o perfil `payroll-totals`, que nenhum outro teste ativa;
  - as tabelas da 012 (`payment_record`, `payment_totals`) não são tocadas (DEC-0217).

## Contracts
A forma técnica está em `specs/013-totalizacao-de-folha-de-pagamento/contracts.yaml`. A totalização não tem API, evento nem sistema externo (NFR-2).

**Disparo da execução** pela operação (agendamento fora do escopo):

```
java -jar demo.jar --spring.profiles.active=payroll-totals
```

Código de saída do processo:
- 0 no fim normal, inclusive sem registros (AC-15), com registro recusado (AC-9, AC-12) ou com falha na gravação de uma chave (AC-17);
- 16 na falha de leitura (AC-16);
- uma exceção inesperada, fora das falhas da spec, sobe pelo Spring Boot com o código 1.

**Assinaturas** (pacote `com.example.demo`):
- `service.PayrollTotalsService`:
  - `public int run()` devolve 0 ou 16;
  - constantes `RETURN_CODE_NORMAL = 0`, `RETURN_CODE_ABEND = 16`, `MAX_KEY_LENGTH = 14`, `MAX_ENTRIES = 999` e `MAX_HOURS = new BigDecimal("999.99")`.
- `service.PayrollTotalsStore`: a porta exige uma transação aberta pelo serviço. Toda falha técnica é `RuntimeException`.
  - `Optional<PayrollInputRecordDto> readNextRecord(Long afterId)`: o registro de menor `id` maior que o dado. `null` pede o primeiro; `Optional.empty()` quer dizer que não há mais.
  - `List<PayrollInputEntryDto> readEntries(long inputRecordId, int limit)`: até `limit` lançamentos do registro, em `position` crescente.
  - `void replaceSummary(PayrollSummaryDto summary, List<PayrollDetailDto> details)` faz, na ordem:
    1. apaga os detalhes da chave;
    2. apaga o resumo da chave (0 ou 1 linha);
    3. insere o resumo, que precisa afetar 1 linha;
    4. insere cada detalhe na ordem da lista, e cada um precisa afetar 1 linha.

    Qualquer outro resultado lança exceção.
- `service.PayrollTotalsLauncher implements ApplicationRunner, ExitCodeGenerator`, com `@Component` e `@Profile("payroll-totals")`.
- `enums.PayrollPaymentType`:
  - `static Optional<PayrollPaymentType> fromName(String paymentType)`, por comparação exata;
  - `getDescription()`;
  - `getCategory()`, que é `GROSS_PAY`, `TAX` ou `DEDUCTION`.

| Tipo | Id | Tabela | Uso |
| --- | --- | --- | --- |
| Tabela | ENT-1 | `payroll_input_record` (V5, nova) | Só leitura, um a um, em `id` crescente; nunca alterada |
| Tabela | ENT-2 | `payroll_input_entry` (V5, nova) | Só leitura, até 1.000 por registro, em `position` crescente; nunca alterada |
| Tabela | ENT-3 | `payroll_summary` (V5, nova) | `DELETE` e `INSERT` por `payment_key`, na transação da chave |
| Tabela | ENT-4 | `payroll_detail` (V5, nova) | `DELETE` por `payment_key` e um `INSERT` por detalhe, na mesma transação |
| Tabela | ENT-5 | `error_log` (V2, sem mudança) | F001 a F004, como na seção "Data model" |

## Data model
**Migração `V5__Create_payroll_tables.sql`.** A sintaxe é aceita pelo H2 e pelo PostgreSQL, como V1 a V4. Nenhuma tabela existente muda.

| Tabela | Colunas | Chaves |
| --- | --- | --- |
| `payroll_input_record` (ENT-1) | `id BIGINT GENERATED BY DEFAULT AS IDENTITY`, `payment_key VARCHAR(50)`, `regular_hours NUMERIC(12,2)`, `overtime_hours NUMERIC(12,2)` | PK `id` |
| `payroll_input_entry` (ENT-2) | `input_record_id BIGINT`, `position INTEGER`, `payment_type VARCHAR(50)`, `amount NUMERIC(12,2)` | PK (`input_record_id`, `position`); FK `input_record_id` → `payroll_input_record.id` |
| `payroll_summary` (ENT-3) | `payment_key VARCHAR(14)`, `employee_id VARCHAR(8)`, `pay_period VARCHAR(6)`, `gross_pay`, `taxes_withheld`, `deductions`, `net_pay` `NUMERIC(31,2)`, `hours_worked NUMERIC(13,2)` | PK `payment_key` |
| `payroll_detail` (ENT-4) | `payment_key VARCHAR(14)`, `line_number CHAR(3)`, `employee_id VARCHAR(8)`, `pay_period VARCHAR(6)`, `payment_type VARCHAR(50)`, `amount NUMERIC(12,2)`, `description VARCHAR(50)` | PK (`payment_key`, `line_number`); FK `payment_key` → `payroll_summary.payment_key` |

- Todas as colunas são `NOT NULL`, menos `payroll_detail.description`.
- Não há `CHECK` em nenhuma tabela: nada é validado além da BR-1 e da BR-7.
- A chave é `VARCHAR`, não `CHAR`: a comparação é exata, sem completar com espaços (BR-1, AC-8).
- Em `payroll_input_record`, a chave cabe até 50 caracteres. Assim a chave de 15 caracteres chega à totalização e é recusada por ela (AC-9). No resumo e no detalhe, a chave tem no máximo 14.
- `hours_worked NUMERIC(13,2)` comporta a soma de quaisquer duas horas de entrada, inclusive negativas, que a spec não limita (Riscos).

**Entidades JPA** `PayrollInputRecord`, `PayrollInputEntry`, `PayrollSummary` e `PayrollDetail`:
- os tipos casam com a V5 (`ddl-auto=validate`), e `lineNumber` leva `@JdbcTypeCode(Types.CHAR)`, como em `PaymentRecord`;
- a chave e o ID do funcionário ficam fora do `toString` (`@ToString.Exclude`), como na 012.

**Tabela estática `PayrollPaymentType`** (DEC-0211). Cada tipo tem descrição igual ao nome:

| Constante | Nome e descrição | Categoria |
| --- | --- | --- |
| `SALARY` | `salário` | `GROSS_PAY` |
| `BONUS` | `bônus` | `GROSS_PAY` |
| `OVERTIME` | `hora extra` | `GROSS_PAY` |
| `ADDITIONAL` | `adicional` | `GROSS_PAY` |
| `FEDERAL_TAX` | `imposto federal` | `TAX` |
| `STATE_TAX` | `imposto estadual` | `TAX` |
| `LOCAL_TAX` | `imposto local` | `TAX` |
| `SOCIAL_SECURITY` | `seguridade social` | `TAX` |
| `DEDUCTION` | `dedução` | `DEDUCTION` |

**`ErrorLocation`**: códigos novos, com mensagem de até 50 caracteres.

| Código | Mensagem | Nível | Subsistema | Quando | `error_code_1` | `error_code_2` |
| --- | --- | --- | --- | --- | --- | --- |
| F001 | PAYROLL INPUT READ FAILED | CRITICAL | DB | falha ao ler um registro de entrada ou os seus lançamentos (AC-16) | descrição técnica | `records_read=<n>` |
| F002 | PAYROLL SUMMARY WRITE FAILED | CRITICAL | DB | falha ao gravar o resumo ou os detalhes de uma chave (AC-17) | descrição técnica | vazio |
| F003 | PAYROLL KEY LONGER THAN 14 | CRITICAL | APP | chave com mais de 14 caracteres (AC-9) | vazio | vazio |
| F004 | PAYROLL RECORD OVER 999 ENTRIES | CRITICAL | APP | registro com mais de 999 lançamentos (AC-12) | vazio | vazio |

- `event_key` fica sempre vazio (NFR-3).
- A descrição técnica vem de `ScreenFraudMarkingException.detailOf`: o SQLState da primeira `SQLException` da cadeia, se houver, e os nomes simples das classes da exceção e da causa raiz. Nunca a mensagem, a chave nem os valores.
- `records_read` conta os registros de entrada lidos por inteiro (registro e lançamentos) antes da falha, recusados inclusive.
- `program_id` e `transaction_id` são os de `ErrorLogService`, sem mudança (Riscos).

## Decisions
- **D-1** Stack e convenções de `context.md`:
  - `api` em Java 21 e Spring Boot, testado com JUnit 5, AssertJ e `JdbcTemplate`;
  - nomes em inglês nas camadas existentes (`service`, `repository`, `entity`, `dto`, `enums`).

  Reason: é o código de 001 a 012. Rejected alternative: Python/FastAPI da constituição, que não existe no repositório.
- **D-2** Ponto de entrada em lote: o perfil Spring `payroll-totals`, como `purge` (011) e `payment-totals` (012), conforme a DEC-0210.
  - `application-payroll-totals.properties`, com o mesmo conteúdo de `application-payment-totals.properties`:
    - `spring.main.web-application-type=none` e `spring.jpa.show-sql=false`;
    - `logging.level.org.hibernate.SQL`, `logging.level.org.hibernate.type.descriptor.sql.BasicBinder` e `logging.level.org.hibernate.orm.jdbc.bind` em `WARN`. Sem isso, a chave e os valores iriam ao log (NFR-3).
  - `PayrollTotalsLauncher` roda a totalização uma vez ao subir e expõe o código de retorno.
  - `DemoApplication.main` passa a terminar o processo também com esse perfil: `Profiles.of("purge | payment-totals | payroll-totals")`.
  - O processo da API e as suas verificações de saúde não são tocados.

  Rejected alternatives: endpoint ou tela (fora do escopo); Spring Batch (dependência nova, com tabelas de metadados).
- **D-3** Laço da totalização (UC-1), um registro por vez:
  1. Numa transação `readOnly`, o serviço lê o próximo registro depois do último `id` lido. Se a chave tem até 14 caracteres, lê também até `MAX_ENTRIES + 1` (1.000) lançamentos. Sem mais registros, devolve 0; sem nenhum registro, nada foi gravado (AC-15).
  2. Conta o registro como lido.
  3. Se a chave tem mais de 14 caracteres, registra F003 e volta ao passo 1 (BR-1, AC-9). O tamanho é contado em code points (`codePointCount`), como o `varchar` do PostgreSQL conta caracteres.
  4. Se vieram mais de 999 lançamentos, registra F004 e volta ao passo 1 (BR-7, AC-12).
  5. Monta o resumo, começando de zero, a cada registro (BR-2):
     - **cabeçalho:** `employeeId` são os primeiros 8 caracteres da chave e `payPeriod` os últimos 6, por code point e sem `trim` nem mudança de caixa (AC-4, AC-8);
     - **totais:** para cada lançamento, `PayrollPaymentType.fromName` compara o tipo exatamente com o nome. `GROSS_PAY` soma ao bruto, `TAX` aos impostos e `DEDUCTION` às deduções; um tipo fora da tabela não soma (BR-3, BR-4, BR-5, AC-18);
     - **líquido:** `bruto − impostos − deduções`, depois de todos os lançamentos (BR-5);
     - **horas:** `regulares + extras`. Acima de 999.99, passa a 999.99. Depois, `setScale(2, RoundingMode.DOWN)`, sem aviso (BR-6, AC-6).
  6. Monta um detalhe por lançamento, na ordem de `position` (BR-7):
     - `lineNumber` = `String.format("%03d", n)`, com `n` de 1 em diante;
     - ID e período iguais aos do resumo; tipo e valor copiados sem alteração;
     - descrição da tabela estática, ou `null` para tipo fora dela.
  7. Numa transação própria, chama `replaceSummary`. Se falha, registra F002. Em seguida, volta ao passo 1.

  Reason: BR-1 a BR-10 e UC-1. Processar um registro por vez satisfaz por construção "o último registro lido da chave vence" (AC-19) e "o que já foi gravado fica gravado" (AC-16), e a memória fica limitada a um registro.
  Rejected alternative: ler tudo antes de gravar, como na 012. A 012 precisa disso porque acumula entre registros; aqui cada registro é independente.
- **D-4** Acesso a dados (porta `PayrollTotalsStore`, adaptador `JpaPayrollTotalsStore`, todos os métodos em `Propagation.MANDATORY`):
  - **Próximo registro:** JPQL `select new PayrollInputRecordDto(...) ... where r.id > :afterId order by r.id`, com `Limit.of(1)`. O primeiro usa `afterId = Long.MIN_VALUE`.
  - **Lançamentos:** JPQL `select new PayrollInputEntryDto(...) ... where e.inputRecordId = :id order by e.position`, com `Limit.of(limit)`. As projeções não ficam no contexto de persistência.
  - **Substituição** (BR-8, NFR-1): `DELETE` dos detalhes, `DELETE` do resumo, `INSERT` nativo do resumo e `INSERT` nativo de cada detalhe, todos na mesma transação: ou tudo muda, ou nada. Não se lê o resumo existente. Os detalhes são apagados antes do resumo por causa da chave estrangeira.

  Rejected alternatives:
  - `UPDATE` com `INSERT` de reserva, como na 012: precisa de dois caminhos, e aqui a linha inteira muda;
  - `save` de entidade gerenciada: lê antes de gravar, e a chave composta faz `merge`;
  - `MERGE` ou `ON CONFLICT`: a sintaxe difere entre H2 e PostgreSQL.
- **D-5** Tabela estática como enum `PayrollPaymentType` (DEC-0211). A descrição é o nome, e a categoria diz em qual total o tipo entra. A comparação é exata (`String.equals`), sem mudança de caixa nem de acento, porque a spec não manda normalizar nada (BR-1, DEC-0068). Reason: a tabela não muda em execução e é a menor forma de guardá-la. Rejected alternative: tabela no banco, que pediria carga e manutenção fora do escopo.
- **D-6** Falhas e recusas (BR-9, BR-10, NFR-3, DEC-0022, DEC-0057, DEC-0058, DEC-0073, DEC-0214):
  - **Leitura:** qualquer `RuntimeException` da transação de leitura. O serviço registra F001 com `records_read=<n>` e devolve 16. Os registros anteriores continuam gravados, e uma nova execução recomeça do primeiro registro.
  - **Gravação de uma chave:** qualquer `RuntimeException` de `replaceSummary` ou do `commit`. A transação da chave é desfeita, de modo que o resumo e os detalhes anteriores ficam (AC-17). O serviço registra F002 e segue, e o retorno continua 0.
  - **Recusa:** F003 ou F004. O serviço segue, e o retorno continua 0.
  - **Transações:** são programáticas, por `TransactionTemplate`: uma `readOnly` por leitura de registro e uma por gravação de chave. O `ErrorLogService` grava em transação própria (`REQUIRES_NEW`).
  - **Falha ao gravar no Registro de erro:** vai só ao log da aplicação, com o código e o nome da classe da exceção. O retorno não muda (como na 012).
- **D-7** Testes pelo serviço, com o banco real (H2 + Flyway) e falhas roteirizadas:
  - `ScriptedPayrollTotalsStore` (`@Primary`) delega ao bean `jpaPayrollTotalsStore`. Por roteiro, falha uma única vez:
    - na n-ésima chamada de `readNextRecord`, sem chegar ao banco (AC-16);
    - em `replaceSummary` de uma chave, **depois** de delegar: a substituição real acontece e a exceção força o *rollback*, o que prova que nada da chave muda (AC-17).
  - A exceção é uma `DataAccessResourceFailureException` com `SQLException` como causa. O texto traz uma chave e um valor fictícios, que não podem chegar ao Registro de erro nem ao log.
  - O substituto conta as chamadas e guarda a ordem das chaves passadas a `replaceSummary`.
  - Na T-01 só existe a superfície, com a porta, os DTOs e o serviço com corpo `UnsupportedOperationException`, para o teste compilar sem quebrar a suíte.

  Reason: o padrão da 012 e a regra de que os testes falham antes. Rejected alternative: simular falhas com DDL no H2 compartilhado.

## Operational basics
| Basic | This plan |
| --- | --- |
| Inputs that grow (a page, a list, a text, a batch) | **Lançamentos por registro:** no máximo 999. O serviço lê no máximo 1.000; acima de 999, o registro é recusado com F004 e a execução segue (BR-7, AC-12; T-06). **Chave:** acima de 14 caracteres, o registro é recusado com F003 (BR-1, AC-9; T-06). A coluna de entrada tem no máximo 50 caracteres. **Tipo de lançamento:** no máximo 50 caracteres (V5; T-02). **Registros por execução:** sem limite de negócio (BR-9). São tratados um a um, e a memória fica limitada a um registro (D-3; T-06). Não há lista nem página. |
| New settings | Não há configuração nova. O perfil `payroll-totals` só fixa valores (sem web, logs de SQL em `WARN`), e a execução não tem parâmetros (T-07). |
| Health, readiness and liveness checks | Not applicable: o lote roda em outro processo, sem web, e o processo da API e as suas verificações não mudam (D-2). |
| Ordering a person reads | Not applicable: nada é exibido. A ordem dos detalhes é a da entrada, por regra (BR-7), e não é ordenação por nome. |
| Errors and malformed input | Não há HTTP. A entrada malformada que a spec reconhece (chave longa, mais de 999 lançamentos) recusa só o registro, com F003 ou F004, e o retorno fica 0. Falhas técnicas registram F001 (retorno 16) ou F002 (retorno 0), como na 012 e na DEC-0022 (D-6; T-04, T-06). |
| Personal data in logs | A chave, o ID do funcionário e os valores nunca vão ao Registro de erro nem ao log: `event_key` vazio, `error_code_1` sem a mensagem da exceção, `@ToString.Exclude` nas entidades e DTOs e log de SQL e de parâmetros em `WARN` no perfil (NFR-3; T-02, T-06, T-07). |
| Shared state and concurrency | Not applicable: execuções simultâneas estão fora do escopo. Uma execução por processo trata os registros em sequência, e cada chave é gravada na sua própria transação. |

## Test strategy
O arquivo novo é `api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java`, com `// Feature: 013-totalizacao-de-folha-de-pagamento` na primeira linha e o slug no Javadoc da classe.

**Montagem:**
- `@SpringBootTest` com `@ActiveProfiles({"test", "payroll-totals"})`. O lançador roda uma vez na subida, com as tabelas vazias: retorno 0, nada gravado.
- `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` e de uma configuração própria com `ScriptedPayrollTotalsStore` (`@Primary`).
- A classe não é `@Transactional`, e o resultado é lido por `JdbcTemplate`.
- Antes de cada teste:
  - limpar `error_log`, `payroll_detail`, `payroll_summary`, `payroll_input_entry` e `payroll_input_record`, nessa ordem;
  - zerar o roteiro e as contagens do substituto.
- Os dados são semeados por JDBC, só com as chaves e os valores fictícios da spec. Os registros são inseridos na ordem do critério, e os lançamentos com `position` 1, 2, 3… Os tipos são escritos exatamente como na tabela estática (`salário`, `bônus`…).
- Os valores são comparados como `BigDecimal` com 2 casas.
- Nos critérios de recusa e de falha, o teste confere que nenhuma coluna de `error_log` contém a chave, o ID do funcionário nem os valores, e que a saída capturada do log (`OutputCaptureExtension`) também não contém a chave.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac1_bruto_e_soma_de_salario_bonus_hora_extra_e_adicional | Integração (serviço + banco) |
| AC-2 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac2_impostos_retidos_sao_a_soma_dos_quatro_impostos | Integração (serviço + banco) |
| AC-3 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac3_deducoes_e_liquido_bruto_menos_impostos_e_deducoes | Integração (serviço + banco) |
| AC-4 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac4_cabecalho_com_id_do_funcionario_e_periodo_sem_transformacao | Integração (serviço + banco) |
| AC-5 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac5_horas_trabalhadas_sao_regulares_mais_extras | Integração (serviço + banco) |
| AC-6 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac6_horas_acima_de_999_99_passam_a_999_99_sem_aviso | Integração (serviço + banco) |
| AC-7 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac7_valores_negativos_sem_recusa_nem_correcao_e_liquido_negativo | Integração (serviço + banco) |
| AC-8 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac8_chave_de_14_caracteres_com_simbolos_e_processada_como_esta | Integração (serviço + banco) |
| AC-9 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac9_chave_de_15_caracteres_e_recusada_com_erro_e_a_execucao_segue | Integração (serviço + banco) |
| AC-10 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac10_um_detalhe_por_lancamento_numerado_de_001_na_ordem_da_entrada | Integração (serviço + banco) |
| AC-11 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac11_detalhes_sem_ordenar_juntar_nem_omitir_valor_zero | Integração (serviço + banco) |
| AC-12 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac12_registro_com_mais_de_999_lancamentos_e_recusado_e_a_execucao_segue | Integração (serviço + banco) |
| AC-13 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac13_nova_execucao_substitui_resumo_e_detalhes_da_chave | Integração (serviço + banco) |
| AC-14 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac14_resumo_de_cada_registro_comeca_zerado | Integração (serviço + banco) |
| AC-15 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac15_sem_registros_nada_muda_e_termina_normalmente | Integração (serviço, lançador + banco) |
| AC-16 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac16_falha_na_leitura_registra_erro_mantem_o_gravado_e_retorna_16 | Integração (serviço, lançador + banco) |
| AC-17 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac17_falha_na_gravacao_mantem_a_chave_como_estava_e_segue | Integração (serviço + banco) |
| AC-18 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac18_tipo_fora_da_tabela_vira_detalhe_com_descricao_em_branco | Integração (serviço + banco) |
| AC-19 | api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java::test_ac19_o_ultimo_registro_da_mesma_chave_vence | Integração (serviço + banco) |

O que alguns testes verificam além do nome:
- **AC-1 a AC-5 (R1):**
  - retorno 0 e uma única linha em `payroll_summary`;
  - `FUNC0001202603`, `FUNC0001`, `202603`, 3850.00, 900.00, 200.00, 2750.00 e 170.50;
  - `error_log` vazio.
- **AC-6:** R1 com 900.00 e 150.00 de horas; `hours_worked` 999.99; os outros quatro totais como na AC-1 a AC-3; `error_log` vazio.
- **AC-7:** 900.00, 200.00, 900.00 e -200.00; os quatro detalhes com os valores como vieram, inclusive -100.00; `error_log` vazio.
- **AC-8:** a chave `ab-01  /2026XY` gravada byte a byte; `employee_id` `ab-01  /`, `pay_period` `2026XY`, os valores da AC-1 à AC-5 e os 9 detalhes com esse ID e período.
- **AC-9:**
  - a chave de 15 caracteres seguida de R2; retorno 0;
  - nenhuma linha com `payment_key` começando por `FUNC0001` em `payroll_summary` nem em `payroll_detail`, e o resumo e os 2 detalhes de R2 gravados;
  - exatamente um F003, `event_key` vazio, sem a chave em nenhuma coluna nem no log.
- **AC-10:** 9 detalhes, `001` a `009`, com tipo, valor e descrição na ordem de R1 (`001` `salário` 3000.00 `salário` … `009` `dedução` 200.00 `dedução`), todos com `FUNC0001` e `202603`.
- **AC-11:** `001` `bônus` 100.00, `002` `salário` 2000.00, `003` `bônus` 0.00, `004` `imposto federal` 300.00.
- **AC-12:**
  - 1.000 lançamentos semeados em lote, seguidos de R2; retorno 0;
  - nada gravado para `FUNC0005202603`, e R2 gravado;
  - exatamente um F004, com a mensagem `PAYROLL RECORD OVER 999 ENTRIES` e sem a chave;
  - a leitura de lançamentos pediu no máximo 1.000 (contagem do substituto).
- **AC-13:**
  - o resumo semeado com 9999.00, 1000.00, 0.00, 8999.00 e 50.00, e 12 detalhes de `001` a `012`;
  - depois da execução, exatamente os valores da AC-1 à AC-5 e só os 9 detalhes da AC-10;
  - uma única linha em `payroll_summary` com a chave.
- **AC-14:** R1 e R2; `FUNC0002202603` com 1500.00, 100.00, 0.00, 1400.00 e 100.00, e detalhes `001` e `002`.
- **AC-15:**
  - sem registros, com o resumo e os detalhes de `FUNC0001202603` semeados: retorno 0;
  - `payroll_summary` e `payroll_detail` iguais ao semeado, coluna a coluna;
  - nenhuma chamada a `replaceSummary` e `error_log` vazio;
  - pelo lançador, `getExitCode()` 0.
- **AC-16:**
  - R1 e R2, com a 2ª chamada de `readNextRecord` falhando; retorno 16;
  - o resumo e os 9 detalhes de R1 gravados, e nada de R2;
  - exatamente um F001, com `error_code_2` = `records_read=1`, `error_code_1` com o nome da classe simulada e `event_key` vazio, sem chave nem valores no log;
  - pelo lançador, `getExitCode()` 16.
- **AC-17:**
  - o estado da AC-13, mais R1 e R2; `replaceSummary` de `FUNC0001202603` falha depois de aplicado; retorno 0;
  - o resumo e os 12 detalhes de `FUNC0001202603` iguais ao semeado, coluna a coluna;
  - R2 gravado depois da falha (ordem no substituto);
  - exatamente um F002, sem chave nem valores.
- **AC-18:** 3 detalhes, com `002` `comissão` 50.00 e `description` nula; 1000.00, 100.00, 0.00 e 900.00; `error_log` vazio.
- **AC-19:**
  - R1 e depois o 2º registro de `FUNC0001202603`;
  - uma única linha de resumo, com 1500.00, 100.00, 0.00, 1400.00 e 100.00, e só os detalhes `001` e `002`;
  - `error_log` vazio; `replaceSummary` chamado 2 vezes para a chave.

## Risks
- **Suposições de `stories.md`:** nenhum valor está marcado como suposição a aprovar. Não há suposição pendente.
- **Nenhuma funcionalidade grava Registros de entrada de folha** (a carga está fora do escopo, DEC-0210):
  - em produção, `payroll_input_record` e `payroll_input_entry` nascem vazias;
  - o formato das duas tabelas (seção "Data model") passa a ser o contrato de quem carregar os dados.

  Mitigação: nenhuma neste plano. Sugestão (não feita): uma funcionalidade de carga, com spec própria.
- **Grafia dos tipos de pagamento** (D-5, DEC-0211):
  - a tabela estática compara o tipo exatamente com os nomes da spec, em minúsculas e com acento (`salário`, `bônus`, `dedução`…);
  - um tipo escrito de outro jeito (`SALARIO`, `Salário`, `salario`, ou acento em forma decomposta) fica fora da tabela: vira detalhe com descrição em branco e **não entra em nenhum total, sem erro** (BR-3, BR-4, AC-18);
  - quem carregar os dados precisa usar exatamente essas grafias.

  Se o negócio quiser normalizar caixa ou acento, a mudança volta à spec.
- **Pontos que a spec não decide**, seguidos como descrito aqui (se o negócio quiser outro, volta à spec):
  - **Chave com menos de 14 caracteres:** a spec só recusa acima de 14 e manda não validar o formato. O serviço a processa como está: o ID são os primeiros até 8 caracteres e o período os últimos até 6, que se sobrepõem numa chave curta. Nenhum critério cobre o caso.
  - **Horas negativas:** a BR-6 só limita acima de 999.99. A soma negativa é gravada como vem.
  - **Registro sem nenhum lançamento:** gera resumo zerado (horas à parte) e nenhum detalhe. É o resultado direto da BR-2 e da BR-7, sem regra própria.
  - **"Descrição em branco":** é gravada como nulo (atributo opcional na ENT-4).
  - **Recusa com dois motivos:** a chave longa é verificada primeiro e gera só F003, como na ordem do UC-1 (passo 3 antes do passo 4).
  - **Códigos, mensagens e nível do Registro de erro:** F001 a F004 são todos `CRITICAL`, inclusive as recusas. A spec diz "erro" e distingue erro de "aviso" (AC-6, AC-7). Não há mensagem de término anormal depois do F001: a AC-16 pede "um erro", como na 012.
- **Identidade do Registro de entrada:** a ENT-1 diz "Identity: a PAYMENTKEY", mas a AC-19 e a BR-8 têm dois registros com a mesma chave na mesma execução.
  - O plano segue os critérios: o registro tem um `id` técnico, e a chave não é única na entrada.
  - Lida como identidade do funcionário e do período (CLM-1245), não do registro, a ENT-1 continua verdadeira.
- **Capacidade técnica** (a spec não tem limite de valor):
  - os valores de lançamento e as horas de entrada são `NUMERIC(12,2)`, e os totais `NUMERIC(31,2)`;
  - a chave de entrada tem até 50 caracteres e o tipo até 50;
  - um dado acima disso não cabe na tabela de entrada e é recusado pelo banco na carga, que está fora desta funcionalidade.
- **Registros gravados durante a execução:** um registro gravado depois do início, com `id` maior que o último lido, entra na mesma execução. A spec diz "os que existem no momento da execução", mas nada grava registros, e execuções simultâneas estão fora do escopo. É o mesmo risco aceito na 012.
- **Execução interrompida por falha de leitura** (DEC-0057, AC-16): as chaves já gravadas ficam com os valores novos e as demais com os antigos, até a próxima execução, que recomeça do primeiro registro e substitui tudo de novo.
- **Dados pessoais em texto puro no banco:** a chave e o ID do funcionário precisam ser comparados e copiados exatamente (BR-1, BR-2). A DEC-0051 pede criptografia em repouso para os dados de autorização, mas não fala da folha. Ficam como a infraestrutura do banco já protege as demais tabelas.
- **ID do programa no Registro de erro:** o `ErrorLogService` grava sempre `COPAUA0C`/`CP00`, como na 007, 009, 011 e 012. As linhas da folha se distinguem pelos códigos F001 a F004.
- **`DemoApplication.main` sem teste automático:** o `System.exit` não roda nos testes. O lançador e o `ExitCodeGenerator` são testados (AC-15, AC-16), e a ligação no `main` é verificada na revisão de código.
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic). Mitigação: D-1 e o decimal exato da spec.
