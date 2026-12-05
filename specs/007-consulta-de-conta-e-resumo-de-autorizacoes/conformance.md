# Conformance report: Consulta de conta e resumo de autorizações pendentes

- **Feature:** 007-consulta-de-conta-e-resumo-de-autorizacoes
- **Date:** 2026-12-05
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_exibe_cliente_e_limites_da_conta_sem_numero_do_cartao (passou): confere o ID da conta, o cliente 123456789, o nome, as duas linhas do endereço, o telefone e os limites 5000.00/1000.00 com escala exata, sem message e sem o número do cartão, e as consultas na ordem da BR-2. Código: AccountAuthorizationSummaryService.java:126-166 e toAccount/toCustomer em :225-242. |
| AC-2 | ✅ | test_ac2_exibe_resumo_do_resumo_e_nao_altera_nada (passou): os totais 3/1800.00/1/200.00/1800.00/0.00 vêm do Resumo, que foi semeado com limites diferentes dos da Conta; a linha do Resumo continua igual e nenhum detalhe é criado. Código: toTotals em AccountAuthorizationSummaryService.java:245-254; JpaPendingAuthorizationSummaryReader.java:28-32 é readOnly. |
| AC-3 | ✅ | test_ac3_sem_resumo_exibe_mensagem_e_campos_do_resumo_em_branco (passou): a mensagem é exata, summary é omitido, nenhum resumo é criado e o error_log fica vazio. Código: AccountAuthorizationSummaryService.java:157-164 e SummaryScreenOutcome.java:15; na tela, page.tsx:29-32 deixa em branco o que vier ausente. |
| AC-4 | ✅ | test_ac4_id_em_branco_pede_o_id_sem_consultar (passou): ID nulo, vazio ou só espaços dá 422 account_id_required, 'Informe o ID da conta.', focus_field e nenhuma consulta. Código: validateAccountId/isBlank em AccountAuthorizationSummaryService.java:179-207. |
| AC-5 | ✅ | test_ac5_id_nao_numerico_recusado_sem_consultar (passou): os três exemplos do critério dão 422 account_id_not_numeric, sem nenhuma consulta. Código: AccountAuthorizationSummaryService.java:183-188. |
| AC-6 | ✅ | test_ac6_id_sem_11_digitos_recusado_e_zeros_a_esquerda_aceitos (passou): 10 e 12 dígitos dão 422 account_id_invalid_length; '00000000001' é consultado (lookup com o ID 1). Código: AccountAuthorizationSummaryService.java:189-191 e :124. |
| AC-7 | ✅ | test_ac7_conta_fora_da_referencia_cruzada_nao_encontrada (passou): 404, mensagem exata, focus_field e account_id mantido; só a referência cruzada é consultada e nada vai ao error_log. Código: AccountAuthorizationSummaryService.java:128-132. |
| AC-8 | ✅ | test_ac8_conta_fora_do_cadastro_de_contas_nao_encontrada (passou): 404 account_not_found, mensagem exata, consultas só da referência cruzada e da conta. Código: AccountAuthorizationSummaryService.java:138-143. |
| AC-9 | ✅ | test_ac9_cliente_nao_encontrado_sem_dados (passou): 404 customer_not_found, 'Cliente 123456789 não encontrado.', sem dados e sem ler o Resumo. Código: AccountAuthorizationSummaryService.java:146-151; o ID do cliente sai com 9 dígitos (:265-267). |
| AC-10 | ✅ | test_ac10_falha_tecnica_em_cada_consulta_registra_um_erro_critico (passou): para cada uma das quatro consultas, 503 com a mensagem exata, interrupção das consultas seguintes e um único registro CRITICAL de V001 a V004, com event_key = o ID da conta, a operação e a classe da exceção, sem dados pessoais. Código: call/recordError em AccountAuthorizationSummaryService.java:167-170, :213-220 e :287-296; ErrorLocation.java:44-47. |
| AC-11 | ✅ | test_ac11_nova_consulta_substitui_mensagem_e_dados_anteriores (passou): depois do 404, uma nova consulta traz os dados de AC-1 e AC-2 sem message, e uma nova consulta após um 503 volta a funcionar. Na tela, page.tsx:107-111 troca a mensagem e os dados. |
| AC-12 | ✅ | test_ac12_f3_e_voltar_ao_menu_levam_ao_menu_sem_consultar (passou): PF3 e BACK_TO_MENU, com e sem ID, devolvem navigation main_menu com url /menu, sem dados e sem nenhuma consulta. Código: AccountAuthorizationSummaryService.java:94-114. O botão 'Voltar ao menu' é renderizado sempre (page.tsx:177-179), e F3 vira PF3 (page.tsx:130-139). |
| AC-13 | ✅ | test_ac13_tecla_sem_funcao_responde_tecla_invalida_sem_consultar (passou): PF5, PF7, PF8, PF12 e uma ação desconhecida dão 422 invalid_key 'Tecla inválida.', sem nenhuma consulta. Código: AccountAuthorizationSummaryService.java:97-99. A tela troca só a mensagem e mantém o ID e os dados (page.tsx:101-105). |
| AC-14 | ✅ | test_ac14_sem_autenticacao_ou_sem_permissao_recusado_e_com_permissao_consulta (passou): sem token e com token inválido dá 401 com AccessError; com token sem a permissão ou só com a da fraude dá 403; nada é consultado; com o escopo próprio, a consulta funciona como em AC-1. Código: SecurityConfig.java, hasAuthority('SCOPE_account-authorization-summary') e textos próprios da rota. |

## Summary

Os 14 critérios têm testes de aceitação que passam e que conferem de fato o que cada critério pede: status, error_code, mensagem exata, ausência de dados, ordem e quantidade de consultas, leituras do Resumo, linhas do error_log e tabelas intactas. O código faz o que os testes conferem: AccountAuthorizationSummaryService, SummaryScreenOutcome, SecurityConfig e a tela page.tsx seguem a BR-1 a BR-10 e o contrato API-1/API-2, com os mesmos códigos, status, campos snake_case e V001 a V004. Não achei nenhum desvio da spec, das decisões nem do contrato. Fica só uma nota informativa: duas partes de UI (a ação "Voltar ao menu" sempre visível e a tela mantida em "Tecla inválida.") estão só no código web e nenhum teste automatizado as confere.

## Tests

The platform ran the project's tests: 154 passed, 0 failed, 0 skipped.

## Findings

- **J-1 info — Partes de UI de AC-12 e AC-13 sem teste automatizado.** Nenhum teste automatizado confere que a ação 'Voltar ao menu' está sempre visível (AC-12) nem que a tela mantém o ID e os dados depois de 'Tecla inválida.' (AC-13). Os testes da API cobrem o contrato, e o código web faz o que a spec pede; só a verificação manual da T-08 confere essas duas partes. — web/src/app/authorization-summary/page.tsx:177-179 (o botão é renderizado sempre) e :101-105 (invalid_key troca só a mensagem); não há teste de componente no web. — suggestion: Opcional: um teste de componente da página que confira o botão 'Voltar ao menu' renderizado em todos os estados e a tela mantida depois de uma resposta invalid_key.
