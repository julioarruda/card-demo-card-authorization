# Conformance report: Estrutura e índice dos registros de fraude

- **Feature:** 006-estrutura-e-indice-dos-registros-de-fraude
- **Date:** 2026-12-04
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | FraudRecordStructureAcceptanceTest.test_ac1_registro_gravado_devolve_todos_os_campos_exatos_pela_chave (passou): grava pela porta JPA e confere, lido pela chave, cada um dos campos, inclusive o aprovado 120,00 ≠ 150,00. Código: AuthorizationFraud.java (mapeamento de todas as colunas). |
| AC-2 | ✅ | test_ac2_cartao_preserva_zeros_e_espaco_a_esquerda_nos_16_caracteres (passou): os cartões "0000000011112222" e " 999900001111222" voltam como String de 16 caracteres, com o espaço à esquerda. Coluna char(16) em AuthorizationFraud.java com @JdbcTypeCode(CHAR). |
| AC-3 | ✅ | test_ac3_timestamp_nao_e_deslocado_com_fuso_do_ambiente_utc_menos_3 (passou): com o fuso padrão em GMT-03:00, a gravação pela porta e pelo evento 004 devolve 14:30:05.123456. Código: hibernate.type.java_time_use_direct_jdbc=true em application.properties (T-04). |
| AC-4 | ✅ | test_ac4_limites_de_valor_e_conta_aceitos_e_excedidos_rejeitados (passou): 9999999999.99 e a conta 99999999999 são aceitos; 10000000000.00 nos dois valores e a conta 100000000000 são rejeitados, e a tabela fica igual (assertPortRejects). |
| AC-5 | ✅ | test_ac5_campo_obrigatorio_ausente_rejeita_e_nome_cidade_estado_sao_opcionais (passou): os 13 campos obrigatórios nulos, inseridos por JDBC, são rejeitados sem alterar a tabela; sem nome, cidade e estado, a gravação é aceita e os três ficam nulos. |
| AC-6 | ✅ | test_ac6_campo_acima_do_tamanho_do_legado_rejeita_e_no_limite_aceita (passou): 17/5/4/16/23/10 caracteres são rejeitados; 16/4/3/15/22/9 são aceitos. Colunas char(16), char(4), char(3), char(15), varchar(22) e char(9) da V3, mantidas pela V4. |
| AC-7 | ✅ | test_ac7_status_de_correspondencia_so_aceita_y_ou_n (passou): "Y" e "N" são aceitos; "P", "M", "y" e "X" são rejeitados sem alteração da tabela. |
| AC-8 | ✅ | test_ac8_criacao_com_chave_repetida_rejeitada_e_registro_inalterado (passou): a segunda criação dá FraudRecordWriteException com isDuplicateKey e SQLState 23505, e as linhas continuam iguais, com auth_fraud "N". Código: índice único em V4__...sql:46. |
| AC-9 | ✅ | test_ac9_unicidade_e_da_combinacao_cartao_e_timestamp (passou): os três registros (mesmo cartão com +1µs e outro cartão no mesmo instante) coexistem. |
| AC-10 | ✅ | test_ac10_alterar_timestamp_para_chave_existente_rejeitado (passou): o UPDATE por JDBC do timestamp para a chave existente dá 23505 e as linhas ficam iguais. |
| AC-11 | ✅ | test_ac11_duas_criacoes_simultaneas_terminam_com_um_registro (passou): duas transações JDBC concorrentes (a segunda dá 23505) e duas threads pela porta JPA (ACEITA e DUPLICADA) terminam com um único registro por chave. |
| AC-12 | ✅ | test_ac12_ordem_do_indice_cartao_crescente_e_timestamp_decrescente_com_cifra_em_repouso (passou): no H2 cifrado (CIPHER=AES), a ordem dos 4 registros é a do critério e o arquivo não traz os cartões em claro; a mesma ordem vale no banco padrão. A ordem do índice está em V4__...sql:46, e a consulta usa a mesma ordem (AuthorizationFraudRepository.java:40,46). |
| AC-13 | ✅ | test_ac13_estrutura_campo_a_campo_igual_ao_legado_com_mapeamento_documentado (passou): pelo INFORMATION_SCHEMA, confere os 26 campos exatos, com tipo, tamanho, precisão, obrigatoriedade e as sete colunas mais as duas novas sem limite, além do REMARKS com o nome do legado em cada coluna, na tabela (AUTHFRDS) e no índice (XAUTHFRD). Código: V4__...sql:32-77. |
| AC-14 | ✅ | test_ac14_indice_unico_xauthfrd_com_cartao_asc_e_timestamp_desc_ativo (passou): nos bancos padrão e cifrado, a única estrutura única é PK_AUTHORIZATION_FRAUD_XAUTHFRD, com 1:CARD_NUMBER ASC e 2:AUTH_TIMESTAMP DESC, sem outra constraint PK/UNIQUE, e a duplicata dá 23505. Código: V4__...sql:45-46. |
| AC-15 | ✅ | test_ac15_marcacao_f_e_r_gravam_y_e_n_e_outros_valores_rejeitados (passou): a marcação 005 com F grava "Y" e com R grava "N"; "X", "F", "R", "" e null são rejeitados sem alterar a tabela. |
| AC-16 | ✅ | test_ac16_codigo_de_identificacao_e_motivo_opcionais_e_sem_limite (passou): TRM001/A123 e TRM0012345/A12345 voltam inteiros, e sem os dois dados os campos ficam nulos. Colunas VARCHAR sem limite em V4__...sql:32-33. |
| AC-17 | ✅ | test_ac17_evento_004_e_pedido_005_gravam_os_dois_campos_inteiros_ou_vazios e test_ac17_registro_existente_mantem_os_dois_campos_e_so_muda_indicador_e_data (passaram): a 004 e a 005 gravam os valores inteiros ou nulos, sem erro e com ADD SUCCESS; num registro existente, só auth_fraud e fraud_report_date mudam. Código: AuthorizationFraud.java (authIdCode e authResponseReason com updatable=false) e NormalizedFraudEventDto.java. |
| AC-18 | ✅ | test_ac18_campos_sem_limite_guardam_valores_maiores_que_o_legado (passou): os sete valores maiores que o legado voltam inteiros. Código: V4__...sql:36-42 e o fim do length=500 em AuthorizationFraud.java. |
| AC-19 | ✅ | FraudRecordQueryAcceptanceTest.test_ac19_consulta_devolve_so_o_cartao_do_mais_recente_ao_mais_antigo (passou): o cartão consultado devolve 3 registros na ordem .123457, .123456 e 03-14 09:00, com os 26 campos; o outro cartão devolve só o seu registro; a tabela não muda. Código: FraudRecordQueryService.java:86-114. |
| AC-20 | ✅ | test_ac20_cartao_sem_registros_devolve_resultado_vazio (passou): resposta 200 com records vazio. |
| AC-21 | ✅ | test_ac21_cartao_comparado_nos_16_caracteres_e_tamanho_invalido_recusado (passou): " 999900001111222" devolve só o seu registro; {}, corpo vazio, null, 15 e 17 caracteres dão 422 invalid_card_number. Código: FraudRecordQueryService.java:117-124. |
| AC-22 | ✅ | test_ac22_sem_autenticacao_ou_sem_permissao_recusado_inclusive_na_continuacao (passou): na primeira página e na continuação, sem token e com token inválido dá 401, e o analista sem escopo dá 403. Código: SecurityConfig.java, com requestMatchers(FRAUD_RECORD_SEARCH_PATH).hasAuthority("SCOPE_fraud-record-query") e forbiddenMessage. |
| AC-23 | ✅ | test_ac23_sete_registros_em_paginas_de_5_e_2_sem_repeticao_nem_lacuna (passou): páginas de 5 e de 2 sem repetição nem lacuna, e a última continuação vem vazia; test_ac23_continuacao_com_timestamp_fora_do_formato_recusada (passou). Código: findTop5...AuthTimestampLessThan... em AuthorizationFraudRepository.java:46. |
| AC-24 | ✅ | test_ac24_continuacao_nao_passa_para_outro_cartao (passou): a continuação depois de 03-14 09:00 vem vazia. A consulta filtra pelo cartão exato (AuthorizationFraudRepository.java:46). |
| AC-25 | ✅ | test_ac25_106_registros_em_22_paginas_sem_limite_de_paginas (passou): 21 páginas de 5 e 1 de 1, com os 106 registros, sem duplicatas e em ordem decrescente. PAGE_SIZE=5 e sem limite de páginas em FraudRecordQueryService.java:51. |

## Summary

Os 25 critérios estão atendidos. Cada um tem teste aprovado na execução da plataforma, e o teste de fato verifica o que o critério diz. A migração V4 faz o que o contrato e o plano pedem: acrescenta auth_id_code e auth_response_reason como VARCHAR sem limite, tira o limite das sete colunas que a DEC-0151 libera, troca a PK pelo índice único pk_authorization_fraud_xauthfrd (card_number ASC, auth_timestamp DESC) e documenta com COMMENT o nome do legado de cada coluna, da tabela e do índice. A consulta POST /api/fraud-records/search segue o contrato: página fixa de 5 registros, continuação por chave sem passar para outro cartão, validação de 16 caracteres e do timestamp, 401 e 403 pela cadeia de segurança, transação só de leitura. Não encontrei desvio de regra de negócio, decisão ou contrato. Há uma nota informativa sobre o teste de AC-12.

## Tests

The platform ran the project's tests: 167 passed, 0 failed, 0 skipped.

## Findings

- **J-1 info — O teste de AC-12 percorre os registros com ORDER BY explícito, não pelo índice.** O helper indexOrder usa "ORDER BY card_number ASC, auth_timestamp DESC". Com isso, a ordem verificada é a da consulta SQL, e não prova sozinha que o índice tem essa ordem. O teste de AC-14 completa a verificação, porque confere no INFORMATION_SCHEMA que o índice é CARD_NUMBER ASC, AUTH_TIMESTAMP DESC. Juntos, os dois testes sustentam o critério. — api/src/test/java/com/example/demo/authorization/FraudRecordStructureAcceptanceTest.java:1091-1095; assertXauthfrdUniqueStructure em :860-889 — suggestion: Nenhuma correção obrigatória. Se quiserem, AC-12 pode exercitar diretamente a operação search-fraud-records ou o método do repositório, para ligar a ordem à leitura que a consulta faz.
