# Spec: Parâmetros de execução do purge de autorizações, com o indicador de depuração

- **Feature:** 015-parametros-de-execucao-do-purge-de-autorizacoes
- **Source:** `specs/015-parametros-de-execucao-do-purge-de-autorizacoes/request.md` (pedido de negócio), a spec aprovada e entregue `specs/011-purge-de-autorizacoes-expiradas/spec.md` e as regras do legado Card Authorization (IMS/DB2/MQ) em `context.md` (proposta P-022 da capacidade CAP-002)
- **Date:** 2026-12-15
- **Format:** spec-3

## Problem
No legado, o purge CBPAUP0C recebe a cada execução quatro parâmetros de entrada: o prazo de expiração em dias, a frequência de checkpoint, a frequência de exibição de checkpoint e um indicador de depuração [CLM-0284, CLM-0576]. A funcionalidade 011 já entregou o purge com os três primeiros: o prazo de expiração (1 a 99 dias, padrão 5), a frequência de confirmação (padrão 5 resumos) e a frequência da mensagem de acompanhamento (padrão 10 confirmações) (BR-4, BR-9 e BR-10 da 011). O indicador de depuração ficou fora do escopo da 011 (decisão DEC-0193 daquela funcionalidade, porque o pedido dela não o pedia). Este pedido completa os parâmetros de execução: com ele, a operação pode ligar, numa execução, o log de depuração que acompanha passo a passo as leituras e as exclusões do purge, para investigar uma execução, sem mudar o que o purge exclui, ajusta e confirma [CLM-0264, CLM-0279, CLM-0294].

## Users and goals
- **Operação de autorizações** (a área que mantém o processamento de autorizações de cartão e dispara as execuções em lote, como na 011): quer informar numa execução do purge os quatro parâmetros de entrada e, quando precisa investigar, ligar o log de depuração só naquela execução, sem que isso mude o resultado da execução. [CLM-0260, CLM-0284]

Nesta spec os valores monetários dos exemplos estão no formato brasileiro (150,00 = cento e cinquenta) e os dados são fictícios. Salvo menção em contrário, os exemplos usam os mesmos dados da 011:
- a data corrente 2026-03-20;
- a "conta-base", ID da conta 12345678901, cujo Resumo de autorizações pendentes tem contagem de aprovadas 2, valor aprovado 250,00, contagem de recusadas 1 e valor recusado 80,00, e três detalhes:
  - "aprovada-antiga": data da autorização 2026-03-10, código de resposta 00, valor da transação 150,00, valor aprovado 150,00;
  - "aprovada-recente": data da autorização 2026-03-18, código de resposta 00, valor da transação 100,00, valor aprovado 100,00;
  - "recusada-antiga": data da autorização 2026-03-12, código de resposta 05, valor da transação 80,00, valor aprovado 0,00.

Os parâmetros são escritos entre aspas, como chegam na execução; "não informado" quer dizer que o parâmetro não foi passado.

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como operação de autorizações, quero informar em cada execução do purge um indicador que habilita o log de depuração, para acompanhar cada leitura e cada exclusão quando preciso investigar uma execução, sem mudar o resultado dela. [CLM-0264, CLM-0279, CLM-0294, CLM-0576]
- **US-2** Como operação de autorizações, quero informar numa mesma execução do purge os quatro parâmetros de entrada (o prazo de expiração em dias, com 2 dígitos, a frequência de confirmação, a frequência da mensagem de acompanhamento e o indicador de depuração), cada um valendo por si, para que a execução leia os mesmos parâmetros que o legado recebia. [CLM-0284, CLM-0576, CLM-0623]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado a conta-base e o indicador de depuração informado como "Y", quando o purge é executado, então é emitida uma mensagem de depuração de exclusão de detalhe com o ID da conta 12345678901 antes da exclusão de "aprovada-antiga" e outra antes da exclusão de "recusada-antiga", nenhuma mensagem de depuração de exclusão de resumo é emitida, e os detalhes e o resumo da conta-base ficam como na AC-1 e na AC-6 da 011. [CLM-0279, CLM-0294, CLM-0333]
- **AC-2** (US-1) Dado a conta-base como único resumo e o indicador de depuração "Y", quando o purge é executado, então são emitidas exatamente 2 mensagens de depuração de leitura de resumo (antes da leitura do resumo da conta-base e antes da leitura que encontra o fim dos resumos) e exatamente 4 de leitura de detalhe (antes da leitura de cada um dos três detalhes e antes da leitura que encontra o fim dos detalhes da conta-base), cada uma antes da leitura a que se refere e trazendo só a etapa (leitura de resumo ou leitura de detalhe), sem o ID da conta nem outro dado. [CLM-0279, DEC-0222]
- **AC-3** (US-1) Dado só o resumo da conta 10987654321 com contagem de aprovadas 1, valor aprovado 60,00, contagem de recusadas 1 e valor recusado 40,00, e dois detalhes expirados, um aprovado de 2026-03-01 e um recusado de 2026-03-02 (a AC-7 da 011), e o indicador "Y", quando o purge é executado, então são emitidas duas mensagens de depuração de exclusão de detalhe e, depois delas, uma de exclusão de resumo, as três com o ID da conta 10987654321, e os dois detalhes e o resumo são excluídos. [CLM-0279, CLM-0333, CLM-0337]
- **AC-4** (US-1) Dado a conta-base, quando o purge é executado com o indicador de depuração não informado, em branco, "N", "y", "S" ou "YES", então nenhuma mensagem de depuração é emitida, nenhum erro nem aviso é registrado por causa do indicador, e o resultado é o da AC-1 e da AC-6 da 011. [CLM-0264, CLM-0315, CLM-0626]
- **AC-5** (US-1) Dado a frequência de confirmação "1", a frequência da mensagem de acompanhamento "2" e cinco resumos, cada um com um detalhe expirado, quando o purge é executado uma vez com o indicador "Y" e, sobre os mesmos dados de partida, uma vez com o indicador "N", então as duas execuções terminam com código de retorno 0, deixam os mesmos detalhes e resumos, e registram as mesmas duas mensagens de acompanhamento da AC-22 da 011 (totais de resumos lidos 2 e 4); só a execução com "Y" emite mensagens de depuração. [CLM-0293, CLM-0343]
- **AC-6** (US-1) Dado a conta-base, o indicador "Y" e uma falha técnica na exclusão do detalhe "recusada-antiga" (a AC-16 da 011), quando o purge é executado, então a mensagem de depuração de exclusão de detalhe com o ID da conta 12345678901 é emitida antes da tentativa de exclusão e continua emitida depois da falha; o purge registra o erro e a mensagem de término anormal como na AC-16 da 011, desfaz o trabalho não confirmado (os detalhes e os totais do resumo da conta-base ficam como antes da execução), não emite mais nenhuma mensagem de depuração e termina com código de retorno 16. [CLM-0272, CLM-0278, CLM-0279, CLM-0333]
- **AC-7** (US-2) Dado a conta-base como único resumo, quando o purge é executado com o prazo de expiração "09", a frequência de confirmação "00001", a frequência da mensagem de acompanhamento "00001" e o indicador "Y", então só "aprovada-antiga" (10 dias) é excluída, o resumo da conta-base fica com contagem de aprovadas 1, valor aprovado 100,00, contagem de recusadas 1 e valor recusado 80,00, é registrada exatamente uma mensagem de acompanhamento, com o total de 1 resumo lido e o ID da conta 12345678901, e é emitida a mensagem de depuração de exclusão de detalhe com o ID da conta 12345678901. [CLM-0284, CLM-0576, CLM-0610, CLM-0623]
- **AC-8** (US-2) Dado a conta-base, quando o purge é executado com o prazo de expiração "AB", as duas frequências em branco e o indicador "Y", então o prazo usado é 5 dias, o resultado é o da AC-1 da 011 e as mensagens de depuração são emitidas; e, quando é executado com o prazo "9" e o indicador "X", então só "aprovada-antiga" é excluída e nenhuma mensagem de depuração é emitida: um parâmetro inválido não muda o valor dos outros. [CLM-0300, CLM-0315]
- **AC-9** (US-2) Dado a frequência de confirmação "00002", a frequência da mensagem de acompanhamento "00001" e cinco resumos com detalhes expirados, quando o purge processa os quatro primeiros e a exclusão de um detalhe do quinto falha, então o trabalho dos quatro primeiros resumos continua feito (confirmado depois do segundo e do quarto), só o do quinto é desfeito, e foram registradas duas mensagens de acompanhamento, com os totais de 2 e de 4 resumos lidos: os valores de 5 posições com zeros à esquerda valem pelo número que representam. [CLM-0288, CLM-0342, CLM-0343, CLM-0576]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** Cada execução do purge recebe até quatro parâmetros de entrada, só os do purge e nenhum de outro programa: o prazo de expiração em dias (2 dígitos), a frequência de confirmação e a frequência da mensagem de acompanhamento (até 5 posições cada) e o indicador de depuração (1 posição). Qualquer um pode não ser informado. Cada parâmetro é avaliado por si: um valor ausente ou inválido num deles leva só esse parâmetro ao seu padrão e não muda os outros. (AC-7, AC-8, AC-9) [CLM-0284, CLM-0576, CLM-0623, DEC-0223]
- **BR-2** O prazo de expiração, a frequência de confirmação e a frequência da mensagem de acompanhamento seguem, sem mudança, as regras BR-4, BR-9 e BR-10 da 011: números inteiros de 1 a 99, com os padrões de 5 dias, 5 resumos e 10 confirmações quando o valor não é informado, está em branco, é zero, não é numérico ou passa de 99. Zeros à esquerda não mudam o valor ("09" vale 9 dias; "00002" vale 2 resumos). Nas duas frequências, um valor de 5 posições vale pelo número que representa, e um valor acima de 99, como "00150", usa o padrão. (AC-7, AC-8, AC-9) [CLM-0261, CLM-0262, CLM-0263, CLM-0576, DEC-0014, DEC-0031, DEC-0224]
- **BR-3** O indicador de depuração está ligado só quando é informado como "Y". Não informado, em branco ou com qualquer outro valor (inclusive "N", "y" minúsculo, "S" ou um texto de mais de uma posição, como "YES"), ele está desligado, sem erro e sem aviso, como os outros parâmetros inválidos da 011. (AC-4, AC-8) [CLM-0264, CLM-0294, CLM-0315, CLM-0576, CLM-0626]
- **BR-4** Com o indicador ligado, o purge emite uma mensagem de depuração antes de cada leitura de resumo, antes de cada leitura de detalhe (inclusive a leitura que encontra o fim dos resumos ou o fim dos detalhes de um resumo), antes de cada exclusão de detalhe e antes de cada exclusão de resumo. Cada mensagem diz a etapa a que se refere (leitura de resumo, leitura de detalhe, exclusão de detalhe ou exclusão de resumo); as de leitura de resumo e de leitura de detalhe trazem só a etapa, sem o ID da conta nem outro dado; as de exclusão trazem a etapa e o ID da conta do resumo em processamento. As mensagens de depuração vão só para a saída da execução (o log da execução) e nunca são gravadas no Registro de erro. (AC-1, AC-2, AC-3, AC-6, AC-7) [CLM-0279, CLM-0333, CLM-0337, DEC-0221, DEC-0222]
- **BR-5** As mensagens de depuração servem só para acompanhamento: não mudam o que o purge lê, exclui, ajusta ou confirma, nem as mensagens de acompanhamento da BR-10 da 011, que continuam registradas sempre, com o indicador ligado ou desligado, nem os erros, a mensagem de término anormal e o código de retorno. Uma mensagem de depuração já emitida não é desfeita quando o trabalho não confirmado é desfeito numa falha; depois da falha, nenhuma outra é emitida. (AC-5, AC-6) [CLM-0293]
- **BR-6** Com o indicador desligado, o purge não emite nenhuma mensagem de depuração e se comporta exatamente como na 011. (AC-4, AC-5, AC-8) [CLM-0264, CLM-0315]

## Non-functional requirements
- **NFR-1** [data] A funcionalidade não cria nem altera armazenamento: os parâmetros de entrada não são guardados, e as mensagens de depuração vão só para a saída da execução, sem gravação no Registro de erro. Os detalhes, os resumos e o Registro de erro mudam só como na 011. (AC-1, AC-5) [DEC-0221]
- **NFR-2** [integration] Not applicable: o purge não troca dados com outro sistema; os parâmetros chegam com o disparo da execução, como na 011 [CLM-0290].
- **NFR-3** [security] Os quatro parâmetros são entradas externas validadas e limitados ao tamanho de BR-1 a BR-3; fora do permitido, vale o padrão (BR-2, BR-3). As mensagens de depuração de leitura trazem só a etapa, e as de exclusão só a etapa e o ID da conta, como os erros e as mensagens de acompanhamento da 011 (NFR-3 da 011): nunca o número do cartão, valores, o ID do cliente ou outro dado pessoal. Testes e especificações usam só dados fictícios. (AC-1, AC-2, AC-3, AC-4, AC-8) [DEC-0222]
- **NFR-4** [performance] Not applicable: o pedido e as fontes não definem meta de tempo nem de volume para o purge; com o indicador desligado, a execução não emite mensagem de depuração.
- **NFR-5** [compatibility] Uma execução com o indicador de depuração não informado tem o mesmo resultado, as mesmas mensagens e o mesmo código de retorno de uma execução da 011 com os mesmos três outros parâmetros. (AC-4, AC-5)

## Use cases
- **UC-1** Executar o purge com os quatro parâmetros de entrada e, se pedido, com o log de depuração (US-1, US-2) [CLM-0284, CLM-0576, DEC-0223]
  - Actors: operação de autorizações, que dispara a execução em lote; o sistema de autorização.
  - Preconditions: o purge da 011 está disponível; existem, ou não, Resumos de autorizações pendentes (ENT-2) com os seus Detalhes de autorização pendente (ENT-3).
  - Main flow:
    1. A operação de autorizações dispara a execução do purge, informando, se quiser, os parâmetros do purge, e só eles: o prazo de expiração, a frequência de confirmação, a frequência da mensagem de acompanhamento e o indicador de depuração (ENT-1). [CLM-0284, CLM-0576, DEC-0223]
    2. O sistema avalia cada parâmetro por si, aplica os padrões da 011 aos três primeiros quando ausentes ou inválidos e liga o log de depuração só se o indicador é "Y". [CLM-0261, CLM-0262, CLM-0263, CLM-0315]
    3. O sistema emite a mensagem de depuração de leitura de resumo, só com a etapa, e lê o próximo Resumo de autorizações pendentes (ENT-2). [CLM-0279, DEC-0222]
    4. O sistema emite a mensagem de depuração de leitura de detalhe, só com a etapa, e lê o próximo Detalhe de autorização pendente (ENT-3) desse resumo. [CLM-0279, DEC-0222]
    5. Se o detalhe está expirado, o sistema emite a mensagem de depuração de exclusão de detalhe, com o ID da conta, exclui o detalhe e ajusta os totais do resumo como na 011; volta ao passo 4. [CLM-0333]
    6. Quando o resumo não tem mais detalhes e não lhe resta nenhum, o sistema emite a mensagem de depuração de exclusão de resumo, com o ID da conta, e exclui o resumo; senão, grava os totais ajustados, como na 011. [CLM-0337]
    7. O sistema confirma o trabalho e registra as mensagens de acompanhamento nas frequências informadas, como na 011; volta ao passo 3. [CLM-0342, CLM-0343]
  - Alternative, from step 2: o indicador não é "Y"; o sistema faz os passos 3 a 7 sem emitir nenhuma mensagem de depuração, exatamente como na 011.
  - Alternative, from step 3: não há mais resumos; o sistema confirma o trabalho ainda não confirmado e termina normalmente, com código de retorno 0, como na 011. [CLM-0265]
  - Alternative, from step 5: o detalhe não está expirado; ele é mantido, nenhuma mensagem de exclusão é emitida e o sistema volta ao passo 4.
  - Exception, from step 5: a exclusão do detalhe falha depois da mensagem de depuração; a mensagem continua emitida, o sistema registra o erro e a mensagem de término anormal, desfaz o trabalho não confirmado, não emite mais nenhuma mensagem de depuração e termina com código de retorno 16, como na 011. [CLM-0272, CLM-0278]
  - Exception, from step 3: a leitura do resumo falha depois da mensagem de depuração; o sistema termina como na 011, com código de retorno 16, e a mensagem já emitida continua emitida. [CLM-0266, CLM-0278]
  - Exception, from step 4: a leitura do detalhe falha depois da mensagem de depuração; o sistema age como na exceção anterior. [CLM-0278]
  - Exception, from step 6: a exclusão do resumo ou a gravação dos totais ajustados falha; o sistema termina como na 011, com código de retorno 16, e as mensagens de depuração já emitidas continuam emitidas. [CLM-0278]
  - Exception, from step 7: a confirmação falha; o sistema termina como na 011, com código de retorno 16, e as mensagens de depuração já emitidas continuam emitidas. [CLM-0276, CLM-0289]
  - Postconditions: os detalhes e os resumos ficam como numa execução da 011 com os mesmos três primeiros parâmetros; com o indicador ligado, a saída da execução tem as mensagens de depuração de cada leitura e de cada exclusão feitas, e o Registro de erro não tem nenhuma delas. [DEC-0221]

## Data
- **ENT-1** Parâmetros da execução do purge (novo no modelo de domínio; lidos a cada execução, não guardados)
  - Identity: none (valem só para a execução que os recebe)
  - prazo de expiração em dias: text, optional (2 dígitos; vale de 1 a 99, padrão 5) [CLM-0261, CLM-0576]
  - frequência de confirmação: text, optional (até 5 posições, valendo pelo número que representam; vale de 1 a 99 resumos, padrão 5, que vale também acima de 99, como "00150") [CLM-0262, CLM-0576, DEC-0224]
  - frequência da mensagem de acompanhamento: text, optional (até 5 posições, valendo pelo número que representam; vale de 1 a 99 confirmações, padrão 10, que vale também acima de 99, como "00150") [CLM-0263, CLM-0576, DEC-0224]
  - indicador de depuração: text, optional (1 posição; ligado só com "Y", desligado com qualquer outro valor ou ausente) [CLM-0315, CLM-0576, CLM-0626]
- **ENT-2** Resumo de autorizações pendentes (o mesmo da 011; lido e excluído como lá, sem mudança)
  - Identity: um resumo por conta, identificado pelo ID da conta
  - ID da conta: number, required (o único dado do resumo que vai nas mensagens de depuração, e só nas de exclusão) [DEC-0222]
- **ENT-3** Detalhe de autorização pendente (o mesmo da 011; lido e excluído como lá, sem mudança)
  - Identity: a conta mais a data e a hora da autorização
  - conta: reference ENT-2, required

## Out of scope
- Mudar o prazo de expiração, a frequência de confirmação ou a frequência da mensagem de acompanhamento da 011: limites, padrões e efeito continuam os de BR-4, BR-9 e BR-10 da 011, e as frequências continuam limitadas de 1 a 99, sem aceitar até 99999. [DEC-0224]
- Ler os parâmetros como um registro único de posições fixas (PRMINFO) do SYSIN ou de um JCL: a leitura do SYSIN ficou fora na 011, porque o IMS é removido. [CLM-0601, CLM-0624]
- Os parâmetros de outro programa em lote, como o descarregamento DBUNLDGS, e o log de depuração da totalização de pagamentos (012), da autorização em tempo real ou de qualquer outro processo: "os parâmetros de 010" do pedido são só os quatro parâmetros de entrada do purge. [CLM-0592, DEC-0223]
- Gravar as mensagens de depuração no Registro de erro, com um nível próprio de depuração ou de outra forma. [DEC-0221]
- Conteúdo além da etapa nas mensagens de depuração de leitura de resumo e de leitura de detalhe, como o ID da conta ou os totais de resumos e de detalhes lidos. [DEC-0222]
- Mensagens de depuração além das de leitura e de exclusão: no ajuste dos totais, na confirmação, no início da execução com os valores dos parâmetros usados, ou um resumo final.
- Mudar o nível de log geral da aplicação, ou condicionar ao indicador as mensagens de acompanhamento e os erros da 011.
- Ligar ou desligar a depuração durante uma execução; uma tela ou operação para informar os parâmetros, disparar ou acompanhar o purge; agendamento das execuções.
- Guardar os parâmetros usados ou um histórico das execuções, trilha de auditoria das mensagens de depuração, exportação, relatório ou notificações.
- O identificador de checkpoint "RMAD" com contador de 4 dígitos, que continua fora como na 011. [CLM-0275, CLM-0295]
- Várias execuções do purge ao mesmo tempo, ou várias instâncias repartindo os resumos.

## Open questions
- [x] **Q-1** Decision: "os parâmetros de 010" são só os quatro parâmetros de entrada do purge (CLM-0576); nem o DBUNLDGS nem outro programa entram. [DEC-0223]
- [x] **Q-2** Decision: as mensagens de depuração vão só para a saída da execução (o log da execução), sem gravação no Registro de erro. [DEC-0221]
- [x] **Q-3** Decision: as mensagens de depuração de leitura de resumo e de leitura de detalhe trazem só a etapa, sem o ID da conta e sem contadores; as de exclusão continuam com o ID da conta. [DEC-0222]
- [x] **Q-4** Decision: as frequências continuam de 1 a 99, como na 011; um valor de 5 posições vale pelo número que representa ("00002" vale 2) e um valor acima de 99 ("00150") usa o padrão. [DEC-0224]
