# Spec: Decisão de autorização por ordem de prioridade dos motivos e registro do resultado

- **Feature:** 003-decisao-de-autorizacao-e-registro-do-resultado
- **Source:** `specs/003-decisao-de-autorizacao-e-registro-do-resultado/request.md` (pedido de negócio, que completa a funcionalidade entregue `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/spec.md`, recebida no ciclo de `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/spec.md`) e regras do legado Card Authorization (IMS/DB2/MQ) em `context.md`
- **Date:** 2026-12-03
- **Format:** spec-3

## Problem
A funcionalidade 001 já consulta o cartão na referência cruzada, a conta, o cliente e o resumo de autorizações pendentes, calcula o crédito disponível (limite menos saldo), aprova ou recusa, atualiza ou cria o resumo e grava o detalhe da autorização sob a conta [CLM-0348, CLM-0349]. O que o pedido acrescenta é a regra de escolha do motivo da recusa: no legado, uma recusa informa um único motivo, escolhido por uma ordem de prioridade (fundos insuficientes, cartão inativo, conta fechada, fraude de cartão, fraude de comerciante e, nos demais casos, 9000) [CLM-0467]. Hoje o sistema novo só emite 3100 e 4100 na decisão e não tem essa ordem escrita como regra, porque a DEC-0003 deixou 4200, 4300, 5100 e 5200 fora do escopo. Esta funcionalidade formaliza a ordem de prioridade, garante que a resposta e o registro (resumo e detalhe) tragam o motivo escolhido por ela e confirma que as consultas, o cálculo e o registro entregues na 001 seguem as regras do legado que a proposta desta funcionalidade precisa cobrir. Passar a avaliar cartão inativo, conta encerrada e fraude contraria a DEC-0003 e é uma decisão aberta (Q-1).

## Users and goals
- **Processadores de pagamento, adquirentes e bandeiras** (sistemas solicitantes): querem que toda recusa traga um único motivo, sempre o de maior prioridade entre os que se aplicam, para saber a causa principal da recusa.
- **Emissor do cartão (área de negócio)**: quer que o resultado de cada decisão, com o motivo escolhido, fique registrado no resumo (atualizado ou criado) e no detalhe sob a conta, para manter o crédito disponível e a trilha de auditoria [CLM-0349].

As regras de validação, de formato da resposta, do Registro de erro e de confirmação da unidade da 001, e o ciclo da 002, valem sem mudança; esta spec as referencia, não as repete. Nesta spec os valores monetários dos exemplos estão no formato brasileiro (1.500,00 = mil e quinhentos).

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como sistema solicitante, quero que a recusa de uma solicitação traga um único motivo, escolhido pela ordem de prioridade dos motivos depois da consulta do cartão, da conta, do cliente e do resumo e do cálculo do crédito disponível, para saber a causa principal da recusa. [CLM-0466, CLM-0467]
- **US-2** Como emissor do cartão, quero que o resultado de cada decisão, com o motivo escolhido, seja registrado no resumo de autorizações pendentes da conta (atualizado se existe, criado se não existe) e em um detalhe sob a mesma conta, para manter o crédito disponível atualizado e a trilha de auditoria. [CLM-0349, CLM-0375]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado um cartão de 16 dígitos presente na referência cruzada, ligado a uma conta encontrada cujo status não é ativo e a um cliente encontrado, e um resumo de autorizações pendentes da conta encontrado com limite de crédito 5.000,00 e saldo de crédito 4.900,00 (crédito disponível 100,00), quando chega uma solicitação de 500,00 para esse cartão, então a resposta traz código de resposta 05, motivo 4100 e valor aprovado 0, porque fundos insuficientes vem antes de conta encerrada na ordem de prioridade, e nenhum registro de erro é gravado pelas consultas do cartão, da conta, do cliente e do resumo. [CLM-0443, CLM-0444, CLM-0448, CLM-0452, CLM-0456, CLM-0459, CLM-0460, CLM-0467]
- **AC-2** (US-1) Dado um cartão presente na referência cruzada, ligado a uma conta encontrada cujo status não é ativo, com limite de crédito 2.000,00 e saldo atual 1.900,00 (crédito disponível 100,00), e sem resumo de autorizações pendentes para a conta, quando chega uma solicitação de 150,00, então o crédito disponível é calculado pela conta e a resposta traz código 05, motivo 4100 e valor aprovado 0. [CLM-0456, CLM-0461, CLM-0467]
- **AC-3** (US-1) Dado um número de cartão que não existe na referência cruzada, quando chega uma solicitação de 9.999.999.999,99, então a resposta traz código 05, motivo 3100 e valor aprovado 0, e nunca 4100 nem outro motivo da ordem de prioridade: o crédito disponível não é avaliado, e nenhum resumo é criado ou alterado e nenhum detalhe é registrado. [CLM-0444, CLM-0466, DEC-0019]
- **AC-4** (US-1) Dado um cartão presente na referência cruzada cuja conta não é encontrada, e um resumo existente para essa conta com limite de crédito 1.000,00 e saldo de crédito 1.000,00 (crédito disponível 0,00), quando chega uma solicitação de 500,00, então a resposta traz código 05, motivo 3100 e valor aprovado 0, e não 4100, e o resumo existente permanece como estava, sem detalhe novo. [CLM-0448, CLM-0466, DEC-0087]
- **AC-5** (US-1) Dado um cartão presente na referência cruzada, com conta encontrada e cliente não encontrado, e um resumo com crédito disponível 100,00, quando chega uma solicitação de 500,00, então a resposta traz código 05 e motivo 4100, e não 3100: o cliente não encontrado gera só o aviso A003 e não entra na escolha do motivo. [DEC-0085, CLM-0467]
- **AC-6** (US-1) Dado um cartão presente na referência cruzada, ligado a uma conta encontrada cujo status não é ativo, e um resumo com limite de crédito 5.000,00 e saldo de crédito 1.200,00 (crédito disponível 3.800,00), quando chega uma solicitação de 1.000,00, então a resposta traz código 00, motivo 0000 e valor aprovado 1.000,00: o status da conta é lido mas não é avaliado, e nenhuma resposta desta funcionalidade traz os motivos 4200, 4300, 5100 ou 5200. [DEC-0003, CLM-0416]
- **AC-7** (US-1) Dado um cartão presente na referência cruzada, com conta encontrada cujo crédito disponível seria 100,00, quando chega uma solicitação de 500,00 e a consulta do resumo da conta falha por motivo técnico, então a resposta traz código 05, motivo 9000 e valor aprovado 0, e não 4100, é gravado o erro crítico I002 "IMS GET SUMMARY FAILED" e nenhum resumo ou detalhe é criado ou alterado. [CLM-0457, CLM-0467, DEC-0096]
- **AC-8** (US-2) Dado o cenário de AC-1, em que o resumo existente tem contagem de aprovadas 2, valor aprovado 800,00, contagem de recusadas 1, valor recusado 200,00 e saldo de crédito 4.900,00, quando a solicitação de 500,00 é recusada com motivo 4100, então esse mesmo resumo é atualizado e nenhum outro resumo é criado para a conta: contagem de recusadas 2 e valor recusado 700,00, com contagem de aprovadas, valor aprovado e saldo de crédito sem mudança; e é registrado um detalhe sob o resumo da conta, com o ID da conta da referência cruzada, código de resposta 05, motivo 4100, valor aprovado 0, status de correspondência D, limite de crédito 5.000,00 e saldo de crédito 4.900,00, os usados na decisão. [CLM-0375, CLM-0479, CLM-0480, CLM-0486, CLM-0487, CLM-0488, DEC-0089]
- **AC-9** (US-2) Dado o cenário de AC-2, com a conta tendo limite de crédito de saque 400,00 e sem resumo, quando a solicitação de 150,00 é recusada com motivo 4100, então é criado o resumo da conta, com o ID da conta e o ID do cliente da referência cruzada, limite de crédito 2.000,00, limite de saque 400,00, contagem de recusadas 1, valor recusado 150,00, contagem de aprovadas 0, valor aprovado 0, saldo de crédito 0 e saldo de saque 0; e é registrado um detalhe sob esse resumo, com código 05, motivo 4100, valor aprovado 0, status de correspondência D, limite de crédito 2.000,00 e saldo de crédito 1.900,00, os da conta usados na decisão. [CLM-0375, CLM-0475, CLM-0476, CLM-0477, CLM-0479, CLM-0481, CLM-0486, CLM-0487, CLM-0488]
- **AC-10** (US-2) Dado o cenário de AC-6, em que o resumo existente tem contagem de aprovadas 2, valor aprovado 800,00, saldo de crédito 1.200,00 e saldo de saque 50,00, quando a solicitação de 1.000,00 é aprovada, então o resumo passa a ter contagem de aprovadas 3, valor aprovado 1.800,00, saldo de crédito 2.200,00 e saldo de saque 0, com contagem e valor de recusadas sem mudança, e é registrado um detalhe sob o resumo da conta, com código 00, motivo 0000, valor aprovado 1.000,00 e status de correspondência P. [CLM-0375, CLM-0478, CLM-0480, CLM-0486, CLM-0487, CLM-0488]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** As consultas seguem a 001 sem mudança: o cartão é procurado na referência cruzada pelo número do cartão de 16 dígitos e, quando encontrado, é reconhecido e fornece o ID da conta e o ID do cliente; a conta é obtida pelo ID da conta e o cliente pelo ID do cliente, ambos na aplicação Account & Card Master Data, que é dona desses dados; o resumo é procurado pelo ID da conta e fica encontrado ou não encontrado, e qualquer outra resposta da consulta é falha técnica. Encontrar o cartão, a conta, o cliente ou o resumo não gera registro de erro. (AC-1, AC-2, AC-3, AC-4, AC-7) [CLM-0443, CLM-0444, CLM-0448, CLM-0452, CLM-0456, CLM-0457, CLM-1593, CLM-1594]
- **BR-2** O crédito disponível é calculado como na 001: com resumo, limite de crédito do resumo menos saldo de crédito do resumo; sem resumo e com a conta encontrada, limite de crédito da conta menos saldo atual da conta. Há fundos insuficientes quando o valor da transação é maior que o crédito disponível. (AC-1, AC-2, AC-6) [CLM-0459, CLM-0460, CLM-0461, DEC-0018]
- **BR-3** Uma recusa informa um único motivo, o primeiro que se aplica nesta ordem: 3100, quando o cartão não está na referência cruzada ou a conta não é encontrada, caso em que a decisão para antes da avaliação do crédito; 4100, fundos insuficientes; 4200, cartão inativo; 4300, conta encerrada; 5100, fraude de cartão; 5200, fraude de comerciante; 9000, nos demais casos. O mesmo motivo vai na resposta e no detalhe. (AC-1, AC-2, AC-3, AC-4, AC-5, AC-7, AC-8, AC-9) [CLM-0466, CLM-0467]
- **BR-4** Nesta funcionalidade só têm condição definida os motivos 3100 e 4100 da decisão. Os motivos 4200, 4300, 5100 e 5200 mantêm o seu lugar na ordem de BR-3, mas não são avaliados nem emitidos, e o status da conta é lido mas não entra na decisão (ver Q-1). (AC-1, AC-2, AC-6, AC-10) [DEC-0003, CLM-0416]
- **BR-5** Os "demais casos" de motivo 9000 são, nesta funcionalidade, a solicitação inválida e a falha técnica, definidas na 001. A falha técnica numa consulta ou gravação prevalece sobre o resultado que a avaliação do crédito daria, e nada é gravado no resumo nem no detalhe. (AC-7) [CLM-0467, DEC-0094, DEC-0096]
- **BR-6** O cliente não encontrado gera só o aviso A003 e não muda a decisão nem o motivo. (AC-5) [DEC-0085]
- **BR-7** Quando o cartão e a conta são reconhecidos e não há falha técnica, o resultado é registrado: se o resumo da conta existe, ele é atualizado; se não existe, é criado zerado, com o ID da conta e o ID do cliente da referência cruzada. Em ambos os casos o limite de crédito do resumo recebe o limite de crédito da conta, o limite de saque recebe o limite de crédito de saque da conta e o saldo de saque fica zero. Com motivo 3100 ou 9000, nada é gravado no resumo nem no detalhe. (AC-3, AC-4, AC-7, AC-8, AC-9, AC-10) [CLM-0375, CLM-0475, CLM-0476, CLM-0477, CLM-0480, CLM-0481, DEC-0019, DEC-0087]
- **BR-8** Na aprovação, o resumo soma 1 à contagem de aprovadas e o valor aprovado ao valor aprovado total e ao saldo de crédito. Na recusa, soma 1 à contagem de recusadas e o valor da transação ao valor recusado total, sem mudar o saldo de crédito. (AC-8, AC-9, AC-10) [CLM-0478, CLM-0479]
- **BR-9** Cada resultado registrado gera um detalhe com o ID da conta da referência cruzada, sob o resumo cujo ID da conta é o mesmo, com o código de resposta, o motivo escolhido por BR-3, o valor aprovado, o status de correspondência P (aprovada) ou D (recusada) e o limite e o saldo de crédito usados na decisão, antes da atualização do resumo. Os demais dados do detalhe seguem a 001 (critério 17 da spec da 001). (AC-8, AC-9, AC-10) [CLM-0486, CLM-0487, CLM-0488, DEC-0089]

## Non-functional requirements
- **NFR-1** [data] Esta funcionalidade não cria dados novos. Ela grava o mesmo resumo e o mesmo detalhe da 001, com valores monetários em decimal exato com duas casas e arredondamento só na gravação [DEC-0048], e campos com tipos nativos [DEC-0016]. O motivo do detalhe e da resposta é sempre um dos códigos de 4 dígitos do legado [DEC-0017]. A representação da data e da hora da autorização do detalhe depende de Q-5. (AC-8, AC-9, AC-10)
- **NFR-2** [integration] A referência cruzada, a conta e o cliente são só consultados na aplicação Account & Card Master Data, que é dona desses dados, nunca mantidos aqui [CLM-1593, CLM-1594]. O contrato da resposta (campos, ordem, códigos de resposta 00 e 05 e lista de motivos) não muda [CLM-0391, DEC-0017]. A resposta segue para a Fila MQ de resposta de autorização como na 001. (AC-1, AC-2, AC-3, AC-6)
- **NFR-3** [security] O número do cartão nas consultas, no detalhe, na resposta e na chave do evento do Registro de erro é protegido por criptografia em repouso e em trânsito [DEC-0051]. O acesso às operações segue o provedor de identidade corporativo [DEC-0080]. Testes e especificações não usam números de cartão reais, e as entradas são validadas como na 001. (AC-1, AC-3, AC-8)
- **NFR-4** [performance] A escolha do motivo não acrescenta nenhuma consulta às da 001. O nível de serviço da 001 continua valendo: 95% das solicitações respondidas em até 1 minuto [DEC-0104, DEC-0105]. A espera por um resumo bloqueado continua limitada a 10 segundos [DEC-0078]. (AC-1, AC-7)
- **NFR-5** [audit] O detalhe guarda o motivo escolhido pela ordem de prioridade, para que a trilha de auditoria mostre a causa principal de cada recusa registrada [CLM-0349]. Avisos e erros críticos seguem o Registro de erro da 001. (AC-5, AC-7, AC-8, AC-9)
- **NFR-6** [compatibility] A ordem de prioridade dos motivos é a do legado [CLM-0467], e os códigos de resposta e de motivo são os do legado [DEC-0017]. (AC-1, AC-2, AC-3)

## Use cases
- **UC-1** Decidir uma solicitação válida, escolher o motivo pela ordem de prioridade e registrar o resultado (US-1, US-2) [CLM-0348, CLM-0349]
  - Actors: Processadores de pagamento, adquirentes e bandeiras, como solicitantes, por meio da Fila MQ de requisição de autorização (EXT-1); o sistema de autorização; Account & Card Master Data (EXT-3).
  - Preconditions: a Solicitação de autorização (ENT-1) foi recebida num ciclo, como na 002, e passou na validação da 001.
  - Main flow:
    1. O sistema procura o número do cartão na Referência cruzada (ENT-6) em EXT-3, encontra o cartão e obtém o ID da conta e o ID do cliente. [CLM-0443, CLM-0444]
    2. O sistema obtém a Conta (ENT-5) e o Cliente (ENT-7) em EXT-3, e os dois são encontrados. [CLM-0448, CLM-0452]
    3. O sistema procura o Resumo de autorizações pendentes (ENT-3) da conta e o encontra. [CLM-0455, CLM-0456]
    4. O sistema calcula o crédito disponível pelo resumo e o compara com o valor da transação. [CLM-0459]
    5. O valor não excede o crédito disponível; o sistema aprova com código 00, motivo 0000 e valor aprovado igual ao valor da transação. [CLM-0464, CLM-0465]
    6. O sistema atualiza o resumo e registra o Detalhe de autorização pendente (ENT-4) sob o resumo da conta, com status de correspondência P. [CLM-0375, CLM-0480, CLM-0486, CLM-0488]
    7. O sistema envia a Resposta de autorização (ENT-2) pela Fila MQ de resposta de autorização (EXT-2) e confirma a unidade, como nos passos 9 e 10 do UC-1 da 001. [CLM-0470, DEC-0103]
  - Alternative, from step 2: o cliente não é encontrado; o sistema grava o aviso A003 no Registro de erro (ENT-8) e continua no passo 3; a decisão e o motivo não mudam. [DEC-0085]
  - Alternative, from step 3: não há resumo para a conta; no passo 4 o crédito disponível é calculado com o limite de crédito e o saldo atual da conta, e no passo 6 o resumo é criado com o ID da conta e o ID do cliente da referência cruzada. [CLM-0461, CLM-0475, CLM-0481]
  - Alternative, from step 4: o valor excede o crédito disponível; o sistema recusa com código 05 e valor aprovado 0, escolhe o motivo pela ordem de prioridade (4100, fundos insuficientes); no passo 6 soma aos totais de recusadas e registra o detalhe com motivo 4100 e status D, e segue para o passo 7. [CLM-0460, CLM-0467, CLM-0479]
  - Exception, from step 1: o cartão não está na referência cruzada; o sistema grava o aviso A001, recusa com 05 e motivo 3100, não executa os passos 2 a 6 e segue para o passo 7 sem gravar resumo nem detalhe. [CLM-0466, DEC-0019]
  - Exception, from step 1: a consulta da referência cruzada falha por motivo técnico; o sistema grava o erro crítico C001, não executa os passos 2 a 6 e responde pelo passo 7 com 05, motivo 9000 e valor aprovado 0. [DEC-0096]
  - Exception, from step 2: a conta não é encontrada; o sistema grava o aviso A002, recusa com 05 e motivo 3100, não executa os passos 3 a 6, mesmo que exista resumo para a conta, e segue para o passo 7. [CLM-0466, DEC-0087]
  - Exception, from step 2: a consulta da conta ou do cliente falha por motivo técnico; o sistema grava o erro crítico C002 ou C003, não executa os passos 3 a 6 e responde pelo passo 7 com 05, motivo 9000 e valor aprovado 0. [DEC-0096]
  - Exception, from step 3: a consulta do resumo falha por motivo técnico ou o resumo fica bloqueado por mais de 10 segundos; o sistema grava o erro crítico I002, não executa os passos 4 a 6 e responde pelo passo 7 com 05, motivo 9000 e valor aprovado 0. [CLM-0457, DEC-0078, DEC-0096]
  - Exception, from step 6: a gravação do resumo ou do detalhe falha; o sistema grava o erro crítico I003 ou I004, desfaz o que a solicitação alterou e responde pelo passo 7 com 05, motivo 9000 e valor aprovado 0, mesmo que a decisão tivesse sido aprovação. [CLM-0482, CLM-0489, DEC-0096]
  - Postconditions: a resposta traz um único motivo, escolhido pela ordem de prioridade. Quando o cartão e a conta foram reconhecidos e não houve falha técnica, o resumo da conta reflete a decisão e existe um detalhe com o mesmo motivo sob o resumo da conta. Quando o motivo é 3100 ou 9000, nenhum resumo ou detalhe foi criado ou alterado.

## External systems
- **EXT-1** Fila MQ de requisição de autorização
  - Direction: it calls us
  - Exchanges: entrega a solicitação de autorização decidida aqui, recebida no ciclo da 002. [CLM-0413]
- **EXT-2** Fila MQ de resposta de autorização
  - Direction: we call it
  - Exchanges: recebe a resposta com o código de resposta, o motivo escolhido pela ordem de prioridade e o valor aprovado. [CLM-0470]
- **EXT-3** Account & Card Master Data
  - Direction: we call it
  - Exchanges: consultamos a referência cruzada do cartão (ID da conta e ID do cliente), a conta (status, saldo atual, limite de crédito e limite de crédito de saque) e o cliente; os dados são dela e não são mantidos aqui. [CLM-0394, CLM-0395, CLM-1593, CLM-1594]

## Data
- **ENT-1** Solicitação de autorização
  - Identity: none (ligada à resposta pelo identificador de correlação) [DEC-0044]
  - número do cartão: text, required, personal data [CLM-0353, CLM-0443]
  - valor da transação: decimal, required [CLM-0354, DEC-0090]
  - data: date, required [CLM-0353, DEC-0093]
  - hora: text, required [CLM-0353, DEC-0093]
  - ID da transação: text, required [DEC-0044]
- **ENT-2** Resposta de autorização
  - Identity: none (ligada à solicitação pelo identificador de correlação) [CLM-0471]
  - código de resposta: enumeration, required, allowed: 00 | 05 [CLM-0363]
  - código do motivo: enumeration, required, allowed: 0000 | 3100 | 4100 | 4200 | 4300 | 5100 | 5200 | 9000 [CLM-0364, CLM-0467]
  - valor aprovado: decimal, required [CLM-0404]
- **ENT-3** Resumo de autorizações pendentes
  - Identity: um resumo por conta, localizado pelo ID da conta [CLM-0455, DEC-0077]
  - ID da conta: number, required [CLM-0475]
  - ID do cliente: number, required [CLM-0475, DEC-0043]
  - limite de crédito: decimal, required [CLM-0476]
  - limite de saque: decimal, required [CLM-0477]
  - saldo de crédito: decimal, required [CLM-0408]
  - saldo de saque: decimal, required [CLM-0374]
  - contagem de aprovadas: number, required [CLM-0409]
  - valor aprovado: decimal, required [CLM-0372]
  - contagem de recusadas: number, required [CLM-0410]
  - valor recusado: decimal, required [CLM-0373]
- **ENT-4** Detalhe de autorização pendente
  - Identity: a conta mais a data e a hora da autorização geradas pelo sistema [CLM-0414]
  - ID da conta: number, required [CLM-0487]
  - resumo: reference ENT-3, required [CLM-0381, CLM-0488]
  - data da autorização: date, required [CLM-0378, DEC-0016]
  - hora da autorização: text, required [CLM-0378, DEC-0024]
  - PAAUTHORIGDATE: date, required [CLM-0377]
  - PAAUTHORIGTIME: text, required [CLM-0377]
  - número do cartão: text, required, personal data [CLM-0376]
  - ID da transação: text, required [CLM-0376]
  - valor da transação: decimal, required [CLM-0376]
  - PAAUTHRESPCODE: enumeration, required, allowed: 00 | 05 [CLM-0280, CLM-0363]
  - código do motivo: enumeration, required, allowed: 0000 | 4100 | 4200 | 4300 | 5100 | 5200 [CLM-0376, CLM-0467]
  - PAAPPROVEDAMT: decimal, required [CLM-0404]
  - status de correspondência: enumeration, required, allowed: P | D | E | M [CLM-0380, CLM-0486]
  - limite de crédito: decimal, required [CLM-0379, DEC-0089]
  - saldo de crédito: decimal, required [CLM-0379, DEC-0089]
- **ENT-5** Conta
  - Identity: ACCTID [CLM-0447]
  - ACCTID: number, required [CLM-0447]
  - status da conta: text, optional [CLM-0395, CLM-0416]
  - saldo atual: decimal, required [CLM-0395]
  - limite de crédito: decimal, required [CLM-0395]
  - limite de crédito de saque: decimal, required [CLM-0477]
- **ENT-6** Referência cruzada (XREF)
  - Identity: número do cartão [CLM-0355, CLM-0443]
  - número do cartão: text, required, personal data [CLM-0443]
  - ID do cliente: number, required [CLM-0355, DEC-0043]
  - ID da conta: number, required [CLM-0355]
- **ENT-7** Cliente
  - Identity: CUSTID [CLM-0451]
  - CUSTID: number, required [CLM-0451, DEC-0043]
- **ENT-8** Registro de erro
  - Identity: none
  - código de localização: text, required [CLM-0385]
  - nível: enumeration, required, allowed: aviso | crítico [CLM-0384, CLM-0385]
  - mensagem: text, required [CLM-0385, DEC-0092]
  - chave do evento: text, optional, personal data [CLM-0385]

## Out of scope
- Avaliar as condições de cartão inativo (4200), conta encerrada (4300), fraude de cartão (5100) e fraude de comerciante (5200): eles mantêm o seu lugar na ordem de prioridade, mas não são emitidos enquanto vale a DEC-0003 (ver Q-1 a Q-4). [DEC-0003]
- Consultar o cadastro de cartões (registro do cartão) na Account & Card Master Data: hoje o cartão só é reconhecido pela referência cruzada (ver Q-2). [CLM-0397]
- Mudanças na validação da solicitação, no formato e na validade da resposta, nos códigos do Registro de erro e na confirmação da unidade definidos na 001, e no ciclo de processamento definido na 002.
- Mudanças nas fórmulas do crédito disponível, inclusive fazer as autorizações pendentes contarem quando não há resumo. [DEC-0018]
- Uso dos dados do cliente na decisão ou no motivo. [DEC-0085, CLM-0396]
- Aprovação parcial de valor. [CLM-0362]
- Alteração do saldo atual da conta e manutenção dos cadastros de conta, cartão, cliente e referência cruzada, que pertencem à Account & Card Master Data. [CLM-1594]
- Marcação e registro de fraude, purge e expiração de autorizações pendentes, e telas de resumo e de detalhe. [CLM-0255, CLM-0256, CLM-0257]
- Migração dos dados do legado, inclusive a conversão da data e da hora do detalhe guardadas como complemento no legado. [DEC-0004, DEC-0016]

## Open questions
- [ ] **Q-1** O pedido diz que a recusa segue a ordem fundos insuficientes, cartão inativo, conta fechada, fraude de cartão, fraude de comerciante e demais casos [CLM-0467]. A DEC-0003 decidiu tratar 4200, 4300, 5100 e 5200 como fora do escopo, porque nenhuma fonte diz quando essas recusas acontecem. Esta funcionalidade passa a avaliar essas condições? (a) Não, a DEC-0003 continua valendo: a ordem fica como regra de escolha do motivo, só 3100, 4100 e 9000 são emitidos, e não há mudança de comportamento em relação à 001. Custo: nenhum, mas o pedido fica atendido só na forma. (b) Avaliar cartão inativo e conta encerrada, mantendo fraude fora. A resposta substitui em parte a DEC-0003 e muda o AC-13 e a BR-6 da 001. Uma conta encerrada com crédito suficiente passa a ser recusada com 4300 (AC-6 e AC-10 mudam), e as recusas novas são registradas no resumo e no detalhe como as demais. Custo: passar a consultar o registro do cartão na Account & Card Master Data e responder Q-2 e Q-3. (c) Avaliar os quatro motivos. A resposta substitui a DEC-0003. Custo: o de (b), mais uma fonte para fraude de cartão e de comerciante (Q-4), provavelmente uma troca nova com a Gestão de fraude. **Recommendation:** (b), porque o pedido pede a ordem completa e os dados de status existem (o status da conta já é lido [CLM-0416], e o registro do cartão está entre os itens usados da Account & Card Master Data [CLM-1593] e foi migrado pela DEC-0015), enquanto nenhuma fonte define quando um cartão ou um comerciante é fraudulento. Affects AC-6, AC-10, BR-3, BR-4, UC-1, Out of scope; supersedes DEC-0003 if (b) or (c).
- [ ] **Q-2** Só se Q-1 for (b) ou (c): o que caracteriza um cartão inativo? (a) O indicador de status ativo do registro do cartão na Account & Card Master Data, que passaria a ser consultado depois da referência cruzada [CLM-1593]. Hoje esse registro não é usado [CLM-0397]. (b) A validade do cartão informada na solicitação, quando anterior à data da solicitação. É uma regra nova, que nenhuma fonte descreve. (c) As duas. **Recommendation:** (a), porque o motivo do legado é "cartão não ativo" [CLM-0406], e o registro do cartão é o dado que diz se ele está ativo. A validade não tem regra em nenhuma fonte. Affects BR-3, BR-4, UC-1, EXT-3 e um novo dado de cartão em Data.
- [ ] **Q-3** Só se Q-1 for (b) ou (c): o que caracteriza uma conta encerrada? (a) Qualquer status da conta diferente de ativo. (b) Só um valor específico de encerramento, a ser informado pelo negócio; os demais status não ativos continuam aprovando. **Recommendation:** (a), porque a fonte descreve o status da conta como um indicador de conta ativa [CLM-0416] e não cita outros valores. Affects AC-1, AC-2, AC-6, BR-3, BR-4.
- [ ] **Q-4** Só se Q-1 for (c): o que caracteriza fraude de cartão (5100) e fraude de comerciante (5200)? (a) Existir um Registro de fraude confirmado (F) para o número do cartão (5100) ou para o comerciante da solicitação (5200). (b) Uma consulta à Gestão de fraude no momento da decisão, que seria uma troca nova com um sistema externo. (c) Manter fora até uma fonte definir. **Recommendation:** (c), porque o Registro de fraude é uma marcação feita depois da autorização [CLM-0496], e nenhuma fonte liga esse registro, ou a Gestão de fraude, à decisão em tempo real. Affects BR-3, BR-4, UC-1, External systems.
- [ ] **Q-5** No legado, a data e a hora da autorização do detalhe são guardadas como complemento (99999 menos a data juliana, 999999999 menos a hora) [CLM-0483, CLM-0484]. A 001 entregou data e hora nativas (hora como HHMMSSmmm), seguindo a DEC-0016 e a DEC-0024. A DEC-0004 confirma que o dado do legado está guardado como complemento. O detalhe deve guardar a data e a hora como complemento? (a) Não: manter data e hora nativas, como entregue na 001, e tratar o complemento só na migração dos dados do legado. Custo: nenhum. (b) Guardar também o complemento, ao lado da data e da hora nativas. Custo: duplica o dado no detalhe. **Recommendation:** (a), porque o complemento servia para ordenar a chave do banco IMS, que a DEC-0001 remove, e a conversão de representação é da migração, fora do escopo. Affects BR-9, NFR-1, ENT-4.
