# Conformance report: Marcação e remoção de fraude em autorização

- **Feature:** 005-marcacao-e-remocao-de-fraude-em-autorizacao
- **Date:** 2026-12-04
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_reportar_sem_registro_cria_registro_y_e_responde_add_success compara as 24 colunas da linha criada (Y, 2026-03-20, conta e cliente), HTTP 201, S/ADD SUCCESS, o request devolvido, error_log vazio e as tabelas de pendentes vazias. Código: FraudMarkingService.java:98-102 e FraudMarkingRequestValidator.java:154-166. |
| AC-2 | ✅ | test_ac2_timestamp_composto_da_data_e_hora_originais_com_microssegundos confere que o auth_timestamp é 2026-03-15T14:30:05.123. Código: FraudMarkingRequestValidator.java:210-244 (século do Clock, leitura por posição, millis*1_000_000) e :124. |
| AC-3 | ✅ | test_ac3_reportar_com_registro_existente_atualiza_so_indicador_e_data mostra que a linha é igual à anterior, só com Y e 2026-03-20, que o valor 150,00 e o nome LOJA A ficam, com HTTP 200 e UPDT SUCCESS. Código: FraudMarkingService.java:103-129; JpaAuthorizationFraudStore.java:66-85 (atualiza só auth_fraud e fraud_report_date). |
| AC-4 | ✅ | test_ac4_um_milissegundo_depois_cria_segundo_registro_sem_tocar_o_primeiro mostra 2 linhas, a de .123 idêntica à anterior (N), a de .124 com Y e a resposta ADD SUCCESS. Código: chave composta (AuthorizationFraud @IdClass) e FraudMarkingService.java:101. |
| AC-5 | ✅ | test_ac5_remover_com_registro_existente_passa_indicador_para_n mostra a linha igual à anterior, só com N e 2026-03-20, e a resposta 200 UPDT SUCCESS. Código: FraudMarkingRequestValidator.java:162 e FraudMarkingService.java:116-121. |
| AC-6 | ✅ | test_ac6_remover_sem_registro_cria_registro_com_n mostra uma única linha com N e 2026-03-20 e a resposta 201 ADD SUCCESS. Código: FraudMarkingRequestValidator.java:162 e FraudMarkingService.java:101-102. |
| AC-7 | ✅ | test_ac7_acao_prevalece_e_indicador_da_autorizacao_so_vale_sem_acao: sem ação e com auth_fraud F, grava Y; com ação R e auth_fraud F, grava N. Código: FraudMarkingRequestValidator.java:175-201. |
| AC-8 | ✅ | test_ac8_nome_truncado_no_registro_e_resposta_com_dados_como_recebidos mostra o registro com "LOJA DE CONVENIENCIA C" e o request da resposta igual à árvore JSON enviada, com os 30 caracteres. Código: FraudMarkingRequestValidator.java:154 (texts da 004) e FraudMarkingService.java:183-190 (request = ObjectNode recebido). |
| AC-9 | ✅ | test_ac9_falha_tecnica_na_criacao_responde_system_error_sem_gravar e test_ac9_armazenamento_sem_codigo_responde_codigo_zero mostram HTTP 500, insert_failed e as mensagens "SYSTEM ERROR DB2 CODE -00911, STATE 40001" e "+00000", sem nenhuma linha gravada, com 1 inserção, 0 atualizações e um único D002 CRITICAL/DB com a chave como recebida. Código: FraudMarkingService.java:103-106, 135-171. |
| AC-10 | ✅ | test_ac10_falha_tecnica_na_atualizacao_responde_updt_error_sem_alterar mostra a linha inalterada (N, 2026-03-15), 1 inserção e 1 atualização, "UPDT ERROR DB2 CODE -00911, STATE 40001" e um único D002. Código: FraudMarkingService.java:122-124 e 135-141. |
| AC-11 | ✅ | test_ac11_acao_ou_indicador_invalido_recusa_sem_gravar_nem_registrar_erro cobre as ações X, Y, f e r e o auth_fraud ausente, vazio ou X: HTTP 422, F, invalid_input, "INVALID INPUT: <regra>", request devolvido, sem gravar e com error_log vazio. Código: FraudMarkingRequestValidator.java:105-108, 175-201; FraudMarkingService.java:92-95. |
| AC-12 | ✅ | test_ac12_cartao_ausente_ou_sem_16_caracteres_recusa cobre o cartão ausente, com 15 e com 17 caracteres. Código: FraudMarkingRequestValidator.java:111-113. |
| AC-13 | ✅ | test_ac13_data_ou_hora_original_invalida_recusa_sem_usar_o_relogio cobre a data e a hora ausentes, 261315, 260230, 26AB15, 250000000, 146005000 e 14300512. Código: FraudMarkingRequestValidator.java:210-244 (resolução estrita, sem relógio para data e hora). |
| AC-14 | ✅ | test_ac14_conta_ou_cliente_invalido_recusa_e_limites_sao_aceitos cobre os valores ausentes, ABC/XYZ e os valores de 12 e 10 dígitos, recusados, e os limites 99999999999 e 999999999, aceitos e gravados. Código: FraudMarkingRequestValidator.java:127-136, 252-268. |
| AC-15 | ✅ | test_ac15_pedido_invalido_nao_altera_registro_existente mostra o registro mantido com N e 2026-03-15, com 0 inserções e 0 atualizações tentadas. Código: FraudMarkingService.java:76-78 (recusa antes de write). |
| AC-16 | ✅ | test_ac16_status_de_correspondencia_gravado_so_como_y_ou_n: P, D, E e M são gravados como N e Y como Y. Código: FraudMarkingRequestValidator.java:161 (authorizationData.matchStatus, regra da 004). |
| AC-17 | ✅ | test_ac17_dois_pedidos_simultaneos_terminam_com_um_registro_add_e_updt: o pedido B roda inteiro, em outra thread, antes da inserção de A. Termina com uma linha Y, B com 201 ADD SUCCESS, A com 200 UPDT SUCCESS, 2 inserções e 1 atualização. Código: JpaAuthorizationFraudStore.java:54-64, 92-100 (23505 em REQUIRES_NEW) e FraudMarkingService.java:103-112. |
| AC-18 | ✅ | test_ac18_chamador_nao_autenticado_e_recusado_sem_gravar (sem token e com token inválido: 401 unauthenticated) e test_ac18_chamador_sem_permissao_e_recusado_sem_gravar (403 forbidden), as duas sem gravar nada. Código: SecurityConfig.java (requestMatchers("/api/fraud-markings").hasAuthority("SCOPE_fraud-marking"), oauth2ResourceServer jwt, entry point e access denied handler em JSON). |

## Summary

Os 18 critérios estão atendidos. Cada um tem um teste de FraudMarkingAcceptanceTest que passa e verifica o que o critério diz. Os testes chamam POST /api/fraud-markings pela cadeia de segurança real e conferem o status HTTP, o corpo (status, message, error_code e request comparado ao JSON enviado) e as tabelas authorization_fraud e error_log, lidas por JDBC. O código segue a spec e o contrato: a ação efetiva prevalece sobre auth_fraud; o AUTHTS é composto com o século corrente e microssegundos completados com zeros; a inserção completa vem primeiro e, na chave duplicada (23505), só o indicador e a data de relato são atualizados; as mensagens com código %+06d e estado de 5 caracteres estão corretas; um único D002 é gravado só nas falhas de sistema; as recusas respondem 422 sem gravar nada; a cadeia de segurança devolve 401 e 403 e exige o escopo fraud-marking. Não encontrei nada que se afaste da spec, das decisões, do plano ou do contrato.

## Tests

The platform ran the project's tests: 140 passed, 0 failed, 0 skipped.

## Findings

No findings.
