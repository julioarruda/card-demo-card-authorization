# Conformance report: Parâmetros e controle do purge de autorizações

- **Feature:** 010-parametros-e-controle-do-purge-de-autorizacoes
- **Date:** 2026-12-05
- **Result:** PASS
- **Judged by:** judge 1.4.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_parametros_10_3_2_y_sao_os_efetivos verifica os parâmetros efetivos PurgeParametersDto(10,3,2,true). Código em PurgeParametersResolver.java:32-38. |
| AC-2 | ✅ | test_ac2_sem_parametros_usa_5_5_10_e_debug_desligado_sem_erro passa os quatro parâmetros nulos e obtém (5,5,10,false), sem erro. Código em PurgeParametersResolver.java:42-47. |
| AC-3 | ✅ | test_ac3_dias_0_ou_00_viram_5 testa "0" e "00", que resultam em 5. Código em PurgeParametersResolver.java:47 (aceita só de 1 a max). |
| AC-4 | ✅ | test_ac4 testa "AB", vazio e espaços: resultam em 5, sem erro. Código em PurgeParametersResolver.java:43 (exige o formato [0-9]{1,2}). |
| AC-5 | ✅ | test_ac5 testa 100, -3, 2,5 e 2.5: resultam em 5, sem erro. Código em PurgeParametersResolver.java:35,43. |
| AC-6 | ✅ | test_ac6 testa vazio, brancos, 00000 e nulos (\0) com exibição 4: as frequências efetivas são 5 e 4. Código em PurgeParametersResolver.java:36-37, cada frequência resolvida de forma independente. |
| AC-7 | ✅ | test_ac7, o caso simétrico de AC-6: as frequências efetivas são 10 e 3. Código em PurgeParametersResolver.java:36-37. |
| AC-8 | ✅ | test_ac8 testa ABCDE/X1 e -2/1,5: as frequências efetivas são 5 e 10, sem erro. Código em PurgeParametersResolver.java:43. |
| AC-9 | ✅ | test_ac9 verifica que a regra recebe PurgeRunContextDto(10, data de referência) e que só a autorização de 11 dias expira; com o padrão 5, só a de 6. Código em AuthorizationPurgeService.java:63 e no exceedsExpiry de PurgeRunContextDto. |
| AC-10 | ✅ | test_ac10 avança o relógio para D+1 antes da leitura do detalhe; a data de referência continua D e a autorização de 10 dias não expira. Código em AuthorizationPurgeService.java:62, que captura a data uma única vez. |
| AC-11 | ✅ | test_ac11_debug_ligado... confirma o rastreio logo antes de cada leitura e de cada expurgo, este com a conta; test_ac11_sem_a_regra... confirma que, sem a regra, não há rastreio de expurgo. Código em AuthorizationPurgeService.java:81,116,133,144,219-223. |
| AC-12 | ✅ | test_ac12 testa null, N, vazio, y e S: nenhuma mensagem TRACE, e o diagnóstico e o ABENDING continuam aparecendo. Código em PurgeParametersResolver.java:38 e AuthorizationPurgeService.java:193-196. |
| AC-13 | ✅ | test_ac13 verifica a sequência R×5 W R×5 W R R R F, os checkpoints RMAD0000/5 e RMAD0001/10, nenhum RMAD0002 e os 12 resumos confirmados. Código em AuthorizationPurgeService.java:96-98,162-170,184-189. |
| AC-14 | ✅ | test_ac14 grava RMAD0000 depois do 2º resumo, sem nenhum expurgo. Código em AuthorizationPurgeService.java:92-98. |
| AC-15 | ✅ | test_ac15 faz falhar a leitura do 8º resumo: término 16, resta só RMAD0000 e o trabalho fica confirmado até o 5º resumo. Código em AuthorizationPurgeService.java:193-197 e JpaPendingAuthorizationPurgeStore.java:185-197. |
| AC-16 | ✅ | test_ac16 grava 124 checkpoints e confere RMAD%04d para cada um, inclusive RMAD0006 e RMAD0123. Código em AuthorizationPurgeService.java:163,168. |
| AC-17 | ✅ | test_ac17 processa 10.001 resumos: depois de RMAD9999 vem RMAD0000. Código em AuthorizationPurgeService.java:168 (módulo 10.000). |
| AC-18 | ✅ | test_ac18 roda com debug Y e com debug N: a sequência é W W M W W M W, e as mensagens trazem as contagens 10 e 20 e as contas 10 e 20. Código em AuthorizationPurgeService.java:170-176. |
| AC-19 | ✅ | test_ac19 mostra a mensagem só depois do 10º checkpoint e checkpointsSinceMessage termina em 2. Código em AuthorizationPurgeService.java:171-175. |
| AC-20 | ✅ | test_ac20: a 1ª execução termina com 16 e fica a linha RMAD0001\|10; a 2ª lê a partir de after=10, grava RMAD0000/15 e o resultado é igual ao de uma execução sem interrupção. Código em JpaPendingAuthorizationPurgeStore.java:77-90 e AuthorizationPurgeService.java:77. |
| AC-21 | ✅ | test_ac21: a 2ª execução tem PurgeCountersDto(0,0,0,0,0,0,0). Código em AuthorizationPurgeService.java:64, que cria contadores novos a cada execução. |
| AC-22 | ✅ | test_ac22 confere 3/7 lidos, 0/0 expurgados sem a regra e 2/1 com a regra, sem nenhuma mensagem. Código em AuthorizationPurgeService.java:129,139,150,189. |
| AC-23 | ✅ | test_ac23 confere 4 detalhes lidos, 1 resumo lido e 1 resumo desde o último checkpoint. Código em AuthorizationPurgeService.java:92-93,129. |
| AC-24 | ✅ | test_ac24_falha_do_rmad0001... e test_ac24_lote_sai_com_codigo_16 passam. Código: diagnóstico em AuthorizationPurgeService.java:209-211, abend em :193-197 e saída em PurgeRunner.java:29,37-39. |
| AC-25 | ✅ | test_ac25 passa. Código em AuthorizationPurgeService.java:86-87,201-206: a mensagem traz o código do resultado, a conta do último resumo e o total de resumos lidos. |
| AC-26 | ✅ | test_ac26 roteiriza "registro não encontrado" e o término é 16. Código em AuthorizationPurgeService.java:86: tudo que não é RECORD_READ nem END_OF_DATA aborta. |
| AC-27 | ✅ | test_ac27 passa. Código em AuthorizationPurgeService.java:122-125: a mensagem traz o código, a conta e o total de detalhes lidos. |
| AC-28 | ✅ | test_ac28_expurgo_sem_sucesso_termina_com_16 cobre detalhe e resumo; test_ac28_sem_a_regra... confirma que nada é expurgado sem a regra. Código em AuthorizationPurgeService.java:135-138,146-149 e NoPendingAuthorizationPurgeRule. |
| AC-29 | ✅ | test_ac29 passa. Código em AuthorizationPurgeService.java:72-75: start com UNAVAILABLE gera a mensagem da leitura de resumo com 0 resumos lidos e termina com 16. |
| AC-30 | ✅ | test_ac30_depois_do_abending_nada_mais_e_feito cobre todas as causas. Código em AuthorizationPurgeService.java:193-197: depois do ABENDING, só o abort e o return. |
| AC-31 | ✅ | test_ac31_fim_dos_dados... e test_ac31_lote_sai_com_codigo_0 passam. Código em AuthorizationPurgeService.java:83-84,184-189 e JpaPendingAuthorizationPurgeStore.java:165-182. |
| AC-32 | ✅ | test_ac32 cobre NO_MORE_DETAILS e END_OF_DATA na leitura de detalhe. Código em AuthorizationPurgeService.java:118-121. |

## Summary

Os 32 critérios têm testes que passam e verificam de fato o que pedem: parâmetros e padrões, rastreio, checkpoints RMAD com volta a 0000, mensagem de sucesso por frequência, contadores, término 0/16 com desfazer até o último checkpoint e retomada automática. O código de AuthorizationPurgeService, PurgeParametersResolver, JpaPendingAuthorizationPurgeStore e PurgeRunner segue a spec, o plano e o contrato da tabela purge_checkpoint. Confirmei o item R-2 da revisão de código e o registro como achado low: uma exceção lançada pela regra do purge ou pelo log escapa de runPurge sem passar por abend(). Ele não falha a entrega.

## Tests

The platform ran the project's tests: 214 passed, 0 failed, 0 skipped.

## Findings

- **J-1 low — Exceção da regra do purge ou do log escapa de runPurge sem ABENDING, sem abort e sem código 16.** AuthorizationPurgeService.execute só trata falhas que chegam como PurgeStoreResultDto. Uma RuntimeException lançada por rule.isDetailToPurge, purgeDetail, isSummaryToPurge, purgeSummary (por exemplo uma falha JDBC na regra que outra funcionalidade vai entregar) ou por runLog.show sai de runPurge sem passar por abend(). Nesse caso, "CBPAUP0C ABENDING ..." não é mostrada e store.abort() não é chamado, então a transação de trabalho fica aberta no ThreadLocal. Além disso, PurgeRunner.run propaga a exceção e o processo sai com 1, e não com 16, que é o código que o agendador reconhece (US-5, NFR-5). — api/src/main/java/com/example/demo/service/AuthorizationPurgeService.java:66 (execute sem try/catch) e :131-151 (chamadas à regra sem proteção); api/src/main/java/com/example/demo/service/PurgeRunner.java:29; api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationPurgeStore.java:65 (a transação fica no ThreadLocal e só sai dele por commit ou abort). — suggestion: Em AuthorizationPurgeService.runPurge/execute, capturar RuntimeException em volta do laço e encaminhá-la para abend(...) com uma mensagem ERROR de diagnóstico que traga só o nome da classe da exceção, a conta corrente e a contagem, nunca a mensagem da exceção. Assim a execução mostra o ABENDING, chama store.abort() e devolve 16.
