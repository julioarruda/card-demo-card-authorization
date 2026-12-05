# The change's review: 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela

By pr-reviewer 1.0.0, 2026-12-05T17:40:01+00:00. It informs: it never blocks the delivery.

## Description

Cria a tela de detalhe de uma autorização pendente e permite marcar ou desmarcar fraude por ela, como fazia a tela CPVD do legado. O usuário vê só a data (MM/DD/AA), o status A (verde) ou D (vermelho), o motivo com a descrição em português ("DESCONHECIDO" para códigos fora da tabela), o valor aprovado, a validade do cartão e o status de fraude com a data do relato. Enter relê a autorização, PF8 passa para a próxima da mesma conta, PF3 volta à lista e as outras teclas mostram "Tecla inválida.". PF5 decide pelo status gravado: se está em branco, reporta a fraude (F); se está F ou R, remove (R). O Registro de fraude é criado ou atualizado pelas mesmas regras da funcionalidade 005, e o Detalhe é gravado na mesma transação. Se algo falha, tudo é desfeito, aparece uma mensagem e fica um único erro crítico (W003) no Registro de erro. No `api`, a operação nova é `POST /api/authorization-detail/interactions`. Ela exige o escopo `account-authorization-summary`, e PF5 exige também `fraud-marking`. No `web`, a página nova é `/authorization-detail`. Observação: o diff também traz como "added" todo o código das funcionalidades 001 a 007 (mensageria, ciclo, registro de fraude, consulta de conta) e a pasta `publicacao/`. A revisão se concentrou no que é da 009.

## Vulnerabilities (1)

- **medium** · Dois F5 seguidos (ou uma tela desatualizada) reportam e logo removem a fraude (`web/src/app/authorization-detail/page.tsx:159`)
  PF5 é um alternador sem estado esperado: o `api` decide a ação pelo `auth_fraud` gravado (em branco → F; F ou R → R). Na tela, `event.repeat` só ignora a tecla mantida pressionada. Duas pressões distintas de F5 enquanto a primeira chamada está em andamento geram duas requisições. A primeira reporta a fraude (F, Registro Y), a segunda a remove (R, Registro N). Como uma fraude removida não volta a ser reportada pela tela (BR-7), a autorização fica sem suspeita sem que o analista tenha querido isso. A resposta da primeira chamada é descartada por `lastRequest`, então o usuário só vê o R final. O mesmo acontece com dois analistas olhando a mesma autorização: o segundo, com a tela em branco desatualizada, remove a fraude que o primeiro acabou de reportar.
  *Fix:* Na página, bloqueie novas interações (pelo menos PF5) enquanto houver uma chamada em andamento, com uma flag `pending` em `useRef` verificada no `onKeyDown`. No `api`, considere aceitar no pedido o `fraud_status` exibido e recusar PF5 quando ele diferir do gravado (lido com o bloqueio em `ScreenFraudMarkingUnit`). Nesse caso, devolva os dados atuais com uma mensagem, sem gravar.

## Recommendations (6)

- Os dois tokens de permissão estão repetidos: `FRAUD_MARKING_AUTHORITY = "SCOPE_fraud-marking"` no controller e `"SCOPE_" + FRAUD_MARKING_SCOPE` em `SecurityConfig`. Se o escopo for renomeado em um só desses lugares, PF5 passa a recusar todos em silêncio, ou a 005 diverge da 009. Use uma única constante compartilhada (`api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java:31`).
- Falta um teste de PF8 entre duas autorizações da mesma conta no mesmo dia, com horas diferentes (e com a mesma hora até o segundo, mudando só os milissegundos). Esse é o ramo `authorization_date = :d and authorization_time < :t` do `findNext`. Os testes atuais usam autorizações de dias diferentes (260315 e 260314) (`api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java:40`).
- Em `toggleFraud`, `toView(marked.get())` é chamado fora do try, depois do commit. Uma exceção ali, como a `ArithmeticException` de `setScale(2, UNNECESSARY)` em `money()`, sairia de `interact` como 500 genérico, com a marcação já gravada e sem W003. Isso contradiz o contrato descrito no Javadoc ("Nenhuma exceção sai de interact"). Monte a visão dentro do bloco protegido, ou garanta que `money` nunca lance exceção (`api/src/main/java/com/example/demo/service/AuthorizationDetailService.java:232`).
- Há três arquivos Java vazios (0 linhas) no diff: `JmsAuthorizationRequestQueue.java`, `AuthorizationRequestQueue.java` e `AuthorizationRequestReceiver.java`. Remova-os ou complete-os; arquivos vazios no pacote confundem quem mantém o código (`api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java`).
- O PR inclui como "added" todo o código e todos os `specs/` das funcionalidades 001 a 007, além de `publicacao/CRT-0001` (cerca de 30 mil linhas). Isso torna a revisão da 009 difícil. Confirme a base do branch ou separe esses artefatos, para que o merge mostre só o que esta funcionalidade muda (`publicacao/CRT-0001/dados.json`).
- `isBlank` existe em duas versões com semânticas diferentes. A de `AuthorizationDetailService` aceita low-values (`\u0000`); a de `ScreenFraudMarkingUnit` usa `String.isBlank`, que não trata `\u0000` como branco. Um `auth_fraud` gravado como low-value faria PF5 remover em vez de reportar. Centralize a regra de "em branco" do legado num único lugar (`api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java:203`).

## Files (358)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| modified | `api/pom.xml` | Adiciona spring-jms, jakarta.jms-api e o resource server OAuth2 (de funcionalidades anteriores). | +14 −0 |
| added | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Substituto em memória do cadastro de conta, cartão e cliente, com dados fictícios (001/007). | +175 −0 |
| added | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Propriedades `authorization.*`, agora com `pendingAuthorizationListUrl` para PF3 e para a abertura sem seleção. | +64 −0 |
| added | `api/src/main/java/com/example/demo/config/ClockConfig.java` | Bean `Clock` do sistema, usado para a data de relato da fraude. | +19 −0 |
| modified | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | Configura o resource server JWT e exige `SCOPE_account-authorization-summary` em `/api/authorization-detail/**`; nessa rota, 401 e 403 respondem no formato da tela. | +94 −2 |
| added | `api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java` | Endpoint da consulta de conta e resumo (007). | +43 −0 |
| added | `api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java` | Novo endpoint do detalhe: informa ao serviço se o chamador tem `SCOPE_fraud-marking` e devolve o status HTTP do resultado. | +51 −0 |
| added | `api/src/main/java/com/example/demo/controller/FraudMarkingController.java` | Endpoint de marcação de fraude da Gestão de fraude (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/dto/AccountDto.java` | DTO de conta (001). | +24 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationCycleResultDto.java` | Resultado do ciclo de processamento (002). | +20 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailInteractionDto.java` | Pedido tolerante do detalhe (ação, conta e chave, todos como texto). | +36 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailScreenDto.java` | Resposta no formato da tela: mensagem, seleção, navegação, `keep_display` e a visão formatada da autorização. | +114 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationRequestDto.java` | Solicitação de autorização em 18 campos (001). | +100 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationResponseDto.java` | Resposta de autorização (001). | +42 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java` | Pedido da consulta de resumo (007). | +33 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java` | Resposta da consulta de resumo (007). | +142 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardDto.java` | DTO de cartão (003). | +18 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardXrefDto.java` | DTO da referência cruzada cartão-conta (001). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/CustomerDto.java` | DTO de cliente com nome, endereço e telefone (001/007). | +38 −0 |
| added | `api/src/main/java/com/example/demo/dto/CycleTriggerDto.java` | Gatilho do ciclo (002). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/FraudMarkingResponseDto.java` | Resposta da marcação de fraude (005). | +52 −0 |
| added | `api/src/main/java/com/example/demo/dto/InboundAuthorizationMessageDto.java` | Mensagem de entrada da fila (001). | +22 −0 |
| added | `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java` | Evento de fraude normalizado (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java` | Entidade do Registro de fraude (004). | +133 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraudId.java` | Chave composta do Registro de fraude (004). | +28 −0 |
| added | `api/src/main/java/com/example/demo/entity/ErrorLog.java` | Entidade do Registro de erro. | +75 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java` | Entidade do Detalhe de autorização pendente (001). | +135 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java` | Entidade do Resumo de autorizações pendentes (001). | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/CycleEndReason.java` | Motivos de fim de ciclo (002). | +24 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenAction.java` | Teclas do detalhe (ENTER, PF1 a PF12); texto desconhecido vira tecla inválida. | +57 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenOutcome.java` | Resultados do detalhe, cada um com status HTTP, `error_code`, mensagem e `keep_display`. | +65 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLevel.java` | Níveis do Registro de erro. | +20 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Locais de erro, incluindo os novos W001 a W003 da 009. | +81 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java` | Subsistemas do Registro de erro. | +23 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingOutcome.java` | Resultados da marcação da 005. | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingRejectionRule.java` | Regras de recusa da 005. | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudRejectionRule.java` | Regras de recusa do evento de fraude (004). | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/MatchStatus.java` | Status de correspondência. | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Códigos de motivo (001). | +40 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonDescription.java` | Tabela de descrições dos motivos de BR-3, com "DESCONHECIDO" para códigos fora dela. | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/ResponseCode.java` | Códigos de resposta (001). | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/StoreAccessObtainResult.java` | Resultado do acesso ao armazenamento (001). | +12 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenAction.java` | Teclas da consulta de resumo (007). | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java` | Resultados da consulta de resumo (007). | +90 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java` | Envio JMS das respostas de autorização (001). | +54 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsFraudEventListener.java` | Leitor JMS dos eventos de fraude (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java` | Conector JMS da fila de requisição (002). | +248 −0 |
| added | `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java` | Repositório do Registro de fraude, com `updateFraudIndicator`. | +34 −0 |
| added | `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java` | Repositório do Registro de erro. | +12 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java` | Adaptador de gravação do Registro de fraude (004/005). | +115 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java` | Adaptador de acesso ao armazenamento de autorizações (001). | +142 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java` | Adaptador somente leitura do Detalhe (selecionado e próximo). | +37 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationSummaryReader.java` | Adaptador de leitura do Resumo (007). | +33 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaScreenFraudMarkingWriter.java` | Adaptador `MANDATORY` das gravações de PF5: busca com bloqueio, persist+flush e updates que exigem exatamente uma linha. | +88 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Novas consultas `findSelected`, `findNext` (SQL nativo com LIMIT 1) e `findSelectedForUpdate` (PESSIMISTIC_WRITE). | +55 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java` | Repositório do Resumo (001). | +112 −0 |
| added | `api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java` | Serviço da consulta de conta e resumo (007). | +337 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthTimestampParser.java` | Montagem do timestamp da autorização (004/005). | +151 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleLauncher.java` | Lançador de ciclos (002). | +252 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleService.java` | Ciclo de processamento (002). | +250 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java` | Normalização de dados de autorização. | +335 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Decisão de autorização (003). | +126 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDetailService.java` | Orquestra a interação do detalhe: valida a seleção, lê, formata, navega, chama a unidade de PF5 e registra W001 a W003. | +388 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | Gravação do Registro de fraude, com `toRecord` (004). | +153 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java` | Porta do Registro de fraude (004). | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Processamento da autorização (001). | +442 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationReplySender.java` | Porta de envio de resposta (001). | +35 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestParser.java` | Parser da solicitação (001). | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java` | Formatação da resposta (001). | +63 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationStoreAccess.java` | Porta de acesso ao armazenamento (001). | +29 −0 |
| added | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Gravação do Registro de erro em transação própria. | +118 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java` | Normalização do evento de fraude (004). | +245 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java` | Validador do pedido de marcação (005), reaproveitado em PF5. | +336 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingService.java` | Serviço de marcação de fraude (005). | +192 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudRecordWriteException.java` | Exceção de gravação do Registro de fraude (005). | +57 −0 |
| added | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Porta do cadastro de conta, cartão e cliente. | +53 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java` | Nova porta de leitura do Detalhe (`findSelected`, `findNext`). | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` | Registro das autorizações pendentes (001). | +179 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationSummaryReader.java` | Porta de leitura do Resumo (007). | +17 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnection.java` | Conexão com a fila (002). | +24 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnector.java` | Porta do conector da fila (002). | +26 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueException.java` | Exceção da fila (002). | +33 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` | Falha da unidade de PF5, com a operação e um detalhe técnico sem mensagem e sem número de cartão. | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java` | Transação de PF5: bloqueia o Detalhe, decide F/R, monta o registro pela 005, cria ou atualiza o Registro de fraude e grava o Detalhe. | +220 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingWriter.java` | Nova porta de gravação de PF5. | +43 −0 |
| added | `api/src/main/java/com/example/demo/service/StoreAccessException.java` | Exceção de acesso ao armazenamento (001). | +33 −0 |
| modified | `api/src/main/resources/application.properties` | Configuração da aplicação, incluindo `authorization.pending-authorization-list-url`. | +51 −1 |
| added | `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql` | Tabelas de Resumo e Detalhe (001). | +61 −0 |
| added | `api/src/main/resources/db/migration/V2__Create_error_log_table.sql` | Tabela do Registro de erro. | +18 −0 |
| added | `api/src/main/resources/db/migration/V3__Create_authorization_fraud_table.sql` | Tabela do Registro de fraude (004). | +44 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java` | Testes de aceitação da 007. | +834 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ApplicationDefaultContextTest.java` | Teste de subida do contexto padrão. | +39 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Testes de aceitação da 001. | +1533 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationCycleAcceptanceTest.java` | Testes de aceitação da 002. | +1483 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java` | Testes de aceitação AC-1 a AC-24 da 009. | +1303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java` | Testes de aceitação da 004. | +1178 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | Testes de mensageria. | +384 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java` | Testes de prioridade de motivos (003). | +772 −0 |
| added | `api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java` | Testes de aceitação da 005. | +975 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/CycleCallJournal.java` | Apoio de teste do ciclo. | +126 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationFraudStore.java` | Substituto de teste do Registro de fraude. | +102 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationReplySender.java` | Substituto de teste do envio de resposta. | +83 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java` | Substituto de teste da fila. | +191 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationStoreAccess.java` | Substituto de teste do armazenamento. | +160 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Substituto de teste do cadastro. | +303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeRequestQueueConnector.java` | Substituto de teste do conector. | +413 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/MutableClock.java` | Relógio ajustável para os testes. | +66 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedFraudMarkingStore.java` | Substituto com falhas programadas da 005. | +129 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java` | Substituto da leitura do Detalhe, que conta as leituras e falha quando o teste manda. | +127 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationSummaryReader.java` | Substituto da leitura do Resumo (007). | +105 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedScreenFraudMarkingWriter.java` | Substituto das gravações de PF5, que falha dentro da transação quando o teste manda. | +165 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Tokens fictícios, incluindo o novo com os escopos de consulta e de marcação de fraude. | +233 −0 |
| added | `api/src/test/resources/application-test.properties` | Configuração do perfil de teste. | +50 −0 |
| added | `publicacao/CRT-0001/certificado.json` | Certificado de publicação CRT-0001 (artefato da plataforma). | +7513 −0 |
| added | `publicacao/CRT-0001/dados.json` | Dados dos gates do certificado CRT-0001. | +21234 −0 |
| added | `publicacao/CRT-0001/especificacao.md` | Especificação publicada no certificado CRT-0001. | +1589 −0 |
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
| added | `web/src/app/api/authorization-detail/interactions/route.ts` | Rota Next.js que repassa a interação e o token ao `api`. | +24 −0 |
| added | `web/src/app/api/authorization-summary/interactions/route.ts` | not described | +24 −0 |
| added | `web/src/app/authorization-detail/page.tsx` | Tela do detalhe: captura Enter e F1 a F12, mostra os campos e a cor do status e navega quando o `api` manda. | +257 −0 |
| added | `web/src/app/authorization-summary/page.tsx` | not described | +293 −0 |
| added | `web/src/app/menu/page.tsx` | not described | +29 −0 |
| added | `web/src/lib/auth-middleware.ts` | not described | +49 −0 |
| added | `web/src/services/authorizationDetailService.ts` | Cliente `interact(action, accountId, authorizationKey)` que não lança erro nos status esperados. | +50 −0 |
| added | `web/src/services/authorizationSummaryService.ts` | not described | +42 −0 |
| added | `web/src/types/authorization-detail.ts` | Tipos do pedido e da resposta do detalhe. | +79 −0 |
| added | `web/src/types/authorization-summary.ts` | not described | +94 −0 |
| documents | `specs/009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela/` | The feature's documents (31 files). | +4707 −0 |
