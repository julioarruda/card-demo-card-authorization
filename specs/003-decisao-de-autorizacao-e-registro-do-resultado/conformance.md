# Conformance report: Decisão de autorização por ordem de prioridade dos motivos e registro do resultado

- **Feature:** 003-decisao-de-autorizacao-e-registro-do-resultado
- **Date:** 2026-12-03
- **Result:** PASS
- **Judged by:** judge 1.3.0 · round 1

## Acceptance criteria

| Criterion | Status | Evidence |
| --- | --- | --- |
| AC-1 | ✅ | test_ac1_fundos_insuficientes_antes_de_conta_encerrada_com_resumo (status C e N): resposta 05/4100/0.00, nenhum error_log, registro do cartão consultado uma vez. Código: AuthorizationDecisionService.decide, onde 4100 é avaliado antes de 4300 (diff, `if (amount.compareTo(available) > 0)`). |
| AC-2 | ✅ | test_ac2_fundos_insuficientes_antes_de_conta_encerrada_sem_resumo: sem resumo, conta 2000/1900, pedido de 150 → 05/4100. Código: decide usa account.getCreditLimit()/getCurrentBalance() quando summary é null. |
| AC-3 | ✅ | test_ac3_cartao_fora_da_xref_recusa_3100_sem_avaliar_credito: 05/3100; lookupCardCalls e getAccountCalls ficam em 0; resumos sem mudança; nenhum detalhe; só A001. Código: lookUpMasterData devolve null depois de A001. |
| AC-4 | ✅ | test_ac4_conta_nao_encontrada_recusa_3100_e_nao_4100: 05/3100; resumo igual ao anterior; nenhum detalhe; só A002. Código: lookUpMasterData devolve null quando a conta não é encontrada. |
| AC-5 | ✅ | test_ac5_cliente_nao_encontrado_so_avisa_e_nao_muda_o_motivo: 05/4100 e um único log, A003 WARNING APP. Código: lookUpMasterData só registra A003 e segue. |
| AC-6 | ✅ | test_ac6_conta_com_status_nao_ativo_recusa_4300 (C e N): 05/4300/0.00. Código: decide, `!ACTIVE_ACCOUNT_STATUS.equals(account.getAccountStatus())` → ACCOUNT_CLOSED. |
| AC-7 | ✅ | test_ac7_falha_na_consulta_do_resumo_i002_e_9000: tabela renomeada para forçar a falha → 05/9000; I002 CRITICAL 'IMS GET SUMMARY FAILED'; resumo sem mudança; nenhum detalhe. Código: runUnit lança TechnicalFailure(I002). |
| AC-8 | ✅ | test_ac8_recusa_4100_atualiza_resumo_e_registra_detalhe: recusadas 2/700.00, aprovadas 2/800.00, saldo 4900.00; um detalhe com account_id, 05, 4100, 0.00, D, 5000.00/4900.00. Código: decision passada a pendingAuthorizationService.register. |
| AC-9 | ✅ | test_ac9_recusa_4100_cria_resumo_e_registra_detalhe: resumo criado com customer_id, 2000/400, recusadas 1/150, zeros nos demais campos; detalhe 05/4100/D com 2000.00/1900.00. |
| AC-10 | ✅ | test_ac10_aprovacao_atualiza_resumo_e_registra_detalhe_p: 00/0000/1000.00; aprovadas 3/1800.00; saldo 2200.00; saldo de saque 0.00; recusadas sem mudança; detalhe P. |
| AC-11 | ✅ | test_ac11_cartao_inativo_recusa_4200: markCardInactive, sem resumo, conta 2000/500 → 05/4200, sem erro. Código: decide, `if (!cardActive)` → CARD_INACTIVE; AuthorizationProcessingService passa masterData.card().isActive(). |
| AC-12 | ✅ | test_ac12_cartao_inativo_antes_de_conta_encerrada (null, vazio, C, N): 05/4200. Código: 4200 é avaliado antes de 4300 em decide. |
| AC-13 | ✅ | test_ac13_fundos_insuficientes_antes_de_cartao_inativo: cartão inativo, disponível 100, pedido de 500 → 05/4100. Código: 4100 é avaliado antes de 4200. |
| AC-14 | ✅ | test_ac14_fraude_nao_avaliada_aprova_sem_5100_nem_5200: 00/0000/1000.00; nenhuma resposta nem detalhe com 5100/5200. O plano aprovado (D-9) registra que não existe Registro de fraude no sistema, e decide não tem porta de fraude. |
| AC-15 | ✅ | test_ac15_falha_na_consulta_do_registro_do_cartao_c004_e_9000: 05/9000; um único log C004 CRITICAL CICS 'FAILED TO READ CARD FILE' com event_key = cartão; conta não consultada; resumo sem mudança; nenhum detalhe. Código: lookUpMasterData usa `call(ErrorLocation.C004, cardNumber, ...)`; ErrorLocation.C004. |
| AC-16 | ✅ | test_ac16_recusa_4300_atualiza_resumo_e_registra_detalhe: recusadas 2/1200.00, aprovadas e saldo sem mudança; detalhe 05/4300/0.00/D com 5000.00/1200.00. |
| AC-17 | ✅ | test_ac17_recusa_4200_cria_resumo_e_registra_detalhe: resumo criado com 2000/400, recusadas 1/1000.00, zeros; detalhe 05/4200/D com 2000.00/500.00. |
| AC-18 | ✅ | test_ac18_registro_do_cartao_nao_encontrado_a005_e_3100: 05/3100; um único log A005 WARNING APP 'CARD NOT FOUND IN MASTER' com event_key = cartão; conta não consultada; resumo sem mudança; nenhum detalhe. Código: lookUpMasterData, `card.isEmpty()` → record(A005, cardNumber) e return null. |
| AC-19 | ✅ | test_ac19_conta_sem_status_recusa_4300 (null e vazio): 05/4300. Código: decide compara com `"Y".equals(...)`, seguro contra nulo. |

## Summary

Os 19 critérios têm testes que passam e que verificam de fato o que cada critério pede: a resposta exata, o resumo, o detalhe, o Registro de erro e as chamadas à porta. A ordem de prioridade 4100 → 4200 → 4300 → aprovação está em AuthorizationDecisionService.decide. A consulta do registro do cartão, com A005/3100 e C004/9000, está em AuthorizationProcessingService.lookUpMasterData, logo depois da referência cruzada. O AC-14 segue a D-9 do plano aprovado: o sistema ainda não tem Registro de fraude. Ficam dois achados `low`: o indicador primitivo em CardDto (vindo do code review) e a observação de arquitetura. Nenhum dos dois afasta a entrega do que foi aprovado.

## Tests

The platform ran the project's tests: 84 passed, 0 failed, 0 skipped.

## Findings

- **J-1 low — CardDto.active primitivo não distingue indicador ausente de cartão inativo.** O Javadoc da porta diz que uma resposta sem o indicador de ativo é MasterDataAccessException (C004). Mas `active` é `boolean` primitivo. Quando houver um adaptador real de EXT-3, um JSON sem `active` será lido como `false`. O cartão seria então recusado com 4200, em vez de virar falha técnica C004/9000, como pedem o contrato (Card.active obrigatório) e a BR-5. Hoje não acontece nada disso, porque só existe o stand-in em memória. — api/src/main/java/com/example/demo/dto/CardDto.java:17 (`private boolean active;`); api/src/main/java/com/example/demo/service/MasterDataClient.java:21-25; api/src/main/java/com/example/demo/service/AuthorizationProcessingService.java (`masterData.card().isActive()` na chamada a decide). — suggestion: Trocar o campo para `Boolean active` em CardDto. Quando o valor for nulo, lançar MasterDataAccessException no cliente, ou TechnicalFailure(C004, cardNumber) em lookUpMasterData. Depois, passar `Boolean.TRUE.equals(card.getActive())` para decide.
- **J-2 low — Architecture: nova dependência api.client → api.dto.** O mapa de arquitetura não tem a relação de api.client para api.dto, que aparece com o uso de CardDto no StandInMasterDataClient. É só uma observação, para uma pessoa decidir se atualiza o mapa. — api/src/main/java/com/example/demo/client/StandInMasterDataClient.java (import com.example.demo.dto.CardDto). — suggestion: Registrar a relação api.client → api.dto no mapa de arquitetura, se for aceita.
