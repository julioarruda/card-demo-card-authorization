# Conformance report: Registro de autorização com indicadores de fraude

- **Feature:** 004-registro-de-autorizacao-com-indicadores-de-fraude
- **Date:** 2026-12-04
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_evento_valido_cria_um_registro_de_fraude_normalizado_sem_erro: containsExactly(expectedBaseRow()) e error_log vazio; FraudEventNormalizer.java:96-190, AuthorizationFraudService.java:74-90 |
| AC-2 | ✅ | test_ac2_timestamp_um_microssegundo_depois_cria_segundo_registro: 2 linhas, a primeira igual à anterior; PK composta em V3__Create_authorization_fraud_table.sql:37 |
| AC-3 | ✅ | test_ac3_iso_com_milissegundos_completa_a_fracao_com_zeros; AuthTimestampParser.java:118-129 |
| AC-4 | ✅ | test_ac4_fracao_com_sete_digitos_descarta_alem_do_sexto_sem_arredondar; AuthTimestampParser.java:122-124 (descarta os dígitos além do sexto, sem arredondar) |
| AC-5 | ✅ | test_ac5_iso_sem_fracao_registra_microssegundos_zero; AuthTimestampParser.java:119-121 |
| AC-6 | ✅ | test_ac6_unix_em_microssegundos_registrado_em_utc; AuthTimestampParser.java:76-91 (ZoneOffset.UTC) |
| AC-7 | ✅ | test_ac7_falha_tecnica_na_insercao_... e test_ac7_falha_tecnica_na_atualizacao_...: nenhuma linha criada ou alterada e um único D001 CRITICAL com a chave do evento; AuthorizationFraudService.java:79-108; ErrorLocation.java D001 (código diferente do A006 da rejeição) |
| AC-8 | ✅ | test_ac8_tipo_de_autorizacao_completado_ou_truncado_em_4; FraudEventNormalizer.java:167,367-373 |
| AC-9 | ✅ | test_ac9_id_do_comerciante_sempre_com_15_caracteres; FraudEventNormalizer.java:176 |
| AC-10 | ✅ | test_ac10_id_da_transacao_completado_ou_truncado_em_15; FraudEventNormalizer.java:181 |
| AC-11 | ✅ | test_ac11_cep_completado_ou_truncado_em_9_sem_validar_formato; FraudEventNormalizer.java:180 |
| AC-12 | ✅ | test_ac12_nome_do_comerciante_truncado_em_22_preservando_espacos; FraudEventNormalizer.java:177,381-386 |
| AC-13 | ✅ | test_ac13_validade_pais_estado_modo_e_codigo_de_resposta_como_recebidos; FraudEventNormalizer.java:168-184 (sem validação de conteúdo) |
| AC-14 | ✅ | test_ac14_valores_arredondados_half_up_para_o_centavo; FraudEventNormalizer.java:247-255 (BigDecimal HALF_UP) |
| AC-15 | ✅ | test_ac15_conta_e_cliente_limpos_para_inteiro (00123, AC 000123, 123.45, 98765.99, CL 000042, 42.7); FraudEventNormalizer.java:263-299 |
| AC-16 | ✅ | test_ac16_indicador_de_fraude_normalizado_para_y_ou_n, com todos os valores do critério; FraudEventNormalizer.java:77-78,389-391 |
| AC-17 | ✅ | test_ac17_status_de_correspondencia_normalizado_para_y_ou_n; FraudEventNormalizer.java:80-81 |
| AC-18 | ✅ | test_ac18_data_de_relato_e_sempre_a_data_do_sistema; AuthorizationFraudService.java:75 (LocalDate.now(clock)); o campo fraud_report_date do evento nunca é lido |
| AC-19 | ✅ | test_ac19_cartao_ausente_ou_nulo_rejeita_com_um_aviso_sem_outras_validacoes: com o aprovado acima da transação, só a regra CARD_NUMBER_MISSING é registrada; chave '\|timestamp'; FraudEventNormalizer.java:104-106 |
| AC-20 | ✅ | test_ac20_timestamp_ausente_ou_nulo_rejeita_sem_usar_o_relogio; FraudEventNormalizer.java:107-109 |
| AC-21 | ✅ | test_ac21_timestamp_inexistente_ou_com_deslocamento_rejeita: os 6 casos inexistentes e o deslocamento -03:00; AuthTimestampParser.java:93-115 (ResolverStyle.STRICT, NOT_UTC) |
| AC-22 | ✅ | test_ac22_aprovado_arredondado_acima_da_transacao_rejeita; FraudEventNormalizer.java:139-142 (compara os valores já arredondados) |
| AC-23 | ✅ | test_ac23_conta_invalida_rejeita_e_99999999999_aceita; FraudEventNormalizer.java:263-299 |
| AC-24 | ✅ | test_ac24_cliente_invalido_rejeita_e_999999999_aceito; FraudEventNormalizer.java:151-156 |
| AC-25 | ✅ | test_ac25_valores_negativos_nao_numericos_ou_aprovado_ausente_rejeitam; FraudEventNormalizer.java:126-138,229-244 |
| AC-26 | ✅ | test_ac26_transacao_zero_rejeita_e_aprovado_zero_aceito; FraudEventNormalizer.java:131-133 |
| AC-27 | ✅ | test_ac27_id_da_transacao_ausente_nulo_ou_vazio_rejeita; FraudEventNormalizer.java:121-124 |
| AC-28 | ✅ | test_ac28_evento_repetido_invalido_nao_altera_o_registro_existente: linha igual à anterior, auth_fraud N, data de relato de DAY_1; a rejeição acontece antes de qualquer gravação (AuthorizationFraudService.java:55-58) |
| AC-29 | ✅ | test_ac29_evento_repetido_atualiza_so_indicador_e_data_de_relato e test_ac29_corrida_...; AuthorizationFraudService.java:79-103; JpaAuthorizationFraudStore.java:67-85; colunas updatable=false em AuthorizationFraud.java |
| AC-30 | ✅ | test_ac30_evento_repetido_com_r_passa_o_indicador_para_n: containsExactly(before.withFraud("N", DAY_3)) |
| AC-31 | ✅ | test_ac31_cartao_com_tamanho_diferente_de_16_rejeita; FraudEventNormalizer.java:110-112 |
| AC-32 | ✅ | test_ac32_validade_e_pais_completados_ou_truncados; FraudEventNormalizer.java:168,173-174 |
| AC-33 | ✅ | test_ac33_modo_de_entrada_fora_da_faixa_ou_nao_numerico_rejeita; FraudEventNormalizer.java:339-362 |
| AC-34 | ✅ | test_ac34_campos_sem_regra_registrados_como_recebidos; FraudEventNormalizer.java:169-172,178 (texto sem trim) |

## Summary

Os 34 critérios de aceitação são atendidos. Cada um tem um teste que passou em AuthorizationFraudRecordAcceptanceTest, e o teste confere de fato o que o critério pede: as colunas lidas por JDBC, uma única linha em error_log com a regra e a chave do evento, e o registro existente sem mudança. O código em FraudEventNormalizer, AuthTimestampParser, AuthorizationFraudService e JpaAuthorizationFraudStore faz o que a spec e o contrato pedem. A migração V3 confere com ENT-1. Dos dois pontos que a revisão de código deixou abertos, confirmei os dois como achados de severidade low: a mensagem JMS ilegível descartada sem registro em error_log, e o timestamp UTC gravado pelo fuso da JVM. Nenhum achado high ou medium.

## Tests

The platform ran the project's tests: 120 passed, 0 failed, 0 skipped.

## Findings

- **J-1 low — Mensagem JMS de tipo não suportado ou ilegível é descartada sem registro em error_log.** Quando a mensagem não é TextMessage nem BytesMessage, ou quando a leitura do corpo lança JMSException, o listener só escreve uma linha no log da aplicação e confirma a mensagem, sem reentrega. Nada é gravado em error_log. O evento se perde sem o aviso que NFR-5 pede para todo evento rejeitado, e a Gestão de fraude não tem como investigar a perda. — api/src/main/java/com/example/demo/messaging/JmsFraudEventListener.java:76-83 (o catch só chama log.error); :94 (IllegalStateException para tipo não suportado) — suggestion: No tipo não suportado ou na falha de leitura do corpo, chamar fraudService.register(null). O corpo nulo é rejeitado por CARD_NUMBER_MISSING e grava um único A006. Assim toda mensagem consumida deixa um aviso no Registro de erro.
- **J-2 low — auth_timestamp em UTC é gravado pelo fuso padrão da JVM.** O timestamp UTC é guardado como LocalDateTime. Nenhuma configuração fixa hibernate.jdbc.time_zone nem hibernate.type.java_time_use_direct_jdbc. Sem elas, o Hibernate converte o LocalDateTime pelo fuso padrão da JVM. Numa JVM com horário de verão, um horário UTC que cai na hora inexistente da mudança de horário pode ser gravado uma hora à frente, o que contraria BR-3 (sem conversão de fuso) e muda a chave. Os testes rodam num fuso sem horário de verão e não pegam o caso. — api/src/main/java/com/example/demo/entity/AuthorizationFraud.java:50-53 (LocalDateTime sem conversão explícita); a busca por time_zone|timezone|java_time em api/ não acha nenhum resultado — suggestion: Definir spring.jpa.properties.hibernate.type.java_time_use_direct_jdbc=true ou spring.jpa.properties.hibernate.jdbc.time_zone=UTC em application.properties. Depois, acrescentar um teste que grave, com o fuso padrão da JVM num fuso com horário de verão, um timestamp dentro da lacuna da mudança de horário e confira o valor lido.
