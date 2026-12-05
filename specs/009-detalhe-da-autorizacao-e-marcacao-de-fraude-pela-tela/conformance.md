# Conformance report: Detalhe da autorização e marcação de fraude pela tela

- **Feature:** 009-detalhe-da-autorizacao-e-marcacao-de-fraude-pela-tela
- **Date:** 2026-12-05
- **Result:** PASS
- **Judged by:** judge 1.4.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_exibe_so_os_dados_pedidos_da_autorizacao_aprovada_sem_alterar_nada verifica: 03/15/26, A/green, 0000 aprovada, 150.00, 1228, sem campos de fraude, só os campos de BR-2, nada gravado. Código: AuthorizationDetailService.java:312-338 (toView/screenDate). |
| AC-2 | ✅ | test_ac2_exibe_autorizacao_recusada_com_status_d_vermelho verifica 03/14/26, D/red, 4100 fundos insuficientes, 0.00, 0127. Código: AuthorizationDetailService.java:313-323 e ReasonDescription. |
| AC-3 | ✅ | test_ac3_exibe_status_de_fraude_f_e_r_com_data_de_relato verifica F e R com a data 03/18/26. Código: AuthorizationDetailService.java:316,326-328. |
| AC-4 | ✅ | test_ac4_motivo_fora_da_tabela_exibido_como_gravado_e_desconhecido verifica o motivo 7777 com DESCONHECIDO. Código: AuthorizationDetailService.java:322-323. |
| AC-5 | ✅ | test_ac5_sem_selecao_leva_a_lista_sem_ler verifica a navegação para /pending-authorizations e readCalls()==0. Código: AuthorizationDetailService.java:121-123. |
| AC-6 | ✅ | test_ac6_identificacao_invalida_exibe_mensagem_sem_ler verifica 422 com a mensagem para 1234567890A, sem chave, chave não numérica e mês 13, sem leitura e sem Registro de erro. Código: AuthorizationDetailService.java:129-131,252-270. |
| AC-7 | ✅ | test_ac7_autorizacao_inexistente_nao_encontrada_sem_registro_de_erro verifica 404 'Autorização não encontrada.' e errorRows vazio. Código: AuthorizationDetailService.java:174-176. |
| AC-8 | ✅ | test_ac8_falha_tecnica_na_leitura_registra_um_erro_critico verifica 503 com a mensagem e um único W001 com o detalhe técnico. Código: AuthorizationDetailService.java:169-172. |
| AC-9 | ✅ | test_ac9_sem_autenticacao_ou_sem_permissao_de_consulta_recusado verifica 401 sem token e com token inválido, 403 sem o escopo de consulta (inclusive só com fraud-marking) e nenhuma leitura. Código: SecurityConfig (requestMatchers AUTHORIZATION_DETAIL_PREFIX hasAuthority SCOPE_account-authorization-summary). |
| AC-10 | ✅ | test_ac10_pf8_exibe_a_proxima_e_ela_passa_a_ser_a_selecionada verifica a recusada exibida, a nova chave e que um PF5 com a seleção devolvida marca só a recusada. Código: AuthorizationDetailService.java:186-205, PendingAuthorizationDetailRepository.java:38-44. |
| AC-11 | ✅ | test_ac11_pf8_na_ultima_avisa_e_mantem_a_selecao verifica 'Esta já é a última autorização.' com keep_display. Código: AuthorizationDetailService.java:201-203, DetailScreenOutcome.java:16. |
| AC-12 | ✅ | test_ac12_pf8_nao_passa_para_outra_conta semeia a conta 10987654321 com datas anteriores e posteriores e verifica o resultado de AC-11. Código: filtro account_id em PendingAuthorizationDetailRepository.java:38. |
| AC-13 | ✅ | test_ac13_falha_tecnica_no_pf8_mantem_a_autorizacao_e_registra_um_erro verifica 503 com a mensagem, keep_display, a seleção mantida e um único W002. Código: AuthorizationDetailService.java:196-200. |
| AC-14 | ✅ | test_ac14_pf3_volta_a_lista_da_conta_sem_alterar_nada verifica /pending-authorizations?account_id=12345678901, também depois de PF8, sem leitura e sem gravação. Código: AuthorizationDetailService.java:117-119,145-159. |
| AC-15 | ✅ | test_ac15_enter_exibe_de_novo_os_dados_como_gravados verifica a releitura a cada Enter e a mudança gravada refletida na tela. Código: AuthorizationDetailService.java:164-178. |
| AC-16 | ✅ | test_ac16_tecla_sem_funcao_responde_tecla_invalida_e_mantem_a_tela verifica PF1, PF7, PF12, um valor desconhecido e a ação ausente: 'Tecla inválida.' com keep_display, sem leitura. Código: AuthorizationDetailService.java:125-127. |
| AC-17 | ✅ | test_ac17_pf5_sem_fraude_reporta_cria_registro_y_e_detalhe_f verifica um único Registro com Y, 2026-03-20, a conta, o cliente e os demais campos, o Detalhe com F e a tela com F e 03/20/26, sem mensagem. Código: ScreenFraudMarkingUnit.java:83-130. |
| AC-18 | ✅ | test_ac18_pf5_com_f_remove_atualiza_registro_n_e_detalhe_r verifica o mesmo registro, só com o indicador e a data mudados, e o Detalhe R. Código: ScreenFraudMarkingUnit.java:95,108-115; JpaScreenFraudMarkingWriter.java:63-70. |
| AC-19 | ✅ | test_ac19_pf5_com_r_remove_de_novo_e_atualiza_a_data verifica que R continua R, com a data e o indicador N atualizados. Código: ScreenFraudMarkingUnit.java:95. |
| AC-20 | ✅ | test_ac20_falha_na_criacao_do_registro_nada_muda_e_um_erro_critico verifica nenhum registro criado, o Detalhe inalterado, a mensagem e um único W003. Código: ScreenFraudMarkingUnit.java:211-219, AuthorizationDetailService.java:221-223. |
| AC-21 | ✅ | test_ac21_falha_na_atualizacao_do_registro_nada_muda_e_um_erro_critico verifica Y/2026-03-18 mantidos, o Detalhe F/2026-03-18 mantido e um único W003. |
| AC-22 | ✅ | test_ac22_falha_no_detalhe_desfaz_o_registro_de_fraude verifica a inserção feita e depois desfeita (count 0), o Detalhe inalterado e um único W003. Código: @Transactional em ScreenFraudMarkingUnit.java:83; flush em JpaScreenFraudMarkingWriter.java:58,82. |
| AC-23 | ✅ | test_ac23_pf5_sem_permissao_de_marcacao_recusado_sem_gravar verifica 403 com a mensagem, keep_display, sem leitura e sem gravação. Código: AuthorizationDetailService.java:215-217, AuthorizationDetailController (SCOPE_fraud-marking). |
| AC-24 | ✅ | test_ac24_pf5_depois_de_pf8_marca_so_a_autorizacao_exibida verifica o Registro só com o timestamp da recusada e a base sem status de fraude. |

## Summary

A entrega cumpre os 24 critérios. Cada um tem um teste de aceitação em AuthorizationDetailAcceptanceTest que passou e verifica de fato o que o critério diz: o conteúdo exato da tela, a ausência de outros dados, nada lido, nada gravado, um único W001, W002 ou W003 no Registro de erro e o rollback conjunto do Registro de fraude e do Detalhe. O código segue o contrato API-1, nas mensagens, nos status HTTP, nos códigos de erro e em keep_display. Segue também o plano: as portas, a unidade transacional ScreenFraudMarkingUnit, o adaptador com Propagation.MANDATORY e a ordem de avaliação de D-4. A tela web captura as teclas, não tem botões de ação e mostra o status em verde ou vermelho. Não encontrei desvio de regra de negócio, de decisão ou do plano.

## Tests

The platform ran the project's tests: 178 passed, 0 failed, 0 skipped.

## Findings

No findings.
