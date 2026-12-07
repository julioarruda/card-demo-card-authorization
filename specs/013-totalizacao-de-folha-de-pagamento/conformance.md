# Conformance report: Totalização de folha de pagamento

- **Feature:** 013-totalizacao-de-folha-de-pagamento
- **Date:** 2026-12-07
- **Result:** PASS
- **Judged by:** judge 1.4.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_bruto_e_soma_de_salario_bonus_hora_extra_e_adicional (passed) verifica que gross_pay = 3850.00. No código, PayrollTotalsService.java:143-147 soma os lançamentos da categoria GROSS_PAY, e PayrollPaymentType.java:12-15 define essa categoria. |
| AC-2 | ✅ | test_ac2_impostos_retidos_sao_a_soma_dos_quatro_impostos (passed) verifica que taxes_withheld = 900.00. A soma da categoria TAX está em PayrollTotalsService.java:146, com os quatro impostos em PayrollPaymentType.java:16-19. |
| AC-3 | ✅ | test_ac3_deducoes_e_liquido_bruto_menos_impostos_e_deducoes (passed) verifica deductions = 200.00 e net_pay = 2750.00. O código está em PayrollTotalsService.java:147 e o cálculo do líquido em PayrollTotalsService.java:154. |
| AC-4 | ✅ | test_ac4_cabecalho_com_id_do_funcionario_e_periodo_sem_transformacao (passed) verifica employee_id = 'FUNC0001' e pay_period = '202603', lidos sem trim. O código, em PayrollTotalsService.java:130-133, usa substring por code points. |
| AC-5 | ✅ | test_ac5_horas_trabalhadas_sao_regulares_mais_extras (passed) verifica hours_worked = 170.50. A soma está em PayrollTotalsService.java:156. |
| AC-6 | ✅ | test_ac6_horas_acima_de_999_99_passam_a_999_99_sem_aviso (passed) verifica 999.99, os totais da AC-1 à AC-3 e o error_log vazio. O limite e o corte em 2 casas estão em PayrollTotalsService.java:157-160. |
| AC-7 | ✅ | test_ac7_valores_negativos_sem_recusa_nem_correcao_e_liquido_negativo (passed) verifica bruto 900, impostos 200, deduções 900, líquido -200, os detalhes com -100.00, a entrada sem mudança e nenhum erro. No código, PayrollTotalsService.java:140-154 não valida o sinal. |
| AC-8 | ✅ | test_ac8_chave_de_14_caracteres_com_simbolos_e_processada_como_esta (passed) verifica a chave 'ab-01 /2026XY' gravada como veio, o ID 'ab-01 /', o período '2026XY', os totais, as horas e os detalhes. O código está em PayrollTotalsService.java:128-133, e a chave fica em VARCHAR (V5__Create_payroll_tables.sql:31). |
| AC-9 | ✅ | test_ac9_chave_de_15_caracteres_e_recusada_com_erro_e_a_execucao_segue (passed) verifica: nada gravado para FUNC0001, R2 gravado, um único F003 APP sem a chave, log sem a chave e RC 0. O código está em PayrollTotalsService.java:98-101 e 120-122. |
| AC-10 | ✅ | test_ac10_um_detalhe_por_lancamento_numerado_de_001_na_ordem_da_entrada (passed) verifica os 9 detalhes '001 salário 3000.00 salário'…'009 dedução 200.00 dedução' e o ID e o período de cada um. O código está em PayrollTotalsService.java:150-152 e JpaPayrollTotalsStore.java:64-68. |
| AC-11 | ✅ | test_ac11_detalhes_sem_ordenar_juntar_nem_omitir_valor_zero (passed) verifica os 4 detalhes na ordem da entrada, incluindo o bônus 0.00. O código está em PayrollTotalsService.java:140-153. |
| AC-12 | ✅ | test_ac12_registro_com_mais_de_999_lancamentos_e_recusado_e_a_execucao_segue (passed) verifica: nada gravado para FUNC0005, R2 gravado, um único F004 APP sem a chave e limite de leitura ≤ 1000. O código está em PayrollTotalsService.java:102-105 e 122. |
| AC-13 | ✅ | test_ac13_nova_execucao_substitui_resumo_e_detalhes_da_chave (passed) parte do resumo anterior e dos 12 detalhes e verifica um único resumo com os valores da AC-1 à AC-5 e só os 9 detalhes. O código está em JpaPayrollTotalsStore.java:53-69, que apaga e depois insere. |
| AC-14 | ✅ | test_ac14_resumo_de_cada_registro_comeca_zerado (passed) verifica R2 com 1500/100/0/1400, horas 100 e os detalhes 001 e 002. Os totais começam de zero em PayrollTotalsService.java:135-137, a cada registro. |
| AC-15 | ✅ | test_ac15_sem_registros_nada_muda_e_termina_normalmente (passed) verifica, pelo serviço e pelo lançador: tabelas sem mudança, replaceSummary não chamado e RC 0. O código está em PayrollTotalsService.java:91-93 e PayrollTotalsLauncher.java:28-35. |
| AC-16 | ✅ | test_ac16_falha_na_leitura_registra_erro_mantem_o_gravado_e_retorna_16 (passed) verifica, pelo serviço e pelo lançador: RC 16, R1 mantido, um F001 DB com SQLState e classe e records_read=1, sem chave, valores nem mensagem. O código está em PayrollTotalsService.java:84-90. |
| AC-17 | ✅ | test_ac17_falha_na_gravacao_mantem_a_chave_como_estava_e_segue (passed). A falha acontece depois de delegar, o que força o rollback. O teste verifica: resumo e 12 detalhes iguais coluna a coluna, R2 gravado, um F002 sem chave nem valores e RC 0. O código está em PayrollTotalsService.java:164-168, com a transação da chave. |
| AC-18 | ✅ | test_ac18_tipo_fora_da_tabela_vira_detalhe_com_descricao_em_branco (passed) verifica o detalhe '002 comissão 50.00' com descrição em branco, os totais 1000/100/0/900 e nenhum erro. O código está em PayrollTotalsService.java:141-152 e PayrollPaymentType.java:53-60. |
| AC-19 | ✅ | test_ac19_o_ultimo_registro_da_mesma_chave_vence (passed) verifica um único resumo com 1500/100/0/1400, horas 100, só os detalhes 001 e 002, as duas gravações para a chave e nenhum erro. O código está em JpaPayrollTotalsStore.java:55-68. |

## Summary

A totalização de folha atende a todos os critérios de AC-1 a AC-19. Cada critério tem um teste que passou em PayrollTotalsAcceptanceTest, e esse teste lê no banco o resumo, os detalhes e o error_log. O PayrollTotalsService segue as BR-1 a BR-10. Monta o resumo a partir de zero, com bruto, impostos e deduções por categoria. O tipo fora da tabela vira detalhe com descrição em branco. As horas são limitadas a 999.99 com DOWN. A chave com mais de 14 caracteres gera F003, e o registro com mais de 999 lançamentos gera F004, os dois sem a chave. A gravação de cada chave usa uma transação própria e uma falha nela gera F002. A falha de leitura gera F001 com records_read e código de retorno 16. A migração V5, as entidades, o ErrorLocation, o lançador e o perfil batem com o contrato e o plano. Não há achado high nem medium.

## Tests

The platform ran the project's tests: 231 passed, 0 failed, 0 skipped.

## Findings

No findings.
