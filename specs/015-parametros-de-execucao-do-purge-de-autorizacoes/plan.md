# Plan: Parâmetros de execução do purge de autorizações, com o indicador de depuração

- **Feature:** 015-parametros-de-execucao-do-purge-de-autorizacoes
- **Spec:** specs/015-parametros-de-execucao-do-purge-de-autorizacoes/spec.md

## Technical summary
A funcionalidade estende o purge da 011 no componente `api`, sem tabela, sem migração e sem ponto de entrada novo. O quarto parâmetro, o indicador de depuração, chega como a propriedade de texto `authorization.purge.debug-flag`, ao lado das três da 011, e é resolvido em `PurgeParameters` como um `boolean`, ligado só com o texto exato "Y" (BR-3).

Com o indicador ligado, o `ExpiredAuthorizationPurgeService` escreve no log da aplicação (a saída da execução) uma linha de depuração imediatamente antes de cada leitura de resumo, de cada leitura de detalhe, de cada exclusão de detalhe e de cada exclusão de resumo (BR-4). As de leitura trazem só a etapa, e as de exclusão trazem a etapa e o ID da conta. Nada vai para o Registro de erro (DEC-0221).

O laço, as confirmações, as mensagens de acompanhamento (P007), os erros (P001 a P008) e os códigos de retorno da 011 não mudam (BR-5, BR-6). Os três parâmetros numéricos continuam resolvidos pela regra atual, que já trata "09", "00001" e "00002" pelo número que representam (BR-2, DEC-0224).

## Constitution compliance
- [x] Spec approved and with no open questions: gate `spec` aprovado. Q-1 a Q-4 estão respondidas (DEC-0221 a DEC-0224), e quem pode informar os parâmetros está decidido (DEC-0225, DEC-0226). `stories.md` não marca nenhum valor como suposição a aprovar: todos citam um elemento da spec ou uma decisão.
- [x] Every AC has a test strategy (table below). Os 9 critérios são testados no `api`.
- [x] No new dependency, or justified in Decisions: nenhuma. A captura do log nos testes usa o `OutputCaptureExtension` do `spring-boot-test`, já usado por `PaymentTotalsAcceptanceTest` (012).
- [ ] Monetary values in cents: não se aplica. A funcionalidade não cria nem muda cálculo monetário: os ajustes dos totais são os da 011, em `BigDecimal` (decimal exato, DEC-0048).
- [ ] Inputs validated by Pydantic; correct HTTP status codes: não se aplica (componente Java, sem HTTP). As entradas são os quatro parâmetros da execução, validados por `PurgeParameters`. Fora do permitido vale o padrão, sem erro (BR-2, BR-3, NFR-3). O resultado continua sendo o código de retorno do processo, 0 ou 16.
- Stack da constituição (Python, FastAPI, pytest; nomes em português): não atendido. Segue-se `context.md`: `api` Java Spring Boot (`mvn -q test`), com nomes em inglês, como de 001 a 012 (D-1).
- Segurança: as linhas de depuração trazem só a etapa e, nas de exclusão, o ID da conta (NFR-3, DEC-0222). O purge nunca lê o número do cartão (`PurgeDetailDto` não tem a coluna). Testes só com dados fictícios.
- Simplicidade:
  - Fica fora tudo o que a spec lista em "Out of scope": nenhuma mudança nos limites e padrões da 011, nenhuma leitura de SYSIN/PRMINFO, nenhuma mensagem de depuração no ajuste dos totais, na confirmação, no início ou no fim, nenhuma mudança no nível de log da aplicação, nada no Registro de erro.
  - Reaproveitam-se o laço do purge, a porta `PurgeStore`, o `ScriptedPurgeStore`, o `MutableClock` e a `PurgeSupportConfiguration` da 011.

## Affected components
Só o componente **api** é afetado. O `web` não muda. Cada arquivo tem o caminho completo a partir da raiz do repositório.

**Mudança de arquitetura:** nenhuma. Nenhuma camada, sistema externo, tabela ou ponto de entrada novo: o lançador do perfil `purge` da 011 continua sendo a única entrada.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java` | Novo: testes de aceitação de AC-1 a AC-9 desta funcionalidade |
| api | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Em `Purge`, o campo novo `debugFlag` (texto, padrão vazio = não informado) (D-2) |
| api | `api/src/main/resources/application.properties` | Na seção da 011, a linha `authorization.purge.debug-flag=`, vazia, com o comentário de que só "Y" liga (D-2) |
| api | `api/src/main/java/com/example/demo/service/PurgeParameters.java` | O componente novo `boolean debugEnabled` e `resolve` com o quarto argumento (D-2). A regra dos três parâmetros numéricos não muda (D-8) |
| api | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java` | `run` com quatro argumentos; o `run` de três argumentos continua e delega com o indicador não informado (D-6). Na `Execution`, as quatro linhas de depuração antes das chamadas à porta (D-3, D-4, D-5) |
| api | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeLauncher.java` | Passa também `purge.getDebugFlag()` ao serviço (D-2) |

Reaproveitado sem mudança:
- `api/src/main/java/com/example/demo/service/PurgeStore.java` e `api/src/main/java/com/example/demo/repository/JpaPurgeStore.java`
- `api/src/main/java/com/example/demo/service/ErrorLogService.java` e `api/src/main/java/com/example/demo/enums/ErrorLocation.java` (nenhum código novo)
- `api/src/main/resources/application-purge.properties` e `api/src/main/java/com/example/demo/DemoApplication.java`
- `api/src/test/java/com/example/demo/authorization/support/ScriptedPurgeStore.java`
- `api/src/test/java/com/example/demo/authorization/support/MutableClock.java`
- `api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java`: só a configuração aninhada `PurgeSupportConfiguration`, importada pelo teste novo; o arquivo não muda
- `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java`: só a configuração `FakePortsConfiguration`

**Impacto em funcionalidades entregues.**
- **Supersedes:** a spec não tem a seção. Nenhum critério ou regra da 011 é contrariado: a 011 só deixou a depuração fora do escopo (DEC-0193), e esta spec a acrescenta sem mudar BR-4, BR-9 e BR-10 da 011 (BR-2, DEC-0224). Não há pré-requisito P-n.
- **Testes da 011:** chamam `run(String, String, String)` e o lançador. O `run` de três argumentos continua, com o mesmo comportamento (D-6), e o lançador passa o indicador vazio quando a propriedade não é informada (NFR-5). Nenhum teste da 011 precisa mudar. As tarefas que mexem nos arquivos da 011 rodam a suíte inteira.

## Contracts
Sem `contracts.yaml`: a funcionalidade não expõe nem consome API, não publica nem consome evento e não cria nem altera tabela (NFR-1, NFR-2). As tabelas usadas pelo purge e o seu uso são os do `contracts.yaml` da 011, sem mudança. Os contratos desta funcionalidade são a propriedade nova, as assinaturas e o formato das linhas de depuração.

**Disparo da execução** (como na 011; agendamento fora do escopo):

```
java -jar demo.jar --spring.profiles.active=purge \
  [--authorization.purge.expiry-days=09] \
  [--authorization.purge.commit-frequency=00001] \
  [--authorization.purge.progress-message-frequency=00001] \
  [--authorization.purge.debug-flag=Y]
```

| Propriedade | Tipo | Padrão no arquivo | Valor usado |
| --- | --- | --- | --- |
| `authorization.purge.expiry-days` | texto | vazio | sem mudança (011): 1 a 99; senão 5 |
| `authorization.purge.commit-frequency` | texto | vazio | sem mudança (011): 1 a 99 resumos; senão 5 |
| `authorization.purge.progress-message-frequency` | texto | vazio | sem mudança (011): 1 a 99 confirmações; senão 10 |
| `authorization.purge.debug-flag` (nova) | texto | vazio | ligado só se o texto é exatamente `Y`; ausente, vazio ou qualquer outro texto: desligado, sem erro nem aviso (BR-3) |

**Assinaturas** (pacote `com.example.demo`):
- `service.PurgeParameters`: `record PurgeParameters(int expiryDays, int commitFrequency, int progressMessageFrequency, boolean debugEnabled)`, com `static PurgeParameters resolve(String expiryDays, String commitFrequency, String progressMessageFrequency, String debugFlag)`. Nunca lança exceção.
- `service.ExpiredAuthorizationPurgeService`:
  - `public int run(String expiryDays, String commitFrequency, String progressMessageFrequency, String debugFlag)` devolve 0 ou 16 (novo);
  - `public int run(String expiryDays, String commitFrequency, String progressMessageFrequency)` continua e equivale a `run(..., null)` (D-6).
- `config.AuthorizationProperties.Purge`: `String debugFlag = ""`, com getter e setter do Lombok `@Data`.

**Linhas de depuração** (D-3, D-4): mensagem de log, nível INFO, logger de `ExpiredAuthorizationPurgeService`; só com o indicador ligado. A mensagem é exatamente:

| Etapa (BR-4) | Mensagem | Quando |
| --- | --- | --- |
| leitura de resumo | `purge_debug step=summary_read` | antes de cada `PurgeStore.readNextSummary`, inclusive a que encontra o fim dos resumos |
| leitura de detalhe | `purge_debug step=detail_read` | antes de cada `PurgeStore.readNextDetail`, inclusive a que encontra o fim dos detalhes do resumo |
| exclusão de detalhe | `purge_debug step=detail_delete account_id=<ID da conta>` | antes de cada `PurgeStore.deleteDetail` |
| exclusão de resumo | `purge_debug step=summary_delete account_id=<ID da conta>` | antes de cada `PurgeStore.deleteSummary` |

## Data model
- **Sem migração, sem tabela nova, sem coluna nova** (NFR-1). Os parâmetros não são guardados.
- **ENT-1 (Parâmetros da execução do purge)** = `PurgeParameters`, só em memória, durante a execução.
- **`PurgeParameters.resolve`:**
  - prazo e frequências: a regra da 011, sem mudança (D-8);
  - indicador: `debugEnabled = "Y".equals(debugFlag)`. Sem aparar espaços, sem ignorar maiúsculas; `null` → desligado.
- **Registro de erro (`error_log`):** nenhum código novo e nenhuma linha nova por causa do indicador ou da depuração.

## Decisions
- **D-1** Stack e convenções de `context.md`: `api` em Java 21 e Spring Boot, com JUnit 5, AssertJ e `JdbcTemplate` nos testes, e nomes em inglês nas camadas existentes. Reason: é o código de 001 a 012. Rejected alternative: Python/FastAPI da constituição, que não existe no repositório.
- **D-2** O indicador é uma quarta propriedade de texto, `authorization.purge.debug-flag`, lida pelo lançador como as outras três e resolvida em `PurgeParameters`:
  - padrão vazio, isto é, não informado e desligado;
  - ligado só com o texto exato `Y` (BR-3); qualquer outro valor, inclusive " Y", "y", "N", "S", "YES" e "X", desliga, sem registro nem log.
  - Reason: BR-1 e BR-3; o mesmo caminho dos parâmetros da 011 (D-4 da 011).
  - Rejected alternatives:
    - propriedade `boolean`: o *binding* do Spring aceitaria "true", "yes" ou "on" e falharia na subida com "X", contra BR-3;
    - aparar espaços ou ignorar maiúsculas: BR-3 liga só com "Y" e desliga "y".
- **D-3** As linhas de depuração vão para o log da aplicação pelo `log` (SLF4J) do serviço, no nível INFO, condicionadas só ao indicador:
  - Reason: BR-3 e BR-6 fazem do indicador a única chave. No nível DEBUG elas dependeriam também de `logging.level` (o perfil `test` usa INFO e as esconderia), e mudar o nível de log está fora do escopo.
  - Rejected alternatives:
    - `log.debug`: o resultado dependeria da configuração de log;
    - gravar no Registro de erro (`ErrorLogService`): proibido por DEC-0221 e NFR-1;
    - `System.out` direto: foge do formato e da configuração de log do projeto.
- **D-4** Formato fixo das mensagens (tabela de "Contracts"): `purge_debug step=<etapa>`, mais ` account_id=<id>` nas de exclusão. Segue o padrão `evento chave=valor` já usado no purge (`purge_rollback_failed account_id=...`). O ID da conta vai inteiro, sem máscara, porque AC-1 e AC-3 exigem o ID (DEC-0222). Nenhum outro dado: nem totais, nem valores, nem data, nem número do cartão (NFR-3).
- **D-5** Pontos de emissão, dentro da `Execution` (BR-4, BR-5, UC-1):
  - imediatamente antes de cada chamada à porta `readNextSummary`, `readNextDetail`, `deleteDetail` e `deleteSummary`, depois da atribuição de `step` da 011;
  - nenhuma linha antes de `subtractTotals` nem do `commit`, nem no início ou no fim da execução (Out of scope);
  - numa falha, o caminho do `catch` (desfazer, P001 a P006, P008, retorno 16) não emite linha nenhuma. A linha já emitida antes da operação que falhou fica no log: o *rollback* desfaz o banco, não o log (AC-6, BR-5).
  - Reason: a ordem exigida por AC-2, AC-3 e AC-6, sem mudar o laço.
- **D-6** O `run` de quatro argumentos é o novo, usado pelo lançador. O `run` de três argumentos continua e delega com o indicador `null`:
  - Reason: é a NFR-5 ("não informado" = a 011) e deixa os testes da 011 sem nenhuma mudança.
  - Rejected alternative: trocar a assinatura e reescrever cerca de 40 chamadas nos testes da 011, sem mudança de comportamento.
- **D-7** Testes no arquivo próprio da funcionalidade, montados como os da 011 (D-9 da 011):
  - `@SpringBootTest` com `@ActiveProfiles({"test", "purge"})` e `@Import` de `AuthorizationAcceptanceTest.FakePortsConfiguration` e `ExpiredAuthorizationPurgeAcceptanceTest.PurgeSupportConfiguration` (mesmo pacote; nenhuma mudança no arquivo da 011);
  - `@ExtendWith(OutputCaptureExtension.class)` para ler as linhas de depuração, como a 012;
  - as falhas pelo `ScriptedPurgeStore`, sem mudança.
  - A variante de AC-7 pelo lançador muda os campos de `AuthorizationProperties.getPurge()` e devolve todos a vazio num `@AfterEach`, porque o contexto pode ser compartilhado com o teste da 011.
  - Reason: reaproveitar a montagem e os substitutos já aprovados.
- **D-8** A resolução do prazo e das frequências não muda (BR-2, "Out of scope", DEC-0224). A regra atual já atende os critérios: só dígitos, valor de 1 a 99 pelo número que representam ("09" → 9, "00001" → 1, "00002" → 2), e acima de 99 ("00150") → padrão. Cada parâmetro já é resolvido por si (BR-1).

## Operational basics
| Basic | This plan |
| --- | --- |
| Inputs that grow (a page, a list, a text, a batch) | Os quatro parâmetros têm limite: os numéricos pelo valor, de 1 a 99, com a leitura interrompida no primeiro valor acima de 99 (011, D-8); o indicador só é comparado com "Y", nunca guardado nem escrito no log, de modo que um texto maior só desliga (D-2). As linhas de depuração crescem com os dados lidos (uma por leitura e por exclusão), só com o indicador ligado; a spec não pede limite (NFR-4) (Riscos). Tarefa T-02. |
| New settings | `authorization.purge.debug-flag`, padrão vazio (desligado): o sistema e os testes rodam sem ela. Tarefas T-01 (campo) e T-03 (arquivo de propriedades). |
| Health, readiness and liveness checks | Not applicable: o purge roda em processo próprio, com o perfil `purge` e sem web (011, D-2); nada aqui toca o processo da API nem o `/actuator/health`. |
| Ordering a person reads | Not applicable: a funcionalidade não cria lista ordenada para leitura de pessoas. |
| Errors and malformed input | Um parâmetro inválido vale o padrão, sem erro nem aviso (BR-2, BR-3); não há HTTP. As falhas técnicas continuam as da 011 (P001 a P006, P008, retorno 16), sem mudança. Tarefa T-02. |
| Personal data in logs | As linhas de depuração trazem só a etapa e, nas de exclusão, o ID da conta, que a spec exige (DEC-0222, NFR-3). Nunca o número do cartão (o purge não o lê), valores, ID do cliente ou o texto do indicador. Os testes conferem cada linha contra o formato exato. Tarefas T-01 e T-02. |
| Shared state and concurrency | O indicador fica no `PurgeParameters` imutável de cada execução, e as linhas são emitidas pela própria thread da execução; nenhum estado novo compartilhado. Várias execuções ao mesmo tempo estão fora do escopo, como na 011. |

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java`, com `// Feature: 015-parametros-de-execucao-do-purge-de-autorizacoes` na primeira linha e o slug no Javadoc da classe. Não se acrescenta nada ao arquivo de teste da 011.

**Montagem** (D-7):
- `@SpringBootTest`, `@ActiveProfiles({"test", "purge"})`, `@Import({AuthorizationAcceptanceTest.FakePortsConfiguration.class, ExpiredAuthorizationPurgeAcceptanceTest.PurgeSupportConfiguration.class})` e `@ExtendWith(OutputCaptureExtension.class)`.
- A classe não é transacional: o purge confirma de verdade, e o resultado é lido por `JdbcTemplate`.
- Antes de cada teste: `MutableClock` em 2026-03-20; limpar `error_log`, `pending_authorization_detail` e `pending_authorization_summary`, nessa ordem; `ScriptedPurgeStore.reset()`. Depois de cada teste: os quatro campos de `AuthorizationProperties.getPurge()` voltam a vazio.
- Dados semeados por JDBC, só fictícios (cartão 9999000011112222, cliente 123456789), os mesmos da 011:
  - a conta-base 12345678901 (2/250.00 e 1/80.00) com "aprovada-antiga" (2026-03-10, 00, 150.00/150.00), "recusada-antiga" (2026-03-12, 05, 80.00/0.00) e "aprovada-recente" (2026-03-18, 00, 100.00/100.00);
  - a conta 10987654321 (1/60.00 e 1/40.00) com um aprovado de 2026-03-01 e um recusado de 2026-03-02;
  - as contas numeradas 100000000NN, cada uma com um detalhe aprovado expirado (2026-03-10) e um recente (2026-03-18).
- As chamadas são `service.run(prazo, frequência, frequência da mensagem, indicador)`, com `null` = não informado.
- **Leitura das linhas de depuração:** guarda-se `output.getAll().length()` antes da execução. Do trecho escrito depois, tomam-se as linhas que contêm `purge_debug `, e de cada uma o texto a partir de `purge_debug`, em ordem. Toda linha tomada tem de casar exatamente com `purge_debug step=(summary_read|detail_read)` ou `purge_debug step=(detail_delete|summary_delete) account_id=\d+` (NFR-3).
- Abreviações abaixo: `SR` = `step=summary_read`, `DR` = `step=detail_read`, `DD(id)` = `step=detail_delete account_id=id`, `SD(id)` = `step=summary_delete account_id=id`.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac1_indicador_y_emite_depuracao_de_exclusao_de_detalhe_com_a_conta | Integração (serviço + banco + log) |
| AC-2 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac2_depuracao_de_leitura_so_com_a_etapa_antes_de_cada_leitura | Integração (serviço + banco + log) |
| AC-3 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac3_depuracao_de_exclusao_de_resumo_depois_das_de_detalhe | Integração (serviço + banco + log) |
| AC-4 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac4_indicador_diferente_de_y_nao_emite_depuracao | Integração (serviço + banco + log) |
| AC-5 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac5_depuracao_nao_muda_resultado_nem_mensagens_de_acompanhamento | Integração (serviço + banco + log) |
| AC-6 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac6_falha_na_exclusao_mantem_a_depuracao_emitida_e_retorna_16 | Integração (serviço + banco + log) |
| AC-7 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac7_quatro_parametros_na_mesma_execucao | Integração (serviço, lançador + banco + log) |
| AC-8 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac8_parametro_invalido_nao_muda_os_outros | Integração (serviço + banco + log) |
| AC-9 | api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java::test_ac9_frequencias_de_5_posicoes_valem_pelo_numero | Integração (serviço + banco) |

O que cada teste verifica:
- **AC-1:** conta-base, `run(null, null, null, "Y")`.
  - Retorno 0; exatamente duas linhas `DD(12345678901)`, a primeira depois da 1ª `DR` e a segunda depois da 2ª `DR`; nenhuma `SD`.
  - Resta só "aprovada-recente", sem alteração; resumo com 1/100.00 e 0/0.00, com `customer_id`, limites e saldos iguais aos semeados (AC-1 e AC-6 da 011); `error_log` vazio.
- **AC-2:**
  - Conta-base como único resumo, `run(null, null, null, "Y")`: a sequência inteira é exatamente `SR, DR, DD(12345678901), DR, DD(12345678901), DR, DR, SR`: 2 `SR` e 4 `DR`. Nenhuma linha `SR` ou `DR` contém "12345678901".
  - "Antes da leitura": a mesma conta com `store.failSummaryReadAtCall(1)` dá a sequência `SR` e retorno 16. Com `store.failDetailReadAtCall(12345678901, 1)`, dá `SR, DR` e retorno 16. A linha sai mesmo quando a leitura falha.
- **AC-3:** só a conta 10987654321, `run(null, null, null, "Y")`.
  - Sequência exatamente `SR, DR, DD(10987654321), DR, DD(10987654321), DR, SD(10987654321), SR`.
  - Os dois detalhes e o resumo deixam de existir; retorno 0.
- **AC-4:** para cada indicador `null`, "", " ", "N", "y", "S" e "YES", sobre a conta-base semeada de novo, `run(null, null, null, indicador)`.
  - Retorno 0 e nenhuma linha `purge_debug`.
  - `error_log` vazio e nenhuma linha WARN ou ERROR dos loggers `ExpiredAuthorizationPurgeService` ou `ErrorLogService` no trecho do log.
  - O resultado de AC-1 e AC-6 da 011.
- **AC-5:** cinco contas numeradas, `run("5", "1", "2", "Y")`; depois limpar, semear de novo e `run("5", "1", "2", "N")`.
  - As duas devolvem 0.
  - O estado final é igual nas duas execuções, comparado sem a coluna gerada `id`: os detalhes por (`account_id`, `authorization_date`, `authorization_time`) e os resumos coluna a coluna.
  - Nas duas, exatamente dois P007, com `event_key`/`error_code_2` iguais a (conta da 2ª, `summaries_read=2`) e (conta da 4ª, `summaries_read=4`), e nenhuma outra linha no `error_log`.
  - Só o trecho do log da execução "Y" tem linhas `purge_debug`; o da "N" não tem nenhuma.
- **AC-6:** conta-base, `store.failDetailDelete(12345678901, 2026-03-12)`, `run(null, null, null, "Y")`.
  - Retorno 16.
  - Sequência exatamente `SR, DR, DD(12345678901), DR, DD(12345678901)`: a última linha é a da exclusão que falhou, e nenhuma vem depois.
  - O `error_log` tem P003 (CRITICAL, `event_key` "12345678901") e depois P008, como em AC-16 da 011; nenhuma linha de depuração no `error_log`.
  - Detalhes e resumo iguais ao estado semeado, coluna a coluna.
- **AC-7:** conta-base como único resumo, `run("09", "00001", "00001", "Y")`.
  - Retorno 0; resta "recusada-antiga" e "aprovada-recente"; resumo com 1/100.00 e 1/80.00.
  - O `error_log` tem exatamente um P007, com `event_key` "12345678901" e `summaries_read=1`.
  - Exatamente uma linha `DD(12345678901)`.
  - O mesmo cenário pelo lançador: `AuthorizationProperties.getPurge()` com "09", "00001", "00001" e "Y"; `run(new DefaultApplicationArguments())` no bean que é `ApplicationRunner` e `ExitCodeGenerator`; `getExitCode()` 0 e as mesmas verificações.
- **AC-8:**
  - Conta-base, `run("AB", "", "", "Y")`: o resultado de AC-1 da 011 (prazo 5), com as linhas de depuração da sequência de AC-2.
  - Conta-base semeada de novo, `run("9", null, null, "X")`: só "aprovada-antiga" sai, o resumo fica com 1/100.00 e 1/80.00, e não há nenhuma linha `purge_debug`.
- **AC-9:** cinco contas numeradas, `store.failDetailDelete(conta da 5ª, 2026-03-10)`, `run(null, "00002", "00001", null)`.
  - Retorno 16; as quatro primeiras processadas (só o detalhe recente, 1/100.00 e 0/0.00); a 5ª igual ao semeado.
  - O `error_log`, em ordem: P007 (conta da 2ª, `summaries_read=2`), P007 (conta da 4ª, `summaries_read=4`), P003 (conta da 5ª) e P008.

## Risks
- **Suposições de `stories.md`:** nenhum valor está marcado como suposição a aprovar; não há suposição pendente.
- **Pontos que a spec não decide, seguidos como descrito aqui** (se o negócio quiser outro, volta à spec):
  - O indicador com espaços (" Y", "Y "): desligado, porque BR-3 liga só com "Y" e trata texto de mais de uma posição como desligado (D-2).
  - Parâmetros numéricos com zeros à esquerda além do tamanho de BR-1 (ex.: prazo "009" ou frequência "000002"): valem pelo número, como na 011, porque BR-2 e "Out of scope" mantêm a regra da 011 sem mudança. A NFR-3 fala em "limitados ao tamanho de BR-1 a BR-3", e aqui o limite é aplicado pelo valor (1 a 99), não pela quantidade de posições (D-8).
  - O texto e o nível das linhas de depuração: `purge_debug step=...` no nível INFO (D-3, D-4). A spec só diz o conteúdo.
- **Configuração de log acima de INFO:** se uma implantação subir `logging.level.com.example.demo` (ou o `root`) para WARN, as linhas somem mesmo com "Y". Hoje `application.properties` usa DEBUG e o perfil `test` usa INFO. Mitigação: o comentário da propriedade em `application.properties` registra a dependência; mudar o nível de log está fora do escopo.
- **Volume do log com o indicador ligado:** uma linha por leitura e por exclusão; uma conta pode ter até 100 000 detalhes (DEC-0075). A spec não tem meta de volume (NFR-4). Mitigação: o indicador vale só para a execução que o recebe e é desligado por padrão.
- **Teste dependente do formato do console:** a leitura das linhas usa a saída capturada do console (`OutputCaptureExtension`), como a 012, e procura o texto `purge_debug` dentro da linha, sem depender do prefixo de data, thread ou logger.
- **Contexto de teste compartilhado com a 011:** a variante de AC-7 muda um bean singleton (`AuthorizationProperties`). Mitigação: `@AfterEach` devolve os quatro campos a vazio.
- **Constituição desatualizada para este projeto** (stack, centavos, Pydantic), como na 011. Mitigação: D-1; pedir a revisão da constituição.
