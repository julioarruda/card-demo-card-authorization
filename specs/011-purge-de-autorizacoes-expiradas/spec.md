# Spec: Purge de autorizações pendentes expiradas

- **Feature:** 011-purge-de-autorizacoes-expiradas
- **Source:** `specs/011-purge-de-autorizacoes-expiradas/request.md` (pedido de negócio) e regras do legado Card Authorization (IMS/DB2/MQ) em `context.md` (proposta P-018 da capacidade CAP-002)
- **Date:** 2026-12-05
- **Format:** spec-3

## Problem
No legado, um programa em lote (o purge CBPAUP0C) percorre os resumos e os detalhes das autorizações pendentes e remove os detalhes que passaram do prazo de expiração, ajustando os totais do resumo da conta e removendo o resumo que fica sem detalhes [CLM-0257, CLM-0259]. O sistema novo já registra cada autorização decidida como Detalhe de autorização pendente sob o Resumo de autorizações pendentes da conta (funcionalidades 001 e 003), mas nada remove as autorizações antigas. Sem esta funcionalidade, os detalhes se acumulam sem limite e as contagens e os valores de aprovadas e recusadas do resumo continuam somando autorizações que já expiraram. Esta funcionalidade faz o purge em lote, sem interação com usuário, e para com erro quando não consegue ler ou excluir, sem deixar os totais do resumo divergentes dos detalhes que restam.

## Users and goals
- **Operação de autorizações** (a área que mantém o processamento de autorizações de cartão e dispara as execuções em lote): quer que, a cada execução, as autorizações pendentes expiradas sejam removidas, que os totais de cada resumo reflitam só as autorizações que restam, e que uma falha pare a execução com um sinal claro de erro, sem deixar trabalho pela metade. [CLM-0260]

Nesta spec os valores monetários dos exemplos estão no formato brasileiro (150,00 = cento e cinquenta) e os dados são fictícios. Salvo menção em contrário, os exemplos usam:
- a data corrente 2026-03-20 e o prazo de expiração de 5 dias;
- a "conta-base", ID da conta 12345678901, cujo Resumo de autorizações pendentes tem contagem de aprovadas 2, valor aprovado 250,00, contagem de recusadas 1 e valor recusado 80,00, e três detalhes:
  - "aprovada-antiga": data da autorização 2026-03-10, código de resposta 00, valor da transação 150,00, valor aprovado 150,00;
  - "aprovada-recente": data da autorização 2026-03-18, código de resposta 00, valor da transação 100,00, valor aprovado 100,00;
  - "recusada-antiga": data da autorização 2026-03-12, código de resposta 05, valor da transação 80,00, valor aprovado 0,00.

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como operação de autorizações, quero que a execução do purge exclua os detalhes de autorização pendente cuja idade em dias excede o prazo de expiração, para não guardar autorizações já expiradas. [CLM-0257, CLM-0259, CLM-0326, DEC-0194]
- **US-2** Como operação de autorizações, quero que, a cada detalhe excluído, o resumo da conta tenha a contagem e o valor de aprovadas ou de recusadas ajustados, e que o resumo seja excluído quando não lhe resta nenhum detalhe, para que os totais reflitam só as autorizações que restam. [CLM-0270, CLM-0271, DEC-0028, DEC-0194]
- **US-3** Como operação de autorizações, quero informar o prazo de expiração em dias para cada execução, com um prazo padrão quando ele não é informado ou é inválido, para ajustar quanto tempo as autorizações pendentes são mantidas. [CLM-0282, CLM-0300, DEC-0031, DEC-0195]
- **US-4** Como operação de autorizações, quero que a execução termine normalmente ao chegar ao fim dos resumos e termine com erro (abend) quando uma leitura ou uma exclusão falha, desfazendo o trabalho ainda não confirmado, para saber quando a execução não foi concluída e poder executá-la de novo. [CLM-0265, CLM-0266, CLM-0272, DEC-0022, DEC-0029]
- **US-5** Como operação de autorizações, quero que o trabalho seja confirmado a cada grupo de resumos processados e que uma mensagem de acompanhamento seja registrada a cada certo número de confirmações, para não perder o trabalho já feito numa falha e acompanhar o andamento da execução. [CLM-0342, CLM-0343, DEC-0014]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado a conta-base, quando o purge é executado, então os detalhes "aprovada-antiga" (10 dias) e "recusada-antiga" (8 dias) são excluídos, e o detalhe "aprovada-recente" (2 dias) continua existindo, sem nenhuma alteração. [CLM-0259, CLM-0268, CLM-0269, CLM-0299, CLM-0326, CLM-0335, DEC-0194]
- **AC-2** (US-1) Dado um resumo de outra conta, 10987654321, com um detalhe aprovado de 2026-03-15 às 23:59 (5 dias, igual ao prazo) e um detalhe aprovado de 2026-03-14 às 00:01 (6 dias), quando o purge é executado, então só o detalhe de 2026-03-14 é excluído; o de 2026-03-15 continua existindo e não muda nenhum total do resumo por causa dele; a hora da autorização não altera o resultado. [CLM-0269, CLM-0308, CLM-0332]
- **AC-3** (US-1) Dado a data corrente 2026-01-02 e um resumo com um detalhe de 2025-12-30 (3 dias corridos) e um detalhe de 2025-12-20 (13 dias corridos), quando o purge é executado com o prazo de 5 dias, então só o detalhe de 2025-12-20 é excluído: a idade é contada em dias corridos reais, também na virada do ano. [CLM-0268, CLM-0297, CLM-0329, CLM-0609, DEC-0032]
- **AC-4** (US-2) Dado a conta-base, quando o purge exclui o detalhe "aprovada-antiga", então o resumo da conta-base passa a ter contagem de aprovadas 1 e valor aprovado 100,00 (250,00 menos o valor aprovado 150,00 do detalhe), e a contagem e o valor de recusadas não mudam por causa dessa exclusão. [CLM-0270, CLM-0305, CLM-0330]
- **AC-5** (US-2) Dado a conta-base, quando o purge exclui o detalhe "recusada-antiga", então o resumo da conta-base passa a ter contagem de recusadas 0 e valor recusado 0,00 (80,00 menos o valor da transação 80,00 do detalhe), e a contagem e o valor de aprovadas não mudam por causa dessa exclusão. [CLM-0271, CLM-0280, CLM-0306, CLM-0307, CLM-0331, DEC-0020]
- **AC-6** (US-2) Dado a conta-base, quando o purge termina, então o resumo da conta-base continua existindo, porque lhe resta o detalhe "aprovada-recente", com contagem de aprovadas 1, valor aprovado 100,00, contagem de recusadas 0 e valor recusado 0,00; o ID do cliente, os limites e os saldos de crédito e de saque do resumo não mudam. [CLM-0270, CLM-0271, DEC-0020, DEC-0028, DEC-0194]
- **AC-7** (US-2) Dado um resumo da conta 10987654321 com contagem de aprovadas 1, valor aprovado 60,00, contagem de recusadas 1 e valor recusado 40,00, e só dois detalhes, um aprovado de 2026-03-01 e um recusado de 2026-03-02, ambos expirados, quando o purge é executado, então os dois detalhes e o resumo da conta 10987654321 são excluídos. [CLM-0273, CLM-0339, DEC-0028, DEC-0194]
- **AC-8** (US-2) Dado um resumo da conta 10987654321 com contagem de aprovadas 1, valor aprovado 60,00, contagem de recusadas 1 e valor recusado 40,00, com um detalhe aprovado expirado de 2026-03-01 e um detalhe recusado de 2026-03-19, não expirado, quando o purge é executado, então só o detalhe aprovado é excluído e o resumo continua existindo, com contagem de aprovadas 0 e valor aprovado 0,00, porque ainda lhe resta um detalhe. [CLM-0273, DEC-0028]
- **AC-9** (US-2) Dado um resumo da conta 10987654321 que não tem nenhum detalhe, quando o purge chega a ele, então o resumo é excluído, sem registrar aviso. [DEC-0028, DEC-0194, DEC-0198]
- **AC-10** (US-3) Dado a conta-base e o prazo de expiração informado como 9 dias, quando o purge é executado, então só o detalhe "aprovada-antiga" (10 dias) é excluído; "recusada-antiga" (8 dias) e "aprovada-recente" (2 dias) continuam existindo. [CLM-0282, CLM-0610, CLM-0681]
- **AC-11** (US-3) Dado a conta-base, quando o purge é executado com o prazo de expiração não informado, ou informado como "0", ou como "AB", então o prazo usado é 5 dias e o resultado é o de AC-1. [CLM-0261, CLM-0291, CLM-0296, CLM-0300, CLM-0313, DEC-0031]
- **AC-12** (US-3) Dado a conta-base, quando o purge é executado com o prazo de expiração informado como "150", acima do limite de 2 posições (1 a 99), então o prazo usado é 5 dias e o resultado é o de AC-1. [CLM-0682, DEC-0195]
- **AC-13** (US-4) Dado a conta-base e a conta 10987654321 da AC-7, quando o purge processa o último resumo e não há mais resumos, então o trabalho ainda não confirmado é confirmado e a execução termina normalmente, com código de retorno 0; e, dado que não existe nenhum resumo, a execução termina normalmente, com código de retorno 0, sem alterar nada. [CLM-0265, CLM-0311, CLM-0320]
- **AC-14** (US-4) Dado a frequência de confirmação de 5 resumos, quando a leitura do terceiro resumo falha por motivo técnico, então o purge registra um erro com a descrição técnica da falha, o ID da conta do último resumo lido com sucesso e o total de 2 resumos lidos, registra a mensagem de término anormal, desfaz as exclusões e os ajustes feitos nos dois primeiros resumos (ainda não confirmados), não processa mais nenhum resumo e termina com código de retorno 16. [CLM-0266, CLM-0278, CLM-0321, CLM-0345, CLM-0346, DEC-0022, DEC-0029]
- **AC-15** (US-4) Dado a conta-base, quando a leitura do segundo detalhe dela falha por motivo técnico, então o purge registra um erro com a descrição técnica da falha, o ID da conta 12345678901 e o total de 1 detalhe lido, registra a mensagem de término anormal, desfaz o trabalho ainda não confirmado (o detalhe já excluído da conta-base volta a existir e o resumo volta aos totais de antes da execução) e termina com código de retorno 16. [CLM-0278, CLM-0325, CLM-0345, DEC-0022, DEC-0029, DEC-0034]
- **AC-16** (US-4) Dado a conta-base, quando a exclusão do detalhe "recusada-antiga" falha por motivo técnico, então o purge registra um erro com a descrição técnica da falha e o ID da conta 12345678901, registra a mensagem de término anormal, desfaz o trabalho ainda não confirmado (os detalhes e os totais do resumo da conta-base ficam como antes da execução) e termina com código de retorno 16. [CLM-0272, CLM-0278, CLM-0336, CLM-0345, DEC-0022, DEC-0029, DEC-0194]
- **AC-17** (US-4) Dado a conta 10987654321 da AC-7, quando a exclusão do resumo dela falha por motivo técnico, então o purge registra um erro com a descrição técnica da falha e o ID da conta 10987654321, registra a mensagem de término anormal, desfaz o trabalho ainda não confirmado (os dois detalhes da conta voltam a existir) e termina com código de retorno 16. [CLM-0278, CLM-0340, CLM-0345, DEC-0022, DEC-0029, DEC-0194]
- **AC-18** (US-4) Dado a conta-base, quando a gravação dos totais ajustados do resumo dela falha por motivo técnico, então o purge age como na falha de exclusão (AC-16): registra o erro com o ID da conta 12345678901, desfaz o trabalho ainda não confirmado e termina com código de retorno 16. [DEC-0196]
- **AC-19** (US-4) Dado uma execução que terminou com código de retorno 16 como na AC-16, quando o purge é executado de novo, com a mesma data corrente e sem falha, então o resultado final é o mesmo de uma execução sem falha (AC-1 e AC-6): cada detalhe expirado é excluído uma única vez e os totais de cada resumo são ajustados uma única vez, inclusive os de resumos cujo trabalho já tinha sido confirmado antes da falha. [DEC-0029]
- **AC-20** (US-5) Dado a frequência de confirmação de 2 resumos e cinco resumos com detalhes expirados, quando o purge processa os quatro primeiros e a exclusão de um detalhe do quinto falha, então as exclusões e os ajustes dos quatro primeiros resumos continuam feitos (foram confirmados depois do segundo e do quarto resumo), e só o trabalho do quinto resumo é desfeito. [CLM-0274, CLM-0288, CLM-0310, CLM-0342, DEC-0014, DEC-0029]
- **AC-21** (US-5) Dado sete resumos com detalhes expirados, quando o purge é executado com a frequência de confirmação não informada, ou informada como "0", em branco ou "AB", e a exclusão de um detalhe do sétimo resumo falha, então o trabalho dos cinco primeiros resumos continua feito e o do sexto e do sétimo é desfeito: a frequência usada é 5 resumos. [CLM-0262, CLM-0292, CLM-0301, CLM-0314]
- **AC-22** (US-5) Dado a frequência de confirmação de 1 resumo, a frequência da mensagem de acompanhamento de 2 confirmações e cinco resumos, quando o purge é executado sem falha, então são registradas exatamente duas mensagens de acompanhamento, depois da segunda e da quarta confirmação, cada uma com o total de resumos lidos até então (2 e 4) e o ID da conta do último resumo lido; e, com a frequência da mensagem não informada, zero ou em branco, a frequência usada é 10 confirmações; as mensagens são registradas sempre, sem depender de indicador de depuração. [CLM-0263, CLM-0293, CLM-0302, CLM-0343, DEC-0014, DEC-0033, DEC-0199]
- **AC-23** (US-5) Dado a frequência de confirmação de 5 resumos, quando a confirmação do trabalho, depois do quinto resumo, falha por motivo técnico, então o purge registra um erro com a descrição técnica da falha, o total de 5 resumos lidos e o ID da conta do quinto resumo, registra a mensagem de término anormal, desfaz o trabalho não confirmado e termina com código de retorno 16. [CLM-0276, CLM-0289, CLM-0344, DEC-0022, DEC-0033]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** O purge é uma execução em lote, sem interação com usuário. Ele obtém a data corrente uma única vez, no início, e percorre todos os Resumos de autorizações pendentes e, para cada resumo, todos os seus detalhes; cada detalhe é avaliado, excluído ou mantido, antes de passar ao próximo resumo. (AC-1, AC-13) [CLM-0255, CLM-0260, CLM-0312]
- **BR-2** A idade de um detalhe é o número de dias corridos entre a data da autorização do detalhe e a data corrente, contados como datas reais, também entre anos diferentes. A hora da autorização não entra no cálculo. (AC-2, AC-3) [CLM-0268, CLM-0297, CLM-0308, CLM-0329, CLM-0609, DEC-0032]
- **BR-3** Um detalhe está expirado quando a sua idade é maior que o prazo de expiração; com idade igual ou menor que o prazo, o detalhe é mantido e nenhum total do resumo muda por causa dele. Todo detalhe expirado é excluído, sem ser marcado nem arquivado. (AC-1, AC-2, AC-3, AC-10) [CLM-0259, CLM-0269, CLM-0299, CLM-0326, CLM-0332, DEC-0194]
- **BR-4** O prazo de expiração é um número inteiro de dias, de 1 a 99 (2 posições), informado para cada execução (PEXPIRYDAYS no legado). Quando não é informado, não é numérico ou é zero, o prazo é 5 dias; acima de 99, também é 5 dias. (AC-10, AC-11, AC-12) [CLM-0261, CLM-0282, CLM-0291, CLM-0296, CLM-0300, CLM-0313, CLM-0610, CLM-0681, CLM-0682, DEC-0031, DEC-0195]
- **BR-5** Ao excluir um detalhe com código de resposta 00 (aprovada), o resumo da mesma conta tem a contagem de aprovadas diminuída em 1 e o valor aprovado diminuído do valor aprovado do detalhe. Ao excluir um detalhe com qualquer outro código de resposta (recusada), o resumo tem a contagem de recusadas diminuída em 1 e o valor recusado diminuído do valor da transação do detalhe, espelhando o que o registro da autorização somou. Nenhum outro dado do resumo muda. O purge não confere os totais do resumo com a soma dos detalhes antes de ajustá-los. (AC-4, AC-5, AC-6, AC-8) [CLM-0270, CLM-0271, CLM-0280, CLM-0305, CLM-0306, CLM-0307, CLM-0330, CLM-0331, DEC-0020, DEC-0030]
- **BR-6** Depois de avaliados todos os detalhes de um resumo, o resumo é excluído quando não lhe resta nenhum detalhe, aprovado ou recusado, inclusive quando ele não tinha nenhum detalhe, caso em que nenhum aviso é registrado; quando ainda lhe resta algum detalhe, o resumo é mantido, com os totais ajustados, mesmo que a contagem de aprovadas tenha chegado a zero. (AC-6, AC-7, AC-8, AC-9) [CLM-0273, CLM-0339, DEC-0028, DEC-0194, DEC-0198]
- **BR-7** Quando não há mais resumos a ler (fim dos dados), o purge confirma o trabalho ainda não confirmado e termina normalmente, com código de retorno 0. (AC-13) [CLM-0265, CLM-0311, CLM-0320]
- **BR-8** Uma falha técnica ao ler um resumo, ler um detalhe, excluir um detalhe, excluir um resumo, gravar os totais ajustados de um resumo ou confirmar o trabalho encerra o purge imediatamente: ele registra um erro com a descrição técnica da falha e o ID da conta do resumo em processamento (na falha de leitura de resumo, o do último resumo lido com sucesso), mais o total de resumos lidos na falha de leitura de resumo ou de confirmação, ou o total de detalhes lidos na falha de leitura de detalhe; registra a mensagem de término anormal; desfaz o trabalho não confirmado (BR-9); não processa mais nada; e termina com código de retorno 16; a falha na gravação dos totais ajustados é tratada como a falha de exclusão. (AC-14, AC-15, AC-16, AC-17, AC-18, AC-23) [CLM-0266, CLM-0272, CLM-0276, CLM-0278, CLM-0289, CLM-0321, CLM-0325, CLM-0336, CLM-0340, CLM-0344, CLM-0345, CLM-0346, DEC-0022, DEC-0033, DEC-0034, DEC-0196]
- **BR-9** O trabalho do purge (exclusões de detalhes, ajustes e exclusões de resumos) é confirmado a cada grupo de resumos processados, do tamanho da frequência de confirmação (PCHKPFREQ no legado), e no fim normal (BR-7). Os ajustes e as exclusões de um mesmo resumo são confirmados juntos. Numa falha, todo o trabalho feito desde a última confirmação é desfeito, e o já confirmado é mantido. Uma nova execução retoma o trabalho: o que foi desfeito é processado de novo e o já confirmado não é repetido, sem nenhum identificador de checkpoint guardado. A frequência de confirmação é um número inteiro de resumos, de 1 a 99; quando não é informada, está em branco, é zero, não é numérica ou passa de 99, é 5 resumos. (AC-14, AC-19, AC-20, AC-21) [CLM-0262, CLM-0274, CLM-0288, CLM-0292, CLM-0301, CLM-0310, CLM-0314, CLM-0342, DEC-0014, DEC-0029, DEC-0195, DEC-0197]
- **BR-10** A cada número de confirmações igual à frequência da mensagem de acompanhamento (PCHKPDISFREQ no legado), o purge registra uma mensagem de acompanhamento com o total de resumos lidos até então e o ID da conta do último resumo lido. A frequência da mensagem é um número inteiro de confirmações, de 1 a 99; quando não é informada, está em branco, é zero, não é numérica ou passa de 99, é 10 confirmações. A mensagem é sempre registrada, sem depender de indicador de depuração, serve só para acompanhamento e não muda o processamento. (AC-22) [CLM-0263, CLM-0293, CLM-0302, CLM-0343, DEC-0014, DEC-0033, DEC-0195, DEC-0199]

## Non-functional requirements
- **NFR-1** [data] A funcionalidade não cria armazenamento novo: exclui Detalhes de autorização pendente e Resumos de autorizações pendentes já mantidos pelas funcionalidades 001 e 003 e altera no resumo só a contagem e o valor de aprovadas e de recusadas. A exclusão é definitiva: nada é marcado, arquivado nem copiado antes de excluir [DEC-0194]. A data da autorização é usada como data real, já convertida da representação em complemento do legado [DEC-0004, DEC-0016]. Os valores monetários são decimais exatos [DEC-0048]. O trabalho é confirmado por grupos de resumos e desfeito por inteiro desde a última confirmação em qualquer falha [DEC-0029]. (AC-1, AC-4, AC-5, AC-6, AC-7, AC-14, AC-20)
- **NFR-2** [integration] Not applicable: o purge não troca dados com outro sistema; lê, altera e exclui só dados do próprio sistema de autorização [CLM-0290].
- **NFR-3** [security] O purge roda sem interação com usuário [CLM-0260]; os parâmetros de cada execução (prazo de expiração e frequências) são validados e, fora do permitido, substituídos pelo padrão (BR-4, BR-9, BR-10). Os erros e as mensagens de acompanhamento trazem só o ID da conta, totais e a descrição técnica da falha: nunca o número do cartão ou outro dado pessoal. Testes e especificações usam só dados fictícios. (AC-11, AC-12, AC-14, AC-22)
- **NFR-4** [performance] Not applicable: as fontes não definem meta de tempo nem de volume para o purge; o tamanho de cada unidade de trabalho é o da frequência de confirmação (BR-9).
- **NFR-5** [audit] Cada falha deixa um único erro registrado, com os dados de BR-8, e a mensagem de término anormal [DEC-0022]; uma execução sem falha registra só as mensagens de acompanhamento de BR-10, sempre [DEC-0199]. Não há registro de cada detalhe ou resumo excluído. (AC-14, AC-15, AC-16, AC-17, AC-22, AC-23)

## Use cases
- **UC-1** Executar o purge das autorizações pendentes expiradas (US-1, US-2, US-3, US-4, US-5) [CLM-0257, CLM-0259, CLM-0260, DEC-0194, DEC-0196, DEC-0198]
  - Actors: operação de autorizações, que dispara a execução em lote; o sistema de autorização.
  - Preconditions: existem, ou não, Resumos de autorizações pendentes (ENT-1) com seus Detalhes de autorização pendente (ENT-2), registrados pelas funcionalidades 001 e 003.
  - Main flow:
    1. A operação de autorizações dispara a execução do purge, informando, se quiser, o prazo de expiração, a frequência de confirmação e a frequência da mensagem de acompanhamento. [CLM-0260, CLM-0284]
    2. O sistema valida os parâmetros, aplicando os padrões (5 dias, 5 resumos, 10 confirmações) aos ausentes ou inválidos, e obtém a data corrente. [CLM-0261, CLM-0301, CLM-0302, CLM-0312, DEC-0031]
    3. O sistema lê o próximo Resumo de autorizações pendentes (ENT-1). [CLM-0319]
    4. O sistema lê o próximo Detalhe de autorização pendente (ENT-2) desse resumo. [CLM-0323]
    5. O sistema calcula a idade do detalhe em dias corridos; se ela é maior que o prazo, exclui o detalhe e ajusta a contagem e o valor de aprovadas ou de recusadas do resumo; volta ao passo 4. [CLM-0269, CLM-0270, CLM-0271, CLM-0335, DEC-0020, DEC-0032]
    6. Quando o resumo não tem mais detalhes a ler, o sistema exclui o resumo, se não lhe resta nenhum detalhe, ou grava os totais ajustados, se ainda lhe resta algum. [CLM-0324, DEC-0028]
    7. Quando o número de resumos processados desde a última confirmação atinge a frequência de confirmação, o sistema confirma o trabalho e, a cada número de confirmações igual à frequência da mensagem, registra a mensagem de acompanhamento; volta ao passo 3. [CLM-0342, CLM-0343, DEC-0014, DEC-0033]
  - Alternative, from step 3: não há mais resumos; o sistema confirma o trabalho ainda não confirmado e termina normalmente, com código de retorno 0. [CLM-0265, CLM-0311, CLM-0320]
  - Alternative, from step 4: o resumo não tem nenhum detalhe; o sistema segue para o passo 6 e exclui o resumo. [DEC-0028]
  - Alternative, from step 5: a idade é igual ou menor que o prazo; o detalhe é mantido, nenhum total muda e o sistema volta ao passo 4. [CLM-0332]
  - Exception, from step 3: a leitura do resumo falha; o sistema registra o erro com o ID da conta do último resumo lido e o total de resumos lidos, desfaz o trabalho não confirmado e termina com código de retorno 16. [CLM-0266, CLM-0321, CLM-0345, DEC-0022, DEC-0029]
  - Exception, from step 4: a leitura do detalhe falha; o sistema registra o erro com o ID da conta e o total de detalhes lidos, desfaz o trabalho não confirmado e termina com código de retorno 16. [CLM-0325, DEC-0022, DEC-0029]
  - Exception, from step 5: a exclusão do detalhe ou a gravação do ajuste falha; o sistema registra o erro com o ID da conta, desfaz o trabalho não confirmado e termina com código de retorno 16. [CLM-0272, CLM-0336, DEC-0022, DEC-0029]
  - Exception, from step 6: a exclusão do resumo ou a gravação dos totais ajustados falha; o sistema age como na exceção anterior. [CLM-0340, DEC-0022, DEC-0029, DEC-0196]
  - Exception, from step 7: a confirmação falha; o sistema registra o erro com o total de resumos lidos e o ID da conta, desfaz o trabalho não confirmado e termina com código de retorno 16. [CLM-0276, CLM-0289, CLM-0344, DEC-0033]
  - Postconditions: não resta nenhum Detalhe de autorização pendente expirado na data corrente da execução; cada resumo que restou tem só detalhes não expirados, com a contagem e o valor de aprovadas e de recusadas diminuídos pelos detalhes excluídos; não resta nenhum resumo sem detalhes.

## Data
- **ENT-1** Resumo de autorizações pendentes (o mesmo das funcionalidades 001 e 003)
  - Identity: um resumo por conta, identificado pelo ID da conta [CLM-0309]
  - ID da conta: number, required [CLM-0309]
  - contagem de aprovadas: number, required [CLM-0270, CLM-0305]
  - valor aprovado: decimal, required [CLM-0270, CLM-0305]
  - contagem de recusadas: number, required [CLM-0271, CLM-0306]
  - valor recusado: decimal, required [CLM-0271, CLM-0307]
- **ENT-2** Detalhe de autorização pendente (o mesmo das funcionalidades 001 e 003)
  - Identity: a conta mais a data e a hora da autorização (como nas funcionalidades 001 e 003)
  - conta: reference ENT-1, required [CLM-0309]
  - data da autorização: date, required [CLM-0281, DEC-0004, DEC-0016]
  - hora da autorização: text, required (não usada pelo purge) [CLM-0308]
  - código de resposta (PAAUTHRESPCODE): enumeration, required, allowed: 00 | 05 [CLM-0280]
  - valor aprovado (PAAPPROVEDAMT): decimal, required [CLM-0305, CLM-0330]
  - valor da transação: decimal, required [CLM-0307, CLM-0331]
- **ENT-3** Registro de erro (só nas falhas e nas mensagens de acompanhamento) [DEC-0022]
  - Identity: none
  - nível: enumeration, required, allowed: informação | crítico
  - mensagem: text, required [CLM-0278, CLM-0345]
  - descrição técnica da falha: text, optional [CLM-0278]
  - ID da conta: number, optional [CLM-0278, DEC-0033]
  - total de resumos lidos: number, optional [CLM-0321, CLM-0343]
  - total de detalhes lidos: number, optional [CLM-0325]

## Out of scope
- Marcar os detalhes expirados como expirados (status de correspondência E) ou arquivá-los em vez de excluí-los como previa a DEC-0005; para o purge, a decisão foi excluir. [DEC-0194]
- Excluir ou alterar os Registros de fraude das autorizações excluídas, ou tratar de forma diferente autorizações com fraude reportada.
- Ajustar o saldo de crédito, o saldo de saque ou os limites do resumo ao excluir um detalhe; conferir os totais do resumo com a soma dos detalhes. [DEC-0030]
- Mensagens de depuração antes de ler ou excluir e o indicador de depuração (PDEBUGFLAG no legado). [CLM-0264, CLM-0279, CLM-0294, CLM-0315, CLM-0333, CLM-0337, DEC-0193]
- O identificador de checkpoint "RMAD" com contador de 4 dígitos, usado no reinício do IMS. [CLM-0295, CLM-0303, CLM-0341, DEC-0035, DEC-0197]
- PSB, chamadas DL/I, JCL e leitura do SYSIN, porque o IMS é removido no sistema novo. [CLM-0285, CLM-0286, CLM-0304, CLM-0318, CLM-0322, CLM-0334, CLM-0338, DEC-0001]
- Agendar as execuções, e uma tela ou operação para disparar, acompanhar ou interromper o purge; mudar o prazo ou as frequências durante uma execução.
- Relatório ou totais ao fim da execução, exportação ou cópia das autorizações excluídas, histórico ou trilha de auditoria das exclusões, e notificações.
- Várias execuções do purge ao mesmo tempo, ou várias instâncias repartindo os resumos.
- Tratamento próprio para autorizações registradas para uma conta enquanto o purge a processa, além do que a unidade de confirmação já garante.
- Mudar o registro das autorizações (funcionalidades 001 e 003) ou a consulta do resumo (funcionalidade 007).

## Open questions
- [x] **Q-1** Decision: o purge exclui os detalhes expirados e o resumo que fica sem detalhes, sem marcar nem arquivar (opção a). Affects AC-1, AC-6, AC-7, AC-9, AC-16, AC-17, BR-3, BR-6, NFR-1, UC-1. [DEC-0194]
- [x] **Q-2** Decision: o prazo de expiração e as frequências de confirmação e de mensagem vão de 1 a 99; acima de 99 vale o padrão, como em valor inválido (opção a). Affects AC-12, BR-4, BR-9, BR-10. [DEC-0195]
- [x] **Q-3** Decision: um resumo sem nenhum detalhe quando o purge chega a ele é excluído, sem registrar aviso (opção a). Affects AC-9, BR-6, UC-1. [DEC-0198]
- [x] **Q-4** Decision: a falha na gravação dos totais ajustados de um resumo é tratada como uma falha de exclusão: erro, desfazer o trabalho não confirmado e código de retorno 16. Affects AC-18, BR-8, UC-1. [DEC-0196]
- [x] **Q-5** Decision: a mensagem de acompanhamento a cada PCHKPDISFREQ confirmações é sempre registrada, sem indicador de depuração. Affects AC-22, BR-10, NFR-5. [DEC-0199]
- [x] **Q-6** Decision: o purge não tem o indicador de depuração (PDEBUGFLAG) nem mensagens de depuração; fica fora do escopo. Affects Out of scope. [DEC-0193]
- [x] **Q-7** Decision: o identificador de checkpoint "RMAD" com contador de 4 dígitos não é mantido; fica fora do escopo. Affects BR-9, Out of scope. [DEC-0197]
