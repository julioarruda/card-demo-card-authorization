# The change's review: 015-parametros-de-execucao-do-purge-de-autorizacoes

By pr-reviewer 1.0.0, 2026-12-15T18:48:00+00:00. It informs: it never blocks the delivery.

## Description

Completa os parâmetros de execução do purge de autorizações expiradas (011) com o quarto parâmetro do legado CBPAUP0C: o indicador de depuração. A nova propriedade `authorization.purge.debug-flag` liga o log de depuração só quando vale exatamente "Y". Qualquer outro valor, ou a falta dela, deixa o log desligado, sem erro nem aviso. Com o indicador ligado, o `ExpiredAuthorizationPurgeService` escreve uma linha `purge_debug` no log da execução, no nível INFO, antes de cada leitura de resumo, de cada leitura de detalhe (inclusive a que encontra o fim), de cada exclusão de detalhe e de cada exclusão de resumo. As linhas de leitura trazem só a etapa. As de exclusão trazem a etapa e o ID da conta. Nada vai para o Registro de erro. O prazo de expiração e as duas frequências seguem a regra da 011 sem mudança ("09" vale 9, "00002" vale 2, acima de 99 vale o padrão), e cada parâmetro é avaliado por si. O resultado, as confirmações, as mensagens P007, os erros P001 a P008 e os códigos de retorno 0 e 16 não mudam. O `run` de três argumentos continua e equivale ao indicador não informado, por isso os testes da 011 ficam como estão. Observação: o diff vai desde a base do repositório e traz também o código das features 001 a 012. Esta revisão se concentra no que a 015 acrescenta.

## Vulnerabilities (0)

None found.

## Recommendations (4)

- O AC-4 cobre " " (só espaço), mas nenhum teste mostra que " Y" ou "Y " deixa o indicador desligado, embora D-2 cite " Y" como exemplo. Como os três parâmetros numéricos aparam espaços e o indicador não, um caso de teste com espaço antes e depois do "Y" deixa essa diferença explícita e evita que alguém "corrija" a regra no futuro (`api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java:265`).
- Na UC-1, as exceções dos passos 6 e 7 (falha em deleteSummary, subtractTotals ou commit) dizem que as linhas de depuração já emitidas continuam e que nenhuma outra sai. O AC-2 cobre falhas na leitura e o AC-6 na exclusão de detalhe, mas não há teste com falha em deleteSummary e indicador "Y". Um teste curto com o ScriptedPurgeStore fecharia esse caminho (`api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java:341`).
- Os textos 'purge_debug step=summary_read', 'detail_read' etc. aparecem como literais no serviço e, pelo que se vê, também nos testes. Constantes package-private no serviço, usadas pelos testes, evitam que uma mudança de formato quebre o contrato de log sem que se perceba (`api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java:106`).
- As linhas de depuração dependem do logger de ExpiredAuthorizationPurgeService estar em INFO (D-3). Se uma implantação subir esse logger para WARN, o indicador "Y" passa a não ter efeito e ninguém é avisado. Vale citar isso no comentário de authorization.purge.debug-flag em application.properties (`api/src/main/resources/application.properties:152`).

## Files (483)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| modified | `api/pom.xml` | Inclui spring-jms, jakarta.jms-api e o resource server OAuth2 (features anteriores). | +14 −0 |
| modified | `api/src/main/java/com/example/demo/DemoApplication.java` | Encerra o processo com o código de retorno do lançador nos perfis purge e payment-totals. | +7 −1 |
| added | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Substituto em memória da Master Data, com dados fictícios (001/007). | +175 −0 |
| added | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Propriedades authorization.*; em Purge, o novo campo debugFlag (padrão vazio). | +89 −0 |
| added | `api/src/main/java/com/example/demo/config/ClockConfig.java` | Bean Clock do sistema. | +19 −0 |
| modified | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | Cadeia JWT com escopos para fraude, resumo e detalhe, com respostas 401/403 próprias (features anteriores). | +96 −2 |
| added | `api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java` | Endpoint da consulta de conta e resumo (007). | +43 −0 |
| added | `api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java` | Endpoint do detalhe da autorização (009). | +51 −0 |
| added | `api/src/main/java/com/example/demo/controller/FraudMarkingController.java` | Endpoint de marcação de fraude (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/dto/AccountDto.java` | DTO da conta. | +24 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationCycleResultDto.java` | DTO do resultado do ciclo. | +20 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailInteractionDto.java` | DTO do pedido do detalhe. | +36 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailScreenDto.java` | DTO da tela de detalhe. | +114 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationRequestDto.java` | DTO da solicitação de autorização. | +100 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationResponseDto.java` | DTO da resposta de autorização. | +42 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java` | DTO do pedido do resumo. | +33 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java` | DTO da tela de resumo. | +142 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardDto.java` | DTO do cartão. | +18 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardXrefDto.java` | DTO da referência cruzada. | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/CustomerDto.java` | DTO do cliente. | +38 −0 |
| added | `api/src/main/java/com/example/demo/dto/CycleTriggerDto.java` | DTO do gatilho do ciclo. | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/FraudMarkingResponseDto.java` | DTO da resposta de marcação de fraude. | +52 −0 |
| added | `api/src/main/java/com/example/demo/dto/InboundAuthorizationMessageDto.java` | DTO da mensagem recebida da fila. | +22 −0 |
| added | `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java` | DTO do evento de fraude normalizado. | +96 −0 |
| added | `api/src/main/java/com/example/demo/dto/PaymentRecordDto.java` | DTO do registro de pagamento (012). | +29 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeDetailDto.java` | DTO do detalhe lido pelo purge, sem o número do cartão (011). | +37 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java` | Entidade do Registro de fraude. | +133 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraudId.java` | Chave da entidade de fraude. | +28 −0 |
| added | `api/src/main/java/com/example/demo/entity/ErrorLog.java` | Entidade do Registro de erro. | +75 −0 |
| added | `api/src/main/java/com/example/demo/entity/PaymentRecord.java` | Entidade de pagamento. | +46 −0 |
| added | `api/src/main/java/com/example/demo/entity/PaymentTotals.java` | Entidade de totais de pagamento. | +43 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java` | Entidade do detalhe pendente. | +135 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java` | Entidade do resumo pendente. | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/CycleEndReason.java` | Enum dos motivos de fim de ciclo. | +24 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenAction.java` | Enum das ações da tela de detalhe. | +57 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenOutcome.java` | Enum dos resultados da tela de detalhe. | +65 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLevel.java` | Enum dos níveis de erro. | +21 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Enum dos códigos de local de erro (inclui P001 a P008). | +96 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java` | Enum dos subsistemas de erro. | +23 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingOutcome.java` | Enum dos resultados da marcação de fraude. | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingRejectionRule.java` | Enum das regras de rejeição da marcação. | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudRejectionRule.java` | Enum das regras de rejeição do evento de fraude. | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/MatchStatus.java` | Enum do status de correspondência. | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Enum dos códigos de motivo. | +40 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonDescription.java` | Enum das descrições de motivo. | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/ResponseCode.java` | Enum dos códigos de resposta. | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/StoreAccessObtainResult.java` | Enum do acesso ao armazenamento. | +12 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenAction.java` | Enum das ações da tela de resumo. | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java` | Enum dos resultados da tela de resumo. | +90 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java` | Envio JMS das respostas. | +54 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java` | Arquivo vazio adicionado. | +0 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsFraudEventListener.java` | Listener JMS dos eventos de fraude. | +96 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java` | Conector JMS da fila de requisição. | +248 −0 |
| added | `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java` | Repositório de fraude. | +34 −0 |
| added | `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java` | Repositório do Registro de erro. | +12 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java` | Adaptador JPA de fraude. | +115 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java` | Adaptador JPA de acesso às autorizações. | +142 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPaymentTotalsStore.java` | Adaptador JPA de totais de pagamento. | +56 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java` | Leitor JPA de detalhes. | +37 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationSummaryReader.java` | Leitor JPA de resumos. | +33 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPurgeStore.java` | Adaptador JPA da porta PurgeStore (011, sem mudança na 015). | +72 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaScreenFraudMarkingWriter.java` | Gravação JPA da marcação de fraude pela tela. | +88 −0 |
| added | `api/src/main/java/com/example/demo/repository/PaymentRecordRepository.java` | Repositório de pagamentos. | +28 −0 |
| added | `api/src/main/java/com/example/demo/repository/PaymentTotalsRepository.java` | Repositório de totais de pagamento. | +38 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Repositório de detalhes pendentes. | +87 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java` | Repositório de resumos pendentes. | +138 −0 |
| added | `api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java` | Serviço da consulta de conta e resumo. | +337 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthTimestampParser.java` | Leitura do timestamp da autorização. | +151 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleLauncher.java` | Lançador dos ciclos de autorização. | +252 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleService.java` | Serviço do ciclo de autorização. | +250 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java` | Normalização dos dados de autorização. | +335 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Decisão de autorização. | +126 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDetailService.java` | Serviço do detalhe da autorização. | +388 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | Serviço do Registro de fraude. | +153 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java` | Porta do Registro de fraude. | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Processamento da autorização em tempo real. | +442 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationReplySender.java` | Porta de envio de respostas. | +35 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestParser.java` | Leitura da solicitação de autorização. | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java` | Arquivo vazio adicionado. | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Arquivo vazio adicionado. | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java` | Formatação da resposta. | +63 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationStoreAccess.java` | Porta de acesso ao armazenamento. | +29 −0 |
| added | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Gravação no Registro de erro. | +119 −0 |
| added | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeLauncher.java` | Lançador do perfil purge; passa também getDebugFlag() ao serviço (015). | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java` | Purge da 011 com o novo run de quatro argumentos e as linhas purge_debug, em INFO, antes de cada leitura e de cada exclusão (015). | +253 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java` | Normalização do evento de fraude. | +245 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java` | Validação do pedido de marcação. | +336 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingService.java` | Serviço de marcação de fraude. | +192 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudRecordWriteException.java` | Exceção de gravação de fraude. | +57 −0 |
| added | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Porta da Master Data. | +53 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsLauncher.java` | Lançador da totalização de pagamentos. | +36 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsService.java` | Totalização de pagamentos. | +147 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsStore.java` | Porta dos totais de pagamento. | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java` | Porta de leitura de detalhes. | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` | Serviço de autorizações pendentes. | +179 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationSummaryReader.java` | Porta de leitura de resumos. | +17 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeParameters.java` | Record com o novo componente debugEnabled, ligado só com "Y" exato (015). | +58 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeStore.java` | Porta de armazenamento do purge. | +47 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnection.java` | Conexão com a fila de requisição. | +24 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnector.java` | Porta do conector da fila. | +26 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueException.java` | Exceção da fila. | +33 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` | Exceção da marcação pela tela. | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java` | Unidade de marcação de fraude pela tela. | +220 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingWriter.java` | Porta de gravação da marcação pela tela. | +43 −0 |
| added | `api/src/main/java/com/example/demo/service/StoreAccessException.java` | Exceção de acesso ao armazenamento. | +33 −0 |
| added | `api/src/main/resources/application-payment-totals.properties` | Perfil da totalização de pagamentos. | +6 −0 |
| added | `api/src/main/resources/application-purge.properties` | Perfil do purge. | +1 −0 |
| modified | `api/src/main/resources/application.properties` | Propriedades das features; inclui authorization.purge.debug-flag= vazia (015). | +64 −1 |
| added | `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql` | Cria as tabelas de autorizações pendentes. | +61 −0 |
| added | `api/src/main/resources/db/migration/V2__Create_error_log_table.sql` | Cria o Registro de erro. | +18 −0 |
| added | `api/src/main/resources/db/migration/V3__Create_authorization_fraud_table.sql` | Cria o Registro de fraude. | +44 −0 |
| added | `api/src/main/resources/db/migration/V4__Create_payment_tables.sql` | Cria as tabelas de pagamento. | +25 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java` | Testes de aceitação da 007. | +834 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ApplicationDefaultContextTest.java` | Teste do contexto padrão. | +39 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Testes de aceitação da 001, com FakePortsConfiguration. | +1533 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationCycleAcceptanceTest.java` | Testes de aceitação da 002. | +1483 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java` | Testes de aceitação da 009. | +1303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java` | Testes de aceitação da 004. | +1178 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | Testes de mensageria. | +384 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java` | Testes da prioridade de motivos. | +772 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java` | Testes de aceitação da 011, com PurgeSupportConfiguration. | +1099 −0 |
| added | `api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java` | Testes de aceitação da 005. | +975 −0 |
| added | `api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java` | Testes de aceitação da 012. | +606 −0 |
| added | `api/src/test/java/com/example/demo/authorization/PurgeExecutionParametersAcceptanceTest.java` | Testes de aceitação AC-1 a AC-9 da 015, com captura de log. | +744 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/CycleCallJournal.java` | Apoio de teste do ciclo. | +126 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationFraudStore.java` | Substituto de teste. | +102 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationReplySender.java` | Substituto de teste. | +83 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java` | Substituto de teste. | +191 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationStoreAccess.java` | Substituto de teste. | +160 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Substituto de teste. | +303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeRequestQueueConnector.java` | Substituto de teste. | +413 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/MutableClock.java` | Relógio ajustável de teste. | +66 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedFraudMarkingStore.java` | Substituto roteirizado de teste. | +129 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPaymentTotalsStore.java` | Substituto roteirizado de teste. | +144 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java` | Substituto roteirizado de teste. | +127 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationSummaryReader.java` | Substituto roteirizado de teste. | +105 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPurgeStore.java` | PurgeStore roteirizado, com falhas por operação. | +279 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedScreenFraudMarkingWriter.java` | Substituto roteirizado de teste. | +165 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Decodificador JWT de teste. | +233 −0 |
| added | `api/src/test/resources/application-test.properties` | Propriedades do perfil test. | +50 −0 |
| added | `publicacao/CRT-0001/certificado.json` | Artefato de publicação gerado. | +7513 −0 |
| added | `publicacao/CRT-0001/dados.json` | Artefato de publicação gerado. | +21234 −0 |
| added | `publicacao/CRT-0001/especificacao.md` | Artefato de publicação gerado. | +1589 −0 |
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
| added | `specs/012-totalizacao-de-pagamentos-por-chave/answers.md` | not described | +15 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/approvals.json` | not described | +55 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/conformance.md` | not described | +34 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/context.md` | not described | +1378 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/contracts.yaml` | not described | +49 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/findings.json` | not described | +75 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/graph.lock` | not described | +28 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/plan.md` | not described | +207 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/request.md` | not described | +1 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/review.json` | not described | +4124 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/review.md` | not described | +481 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/rounds.json` | not described | +53 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/rounds/20261205T223215Z-implement.jsonl` | not described | +9 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T215623Z-specify.jsonl` | not described | +104 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T220434Z-clarify.jsonl` | not described | +161 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T221108Z-enrich.jsonl` | not described | +15 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T221731Z-plan.jsonl` | not described | +209 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T223547Z-implement-T-01.jsonl` | not described | +203 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T224656Z-implement-T-02.jsonl` | not described | +105 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T224657Z-implement-T-04.jsonl` | not described | +47 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T224658Z-implement-T-06.jsonl` | not described | +97 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T225657Z-implement-T-03.jsonl` | not described | +109 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T230226Z-implement-T-05.jsonl` | not described | +154 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T231230Z-implement-code-review.jsonl` | not described | +43 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T232237Z-verify.jsonl` | not described | +39 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/runs/20261205T232330Z-verify.jsonl` | not described | +43 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/spec.md` | not described | +109 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/stories.md` | not described | +115 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/tasks.md` | not described | +66 −0 |
| added | `specs/012-totalizacao-de-pagamentos-por-chave/trace.md` | not described | +21 −0 |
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
| documents | `specs/015-parametros-de-execucao-do-purge-de-autorizacoes/` | The feature's documents (21 files). | +2809 −0 |
