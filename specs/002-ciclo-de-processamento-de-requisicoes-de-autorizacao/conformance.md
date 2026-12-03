# Conformance report: Ciclo de processamento das solicitações de autorização

- **Feature:** 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
- **Date:** 2026-12-03
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_tres_solicitacoes_uma_de_cada_vez_confirmadas_antes_da_leitura_seguinte: antes de cada leitura, verifica por JDBC, em outra thread, que o detalhe da solicitação anterior já está confirmado e que a resposta já foi enviada; o diário de chamadas segue RECEIVE, DELIVER, SEND. Código: AuthorizationCycleService.java:101-127 e o handle síncrono em :204-217. |
| AC-2 | ✅ | test_ac2_resposta_no_destino_e_com_a_correlacao_de_cada_solicitacao verifica o reply-to e a correlação de cada uma das duas solicitações; o envio é o processamento da 001, chamado em AuthorizationCycleService.java:206. |
| AC-3 | ✅ | test_ac3_seiscentas_na_fila_ciclo_le_500_e_novo_ciclo_le_as_100: 500 lidas e nenhuma 501ª leitura; fila fechada, depois acesso encerrado; o 2º ciclo é aberto depois do fim do 1º e lê as 100 restantes. Código: AuthorizationCycleService.java:102-104 e AuthorizationCycleLauncher.java:225-227 (nova verificação imediata). |
| AC-4 | ✅ | test_ac4_fila_vazia_depois_de_120_termina_sem_registro_de_erro: 121 leituras, a última vazia com espera de 5 s; NO_REQUEST_AVAILABLE; fila fechada e acesso encerrado; error_log vazio. Código: AuthorizationCycleService.java:119-122 e 128-131. |
| AC-5 | ✅ | test_ac5_solicitacao_em_4s_e_lida_e_a_espera_volta_a_5s: a solicitação que chega em 4 s é processada e as duas leituras pedem 5 s. test_ac5_adaptador_jms_le_com_espera_de_5000_ms verifica receive(5000L). Código: READ_WAIT em AuthorizationCycleService.java:108. |
| AC-6 | ✅ | test_ac6_fila_vazia_na_primeira_leitura_termina_sem_processar: uma leitura de 5 s, nenhuma solicitação processada, fila fechada e acesso encerrado, sem registro de erro. |
| AC-7 | ✅ | test_ac7_dois_ciclos_simultaneos_cada_solicitacao_lida_uma_vez: dois runCycle em paralelo sobre 800 solicitações; cada ciclo lê no máximo 500, cada solicitação é lida e respondida uma única vez e a fila termina vazia. O acesso vinculado a cada thread está em JpaAuthorizationStoreAccess.java:43-58. |
| AC-8 | ✅ | test_ac8_le_da_fila_do_gatilho_e_nao_da_fila_fixa: só a fila do gatilho é aberta e a fila fixa fica intacta. test_ac8_adaptador_jms_abre_a_fila_do_gatilho verifica createQueue(triggerQueue). Código: AuthorizationCycleService.java:73-83. |
| AC-9 | ✅ | test_ac9_acesso_obtido_depois_da_abertura_e_antes_da_primeira_leitura: o diário começa com OPEN, OBTAIN, RECEIVE e o acesso está vinculado à thread na 1ª leitura. Código: AuthorizationCycleService.java:83-94. |
| AC-10 | ✅ | test_ac10_acesso_ja_obtido_e_encerrado_e_obtido_de_novo_sem_erro: ALREADY_OBTAINED, TERMINATE, OBTAINED antes da 1ª leitura, com o acesso JPA real; sem registro de erro. Código: AuthorizationCycleService.java:151-176. |
| AC-11 | ✅ | test_ac11_fim_do_ciclo_fecha_a_fila_e_encerra_o_acesso, com os 3 términos (limite, sem solicitação, 3 falhas): fila fechada, depois acesso encerrado, e o estado confirmado não muda. Código: finally em AuthorizationCycleService.java:128-131. |
| AC-12 | ✅ | test_ac12_falha_ao_fechar_a_fila_m005_e_acesso_ainda_encerrado: M005 WARNING/MQ gravado, e o encerramento do acesso vem depois do fechamento. Código: AuthorizationCycleService.java:219-226 e 130. |
| AC-13 | ✅ | test_ac13_fila_nao_abre_m001_sem_acesso_e_sem_leitura: M001 CRITICAL com os códigos 2 e 2085, nenhuma tentativa de obter o acesso, nenhuma leitura. Código: AuthorizationCycleService.java:82-88. |
| AC-14 | ✅ | test_ac14_falha_ao_obter_acesso_i001_fecha_a_fila_sem_encerrar_acesso, na primeira obtenção e na nova tentativa: I001 CRITICAL/IMS "IMS SCHD FAILED" com o código de retorno, nenhuma leitura, fila fechada e nenhum encerramento depois da obtenção que falhou. Código: AuthorizationCycleService.java:91-94 e 179-186; ErrorLocation I001. |
| AC-15 | ✅ | test_ac15_falha_de_envio_da_10a_m004_ciclo_segue_e_ela_conta_no_limite: M004 com event_key igual ao cartão da 10ª, detalhe da 10ª desfeito, 500 tentativas de envio (nenhuma repetida), as 9 primeiras intactas, a 11ª processada e 500 lidas no total. Código: AuthorizationCycleService.java:124-126. |
| AC-16 | ✅ | test_ac16_chegada_inicia_ciclo_e_fila_vazia_nao_inicia: com a fila vazia, nenhum open; a chegada de uma solicitação inicia um ciclo, que responde; com a fila de novo vazia, nenhum novo ciclo. Os testes do adaptador cobrem o QueueBrowser sem consumir. Código: AuthorizationCycleLauncher.java:168-193; JmsRequestQueueConnector.hasPendingRequests. |
| AC-17 | ✅ | test_ac17_todo_resultado_conta_para_o_limite_de_500: os casos aprovada, recusada (4100), A004, C001 e M004 acontecem; 500 lidas, nenhuma 501ª leitura e término por REQUEST_LIMIT. |
| AC-18 | ✅ | test_ac18_falha_isolada_de_leitura_nao_conta_e_ciclo_le_a_500a: M003 gravado depois de 499 lidas; 501 leituras e 500 entregues; término por REQUEST_LIMIT. Código: AuthorizationCycleService.java:109-118. |
| AC-19 | ✅ | test_ac19_gatilho_sem_fila_grava_m001, com fila nula, vazia e só com espaços: M001 com MISSING_QUEUE_NAME, nenhuma fila aberta, nenhuma tentativa de obter o acesso. Código: AuthorizationCycleService.java:73-78. |
| AC-20 | ✅ | test_ac20_falha_ao_encerrar_acesso_grava_aviso_i005: I005 WARNING/IMS "IMS TERM FAILED" com os códigos da falha; as 30 solicitações confirmadas ficam inalteradas. Código: AuthorizationCycleService.java:188-199; ErrorLocation I005. |
| AC-21 | ✅ | test_ac21_tres_falhas_de_leitura_seguidas_terminam_o_ciclo: 3 M003, 43 leituras (nenhuma 4ª depois das falhas), 40 lidas, término por READ_FAILURES, 5 solicitações ainda pendentes e o estado das 40 confirmadas inalterado. Código: AuthorizationCycleService.java:113-116. |
| AC-22 | ✅ | test_ac22_leitura_com_solicitacao_zera_as_falhas_seguidas: sequência S,F,F,S,F,F,S,F,F,F; 3 processadas, 7 M003, término por READ_FAILURES só depois de 3 falhas seguidas. Código: AuthorizationCycleService.java:124. |

## Summary

Os 22 critérios têm testes que passam e verificam de fato o que pedem: ordem abrir → obter → ler, limite de 500, espera de 5 s, 3 falhas de leitura seguidas, I001, I005, M001, M003, M004, M005 e ciclos simultâneos. O ciclo, em AuthorizationCycleService.java:71-135, segue a UC-1 e as BR-1 a BR-12. Nenhum achado alto ou médio. Ficam dois achados baixos para uma pessoa avaliar: os arquivos da 001 foram esvaziados em vez de removidos, e a persistência passou a importar portas do serviço, uma relação que o mapa de arquitetura não tinha.

## Tests

The platform ran the project's tests: 66 passed, 0 failed, 0 skipped.

## Findings

- **J-1 low — Arquivos da 001 esvaziados em vez de removidos.** A T-08 pedia remover AuthorizationRequestReceiver, AuthorizationRequestQueue e JmsAuthorizationRequestQueue. Os três arquivos continuam no repositório, mas com 0 bytes, o que confunde quem lê o código. — Evidência da T-08: `wc -c` devolve 0 para api/src/main/java/com/example/demo/service/AuthorizationRequestReceiver.java, api/src/main/java/com/example/demo/service/AuthorizationRequestQueue.java e api/src/main/java/com/example/demo/messaging/JmsAuthorizationRequestQueue.java. — suggestion: Apagar os três arquivos do repositório (git rm). (the same mistake in several places: fix every one)
- **J-2 low — Architecture: persistência passa a importar portas do serviço.** JpaAuthorizationStoreAccess (api.persistence) implementa AuthorizationStoreAccess e lança StoreAccessException, ambas de api.service. É uma relação persistence → service que o mapa de arquitetura não tinha. — api/src/main/java/com/example/demo/repository/JpaAuthorizationStoreAccess.java: imports com.example.demo.service.AuthorizationStoreAccess e com.example.demo.service.StoreAccessException; o bloco de arquitetura aponta "new imports api.persistence → api.service (2): a relation the map does not have". — suggestion: Decisão de uma pessoa: registrar no mapa a relação persistence → service (porta e adaptador) ou mover o adaptador para um pacote de adaptadores já mapeado.
