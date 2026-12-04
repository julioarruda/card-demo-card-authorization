# Conformance report: Estrutura e índice dos registros de fraude

- **Feature:** 006-estrutura-e-indice-dos-registros-de-fraude
- **Date:** 2026-12-04
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 2

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | FraudRecordStructureAcceptanceTest.test_ac1_registro_gravado_devolve_todos_os_campos_exatos_pela_chave (passou). Entidade em api/src/main/java/com/example/demo/entity/AuthorizationFraud.java, com numeric(12,2) e CHAR nos tamanhos do legado. |
| AC-2 | ✅ | test_ac2_cartao_preserva_zeros_e_espaco_a_esquerda_nos_16_caracteres (passou). card_number é CHAR(16), com @JdbcTypeCode(Types.CHAR), em AuthorizationFraud.java. |
| AC-3 | ✅ | test_ac3_timestamp_nao_e_deslocado_com_fuso_do_ambiente_utc_menos_3 (passou; antes de T-04 falhava com 17:30:05). Corrigido por hibernate.type.java_time_use_direct_jdbc=true em application.properties. |
| AC-4 | ✅ | test_ac4_limites_de_valor_e_conta_aceitos_e_excedidos_rejeitados (passou). As colunas numeric(12,2) e bigint vêm de V3; o limite de 11 dígitos é imposto pela estrutura validada no teste. |
| AC-5 | ✅ | test_ac5_campo_obrigatorio_ausente_rejeita_e_nome_cidade_estado_sao_opcionais (passou). As colunas obrigatórias são NOT NULL desde V3, e a V4 não as altera. |
| AC-6 | ✅ | test_ac6_campo_acima_do_tamanho_do_legado_rejeita_e_no_limite_aceita (passou). char(16)/char(4)/char(3)/char(15)/varchar(22)/char(9) vêm de V3, mantidos pela V4. |
| AC-7 | ✅ | test_ac7_status_de_correspondencia_so_aceita_y_ou_n (passou). |
| AC-8 | ✅ | test_ac8_criacao_com_chave_repetida_rejeitada_e_registro_inalterado (passou). Unicidade pelo índice único em V4__Fraud_record_structure_and_xauthfrd_index.sql:46. |
| AC-9 | ✅ | test_ac9_unicidade_e_da_combinacao_cartao_e_timestamp (passou). O índice composto está em V4:46. |
| AC-10 | ✅ | test_ac10_alterar_timestamp_para_chave_existente_rejeitado (passou). Índice único em V4:46. |
| AC-11 | ✅ | test_ac11_duas_criacoes_simultaneas_terminam_com_um_registro (passou). Índice único em V4:46. |
| AC-12 | ✅ | test_ac12_ordem_do_indice_cartao_crescente_e_timestamp_decrescente_com_cifra_em_repouso (passou, com H2 CIPHER=AES). A ordem do índice (V4:46) é confirmada por AC-14. O repositório ordena por cardNumber ASC, authTimestamp DESC (AuthorizationFraudRepository.java:40,46). |
| AC-13 | ✅ | test_ac13_estrutura_campo_a_campo_igual_ao_legado_com_mapeamento_documentado (passou). Os COMMENT ON de tabela, índice e coluna estão em V4:49-77, e as colunas novas em V4:32-33. |
| AC-14 | ✅ | test_ac14_indice_unico_xauthfrd_com_cartao_asc_e_timestamp_desc_ativo (passou). CREATE UNIQUE INDEX pk_authorization_fraud_xauthfrd (card_number ASC, auth_timestamp DESC) em V4:45-46. |
| AC-15 | ✅ | test_ac15_marcacao_f_e_r_gravam_y_e_n_e_outros_valores_rejeitados (passou). |
| AC-16 | ✅ | test_ac16_codigo_de_identificacao_e_motivo_opcionais_e_sem_limite (passou). As colunas VARCHAR sem tamanho estão em V4:32-33 e são mapeadas em AuthorizationFraud.java (auth_id_code, auth_response_reason). |
| AC-17 | ✅ | test_ac17_evento_004_e_pedido_005_gravam_os_dois_campos_inteiros_ou_vazios e test_ac17_registro_existente_mantem_os_dois_campos_e_so_muda_indicador_e_data (passaram). NormalizedFraudEventDto tem authIdCode/authResponseReason, e na entidade esses campos são updatable=false. |
| AC-18 | ✅ | test_ac18_campos_sem_limite_guardam_valores_maiores_que_o_legado (passou). ALTER COLUMN ... SET DATA TYPE VARCHAR em V4:36-42. |
| AC-19 | ✅ | FraudRecordQueryAcceptanceTest.test_ac19_consulta_devolve_so_o_cartao_do_mais_recente_ao_mais_antigo (passou). FraudRecordQueryService.java:87-114 e AuthorizationFraudRepository.java:40. |
| AC-20 | ✅ | test_ac20_cartao_sem_registros_devolve_resultado_vazio (passou). Uma lista vazia volta como 200 (FraudRecordQueryService.java:112-113). |
| AC-21 | ✅ | test_ac21_cartao_comparado_nos_16_caracteres_e_tamanho_invalido_recusado (passou). A validação por code points sem trim está em FraudRecordQueryService.java:117-124. |
| AC-22 | ✅ | test_ac22_sem_autenticacao_ou_sem_permissao_recusado_inclusive_na_continuacao (passou). SecurityConfig exige SCOPE_fraud-record-query em /api/fraud-records/search e responde 401/403 no corpo Error. |
| AC-23 | ✅ | test_ac23_sete_registros_em_paginas_de_5_e_2_sem_repeticao_nem_lacuna e test_ac23_continuacao_com_timestamp_fora_do_formato_recusada (passaram). A continuação usa authTimestamp < after (AuthorizationFraudRepository.java:46). |
| AC-24 | ✅ | test_ac24_continuacao_nao_passa_para_outro_cartao (passou). A continuação filtra pelo cartão exato (AuthorizationFraudRepository.java:46). |
| AC-25 | ✅ | test_ac25_106_registros_em_22_paginas_sem_limite_de_paginas (passou). Verifica 106 registros sem duplicata e na ordem esperada (FraudRecordQueryAcceptanceTest.java:365-397). |

## Summary

Os 25 critérios têm testes que passam na execução da plataforma e conferem o que o critério pede. O código faz o que foi aprovado. A migração V4 acrescenta auth_id_code e auth_response_reason como VARCHAR sem limite e tira o limite dos sete campos de DEC-0151. Também troca a PK pelo índice único pk_authorization_fraud_xauthfrd (card_number ASC, auth_timestamp DESC) e documenta os nomes do legado com COMMENT. A consulta POST /api/fraud-records/search segue o contrato: página fixa de 5, continuação por chave restrita ao cartão, validação de 16 caracteres, 422/401/403 e transação só de leitura. Não achei nenhum problema novo de severidade high ou medium. O apontamento J-1 (info) continua aberto como nota.

## Tests

The platform ran the project's tests: 167 passed, 0 failed, 0 skipped.

## Findings

- **J-1 info — O teste de AC-12 percorre os registros com ORDER BY explícito, não pelo índice.** O helper indexOrder usa "ORDER BY card_number ASC, auth_timestamp DESC". Com isso, a ordem verificada é a da consulta SQL, e não prova sozinha que o índice tem essa ordem. O teste de AC-14 completa a verificação, porque confere no INFORMATION_SCHEMA que o índice é CARD_NUMBER ASC, AUTH_TIMESTAMP DESC. Juntos, os dois testes sustentam o critério. — api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java:1091-1095; assertXauthfrdUniqueStructure em :860-889 — suggestion: Nenhuma correção obrigatória. Se quiserem, AC-12 pode exercitar diretamente a operação search-fraud-records ou o método do repositório, para ligar a ordem à leitura que a consulta faz.
