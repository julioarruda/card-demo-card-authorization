# Conformance report: Autorizar ou recusar uma solicitação de autorização de cartão em tempo real

- **Feature:** 001-autorizar-ou-recusar-cartao-em-tempo-real
- **Date:** 2026-12-03
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_aprova_com_resumo_e_credito_disponivel compara a resposta exata 00/0000/3000.00 com resumo 5000/1200. Código: AuthorizationDecisionService.decide, com o resumo lido em AuthorizationProcessingService.java:237. |
| AC-2 | ✅ | test_ac2_aprova_sem_resumo_pelo_saldo_da_conta: conta com 2000/500 e sem resumo, resposta 00/0000/1000.00. Fórmula da conta em AuthorizationDecisionService.decide. |
| AC-3 | ✅ | test_ac3_aprova_valor_igual_ao_credito_disponivel: 1500 com disponível de 1500 é aprovado pelo valor total. |
| AC-4 | ✅ | test_ac4_resposta_seis_campos_e_formato_do_valor verifica os seis campos em ordem, "3000.00" e "0.00". Código: AuthorizationResponseFormatter.java:44-58. |
| AC-5 | ✅ | test_ac5_resposta_no_reply_to_com_mesma_correlacao verifica a porta (replyTo e correlationId) e o adaptador JMS (createQueue do reply-to, setJMSCorrelationID). Código: JmsAuthorizationReplySender.java:45-48 e AuthorizationProcessingService.java:292-308. |
| AC-6 | ✅ | test_ac6_resposta_nao_persistente_validade_50s: NON_PERSISTENT e TTL de 50000 ms no produtor. Código: JmsAuthorizationReplySender.java:42-44. |
| AC-7 | ✅ | test_ac7_credito_ou_estorno_tratado_como_debito: código de processamento 200000 e tipo C, ambos recusados com 4100. A decisão ignora tipo e código de processamento. |
| AC-8 | ✅ | test_ac8_cartao_fora_da_xref_recusa_3100: resposta 05/3100/0.00. Código: AuthorizationProcessingService.java:131-135 e 172-175. |
| AC-9 | ✅ | test_ac9_conta_nao_encontrada_recusa_3100_com_e_sem_resumo cobre os dois casos. Código: AuthorizationProcessingService.java:182-185. |
| AC-10 | ✅ | test_ac10_recusa_4100_quando_excede_resumo: 100.01 contra disponível de 100, resposta 05/4100/0.00. |
| AC-11 | ✅ | test_ac11_recusa_4100_sem_resumo: conta com 2000/1900, solicitação de 150, resposta 05/4100. |
| AC-12 | ✅ | test_ac12_credito_disponivel_vem_do_resumo: recusa 4100, e o detalhe traz o limite 5000 e o saldo 4900 do resumo. |
| AC-13 | ✅ | test_ac13_status_da_conta_nao_entra_na_decisao: contas com status N e C são aprovadas e nenhum motivo 42xx/43xx/51xx/52xx é emitido. |
| AC-14 | ✅ | test_ac14_aprovacao_atualiza_resumo_existente verifica as contagens, os valores, saldo de saque 0 e os totais de recusadas inalterados. Código: PendingAuthorizationService.java:124-140. |
| AC-15 | ✅ | test_ac15_aprovacao_cria_resumo verifica todos os campos do resumo criado. Código: PendingAuthorizationService.java:112-134. |
| AC-16 | ✅ | test_ac16_recusa_soma_totais_de_recusadas: recusadas 2/700, saldo e aprovadas inalterados. Código: PendingAuthorizationService.java:135-139. |
| AC-17 | ✅ | test_ac17_detalhe_com_dados_da_decisao verifica os campos copiados, a data e a hora originais e as do sistema, P/D, saldo 1200 (e não 1500), a conta sem resumo e a ausência de coluna A/R/H/C. Código: PendingAuthorizationService.java:92-109 e 142-173. |
| AC-18 | ✅ | test_ac18_cartao_fora_da_xref_nao_grava_nada: resumos inalterados e zero detalhes. Não há transação de gravação (AuthorizationProcessingService.java:131-136). |
| AC-19 | ✅ | test_ac19_valor_invalido_rejeita_9000_e_avisa_a004, parametrizado com ABC, vazio, negativo, 11 dígitos inteiros e 3 casas decimais: resposta 05/9000/0.00 e verificação por assertInvalidRequestRejected. Código: AuthorizationRequestParser.java:62-87, AuthorizationProcessingService.java:116-121 e ErrorLocation.A004 (WARNING, APP). |
| AC-20 | ✅ | test_ac20_sem_id_da_transacao_rejeita compara a resposta exata card+",,"+TIME+",05,9000,0.00". |
| AC-21 | ✅ | test_ac21_id_repetido_ou_qualquer_formato_e_decidido: ID repetido e ID em formato livre são decididos, com 3 detalhes e nenhum A004. |
| AC-22 | ✅ | test_ac22_valor_zero_rejeita com "0" e "0.00": 05/9000, resumo inalterado e aviso A004. Código: AuthorizationRequestParser.java:86. |
| AC-23 | ✅ | test_ac23_aviso_a001_cartao_nao_encontrado: WARNING, mensagem, chave igual ao cartão, COPAUA0C/CP00. Código: AuthorizationProcessingService.java:173. |
| AC-24 | ✅ | test_ac24_aviso_a002_conta_nao_encontrada: aviso A002, recusa 3100, resumo inalterado e zero detalhes. |
| AC-25 | ✅ | test_ac25_aviso_a003_cliente_nao_encontrado_e_segue: aprova 0000 e recusa 4100, com dois avisos A003 e detalhes gravados. Código: AuthorizationProcessingService.java:187-192. |
| AC-26 | ✅ | test_ac26_falha_tecnica_de_consulta_critico_e_9000 com C001, C002, C003 e I002: CRITICAL, mensagem literal, COPAUA0C/CP00, 05/9000 e nada gravado. Código: AuthorizationProcessingService.java:197-203, 236-240 e 325-331. |
| AC-27 | ✅ | test_ac27_falha_de_gravacao_desfaz_e_responde_9000 com quatro cenários (I003 na atualização e na criação, I004 na aprovação e na recusa): rollback, 05/9000 e nenhum 00 enviado. Código: AuthorizationProcessingService.java:247-256 e 341-357. |
| AC-28 | ✅ | test_ac28_falha_de_envio_m004_desfaz_registros: uma tentativa por solicitação, M004 com a chave igual ao cartão, resumo restaurado ou inexistente e zero detalhes. Código: AuthorizationProcessingService.java:144-147 e 258-262. |
| AC-29 | ✅ | test_ac29_segunda_solicitacao_nao_afeta_a_primeira verifica que o detalhe está gravado no envio e ainda não está confirmado fora da unidade, e que a primeira solicitação fica intacta após falha de envio, falha de consulta e recusa. |
| AC-30 | ✅ | test_ac30_resumo_bloqueado_alem_da_espera_e_falha_tecnica: padrão de 10000 ms em application.properties, espera medida, I002 crítico, 05/9000 e nada gravado. Código: PendingAuthorizationSummaryRepository.java:59-86. |
| AC-31 | ✅ | test_ac31_limites_do_resumo_recebem_os_da_conta: o resumo fica com 6000/800. Código: PendingAuthorizationService.java:126-127. |
| AC-32 | ✅ | test_ac32_conta_nao_encontrada_nao_altera_resumo: resumo idêntico, um único resumo e zero detalhes. |
| AC-33 | ✅ | test_ac33_conta_com_100000_detalhes_registra_normalmente semeia 100000 detalhes, aprova, grava o 100001º e não registra erro. O serviço não conta detalhes. |
| AC-34 | ✅ | test_ac34_sem_data_sem_hora_ou_cartao_sem_16_digitos_rejeita: seis casos com resposta e chave do evento como chegaram, código de autorização vazio sem hora, e a data em formato livre aceita com os campos copiados. |
| AC-35 | ✅ | test_ac35_mais_de_500_posicoes_rejeita_e_500_aceita: 501 posições são rejeitadas e 500 são aceitas. Código: AuthorizationRequestParser.java:62. |
| AC-36 | ✅ | test_ac36_falha_ao_abrir_fila_m001_encerra_recepcao: M001 CRITICAL/MQ com os códigos 2/2085, receptor parado e nenhuma leitura. Código: AuthorizationRequestReceiver.java:73-84. |
| AC-37 | ✅ | test_ac37_falha_de_leitura_m003_e_fila_vazia_sem_erro: as leituras vazias não geram registro e há um único M003. Código: AuthorizationRequestReceiver.java:154-175 e 188-201. |
| AC-38 | ✅ | test_ac38_falha_ao_fechar_fila_aviso_m005: M005 WARNING/MQ, resumo e detalhe confirmados inalterados. Código: AuthorizationRequestReceiver.java:120-131. |

## Summary

Os 38 critérios estão atendidos: cada um tem teste aprovado que verifica de fato o que o critério diz (respostas exatas, estado do resumo e do detalhe, registros de erro com código, nível, mensagem e chave), e o código faz o que é pedido (AuthorizationProcessingService, PendingAuthorizationService, AuthorizationRequestParser, AuthorizationResponseFormatter, AuthorizationRequestReceiver, JmsAuthorizationReplySender). As tabelas seguem contracts.yaml e o catálogo de erros segue NFR-5. Não há achado alto nem médio. Ficam três achados baixos: uma corrida na releitura do resumo entre a decisão e a gravação; a unicidade (conta, data, hora em ms) do detalhe, que pode recusar com 9000 uma solicitação válida no mesmo milissegundo; e a nota de arquitetura sobre spring-jms e jakarta.jms-api. Os arquivos .nfs* apontados pela revisão (R-3) não estão mais na árvore nem na lista da mudança.

## Tests

The platform ran the project's tests: 39 passed, 0 failed, 0 skipped.

## Findings

- **J-1 low — Resumo lido duas vezes: a decisão e a gravação podem usar resumos diferentes.** A unidade de trabalho lê o resumo com bloqueio e decide com ele (ou com a conta, se ele não existe). Depois, PendingAuthorizationService.register lê o resumo de novo. Se outro processamento cria e confirma o primeiro resumo da conta entre as duas leituras, a decisão usa a fórmula da conta, embora já exista resumo (BR-2). A gravação, por sua vez, soma sobre o resumo novo e grava no detalhe o limite e o saldo do resumo, e não os usados na decisão (AC-17). A nova tentativa do D-7 só cobre a violação de chave única, que não acontece nesse caso. O risco existe porque solicitações podem rodar em paralelo (NFR-4). — AuthorizationProcessingService.java:237 (primeira leitura e decisão em 243) e PendingAuthorizationService.java:89-101 (segunda leitura, que define creditLimitUsed/creditBalanceUsed e o resumo atualizado). — suggestion: Passar a register o resumo já lido e bloqueado em runUnit (ou null), sem nova leitura, e usar os valores da Decision (creditLimit/creditBalance) para o detalhe. Na ausência de resumo, manter a nova tentativa por chave duplicada.
- **J-2 low — A unicidade (conta, data, hora em ms) do detalhe pode recusar com 9000 uma solicitação válida.** O detalhe tem a restrição UNIQUE (account_id, authorization_date, authorization_time), e a hora tem precisão de milissegundos. Duas solicitações seguidas da mesma conta que caiam no mesmo milissegundo violam a restrição. A segunda vira I004 e recebe 05/9000, quando deveria ser decidida e registrada (BR-12, AC-17). Os próprios testes precisam de pauseForDistinctTimestamp() entre solicitações da mesma conta para não cair nesse caso. — V1__Create_pending_authorization_tables.sql:57; PendingAuthorizationService.java:106-109 e 147; chamadas a pauseForDistinctTimestamp() em AuthorizationAcceptanceTest.java:206, 235, 710, 712, 1149, 1158 e 1167. — suggestion: Garantir uma hora de autorização distinta por conta, sem descartar a solicitação. Por exemplo, ao gravar sob o bloqueio do resumo, se já existe detalhe da conta com a mesma data e hora, avançar 1 ms. Outra saída é levar a dúvida a quem aprovou o plano e remover a restrição, deixando o id como identidade.
- **J-3 low — Architecture: novas dependências externas spring-jms e jakarta.jms-api.** A mudança adiciona duas dependências Maven externas que o mapa de arquitetura ainda não registra. Elas estão previstas no plano (D-2, T-02): é só uma nota para quem mantém o mapa. — api/pom.xml:45-53; bloco <architecture>: maven:jakarta.jms:jakarta.jms-api e maven:org.springframework:spring-jms. — suggestion: Registrar spring-jms e jakarta.jms-api no mapa de arquitetura do componente api.
