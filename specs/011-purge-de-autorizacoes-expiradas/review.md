# The change's review: 011-purge-de-autorizacoes-expiradas

By pr-reviewer 1.0.0, 2026-12-05T21:37:59+00:00. It informs: it never blocks the delivery.

## Description

Adiciona o purge em lote das autorizações pendentes expiradas (feature 011, equivalente ao CBPAUP0C do legado). Para rodar, a aplicação sobe com o perfil Spring `purge`, sem servidor web. O `ExpiredAuthorizationPurgeService` percorre os Resumos de autorizações pendentes em ordem de `account_id` e, em cada resumo, os Detalhes do mais antigo ao mais novo. Exclui cada detalhe cuja idade em dias corridos passa do prazo de expiração. Os detalhes aprovados (código 00) reduzem a contagem e o valor aprovado; os demais reduzem a contagem e o valor recusado, este pelo valor da transação. Os totais são ajustados com um único `UPDATE` relativo, e o resumo que fica sem detalhes é excluído. O trabalho é confirmado a cada N resumos e no fim dos dados. Qualquer falha de leitura, exclusão, ajuste ou confirmação desfaz o grupo em aberto, grava um P001 a P006 e o P008 (término anormal) no `error_log` e termina o processo com código 16; o fim normal devolve 0. O prazo e as duas frequências chegam como texto e são validados por `PurgeParameters`: fora de 1 a 99, valem os padrões 5, 5 e 10. Não há migração nem dependência nova para a 011.

Atenção: a branch-base ainda não tem as features 001 a 009, por isso o diff também traz todo o código delas (controladores, mensageria JMS, fraude, telas, migrações V1 a V3, segurança JWT e testes). Este revisor se concentrou no que é da 011 e nos pontos compartilhados que ela altera (`DemoApplication`, repositórios, `ErrorLevel`/`ErrorLocation`/`ErrorLogService`, `AuthorizationProperties`, `SecurityConfig` condicionado a aplicação web).

## Vulnerabilities (1)

- **medium** · O purge bloqueia resumos de contas ativas durante o grupo inteiro e corre contra a autorização em tempo real (`api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java:159`)
  O purge lê os detalhes sem bloquear o resumo e só toca a linha do resumo (`subtractTotals` ou `deleteSummary`) no fim de cada conta. O bloqueio dessa linha fica preso até o commit do grupo, que pode juntar até 99 resumos, cada um com até 100 000 detalhes lidos um a um. A autorização em tempo real da 001 lê o resumo com `SELECT ... FOR UPDATE` e espera no máximo `authorization.lock-wait-ms` (10 s). Para clientes dessas contas, uma execução do purge em horário de movimento faz autorizações legítimas caírem na falha técnica I002 e serem recusadas ou ficarem sem resposta. Há ainda o caminho inverso: se uma autorização grava um detalhe novo depois de o purge ter lido o último detalhe da conta (`deleted == read`), o `deleteSummary` fere a FK `fk_pad_summary`. O resultado é um P005 com retorno 16, que desfaz o grupo inteiro e pode se repetir em contas movimentadas.
  *Fix:* No início de `purgeSummary`, obtenha o resumo com bloqueio (`findByAccountIdForUpdate`, ou um `SELECT ... FOR UPDATE` com `lock_timeout` curto) antes de ler os detalhes. Assim, a decisão `deleted == read` e a exclusão ficam serializadas com a 001 e a FK não é mais violada. Para limitar quanto tempo o bloqueio fica preso, documente no runbook que o purge roda fora do pico e com `authorization.purge.commit-frequency` baixo (por exemplo 1). Se a operação aceitar, leve a uma decisão de spec a mudança para um commit por resumo.

## Recommendations (5)

- A primeira `transactionManager.getTransaction(...)` fica fora do `try`. Se o banco estiver indisponível ao abrir a primeira transação (sem conexão no pool, por exemplo), a exceção sobe pelo Spring Boot e o processo termina com código 1, sem P001 nem P008, em vez do 16 da BR-8. Mova a abertura para dentro do `try`, com `step = P001`, e cubra com um teste a falha ao obter a conexão (`api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java:90`).
- A abertura da transação do grupo seguinte (linha 110) roda com `step` ainda em `P006`, que foi definido em `commit()`. Uma falha ao abrir a transação vira 'PURGE COMMIT FAILED', embora o commit tenha dado certo. Defina `step` antes de `getTransaction` (por exemplo P001, a próxima operação) para o registro não enganar quem investiga (`api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java:110`).
- O perfil `purge` só desliga o servidor web. Se o ambiente de execução do lote herdar `authorization.receiver-enabled=true` do serviço online, o processo do purge também sobe `JmsRequestQueueConnector`, `JmsFraudEventListener` e o `AuthorizationCycleLauncher`. Ele passa então a consumir solicitações reais e é encerrado no meio por `System.exit`. Fixe `authorization.receiver-enabled=false` em `application-purge.properties` (`api/src/main/resources/application-purge.properties:1`).
- `findFirstByAccountIdGreaterThanOrderByAccountIdAsc` carrega a entidade inteira só para obter o `account_id`. A entidade fica gerenciada no contexto de persistência até o commit do grupo e fica desatualizada depois do `UPDATE`/`DELETE` em massa (`subtractTotals`/`deleteSummary`). Projete só a chave (`select s.accountId ... order by s.accountId` com `Limit.of(1)`), como já foi feito com `PurgeDetailDto`, para não deixar entidades obsoletas na sessão (`api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java:41`).
- Nenhum teste exercita o purge em paralelo com a autorização em tempo real da 001 na mesma conta. Exemplos: um detalhe novo gravado entre a última leitura de detalhe e o `deleteSummary`, ou uma autorização esperando o bloqueio do resumo enquanto o grupo do purge está aberto. Um teste com duas threads tornaria visível o comportamento descrito na vulnerabilidade abaixo (`api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java`).

## Files (405)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| modified | `api/pom.xml` | Inclui `spring-jms`, `jakarta.jms-api` e `spring-boot-starter-oauth2-resource-server` (features 001/002/005); nada novo para a 011. | +14 −0 |
| modified | `api/src/main/java/com/example/demo/DemoApplication.java` | Com o perfil `purge` ativo, termina o processo com `System.exit(SpringApplication.exit(context))` e o código do lançador. | +7 −1 |
| added | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Substituto em memória da Account & Card Master Data, com dados fictícios (001/007). | +175 −0 |
| added | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Propriedades `authorization.*`, agora com o grupo aninhado `purge` (`expiryDays`, `commitFrequency`, `progressMessageFrequency`, como texto). | +86 −0 |
| added | `api/src/main/java/com/example/demo/config/ClockConfig.java` | Bean `Clock` do sistema, que o purge usa para obter a data corrente. | +19 −0 |
| modified | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | Cadeia de segurança JWT com escopos por rota (005/007/009), agora com `@ConditionalOnWebApplication` para não subir no perfil `purge` (FIX-2-1). | +96 −2 |
| added | `api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java` | Endpoint da consulta de conta e resumo (007). | +43 −0 |
| added | `api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java` | Endpoint do detalhe da autorização e da marcação de fraude pela tela (009). | +51 −0 |
| added | `api/src/main/java/com/example/demo/controller/FraudMarkingController.java` | Endpoint de marcação e remoção de fraude (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/dto/AccountDto.java` | DTO da conta (001). | +24 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationCycleResultDto.java` | Resultado de um ciclo de processamento (002). | +20 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailInteractionDto.java` | Pedido da interação do detalhe (009). | +36 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailScreenDto.java` | Resposta da tela de detalhe (009). | +114 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationRequestDto.java` | Solicitação de autorização separada em campos (001). | +100 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationResponseDto.java` | Resposta de autorização (001). | +42 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java` | Pedido da consulta de resumo (007). | +33 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java` | Resposta da tela de resumo (007). | +142 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardDto.java` | DTO do cartão (003). | +18 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardXrefDto.java` | Referência cruzada cartão-conta (001). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/CustomerDto.java` | DTO do cliente (001/007). | +38 −0 |
| added | `api/src/main/java/com/example/demo/dto/CycleTriggerDto.java` | Gatilho de ciclo (002). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/FraudMarkingResponseDto.java` | Resposta da marcação de fraude (005). | +52 −0 |
| added | `api/src/main/java/com/example/demo/dto/InboundAuthorizationMessageDto.java` | Mensagem de autorização lida da fila (001). | +22 −0 |
| added | `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java` | Evento de fraude normalizado (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeDetailDto.java` | Projeção do detalhe usada pelo purge (id, data, hora, código de resposta e valores), sem o número do cartão. | +37 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java` | Entidade do Registro de fraude (004). | +133 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraudId.java` | Chave composta do Registro de fraude (004). | +28 −0 |
| added | `api/src/main/java/com/example/demo/entity/ErrorLog.java` | Entidade do Registro de erro. | +75 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java` | Entidade do Detalhe de autorização pendente (001). | +135 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java` | Entidade do Resumo de autorizações pendentes (001). | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/CycleEndReason.java` | Motivos de término do ciclo (002). | +24 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenAction.java` | Ações da tela de detalhe (009). | +57 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenOutcome.java` | Resultados da tela de detalhe (009). | +65 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLevel.java` | Níveis do Registro de erro, agora com `INFO`, usado em P007 e P008. | +21 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Catálogo de ocorrências, agora com P001 a P008 do purge. | +92 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java` | Subsistemas do Registro de erro. | +23 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingOutcome.java` | Resultados da marcação de fraude (005). | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingRejectionRule.java` | Regras de rejeição da marcação de fraude (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudRejectionRule.java` | Regras de rejeição do evento de fraude (004). | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/MatchStatus.java` | Status de correspondência do detalhe (001). | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Códigos de motivo da decisão (001/003). | +40 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonDescription.java` | Descrições dos motivos (009). | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/ResponseCode.java` | Códigos de resposta 00/05, reaproveitados pelo purge. | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/StoreAccessObtainResult.java` | Resultado da obtenção de acesso ao armazenamento (002). | +12 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenAction.java` | Ações da tela de resumo (007). | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java` | Resultados da tela de resumo (007). | +90 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java` | Envio JMS da resposta de autorização (001/002). | +54 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java` | Arquivo vazio adicionado (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsFraudEventListener.java` | Consumidor JMS de eventos de fraude (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java` | Conector JMS da fila de requisição (002). | +248 −0 |
| added | `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java` | Repositório do Registro de fraude (004). | +34 −0 |
| added | `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java` | Repositório do Registro de erro. | +12 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java` | Adaptador JPA do Registro de fraude (004). | +115 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java` | Adaptador de acesso ao armazenamento (002). | +142 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java` | Leitor JPA de detalhes (009). | +37 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationSummaryReader.java` | Leitor JPA de resumo (007). | +33 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPurgeStore.java` | Adaptador JPA da porta `PurgeStore`, em `Propagation.MANDATORY`; exige que exclusões e `UPDATE` afetem exatamente uma linha. | +72 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaScreenFraudMarkingWriter.java` | Gravação da marcação de fraude pela tela (009). | +88 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Ganha `findFirstForPurge`/`findNextForPurge` (keyset por data e hora, projetados) e `deleteDetailById`. | +87 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java` | Ganha a leitura do próximo resumo por `account_id`, o `subtractTotals` relativo e o `deleteSummary`. | +138 −0 |
| added | `api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java` | Serviço da consulta de conta e resumo (007). | +337 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthTimestampParser.java` | Conversão do timestamp da autorização (004). | +151 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleLauncher.java` | Lançador dos ciclos de requisição (002). | +252 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleService.java` | Ciclo de processamento de requisições (002). | +250 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java` | Normalização dos dados da autorização (001/003). | +335 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Decisão de aprovar ou recusar (003). | +126 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDetailService.java` | Serviço da tela de detalhe (009). | +388 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | Registro de autorização com indicadores de fraude (004). | +153 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java` | Porta do Registro de fraude (004). | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Processamento de uma solicitação de autorização (001). | +442 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationReplySender.java` | Porta de envio da resposta (001). | +35 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestParser.java` | Separação da solicitação em campos (001). | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java` | Arquivo vazio adicionado (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Arquivo vazio adicionado (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java` | Formatação da resposta (001). | +63 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationStoreAccess.java` | Porta de acesso ao armazenamento (002). | +29 −0 |
| added | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Gravação do Registro de erro em transação própria, agora emitindo `log.info` para o nível `INFO`. | +119 −0 |
| added | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeLauncher.java` | `ApplicationRunner`/`ExitCodeGenerator` do perfil `purge`: lê os parâmetros, roda o purge e guarda o código de retorno. | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java` | O purge: percorre resumos e detalhes, exclui os expirados, ajusta ou exclui o resumo, confirma por grupo e registra P001 a P008. | +228 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java` | Normalização do evento de fraude (004). | +245 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java` | Validação do pedido de marcação de fraude (005). | +336 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingService.java` | Marcação e remoção de fraude (005). | +192 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudRecordWriteException.java` | Exceção de gravação do Registro de fraude (005). | +57 −0 |
| added | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Porta da Account & Card Master Data (001). | +53 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java` | Porta de leitura de detalhes (009). | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` | Gravação do resumo e do detalhe pendentes (001). | +179 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationSummaryReader.java` | Porta de leitura do resumo (007). | +17 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeParameters.java` | Record dos três parâmetros do purge e regra de validação: só dígitos, de 1 a 99, senão o padrão. | +51 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeStore.java` | Porta de leitura e gravação do purge. | +47 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnection.java` | Porta de conexão com a fila (002). | +24 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnector.java` | Porta do conector da fila (002). | +26 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueException.java` | Exceção da fila de requisição (002). | +33 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` | Exceção da marcação pela tela, com o `detailOf` (SQLState e nomes de classe) que o purge reaproveita. | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java` | Unidade de trabalho da marcação pela tela (009). | +220 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingWriter.java` | Porta de gravação da marcação pela tela (009). | +43 −0 |
| added | `api/src/main/java/com/example/demo/service/StoreAccessException.java` | Exceção de acesso ao armazenamento (002). | +33 −0 |
| added | `api/src/main/resources/application-purge.properties` | Perfil `purge`: `spring.main.web-application-type=none`. | +1 −0 |
| modified | `api/src/main/resources/application.properties` | Seções de configuração de 001 a 009 e, da 011, `authorization.purge.*` vazias. | +62 −1 |
| added | `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql` | Tabelas de resumo e de detalhe pendentes (001). | +61 −0 |
| added | `api/src/main/resources/db/migration/V2__Create_error_log_table.sql` | Tabela `error_log`. | +18 −0 |
| added | `api/src/main/resources/db/migration/V3__Create_authorization_fraud_table.sql` | Tabela do Registro de fraude (004). | +44 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java` | Testes de aceitação da 007. | +834 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ApplicationDefaultContextTest.java` | Teste de subida do contexto padrão. | +39 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Testes de aceitação da 001, com a `FakePortsConfiguration`. | +1533 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationCycleAcceptanceTest.java` | Testes de aceitação da 002. | +1483 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java` | Testes de aceitação da 009. | +1303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java` | Testes de aceitação da 004. | +1178 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | Testes da mensageria JMS. | +384 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java` | Testes de prioridade dos motivos (003). | +772 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java` | Testes de aceitação AC-1 a AC-23 do purge. | +1099 −0 |
| added | `api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java` | Testes de aceitação da 005. | +975 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/CycleCallJournal.java` | Apoio de teste do ciclo (002). | +126 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationFraudStore.java` | Substituto de teste do Registro de fraude. | +102 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationReplySender.java` | Substituto de teste do envio de resposta. | +83 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java` | Substituto de teste da fila de requisição. | +191 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationStoreAccess.java` | Substituto de teste do acesso ao armazenamento. | +160 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Substituto de teste da Master Data. | +303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeRequestQueueConnector.java` | Substituto de teste do conector da fila. | +413 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/MutableClock.java` | Relógio ajustável dos testes. | +66 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedFraudMarkingStore.java` | Substituto roteirizado da marcação de fraude. | +129 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java` | Substituto roteirizado do leitor de detalhes. | +127 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationSummaryReader.java` | Substituto roteirizado do leitor de resumo. | +105 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPurgeStore.java` | Substituto `@Primary` da `PurgeStore`: delega ao adaptador real, injeta falhas e conta as chamadas. | +279 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedScreenFraudMarkingWriter.java` | Substituto roteirizado da gravação da marcação pela tela. | +165 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Decodificador JWT de teste. | +233 −0 |
| added | `api/src/test/resources/application-test.properties` | Configuração do perfil de teste. | +50 −0 |
| added | `publicacao/CRT-0001/certificado.json` | Certificado da publicação CRT-0001. | +7513 −0 |
| added | `publicacao/CRT-0001/dados.json` | Dados da publicação CRT-0001. | +21234 −0 |
| added | `publicacao/CRT-0001/especificacao.md` | Especificação publicada no CRT-0001. | +1589 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/answers.md` | not described | +35 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/approvals.json` | not described | +55 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/conformance.md` | not described | +63 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/context.md` | not described | +1452 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/contracts.yaml` | not described | +171 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/findings.json` | not described | +178 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/graph.lock` | not described | +28 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/plan.md` | not described | +135 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/request.md` | not described | +1 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/review.json` | not described | +1006 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/review.md` | not described | +138 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/rounds.json` | not described | +242 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/rounds/20261202T221211Z-implement.jsonl` | not described | +6 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/rounds/20261202T224400Z-implement.jsonl` | not described | +6 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/rounds/20261202T224552Z-implement.jsonl` | not described | +6 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/rounds/20261203T021238Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/rounds/20261203T021625Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/rounds/20261203T022756Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T204822Z-specify.jsonl` | not described | +59 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T205854Z-specify.jsonl` | not described | +93 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T210324Z-fix-spec.jsonl` | not described | +109 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T210846Z-clarify.jsonl` | not described | +47 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T211944Z-clarify.jsonl` | not described | +136 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T212748Z-clarify.jsonl` | not described | +94 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T213013Z-fix-spec.jsonl` | not described | +72 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T213327Z-enrich.jsonl` | not described | +13 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T214125Z-plan.jsonl` | not described | +109 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T215537Z-plan.jsonl` | not described | +182 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T224427Z-implement-DIAG-1-1.jsonl` | not described | +66 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261202T234455Z-implement-T-01.jsonl` | not described | +148 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T013036Z-implement-T-01.jsonl` | not described | +151 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T014559Z-implement-T-02.jsonl` | not described | +123 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T014946Z-implement-T-03.jsonl` | not described | +120 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T014951Z-implement-T-04.jsonl` | not described | +85 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T014957Z-implement-T-05.jsonl` | not described | +96 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T015004Z-implement-T-09.jsonl` | not described | +65 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T015609Z-implement-T-06.jsonl` | not described | +86 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T015611Z-implement-T-07.jsonl` | not described | +82 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T015619Z-implement-T-08.jsonl` | not described | +89 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T020029Z-implement-T-10.jsonl` | not described | +148 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T020747Z-implement-T-11.jsonl` | not described | +75 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T021309Z-implement-DIAG-3-1.jsonl` | not described | +57 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T021506Z-implement-DIAG-3-2.jsonl` | not described | +36 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T021652Z-implement-T-01.jsonl` | not described | +101 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T022016Z-implement-T-03.jsonl` | not described | +71 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T022553Z-implement-code-review.jsonl` | not described | +39 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T022821Z-implement-T-10.jsonl` | not described | +111 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T023323Z-implement-FIX-5-1.jsonl` | not described | +42 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T023642Z-implement-code-review.jsonl` | not described | +19 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T024329Z-verify.jsonl` | not described | +51 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/runs/20261203T024747Z-verify.jsonl` | not described | +40 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/spec.md` | not described | +263 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/stories.md` | not described | +200 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/tasks.md` | not described | +20 −0 |
| added | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/trace.md` | not described | +48 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/answers.md` | not described | +23 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/approvals.json` | not described | +55 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/conformance.md` | not described | +46 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/context.md` | not described | +1547 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/contracts.yaml` | not described | +86 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/findings.json` | not described | +155 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/graph.lock` | not described | +28 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/plan.md` | not described | +129 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/request.md` | not described | +1 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/review.json` | not described | +466 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/review.md` | not described | +75 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/rounds.json` | not described | +145 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/rounds/20261203T171614Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/rounds/20261203T184558Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/rounds/20261203T185211Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T152259Z-specify.jsonl` | not described | +97 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T152919Z-fix-spec.jsonl` | not described | +46 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T153322Z-clarify.jsonl` | not described | +75 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T153754Z-fix-spec.jsonl` | not described | +51 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T154812Z-clarify.jsonl` | not described | +106 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T155258Z-clarify.jsonl` | not described | +105 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T155815Z-enrich.jsonl` | not described | +13 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T160150Z-plan.jsonl` | not described | +169 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T175107Z-implement-T-02.jsonl` | not described | +108 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T175114Z-implement-T-03.jsonl` | not described | +60 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T180833Z-implement-T-01.jsonl` | not described | +139 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T180903Z-implement-T-04.jsonl` | not described | +88 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T180918Z-implement-T-05.jsonl` | not described | +75 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T182605Z-implement-T-06.jsonl` | not described | +86 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T183215Z-implement-T-07.jsonl` | not described | +91 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T183816Z-implement-T-08.jsonl` | not described | +160 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T184427Z-implement-code-review.jsonl` | not described | +26 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T184625Z-implement-T-08.jsonl` | not described | +48 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T184735Z-implement-T-05.jsonl` | not described | +65 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T185105Z-implement-code-review.jsonl` | not described | +20 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T185247Z-implement-T-08.jsonl` | not described | +157 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T185905Z-implement-T-05.jsonl` | not described | +76 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T190202Z-implement-T-01.jsonl` | not described | +108 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T190834Z-implement-code-review.jsonl` | not described | +12 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T191334Z-verify.jsonl` | not described | +23 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/runs/20261203T191624Z-verify.jsonl` | not described | +40 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/spec.md` | not described | +169 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/stories.md` | not described | +164 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/tasks.md` | not described | +18 −0 |
| added | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/trace.md` | not described | +32 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/answers.md` | not described | +18 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/approvals.json` | not described | +55 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/conformance.md` | not described | +43 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/context.md` | not described | +1353 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/contracts.yaml` | not described | +194 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/findings.json` | not described | +93 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/graph.lock` | not described | +28 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/plan.md` | not described | +111 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/request.md` | not described | +1 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/review.json` | not described | +191 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/review.md` | not described | +46 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/rounds.json` | not described | +40 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/rounds/20261203T224528Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T220214Z-specify.jsonl` | not described | +112 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T220947Z-fix-spec.jsonl` | not described | +42 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T221206Z-clarify.jsonl` | not described | +84 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T222019Z-clarify.jsonl` | not described | +128 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T222633Z-enrich.jsonl` | not described | +13 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T222908Z-plan.jsonl` | not described | +171 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T231845Z-implement-T-01.jsonl` | not described | +128 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T231852Z-implement-T-02.jsonl` | not described | +98 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T232619Z-implement-T-03.jsonl` | not described | +85 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T233049Z-implement-T-04.jsonl` | not described | +152 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T233931Z-implement-code-review.jsonl` | not described | +17 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T234417Z-verify.jsonl` | not described | +17 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/runs/20261203T234649Z-verify.jsonl` | not described | +12 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/spec.md` | not described | +190 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/stories.md` | not described | +89 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/tasks.md` | not described | +15 −0 |
| added | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/trace.md` | not described | +29 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/answers.md` | not described | +18 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/approvals.json` | not described | +55 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/conformance.md` | not described | +58 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/context.md` | not described | +1501 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/contracts.yaml` | not described | +97 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/findings.json` | not described | +111 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/graph.lock` | not described | +28 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/plan.md` | not described | +172 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/request.md` | not described | +1 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/review.json` | not described | +1978 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/review.md` | not described | +243 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/rounds.json` | not described | +59 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/rounds/20261204T093628Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T085830Z-specify.jsonl` | not described | +85 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T091012Z-clarify.jsonl` | not described | +82 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T091945Z-enrich.jsonl` | not described | +13 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T092318Z-plan.jsonl` | not described | +190 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T093936Z-implement-T-02.jsonl` | not described | +188 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T093936Z-implement-T-03.jsonl` | not described | +130 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T094924Z-implement-T-01.jsonl` | not described | +138 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T094924Z-implement-T-04.jsonl` | not described | +88 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T095558Z-implement-T-05.jsonl` | not described | +116 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T100150Z-implement-T-06.jsonl` | not described | +137 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T100630Z-implement-T-07.jsonl` | not described | +92 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T101152Z-implement-code-review.jsonl` | not described | +39 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T101754Z-verify.jsonl` | not described | +33 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/runs/20261204T101910Z-verify.jsonl` | not described | +38 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/spec.md` | not described | +174 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/stories.md` | not described | +169 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/tasks.md` | not described | +17 −0 |
| added | `specs/004-registro-de-autorizacao-com-indicadores-de-fraude/trace.md` | not described | +44 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/answers.md` | not described | +12 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/approvals.json` | not described | +55 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/conformance.md` | not described | +41 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/context.md` | not described | +1363 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/contracts.yaml` | not described | +121 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/findings.json` | not described | +67 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/graph.lock` | not described | +28 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/plan.md` | not described | +205 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/request.md` | not described | +1 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/review.json` | not described | +2356 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/review.md` | not described | +289 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/rounds.json` | not described | +97 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/rounds/20261204T111658Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/rounds/20261204T115807Z-implement.jsonl` | not described | +7 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T104312Z-specify.jsonl` | not described | +103 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T105150Z-clarify.jsonl` | not described | +95 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T105856Z-enrich.jsonl` | not described | +13 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T110226Z-plan.jsonl` | not described | +171 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T111953Z-implement-T-01.jsonl` | not described | +150 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T113115Z-implement-T-02.jsonl` | not described | +124 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T113116Z-implement-T-03.jsonl` | not described | +62 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T113117Z-implement-T-05.jsonl` | not described | +101 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T114018Z-implement-T-04.jsonl` | not described | +111 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T114536Z-implement-T-06.jsonl` | not described | +120 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T115126Z-implement-T-07.jsonl` | not described | +73 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T115705Z-implement-code-review.jsonl` | not described | +38 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T115820Z-implement-T-05.jsonl` | not described | +47 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T115912Z-implement-T-01.jsonl` | not described | +83 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T120259Z-implement-code-review.jsonl` | not described | +9 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T120731Z-verify.jsonl` | not described | +28 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/runs/20261204T120840Z-verify.jsonl` | not described | +31 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/spec.md` | not described | +147 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/stories.md` | not described | +160 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/tasks.md` | not described | +40 −0 |
| added | `specs/005-marcacao-e-remocao-de-fraude-em-autorizacao/trace.md` | not described | +28 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/answers.md` | not described | +13 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/approvals.json` | not described | +55 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/conformance.md` | not described | +37 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/context.md` | not described | +1474 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/contracts.yaml` | not described | +177 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/findings.json` | not described | +55 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/graph.lock` | not described | +28 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/plan.md` | not described | +382 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/request.md` | not described | +1 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/review.json` | not described | +2820 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/review.md` | not described | +339 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/rounds.json` | not described | +64 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/rounds/20261205T012407Z-implement.jsonl` | not described | +9 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T000212Z-specify.jsonl` | not described | +132 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T001031Z-clarify.jsonl` | not described | +59 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T001743Z-enrich.jsonl` | not described | +15 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T002149Z-plan.jsonl` | not described | +232 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T012713Z-implement-T-01.jsonl` | not described | +255 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T014051Z-implement-T-02.jsonl` | not described | +117 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T014051Z-implement-T-03.jsonl` | not described | +46 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T014052Z-implement-T-04.jsonl` | not described | +112 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T014914Z-implement-T-05.jsonl` | not described | +163 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T014914Z-implement-T-07.jsonl` | not described | +107 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T015610Z-implement-T-06.jsonl` | not described | +102 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T015611Z-implement-T-08.jsonl` | not described | +99 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T020538Z-implement-code-review.jsonl` | not described | +52 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T100654Z-verify.jsonl` | not described | +39 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/runs/20261205T100800Z-verify.jsonl` | not described | +38 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/spec.md` | not described | +151 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/stories.md` | not described | +162 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/tasks.md` | not described | +72 −0 |
| added | `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/trace.md` | not described | +24 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/answers.md` | not described | +16 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/approvals.json` | not described | +55 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/conformance.md` | not described | +47 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/context.md` | not described | +1397 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/contracts.yaml` | not described | +166 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/findings.json` | not described | +67 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/graph.lock` | not described | +28 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/plan.md` | not described | +425 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/request.md` | not described | +1 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/review.json` | not described | +3275 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/review.md` | not described | +385 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/rounds.json` | not described | +98 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/rounds/20261205T164117Z-implement.jsonl` | not described | +9 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/rounds/20261205T173110Z-implement.jsonl` | not described | +8 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T154831Z-specify.jsonl` | not described | +155 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T160227Z-clarify.jsonl` | not described | +126 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T161139Z-enrich.jsonl` | not described | +15 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T162204Z-plan.jsonl` | not described | +303 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T163546Z-fix-contracts.jsonl` | not described | +89 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T164452Z-implement-T-01.jsonl` | not described | +211 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T165834Z-implement-T-02.jsonl` | not described | +126 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T165835Z-implement-T-03.jsonl` | not described | +122 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T165838Z-implement-T-04.jsonl` | not described | +71 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T165840Z-implement-T-08.jsonl` | not described | +109 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T170943Z-implement-T-05.jsonl` | not described | +141 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T170943Z-implement-T-09.jsonl` | not described | +113 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T171641Z-implement-T-06.jsonl` | not described | +151 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T172455Z-implement-T-07.jsonl` | not described | +121 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T173011Z-implement-code-review.jsonl` | not described | +45 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T173124Z-implement-T-09.jsonl` | not described | +66 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T173416Z-implement-code-review.jsonl` | not described | +18 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T173651Z-verify.jsonl` | not described | +32 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/runs/20261205T173757Z-verify.jsonl` | not described | +37 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/spec.md` | not described | +191 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/stories.md` | not described | +172 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/tasks.md` | not described | +114 −0 |
| added | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/trace.md` | not described | +34 −0 |
| added | `web/src/app/api/authorization-detail/interactions/route.ts` | not described | +24 −0 |
| added | `web/src/app/api/authorization-summary/interactions/route.ts` | not described | +24 −0 |
| added | `web/src/app/authorization-detail/page.tsx` | not described | +257 −0 |
| added | `web/src/app/authorization-summary/page.tsx` | not described | +293 −0 |
| added | `web/src/app/menu/page.tsx` | not described | +29 −0 |
| added | `web/src/lib/auth-middleware.ts` | not described | +49 −0 |
| added | `web/src/services/authorizationDetailService.ts` | not described | +50 −0 |
| added | `web/src/services/authorizationSummaryService.ts` | not described | +42 −0 |
| added | `web/src/types/authorization-detail.ts` | not described | +79 −0 |
| added | `web/src/types/authorization-summary.ts` | not described | +94 −0 |
| documents | `specs/011-purge-de-autorizacoes-expiradas/` | The feature's documents (28 files). | +3981 −0 |
