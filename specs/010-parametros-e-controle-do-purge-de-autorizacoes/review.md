# The change's review: 010-parametros-e-controle-do-purge-de-autorizacoes

By pr-reviewer 1.0.0, 2026-12-05T19:54:37+00:00. It informs: it never blocks the delivery.

## Description

Cria o purge de autorizações expiradas como lote no jar da `api`, com os parâmetros e o controle de execução do legado CBPAUP0C. A execução lê uma única vez quatro propriedades de texto: `authorization.purge-expiry-days`, `purge-checkpoint-frequency`, `purge-checkpoint-display-frequency` e `purge-debug`. O `PurgeParametersResolver` troca qualquer valor ausente ou inválido pelo padrão (5, 5, 10 e debug desligado), sem mensagem. A data de referência é capturada no início. O serviço percorre os resumos e seus detalhes um a um e mantém os contadores. Com debug "Y", mostra rastreio antes de cada leitura e de cada expurgo. A cada N resumos, confirma a transação e grava o checkpoint "RMAD" + 4 dígitos (depois de 9999 volta a 0000) na tabela nova `purge_checkpoint`. A cada M checkpoints, mostra a mensagem de sucesso. Diante de falha de checkpoint ou de status inesperado do banco, mostra o diagnóstico e "CBPAUP0C ABENDING ...", desfaz o trabalho não confirmado e termina com 16. O fim normal confirma tudo e termina com 0. A linha que sobra em `purge_checkpoint` faz a execução seguinte retomar sozinha. A avaliação da expiração e o expurgo ficam atrás da porta `PendingAuthorizationPurgeRule`, cuja implementação padrão não expurga nada, porque são de outra funcionalidade (DEC-0184). O `PurgeRunner` só existe com `authorization.purge-run=true` e encerra o processo com o código da execução. Atenção: o diff também traz o código e os specs das features 001 a 009 e a pasta `publicacao/CRT-0001`.

## Vulnerabilities (2)

- **medium** · Nada impede duas execuções simultâneas do purge (`api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationPurgeStore.java:77`)
  Basta o agendador repetir o lote, ou um operador iniciá-lo por engano, para duas execuções rodarem ao mesmo tempo. As duas leem o mesmo ponto de retomada em `purge_checkpoint`, percorrem os mesmos resumos e apagam e regravam a única linha da tabela (`deleteAllRows` + persist). Resultado: uma sobrescreve o checkpoint da outra, o que tira o sentido da retomada (AC-20), ou as duas colidem na PK `RMAD0000` e uma termina com 16. Quando a regra de expurgo de outra funcionalidade for entregue, as duas podem marcar ou arquivar os mesmos detalhes e ajustar duas vezes os totais monetários do resumo.
  *Fix:* Garantir exclusão mútua no início da execução, em `start()`. Uma opção é usar um lock pessimista ou `SELECT ... FOR UPDATE` numa linha de controle fixa (por exemplo, uma linha sentinela em `purge_checkpoint` ou uma tabela `purge_lock`) mantido entre os checkpoints. Outra é um advisory lock do PostgreSQL (`pg_try_advisory_lock`). Se o lock não for obtido, a execução deve terminar com 16 e um diagnóstico claro. Acrescentar um teste com duas execuções concorrentes.
- **low** · A API pode virar o lote do purge e encerrar sozinha por uma variável de ambiente (`api/src/main/java/com/example/demo/service/PurgeRunner.java:16`)
  O purge roda no mesmo jar da API e é ligado só por `authorization.purge-run=true`, que também vem de `AUTHORIZATION_PURGE_RUN`. Se essa variável vazar para o ambiente da API (por exemplo, num ConfigMap ou num .env compartilhado com o agendador), cada instância da API executa o purge ao subir e depois chama `System.exit`. O serviço online fica indisponível e várias execuções rodam em paralelo.
  *Fix:* Separar o modo lote por um perfil Spring dedicado (por exemplo, `@Profile("purge")` junto com a propriedade) ou exigir `spring.main.web-application-type=none` para criar o `PurgeRunner`, recusando a execução quando o servidor web estiver ativo. Documentar que a variável não deve existir no ambiente da API.

## Recommendations (6)

- O PR não traz só a feature 010. Ele inclui todo o código das features 001 a 009 (dependências JMS e OAuth2 no `pom.xml`, `SecurityConfig`, controladores, migrações V1 a V3), os specs dessas features e `publicacao/CRT-0001` (cerca de 30 mil linhas de JSON). Antes de aprovar, vale confirmar a branch base, ou separar o que já foi revisado, para que a revisão da 010 não se perca no volume (`api/pom.xml`).
- Três arquivos Java foram adicionados vazios (0 linhas): `JmsAuthorizationRequestQueue.java`, `AuthorizationRequestQueue.java` e `AuthorizationRequestReceiver.java`. Parecem sobras de uma refatoração e devem ser removidos (`api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java`).
- Falta um teste de integração de `JpaPendingAuthorizationPurgeStore` com o banco real (H2/Flyway). Os testes de aceitação usam o `ScriptedPendingAuthorizationPurgeStore`, então não se verifica de verdade que `writeCheckpoint` confirma o trabalho, que `abort()` desfaz só o que veio depois do último commit nem que `start()` retoma pela linha de `purge_checkpoint` (AC-15, AC-20). O mapeamento de exceções para `UNAVAILABLE`/`FAILED` com SQLState também fica sem teste (`api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationPurgeStore.java:133`).
- Em `writeCheckpoint`, uma falha em `entityManager.clear()` ou em `beginWork()` depois de um commit bem-sucedido devolve falha. A execução então termina com 16 e "CHKP FAILED", embora o checkpoint esteja gravado e confirmado. Como o serviço só avança o contador quando recebe SUCCESS, o diagnóstico diz que o checkpoint falhou quando ele de fato ficou gravado. Vale distinguir esse caso na mensagem ou cobri-lo com um teste que documente o comportamento (`api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationPurgeStore.java:152`).
- `PurgeParametersDto` guarda o debug como `String` com setter público (`@Data`), enquanto o plano o define como booleano. Qualquer texto pode ser gravado depois da resolução, e `isDebug()` só aceita "Y". Tornar o DTO imutável (sem `@Data`/setters) garante que os parâmetros efetivos não mudam durante a execução (BR-1) (`api/src/main/java/com/example/demo/dto/PurgeParametersDto.java:25`).
- Os formatos `[0-9]{1,2}` e `[0-9]{1,5}` são compilados a cada chamada por `String.matches`. Declará-los como `Pattern` estáticos com nome (`EXPIRY_DAYS_FORMAT`, `FREQUENCY_FORMAT`) deixa claro o limite de dígitos de BR-2 a BR-4 e evita repetir os literais (`api/src/main/java/com/example/demo/service/PurgeParametersResolver.java:35`).

## Files (421)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| modified | `api/pom.xml` | Adiciona `spring-jms`, `jakarta.jms-api` e `spring-boot-starter-oauth2-resource-server` (features 002, 004 e 005, não da 010). | +14 −0 |
| added | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Substituto em memória, com dados fictícios, dos dados mestres de conta, cartão e cliente (001/007). | +175 −0 |
| added | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Propriedades `authorization.*`; a 010 acrescenta os quatro parâmetros do purge como texto e `purgeRun`. | +82 −0 |
| added | `api/src/main/java/com/example/demo/config/ClockConfig.java` | Bean `Clock` do sistema, reutilizado pelo purge para a data de referência. | +19 −0 |
| modified | `api/src/main/java/com/example/demo/config/SecurityConfig.java` | Cadeia de segurança com JWT e escopos para marcação de fraude, consulta de resumo e detalhe (005/007/009). | +94 −2 |
| added | `api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java` | Endpoint da consulta de conta e resumo de autorizações (007). | +43 −0 |
| added | `api/src/main/java/com/example/demo/controller/AuthorizationDetailController.java` | Endpoint do detalhe da autorização e da marcação de fraude pela tela (009). | +51 −0 |
| added | `api/src/main/java/com/example/demo/controller/FraudMarkingController.java` | Endpoint de marcação e remoção de fraude (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/dto/AccountDto.java` | DTO da conta (001). | +24 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationCycleResultDto.java` | Resultado de um ciclo de processamento (002). | +20 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailInteractionDto.java` | Pedido da interação do detalhe (009). | +36 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationDetailScreenDto.java` | Forma da tela de detalhe (009). | +114 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationRequestDto.java` | Solicitação de autorização separada em 18 campos (001). | +100 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationResponseDto.java` | Resposta de autorização (001). | +42 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java` | Pedido da interação da consulta de resumo (007). | +33 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java` | Forma da tela da consulta de resumo (007). | +142 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardDto.java` | DTO do cartão (003). | +18 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardXrefDto.java` | Referência cruzada cartão-conta (001). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/CustomerDto.java` | DTO do cliente, com nome, endereço e telefone (001/007). | +38 −0 |
| added | `api/src/main/java/com/example/demo/dto/CycleTriggerDto.java` | Gatilho de ciclo (002). | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/FraudMarkingResponseDto.java` | Resposta da marcação de fraude (005). | +52 −0 |
| added | `api/src/main/java/com/example/demo/dto/InboundAuthorizationMessageDto.java` | Mensagem de autorização lida da fila (001). | +22 −0 |
| added | `api/src/main/java/com/example/demo/dto/NormalizedFraudEventDto.java` | Evento de fraude normalizado (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeCountersDto.java` | Contadores da execução do purge (ENT-3). | +37 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeParametersDto.java` | Parâmetros efetivos do purge, com debug Y/N e `isDebug()`. | +38 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeRunContextDto.java` | Dias de expiração e data de referência entregues à regra, com `exceedsExpiry`. | +35 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeRunMessageDto.java` | Mensagem da execução (tipo, texto, conta, código, contagem). | +32 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeRunResultDto.java` | Resultado da execução: código de término, parâmetros, data e contadores. | +26 −0 |
| added | `api/src/main/java/com/example/demo/dto/PurgeStoreResultDto.java` | Resultado de uma operação de banco do purge (status, código, registro). | +28 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraud.java` | Entidade do registro de fraude (004). | +133 −0 |
| added | `api/src/main/java/com/example/demo/entity/AuthorizationFraudId.java` | Chave composta do registro de fraude (004). | +28 −0 |
| added | `api/src/main/java/com/example/demo/entity/ErrorLog.java` | Entidade do registro de erros (001). | +75 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java` | Entidade do detalhe de autorização pendente, lida pelo purge. | +135 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java` | Entidade do resumo de autorizações pendentes, lida pelo purge. | +54 −0 |
| added | `api/src/main/java/com/example/demo/entity/PurgeCheckpoint.java` | Entidade do checkpoint do purge (ENT-2). | +39 −0 |
| added | `api/src/main/java/com/example/demo/enums/CycleEndReason.java` | Motivos de término do ciclo (002). | +24 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenAction.java` | Teclas da tela de detalhe (009). | +57 −0 |
| added | `api/src/main/java/com/example/demo/enums/DetailScreenOutcome.java` | Resultados da tela de detalhe e seus status HTTP (009). | +65 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLevel.java` | Níveis do registro de erro (001). | +20 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Locais do registro de erro (001). | +81 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java` | Subsistemas do registro de erro (001). | +23 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingOutcome.java` | Resultados da marcação de fraude (005). | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudMarkingRejectionRule.java` | Regras de rejeição da marcação de fraude (005). | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/FraudRejectionRule.java` | Regras de rejeição do evento de fraude (004). | +43 −0 |
| added | `api/src/main/java/com/example/demo/enums/MatchStatus.java` | Status de correspondência da autorização (001). | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/PurgeMessageType.java` | Tipos de mensagem do purge: TRACE, CHECKPOINT_SUCCESS, ERROR. | +15 −0 |
| added | `api/src/main/java/com/example/demo/enums/PurgeStoreStatus.java` | Status das operações de banco do purge. | +27 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Códigos de motivo da decisão (001). | +40 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonDescription.java` | Descrições dos motivos para a tela (009). | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/ResponseCode.java` | Códigos de resposta da autorização (001). | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/StoreAccessObtainResult.java` | Resultado da obtenção de acesso ao banco (002). | +12 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenAction.java` | Teclas da consulta de resumo (007). | +52 −0 |
| added | `api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java` | Resultados da consulta de resumo (007). | +90 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java` | Envio JMS da resposta de autorização (001). | +54 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsFraudEventListener.java` | Ouvinte JMS dos eventos de fraude (004). | +96 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java` | Conector JMS da fila de requisição (002). | +248 −0 |
| added | `api/src/main/java/com/example/demo/repository/AuthorizationFraudRepository.java` | Repositório do registro de fraude (004). | +34 −0 |
| added | `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java` | Repositório do registro de erro (001). | +12 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationFraudStore.java` | Gravação JPA do registro de fraude (004). | +115 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java` | Acesso JPA ao banco de autorizações do ciclo (002). | +142 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java` | Leitor JPA de detalhes (009). | +37 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationPurgeStore.java` | Implementação JPA da porta do purge: leitura por chave crescente, transação de trabalho manual, checkpoint, finish e abort. | +272 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationSummaryReader.java` | Leitor JPA de resumos (007). | +33 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaScreenFraudMarkingWriter.java` | Gravação JPA da marcação de fraude pela tela (009). | +88 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Repositório de detalhes pendentes. | +55 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java` | Repositório de resumos pendentes. | +112 −0 |
| added | `api/src/main/java/com/example/demo/repository/PurgeCheckpointRepository.java` | Repositório do checkpoint: lê a conta de retomada e apaga as linhas. | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java` | Serviço da consulta de conta e resumo (007). | +337 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthTimestampParser.java` | Conversão do timestamp da autorização (004). | +151 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleLauncher.java` | Lançador de ciclos pelo gatilho da fila (002). | +252 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleService.java` | Ciclo de processamento de requisições (002). | +250 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDataNormalizer.java` | Normalização dos dados de autorização (003). | +335 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Decisão de aprovar ou recusar (001/003). | +126 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDetailService.java` | Serviço do detalhe e marcação de fraude pela tela (009). | +388 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudService.java` | Registro de autorização com indicadores de fraude (004). | +153 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationFraudStore.java` | Porta da gravação de fraude (004). | +32 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Processamento de uma solicitação de autorização (001). | +442 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationPurgeService.java` | Uma execução do purge: parâmetros, data de referência, laço de resumos e detalhes, rastreio, checkpoints, mensagens e término 0/16. | +229 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationReplySender.java` | Porta do envio de resposta (001). | +35 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestParser.java` | Leitura da solicitação delimitada por vírgulas (001). | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Arquivo vazio (0 linhas). | +0 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java` | Formatação da resposta (001). | +63 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationStoreAccess.java` | Porta de acesso ao banco do ciclo (002). | +29 −0 |
| added | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Gravação do registro de erro (001). | +118 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudEventNormalizer.java` | Normalização do evento de fraude (004). | +245 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingRequestValidator.java` | Validação do pedido de marcação de fraude (005). | +336 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudMarkingService.java` | Serviço de marcação e remoção de fraude (005). | +192 −0 |
| added | `api/src/main/java/com/example/demo/service/FraudRecordWriteException.java` | Exceção da gravação de fraude (005). | +57 −0 |
| added | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Porta dos dados mestres (001). | +53 −0 |
| added | `api/src/main/java/com/example/demo/service/NoPendingAuthorizationPurgeRule.java` | Regra padrão do purge que não expurga nada (DEC-0184). | +39 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java` | Porta de leitura de detalhes (009). | +41 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationPurgeRule.java` | Porta da regra de expiração e expurgo, de outra funcionalidade. | +50 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationPurgeStore.java` | Porta das operações de banco e da unidade de trabalho do purge. | +61 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` | Gravação do resumo e detalhe pendentes (001/003). | +179 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationSummaryReader.java` | Porta de leitura de resumos (007). | +17 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeParametersResolver.java` | Converte os valores brutos nos parâmetros efetivos com os padrões 5/5/10/N. | +49 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeRunLog.java` | Porta das mensagens da execução do purge. | +18 −0 |
| added | `api/src/main/java/com/example/demo/service/PurgeRunner.java` | `ApplicationRunner` condicional a `authorization.purge-run=true`; roda o purge e sai com o código. | +40 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnection.java` | Porta da conexão à fila (002). | +24 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnector.java` | Porta do conector da fila (002). | +26 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueException.java` | Exceção da fila de requisição (002). | +33 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingException.java` | Exceção da marcação de fraude pela tela (009). | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingUnit.java` | Unidade de trabalho da marcação pela tela (009). | +220 −0 |
| added | `api/src/main/java/com/example/demo/service/ScreenFraudMarkingWriter.java` | Porta de gravação da marcação pela tela (009). | +43 −0 |
| added | `api/src/main/java/com/example/demo/service/Slf4jPurgeRunLog.java` | Escreve as mensagens do purge no log (ERROR em `error`, as demais em `info`). | +25 −0 |
| added | `api/src/main/java/com/example/demo/service/StoreAccessException.java` | Exceção de acesso ao banco (002). | +33 −0 |
| modified | `api/src/main/resources/application.properties` | Configuração das features; a 010 acrescenta as propriedades `authorization.purge-*` vazias e `purge-run=false`. | +65 −1 |
| added | `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql` | Tabelas de resumo e detalhe pendentes (001). | +61 −0 |
| added | `api/src/main/resources/db/migration/V2__Create_error_log_table.sql` | Tabela do registro de erro (001). | +18 −0 |
| added | `api/src/main/resources/db/migration/V3__Create_authorization_fraud_table.sql` | Tabela do registro de fraude (004). | +44 −0 |
| added | `api/src/main/resources/db/migration/V4__Create_purge_checkpoint_table.sql` | Cria a tabela `purge_checkpoint` (checkpoint_id, last_account_id, written_at). | +14 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java` | Testes de aceitação da 007. | +834 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ApplicationDefaultContextTest.java` | Teste de subida do contexto padrão. | +39 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Testes de aceitação da 001. | +1533 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationCycleAcceptanceTest.java` | Testes de aceitação da 002. | +1483 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationDetailAcceptanceTest.java` | Testes de aceitação da 009. | +1303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationFraudRecordAcceptanceTest.java` | Testes de aceitação da 004. | +1178 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | Testes da mensageria JMS. | +384 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationPurgeControlAcceptanceTest.java` | Testes de aceitação AC-1 a AC-32 da 010. | +1478 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java` | Testes de aceitação da prioridade de motivos (003). | +772 −0 |
| added | `api/src/test/java/com/example/demo/authorization/FraudMarkingAcceptanceTest.java` | Testes de aceitação da 005. | +975 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/CycleCallJournal.java` | Diário de chamadas do ciclo (002). | +126 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationFraudStore.java` | Substituto da gravação de fraude. | +102 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationReplySender.java` | Substituto do envio de resposta. | +83 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java` | Substituto da fila de requisição. | +191 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationStoreAccess.java` | Substituto do acesso ao banco do ciclo. | +160 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Substituto dos dados mestres. | +303 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeRequestQueueConnector.java` | Substituto do conector da fila. | +413 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/MutableClock.java` | Relógio ajustável dos testes. | +66 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/PurgeCallJournal.java` | Diário ordenado das chamadas do purge. | +96 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/RecordingPendingAuthorizationPurgeRule.java` | Regra de purge roteirizável que registra as chamadas. | +231 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/RecordingPurgeRunLog.java` | Log do purge que guarda as mensagens para os testes. | +65 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedFraudMarkingStore.java` | Substituto roteirizado da marcação de fraude. | +129 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java` | Leitor de detalhes roteirizado. | +127 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationPurgeStore.java` | Porta do purge roteirizada, com falhas programáveis. | +186 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationSummaryReader.java` | Leitor de resumos roteirizado. | +105 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/ScriptedScreenFraudMarkingWriter.java` | Gravação roteirizada da marcação pela tela. | +165 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/SettableClock.java` | Relógio com hora ajustável para AC-10. | +70 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/StubJwtDecoder.java` | Decodificador JWT de teste. | +233 −0 |
| added | `api/src/test/resources/application-test.properties` | Configuração do perfil de testes. | +50 −0 |
| added | `publicacao/CRT-0001/certificado.json` | Artefato de publicação CRT-0001 (certificado), fora do código. | +7513 −0 |
| added | `publicacao/CRT-0001/dados.json` | Artefato de publicação CRT-0001 (dados), fora do código. | +21234 −0 |
| added | `publicacao/CRT-0001/especificacao.md` | Artefato de publicação CRT-0001 (especificação), fora do código. | +1589 −0 |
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
| documents | `specs/010-parametros-e-controle-do-purge-de-autorizacoes/` | The feature's documents (29 files). | +4049 −0 |
