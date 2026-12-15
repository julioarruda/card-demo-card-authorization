# Conformance report: Parâmetros de execução do purge de autorizações, com o indicador de depuração

- **Feature:** 015-parametros-de-execucao-do-purge-de-autorizacoes
- **Date:** 2026-12-15
- **Result:** PASS
- **Judged by:** judge 1.5.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_indicador_y_emite_depuracao_de_exclusao_de_detalhe_com_a_conta (passou): confere duas linhas dd(12345678901), cada uma depois da sua leitura de detalhe; nenhuma linha de summary_delete; o resultado da AC-1/AC-6 da 011 (assertResultOfAc1 e assertBaseAccountAsAfterPurge). Código: ExpiredAuthorizationPurgeService.java:159-160. |
| AC-2 | ✅ | test_ac2_depuracao_de_leitura_so_com_a_etapa_antes_de_cada_leitura (passou): confere a sequência exata SR,DR,DD,DR,DD,DR,DR,SR, com 2 SR e 4 DR sem o ID da conta. Também mostra que a linha sai antes da leitura quando a leitura do resumo ou do detalhe falha. Código: ExpiredAuthorizationPurgeService.java:106-107,148-149. |
| AC-3 | ✅ | test_ac3_depuracao_de_exclusao_de_resumo_depois_das_de_detalhe (passou): confere a sequência SR,DR,DD,DR,DD,DR,SD,SR com a conta 10987654321, e que os dois detalhes e o resumo foram excluídos. Código: ExpiredAuthorizationPurgeService.java:173-177. |
| AC-4 | ✅ | test_ac4_indicador_diferente_de_y_nao_emite_depuracao (passou): roda com null, "", " ", N, y, S e YES; nenhuma linha purge_debug, nenhum WARN/ERROR do purge, Registro de erro vazio e o resultado da AC-1/AC-6 da 011. Código: PurgeParameters.java:33 ("Y".equals). |
| AC-5 | ✅ | test_ac5_depuracao_nao_muda_resultado_nem_mensagens_de_acompanhamento (passou): roda com Y e com N; as duas terminam com RC 0, o estado fica igual coluna a coluna e há dois P007 com summaries_read=2 e 4; só a execução com Y emite depuração. |
| AC-6 | ✅ | test_ac6_falha_na_exclusao_mantem_a_depuracao_emitida_e_retorna_16 (passou): a sequência termina na DD da exclusão que falhou e nada vem depois; o estado volta a ser o de antes da execução; P003 e P008 registrados; RC 16; nenhuma linha purge_debug no Registro de erro. Código: ExpiredAuthorizationPurgeService.java:128-133 (o caminho de falha não chama debug). |
| AC-7 | ✅ | test_ac7_quatro_parametros_na_mesma_execucao (passou): roda pelo serviço e pelo lançador com "09", "00001", "00001" e "Y"; só aprovada-antiga sai, os totais ficam 1/100,00 e 1/80,00, há um P007 com summaries_read=1 e a conta, e uma DD. Código: ExpiredAuthorizationPurgeLauncher.java:33-34. |
| AC-8 | ✅ | test_ac8_parametro_invalido_nao_muda_os_outros (passou): com "AB", frequências em branco e Y, o resultado é o da AC-1 da 011 e a depuração sai completa; com "9" e "X", só aprovada-antiga sai e nenhuma depuração é emitida. Código: PurgeParameters.java:29-33 (cada parâmetro é resolvido à parte). |
| AC-9 | ✅ | test_ac9_frequencias_de_5_posicoes_valem_pelo_numero (passou): com "00002" e "00001" e falha no quinto resumo, os quatro primeiros ficam processados, o quinto é desfeito e a ordem no Registro de erro é P007(2), P007(4), P003, P008. Código: PurgeParameters.java:36-57. |

## Summary

A entrega cumpre a spec. O indicador de depuração liga só com "Y" exato (`PurgeParameters.java:33`). As quatro linhas `purge_debug` saem antes de cada leitura e de cada exclusão, só no log no nível INFO e nunca no Registro de erro (`ExpiredAuthorizationPurgeService.java:106,148,159,176,193-197`). O lançador passa o quarto parâmetro ao serviço (`ExpiredAuthorizationPurgeLauncher.java:33-34`). Os testes de AC-1 a AC-9 passam e verificam de fato o que cada critério pede: a sequência exata das linhas e o formato de cada uma, o estado das tabelas, o Registro de erro e o código de retorno. Fica uma observação de risco baixo, de antes desta feature: o tamanho dos parâmetros numéricos não é verificado.

## Tests

The platform ran the project's tests: 221 passed, 0 failed, 0 skipped.

## Findings

No findings.

## Pre-existing findings

There before the feature's change: kept for a person, they do not fail the delivery.

- **J-1 low — Parâmetros numéricos aceitos além do tamanho de BR-1.** A NFR-3 limita os parâmetros ao tamanho da BR-1: prazo com 2 dígitos, frequências com até 5 posições; fora do permitido vale o padrão. O resolveOne não confere o tamanho e ainda apara espaços nas pontas. Por isso "009" vale 9 dias e "000002" vale 2, em vez do padrão. Nenhum critério cobre esse caso, e a regra veio da 011 sem mudança. — api/src/main/java/com/example/demo/service/PurgeParameters.java:36-57 (strip() e laço sem limite de comprimento); o código é da 011 e esta feature não o alterou. — suggestion: Uma pessoa decide se o tamanho da BR-1 deve ser imposto. Se sim: em resolveOne, usar o padrão quando o texto tiver mais de 2 posições (prazo) ou de 5 posições (frequências). Isso pede um parâmetro de tamanho máximo por campo.
