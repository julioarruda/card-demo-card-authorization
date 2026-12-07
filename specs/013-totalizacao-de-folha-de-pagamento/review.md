# The change's review: 013-totalizacao-de-folha-de-pagamento

By pr-reviewer 1.0.0, 2026-12-07T10:04:16+00:00. It informs: it never blocks the delivery.

## Description

Adiciona a totalização de folha de pagamento ao componente `api`. É uma execução em lote, disparada pelo perfil Spring `payroll-totals`. Ela lê os Registros de entrada de folha um a um, em `id` crescente, cada um com seus lançamentos. Para cada chave (PAYMENTKEY de 14 caracteres) grava um resumo com:
- o ID do funcionário (8 primeiros caracteres) e o período (6 últimos);
- o bruto (salário, bônus, hora extra e adicional);
- os impostos (federal, estadual, local e seguridade social);
- as deduções e o líquido;
- as horas, limitadas a 999,99.

Cada lançamento vira um detalhe, na ordem da entrada, numerado a partir de 001. Um tipo fora da tabela estática vira detalhe sem descrição e não entra em nenhum total. A gravação de uma chave substitui por inteiro o resumo e os detalhes anteriores, numa transação por chave. Uma chave com mais de 14 caracteres (F003) ou um registro com mais de 999 lançamentos (F004) é recusado sem interromper a execução. Uma falha de gravação (F002) mantém a chave como estava e a execução segue. Uma falha de leitura (F001) encerra com código 16. Nenhum erro registrado traz a chave, o ID nem os valores (NFR-3).

O diff também traz todo o código das funcionalidades 001 a 012 e a pasta `publicacao/`, porque a base de comparação é anterior a elas. O código próprio da 013 é: `PayrollTotalsService`, `PayrollTotalsStore`, `JpaPayrollTotalsStore`, `PayrollTotalsLauncher`, `PayrollPaymentType`, os DTOs, as entidades e os repositórios `Payroll*`, a migração V5, `application-payroll-totals.properties`, os códigos F001 a F004 de `ErrorLocation`, a linha nova de `DemoApplication` e os testes `PayrollTotalsAcceptanceTest` e `ScriptedPayrollTotalsStore`.

## Vulnerabilities (0)

None found.

## Recommendations (5)

- O PR mistura a 013 com todo o código das funcionalidades 001 a 012, com `publicacao/` (mais de 30 mil linhas) e com os artefatos de `specs/` de todas as funcionalidades. Assim não dá para revisar só o que a 013 muda. Basta refazer a comparação a partir do ramo que já contém a 012: o diff passa a ter só os arquivos `Payroll*`, a V5, o perfil, `ErrorLocation` e `DemoApplication` (`api/src/main/java/com/example/demo/DemoApplication.java`).
- O comentário cita só o purge (011) e a totalização de pagamentos (012), mas a condição já inclui `payroll-totals`. Basta acrescentar a 013 ao comentário para que ele não engane quem procura onde o perfil é tratado (`api/src/main/java/com/example/demo/DemoApplication.java:12`).
- A BR-1 manda usar a chave como está, sem validar o formato. Uma chave com menos de 14 caracteres (por exemplo, com 5) é aceita. Nesse caso o `Math.min` faz o ID e o período se sobreporem (ID = chave inteira, período = chave inteira), e nenhum teste cobre isso. Convém um teste que fixe esse comportamento: hoje ele só aparece lendo o código, e uma refatoração pode quebrá-lo (por exemplo, com `StringIndexOutOfBoundsException`, que derrubaria a execução com código 1) (`api/src/main/java/com/example/demo/service/PayrollTotalsService.java:130`).
- F003 e F004 estão com nível `CRITICAL`, mas a spec os trata como erro de validação de um registro, que não interrompe a execução (BR-9). Com o mesmo nível de F001 (abend), o monitoramento não consegue separar um registro recusado de uma execução abortada. Vale usar o nível de erro/aviso que o projeto usa para validações de dados (`api/src/main/java/com/example/demo/enums/ErrorLocation.java:72`).
- A constante do tipo "adicional" chama-se `ALLOWANCE`, mas o plano e o contrato a chamam de `ADDITIONAL`. Basta alinhar o nome ao plano, ou o plano ao código, para que quem procurar pelo contrato encontre a constante (`api/src/main/java/com/example/demo/enums/PayrollPaymentType.java:15`).

## Files (505)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| modified | `api/pom.xml` | Adiciona spring-jms, jakarta.jms-api e o resource server OAuth2 (funcionalidades anteriores; a 013 não traz dependência nova). | +14 −0 |
| modified | `api/src/main/java/com/example/demo/DemoApplication.java` | Encerra o processo com o código do lançador também no perfil `payroll-totals`. | +7 −1 |
| added | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Substituto em memória da Master Data, com dados fictícios (001/007). | +175 −0 |
| added | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Propriedades `authorization.*` das funcionalidades 001 a 011. | +86 −0 |
| added | `api/src/main/java/com/example/demo/config/ClockConfig.java` | Bean `Clock` do sistema. | +19 −0 |
| modified | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | Cadeia JWT com escopos para as rotas de fraude, resumo e detalhe (005/007/009). | +96 −2 |
| added | `api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java` | Endpoint da consulta de conta e resumo (007). | +43 −0 |
| added | `api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java` | Endpoint do detalhe da autorização (009). | +51 −0 |
| added | `api/src/main/java/com/example/demo/controller/FraudMarkingController.java` | Endpoint de marcação de fraude (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/dto/AccountDto.java` | DTO da conta (001). | +24 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationCycleResultDto.java` | Resultado de um ciclo (002). | +20 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailInteractionDto.java` | Pedido da tela de detalhe (009). | +36 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailScreenDto.java` | Resposta da tela de detalhe (009). | +114 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationRequestDto.java` | Solicitação de autorização separada em campos (001). | +100 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationResponseDto.java` | Resposta de autorização (001). | +42 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java` | Pedido da consulta de resumo (007). | +33 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java` | Resposta da consulta de resumo (007). | +142 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardDto.java` | DTO do cartão (003). | +18 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardXrefDto.java` | Referência cruzada cartão-conta (001). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/CustomerDto.java` | DTO do cliente (001/007). | +38 −0 |
| added | `api/src/main/java/com/example/demo/dto/CycleTriggerDto.java` | Gatilho de ciclo (002). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/FraudMarkingResponseDto.java` | Resposta da marcação de fraude (005). | +52 −0 |
| added | `api/src/main/java/com/example/demo/dto/InboundAuthorizationMessageDto.java` | Mensagem lida da fila (001). | +22 −0 |
| added | `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java` | Evento de fraude normalizado (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/dto/PaymentRecordDto.java` | Registro de pagamento (012). | +29 −0 |
| added | `api/src/main/java/com/example/demo/dto/PayrollDetailDto.java` | Novo: detalhe da folha a gravar (linha, ID, período, tipo, valor, descrição). | +37 −0 |
| added | `api/src/main/java/com/example/demo/dto/PayrollInputEntryDto.java` | Novo: lançamento de entrada (posição, tipo, valor). | +26 −0 |
| added | `api/src/main/java/com/example/demo/dto/PayrollInputRecordDto.java` | Novo: registro de entrada (id, chave, horas regulares e extras). | +31 −0 |
| added | `api/src/main/java/com/example/demo/dto/PayrollSummaryDto.java` | Novo: resumo da folha com totais e horas. | +41 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeDetailDto.java` | Detalhe do purge (011). | +37 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java` | Entidade do registro de fraude (004). | +133 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraudId.java` | Chave composta do registro de fraude (004). | +28 −0 |
| added | `api/src/main/java/com/example/demo/entity/ErrorLog.java` | Entidade do registro de erro. | +75 −0 |
| added | `api/src/main/java/com/example/demo/entity/PaymentRecord.java` | Entidade do registro de pagamento (012). | +46 −0 |
| added | `api/src/main/java/com/example/demo/entity/PaymentTotals.java` | Entidade dos totais de pagamento (012). | +43 −0 |
| added | `api/src/main/java/com/example/demo/entity/PayrollDetail.java` | Novo: entidade JPA de `payroll_detail`. | +65 −0 |
| added | `api/src/main/java/com/example/demo/entity/PayrollDetailId.java` | Novo: chave composta (chave, linha) do detalhe. | +26 −0 |
| added | `api/src/main/java/com/example/demo/entity/PayrollInputEntry.java` | Novo: entidade JPA de `payroll_input_entry`. | +48 −0 |
| added | `api/src/main/java/com/example/demo/entity/PayrollInputEntryId.java` | Novo: chave composta (registro, posição) do lançamento. | +23 −0 |
| added | `api/src/main/java/com/example/demo/entity/PayrollInputRecord.java` | Novo: entidade JPA de `payroll_input_record`. | +42 −0 |
| added | `api/src/main/java/com/example/demo/entity/PayrollSummary.java` | Novo: entidade JPA de `payroll_summary`. | +54 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java` | Entidade do detalhe de autorização pendente. | +135 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java` | Entidade do resumo de autorização pendente. | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/CycleEndReason.java` | Motivos de término do ciclo (002). | +24 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenAction.java` | Ações da tela de detalhe (009). | +57 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenOutcome.java` | Resultados da tela de detalhe (009). | +65 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLevel.java` | Níveis do registro de erro. | +21 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Códigos de erro; a 013 acrescenta F001 a F004. | +102 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java` | Subsistemas do registro de erro. | +23 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingOutcome.java` | Resultados da marcação de fraude (005). | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingRejectionRule.java` | Regras de recusa da marcação (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudRejectionRule.java` | Regras de recusa do evento de fraude (004). | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/MatchStatus.java` | Status de casamento da autorização. | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/PayrollPaymentType.java` | Novo: tabela estática dos nove tipos de pagamento com descrição e categoria. | +61 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Códigos de motivo (001). | +40 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonDescription.java` | Descrições de motivo. | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/ResponseCode.java` | Códigos de resposta (001). | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/StoreAccessObtainResult.java` | Resultado de obtenção de acesso ao repositório. | +12 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenAction.java` | Ações da tela de resumo (007). | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java` | Resultados da tela de resumo (007). | +90 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java` | Envio JMS da resposta (001). | +54 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java` | Arquivo vazio. | +0 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsFraudEventListener.java` | Ouvinte JMS de eventos de fraude (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java` | Conector JMS da fila de requisição (002). | +248 −0 |
| added | `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java` | Repositório do registro de fraude. | +34 −0 |
| added | `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java` | Repositório do registro de erro. | +12 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java` | Adaptador JPA do registro de fraude. | +115 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java` | Adaptador JPA de acesso às autorizações. | +142 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPaymentTotalsStore.java` | Adaptador JPA dos totais de pagamento (012). | +56 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPayrollTotalsStore.java` | Novo: adaptador da porta da folha; lê a entrada e substitui resumo e detalhes, exigindo transação aberta. | +77 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java` | Leitor JPA do detalhe pendente. | +37 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationSummaryReader.java` | Leitor JPA do resumo pendente. | +33 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPurgeStore.java` | Adaptador JPA do purge (011). | +72 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaScreenFraudMarkingWriter.java` | Gravação JPA da marcação pela tela (009). | +88 −0 |
| added | `api/src/main/java/com/example/demo/repository/PaymentRecordRepository.java` | Repositório do registro de pagamento (012). | +28 −0 |
| added | `api/src/main/java/com/example/demo/repository/PaymentTotalsRepository.java` | Repositório dos totais de pagamento (012). | +38 −0 |
| added | `api/src/main/java/com/example/demo/repository/PayrollDetailRepository.java` | Novo: remoção por chave e INSERT nativo do detalhe. | +37 −0 |
| added | `api/src/main/java/com/example/demo/repository/PayrollInputEntryRepository.java` | Novo: lançamentos de um registro em `position` crescente, com limite. | +29 −0 |
| added | `api/src/main/java/com/example/demo/repository/PayrollInputRecordRepository.java` | Novo: próximo registro depois de um `id`. | +28 −0 |
| added | `api/src/main/java/com/example/demo/repository/PayrollSummaryRepository.java` | Novo: remoção por chave e INSERT nativo do resumo. | +33 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Repositório do detalhe pendente. | +87 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java` | Repositório do resumo pendente. | +138 −0 |
| added | `api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java` | Serviço da consulta de resumo (007). | +337 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthTimestampParser.java` | Leitura do timestamp da autorização. | +151 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleLauncher.java` | Lançador de ciclos (002). | +252 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleService.java` | Ciclo de processamento (002). | +250 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java` | Normalização de dados de autorização. | +335 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Decisão de autorização (003). | +126 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDetailService.java` | Serviço da tela de detalhe (009). | +388 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | Registro de fraude (004). | +153 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java` | Porta do registro de fraude. | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Processamento de autorização (001). | +442 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationReplySender.java` | Porta de envio de resposta. | +35 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestParser.java` | Leitura da solicitação (001). | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java` | Arquivo vazio. | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Arquivo vazio. | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java` | Formatação da resposta (001). | +63 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationStoreAccess.java` | Porta de acesso às autorizações. | +29 −0 |
| added | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Gravação no registro de erro. | +119 −0 |
| added | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeLauncher.java` | Lançador do purge (011). | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java` | Purge de autorizações expiradas (011). | +228 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java` | Normalização do evento de fraude (004). | +245 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java` | Validação da marcação de fraude (005). | +336 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingService.java` | Marcação de fraude (005). | +192 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudRecordWriteException.java` | Exceção de gravação de fraude. | +57 −0 |
| added | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Porta da Master Data. | +53 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsLauncher.java` | Lançador da totalização de pagamentos (012). | +36 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsService.java` | Totalização de pagamentos (012). | +147 −0 |
| added | `api/src/main/java/com/example/demo/service/PaymentTotalsStore.java` | Porta dos totais de pagamento (012). | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/PayrollTotalsLauncher.java` | Novo: lançador do perfil `payroll-totals` que expõe o código 0 ou 16. | +36 −0 |
| added | `api/src/main/java/com/example/demo/service/PayrollTotalsService.java` | Novo: a totalização (leitura, recusas F003/F004, cálculo, gravação por chave, F001/F002). | +191 −0 |
| added | `api/src/main/java/com/example/demo/service/PayrollTotalsStore.java` | Novo: porta de leitura e substituição da folha. | +44 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java` | Porta de leitura do detalhe pendente. | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` | Serviço de autorizações pendentes. | +179 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationSummaryReader.java` | Porta de leitura do resumo pendente. | +17 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeParameters.java` | Parâmetros do purge (011). | +51 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeStore.java` | Porta do purge (011). | +47 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnection.java` | Conexão com a fila de requisição. | +24 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnector.java` | Porta do conector de fila. | +26 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueException.java` | Exceção da fila de requisição. | +33 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` | Exceção da marcação pela tela, com `detailOf` reutilizado pela 013. | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java` | Unidade de marcação pela tela (009). | +220 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingWriter.java` | Porta de gravação da marcação pela tela. | +43 −0 |
| added | `api/src/main/java/com/example/demo/service/StoreAccessException.java` | Exceção de acesso ao repositório. | +33 −0 |
| added | `api/src/main/resources/application-payment-totals.properties` | Perfil de lote da 012. | +6 −0 |
| added | `api/src/main/resources/application-payroll-totals.properties` | Novo: perfil sem servidor web e sem log de SQL nem de parâmetros. | +6 −0 |
| added | `api/src/main/resources/application-purge.properties` | Perfil de lote do purge (011). | +1 −0 |
| modified | `api/src/main/resources/application.properties` | Acrescenta as propriedades `authorization.*` e o JWKS (001 a 011). | +62 −1 |
| added | `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql` | Tabelas de autorizações pendentes. | +61 −0 |
| added | `api/src/main/resources/db/migration/V2__Create_error_log_table.sql` | Tabela do registro de erro. | +18 −0 |
| added | `api/src/main/resources/db/migration/V3__Create_authorization_fraud_table.sql` | Tabela do registro de fraude. | +44 −0 |
| added | `api/src/main/resources/db/migration/V4__Create_payment_tables.sql` | Tabelas de pagamento (012). | +25 −0 |
| added | `api/src/main/resources/db/migration/V5__Create_payroll_tables.sql` | Novo: as quatro tabelas da folha (entrada, lançamento, resumo, detalhe). | +52 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java` | Testes de aceitação da 007. | +834 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ApplicationDefaultContextTest.java` | Teste do contexto padrão. | +39 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Testes de aceitação da 001. | +1533 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationCycleAcceptanceTest.java` | Testes de aceitação da 002. | +1483 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java` | Testes de aceitação da 009. | +1303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java` | Testes de aceitação da 004. | +1178 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | Testes da mensageria. | +384 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java` | Testes de prioridade de motivo. | +772 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ExpiredAuthorizationPurgeAcceptanceTest.java` | Testes de aceitação da 011. | +1099 −0 |
| added | `api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java` | Testes de aceitação da 005. | +975 −0 |
| added | `api/src/test/java/com/example/demo/authorization/PaymentTotalsAcceptanceTest.java` | Testes de aceitação da 012. | +606 −0 |
| added | `api/src/test/java/com/example/demo/authorization/PayrollTotalsAcceptanceTest.java` | Novo: testes de aceitação AC-1 a AC-19 da 013. | +979 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/CycleCallJournal.java` | Apoio de teste do ciclo. | +126 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationFraudStore.java` | Substituto de teste. | +102 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationReplySender.java` | Substituto de teste. | +83 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java` | Substituto de teste. | +191 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationStoreAccess.java` | Substituto de teste. | +160 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Substituto de teste. | +303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeRequestQueueConnector.java` | Substituto de teste. | +413 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/MutableClock.java` | Relógio ajustável de teste. | +66 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedFraudMarkingStore.java` | Substituto roteirizável de teste. | +129 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPaymentTotalsStore.java` | Substituto roteirizável da 012. | +144 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPayrollTotalsStore.java` | Novo: substituto `@Primary` da porta da folha que delega ao JPA, falha sob comando e conta chamadas. | +171 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java` | Substituto roteirizável de teste. | +127 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationSummaryReader.java` | Substituto roteirizável de teste. | +105 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPurgeStore.java` | Substituto roteirizável da 011. | +279 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedScreenFraudMarkingWriter.java` | Substituto roteirizável da 009. | +165 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Decodificador JWT de teste. | +233 −0 |
| added | `api/src/test/resources/application-test.properties` | Configuração dos testes. | +50 −0 |
| added | `publicacao/CRT-0001/certificado.json` | Certificado CRT-0001 da especificação publicada. | +7513 −0 |
| added | `publicacao/CRT-0001/dados.json` | Dados da certificação CRT-0001. | +21234 −0 |
| added | `publicacao/CRT-0001/especificacao.md` | Especificação certificada CRT-0001. | +1589 −0 |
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
| documents | `specs/013-totalizacao-de-folha-de-pagamento/` | The feature's documents (25 files). | +3732 −0 |
