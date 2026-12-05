# The change's review: 012-totalizacao-de-pagamentos-por-chave

By pr-reviewer 1.0.0, 2026-12-05T23:25:41+00:00. It informs: it never blocks the delivery.

## Description

Acrescenta a totalização de pagamentos por chave (feature 012): uma execução em lote, iniciada com o perfil Spring `payment-totals` (`java -jar demo.jar --spring.profiles.active=payment-totals`), sem servidor web. A execução lê todos os Registros de pagamento (`payment_record`) em ordem crescente de `id`. Para cada chave de 14 caracteres, comparada exatamente como está, acumula a contagem, os créditos (só o tipo exatamente "C"), os débitos (qualquer outro tipo) e o líquido. Depois soma esses acumulados ao Totais de pagamento da chave (`payment_totals`) com um `UPDATE` relativo; quando a chave ainda não tem Totais, cria um com `INSERT`. Cada chave é gravada na sua própria transação: se uma falhar, fica como estava, um T002 vai para o `error_log` e a execução segue com as outras chaves. Se a leitura falhar, um T001 é registrado com `records_read`, nenhum total é gravado e o processo termina com código 16. Os registros de pagamento não são alterados nem validados. O Registro de erro e o log nunca recebem a chave nem os valores. A migração V4 cria as duas tabelas, e `DemoApplication` passa a encerrar o processo com o código do lançador também nesse perfil. A lista de arquivos e o diff também trazem o código das features 001 a 011, que a base deste PR ainda não tem.

## Vulnerabilities (2)

- **medium** · Actuator com todos os endpoints expostos e console H2 sem autenticação no processo da API (`api/src/main/resources/application.properties:69`)
  O `spring-boot-starter-actuator` está no `pom.xml`, e o `application.properties` expõe todos os endpoints (`management.endpoints.web.exposure.include=*`, com `show-details=always`) e liga o console H2 (`spring.h2.console.enabled=true`). Ao mesmo tempo, o `SecurityConfig` modificado neste PR mantém `anyRequest().permitAll()`. Qualquer pessoa que alcance a API pela rede, sem token, acessa `/actuator/heapdump`, `/actuator/env` e `/h2-console`. O heap dump e o console H2 dão acesso a números de cartão, dados de clientes e, nas tabelas novas, às chaves de pagamento, tratadas como dado pessoal (NFR-3). O lote `payment-totals` não é afetado, porque roda sem web; o risco está no processo da API, que lê o mesmo banco.
  *Fix:* Restringir `management.endpoints.web.exposure.include` a `health,info` e usar `management.endpoint.health.show-details=when-authorized`. Desligar `spring.h2.console.enabled` fora do perfil de desenvolvimento. No `SecurityConfig`, exigir autenticação para `/actuator/**` (exceto `/actuator/health`) e para `/h2-console/**`, ou trocar `anyRequest().permitAll()` por `anyRequest().denyAll()` e liberar só as rotas públicas conhecidas.
- **medium** · Parâmetros de SQL em TRACE no perfil padrão gravam dados pessoais no log (`api/src/main/resources/application.properties:55`)
  O perfil padrão tem `logging.level.org.hibernate.type.descriptor.sql.BasicBinder=TRACE`, `org.hibernate.SQL=DEBUG` e `spring.jpa.show-sql=true`. Com isso, os valores ligados a cada consulta vão para o log da aplicação. Só os perfis `payment-totals` e `purge` baixam esses níveis. Se o lote rodar com outro perfil, ou se outro processo ler ou gravar `payment_record`/`payment_totals`, a chave de pagamento (funcionário + período) e os valores aparecem no log, contra a NFR-3. O mesmo vale para números de cartão nas features anteriores.
  *Fix:* Tirar `BasicBinder=TRACE`, `org.hibernate.SQL=DEBUG` e `show-sql=true` do `application.properties` base e deixá-los, se forem necessários, só num perfil `dev` explícito. Pôr `logging.level.org.hibernate.orm.jdbc.bind=WARN` no arquivo base.

## Recommendations (5)

- A fase de leitura usa uma transação só de leitura com o isolamento padrão (READ COMMITTED). Um Registro de pagamento confirmado durante a execução, com `id` maior que o último lido, entra nos totais desta execução. Isso contraria a BR-1 (“os que existem no sistema no momento da execução”) e abre a possibilidade de somar um registro duas vezes entre execuções seguidas. Há duas saídas: ler `max(id)` no início e parar nele (`where r.id > :afterId and r.id <= :maxId`), ou usar `setIsolationLevel(ISOLATION_REPEATABLE_READ)` no `readTransaction`. Falta também um teste de registro inserido no meio da leitura (`api/src/main/java/com/example/demo/service/PaymentTotalsService.java:53`).
- A totalização depende de `ScreenFraudMarkingException.detailOf`, um método de pacote de uma exceção da marcação de fraude pela tela (009). O nome engana e cria acoplamento entre features: uma mudança no `detailOf` para a 009 altera o `error_code_1` do T001 e do T002. Vale extrair para uma classe neutra (por exemplo `TechnicalFailureDetail.of(Throwable)`) usada pelas duas (`api/src/main/java/com/example/demo/service/PaymentTotalsService.java:69`).
- Os nomes de perfil "purge" e "payment-totals" estão repetidos como texto em `DemoApplication` e nos `@Profile` dos lançadores. Se um deles for renomeado sem o outro, o processo em lote não termina com o código 16. Vale declarar constantes (por exemplo `PaymentTotalsLauncher.PROFILE`) e usá-las nos dois lugares (`api/src/main/java/com/example/demo/DemoApplication.java:14`).
- Faltam testes de dois casos de borda do `JpaPaymentTotalsStore.addTotals`: o `INSERT` falhar por chave duplicada (a chave criada entre o `UPDATE` com 0 linhas e o `INSERT`) e `requireOneRow` receber um número de linhas diferente de 1. Os dois devem cair no T002 sem a chave. Os testes de AC-9 só simulam a falha depois de delegar (`api/src/main/java/com/example/demo/repository/JpaPaymentTotalsStore.java:43`).
- Três arquivos `.java` foram adicionados vazios (+0 -0): `AuthorizationRequestQueue.java`, `AuthorizationRequestReceiver.java` e `JmsAuthorizationRequestQueue.java`. Devem ser removidos do PR ou receber o conteúdo esperado (`api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java`).

## Files (452)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| modified | `api/pom.xml` | Acrescenta `spring-jms`, `jakarta.jms-api` e `spring-boot-starter-oauth2-resource-server` (features anteriores); a 012 não traz dependência nova. | +14 −0 |
| modified | `api/src/main/java/com/example/demo/DemoApplication.java` | Com o perfil `purge` ou `payment-totals` ativo, encerra o processo com o código de saída do lançador. | +7 −1 |
| added | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Substituto em memória, com dados fictícios, dos dados mestres de cartão, conta e cliente (001/007). | +175 −0 |
| added | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Propriedades `authorization.*` da autorização, do ciclo, das URLs de navegação e do purge. | +86 −0 |
| added | `api/src/main/java/com/example/demo/config/ClockConfig.java` | Bean `Clock` do sistema, que os testes substituem. | +19 −0 |
| modified | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | Proteção por JWT e escopos das rotas de marcação de fraude, resumo e detalhe, com respostas 401/403 próprias; a configuração só é ativada em aplicação web. | +96 −2 |
| added | `api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java` | Endpoint de interação da consulta de conta e resumo (007). | +43 −0 |
| added | `api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java` | Endpoint de interação do detalhe da autorização (009). | +51 −0 |
| added | `api/src/main/java/com/example/demo/controller/FraudMarkingController.java` | Endpoint de marcação e remoção de fraude (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/dto/AccountDto.java` | DTO da conta. | +24 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationCycleResultDto.java` | DTO do resultado de um ciclo (002). | +20 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailInteractionDto.java` | DTO de pedido do detalhe (009). | +36 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailScreenDto.java` | DTO de resposta (tela) do detalhe (009). | +114 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationRequestDto.java` | Solicitação de autorização separada nas 18 posições (001). | +100 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationResponseDto.java` | Resposta de autorização antes da formatação (001). | +42 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java` | DTO de pedido da consulta de resumo (007). | +33 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java` | DTO de resposta (tela) da consulta de resumo (007). | +142 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardDto.java` | DTO do cartão. | +18 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardXrefDto.java` | DTO da referência cruzada cartão-conta. | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/CustomerDto.java` | DTO do cliente com nome, endereço e telefone. | +38 −0 |
| added | `api/src/main/java/com/example/demo/dto/CycleTriggerDto.java` | DTO do gatilho do ciclo (002). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/FraudMarkingResponseDto.java` | DTO de resposta da marcação de fraude (005). | +52 −0 |
| added | `api/src/main/java/com/example/demo/dto/InboundAuthorizationMessageDto.java` | Mensagem de autorização lida da fila. | +22 −0 |
| added | `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java` | Evento de fraude normalizado (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/dto/PaymentRecordDto.java` | Projeção do Registro de pagamento (`id`, chave, valor, tipo) para a totalização. | +29 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeDetailDto.java` | Projeção do detalhe usada pelo purge (011). | +37 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java` | Entidade do Registro de fraude (004). | +133 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraudId.java` | Chave composta do Registro de fraude. | +28 −0 |
| added | `api/src/main/java/com/example/demo/entity/ErrorLog.java` | Entidade do Registro de erro. | +75 −0 |
| added | `api/src/main/java/com/example/demo/entity/PaymentRecord.java` | Entidade JPA de `payment_record`. | +46 −0 |
| added | `api/src/main/java/com/example/demo/entity/PaymentTotals.java` | Entidade JPA de `payment_totals`. | +43 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java` | Entidade do detalhe de autorização pendente. | +135 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java` | Entidade do resumo de autorizações pendentes. | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/CycleEndReason.java` | Motivos de término do ciclo. | +24 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenAction.java` | Ações da tela de detalhe. | +57 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenOutcome.java` | Resultados da tela de detalhe e o status HTTP de cada um. | +65 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLevel.java` | Níveis do Registro de erro. | +21 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Códigos do Registro de erro, com os novos T001 e T002 da totalização. | +96 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java` | Subsistemas do Registro de erro. | +23 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingOutcome.java` | Resultados da marcação de fraude. | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingRejectionRule.java` | Regras de rejeição da marcação de fraude. | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudRejectionRule.java` | Regras de rejeição do evento de fraude. | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/MatchStatus.java` | Status de correspondência da autorização. | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Códigos de motivo da resposta. | +40 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonDescription.java` | Descrições dos códigos de motivo. | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/ResponseCode.java` | Códigos de resposta da autorização. | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/StoreAccessObtainResult.java` | Resultado da obtenção de acesso ao armazenamento. | +12 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenAction.java` | Ações da tela de resumo. | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java` | Resultados da tela de resumo. | +90 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java` | Envio JMS das respostas de autorização. | +54 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsFraudEventListener.java` | Listener JMS dos eventos de fraude (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java` | Conector JMS da fila de requisição (002). | +248 −0 |
| added | `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java` | Repositório do Registro de fraude. | +34 −0 |
| added | `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java` | Repositório do Registro de erro. | +12 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java` | Adaptador JPA da gravação do Registro de fraude. | +115 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java` | Adaptador JPA do acesso ao armazenamento de autorizações. | +142 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPaymentTotalsStore.java` | Adaptador da porta `PaymentTotalsStore`, com propagação `MANDATORY`: lê o próximo registro e faz o `UPDATE` relativo ou, sem linha afetada, o `INSERT`. | +56 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java` | Adaptador de leitura do detalhe pendente. | +37 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationSummaryReader.java` | Adaptador de leitura do resumo pendente. | +33 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPurgeStore.java` | Adaptador JPA do purge (011). | +72 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaScreenFraudMarkingWriter.java` | Adaptador da marcação de fraude pela tela (009). | +88 −0 |
| added | `api/src/main/java/com/example/demo/repository/PaymentRecordRepository.java` | Consulta JPQL do próximo registro depois de um `id`, projetado em `PaymentRecordDto`. | +28 −0 |
| added | `api/src/main/java/com/example/demo/repository/PaymentTotalsRepository.java` | `addTotals` (`UPDATE` relativo das quatro colunas) e `insertTotals` (`INSERT` nativo). | +38 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Repositório do detalhe pendente. | +87 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java` | Repositório do resumo pendente. | +138 −0 |
| added | `api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java` | Serviço da consulta de conta e resumo (007). | +337 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthTimestampParser.java` | Conversão do timestamp de autorização. | +151 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleLauncher.java` | Lançador dos ciclos de processamento (002). | +252 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleService.java` | Ciclo de processamento de requisições (002). | +250 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java` | Normalização dos dados de autorização. | +335 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Decisão de autorização (003). | +126 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDetailService.java` | Serviço do detalhe e da marcação de fraude pela tela (009). | +388 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | Registro de autorização com indicadores de fraude (004). | +153 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java` | Porta de gravação do Registro de fraude. | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Processamento de uma solicitação de autorização (001). | +442 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationReplySender.java` | Porta de envio da resposta. | +35 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestParser.java` | Leitura da solicitação delimitada. | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java` | Formatação da resposta de autorização. | +63 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationStoreAccess.java` | Porta de acesso ao armazenamento de autorizações. | +29 −0 |
| added | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Gravação no Registro de erro. | +119 −0 |
| added | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeLauncher.java` | Lançador do purge em lote (011). | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java` | Purge de autorizações expiradas (011). | +228 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java` | Normalização do evento de fraude (004). | +245 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java` | Validação do pedido de marcação de fraude (005). | +336 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingService.java` | Marcação e remoção de fraude (005). | +192 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudRecordWriteException.java` | Exceção de gravação do Registro de fraude. | +57 −0 |
| added | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Porta dos dados mestres. | +53 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsLauncher.java` | `ApplicationRunner`/`ExitCodeGenerator` do perfil `payment-totals`: roda a totalização uma vez e expõe 0 ou 16. | +36 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsService.java` | A totalização: fase de leitura e acumulação numa transação só de leitura, depois uma transação por chave, com T001/T002. | +147 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsStore.java` | Porta de leitura dos registros e de gravação dos totais. | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java` | Porta de leitura do detalhe pendente. | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` | Serviço das autorizações pendentes. | +179 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationSummaryReader.java` | Porta de leitura do resumo pendente. | +17 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeParameters.java` | Parâmetros do purge com os valores padrão. | +51 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeStore.java` | Porta do purge. | +47 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnection.java` | Conexão com a fila de requisição. | +24 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnector.java` | Porta do conector da fila. | +26 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueException.java` | Exceção técnica da fila. | +33 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` | Exceção da marcação pela tela, com o `detailOf` que a totalização reaproveita. | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java` | Unidade de gravação da marcação pela tela. | +220 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingWriter.java` | Porta da marcação pela tela. | +43 −0 |
| added | `api/src/main/java/com/example/demo/service/StoreAccessException.java` | Exceção de acesso ao armazenamento. | +33 −0 |
| added | `api/src/main/resources/application-payment-totals.properties` | Perfil do lote sem web; os logs de SQL e de parâmetros do Hibernate ficam em WARN. | +6 −0 |
| added | `api/src/main/resources/application-purge.properties` | Perfil do purge sem web. | +1 −0 |
| modified | `api/src/main/resources/application.properties` | Propriedades `authorization.*`, JWKS e URLs das features 001 a 011. | +62 −1 |
| added | `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql` | Tabelas do resumo e do detalhe pendentes. | +61 −0 |
| added | `api/src/main/resources/db/migration/V2__Create_error_log_table.sql` | Tabela `error_log`. | +18 −0 |
| added | `api/src/main/resources/db/migration/V3__Create_authorization_fraud_table.sql` | Tabela `authorization_fraud`. | +44 −0 |
| added | `api/src/main/resources/db/migration/V4__Create_payment_tables.sql` | Cria `payment_totals` (PK `payment_key`) e `payment_record` (identidade). | +25 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java` | Testes de aceitação da 007. | +834 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ApplicationDefaultContextTest.java` | Verifica que o contexto padrão sobe. | +39 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Testes de aceitação da 001 e a `FakePortsConfiguration`. | +1533 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationCycleAcceptanceTest.java` | Testes de aceitação da 002. | +1483 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java` | Testes de aceitação da 009. | +1303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java` | Testes de aceitação da 004. | +1178 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | Testes da mensageria JMS. | +384 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java` | Testes da prioridade dos motivos. | +772 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java` | Testes de aceitação da 011. | +1099 −0 |
| added | `api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java` | Testes de aceitação da 005. | +975 −0 |
| added | `api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java` | Testes de AC-1 a AC-11 da totalização. | +606 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/CycleCallJournal.java` | Registro das chamadas dos testes do ciclo. | +126 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationFraudStore.java` | Substituto da porta do Registro de fraude. | +102 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationReplySender.java` | Substituto do envio de respostas. | +83 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java` | Substituto da fila de requisição. | +191 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationStoreAccess.java` | Substituto do acesso ao armazenamento. | +160 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Substituto dos dados mestres. | +303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeRequestQueueConnector.java` | Substituto do conector da fila. | +413 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/MutableClock.java` | Relógio ajustável para os testes. | +66 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedFraudMarkingStore.java` | Substituto roteirizável da marcação de fraude. | +129 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPaymentTotalsStore.java` | Substituto `@Primary` da porta da totalização: delega ao adaptador real, provoca falhas roteirizadas e conta as chamadas. | +144 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java` | Substituto roteirizável da leitura do detalhe. | +127 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationSummaryReader.java` | Substituto roteirizável da leitura do resumo. | +105 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPurgeStore.java` | Substituto roteirizável do purge. | +279 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedScreenFraudMarkingWriter.java` | Substituto roteirizável da marcação pela tela. | +165 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Decodificador JWT de teste. | +233 −0 |
| added | `api/src/test/resources/application-test.properties` | Configuração dos testes. | +50 −0 |
| added | `publicacao/CRT-0001/certificado.json` | Certificado de publicação gerado pela plataforma. | +7513 −0 |
| added | `publicacao/CRT-0001/dados.json` | Dados da publicação gerados pela plataforma. | +21234 −0 |
| added | `publicacao/CRT-0001/especificacao.md` | Especificação consolidada da publicação. | +1589 −0 |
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
| added | `specs/011-purge-de-autorizacoes-expiradas/answers.md` | not described | +14 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/approvals.json` | not described | +55 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/conformance.md` | not described | +46 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/context.md` | not described | +1464 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/contracts.yaml` | not described | +84 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/findings.json` | not described | +75 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/graph.lock` | not described | +28 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/plan.md` | not described | +318 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/request.md` | not described | +1 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/review.json` | not described | +3693 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/review.md` | not described | +433 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/rounds.json` | not described | +112 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/rounds/20261205T204429Z-implement.jsonl` | not described | +9 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/rounds/20261205T212007Z-implement.jsonl` | not described | +9 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/rounds/20261205T212211Z-implement.jsonl` | not described | +9 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T200028Z-specify.jsonl` | not described | +132 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T201041Z-clarify.jsonl` | not described | +158 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T201857Z-enrich.jsonl` | not described | +15 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T202635Z-plan.jsonl` | not described | +234 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T204759Z-implement-T-01.jsonl` | not described | +188 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T210258Z-implement-T-02.jsonl` | not described | +74 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T210300Z-implement-T-03.jsonl` | not described | +121 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T210302Z-implement-T-04.jsonl` | not described | +86 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T211325Z-implement-T-05.jsonl` | not described | +115 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T211326Z-implement-T-06.jsonl` | not described | +121 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T212027Z-implement-DIAG-1-1.jsonl` | not described | +72 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T212231Z-implement-FIX-2-1.jsonl` | not described | +39 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T212647Z-implement-code-review.jsonl` | not described | +56 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T213436Z-verify.jsonl` | not described | +39 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/runs/20261205T213545Z-verify.jsonl` | not described | +39 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/spec.md` | not described | +142 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/stories.md` | not described | +193 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/tasks.md` | not described | +79 −0 |
| added | `specs/011-purge-de-autorizacoes-expiradas/trace.md` | not described | +33 −0 |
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
| documents | `specs/012-totalizacao-de-pagamentos-por-chave/` | The feature's documents (24 files). | +3385 −0 |
