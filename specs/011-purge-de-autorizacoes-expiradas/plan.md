# Plan: Purge de autorizações pendentes expiradas

- **Feature:** 011-purge-de-autorizacoes-expiradas
- **Spec:** specs/011-purge-de-autorizacoes-expiradas/spec.md

## Technical summary
O purge é uma execução em lote dentro do componente `api` (Java 21, Spring Boot), disparada ao iniciar a aplicação com o perfil Spring `purge`. Nesse perfil a aplicação sobe sem servidor web, roda o purge uma vez e termina o processo com o código de retorno do purge (0 ou 16). Os três parâmetros de cada execução chegam como propriedades de texto e são validados pelo purge, que aplica os padrões 5, 5 e 10 (BR-4, BR-9, BR-10).

O serviço `ExpiredAuthorizationPurgeService` lê os Resumos em ordem de `account_id` e, para cada resumo, lê os Detalhes um a um, do mais antigo para o mais novo. Cada detalhe expirado é excluído e o resumo acumula em memória o que deve ser subtraído. No fim do resumo:
- se não resta nenhum detalhe, o resumo é excluído;
- se resta algum e algo foi excluído, um único `UPDATE` relativo grava os totais ajustados.

O trabalho fica numa transação programática (`PlatformTransactionManager`), confirmada a cada grupo de N resumos e no fim dos dados. Qualquer falha desfaz a transação, grava um erro crítico e a mensagem de término anormal no Registro de erro (`error_log`, transação própria) e devolve 16.

Não há tabela nova, coluna nova nem migração. A leitura e as gravações passam por uma porta nova (`PurgeStore`) com adaptador JPA, como nas funcionalidades 007 e 009, para que os testes simulem cada falha.

## Constitution compliance
- [x] Spec approved and with no open questions: gate `spec` aprovado em 2026-12-05. Q-1 a Q-7 estão respondidas (DEC-0193 a DEC-0199). `stories.md` não marca nenhum valor como suposição a aprovar: todos citam um elemento da spec ou uma decisão.
- [x] Every AC has a test strategy (table below). Os 23 critérios são testados no `api`, sem parte só de navegador.
- [x] No new dependency, or justified in Decisions: nenhuma. Spring Boot, Spring Data JPA, Spring TX e Lombok já estão em `api/pom.xml`. Não se usa Spring Batch (D-2).
- [ ] Monetary values in cents: não atendido. A spec exige decimal exato (NFR-1, DEC-0048), e o resumo e o detalhe já guardam `numeric` em `BigDecimal` (001). As subtrações são feitas em `BigDecimal` e no próprio banco.
- [ ] Inputs validated by Pydantic; correct HTTP status codes: não se aplica (componente Java, sem HTTP). A única entrada são os três parâmetros da execução, validados por `PurgeParameters` (BR-4, BR-9, BR-10). Fora do permitido, o padrão é aplicado, sem erro (NFR-3). O sinal de resultado é o código de retorno do processo: 0 ou 16.
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido. Segue-se `context.md`: `api` Java Spring Boot (`mvn -q test`), com nomes em inglês, como em 001 a 009 (D-1).
- Segurança:
  - O purge nunca lê o número do cartão: a projeção do detalhe (`PurgeDetailDto`) não tem essa coluna.
  - O Registro de erro e o log levam só o ID da conta, totais e a descrição técnica (SQLState e nomes de classes), nunca a mensagem de uma exceção (NFR-3).
  - Testes só com dados fictícios.
- Simplicidade:
  - Fica fora tudo o que a spec lista em "Out of scope": marcar ou arquivar, Registros de fraude, saldos e limites, depuração, identificador de checkpoint, agendamento, tela ou operação, relatório final, concorrência entre execuções.
  - Reaproveita-se o que existe: as tabelas V1 e V2, o `ErrorLogService`, o `Clock`, o `ResponseCode`, o padrão porta/adaptador e os substitutos de teste da 009, além do `MutableClock` e da `FakePortsConfiguration`.

## Affected components
Só o componente **api** é afetado. O `web` não muda. Cada arquivo tem o caminho completo a partir da raiz do repositório.

**Mudança de arquitetura:** nenhuma camada nova, nenhum sistema externo novo, nenhuma tabela nova. O mapa de arquitetura de `context.md` já prevê "um lote de purge de autorizações pendentes" no `api`. O ponto de entrada novo é o lançador `ExpiredAuthorizationPurgeLauncher` (`api.service`), ativo só no perfil `purge`, ao lado do `AuthorizationCycleLauncher` da 002.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java` | Novo: testes de aceitação de AC-1 a AC-23 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/ScriptedPurgeStore.java` | Novo: substituto `@Primary` da porta `PurgeStore`. Delega ao adaptador real (bean `jpaPurgeStore`), falha quando o teste manda e conta as chamadas (D-9) |
| api | `api/src/main/java/com/example/demo/service/PurgeStore.java` | Novo: a porta de leitura e gravação do purge (seção "Contracts") |
| api | `api/src/main/java/com/example/demo/dto/PurgeDetailDto.java` | Novo: projeção do detalhe usada pelo purge: `id`, `authorizationDate`, `authorizationTime`, `authResponseCode`, `approvedAmount`, `transactionAmount`. Sem número do cartão |
| api | `api/src/main/java/com/example/demo/repository/JpaPurgeStore.java` | Novo: adaptador da porta, com todos os métodos em `Propagation.MANDATORY` (D-5) |
| api | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java` | Novos métodos (D-5): o próximo resumo por `account_id`, `subtractTotals` (`UPDATE` relativo das quatro colunas) e `deleteSummary`. O `findByAccountIdForUpdate` da 001 e a classe `...Impl` não mudam |
| api | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Novos métodos (D-5): o primeiro e o próximo detalhe da conta em (data, hora) crescente, projetados em `PurgeDetailDto` com `Limit.of(1)`, e `deleteDetailById`. Os métodos da 001 e da 009 não mudam |
| api | `api/src/main/java/com/example/demo/service/PurgeParameters.java` | Novo: os três parâmetros resolvidos e a regra de validação (D-4) |
| api | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java` | Novo: o purge inteiro (D-3, D-6, D-7, D-8) |
| api | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeLauncher.java` | Novo: `ApplicationRunner` e `ExitCodeGenerator`, `@Profile("purge")`. Lê os parâmetros de `AuthorizationProperties`, chama o serviço e guarda o código de retorno (D-2) |
| api | `api/src/main/java/com/example/demo/DemoApplication.java` | Com o perfil `purge` ativo, termina o processo com `System.exit(SpringApplication.exit(context))` depois do `run`. Sem o perfil, nada muda (D-2) |
| api | `api/src/main/resources/application-purge.properties` | Novo: `spring.main.web-application-type=none` (D-2) |
| api | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Nova propriedade aninhada `purge` com `expiryDays`, `commitFrequency` e `progressMessageFrequency` (texto, padrão vazio = não informado) |
| api | `api/src/main/resources/application.properties` | Seção da 011: `authorization.purge.expiry-days=`, `authorization.purge.commit-frequency=` e `authorization.purge.progress-message-frequency=`, vazios |
| api | `api/src/main/java/com/example/demo/enums/ErrorLevel.java` | Novo valor `INFO("Information")`. A coluna `level` (`varchar(8)`, sem restrição) já comporta o valor, sem migração |
| api | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Em `emit`, o caso `INFO -> log.info(...)`. Nada mais muda |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novos P001 a P008 (seção "Data model"); os demais não mudam |

Reaproveitado sem mudança:
- `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java`
- `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java`
- `api/src/main/java/com/example/demo/entity/ErrorLog.java`
- `api/src/main/java/com/example/demo/config/ClockConfig.java`
- `api/src/main/java/com/example/demo/enums/ResponseCode.java`
- `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql`
- `api/src/main/resources/db/migration/V2__Create_error_log_table.sql`
- `api/src/test/java/com/example/demo/authorization/support/MutableClock.java`
- `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java`: só a configuração `FakePortsConfiguration`

**Impacto em funcionalidades entregues.**
- **Supersedes:** a spec não tem a seção. A DEC-0194 substitui a DEC-0005 só para o purge, e nenhuma spec entregue (001 a 009) tem critério ou regra que proíba excluir Detalhes ou Resumos. A 001 (BR-18) deixa o controle de volume com o purge, e a 007 já trata o resumo inexistente (DEC-0053). Não há pré-requisito P-n.
- **Mudanças aditivas em arquivos compartilhados:** `ErrorLevel`, `ErrorLogService`, `ErrorLocation`, `AuthorizationProperties`, `application.properties`, os dois repositórios e `DemoApplication`. Nenhum teste de outra funcionalidade verifica a lista de níveis ou de códigos. As tarefas que mexem nesses arquivos rodam a suíte inteira.
- **Novos beans:** `JpaPurgeStore` e `ExpiredAuthorizationPurgeService` sobem em todos os contextos, inclusive em `ApplicationDefaultContextTest`. O lançador só existe com o perfil `purge`, que nenhum outro teste ativa.

## Contracts
Forma técnica em `specs/011-purge-de-autorizacoes-expiradas/contracts.yaml`. O purge não tem API, evento nem sistema externo (NFR-2). As três tabelas são as existentes, sem mudança de esquema.

**Disparo da execução** (a operação de autorizações; agendamento fora do escopo):

```
java -jar demo.jar --spring.profiles.active=purge \
  [--authorization.purge.expiry-days=9] \
  [--authorization.purge.commit-frequency=5] \
  [--authorization.purge.progress-message-frequency=10]
```

As mesmas propriedades podem vir por variável de ambiente, como qualquer propriedade Spring. Código de saída do processo: 0 no fim normal, 16 em falha. Uma exceção inesperada, fora das falhas da spec, sobe pelo Spring Boot com o código 1.

| Propriedade | Tipo | Padrão no arquivo | Valor usado |
| --- | --- | --- | --- |
| `authorization.purge.expiry-days` | texto | vazio | 1 a 99; senão 5 (BR-4) |
| `authorization.purge.commit-frequency` | texto | vazio | 1 a 99 resumos; senão 5 (BR-9) |
| `authorization.purge.progress-message-frequency` | texto | vazio | 1 a 99 confirmações; senão 10 (BR-10) |

**Assinaturas** (pacote `com.example.demo`):
- `service.ExpiredAuthorizationPurgeService`:
  - `public int run(String expiryDays, String commitFrequency, String progressMessageFrequency)` devolve 0 ou 16;
  - constantes `RETURN_CODE_NORMAL = 0` e `RETURN_CODE_ABEND = 16`.
- `service.PurgeParameters`: `record PurgeParameters(int expiryDays, int commitFrequency, int progressMessageFrequency)`, com `static PurgeParameters resolve(String expiryDays, String commitFrequency, String progressMessageFrequency)`.
- `service.PurgeStore` (porta; toda falha técnica é `RuntimeException`; "não há mais" é `Optional.empty()`):
  - `Optional<Long> readNextSummary(Long afterAccountId)`: o `account_id` do primeiro resumo com conta maior que a dada (`null` = o primeiro de todos).
  - `Optional<PurgeDetailDto> readNextDetail(long accountId, PurgeDetailDto after)`: o próximo detalhe da conta em (`authorization_date`, `authorization_time`) crescente (`null` = o primeiro).
  - `void deleteDetail(long detailId)`: exclui exatamente uma linha, senão falha.
  - `void subtractTotals(long accountId, int approvedCount, BigDecimal approvedAmount, int declinedCount, BigDecimal declinedAmount)`: um `UPDATE` relativo; exatamente uma linha, senão falha.
  - `void deleteSummary(long accountId)`: exclui exatamente uma linha, senão falha.
- `service.ExpiredAuthorizationPurgeLauncher implements ApplicationRunner, ExitCodeGenerator`, com `@Component` e `@Profile("purge")`.

| Tipo | Id | Tabela | Uso |
| --- | --- | --- | --- |
| Tabela | ENT-1 | `pending_authorization_summary` (V1, sem mudança) | leitura do próximo `account_id`; `UPDATE` relativo só de `approved_auth_count`, `approved_auth_amount`, `declined_auth_count` e `declined_auth_amount`; `DELETE` por `account_id` |
| Tabela | ENT-2 | `pending_authorization_detail` (V1, sem mudança) | leitura projetada um a um pelo índice único (`account_id`, `authorization_date`, `authorization_time`); `DELETE` por `id` |
| Tabela | ENT-3 | `error_log` (V2, sem mudança) | um P001 a P006 e um P008 por falha; um P007 por mensagem de acompanhamento |

## Data model
- **Sem migração.** As três tabelas são usadas como estão. A coluna `error_log.level` passa a receber também `INFO`.
- **`PurgeParameters.resolve`** (BR-4, BR-9, BR-10), igual para os três parâmetros:
  - o texto é aparado dos espaços das pontas;
  - ausente, vazio, com algum caractere que não seja dígito ASCII (inclusive sinal, ponto e "AB"), igual a zero ou maior que 99 → o padrão (5, 5 ou 10);
  - caso contrário, o valor inteiro (ex.: "9" → 9, "09" → 9).
  - Um texto de dígitos longo demais para `int` é tratado como maior que 99, nunca como erro.
- **`ErrorLevel`:** `WARNING`, `CRITICAL` e o novo `INFO`.
- **`ErrorLocation`** (novos; mensagem até 50 caracteres):

  | Código | Mensagem | Nível | Subsistema | Quando | `event_key` | `error_code_2` |
  | --- | --- | --- | --- | --- | --- | --- |
  | P001 | PURGE SUMMARY READ FAILED | CRITICAL | DB | falha ao ler o próximo resumo | conta do último resumo lido com sucesso (vazio se nenhum) | `summaries_read=<n>` |
  | P002 | PURGE DETAIL READ FAILED | CRITICAL | DB | falha ao ler o próximo detalhe | conta do resumo em processamento | `details_read=<n>` |
  | P003 | PURGE DETAIL DELETE FAILED | CRITICAL | DB | falha ao excluir um detalhe | conta do resumo em processamento | vazio |
  | P004 | PURGE SUMMARY UPDATE FAILED | CRITICAL | DB | falha ao gravar os totais ajustados (DEC-0196) | conta do resumo em processamento | vazio |
  | P005 | PURGE SUMMARY DELETE FAILED | CRITICAL | DB | falha ao excluir o resumo | conta do resumo em processamento | vazio |
  | P006 | PURGE COMMIT FAILED | CRITICAL | DB | falha ao confirmar (grupo ou fim dos dados) | conta do último resumo lido | `summaries_read=<n>` |
  | P007 | PURGE COMMIT PROGRESS | INFO | APP | mensagem de acompanhamento (BR-10) | conta do último resumo lido | `summaries_read=<n>` |
  | P008 | CBPAUP0C ABENDING | INFO | APP | mensagem de término anormal, depois de cada P001 a P006 | vazio | vazio |

  - `error_code_1` (P001 a P006) é a descrição técnica da falha: o SQLState da primeira `SQLException` da cadeia, se houver, e os nomes simples das classes da exceção e da causa raiz (ex.: `40001/CannotAcquireLockException/SQLException`), cortados em 100 caracteres. Nunca a mensagem da exceção.
  - `program_id`/`transaction_id` são os de `ErrorLogService`, sem mudança (Riscos).
  - Os totais são os da execução inteira: resumos lidos com sucesso e detalhes lidos com sucesso, contados desde o início (CLM-0319, CLM-0323, DEC-0034).

## Decisions
- **D-1** Stack e convenções de `context.md`: `api` em Java 21 e Spring Boot, com JUnit 5, AssertJ, `JdbcTemplate` nos testes e nomes em inglês nas camadas existentes (`service`, `repository`, `dto`, `enums`, `config`). Reason: é o código de 001 a 009. Rejected alternative: Python/FastAPI da constituição, que não existe no repositório.
- **D-2** Ponto de entrada em lote: o perfil Spring `purge`.
  - `application-purge.properties` desliga o servidor web.
  - `ExpiredAuthorizationPurgeLauncher` (`@Profile("purge")`) roda o purge uma vez ao subir e expõe o código de retorno como `ExitCodeGenerator`.
  - `DemoApplication.main` termina o processo com esse código quando o perfil está ativo.
  - Sem o perfil, nada muda. O processo da API e as suas verificações de saúde (`/actuator/health`) não são tocados: o purge roda em outro processo, sem web.
  - Reason: a spec pede uma execução em lote com código de retorno 0 ou 16, sem operação nem tela para disparar e sem agendamento (Out of scope). Uma única chave de lançamento evita subir um Tomcat junto com o lote.
  - Rejected alternatives:
    - endpoint HTTP: fora do escopo;
    - Spring Batch: dependência nova, com tabelas de metadados que a NFR-1 proíbe;
    - `@ConditionalOnProperty` com `--spring.main.web-application-type=none` à parte: duas chaves a lembrar a cada disparo.
- **D-3** Laço do purge (BR-1, UC-1):
  1. Resolve os parâmetros (D-4) e lê a data corrente uma única vez, com `LocalDate.now(clock)`.
  2. Abre a transação do grupo.
  3. Lê o próximo resumo pela porta. Se não há mais resumos, confirma e devolve 0 (BR-7).
  4. Lê os detalhes da conta um a um, do mais antigo para o mais novo: a idade é `ChronoUnit.DAYS.between(authorizationDate, hoje)`, e a hora não entra (BR-2). Um detalhe com idade maior que o prazo é excluído (BR-3). Se o código de resposta é `ResponseCode.APPROVED` ("00"), acumula 1 e o `approvedAmount` nas aprovadas; com qualquer outro código, acumula 1 e o `transactionAmount` nas recusadas (BR-5).
  5. No fim dos detalhes: se lidos = excluídos (inclusive zero lidos), exclui o resumo, sem aviso (BR-6, AC-9). Senão, se algo foi excluído, chama `subtractTotals` com os acumulados. Senão, nada.
  6. Conta o resumo no grupo. Quando o grupo atinge a frequência de confirmação, confirma (D-6) e abre outra transação.
  7. Volta ao passo 3.

  A ordem crescente dos detalhes é a do índice único da V1 e a única que torna coerente o AC-15: o primeiro detalhe lido da conta-base, "aprovada-antiga", já foi excluído quando a leitura do segundo falha.
  Reason: BR-1 a BR-7 e UC-1. Rejected alternative: ordem decrescente do legado (complemento da data), que no AC-15 teria lido primeiro "aprovada-recente", sem nada excluído para voltar.
- **D-4** Parâmetros (BR-4, BR-9, BR-10, DEC-0031, DEC-0195):
  - Chegam como texto, para "AB", branco e "150" não falharem no *binding* do Spring.
  - São resolvidos por `PurgeParameters.resolve` (Data model). Não há erro nem registro para um parâmetro inválido (stories.md, US-3).
  - Os limites de 1 a 99 também limitam o tamanho de uma unidade de trabalho.
- **D-5** Acesso a dados (porta `PurgeStore`, adaptador `JpaPurgeStore`, todos os métodos em `Propagation.MANDATORY`):
  - **Próximo resumo:** `findFirstByAccountIdGreaterThanOrderByAccountIdAsc` (chave primária). O adaptador devolve só o `account_id`. Sem bloqueio na leitura.
  - **Próximo detalhe:** JPQL com `select new PurgeDetailDto(...)`, `where account_id = :conta and (data > :d or (data = :d and hora > :h)) order by data, hora` e `Limit.of(1)`, sem o *keyset* na primeira leitura. Usa o índice único (`account_id`, `authorization_date`, `authorization_time`), e a projeção não é gerenciada pelo contexto de persistência. Assim, um resumo com 100 000 detalhes (DEC-0075) não carrega lista nem acumula entidades.
  - **Exclusão do detalhe:** `delete ... where id = :id`, com `@Modifying`; uma linha, senão falha.
  - **Totais:** `update ... set approved_auth_count = approved_auth_count - :ac, approved_auth_amount = approved_auth_amount - :aa, declined_auth_count = declined_auth_count - :dc, declined_auth_amount = declined_auth_amount - :da where account_id = :conta`. Uma linha, senão falha. É relativo ao valor gravado, de modo que uma autorização registrada pela 001/003 no mesmo resumo não se perde, e só toca as quatro colunas (AC-6). Não confere os totais com os detalhes (BR-5, DEC-0030).
  - **Exclusão do resumo:** `delete ... where account_id = :conta`; uma linha, senão falha.
  - Rejected alternatives:
    - entidade gerenciada com `save`: grava todas as colunas e perderia um saldo alterado pela 001 no intervalo;
    - leitura com `FOR UPDATE`: prenderia o resumo durante o grupo e faria a 001 esperar ainda mais (Riscos);
    - ordenar por `id`: sem índice por (`account_id`, `id`), cada leitura percorreria todos os detalhes da conta.
- **D-6** Unidade de trabalho (BR-9, DEC-0029):
  - Transação programática pelo `PlatformTransactionManager` (`getTransaction`, `commit`, `rollback`), uma por grupo de resumos. O `commit` explícito separa a falha de confirmação (P006) das falhas das operações.
  - Os ajustes e as exclusões de um resumo ficam sempre no mesmo grupo.
  - A nova execução retoma sem identificador de checkpoint (DEC-0197): os resumos já confirmados não têm mais detalhes expirados na mesma data e passam sem mudança. O que foi desfeito é processado de novo (AC-19).
  - A confirmação do fim dos dados não conta para a mensagem de acompanhamento (D-7).
  - Reason: `@Transactional` num método não deixa confirmar a cada N resumos no meio do laço, e o `TransactionTemplate` não distingue a falha do *commit* das falhas do *callback*.
- **D-7** Mensagem de acompanhamento (BR-10, DEC-0199):
  - Cada confirmação de grupo bem-sucedida soma 1. Ao atingir a frequência, grava um P007 (INFO), com os resumos lidos até então e a conta do último resumo lido, e zera a contagem (CLM-0343).
  - É sempre gravada, sem indicador de depuração. A confirmação do fim dos dados não conta: no AC-22, cinco grupos de 1 resumo dão exatamente duas mensagens.
  - Uma falha ao gravar o P007 vai só ao log da aplicação e não muda o processamento ("serve só para acompanhamento").
- **D-8** Falha (BR-8, NFR-5, DEC-0022, DEC-0196):
  - Qualquer `RuntimeException` de uma operação da porta, ou do `commit`, interrompe o laço. O purge:
    1. desfaz a transação corrente (o já confirmado fica);
    2. grava o erro (P001 a P006, CRITICAL) com os dados da tabela de "Data model";
    3. grava a mensagem de término anormal (P008);
    4. devolve 16, sem ler mais nada.
  - O `ErrorLogService` grava em transação própria (`REQUIRES_NEW`), e os dois registros sobrevivem ao *rollback*.
  - Uma falha ao gravar no Registro de erro vai só ao log da aplicação, e o retorno continua 16.
  - A falha da gravação dos totais é tratada como a de exclusão (AC-18), com código próprio (P004) para o diagnóstico.
  - O P008 tem nível INFO para que cada falha deixe "um único erro registrado" (NFR-5). A spec não diz o nível dessa mensagem (Riscos).
- **D-9** Testes pelo serviço, com o banco real (H2 + Flyway) e falhas roteirizadas:
  - `ScriptedPurgeStore` (`@Primary`) delega ao bean `jpaPurgeStore`. Por roteiro, falha:
    - na leitura do n-ésimo resumo ou do n-ésimo detalhe de uma conta;
    - na exclusão de um detalhe (conta + data);
    - na gravação dos totais ou na exclusão do resumo de uma conta;
    - na confirmação depois do n-ésimo resumo lido, registrando na transação corrente uma `TransactionSynchronization` cujo `beforeCommit` lança exceção, de modo que o `commit` falha e o Spring desfaz a transação.
  - Conta as chamadas. A exceção simulada é uma `DataAccessResourceFailureException`.
  - T-01 cria a porta, o DTO e o serviço com a assinatura final e corpo `UnsupportedOperationException`, para o teste compilar sem quebrar a suíte. Até o adaptador existir, o contexto desta classe não sobe; depois, os testes falham no serviço.
  - Reason: o padrão da 009 e "os testes falham antes". Rejected alternative: simular falhas com DDL no H2 compartilhado.

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java`, com `// Feature: 011-purge-de-autorizacoes-expiradas` na primeira linha e o slug no Javadoc da classe.

**Montagem:**
- `@SpringBootTest` com `@ActiveProfiles({"test", "purge"})`. O lançador existe no contexto e roda uma vez na subida, com o banco vazio.
- `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` e de uma configuração própria com `MutableClock` e `ScriptedPurgeStore` (`@Primary`).
- A classe não é `@Transactional`: o purge confirma de verdade, e o teste lê o resultado por `JdbcTemplate`.
- Antes de cada teste:
  - `MutableClock` em 2026-03-20;
  - limpar `error_log`, `pending_authorization_detail` e `pending_authorization_summary`, nessa ordem;
  - zerar os roteiros e os contadores do substituto.
- Semeado por JDBC, só com dados fictícios (cartão 9999000011112222, cliente 123456789):
  - a conta-base 12345678901 (aprovadas 2/250.00, recusadas 1/80.00, limites e saldos fictícios);
  - os três detalhes da spec: "aprovada-antiga" 2026-03-10 00/150.00/150.00, "recusada-antiga" 2026-03-12 05/80.00/0.00, "aprovada-recente" 2026-03-18 00/100.00/100.00;
  - a conta 10987654321 e, quando o critério pede vários resumos, contas fictícias 100000000NN, com um detalhe expirado cada.
- As chamadas são `service.run(prazo, frequência, frequência de mensagem)`, com `null` para "não informado". AC-13 e AC-16 também passam pelo lançador: o bean do contexto que é `ApplicationRunner` e `ExitCodeGenerator`, chamado com `run(new DefaultApplicationArguments())` e conferido com `getExitCode()`.

**O que toda falha verifica:**
- retorno 16;
- exatamente uma linha CRITICAL com o código, a conta e o total esperados, e o `error_code_1` com o nome da classe simulada;
- exatamente uma linha P008;
- nenhuma linha com "9999000011112222";
- as tabelas, coluna a coluna, iguais ao estado esperado.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac1_exclui_detalhes_com_idade_acima_do_prazo_e_mantem_o_recente | Integração (serviço + banco) |
| AC-2 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac2_idade_igual_ao_prazo_mantem_e_hora_nao_conta | Integração (serviço + banco) |
| AC-3 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac3_idade_em_dias_corridos_reais_na_virada_do_ano | Integração (serviço + banco) |
| AC-4 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac4_exclusao_de_aprovada_subtrai_contagem_e_valor_aprovado | Integração (serviço + banco) |
| AC-5 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac5_exclusao_de_recusada_subtrai_contagem_e_valor_da_transacao | Integração (serviço + banco) |
| AC-6 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac6_resumo_com_detalhe_restante_fica_com_totais_ajustados_e_demais_dados | Integração (serviço + banco) |
| AC-7 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac7_resumo_sem_detalhes_restantes_e_excluido | Integração (serviço + banco) |
| AC-8 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac8_resumo_com_recusada_restante_e_mantido_com_aprovadas_zero | Integração (serviço + banco) |
| AC-9 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac9_resumo_sem_nenhum_detalhe_e_excluido_sem_aviso | Integração (serviço + banco) |
| AC-10 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac10_prazo_informado_de_9_dias | Integração (serviço + banco) |
| AC-11 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac11_prazo_ausente_zero_ou_nao_numerico_usa_5_dias | Integração (serviço + banco) |
| AC-12 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac12_prazo_acima_de_99_usa_5_dias | Integração (serviço + banco) |
| AC-13 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac13_fim_dos_resumos_confirma_e_retorna_0 | Integração (serviço, lançador + banco) |
| AC-14 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac14_falha_na_leitura_do_terceiro_resumo_desfaz_e_retorna_16 | Integração (serviço + banco) |
| AC-15 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac15_falha_na_leitura_de_detalhe_desfaz_e_retorna_16 | Integração (serviço + banco) |
| AC-16 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac16_falha_na_exclusao_de_detalhe_desfaz_e_retorna_16 | Integração (serviço, lançador + banco) |
| AC-17 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac17_falha_na_exclusao_do_resumo_desfaz_e_retorna_16 | Integração (serviço + banco) |
| AC-18 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac18_falha_na_gravacao_dos_totais_desfaz_e_retorna_16 | Integração (serviço + banco) |
| AC-19 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac19_nova_execucao_apos_falha_chega_ao_resultado_sem_falha | Integração (serviço + banco) |
| AC-20 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac20_confirmacao_a_cada_2_resumos_mantem_o_confirmado | Integração (serviço + banco) |
| AC-21 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac21_frequencia_de_confirmacao_invalida_usa_5_resumos | Integração (serviço + banco) |
| AC-22 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac22_mensagem_de_acompanhamento_a_cada_n_confirmacoes | Integração (serviço + banco) |
| AC-23 | api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java::test_ac23_falha_na_confirmacao_registra_erro_e_retorna_16 | Integração (serviço + banco) |

O que alguns testes verificam além do nome:
- **AC-1:**
  - Retorno 0. Restam só "aprovada-recente", com todas as colunas iguais às semeadas, e o resumo.
  - `error_log` vazio: nenhuma confirmação de grupo com uma conta só (NFR-5).
- **AC-2:** a conta 10987654321 com "2026-03-15"/"235900000" e "2026-03-14"/"000100000". Só o de 14/03 é excluído, e os totais do resumo mudam só por ele.
- **AC-3:** `MutableClock` em 2026-01-02. O detalhe de 2025-12-30 fica, e o de 2025-12-20 sai.
- **AC-4, AC-5, AC-6:** depois da execução, o resumo da conta-base tem 1/100.00 e 0/0.00. `customer_id`, `credit_limit`, `cash_limit`, `credit_balance` e `cash_balance` ficam iguais aos semeados.
- **AC-7:** os dois detalhes e o resumo de 10987654321 deixam de existir; a conta-base, semeada junto, fica como em AC-6.
- **AC-8:** o resumo fica com 0/0.00 de aprovadas e 1/40.00 de recusadas; o detalhe de 2026-03-19 fica.
- **AC-9:** o resumo sem detalhes sai, e o `error_log` fica vazio.
- **AC-10:** com "9", só "aprovada-antiga" sai, e o resumo fica com 1/100.00 e 1/80.00.
- **AC-11 e AC-12:** uma execução, sobre um semeado novo, para cada valor: `null`, "", "0", "AB" e "150". Cada uma termina no resultado de AC-1.
- **AC-13:**
  - Com a conta-base e 10987654321 (AC-7): retorno 0, o resultado de AC-6 e AC-7 lido por outra conexão (`JdbcTemplate`) e `error_log` vazio.
  - Sem nenhum resumo: retorno 0 e tabelas vazias.
  - O mesmo cenário pelo lançador dá `getExitCode()` 0.
- **AC-14:**
  - Frequência "5"; quatro resumos com detalhes expirados; a leitura do 3º resumo falha.
  - Os dois primeiros voltam ao semeado, e o 4º não é lido: três leituras de resumo no contador.
  - P001 com `event_key` = conta do 2º e `summaries_read=2`; depois um P008.
- **AC-15:**
  - A 2ª leitura de detalhe da conta-base falha. "aprovada-antiga" volta a existir e o resumo fica com 2/250.00 e 1/80.00.
  - P002 com `event_key` "12345678901" e `details_read=1`; depois um P008.
- **AC-16:**
  - A exclusão de "recusada-antiga" falha. Os três detalhes e o resumo ficam como semeados.
  - P003 com "12345678901"; depois um P008.
  - O mesmo cenário pelo lançador dá `getExitCode()` 16.
- **AC-17:** a exclusão do resumo de 10987654321 falha. Os dois detalhes voltam e o resumo fica; P005 com "10987654321" e um P008.
- **AC-18:** a gravação dos totais da conta-base falha. Detalhes e resumo ficam como semeados; P004 com "12345678901" e um P008.
- **AC-19:**
  - Frequência "1"; a conta 10000000001 (processada antes da conta-base) com um detalhe expirado e um recente; a exclusão de "recusada-antiga" falha (retorno 16).
  - A nova execução, sem roteiro e na mesma data, devolve 0.
  - A conta 10000000001 tem os totais subtraídos uma única vez, e a conta-base está como em AC-1 e AC-6.
- **AC-20:**
  - Frequência "2"; cinco resumos com detalhes expirados; a exclusão no 5º falha.
  - Os quatro primeiros ficam sem os expirados e com os totais ajustados; o 5º fica como semeado.
- **AC-21:**
  - Sete resumos; uma execução, sobre um semeado novo, para cada frequência: `null`, "0", " ", "AB" e também "150" (BR-9). A exclusão no 7º falha.
  - Os cinco primeiros ficam processados; o 6º e o 7º ficam como semeados.
- **AC-22:**
  - Frequência "1", mensagem "2", cinco resumos, sem falha: exatamente dois P007 (INFO), com `summaries_read=2` e conta do 2º, e `summaries_read=4` e conta do 4º. Nenhuma linha CRITICAL.
  - Mensagem `null`, "0" e " " com frequência "1": com 11 resumos, exatamente um P007 (`summaries_read=10`); com 9 resumos, nenhum.
- **AC-23:**
  - Frequência "5"; seis resumos; a confirmação depois do 5º resumo lido falha.
  - Os cinco ficam como semeados e o 6º não é lido.
  - P006 com `summaries_read=5` e a conta do 5º; depois um P008.

## Risks
- **Suposições de `stories.md`:** nenhum valor está marcado como suposição a aprovar; não há suposição pendente.
- **Pontos que a spec não decide, seguidos como descrito aqui** (se o negócio quiser outro, volta à spec):
  - O nível da mensagem de término anormal: INFO, para que cada falha deixe "um único erro" (NFR-5; D-8).
  - "Total de detalhes lidos": o da execução inteira, como o contador do legado. O AC-15 não distingue, porque a conta-base é o primeiro resumo.
  - A resolução dos parâmetros nas bordas: espaços nas pontas são aparados; zeros à esquerda valem ("09" → 9, "030" → 30); sinal ou ponto → padrão.
  - A confirmação do fim dos dados não conta para a mensagem de acompanhamento, como o AC-22 exige.
- **Concorrência com a autorização em tempo real (001/003):**
  - O que está em jogo: o `UPDATE` e os `DELETE` de um resumo prendem a linha até a confirmação do grupo. Uma autorização da mesma conta nesse intervalo espera até `authorization.lock-wait-ms` (10 s) e, se passar, falha com I002. Uma autorização registrada entre a última leitura de detalhe e a exclusão do resumo faz a exclusão falhar pela chave estrangeira (P005, retorno 16).
  - A spec deixa isso fora do escopo além da unidade de confirmação.
  - Mitigação: o `UPDATE` relativo não perde a autorização gravada; frequência padrão de 5 resumos; a nova execução retoma (AC-19); rodar fora do pico é decisão da operação.
- **Totais do resumo menores que a soma dos detalhes** (dado inconsistente, que a 001/003 não produz):
  - O que está em jogo: o `UPDATE` violaria `ck_pas_approved_auth_count`/`ck_pas_declined_auth_count`, e a execução falharia em P004 nesse resumo a cada tentativa. BR-5 e DEC-0030 proíbem conferir ou corrigir.
  - Mitigação: o P004 identifica a conta para a correção manual.
- **ID do programa no Registro de erro:** o `ErrorLogService` grava sempre `COPAUA0C`/`CP00`, como já acontece com 007 e 009. As linhas do purge se distinguem pelos códigos P001 a P008. Sugestão (não feita): um ID de programa por chamador, por exemplo `CBPAUP0C`.
- **Volume:** uma consulta por detalhe e um grupo de até 99 resumos com até 100 000 detalhes cada (DEC-0075) numa só transação. A spec não tem meta de desempenho (NFR-4). A leitura usa o índice único e uma projeção não gerenciada, sem lista em memória.
- **`DemoApplication.main` sem teste automático:** o `System.exit` não roda nos testes. O lançador e o `ExitCodeGenerator` são testados (AC-13, AC-16); a ligação no `main` é verificada na revisão de código.
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic). Mitigação: D-1 e o decimal exato da spec; pedir a revisão da constituição.
