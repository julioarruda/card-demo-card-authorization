# The change's review: 003-decisao-de-autorizacao-e-registro-do-resultado

By pr-reviewer 1.0.0, 2026-12-03T23:47:27+00:00. It informs: it never blocks the delivery.

## Description

A mudança completa a decisão de autorização entregue na 001. Quando uma solicitação é recusada, a resposta passa a trazer um único motivo, escolhido por esta ordem de prioridade: fundos insuficientes (4100), cartão inativo (4200), conta encerrada (4300). Conta encerrada é qualquer status diferente de `Y`, inclusive vazio ou nulo. Fraude de cartão e de comerciante (5100/5200) continuam sem avaliação.

Para saber se o cartão está ativo, a unidade de trabalho faz uma consulta nova ao registro do cartão na Account & Card Master Data, logo depois da referência cruzada:
- registro não encontrado: grava o aviso A005 e recusa com 05/3100, sem gravar nada no resumo nem no detalhe;
- falha técnica na consulta: grava o erro crítico C004 e responde 05/9000.

As recusas 4200 e 4300 são registradas no resumo e no detalhe pelo mesmo caminho de qualquer recusa. Com isso, deixa de valer o comportamento da 001 que aprovava uma conta não ativa com crédito suficiente (DEC-0122).

## Vulnerabilities (0)

None found.

## Recommendations (3)

- Falta um teste da fronteira entre 4100 e os motivos seguintes: valor igual ao crédito disponível (que não é fundos insuficientes), com cartão inativo (espera-se 4200) e com conta de status diferente de `Y` (espera-se 4300). Hoje o caso de valor igual só é coberto com cartão e conta ativos, na 001. Uma regressão para `>=` na comparação de `decide` trocaria o motivo sem que nenhum teste falhasse (`api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java:106`).
- O Javadoc da interface `MasterDataClient` ainda lista as falhas técnicas como "C001, C002, C003". Acrescentar C004, que agora vem de `lookupCard` (`api/src/main/java/com/example/demo/service/MasterDataClient.java:14`).
- O `CardDto` devolvido por `lookupCard` traz `cardNumber`, mas a unidade de trabalho não confere se ele é o número consultado. Quando houver o adaptador real de EXT-3, vale tratar uma divergência como falha técnica C004. Assim, o indicador de outro cartão nunca entra na decisão (`api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java:182`).

## Files (18)

| Change | File | What was done | Lines |
| --- | --- | --- | --- |
| added | `.adlc/codemap/codemap-4/1e/1ee19a7c1463ac18522955c7c0b718354b56b5d6.java.json` | Índice de código da plataforma, regenerado para MasterDataClient.java. | +1 −0 |
| added | `.adlc/codemap/codemap-4/50/50aae0a070f1968c80ccb15004dce9e0c2c8a867.java.json` | Índice de código da plataforma, regenerado para AuthorizationProcessingService.java. | +1 −0 |
| added | `.adlc/codemap/codemap-4/56/56475ae1be0b374cce40d5bf98f7e8b4a06570d4.java.json` | Índice de código da plataforma, regenerado para ReasonCode.java. | +1 −0 |
| added | `.adlc/codemap/codemap-4/9e/9e5f868a9284de7d0556bf7ee15b38917d747beb.java.json` | Índice de código da plataforma para o novo CardDto.java. | +1 −0 |
| added | `.adlc/codemap/codemap-4/a4/a4fede1315017f42c6a2cde5278a23e39f95992e.java.json` | Índice de código da plataforma, regenerado para StandInMasterDataClient.java. | +1 −0 |
| added | `.adlc/codemap/codemap-4/b0/b0b067b82b19c4b00875caab48805bd9fd7d9fc1.java.json` | Índice de código da plataforma, regenerado para ErrorLocation.java. | +1 −0 |
| added | `.adlc/codemap/codemap-4/ca/cac3f32afef37fe028913eb1cc5232ecd936a73c.java.json` | Índice de código da plataforma, regenerado para AuthorizationDecisionService.java. | +1 −0 |
| modified | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Implementa `lookupCard` no substituto em memória e dá ao cartão fictício de partida um registro ativo. | +22 −1 |
| added | `api/src/main/java/com/example/demo/dto/CardDto.java` | Novo DTO do registro do cartão (`cardNumber`, `active`). | +18 −0 |
| modified | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Acrescenta os códigos A005 "CARD NOT FOUND IN MASTER" e C004 "FAILED TO READ CARD FILE". | +2 −0 |
| modified | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Só o Javadoc: 4200 e 4300 passam a ser emitidos. | +2 −2 |
| modified | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | `decide` recebe o indicador de cartão ativo e aplica a ordem 4100 → 4200 → 4300 → aprovação; a conta passa a ser obrigatória. | +38 −17 |
| modified | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Consulta o registro do cartão entre a referência cruzada e a conta (A005 → 3100; C004 → 9000) e passa o indicador de ativo à decisão. | +27 −13 |
| modified | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | A porta ganha a operação `lookupCard(String)`. | +7 −0 |
| modified | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Remove o teste do AC-13 da 001, substituído por esta funcionalidade. | +2 −24 |
| added | `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java` | Novos testes de aceitação AC-1 a AC-19 da 003. | +772 −0 |
| modified | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | O substituto de teste ganha `lookupCard`, um registro ativo criado junto com cada referência cruzada, `markCardInactive`, `removeCard`, `failLookupCard` e o contador de chamadas. | +53 −2 |
| documents | `specs/003-decisao-de-autorizacao-e-registro-do-resultado/` | The feature's documents (24 files). | +3202 −0 |
