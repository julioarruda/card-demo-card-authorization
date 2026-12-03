# Plan: Decisão de autorização por ordem de prioridade dos motivos e registro do resultado

- **Feature:** 003-decisao-de-autorizacao-e-registro-do-resultado
- **Spec:** specs/003-decisao-de-autorizacao-e-registro-do-resultado/spec.md

## Technical summary
A funcionalidade muda só o componente `api` (Java 21, Spring Boot, JPA, Flyway); o componente `web` não é afetado, porque a spec não tem tela. A porta `MasterDataClient` (EXT-3, contrato API-1 do consumidor) ganha a operação `lookup-card` (registro do cartão, ENT-9), implementada no substituto `StandInMasterDataClient`. A unidade de trabalho `AuthorizationProcessingService` passa a consultar o registro do cartão logo depois da referência cruzada: se não encontrado, grava o aviso A005 e recusa 05/3100 sem consultar a conta e sem gravar nada; se a consulta falha, grava o erro crítico C004 e responde 05/9000. O `AuthorizationDecisionService` passa a escolher o motivo pela ordem de prioridade: fundos insuficientes (4100), cartão inativo (4200), conta encerrada (4300, status diferente de `Y`, inclusive ausente); 5100 e 5200 continuam sem avaliação. O registro do resumo e do detalhe (`PendingAuthorizationService`) já grava qualquer motivo pelo caminho da recusa e não muda; também não há migração.

## Constitution compliance
- [x] Spec approved and with no open questions — gate `spec` aprovado; Q-1 a Q-8 respondidas (DEC-0122 a DEC-0129).
- [x] Every AC has a test strategy (table below)
- [x] No new dependency, or justified in Decisions — nenhuma dependência nova.
- [ ] Monetary values in cents — não atendido: a spec exige decimal exato com duas casas (NFR-1, DEC-0048); segue-se o `BigDecimal` escala 2 e `numeric(n,2)` já entregues na 001; ver D-2.
- [ ] Inputs validated by Pydantic; correct HTTP status codes — não se aplica: o componente é Java e a entrada é uma mensagem de fila, validada pelo `AuthorizationRequestParser` da 001, que não muda; o "status" é o par código de resposta/motivo da spec; ver D-1.
- Stack da constituição (Python, FastAPI, pytest; nomes de domínio em português): não atendido; segue-se o componente `api` declarado em `context.md` (Java Spring Boot, `mvn -q test`) e a convenção de nomes em inglês do código existente; ver D-1 e Riscos.
- Simplicidade: só o que a spec pede; fraude (5100, 5200), validade do cartão e mudanças no registro, na validação e no ciclo ficam fora (Out of scope).

## Affected components
Todos os arquivos são do componente **api**, com o caminho completo a partir da raiz do repositório. O componente **web** não é afetado. Não há componente novo, sistema externo novo nem relação nova entre camadas: a consulta nova usa a integração existente `api.client` → EXT-3.

| Component | File | Change |
| --- | --- | --- |
| api | `api/src/main/java/com/example/demo/service/MasterDataClient.java` | Nova operação `lookupCard(String cardNumber)` → `Optional<CardDto>` (API-1 `lookup-card`); não encontrado é vazio, falha técnica é `MasterDataAccessException` (C004) |
| api | `api/src/main/java/com/example/demo/dto/CardDto.java` | Novo: registro do cartão (`Card`: `cardNumber`, `active`) |
| api | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Implementa `lookupCard`; o cartão fictício de partida ganha registro ativo |
| api | `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novos códigos A005 "CARD NOT FOUND IN MASTER" (WARNING, APP) e C004 "FAILED TO READ CARD FILE" (CRITICAL, CICS) |
| api | `api/src/main/java/com/example/demo/enums/ReasonCode.java` | Só o Javadoc: 4200 e 4300 passam a ser emitidos; 5100 e 5200 continuam sem emissão |
| api | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Consulta do registro do cartão entre a referência cruzada e a conta (A005 → 3100 sem gravar; C004 → 9000); passa o indicador de cartão ativo e a conta à decisão |
| api | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Ordem de prioridade 4100 → 4200 → 4300 → aprovação; conta ativa é status `Y` |
| api | `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java` | Novo: testes de aceitação AC-1 a AC-19 desta funcionalidade |
| api | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java` | Substituto ganha `lookupCard`: registro ativo criado junto com a referência cruzada, cartão inativo, registro ausente, falha técnica e contador de chamadas |
| api | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` | Teste da 001 `test_ac13_status_da_conta_nao_entra_na_decisao` removido, depois do pré-requisito P-1 (o AC-13 da 001 é substituído por esta funcionalidade) |

Reaproveitado sem mudança: `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` (atualiza ou cria o resumo, soma aos totais de recusadas em qualquer recusa, grava o detalhe com o motivo, o status P/D, o limite e o saldo usados na decisão, saldo de saque zero), `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java`, `api/src/main/java/com/example/demo/service/ErrorLogService.java` e as migrações `V1` e `V2`.

## Contracts
Forma técnica completa em `specs/003-decisao-de-autorizacao-e-registro-do-resultado/contracts.yaml`. Não há API exposta.

| Tipo | Id | Direção / contraparte | Canal ou rota | Conteúdo | Erros |
| --- | --- | --- | --- | --- | --- |
| API | API-1 `lookup-card-xref` | consumida / EXT-3 | POST `/card-xrefs/lookup` | `CardXrefLookup` → `CardXref` | 404 `card_xref_not_found` (A001, 3100); outra falha → C001, 9000 |
| API | API-1 `lookup-card` (nova) | consumida / EXT-3 | POST `/cards/lookup` | `CardLookup` (`card_number`) → `Card` (`card_number`, `active`) | 404 `card_not_found` (A005, 3100); outra falha → C004, 9000 |
| API | API-1 `get-account` | consumida / EXT-3 | GET `/accounts/{account_id}` | → `Account` (`account_status` `Y` = ativo) | 404 `account_not_found` (A002, 3100); outra falha → C002, 9000 |
| API | API-1 `get-customer` | consumida / EXT-3 | GET `/customers/{customer_id}` | → `Customer` | 404 `customer_not_found` (só A003); outra falha → C003, 9000 |
| Evento | EVT-1 | consumido / EXT-1 | Fila MQ de requisição (ciclo da 002) | `AuthorizationRequest`, igual à 001 | sem mudança |
| Evento | EVT-2 | publicado / EXT-2 | Fila do reply-to | `AuthorizationResponse`, igual à 001; motivo pela ordem de prioridade | sem mudança |

Tabelas gravadas (existentes, sem mudança de esquema): `pending_authorization_summary` (ENT-3), `pending_authorization_detail` (ENT-4), `error_log` (ENT-8).

## Data model
- Nenhuma tabela, coluna ou migração nova (NFR-1): o registro do cartão é só consultado em EXT-3 e não é guardado aqui (NFR-2).
- `CardDto` (novo, só em memória): `cardNumber` (texto, 16 dígitos), `active` (boolean).
- `error_log`: dois códigos novos de localização no catálogo `ErrorLocation`, que cabem nas colunas existentes (`location_code char(4)`, `message varchar(50)`): A005 `WARNING`/`APP` e C004 `CRITICAL`/`CICS`, com o número do cartão em `event_key`, como A001 e C001.
- `pending_authorization_detail.auth_response_reason` passa a receber também 4200 e 4300 (já cabem em `char(4)`; não há restrição de valores na coluna).

## Decisions
- **D-1** Stack e convenções do componente `api` (Java 21, Spring Boot, JUnit 5, AssertJ, nomes em inglês) — reason: é o componente declarado em `context.md` e o código entregue na 001 e na 002; a constituição descreve Python/FastAPI, que não existe neste repositório — rejected alternative: serviço Python ao lado.
- **D-2** Valores monetários em `BigDecimal` escala 2, comparados com `compareTo`, e colunas `numeric(n,2)` — reason: NFR-1 e DEC-0048, como na 001 — rejected alternative: centavos inteiros da constituição.
- **D-3** Operação nova `lookup-card` em API-1: POST `/cards/lookup` com o número do cartão no corpo, resposta `Card` com `active` booleano; na porta, `Optional<CardDto> lookupCard(String)`: 404 vira vazio e qualquer outra falha, inclusive resposta sem o indicador, vira `MasterDataAccessException` — reason: segue o padrão de `lookup-card-xref` da 001 (cartão nunca na URL, NFR-3) e o tipo boolean de ENT-9 — rejected alternative: GET `/cards/{card_number}`, que expõe o cartão em logs de acesso.
- **D-4** Ordem das consultas: referência cruzada → registro do cartão → conta → cliente → resumo com bloqueio. Registro não encontrado: A005 com o número do cartão como chave e recusa 05/3100 fora da transação de gravação, sem consultar conta, cliente e resumo (UC-1, exceção do passo 2; AC-18). Falha técnica: C004 com o número do cartão como chave e 05/9000 (AC-15) — reason: BR-1, DEC-0127, DEC-0129 e o tratamento já usado para A001/C001 — rejected alternative: consultar o registro do cartão depois da conta, que gastaria consultas num cartão não reconhecido.
- **D-5** Decisão em `AuthorizationDecisionService.decide(amount, summary, account, cardActive)`: crédito disponível como na 001; se o valor excede o disponível → 4100; senão, cartão inativo → 4200; senão, conta não ativa → 4300; senão aprova 00/0000 pelo valor total. Não há dependência de fraude nem de Registro de fraude: 5100 e 5200 nunca são produzidos (BR-4, DEC-0125). Falhas técnicas continuam decididas antes, na unidade de trabalho, e prevalecem (BR-5) — reason: BR-3, BR-4, AC-1, AC-12, AC-13 — rejected alternative: avaliar os status antes do crédito, que contraria AC-1 e AC-13.
- **D-6** Conta ativa é a de `account_status` igual a `Y` (comparação exata); qualquer outro valor, vazio ou nulo é conta encerrada (DEC-0124, DEC-0128). O indicador do cartão chega como booleano pelo contrato; o adaptador real é quem traduz a representação da Account & Card Master Data — reason: `Y` é o valor de conta ativa usado pelo substituto e por todos os testes entregues na 001 e na 002, e o do layout do legado; a spec diz "ativo" sem dar o valor — rejected alternative: lista de valores "não encerrados", que a DEC-0124 descarta.
- **D-7** O registro do resultado não muda: as recusas 4200 e 4300 seguem o caminho de qualquer recusa do `PendingAuthorizationService` (soma 1 e o valor da transação aos totais de recusadas, saldo de crédito intacto, status D, limite e saldo usados na decisão, limites do resumo vindos da conta, saldo de saque zero) — reason: BR-7, BR-8, BR-9 já são o comportamento entregue na 001 — rejected alternative: caminho próprio para 4200/4300.
- **D-8** O substituto de teste `FakeMasterDataClient` cria, junto com cada referência cruzada, um registro do cartão ativo, e oferece `markCardInactive`, `removeCard`, `failLookupCard` e `lookupCardCalls` — reason: os testes da 001 e da 002 pressupõem cartões reconhecidos e ativos e continuam passando sem mudança; os cenários novos ficam explícitos — rejected alternative: exigir registro do cartão em cada teste existente, alterando dezenas de testes de outras funcionalidades.
- **D-9** AC-14: o sistema não tem Registro de fraude (a marcação de fraude está fora do escopo e não há tabela de fraude no código); o teste verifica que a solicitação com crédito suficiente, cartão ativo e conta ativa é aprovada 00/0000 e que nenhuma resposta nem detalhe traz 5100 ou 5200, e que a decisão não tem nenhuma porta de fraude — reason: DEC-0125; é o resultado verificável do critério — rejected alternative: criar uma tabela de fraude só para o teste, fora do escopo.
- **D-10** Criptografia em repouso e em trânsito (NFR-3, DEC-0051) e o acesso por perfis do provedor de identidade corporativo (DEC-0080, DEC-0130, DEC-0131) ficam na infraestrutura, como na 001 (D-12 da 001); nenhuma operação de leitura ou tela é criada — reason: nenhum critério pede operação de acesso — rejected alternative: endpoints de consulta, além da spec.
- **D-11** Os testes desta funcionalidade verificam também a consulta do registro do cartão (`lookupCardCalls`): 1 quando o cartão está na referência cruzada, 0 quando não está; por isso os critérios que confirmam comportamento da 001 (AC-4, AC-5, AC-7 a AC-10, AC-13, AC-14) também falham antes da implementação. Exceção declarada: AC-3 (cartão fora da referência cruzada) já é o comportamento entregue e passa antes — reason: constituição, item 2 ("devem falhar primeiro") — rejected alternative: omitir AC-3, que a spec pede.

## Test strategy
Arquivo novo: `api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java`, com `// Feature: 003-decisao-de-autorizacao-e-registro-do-resultado` e o slug no Javadoc da classe. Spring Boot + H2 (migrações Flyway) com os substitutos `@Primary` de `AuthorizationAcceptanceTest.FakePortsConfiguration` (importada, sem mudança); reaproveita os auxiliares estáticos de pacote de `AuthorizationAcceptanceTest` (`req`, `reply`, `message`, `cleanDatabase`, `seedSummary`, `summary`, `errorLogs`, `assertMoney`, `assertCount`) sem alterá-los. Só números de cartão fictícios (prefixo 999). Contas ativas com status `Y`; conta não ativa com `C` (e `N` onde for útil); conta sem status com `null`. Valores dos critérios no formato do contrato (`5000.00`).

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac1_fundos_insuficientes_antes_de_conta_encerrada_com_resumo | Integração |
| AC-2 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac2_fundos_insuficientes_antes_de_conta_encerrada_sem_resumo | Integração |
| AC-3 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac3_cartao_fora_da_xref_recusa_3100_sem_avaliar_credito | Integração |
| AC-4 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac4_conta_nao_encontrada_recusa_3100_e_nao_4100 | Integração |
| AC-5 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac5_cliente_nao_encontrado_so_avisa_e_nao_muda_o_motivo | Integração |
| AC-6 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac6_conta_com_status_nao_ativo_recusa_4300 | Integração |
| AC-7 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac7_falha_na_consulta_do_resumo_i002_e_9000 | Integração |
| AC-8 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac8_recusa_4100_atualiza_resumo_e_registra_detalhe | Integração |
| AC-9 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac9_recusa_4100_cria_resumo_e_registra_detalhe | Integração |
| AC-10 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac10_aprovacao_atualiza_resumo_e_registra_detalhe_p | Integração |
| AC-11 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac11_cartao_inativo_recusa_4200 | Integração |
| AC-12 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac12_cartao_inativo_antes_de_conta_encerrada | Integração |
| AC-13 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac13_fundos_insuficientes_antes_de_cartao_inativo | Integração |
| AC-14 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac14_fraude_nao_avaliada_aprova_sem_5100_nem_5200 | Integração |
| AC-15 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac15_falha_na_consulta_do_registro_do_cartao_c004_e_9000 | Integração |
| AC-16 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac16_recusa_4300_atualiza_resumo_e_registra_detalhe | Integração |
| AC-17 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac17_recusa_4200_cria_resumo_e_registra_detalhe | Integração |
| AC-18 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac18_registro_do_cartao_nao_encontrado_a005_e_3100 | Integração |
| AC-19 | api/src/test/java/com/example/demo/authorization/AuthorizationReasonPriorityAcceptanceTest.java::test_ac19_conta_sem_status_recusa_4300 | Integração |

O que cada teste verifica além da resposta (seis campos, como na 001):
- AC-1, AC-2, AC-5, AC-6, AC-11 a AC-13, AC-19: nenhum registro de erro (AC-5: só A003, `WARNING`/`APP`); registro do cartão consultado uma vez.
- AC-3: nenhuma consulta ao registro do cartão nem à conta; nenhum resumo nem detalhe; só A001.
- AC-4 e AC-18: resumo existente igual ao de antes, nenhum detalhe; AC-18: A005 `WARNING`/`APP` "CARD NOT FOUND IN MASTER" com o cartão em `event_key`, nenhuma consulta à conta.
- AC-7 e AC-15: nenhum resumo ou detalhe criado ou alterado; I002 ou C004 `CRITICAL`/`CICS` "FAILED TO READ CARD FILE" com o cartão em `event_key`.
- AC-8 a AC-10, AC-16, AC-17: linhas de `pending_authorization_summary` e `pending_authorization_detail` com os valores dos critérios (contas com o limite de crédito do resumo dos critérios, para o limite não mudar na atualização).
- AC-14: nenhuma resposta e nenhum `auth_response_reason` com 5100 ou 5200 (D-9).

## Risks
- Suposições de `stories.md`: nenhum valor está marcado como suposição a aprovar; não há suposição pendente.
- Pré-requisito P-1 (`tasks.md`): o AC-13 e a BR-6 da 001 deixam de valer (DEC-0122); sem a atualização e a reaprovação da spec da 001, a T-04 não pode remover o teste `test_ac13_…` da 001 sem deixar o AC-13 da 001 sem teste ou com teste contrário ao texto — mitigation: as tarefas ficam retidas até P-1 ser marcado.
- O contrato real da Account & Card Master Data não existe; `lookup-card` é proposta do consumidor (D-3), como API-1 na 001 — mitigation: porta `MasterDataClient`; reconciliar quando a outra aplicação publicar o contrato; sem adaptador real a funcionalidade não vai para produção.
- O valor que representa "ativo" (`Y` na conta; a representação do indicador do cartão no parceiro) não está na spec (D-6) — mitigation: comparação isolada no `AuthorizationDecisionService` e tradução no adaptador; confirmar com a Account & Card Master Data antes de ligar o adaptador real.
- Mudança de comportamento em produção: contas com status diferente de `Y` ou sem status, antes aprovadas pela 001, passam a ser recusadas com 4300; um parceiro que não envie o status recusaria todas as solicitações com crédito suficiente — mitigation: comunicar aos solicitantes e ao emissor antes da implantação; monitorar a proporção de 4300 após a virada.
- AC-14 tem um "Dado" (Registro de fraude existente) que o sistema ainda não tem como representar (D-9) — mitigation: quando a marcação de fraude for entregue, acrescentar ao teste um Registro de fraude real.
- Nível de serviço (NFR-4: 95% em até 1 minuto, com uma consulta a mais por solicitação) não tem teste automatizado — mitigation: medir em teste de carga com o adaptador real antes da implantação.
- Criptografia e controle de acesso dependem da infraestrutura (D-10) e não têm teste aqui — mitigation: checklist de implantação; o número do cartão não vai em claro para os logs da aplicação (C004 e A005 só no `event_key` do Registro de erro, como A001 e C001).
- Constituição desatualizada para este projeto (stack, centavos, Pydantic) — mitigation: D-1 e D-2; pedir a revisão da constituição.
