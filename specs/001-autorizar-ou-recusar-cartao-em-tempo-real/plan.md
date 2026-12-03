# Plan: Autorizar ou recusar uma solicitação de autorização de cartão em tempo real

- **Feature:** 001-autorizar-ou-recusar-cartao-em-tempo-real
- **Spec:** specs/001-autorizar-ou-recusar-cartao-em-tempo-real/spec.md

## Technical summary
A funcionalidade é construída só no componente `api` (Java 21, Spring Boot 3.5, JPA, Flyway); o componente `web` não muda, porque a spec não tem tela. Um receptor (`AuthorizationRequestReceiver`) abre a Fila MQ de requisição (EXT-1), lê cada solicitação e a entrega ao `AuthorizationProcessingService`, que separa e valida os campos, consulta referência cruzada, conta e cliente por um cliente atrás de contrato (EXT-4, com substituto enquanto a outra aplicação não existe), bloqueia o resumo da conta (espera máxima de 10 s), decide, grava resumo e detalhe, envia a resposta (EXT-2) e só então confirma a transação de banco: uma transação por solicitação. Avisos e erros críticos vão para a tabela `error_log` em transação própria, para sobreviverem ao rollback da solicitação. As filas ficam atrás de duas portas (`AuthorizationRequestQueue`, `AuthorizationReplySender`) com adaptadores JMS; os testes de aceitação usam substitutos em memória dessas portas e H2.

## Constitution compliance
- [x] Spec approved and with no open questions
- [x] Every AC has a test strategy (table below)
- [x] No new dependency, or justified in Decisions — `spring-jms` e `jakarta.jms-api`, justificadas em D-2
- [ ] Monetary values in cents — não atendido: a spec exige decimal exato com duas casas (BR-17, NFR-1, DEC-0048); ver D-3
- [ ] Inputs validated by Pydantic; correct HTTP status codes — não se aplica: o componente é Java e a entrada é uma mensagem de fila, não HTTP; a validação é feita pelo `AuthorizationRequestParser` e o "status" é o par código de resposta/motivo da spec; ver D-1
- Stack da constituição (Python, FastAPI, pytest; nomes de domínio em português): não atendido; segue-se o componente `api` declarado em `context.md` (Java Spring Boot, `mvn -q test`) e a convenção de nomes em inglês do `api/archetype.md`; ver D-1 e Riscos.

## Affected components
Todos os arquivos são do componente **api**, com o caminho completo a partir da raiz do repositório. O componente **web** não é afetado.

| Component | File | Change |
| --- | --- | --- |
| api | `api/pom.xml` | Adiciona `spring-jms` e `jakarta.jms-api` (D-2) |
| api | `api/src/main/resources/application.properties` | Propriedades `authorization.*` (espera do bloqueio 10 s, validade da resposta 50 s, tamanho aceito 500, fila, nº de consumidores, receptor ligado/desligado) |
| api | `api/src/main/java/com/example/demo/config/AuthorizationProperties.java` | Novo: leitura das propriedades acima |
| api | `api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql` | Novo: `pending_authorization_summary`, `pending_authorization_detail` |
| api | `api/src/main/resources/db/migration/V2__Create_error_log_table.sql` | Novo: `error_log` |
| api | `api/src/main/java/com/example/demo/entity/PendingAuthorizationSummary.java`, `api/src/main/java/com/example/demo/entity/PendingAuthorizationDetail.java`, `api/src/main/java/com/example/demo/entity/ErrorLog.java` | Novos |
| api | `api/src/main/java/com/example/demo/enums/ResponseCode.java`, `api/src/main/java/com/example/demo/enums/ReasonCode.java`, `api/src/main/java/com/example/demo/enums/MatchStatus.java`, `api/src/main/java/com/example/demo/enums/ErrorLevel.java`, `api/src/main/java/com/example/demo/enums/ErrorSubsystem.java`, `api/src/main/java/com/example/demo/enums/ErrorLocation.java` | Novos; `ErrorLocation` é o catálogo código/mensagem/nível/subsistema (A001–A004, C001–C003, I002–I004, M001, M003–M005) |
| api | `api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java`, `api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java`, `api/src/main/java/com/example/demo/repository/ErrorLogRepository.java` | Novos; o do resumo tem a leitura com bloqueio e tempo de espera |
| api | `api/src/main/java/com/example/demo/dto/AuthorizationRequestDto.java`, `api/src/main/java/com/example/demo/dto/AuthorizationResponseDto.java`, `api/src/main/java/com/example/demo/dto/InboundAuthorizationMessageDto.java`, `api/src/main/java/com/example/demo/dto/CardXrefDto.java`, `api/src/main/java/com/example/demo/dto/AccountDto.java`, `api/src/main/java/com/example/demo/dto/CustomerDto.java` | Novos |
| api | `api/src/main/java/com/example/demo/service/AuthorizationRequestParser.java`, `api/src/main/java/com/example/demo/service/AuthorizationResponseFormatter.java` | Novos: separação e validação (BR-14); montagem da resposta (AC-4, BR-13) |
| api | `api/src/main/java/com/example/demo/service/AuthorizationDecisionService.java` | Novo: crédito disponível e decisão (BR-2 a BR-7) |
| api | `api/src/main/java/com/example/demo/service/PendingAuthorizationService.java` | Novo: bloqueio, atualização/criação do resumo e detalhe (BR-9 a BR-12) |
| api | `api/src/main/java/com/example/demo/service/ErrorLogService.java` | Novo: grava o Registro de erro em transação própria |
| api | `api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java` | Novo: a unidade de trabalho de uma solicitação (UC-1, passos 2 a 10) |
| api | `api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java` | Novo: abertura, leitura e fechamento da fila de requisição |
| api | `api/src/main/java/com/example/demo/service/MasterDataClient.java`, `api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java`, `api/src/main/java/com/example/demo/service/AuthorizationReplySender.java` | Novos: portas (interfaces) e suas exceções de falha técnica |
| api | `api/src/main/java/com/example/demo/client/StandInMasterDataClient.java` | Novo: substituto em memória de EXT-4, que honra API-1 |
| api | `api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java`, `api/src/main/java/com/example/demo/messaging/JmsAuthorizationReplySender.java` | Novos: adaptadores JMS de EVT-1 e EVT-2 |
| api | `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java`, `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` | Novos: testes de aceitação |
| api | `api/src/test/java/com/example/demo/authorization/support/FakeMasterDataClient.java`, `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationRequestQueue.java`, `api/src/test/java/com/example/demo/authorization/support/FakeAuthorizationReplySender.java`, `api/src/test/resources/application-test.properties` | Novos: substitutos de teste das portas e configuração de teste |

## Contracts
Forma técnica completa em `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/contracts.yaml`. Não há API exposta.

| Tipo | Id | Direção / contraparte | Canal ou rota | Conteúdo | Erros |
| --- | --- | --- | --- | --- | --- |
| Evento | EVT-1 | consumido / EXT-1 | Fila MQ de requisição de autorização | `AuthorizationRequest`: texto delimitado por vírgulas, até 500 posições, 18 campos na ordem do legado (D-6); reply-to e correlação no cabeçalho | inválida → resposta 05/9000 + aviso A004; M001, M003, M005 na fila |
| Evento | EVT-2 | publicado / EXT-2 | Fila do reply-to da solicitação | `AuthorizationResponse`: `cartão,ID da transação,código de autorização,código de resposta,motivo,valor aprovado`; não persistente, validade 50 s, mesma correlação | falha de envio → M004 e rollback |
| API | API-1 `lookup-card-xref` | consumida / EXT-4 | POST `/card-xrefs/lookup` | `CardXrefLookup` → `CardXref` | 404 `card_xref_not_found` |
| API | API-1 `get-account` | consumida / EXT-4 | GET `/accounts/{account_id}` | → `Account` | 404 `account_not_found` |
| API | API-1 `get-customer` | consumida / EXT-4 | GET `/customers/{customer_id}` | → `Customer` | 404 `customer_not_found` |

Na porta `MasterDataClient`, "não encontrado" é `Optional.empty()` e qualquer outra falha é `MasterDataAccessException` (falha técnica: C001, C002, C003).

Valor aprovado na resposta: `BigDecimal` com escala 2, sem separador de milhar, ponto decimal, sem preenchimento à esquerda (`0.00`, `3000.00`), como nos exemplos de AC-4.

## Data model
- `pending_authorization_summary` (ENT-3): chave `account_id`; limites `numeric(12,2)`; saldos e totais `numeric(15,2)`; contagens `integer`.
- `pending_authorization_detail` (ENT-4): chave técnica `id` (identidade); `account_id` referencia o resumo; unicidade em (`account_id`, `authorization_date`, `authorization_time`), a identidade da spec; `authorization_time` em `HHMMSSmmm` (DEC-0024, NFR-1); `match_status` P ou D; `auth_fraud` e `fraud_report_date` ficam nulos (fora do escopo); sem coluna de status de registro A/R/H/C (DEC-0088). Os campos copiados sem validação (data e hora originais, ID da transação, demais dados da solicitação) são `varchar(500)`, o tamanho aceito da solicitação.
- `error_log` (ENT-7): `level` = `WARNING` | `CRITICAL`; `subsystem` = `APP` (A001–A004), `CICS` (C001–C003), `IMS` (I002–I004), `MQ` (M001, M003–M005), como no legado; `program_id` = `COPAUA0C`, `transaction_id` = `CP00`; dois códigos de erro em `error_code_1` e `error_code_2`.
- Nenhuma tabela para referência cruzada, conta ou cliente: pertencem a EXT-4 (NFR-2).

## Decisions
- **D-1** Stack e convenções do componente `api` (Java 21, Spring Boot, JUnit 5, nomes em inglês, camadas do `api/archetype.md`) — reason: é o componente declarado em `context.md` e o código que existe; a constituição descreve Python/FastAPI, que não existe neste repositório — rejected alternative: criar um serviço Python ao lado.
- **D-2** Novas dependências `org.springframework:spring-jms` e `jakarta.jms:jakarta.jms-api` (versões geridas pelo Spring Boot), apesar de o arquétipo pedir para não alterar o `pom.xml` — reason: a entrada e a saída da spec são filas MQ com reply-to, correlação, validade e não persistência (AC-5, AC-6), e o arquétipo não traz cliente de mensageria; o adaptador usa só a API JMS, e a biblioteca do broker (a do MQ do legado) entra na implantação — rejected alternative: expor um endpoint REST, que muda o que os solicitantes recebem (CLM-0391).
- **D-3** Valores monetários em `BigDecimal` escala 2 e `numeric(n,2)`, sem ponto flutuante; arredondamento só na gravação — reason: BR-17, NFR-1, DEC-0048 e o formato da resposta — rejected alternative: centavos inteiros da constituição, que contraria a decisão do negócio.
- **D-4** Uma transação de banco por solicitação (`TransactionTemplate`): leitura do resumo com bloqueio pessimista → decisão → gravação → `flush` → envio da resposta → commit; falha de envio dentro da transação provoca rollback (AC-28, BR-16) — reason: é a ordem de DEC-0096 e DEC-0103 — rejected alternative: transação distribuída (XA) entre banco e fila, desnecessária para os critérios.
- **D-5** `ErrorLogService` grava com `Propagation.REQUIRES_NEW` e também emite log estruturado (sem o número do cartão em claro) — reason: o registro tem de existir depois do rollback (AC-26 a AC-28) e ser centralizado e estruturado (NFR-5, DEC-0002) — rejected alternative: só log em arquivo, não verificável nos testes.
- **D-6** O parser separa a solicitação por vírgula em 18 posições, na ordem de CLM-0353: "tipo e origem da mensagem" ocupa 2 posições e "dados do comerciante" 5 (ID, nome, cidade, estado, CEP); os valores são copiados sem `trim`; campo "ausente" é vazio ou só espaços; o valor aceita `^[0-9]{1,10}([.][0-9]{1,2})?$` e tem de ser maior que zero; o tamanho é contado em caracteres — reason: preservar o contrato de entrada (DEC-0102) — rejected alternative: JSON, que muda o contrato.
- **D-7** Espera pelo resumo bloqueado: `SELECT ... FOR UPDATE` com tempo configurável, padrão 10 000 ms (`SET LOCAL lock_timeout` no PostgreSQL, `jakarta.persistence.lock.timeout` no H2); estouro vira I002 (AC-30). Criação concorrente do primeiro resumo de uma conta: em chave duplicada, a unidade é desfeita e reexecutada uma vez — reason: DEC-0078 e NFR-4 (solicitações simultâneas) — rejected alternative: bloqueio otimista, que não emula a espera.
- **D-8** A data e a hora originais do detalhe são gravadas como texto, como chegaram — reason: AC-34 só verifica a presença e AC-17 pede os valores informados — rejected alternative: coluna `date`, que faria uma solicitação válida falhar na gravação.
- **D-9** Receptor próprio (`SmartLifecycle`, N consumidores) em vez de `@JmsListener` — reason: AC-36 a AC-38 exigem registrar abertura, leitura e fechamento da fila; após M001 a recepção termina; após M003 a tentativa termina e a recepção segue na próxima leitura (equivalente ao redisparo do legado); consumo com confirmação automática, sem reentrega — rejected alternative: contêiner de listener do Spring, que esconde essas falhas.
- **D-10** Solicitação sem reply-to: tratada como falha de envio (M004, AC-28) — reason: a precondição de UC-1 não foi cumprida e não há para onde responder.
- **D-11** API-1 é o contrato do lado consumidor, com `StandInMasterDataClient` em memória; o adaptador real de EXT-4 não faz parte desta entrega — reason: `context.md` pede cliente atrás de contrato e substituto enquanto a outra aplicação não existe; o cartão vai no corpo, não na URL (NFR-3) — rejected alternative: tabelas locais de conta/cartão/cliente (proibido por NFR-2).
- **D-12** Criptografia em repouso e em trânsito (NFR-3, DEC-0051) e restrição de quem envia solicitações e lê os registros (DEC-0080, DEC-0107 a DEC-0111) ficam na configuração da infraestrutura (banco, TLS, autorização no broker, provedor de identidade); o código não cria operação de leitura nem tela — reason: nenhum critério pede operação de acesso — rejected alternative: criptografia por coluna e endpoints de consulta, além da spec.
- **D-13** Pacotes novos `client/` e `messaging/` — reason: o arquétipo não tem camada de integração — rejected alternative: pôr adaptadores em `service/`.

## Test strategy
Arquivos: `api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java` (Spring Boot + H2 + substitutos das portas) e `api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java` (adaptadores JMS com Mockito e receptor). Ambos citam o slug da feature no Javadoc da classe.

| Criterion | Test | Type |
| --- | --- | --- |
| AC-1 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac1_aprova_com_resumo_e_credito_disponivel | Integração |
| AC-2 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac2_aprova_sem_resumo_pelo_saldo_da_conta | Integração |
| AC-3 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac3_aprova_valor_igual_ao_credito_disponivel | Integração |
| AC-4 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac4_resposta_seis_campos_e_formato_do_valor | Integração |
| AC-5 | api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java::test_ac5_resposta_no_reply_to_com_mesma_correlacao | Adaptador |
| AC-6 | api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java::test_ac6_resposta_nao_persistente_validade_50s | Adaptador |
| AC-7 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac7_credito_ou_estorno_tratado_como_debito | Integração |
| AC-8 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac8_cartao_fora_da_xref_recusa_3100 | Integração |
| AC-9 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac9_conta_nao_encontrada_recusa_3100_com_e_sem_resumo | Integração |
| AC-10 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac10_recusa_4100_quando_excede_resumo | Integração |
| AC-11 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac11_recusa_4100_sem_resumo | Integração |
| AC-12 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac12_credito_disponivel_vem_do_resumo | Integração |
| AC-13 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac13_status_da_conta_nao_entra_na_decisao | Integração |
| AC-14 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac14_aprovacao_atualiza_resumo_existente | Integração |
| AC-15 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac15_aprovacao_cria_resumo | Integração |
| AC-16 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac16_recusa_soma_totais_de_recusadas | Integração |
| AC-17 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac17_detalhe_com_dados_da_decisao | Integração |
| AC-18 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac18_cartao_fora_da_xref_nao_grava_nada | Integração |
| AC-19 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac19_valor_invalido_rejeita_9000_e_avisa_a004 (parametrizado) | Integração |
| AC-20 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac20_sem_id_da_transacao_rejeita | Integração |
| AC-21 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac21_id_repetido_ou_qualquer_formato_e_decidido | Integração |
| AC-22 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac22_valor_zero_rejeita | Integração |
| AC-23 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac23_aviso_a001_cartao_nao_encontrado | Integração |
| AC-24 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac24_aviso_a002_conta_nao_encontrada | Integração |
| AC-25 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac25_aviso_a003_cliente_nao_encontrado_e_segue | Integração |
| AC-26 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac26_falha_tecnica_de_consulta_critico_e_9000 (C001, C002, C003, I002) | Integração |
| AC-27 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac27_falha_de_gravacao_desfaz_e_responde_9000 (I003, I004) | Integração |
| AC-28 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac28_falha_de_envio_m004_desfaz_registros | Integração |
| AC-29 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac29_segunda_solicitacao_nao_afeta_a_primeira | Integração |
| AC-30 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac30_resumo_bloqueado_alem_da_espera_e_falha_tecnica (espera reduzida por propriedade; verifica o padrão de 10 s) | Integração |
| AC-31 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac31_limites_do_resumo_recebem_os_da_conta | Integração |
| AC-32 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac32_conta_nao_encontrada_nao_altera_resumo | Integração |
| AC-33 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac33_conta_com_100000_detalhes_registra_normalmente | Integração |
| AC-34 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac34_sem_data_sem_hora_ou_cartao_sem_16_digitos_rejeita | Integração |
| AC-35 | api/src/test/java/com/example/demo/authorization/AuthorizationAcceptanceTest.java::test_ac35_mais_de_500_posicoes_rejeita_e_500_aceita | Integração |
| AC-36 | api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java::test_ac36_falha_ao_abrir_fila_m001_encerra_recepcao | Receptor |
| AC-37 | api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java::test_ac37_falha_de_leitura_m003_e_fila_vazia_sem_erro | Receptor |
| AC-38 | api/src/test/java/com/example/demo/authorization/AuthorizationMessagingAcceptanceTest.java::test_ac38_falha_ao_fechar_fila_aviso_m005 | Receptor |

## Risks
- Suposições de `stories.md`: a única suposição ("US-1 não depende de outra funcionalidade") já está aprovada; não há suposição pendente de aprovação.
- Formato do valor aprovado ainda a confirmar com um sistema consumidor, inclusive se as posições suprimidas ocupam espaço (NFR-2, DEC-0098) — mitigation: formato isolado no `AuthorizationResponseFormatter`; o plano segue os exemplos de AC-4.
- A divisão de "tipo e origem da mensagem" e "dados do comerciante" em 2 e 5 posições (D-6) vem do layout do legado e não está detalhada nas fontes aceitas — mitigation: confirmar com o layout da mensagem do legado antes de ligar a fila real; o layout fica só no `AuthorizationRequestParser`.
- O contrato real de EXT-4 não existe; API-1 é proposta do consumidor (D-11) — mitigation: porta `MasterDataClient`; reconciliar quando o Account & Card Master Data publicar o contrato; sem o adaptador real a funcionalidade não vai para produção.
- O produto de MQ e sua biblioteca cliente não estão definidos (D-2); a marca "mensagem de resposta" (AC-5) depende do broker — mitigation: adaptador só com API JMS; teste de integração com o broker escolhido antes da implantação.
- Falha no commit depois de a resposta já ter sido enviada deixaria resposta sem registro (sem XA, D-4) — mitigation: `flush` antes do envio, para que erros de gravação apareçam antes; monitorar pelo Registro de erro.
- Espera de bloqueio difere entre H2 (testes) e PostgreSQL (D-7) — mitigation: tempo por propriedade e verificação em ambiente PostgreSQL.
- Dois detalhes da mesma conta no mesmo milissegundo violariam a unicidade e virariam I004 — mitigation: as solicitações de uma conta são serializadas pelo bloqueio do resumo e a hora é lida depois de obtê-lo.
- Nível de serviço (95% em até 1 minuto, NFR-4) não tem critério de aceitação nem teste neste plano — mitigation: medir em teste de carga antes da implantação.
- Criptografia e controle de acesso dependem da infraestrutura (D-12) e não têm teste automatizado aqui; DEC-0107 a DEC-0111 não aparecem nos critérios da spec — mitigation: checklist de implantação; não registrar o cartão em claro nos logs da aplicação.
- Constituição desatualizada para este projeto (stack, centavos, Pydantic) — mitigation: D-1 e D-3; pedir a revisão da constituição.
- Comportamento após M003 (a recepção continua, D-9) não está na spec — mitigation: isolado no receptor; mudar é trocar uma política.
