# The change's review: 001-autorizar-ou-recusar-cartao-em-tempo-real

By pr-reviewer 1.0.0, 2026-12-03T02:50:36+00:00. It informs: it never blocks the delivery.

## Description

Esta mudança traz para o componente `api` (Java/Spring Boot) a decisão em tempo real de aprovar ou recusar uma solicitação de autorização de cartão. As regras, os códigos e os registros são os mesmos do legado COPAUA0C. Um receptor próprio lê a fila MQ de requisição e entrega cada mensagem a uma unidade de trabalho. A unidade separa e valida os 18 campos da solicitação e consulta a referência cruzada, a conta e o cliente através da porta `MasterDataClient` (por enquanto atendida por um substituto em memória). Em seguida lê o resumo da conta com bloqueio (espera de até 10 s) e calcula o crédito disponível: aprova com 00/0000 ou recusa com 05/3100, 05/4100 ou 05/9000. Depois grava o resumo e o detalhe, envia a resposta de seis campos ao reply-to (não persistente, validade de 50 s, mesma correlação) e só então confirma a transação. Se a gravação ou o envio falha, tudo é desfeito. Avisos e erros críticos (A001–A004, C001–C003, I002–I004, M001, M003–M005) vão para a tabela `error_log` em transação própria. O Judge julgou os 38 critérios atendidos.

## Vulnerabilities (3)

- **medium** · Reply-to não restrito: o serviço publica em qualquer fila escolhida pelo remetente (`api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java:45`)
  O destino da resposta vem do cabeçalho `JMSReplyTo` da solicitação e é usado sem nenhuma checagem em `template.send(replyTo, …)`. Quem consegue colocar mensagens na fila de requisição (um solicitante legítimo ou alguém com credencial vazada) pode mandar o serviço publicar, com as credenciais dele, em qualquer fila que ele alcance. Exemplos: a fila de resposta de outro adquirente, ou a própria fila de requisição. Com `JMSCorrelationID` arbitrário, isso injeta respostas de autorização com aparência legítima no fluxo de outro sistema solicitante, que pode casá-las com uma transação dele.
  *Fix:* Configure em `AuthorizationProperties` uma lista permitida de filas de resposta (ou um prefixo, por exemplo `AUTH.REPLY.*`). Em `AuthorizationProcessingService.send`, trate um reply-to fora da lista como falha de envio (M004, como em D-10). Além disso, dê à identidade da aplicação no broker permissão de escrita só nessas filas.
- **medium** · Números de cartão em claro em tabelas expostas pela configuração padrão do `api` (`api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql:31`)
  A mudança grava o PAN completo em `pending_authorization_detail.card_number` e em `error_log.event_key` (A001, A004, M004). A criptografia ficou para a infraestrutura (D-12). Porém o `application.properties` que esta mudança edita continua com `spring.h2.console.enabled=true` e `management.endpoints.web.exposure.include=*` (inclui `heapdump`), e o `SecurityConfig` faz `permitAll`. Se o `api` for implantado com esses padrões, qualquer pessoa com acesso HTTP lê os PANs pelo `/h2-console` ou extrai os PANs em memória por `/actuator/heapdump`, sem autenticação.
  *Fix:* Antes de ligar o receptor fora de dev: desligue `spring.h2.console.enabled` e restrinja `management.endpoints.web.exposure.include` a `health,info` nos perfis não locais, e exija autenticação para `/actuator/**` no `SecurityConfig`. Avalie gravar em `error_log.event_key` o PAN mascarado ou um token, já que o log estruturado já mascara. Registre no plano qual controle de infraestrutura cobre a criptografia dessas duas colunas.
- **low** · Leitura da mensagem inteira antes da checagem de 500 posições (`api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java:151`)
  `toDto` aloca `new byte[(int) bytes.getBodyLength()]` (ou lê o `TextMessage` inteiro) e só depois o parser compara o tamanho com 500. Um remetente pode enviar mensagens do tamanho máximo do broker em sequência. Cada consumidor aloca e processa o corpo todo (`split` incluído), o que gera pressão de memória e GC e atrasa as autorizações legítimas.
  *Fix:* Em `toDto`, verifique `getBodyLength()` e o comprimento do texto antes de alocar ou dividir. Acima do tamanho aceito, passe adiante só um corpo truncado com a marca de inválido (ainda respondendo 05/9000 + A004). Configure também no broker um tamanho máximo de mensagem compatível na fila de requisição.

## Recommendations (8)

- `record(location, eventKey)` chama `record(location, eventKey, null, null)` dentro da própria classe. Essa chamada interna não passa pelo proxy do Spring, então o `@Transactional(REQUIRES_NEW)` é ignorado em quase todas as chamadas. Hoje funciona só porque essas chamadas ficam fora da transação da solicitação. Se alguma for feita dentro do `TransactionTemplate`, o aviso ou erro será desfeito junto com o rollback (o contrário do que D-5 garante). Anote também a sobrecarga de dois argumentos ou faça a delegação passar pelo proxy, e acrescente um teste que grave um registro de dentro de uma transação que depois é desfeita (`api/src/main/java/com/example/demo/service/ErrorLogService.java:40`).
- Uma `RuntimeException` que não é `TechnicalFailure` nem `ReplyFailure` e que ocorre antes do envio é relançada. Exemplos: NPE na decisão com conta de limite nulo, falha no `toResponse`. Nesse caso o solicitante não recebe resposta e nada vai para `error_log`; só aparece o log do receptor. AC-26 pede registro crítico e 05/9000 para falha técnica. Trate esse caso como falha técnica (registro crítico + `toRejection`) em vez de relançar, e cubra com teste (`api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java:148`).
- A escolha entre I003 e I004 procura o nome da tabela no SQL ou, na falta dele, no texto das mensagens de exceção. Uma mudança no texto do driver ou do Hibernate troca o código silenciosamente. Prefira saber que operação falhou: separe os `flush` do resumo e do detalhe ou envolva cada `save` + `flush` no `PendingAuthorizationService` (`api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java:341`).
- Cada envio cria um `JmsTemplate` novo sobre a `ConnectionFactory`. Sem uma `CachingConnectionFactory`, cada resposta abre e fecha conexão e sessão, o que pesa na latência de um fluxo em tempo real. Crie o template uma vez no construtor (o TTL pode ser lido da configuração ali) ou garanta uma fábrica com cache na configuração (`api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java:41`).
- `replyToName` usa `destination.toString()` quando o reply-to não é uma `Queue` (por exemplo, `Topic` ou destino temporário de alguns provedores). Esse texto não é um nome de fila válido para `template.send(String, …)`, e a resposta cai em M004 ou vai para um destino errado. Guarde o próprio `Destination` no DTO e envie para ele, ou rejeite explicitamente o que não for `Queue` (`api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java:168`).
- `StandInMasterDataClient` é `@Component` sem perfil nem condição, então é o único `MasterDataClient` em qualquer ambiente. Com `authorization.receiver-enabled=true`, todo cartão real seria recusado com 3100 e o cartão fictício `9990000000000001` seria aprovado. Condicione o substituto a um perfil ou propriedade (por exemplo, `@ConditionalOnProperty("authorization.master-data.stand-in")`) para que a partida falhe sem o adaptador real (`api/src/main/java/com/example/demo/client/StandInMasterDataClient.java:29`).
- Um `Message` de tipo não suportado (nem `TextMessage` nem `BytesMessage`) já foi confirmado (`AUTO_ACKNOWLEDGE`) quando `toDto` lança a exceção. A solicitação some com um M003 e sem resposta. Falta um teste para esse caso. Avalie responder 05/9000 quando houver reply-to (`api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java:155`).
- Há dois índices do codemap para o mesmo `AuthorizationProcessingService.java` (`f3fc2ce…` e `fca7736…`). Um deles está obsoleto. Remova-o ou regenere o codemap antes do merge (`.adlc/codemap/codemap-4/fc/fca77363c820cc652f02bf2204f0e2cba091b3c1.java.json`).

## Files (103)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| added | `.adlc/codemap/codemap-4/05/05a6f669bb78bb1772e25cc63b9789b6db0d7730.java.json` | Índice do codemap de `AuthorizationDecisionService.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/0d/0d169f5e8c6dfca08c5ac960a271e5d718c3a766.typescript.json` | Índice do codemap de `web/src/services/authService.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/0f/0f4bf25badeded2b6738681c2df6163664cf47fa.java.json` | Índice do codemap de `ErrorLogService.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/10/107034f75c6c7580fb3fcc9e3b1324f099f6ce20.java.json` | Índice do codemap de `JmsAuthorizationReplySender.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/16/16ad011b73b3b34ee6a181f0684efa6e24bbcd5b.java.json` | Índice do codemap de `StandInMasterDataClient.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/1d/1d4e2620a4e056b23cfbda47fd1c216c3483f9fd.java.json` | Índice do codemap de `ErrorLevel.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/1d/1d5b1d0a15e3fb49b15a746b3897af01e8e53438.tsx.json` | Índice do codemap de `web/src/app/widgets/new/page.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/23/2390259b10d9422cfd46e2fbecf6a67362e328da.java.json` | Índice do codemap de `ResponseCode.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/23/23d8e52222f8108d76d0044cf0b7a3c53bb12273.java.json` | Índice do codemap de `PendingAuthorizationDetailRepository.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/28/28f3870de4a739fbd41d8c0563a3e0ca04cb4fc3.java.json` | Índice do codemap de `ReasonCode.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/2a/2a7ac181dfa859adbac16803df1b9db5155dd1d0.java.json` | Índice do codemap de `AuthorizationRequestReceiver.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/2f/2f126f2c7b0a3a4424ce339aee687dc21ce3acb7.tsx.json` | Índice do codemap de `web/src/components/ui/Modal.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/2f/2fd7e57641c8c5b4dcd187edb05a636c39fcaaef.java.json` | Índice do codemap de `CardXrefDto.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/30/30b6c29b0d239359ff3cf84a344d64c14e6eee98.java.json` | Índice do codemap de `JmsAuthorizationRequestQueue.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/31/31d50e7ffd0222e72001a96a9f526550ab49b1fe.typescript.json` | Índice do codemap de `web/src/app/api/widgets/category/[category]/route.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/3b/3b1c631730c32d607d5c8e253632b48b02021708.java.json` | Índice do codemap de `SecurityConfig.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/3e/3ee9c264aa7cb8f8d6bc5e4afff18e3cc2ab89e3.typescript.json` | Índice do codemap de `web/next.config.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/41/41540e2ee2a875c732db032647afd72d5af1d635.java.json` | Índice do codemap de `ErrorLogRepository.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/44/441a1fbac5e5a9a52d6fae0672b5912570dd9a55.tsx.json` | Índice do codemap de `web/src/app/widgets/[id]/page.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/45/4574742eddd9a10baa31d75df80363a5741d502d.java.json` | Índice do codemap de `AuthorizationResponseFormatter.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/45/4585b72799e5595d9e98b277d4f3022a4e24cce6.java.json` | Índice do codemap de `MatchStatus.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/4d/4dbcf9d5f1f2563f39f33d47d6b255e400bb440d.tsx.json` | Índice do codemap de `web/src/components/ui/Table.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/4e/4e744ddcf23e0fad2ea063f7ce15d2f20821291f.java.json` | Índice do codemap de `MasterDataClient.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/50/50ba402496fe9e3b6c2daf52712b27f262177a0b.java.json` | Índice do codemap de `ErrorSubsystem.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/53/53e8d8778ffcffca48e65e59e15a50a39c0eacd0.java.json` | Índice do codemap de `InboundAuthorizationMessageDto.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/54/548636a1fd124405e4f4042ee3a820b922f80e5a.java.json` | Índice do codemap de `PendingAuthorizationSummary.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/5a/5ae272a66b6359c387998c513af9b81e5e789024.java.json` | Índice do codemap de `PendingAuthorizationSummaryRepository.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/5b/5b3d6756fc6057fda4911077bd65606d23baf96e.typescript.json` | Índice do codemap de `web/src/types/auth.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/5c/5c76911404cebd10041e3572aa6e7b5cd68e04f4.java.json` | Índice do codemap de `CustomerDto.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/64/64b538a17c85e17dd488f17c9cffb3d629f84013.java.json` | Índice do codemap de `DemoApplication.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/65/65f3c047fb0d99c35293d0bcd684ff1e1882a1ab.java.json` | Índice do codemap de `AuthorizationRequestParser.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/68/686a24a43de40214988c82775b9971380ca2df1d.tsx.json` | Índice do codemap de `web/src/components/ui/Button.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/6c/6c3689f19cbe9a5960bd3e34020c3e9679400c51.tsx.json` | Índice do codemap de `web/src/app/widgets/[id]/edit/page.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/6f/6f013963de00fa752481be86342f9e660a3d9e7a.java.json` | Índice do codemap de `AuthorizationProperties.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/71/719cea2b59f3222f4830a756100e1f756b8a18af.javascript.json` | Índice do codemap de `web/eslint.config.mjs`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/89/89c3509648d19aa23d715f2b8220fb56c439ecd4.java.json` | Índice do codemap de `PendingAuthorizationService.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/89/89e9ff3642f27892571d073bc301074ecbde154a.typescript.json` | Índice do codemap de `web/src/components/ui/index.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/91/917ba7c7183ff871b6f0fb0f8bbc0279e3144cea.tsx.json` | Índice do codemap de `web/src/components/ui/Input.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/93/93228da198a9636f6718affa47ef316cca92e601.tsx.json` | Índice do codemap de `web/src/contexts/AuthContext.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/95/959c9f042055892096effb7f775049a1ff72cde6.typescript.json` | Índice do codemap de `web/src/services/widgetService.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/96/9603cc3ed009ff36c691f2e032c89c544887db76.java.json` | Índice do codemap de `AuthorizationRequestQueue.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/9b/9bc72a3a7e281eb457a23f70d153bb4a2b5f6bec.java.json` | Índice do codemap de `ErrorLocation.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/a0/a0758f7a7b55e7d201b212ef6967a317c1ad4a12.typescript.json` | Índice do codemap de `web/src/app/api/widgets/[id]/route.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/a2/a2b93598c37e8c66cb44204cf21bc52dbfb87667.java.json` | Índice do codemap de `PendingAuthorizationDetail.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/a2/a2fe7d31d8fe65cdf68d5485967ea6a44403029e.tsx.json` | Índice do codemap de `web/src/app/layout.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/a8/a8c99025c4829c0a24f62a1c5403f255ac2d974d.tsx.json` | Índice do codemap de `web/src/app/widgets/page.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/b9/b99ddcb8ef2c1415a12dedd9316466b5c12a87e4.java.json` | Índice do codemap de `AuthorizationReplySender.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/ba/ba0a28787abeaa85b763726ed469a774aa9352a2.java.json` | Índice do codemap de `ErrorLog.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/c1/c1547bfcd40b3bc1c392d61f07d8c7095b92357d.java.json` | Índice do codemap de `AuthorizationRequestDto.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/c7/c7bcb4b1ee14cd5e25078c2c934529afdd2a7df9.javascript.json` | Índice do codemap de `web/postcss.config.mjs`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/cc/cc7cd4babdd438f48d24d4d7d422c663e5dd3a06.typescript.json` | Índice do codemap de `web/src/types/widget.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/ce/ce3d08206e661081f4ea0323521d602cad522aec.java.json` | Índice do codemap de `AccountDto.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/db/db8a93e11e49088017b6753b65b57c10d2a2cf87.tsx.json` | Índice do codemap de `web/src/components/ProtectedRoute.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/dd/dd26a8a204c171014ecab2d552e6e0bcbdbe144e.tsx.json` | Índice do codemap de `web/src/app/page.tsx`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/ef/ef149af80d4b2fdc14e7caf0ddd5aa175a8c2e26.java.json` | Índice do codemap de `AuthorizationResponseDto.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/f3/f3fc2ce546d84810093d118c86c1b2872afb7f31.java.json` | Índice do codemap de `AuthorizationProcessingService.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/f6/f62d43967f25eb69c0421b6b4b682937dbf4ff9c.typescript.json` | Índice do codemap de `web/src/app/api/widgets/route.ts`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/fc/fca77363c820cc652f02bf2204f0e2cba091b3c1.java.json` | Segundo índice do codemap de `AuthorizationProcessingService.java` (duplica `f3fc2ce…`). | +1 −0 |
| added | `.adlc/codemap/codemap-4/fe/fe4c07060ffcdb17581bac12c817676bc3ee2ec1.tsx.json` | Índice do codemap de `web/src/components/ui/Select.tsx`. | +1 −0 |
| modified | `api/pom.xml` | Adiciona `spring-jms` e `jakarta.jms-api`. | +9 −0 |
| added | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Substituto em memória de EXT-4, com um cartão fictício, atrás de `MasterDataClient`. | +108 −0 |
| added | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Lê as propriedades `authorization.*`. | +36 −0 |
| added | `api/src/main/java/com/example/demo/dto/AccountDto.java` | DTO da conta de API-1. | +24 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationRequestDto.java` | Os 18 campos da solicitação, o valor convertido e a marca de validade. | +100 −0 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationResponseDto.java` | Os seis campos da resposta. | +42 −0 |
| added | `api/src/main/java/com/example/demo/dto/CardXrefDto.java` | DTO da referência cruzada cartão–conta–cliente. | +19 −0 |
| added | `api/src/main/java/com/example/demo/dto/CustomerDto.java` | DTO do cliente. | +15 −0 |
| added | `api/src/main/java/com/example/demo/dto/InboundAuthorizationMessageDto.java` | Corpo, reply-to e correlação da mensagem lida. | +22 −0 |
| added | `api/src/main/java/com/example/demo/entity/ErrorLog.java` | Entidade do registro de erro (ENT-7). | +75 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java` | Entidade do detalhe de autorização pendente. | +135 −0 |
| added | `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java` | Entidade do resumo de autorizações pendentes por conta. | +54 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLevel.java` | Níveis WARNING e CRITICAL. | +20 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Catálogo de códigos, mensagens, níveis e subsistemas do legado. | +61 −0 |
| added | `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java` | Subsistemas APP, CICS, IMS e MQ. | +22 −0 |
| added | `api/src/main/java/com/example/demo/enums/MatchStatus.java` | Status de correspondência P/D. | +29 −0 |
| added | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Códigos de motivo do contrato do legado. | +40 −0 |
| added | `api/src/main/java/com/example/demo/enums/ResponseCode.java` | Códigos de resposta 00/05. | +29 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java` | Adaptador JMS que envia a resposta ao reply-to, não persistente e com TTL. | +54 −0 |
| added | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java` | Adaptador JMS que abre, lê (sessão por thread) e fecha a fila de requisição. | +201 −0 |
| added | `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java` | Repositório do registro de erro. | +12 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java` | Repositório do detalhe. | +16 −0 |
| added | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java` | Repositório do resumo, com leitura `FOR UPDATE` e espera configurável (PostgreSQL/H2). | +112 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Calcula o crédito disponível e decide aprovar ou recusar. | +105 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Unidade de trabalho de uma solicitação: validação, consultas, bloqueio, decisão, gravação, envio, confirmação e tratamento de falhas. | +428 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationReplySender.java` | Porta de envio da resposta e a sua exceção. | +35 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestParser.java` | Separa os 18 campos e valida tamanho, valor, cartão, data, hora e ID da transação. | +88 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java` | Porta da fila de requisição e a sua exceção com dois códigos de erro. | +55 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Receptor `SmartLifecycle` com N consumidores e registro de M001/M003/M005. | +228 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java` | Monta o texto da resposta e o formato do valor aprovado. | +63 −0 |
| added | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Grava o registro de erro em transação nova e emite log com a chave mascarada. | +102 −0 |
| added | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Porta de EXT-4 (referência cruzada, conta e cliente). | +39 −0 |
| added | `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` | Atualiza ou cria o resumo e grava o detalhe na transação de quem chama. | +179 −0 |
| modified | `api/src/main/resources/application.properties` | Adiciona as propriedades `authorization.*` (espera, validade, tamanho, fila, consumidores, receptor desligado). | +17 −1 |
| added | `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql` | Cria as tabelas de resumo e de detalhe. | +61 −0 |
| added | `api/src/main/resources/db/migration/V2__Create_error_log_table.sql` | Cria a tabela `error_log`. | +18 −0 |
| added | `api/src/test/java/com/example/demo/authorization/ApplicationDefaultContextTest.java` | Verifica que o contexto sobe com o receptor desligado e sem broker. | +39 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Testes de aceitação com H2 e substitutos das portas. | +1555 −0 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | Testes dos adaptadores JMS e do receptor (AC-5, AC-6, AC-36 a AC-38). | +402 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationReplySender.java` | Substituto de teste do envio da resposta. | +83 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java` | Substituto de teste da fila de requisição. | +165 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Substituto de teste de EXT-4, com injeção de falhas. | +170 −0 |
| added | `api/src/test/resources/application-test.properties` | Configuração de teste. | +50 −0 |
| documents | `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/` | The feature's documents (49 files). | +5521 −0 |
