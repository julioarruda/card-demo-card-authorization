# Conformance report: Purge de autorizações pendentes expiradas

- **Feature:** 011-purge-de-autorizacoes-expiradas
- **Date:** 2026-12-05
- **Result:** PASS
- **Judged by:** judge 1.4.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_exclui_detalhes_com_idade_acima_do_prazo_e_mantem_o_recente confere as datas restantes e a linha inalterada; ExpiredAuthorizationPurgeService.java:144-147,170-172 |
| AC-2 | ✅ | test_ac2_idade_igual_ao_prazo_mantem_e_hora_nao_conta (horas 23:59/00:01, totais 1/70,00); ExpiredAuthorizationPurgeService.java:171 usa só a data com `>` |
| AC-3 | ✅ | test_ac3_idade_em_dias_corridos_reais_na_virada_do_ano (relógio 2026-01-02); ChronoUnit.DAYS.between em ExpiredAuthorizationPurgeService.java:171 |
| AC-4 | ✅ | test_ac4_exclusao_de_aprovada_subtrai_contagem_e_valor_aprovado (1/100,00 e, com prazo 9, recusadas 1/80,00 inalteradas); ExpiredAuthorizationPurgeService.java:148-150; PendingAuthorizationSummaryRepository.java:47-54 |
| AC-5 | ✅ | test_ac5_exclusao_de_recusada_subtrai_contagem_e_valor_da_transacao; ExpiredAuthorizationPurgeService.java:151-153 (valor da transação) |
| AC-6 | ✅ | test_ac6_resumo_com_detalhe_restante_fica_com_totais_ajustados_e_demais_dados compara customer_id, limites e saldos; o UPDATE toca só as 4 colunas de totais (PendingAuthorizationSummaryRepository.java:48-51) |
| AC-7 | ✅ | test_ac7_resumo_sem_detalhes_restantes_e_excluido; ExpiredAuthorizationPurgeService.java:159-162 |
| AC-8 | ✅ | test_ac8_resumo_com_recusada_restante_e_mantido_com_aprovadas_zero (totais 0/0,00 e 1/40,00); ExpiredAuthorizationPurgeService.java:163-166 |
| AC-9 | ✅ | test_ac9_resumo_sem_nenhum_detalhe_e_excluido_sem_aviso (resumo nulo, error_log vazio); deleted == read == 0 em ExpiredAuthorizationPurgeService.java:159 |
| AC-10 | ✅ | test_ac10_prazo_informado_de_9_dias; PurgeParameters.java:29-50 |
| AC-11 | ✅ | test_ac11_prazo_ausente_zero_ou_nao_numerico_usa_5_dias (null, "", "0", "AB"); PurgeParameters.java:30-49 |
| AC-12 | ✅ | test_ac12_prazo_acima_de_99_usa_5_dias; PurgeParameters.java:44-46 |
| AC-13 | ✅ | test_ac13_fim_dos_resumos_confirma_e_retorna_0 lê o confirmado por uma conexão nova, cobre o caso sem resumos e passa pelo lançador; ExpiredAuthorizationPurgeService.java:113-115; ExpiredAuthorizationPurgeLauncher.java:31-40 |
| AC-14 | ✅ | test_ac14_falha_na_leitura_do_terceiro_resumo_desfaz_e_retorna_16 (snapshot igual, 3 leituras, P001 com a conta do 2º e summaries_read=2, P008); ExpiredAuthorizationPurgeService.java:94-101,116-121,205-206 |
| AC-15 | ✅ | test_ac15_falha_na_leitura_de_detalhe_desfaz_e_retorna_16 (P002, details_read=1, totais restaurados); ExpiredAuthorizationPurgeService.java:135,207-208 |
| AC-16 | ✅ | test_ac16_falha_na_exclusao_de_detalhe_desfaz_e_retorna_16, pelo serviço e pelo lançador (exit 16); P003 em ExpiredAuthorizationPurgeService.java:145 |
| AC-17 | ✅ | test_ac17_falha_na_exclusao_do_resumo_desfaz_e_retorna_16 (2 exclusões desfeitas, P005); ExpiredAuthorizationPurgeService.java:161 |
| AC-18 | ✅ | test_ac18_falha_na_gravacao_dos_totais_desfaz_e_retorna_16 (P004); ExpiredAuthorizationPurgeService.java:164-165 |
| AC-19 | ✅ | test_ac19_nova_execucao_apos_falha_chega_ao_resultado_sem_falha (conta já confirmada não é reajustada, conta-base com o resultado de AC-6); retomada por readNextSummary sobre os dados restantes |
| AC-20 | ✅ | test_ac20_confirmacao_a_cada_2_resumos_mantem_o_confirmado; ExpiredAuthorizationPurgeService.java:105-111 |
| AC-21 | ✅ | test_ac21_frequencia_de_confirmacao_invalida_usa_5_resumos (null, "", "0", " ", "AB", "150"); PurgeParameters.java:25 |
| AC-22 | ✅ | test_ac22_mensagem_de_acompanhamento_a_cada_n_confirmacoes (duas P007, com 2 e 4 resumos e a conta; padrão 10 com 11 e 9 resumos); ExpiredAuthorizationPurgeService.java:180-186 |
| AC-23 | ✅ | test_ac23_falha_na_confirmacao_registra_erro_e_retorna_16 (falha em beforeCommit, P006 com a conta do 5º resumo e summaries_read=5, 6º resumo não lido); ExpiredAuthorizationPurgeService.java:174-177,205-206 |

## Summary

Os 23 critérios têm teste que passa e que verifica de fato o que o critério pede. Os testes leem o banco por JDBC e usam o adaptador JPA real por trás do ScriptedPurgeStore. O código de ExpiredAuthorizationPurgeService segue a spec: dias corridos com `>`, BR-5 por código 00 ou outro, exclusão do resumo quando deleted == read, confirmação por grupo, P007 a cada N confirmações e P001 a P006 + P008 com retorno 16. Os parâmetros e o lançador também seguem a spec e o contrato. O FIX-2-1 (`@ConditionalOnWebApplication` em SecurityConfig) está correto e se limita ao que bloqueava. Fica só um achado baixo, o R-1 da revisão: o purge para sempre no mesmo resumo quando os totais já estão divergentes.

## Tests

The platform ran the project's tests: 201 passed, 0 failed, 0 skipped.

## Findings

- **J-1 low — Totais já divergentes travam o purge no mesmo resumo a cada execução.** A BR-5 manda subtrair sem conferir os totais. Só que a tabela da 001 tem CHECK (approved_auth_count >= 0) e CHECK (declined_auth_count >= 0). Se um resumo tem contagem menor que o número de detalhes expirados excluídos, o UPDATE relativo fere a restrição. O resultado é um P004 com retorno 16, e o grupo é desfeito. Toda nova execução falha no mesmo resumo, e as contas de ID maior nunca são purgadas. Isso só acontece com totais já inconsistentes (por exemplo, dados migrados), nunca com os mantidos pela 001 e pela 003. — api/src/main/java/com/example/demo/repository/PendingAuthorizationSummaryRepository.java:47-54 (subtração sem piso); api/src/main/resources/db/migration/V1__Create_pending_authorization_tables.sql:17-18 (CHECK >= 0); api/src/main/java/com/example/demo/service/ExpiredAuthorizationPurgeService.java:163-166 — suggestion: Levar a uma pessoa: aceitar e documentar que o purge para com P004 até alguém corrigir os totais à mão, ou mudar a BR-5 ou o esquema (piso em zero, ou remover as restrições). Nenhuma das opções cabe à equipe sem uma decisão.
