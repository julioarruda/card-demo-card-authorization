# Conformance report: Lista paginada de autorizações pendentes

- **Feature:** 008-lista-paginada-de-autorizacoes-pendentes
- **Date:** 2026-12-05
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_consulta_exibe_dados_da_007_e_pagina_1_com_cinco_autorizacoes confere os dados da 007, A1 a A5 e a linha de A1 com TX0000000001, 12/03/26, 143015, 01, A, P e 1.250,00, sem mensagem. Código em AccountAuthorizationSummaryService.java:189-195, AuthorizationListService.java:119-128 e AuthorizationListService.java:455-467. |
| AC-2 | ✅ | test_ac2_status_d_valor_aprovado_e_nada_alterado confere a linha de A2 (D, D, 0,00), a regra 00→A, e que Detalhes e Resumo ficam iguais depois de exibir, navegar e selecionar. Código em AuthorizationListRowFormatter.java:54-56 e AuthorizationListService.java:463-465 (approvedAmount). |
| AC-3 | ✅ | test_ac3_tres_autorizacoes_sem_proxima_pagina confere 3 linhas, has_next_page falso, PF8 com end_of_list sem leitura e as linhas 4 e 5 recusadas. Código em AuthorizationListService.java:390-410 e AuthorizationListService.java:292-295. |
| AC-4 | ✅ | test_ac4_sem_dados_da_conta_ou_sem_resumo_nao_exibe_lista cobre ID inválido, conta não encontrada, erro de sistema e falta de Resumo: nenhuma lista, nada lido e seleção recusada. Código em AccountAuthorizationSummaryService.java:120 (descarte) e AccountAuthorizationSummaryService.java:190 (lista só com Resumo). |
| AC-5 | ✅ | test_ac5_valores_no_formato_brasileiro confere 12.345.678,90 e 0,50, e que o corpo nunca traz 12345678.90. Código em AuthorizationListRowFormatter.java:69-84. |
| AC-6 | ✅ | test_ac6_falha_na_pagina_1_mantem_conta_e_registra_um_erro_critico confere 503 com a mensagem, focus_field account_id, os dados da 007 sem lista, uma única leitura, um único V005 e a seleção recusada depois. Código em AuthorizationListService.java:119-128 e AccountAuthorizationSummaryService.java:195-199. |
| AC-7 | ✅ | test_ac7_pf8_exibe_pagina_2 confere a página 2 com A6 a A10, nenhuma linha da página 1, nenhuma consulta à conta nem ao Resumo e uma leitura. Código em AuthorizationListService.java:163-179. |
| AC-8 | ✅ | test_ac8_pf8_exibe_pagina_3_com_duas_linhas confere A11 e A12, nada da página 2 e as linhas 3 a 5 recusadas. |
| AC-9 | ✅ | test_ac9_pf8_na_ultima_pagina_avisa_fim_sem_avancar confere end_of_list duas vezes sem leitura, e que o PF7 seguinte volta à página 2. Código em AuthorizationListService.java:165-167. |
| AC-10 | ✅ | test_ac10_cinco_autorizacoes_pf8_avisa_fim_sem_pagina_vazia confere has_next_page falso com 5 autorizações, PF8 com aviso de fim sem leitura e a página 1 mantida. Código em AuthorizationListService.java:404 (sexta lida). |
| AC-11 | ✅ | test_ac11_pf7_na_pagina_1_avisa_inicio confere start_of_list sem leitura, e que o PF8 seguinte vai à página 2. Código em AuthorizationListService.java:192-194. |
| AC-12 | ✅ | test_ac12_pf7_volta_as_mesmas_paginas compara as linhas da volta com as da ida, nas páginas 2 e 1. Código em AuthorizationListService.java:368-384 (chave guardada da página). |
| AC-13 | ✅ | test_ac13_cento_e_dez_autorizacoes_sem_limite_de_paginas vai com 110 autorizações à página 22 e volta à 1 com as mesmas linhas, com 43 leituras de limite 6. A tabela authorization_list_navigation_page não tem limite de páginas (V5:26-33). |
| AC-14 | ✅ | test_ac14_nova_consulta_recomeca_na_pagina_1 confere a conta-dois na página 1 (B1 a B5), PF7 com aviso de início, PF8 com B6 e B7, e a mesma conta confirmada de novo voltando à página 1. Código em AccountAuthorizationSummaryService.java:120. |
| AC-15 | ✅ | test_ac15_falha_ao_navegar_mantem_a_pagina_atual confere, com PF8 e com PF7, 503, um V005, nenhuma nova tentativa e a página 2 mantida, com a navegação certa depois. Código em AuthorizationListService.java:510-523. |
| AC-16 | ✅ | test_ac16_sem_lista_pede_consulta_e_id_mudado_navega_na_conta_exibida confere no_list_displayed em todos os casos, e PF8 com o ID apagado ou outro navegando na conta exibida, com o account_id devolvido. Código em AuthorizationListService.java:340-362. |
| AC-17 | ✅ | test_ac17_tecla_sem_funcao_mantem_a_pagina_e_f3_vai_ao_menu confere PF5 e PF12 com invalid_key sem leitura, a página 2 mantida, e PF3 e BACK_TO_MENU levando ao menu. Código em AccountAuthorizationSummaryService.java:105-114. |
| AC-18 | ✅ | test_ac18_selecao_s_leva_ao_detalhe_e_volta_a_mesma_pagina confere S e s, o destino do detalhe com a conta, a chave e TX0000000007, nenhuma consulta à conta nem ao Resumo, e RETURN_FROM_DETAIL na página 2. Código em AuthorizationListService.java:256-332. |
| AC-19 | ✅ | test_ac19_valor_diferente_de_s_e_recusado confere X, N e 1 recusados com invalid_selection e a página 2 mantida. Código em AuthorizationListService.java:267. |
| AC-20 | ✅ | test_ac20_linha_sem_autorizacao_e_recusada confere a linha 4 da página 3 recusada sem leitura. Código em AuthorizationListService.java:292-295. |
| AC-21 | ✅ | test_ac21_mais_de_uma_linha_marcada_e_recusada confere multiple_selection e a página 1 mantida. Código em AuthorizationListService.java:265-266. |
| AC-22 | ✅ | test_ac22_sem_permissao_recusado_e_selecao_de_outra_conta_recusada confere 401 e 403 em ENTER, PF7, PF8 e na seleção, sem leitura, e a chave de B2 recusada sem nenhum dado da conta-dois. Código em SecurityConfig.java (escopo) e AuthorizationListService.java:296-299. |
| AC-23 | ✅ | test_ac23_correspondencia_e_e_m_entram_na_lista confere E e M exibidos. A migração V4 aceita P, D, E e M, e a consulta não filtra por status (PendingAuthorizationDetailRepository.java:25-41). |
| AC-24 | ✅ | test_ac24_data_fora_do_formato_exibida_como_guardada confere 2612 como guardada e as demais datas em MM/DD/AA. Código em AuthorizationListRowFormatter.java:35-45. |

## Summary

A entrega cumpre a spec 008. Os 24 critérios têm teste de aceitação que passa no PendingAuthorizationListAcceptanceTest. Cada teste verifica de fato o que o critério diz: linhas, ordem, formato, mensagens, status HTTP, número de leituras com limite 6, erro V005 único e estado de navegação mantido. O código os implementa em AuthorizationListService, AuthorizationListRowFormatter, PendingAuthorizationDetailRepository e AccountAuthorizationSummaryService. A V5 segue o contrato ENT-3. O ajuste do teste 007 AC-13 tira PF7 e PF8, como a decisão de "supersedes" prevê. Não encontrei desvio do spec, das decisões, do plano ou do contrato.

## Tests

The platform ran the project's tests: 178 passed, 0 failed, 0 skipped.

## Findings

No findings.
