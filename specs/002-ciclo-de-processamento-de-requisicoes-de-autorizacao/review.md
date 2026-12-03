# The change's review: 002-ciclo-de-processamento-de-requisicoes-de-autorizacao

By pr-reviewer 1.0.0, 2026-12-03T19:18:54+00:00. It informs: it never blocks the delivery.

## Description

A mudança troca o receptor contínuo da 001, que lia sem limite de uma fila fixa, por um ciclo de processamento com início, fim e volume conhecidos, como no legado COPAUA0C. O `AuthorizationCycleLauncher` faz o papel do gatilho da fila: verifica, sem consumir (`QueueBrowser`), se há solicitações e inicia um ciclo. O `AuthorizationCycleService` executa o ciclo assim: valida o gatilho (sem fila → M001), abre a fila indicada por ele (M001), obtém o acesso ao banco de autorizações e, se esse acesso já constava, encerra e tenta obter de novo uma única vez (I001 se falhar). Depois lê uma solicitação por vez, com espera de 5 s, até 500 lidas, e entrega cada uma, como unidade própria, ao processamento da 001, que não muda. O ciclo termina por limite, por fila vazia ou por 3 falhas de leitura seguidas (M003). No fim, fecha a fila (M005) e encerra o acesso (I005). O acesso ao banco é uma sessão JPA vinculada à thread do ciclo, o que permite ciclos simultâneos. O catálogo de erros ganha I001 e I005, sem mudança de esquema.

## Vulnerabilities (2)

- **medium** · Mensagens de tipo não suportado são descartadas sem resposta e, três seguidas, encerram o ciclo (`api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java:170`)
  `toDto` lança `IllegalStateException` para uma mensagem que não é `TextMessage` nem `BytesMessage` (ou para uma falha de conversão). Nesse ponto a mensagem já foi confirmada pela sessão `AUTO_ACKNOWLEDGE`. `CycleConnection.receive` converte o erro em `RequestQueueException`, e o ciclo o trata como falha de leitura (M003). Quem consegue colocar mensagens na fila de requisição (um solicitante com credencial legítima ou vazada) pode enviar três dessas mensagens seguidas e encerrar o ciclo (READ_FAILURES). Pela D-5, o próximo ciclo só vem depois do intervalo de verificação. Repetindo o envio, reduz o throughput das autorizações legítimas e enche o `error_log` de M003 críticos. A própria mensagem some sem resposta.
  *Fix:* No `CycleConnection.receive`, separe falha de transporte (JMSException em `consumer.receive`) de falha de conteúdo. Quando a mensagem foi recebida mas não pode ser convertida, devolva um `InboundAuthorizationMessageDto` com corpo inválido (com reply-to e correlação, se existirem), para que ela conte para o limite e siga o caminho da 001: A004 e resposta 05/9000. Assim ela não incrementa `consecutiveReadFailures`. Acrescente um teste com `ObjectMessage`/`MapMessage`.
- **low** · Corpo da mensagem alocado inteiro antes da validação de tamanho (`api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java:166`)
  O novo adaptador repete o padrão do anterior: `new byte[(int) bytes.getBodyLength()]` e o texto completo são lidos antes de o parser comparar o tamanho com 500 posições. Um remetente com acesso à fila pode mandar mensagens do tamanho máximo do broker. Cada ciclo aloca o corpo inteiro, o que gera pressão de memória e de GC e atrasa as autorizações (o cast para `int` também estoura acima de 2 GB).
  *Fix:* Antes de alocar, verifique `getBodyLength()` (e `getText().length()` para texto) contra `authorization.accepted-size`. Acima do limite, entregue um corpo truncado marcado como inválido, que recebe A004 e 05/9000. Configure também no broker o tamanho máximo de mensagem da fila de requisição.

## Recommendations (6)

- A sessão do ciclo usa `AUTO_ACKNOWLEDGE`, e por isso a mensagem sai da fila no `receive`, antes do processamento. Se o processo cair entre a leitura e a confirmação da unidade, a solicitação se perde sem resposta e sem registro. A BR-4 e a AC-1 tratam leitura, resposta e confirmação como uma unidade. Avalie usar uma sessão transacionada ou `CLIENT_ACKNOWLEDGE`, confirmando a mensagem depois de `processingService.process` (inclusive no caso M004, que não reenvia). A escolha está na D-6 do plano, mas a perda merece uma decisão explícita (`api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java:94`).
- Nenhum teste cobre uma mensagem que não é `TextMessage` nem `BytesMessage` no novo adaptador. Hoje ela é consumida, vira M003 e some sem resposta (ver a vulnerabilidade). Falta um teste que fixe o comportamento esperado, por exemplo: a mensagem conta para o limite e recebe a recusa 05/9000 quando tem reply-to (`api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java:170`).
- Há três índices do codemap para `JmsRequestQueueConnector.java` (`d3f23e…`, `dd10b1…`, `fdf345…`); só o `dd10b1…` corresponde ao código final. Há também um índice (`e69de…`) do arquivo esvaziado `JmsAuthorizationRequestQueue.java`. Remova os obsoletos ou regenere o codemap antes do merge (`.adlc/codemap/codemap-4/d3/d3f23e09bb81e2d4b89295cfd660f53420f3e208.java.json`).
- Se `hasPendingRequests` falha (broker fora do ar, fila inexistente), `checkQueue` grava um `log.error` com stack trace a cada `trigger-check-interval-ms` (1 s por padrão), sem limite. Para não inundar o log da aplicação, registre a primeira falha e as seguintes só a intervalos ou com backoff, e volte a registrar quando a verificação se recuperar (`api/src/main/java/com/example/demo/service/AuthorizationCycleLauncher.java:184`).
- O segundo código de erro gravado para exceções sem código próprio é inconsistente. `AuthorizationCycleService` grava `getSimpleName()` (linhas 184, 196 e 232), mas `JpaAuthorizationStoreAccess` grava `getName()`, o nome qualificado. Assim, o mesmo I001 aparece com formatos diferentes em `error_log.error_code_2`. Padronize um dos dois (`api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java:128`).
- Uma falha em `resetBetweenUnits()` só vai ao log, e o ciclo segue com a mesma sessão para até 499 unidades. Com uma sessão JPA corrompida, as unidades seguintes podem falhar todas (I002/I003) sem que o motivo apareça no Registro de erro. Cubra esse caso com um teste ou ao menos registre o motivo de forma explícita (`api/src/main/java/com/example/demo/service/AuthorizationCycleService.java:214`).

## Files (45)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| added | `.adlc/codemap/codemap-4/1c/1c0e980a27be4dec5d8431fa82127e3753bef15a.java.json` | Índice do codemap de `AuthorizationProperties.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/1f/1ff463ae6c4da72a30e65818f85956d651237b49.java.json` | Índice do codemap de `AuthorizationCycleResultDto.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/4e/4e2454e3368d2c98e50fe25a01c48390c0fec907.java.json` | Índice do codemap de `AuthorizationCycleLauncher.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/50/506c4ba0a16b10a69599fca8f6c4b08f01da2532.java.json` | Índice do codemap de `StoreAccessObtainResult.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/5c/5c0f947450374e3c91d939f1a4ca88b5306f0545.java.json` | Índice do codemap de `StoreAccessException.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/70/70dea05e3c9a89c61cff2a0d4f646b2bb65e58da.java.json` | Índice do codemap de `CycleEndReason.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/7e/7ec430bd9b56408707c7cef6916b697ef66de583.java.json` | Índice do codemap de `RequestQueueException.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/7f/7fb0a1e949a8b155ce77f9e3436b76da4fefd767.java.json` | Índice do codemap de `AuthorizationCycleService.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/ad/ad9113b5f95af9bfc8dd8a8f53ad5996fba3113f.java.json` | Índice do codemap de `ErrorLocation.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/b9/b9bc59f2af2b7b30214b95cf2f2efc1d0915e085.java.json` | Índice do codemap de `RequestQueueConnector.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/c2/c2609e6cb9010f609cbdb93e37935498c2a0fcae.java.json` | Índice do codemap de `JpaAuthorizationStoreAccess.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/d2/d2fc153f1fe1be5a013ac00bd22ea802f3785bd9.java.json` | Índice do codemap de `AuthorizationStoreAccess.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/d3/d3f23e09bb81e2d4b89295cfd660f53420f3e208.java.json` | Índice do codemap de uma versão intermediária de `JmsRequestQueueConnector.java`, sem `discard`/`cycleSession` (obsoleto). | +1 −0 |
| added | `.adlc/codemap/codemap-4/db/db5078f045439a9a5ddf3d752b61baa14a9c884e.java.json` | Índice do codemap de `CycleTriggerDto.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/dd/dd10b13a9a65d623f8d78a568bb490344ed58202.java.json` | Índice do codemap da versão final de `JmsRequestQueueConnector.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/e6/e69de29bb2d1d6434b8b29ae775ad8c2e48c5391.java.json` | Índice do codemap de `JmsAuthorizationRequestQueue.java`, agora vazio. | +1 −0 |
| added | `.adlc/codemap/codemap-4/f7/f75a7567a774f96bc5d4cab7181b9cc3bf590900.java.json` | Índice do codemap de `RequestQueueConnection.java`. | +1 −0 |
| added | `.adlc/codemap/codemap-4/fd/fdf345aea81e23e37bf9a8b717b839db9b5812c9.java.json` | Outro índice intermediário de `JmsRequestQueueConnector.java`, sem `cycleSession` (obsoleto). | +1 −0 |
| modified | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Acrescenta `maxConcurrentCycles`, `triggerCheckIntervalMs` e `triggerData`, e redefine `requestQueue` como a fila monitorada pelo gatilho. | +14 −4 |
| added | `api/src/main/java/com/example/demo/dto/AuthorizationCycleResultDto.java` | Novo DTO do resultado do ciclo: solicitações lidas e motivo do término. | +20 −0 |
| added | `api/src/main/java/com/example/demo/dto/CycleTriggerDto.java` | Novo DTO do gatilho (fila e dados de gatilho). | +19 −0 |
| added | `api/src/main/java/com/example/demo/enums/CycleEndReason.java` | Novo enum com os motivos de término do ciclo. | +24 −0 |
| modified | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Acrescenta I001 "IMS SCHD FAILED" (crítico) e I005 "IMS TERM FAILED" (aviso), ambos do subsistema IMS. | +3 −1 |
| added | `api/src/main/java/com/example/demo/enums/StoreAccessObtainResult.java` | Novo enum `OBTAINED`/`ALREADY_OBTAINED`. | +12 −0 |
| modified | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java` | Esvaziado (0 bytes) em vez de removido (J-1). | +0 −201 |
| added | `api/src/main/java/com/example/demo/messaging/JmsRequestQueueConnector.java` | Novo adaptador JMS: conexão compartilhada, uma sessão e um consumidor por ciclo, `receive(5000)` e `QueueBrowser` para ver as pendências. | +248 −0 |
| added | `api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java` | Novo: acesso ao banco como `EntityManager` validado e vinculado à thread do ciclo, com encerramento e limpeza entre unidades. | +142 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleLauncher.java` | Novo `SmartLifecycle` que emula o gatilho: verificação periódica, semáforo de ciclos simultâneos e nova verificação imediata ao fim de um ciclo. | +252 −0 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationCycleService.java` | Novo: executa um ciclo completo (gatilho, abertura, acesso, leituras até 500, término e liberação dos recursos), com os registros M001, M003, M005, I001 e I005. | +250 −0 |
| modified | `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java` | Esvaziado (0 bytes) em vez de removido (J-1). | +0 −55 |
| modified | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Esvaziado (0 bytes) em vez de removido (J-1). | +0 −228 |
| added | `api/src/main/java/com/example/demo/service/AuthorizationStoreAccess.java` | Nova porta do acesso ao banco de autorizações. | +29 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnection.java` | Nova porta da conexão de um ciclo com a fila (ler com espera e fechar). | +24 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueConnector.java` | Nova porta para abrir a fila pelo nome e verificar pendências. | +26 −0 |
| added | `api/src/main/java/com/example/demo/service/RequestQueueException.java` | Nova exceção da fila, com dois códigos de erro. | +33 −0 |
| added | `api/src/main/java/com/example/demo/service/StoreAccessException.java` | Nova exceção do acesso ao banco, com dois códigos de retorno. | +33 −0 |
| modified | `api/src/main/resources/application.properties` | Remove `consumers` e acrescenta as propriedades do lançador de ciclos. | +13 −5 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationCycleAcceptanceTest.java` | Novos testes de aceitação AC-1 a AC-22 da 002, inclusive dos adaptadores JMS e JPA. | +1483 −0 |
| modified | `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | AC-36 a AC-38 da 001 passam a ser verificados por meio do ciclo. | +54 −72 |
| added | `api/src/test/java/com/example/demo/authorization/support/CycleCallJournal.java` | Novo diário que registra a ordem das chamadas às portas. | +126 −0 |
| modified | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java` | Substituto reescrito sobre a nova porta `RequestQueueConnector`. | +70 −44 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationStoreAccess.java` | Novo substituto do acesso ao banco, com injeção de falhas. | +160 −0 |
| added | `api/src/test/java/com/example/demo/authorization/support/FakeRequestQueueConnector.java` | Novo substituto da fila por ciclo, com leituras roteirizadas e espera simulada. | +413 −0 |
| modified | `api/src/test/resources/application-test.properties` | Troca `consumers` pelas propriedades do ciclo nos testes. | +3 −3 |
| documents | `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/` | The feature's documents (39 files). | +4500 −0 |
