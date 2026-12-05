# Conformance report: Totalização de pagamentos por chave

- **Feature:** 012-totalizacao-de-pagamentos-por-chave
- **Date:** 2026-12-05
- **Result:** PASS
- **Judged by:** judge 1.4.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_cria_totais_da_chave_com_contagem_creditos_debitos_e_liquido confere em payment_totals a contagem 3 e os valores 120.00/30.00/90.00. Código: PaymentTotalsService.java:135-145 (acumulação), JpaPaymentTotalsStore.java:41-44 (UPDATE e, quando não há linha, INSERT). |
| AC-2 | ✅ | test_ac2_tipo_diferente_de_C_maiusculo_conta_como_debito semeia os tipos D, X, ' ' e 'c' e confere contagem 4, créditos 0.00, débitos 18.00 e líquido -18.00. Código: PaymentTotalsService.java:138 (CREDIT_TYPE.equals, comparação exata). |
| AC-3 | ✅ | test_ac3_cada_registro_entra_so_nos_totais_da_sua_chave semeia os registros intercalados e confere os totais das duas chaves. Código: PaymentTotalsService.java:90 (LinkedHashMap por chave exata). |
| AC-4 | ✅ | test_ac4_soma_aos_totais_existentes_sem_criar_outro confere countTotalsOf(KEY_1)==1 e os valores 8/320.00/80.00/240.00. Código: PaymentTotalsRepository.java:24-26 (UPDATE relativo). |
| AC-5 | ✅ | test_ac5_chave_sem_registros_mantem_os_totais compara coluna a coluna a linha de FUNC0003202603 antes e depois. Código: PaymentTotalsService.java:75 (grava só as chaves acumuladas). |
| AC-6 | ✅ | test_ac6_registros_de_pagamento_continuam_como_estavam compara id, chave, tipo e valor de payment_record antes e depois e confere count==3. Código: JpaPaymentTotalsStore.java:33-36 (só lê payment_record); PaymentRecordRepository.java:25-27. |
| AC-7 | ✅ | test_ac7_sem_validacao_soma_valor_zero_e_nao_corrige_totais confere 2/110.00/40.00/10.00 e um error_log vazio. Código: PaymentTotalsService.java:135-145 (sem validação; o valor zero entra). |
| AC-8 | ✅ | test_ac8_sem_registros_termina_normalmente_sem_gravar confere RC 0, totais inalterados e addTotalsCalls 0, pelo serviço e pelo lançador. Código: PaymentTotalsService.java:75-76; PaymentTotalsLauncher.java:28-35. |
| AC-9 | ✅ | test_ac9_falha_na_gravacao_de_uma_chave_registra_erro_e_segue força a falha depois do UPDATE ou INSERT real e confere o rollback de KEY_1 (com Totais prévio e sem ele), a gravação de KEY_2, um único T002 sem chave nem valores, e o log sem a chave. Código: PaymentTotalsService.java:96-103 (TransactionTemplate por chave). |
| AC-10 | ✅ | test_ac10_falha_na_leitura_registra_erro_nao_grava_e_retorna_16 falha a 2ª leitura e confere RC 16 (serviço e lançador), nenhum Totais, T001 com records_read=1 e error_code_1 com SQLState e classe, sem a chave. Código: PaymentTotalsService.java:65-72. |
| AC-11 | ✅ | test_ac11_nova_execucao_soma_os_mesmos_registros_de_novo roda duas vezes e confere 6/240.00/60.00/180.00 com um único Totais. Código: PaymentTotalsRepository.java:24-26; não há marcação de registros. |

## Summary

A entrega cumpre a spec e o plano. Os 11 testes de PaymentTotalsAcceptanceTest passam e verificam de verdade cada critério: valores no banco por JDBC, linhas do error_log, log capturado e código de saída do lançador. O serviço acumula por chave exata, trata como crédito só o tipo "C", soma aos Totais existentes com um UPDATE relativo nas quatro colunas e cria o registro quando a chave não tem Totais. Cada chave é gravada na sua própria transação, e uma falha de leitura devolve o código 16 sem gravar nada. A migração V4 segue o contrato. Fica só um achado de severidade low: no log do Hibernate (SqlExceptionHelper), a chave de pagamento pode aparecer quando o INSERT falha.

## Tests

The platform ran the project's tests: 212 passed, 0 failed, 0 skipped.

## Findings

- **J-1 low — A chave de pagamento pode aparecer no log do Hibernate quando o INSERT dos totais falha.** O perfil payment-totals baixa para WARN só os loggers de SQL e de parâmetros. O org.hibernate.engine.jdbc.spi.SqlExceptionHelper continua registrando em WARN e ERROR a mensagem do banco quando um comando falha. No PostgreSQL, uma violação de chave primária no INSERT de payment_totals traz o valor no detalhe ('Key (payment_key)=(...) already exists'). A NFR-3 trata a chave como dado pessoal e pede que ela fique fora dos erros registrados. O error_log está correto; o vazamento fica só no log da aplicação e num caso raro (a chave criada entre o UPDATE com 0 linhas e o INSERT). — api/src/main/resources/application-payment-totals.properties:1-6 (só org.hibernate.SQL, BasicBinder e orm.jdbc.bind são silenciados); api/src/main/java/com/example/demo/repository/JpaPaymentTotalsStore.java:41-44 (UPDATE e depois INSERT nativo); V4__Create_payment_tables.sql:16 (PK em payment_key). — suggestion: Acrescentar em application-payment-totals.properties a linha logging.level.org.hibernate.engine.jdbc.spi.SqlExceptionHelper=OFF. O T002 no error_log já registra a falha, com o SQLState e as classes, sem a chave.
