# Spec: Autorizar ou recusar uma solicitação de autorização de cartão em tempo real

- **Feature:** 001-autorizar-ou-recusar-cartao-em-tempo-real
- **Source:** `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/request.md` (pedido de negócio) e regras importadas do legado Card Authorization (IMS/DB2/MQ) em `context.md`
- **Date:** 2026-12-02
- **Format:** spec-3

## Problem
Hoje a decisão de aprovar ou recusar uma transação de cartão é tomada pelo serviço legado de autorização, que recebe solicitações em tempo real, valida o cartão, consulta a conta, avalia o crédito disponível e devolve aprovação ou recusa [CLM-0347, CLM-0348]. O sistema novo precisa tomar a mesma decisão, com as mesmas regras, códigos e registros, para substituir o legado sem mudar o que os sistemas solicitantes recebem [CLM-0391] nem o controle de crédito por conta [CLM-0349].

## Users and goals
- **Processadores de pagamento, adquirentes e bandeiras** (sistemas solicitantes): enviam uma solicitação de autorização e querem receber, em tempo real, aprovação ou recusa com código de resposta, motivo e valor aprovado.
- **Emissor do cartão (área de negócio)**: quer que cada autorização decidida fique registrada por conta (resumo e detalhe), para que o crédito disponível reflita as aprovações e exista trilha de auditoria [CLM-0349].
- **Equipe de operação**: quer avisos e falhas registrados de forma consistente, sem registros parciais, para diagnosticar problemas [CLM-0384].

Nesta spec os valores monetários dos exemplos estão no formato brasileiro (1.500,00 = mil e quinhentos).

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como sistema solicitante, quero receber em tempo real a aprovação de uma solicitação de autorização quando o cartão é reconhecido e há crédito disponível, para concluir a transação do portador. [CLM-0347, CLM-0348]
- **US-2** Como sistema solicitante, quero receber a recusa com código de resposta e motivo quando o cartão ou a conta não são reconhecidos ou quando o crédito disponível é insuficiente, para saber por que a transação não foi autorizada. [CLM-0364]
- **US-3** Como emissor do cartão, quero que cada autorização decidida seja registrada no resumo e no detalhe de autorizações pendentes da conta, para manter o crédito disponível atualizado e a trilha de auditoria. [CLM-0349]
- **US-4** Como emissor do cartão, quero que solicitações com dados inválidos sejam rejeitadas, para que nenhuma decisão seja tomada sobre valores ou identificadores incorretos. [DEC-0027, DEC-0042, DEC-0044]
- **US-5** Como equipe de operação, quero que avisos e falhas do processamento sejam registrados e que uma falha técnica não deixe registros parciais, para diagnosticar problemas e manter os dados consistentes. [CLM-0384, DEC-0057]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado um cartão de 16 dígitos presente na referência cruzada e ligado a uma conta existente, cujo resumo de autorizações pendentes tem limite de crédito 5.000,00 e saldo de crédito 1.200,00 (crédito disponível 3.800,00), quando chega uma solicitação de 3.000,00 para esse cartão, então a resposta traz código de resposta 00, motivo 0000 e valor aprovado 3.000,00. [CLM-0360, CLM-0362, CLM-0435, CLM-0465]
- **AC-2** (US-1) Dado um cartão presente na referência cruzada, ligado a uma conta com limite de crédito 2.000,00 e saldo atual 500,00 (crédito disponível 1.500,00) e sem resumo de autorizações pendentes, quando chega uma solicitação de 1.000,00, então a resposta traz código 00, motivo 0000 e valor aprovado 1.000,00. [CLM-0361, CLM-0430, CLM-0464]
- **AC-3** (US-1) Dado um crédito disponível de 1.500,00, quando chega uma solicitação de exatamente 1.500,00, então a autorização é aprovada pelo valor total (só há recusa quando o valor excede o disponível). [CLM-0362]
- **AC-4** (US-1) Dado que uma solicitação foi decidida (aprovada ou recusada), quando a resposta é montada, então ela contém, nesta ordem e separados por vírgula: o número do cartão da solicitação, o ID da transação da solicitação, o código de autorização (igual à hora informada na solicitação), o código de resposta, o código do motivo e o valor aprovado com duas casas decimais. [CLM-0366, CLM-0469, CLM-0391]
- **AC-5** (US-1) Dado que uma solicitação indica o destino da resposta e traz um identificador de correlação, quando a decisão é tomada, então a resposta é enviada ao destino indicado na própria solicitação, como mensagem de resposta, com o mesmo identificador de correlação da solicitação. [CLM-0400, CLM-0470, CLM-0471]
- **AC-6** (US-1) Dado que uma resposta foi enviada, quando ninguém a consome em 50 segundos, então ela expira e deixa de estar disponível; a resposta não é persistente. [CLM-0368, CLM-0472]
- **AC-7** (US-1) Dado um crédito disponível de 100,00, quando chega uma solicitação de 500,00 cujo tipo ou código de processamento indica crédito ou estorno, então ela é tratada como débito e comparada ao crédito disponível como qualquer outra (recusada, motivo 4100). [DEC-0021]
- **AC-8** (US-2) Dado um número de cartão que não existe na referência cruzada, quando chega uma solicitação para esse cartão, então a resposta traz código de resposta 05, motivo 3100 e valor aprovado 0. [CLM-0356, CLM-0432, CLM-0433]
- **AC-9** (US-2) Dado um cartão presente na referência cruzada, cuja conta não é encontrada no cadastro de contas e para a qual não há resumo de autorizações pendentes, quando chega uma solicitação para esse cartão, então a resposta traz código 05, motivo 3100 e valor aprovado 0. [CLM-0357, CLM-0462, CLM-0466]
- **AC-10** (US-2) Dado um resumo com limite de crédito 5.000,00 e saldo de crédito 4.900,00 (crédito disponível 100,00), quando chega uma solicitação de 100,01, então a resposta traz código 05, motivo 4100 e valor aprovado 0. [CLM-0429, CLM-0434, CLM-0463]
- **AC-11** (US-2) Dado que existe uma conta com limite de crédito 2.000,00 e saldo atual 1.900,00, sem resumo de autorizações pendentes, quando chega uma solicitação de 150,00, então a resposta traz código 05, motivo 4100 e valor aprovado 0. [CLM-0430, CLM-0434]
- **AC-12** (US-2) Dado um resumo com limite de crédito 5.000,00 e saldo de crédito 4.900,00, e a conta correspondente com limite de crédito 5.000,00 e saldo atual 0,00, quando chega uma solicitação de 500,00, então o crédito disponível considerado é o do resumo (100,00) e a autorização é recusada com motivo 4100. [CLM-0360, DEC-0018]
- **AC-13** (US-2) Dado que existe uma conta cujo status não é ativo e com crédito disponível suficiente, quando chega uma solicitação, então ela é aprovada; nenhuma resposta desta funcionalidade traz os motivos 4200, 4300, 5100 ou 5200. [CLM-0416, DEC-0003]
- **AC-14** (US-3) Dado um resumo existente com contagem de aprovadas 2, valor aprovado 800,00, saldo de crédito 1.200,00 e saldo de saque 50,00, quando uma solicitação de 300,00 é aprovada para a conta, então o resumo passa a ter contagem de aprovadas 3, valor aprovado 1.100,00, saldo de crédito 1.500,00 e saldo de saque 0, e a contagem e o valor de recusadas não mudam. [CLM-0372, CLM-0374, CLM-0478]
- **AC-15** (US-3) Dado que existe uma conta com limite de crédito 2.000,00 e limite de crédito de saque 400,00, sem resumo, quando uma solicitação de 1.000,00 é aprovada, então é criado um resumo com o ID da conta e o ID do cliente da referência cruzada, limite de crédito 2.000,00, limite de saque 400,00, contagem de aprovadas 1, valor aprovado 1.000,00, saldo de crédito 1.000,00, saldo de saque 0 e contagem e valor de recusadas zerados. [CLM-0371, CLM-0475, CLM-0476, CLM-0477, CLM-0478]
- **AC-16** (US-3) Dado um resumo existente com contagem de recusadas 1, valor recusado 200,00 e saldo de crédito 4.900,00, quando uma solicitação de 500,00 é recusada por fundos insuficientes, então o resumo passa a ter contagem de recusadas 2 e valor recusado 700,00, e o saldo de crédito, a contagem de aprovadas e o valor aprovado não mudam. [CLM-0373, CLM-0479]
- **AC-17** (US-3) Dada uma solicitação decidida para um cartão presente na referência cruzada e com conta existente, quando o registro é feito, então existe um novo detalhe de autorização pendente sob o resumo da mesma conta, com os dados da solicitação, o código de resposta, o motivo e o valor aprovado, a data e a hora originais informadas na solicitação, a data e a hora em que o sistema decidiu, o limite de crédito e o saldo de crédito, e status de correspondência P se aprovada ou D se recusada. [CLM-0376, CLM-0377, CLM-0378, CLM-0379, CLM-0380, CLM-0381]
- **AC-18** (US-3) Dado um número de cartão que não existe na referência cruzada, quando a solicitação é recusada, então nenhum resumo é criado ou alterado e nenhum detalhe é registrado. [DEC-0019]
- **AC-31** (US-3) Dado um resumo existente com limite de crédito 5.000,00 e limite de saque 500,00, e a conta correspondente com limite de crédito 6.000,00 e limite de crédito de saque 800,00, quando uma solicitação para a conta é decidida e registrada, então o resumo passa a ter limite de crédito 6.000,00 e limite de saque 800,00. [CLM-0476, CLM-0477]
- **AC-19** (US-4) Dado que uma solicitação traz um valor da transação que não é numérico, está vazio, é negativo, tem mais de 10 dígitos inteiros ou tem mais de 2 casas decimais, quando ela é recebida, então ela não é aprovada (nenhuma resposta com código 00 é emitida) e o saldo de crédito e os totais de aprovadas do resumo não mudam; a forma da rejeição devolvida ao solicitante depende de Q-3. [DEC-0027, DEC-0042]
- **AC-20** (US-4) Dado que uma solicitação não tem ID da transação, quando ela é recebida, então ela é rejeitada da mesma forma que em AC-19. [DEC-0044]
- **AC-21** (US-4) Dado que uma solicitação traz um ID da transação que repete o de uma solicitação anterior ou tem qualquer formato, quando ela é recebida, então ela é decidida normalmente; a estrutura e a unicidade do ID da transação não são verificadas. [DEC-0044]
- **AC-22** (US-4) Dado que uma solicitação tem valor da transação igual a zero, quando ela é processada, então nenhum detalhe de autorização pendente é registrado para ela; a resposta devolvida depende de Q-4. [DEC-0042]
- **AC-23** (US-5) Dado um cartão que não existe na referência cruzada, quando a solicitação é processada, então é gravado um registro de erro de nível aviso, com código de localização A001, mensagem "CARD NOT FOUND IN XREF" e o número do cartão como chave do evento. [CLM-0445, CLM-0385]
- **AC-24** (US-5) Dado um cartão presente na referência cruzada cuja conta não é encontrada, quando a solicitação é processada, então é gravado um registro de erro de nível aviso, com código de localização A002 e mensagem "ACCT NOT FOUND IN XREF". [CLM-0449]
- **AC-25** (US-5) Dado um cartão presente na referência cruzada, com conta existente e cliente não encontrado, quando a solicitação é processada, então é gravado um registro de erro de nível aviso, com código de localização A003 e mensagem "CUST NOT FOUND IN XREF", e o processamento continua com a avaliação do crédito disponível. [CLM-0358, CLM-0453]
- **AC-26** (US-5) Dado que ocorre uma falha técnica (diferente de "não encontrado") na consulta da referência cruzada, da conta, do cliente ou do resumo, quando a solicitação é processada, então é gravado um registro de erro de nível crítico com o código de localização e a mensagem correspondentes (C001 "FAILED TO READ XREF FILE", C002 "FAILED TO READ ACCT FILE", C003 "FAILED TO READ CUST FILE", I002 "IMS GET SUMMARY FAILED"), a solicitação não é aprovada e nenhum resumo ou detalhe é criado ou alterado. [CLM-0446, CLM-0450, CLM-0454, CLM-0457, CLM-0495, DEC-0022]
- **AC-27** (US-5) Dado que ocorre uma falha ao atualizar ou criar o resumo, ou ao registrar o detalhe, quando a solicitação é processada, então é gravado um registro de erro de nível crítico (I003 "IMS UPDATE SUMRY FAILED" ou I004 "IMS INSERT DETL FAILED") e tudo o que a solicitação alterou é desfeito: não fica resumo atualizado sem detalhe nem detalhe sem resumo atualizado. [CLM-0482, CLM-0489, DEC-0057]
- **AC-28** (US-5) Dado que ocorre uma falha ao enviar a resposta ao destino indicado, quando a solicitação é processada, então é gravado um registro de erro de nível crítico, com código de localização M004, mensagem "FAILED TO PUT ON REPLY MQ" e o número do cartão como chave do evento. [CLM-0474]
- **AC-29** (US-5) Dado que duas solicitações são processadas em sequência, quando a segunda falha ou é recusada, então o resumo e o detalhe confirmados pela primeira permanecem inalterados: cada solicitação é confirmada como uma unidade própria. [CLM-0383, CLM-0437]
- **AC-30** (US-5) Dado o resumo de uma conta bloqueado por outro processamento, quando uma solicitação para a mesma conta espera mais de 10 segundos pelo resumo, então a espera termina com erro, tratado como a falha técnica de AC-26 (registro de erro crítico, sem aprovação, sem registros parciais). [DEC-0078]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** O cartão é validado pela referência cruzada, pesquisada pelo número do cartão de 16 dígitos; quando encontrado, ela fornece o ID do cliente (9 dígitos) e o ID da conta (11 dígitos). (AC-1, AC-2, AC-8) [CLM-0355, DEC-0043]
- **BR-2** Crédito disponível: se existe resumo de autorizações pendentes da conta, é o limite de crédito do resumo menos o saldo de crédito do resumo; se não existe resumo e a conta foi encontrada, é o limite de crédito da conta menos o saldo atual da conta. As duas fórmulas são mantidas como no legado. (AC-1, AC-2, AC-10, AC-11, AC-12) [CLM-0360, CLM-0361, DEC-0018]
- **BR-3** A autorização é recusada por fundos insuficientes quando o valor da transação excede o crédito disponível; caso contrário, é aprovada pelo valor total. Não há aprovação parcial. (AC-1, AC-2, AC-3, AC-10, AC-11) [CLM-0362]
- **BR-4** Código de resposta: 00 para aprovada e 05 para recusada. Valor aprovado: o valor total da transação se aprovada, zero se recusada. (AC-1, AC-8, AC-9, AC-10) [CLM-0363, CLM-0404, DEC-0017]
- **BR-5** Motivo: 0000 por padrão (aprovada); 3100 quando o cartão não é encontrado na referência cruzada ou a conta não é encontrada; 4100 para fundos insuficientes. O motivo tem 4 dígitos. (AC-1, AC-8, AC-9, AC-10, AC-11) [CLM-0465, CLM-0433, CLM-0434, DEC-0017]
- **BR-6** Os motivos 4200 (cartão inativo), 4300 (conta encerrada), 5100 (fraude de cartão) e 5200 (fraude de comerciante) não são avaliados nem emitidos nesta funcionalidade; o status da conta é lido, mas não entra na decisão. (AC-13) [DEC-0003, CLM-0416]
- **BR-7** Toda solicitação é tratada como débito, sem distinção por tipo de transação. (AC-7) [DEC-0021]
- **BR-8** Os dados do cliente não entram na decisão de autorização; a ausência do cliente gera apenas aviso quando a conta existe. (AC-25) [CLM-0396, CLM-0358]
- **BR-9** O resumo e o detalhe só são gravados quando o cartão é encontrado na referência cruzada. (AC-17, AC-18) [CLM-0370, DEC-0019]
- **BR-10** Na gravação do resumo: se ele existe, é atualizado; se não existe, é criado zerado, com o ID da conta e o ID do cliente da referência cruzada. O limite de crédito do resumo recebe o limite de crédito da conta e o limite de saque recebe o limite de crédito de saque da conta. O saldo de saque do resumo é sempre zero. (AC-14, AC-15, AC-16, AC-31) [CLM-0371, CLM-0475, CLM-0476, CLM-0477, CLM-0374]
- **BR-11** Na aprovação, o resumo soma 1 à contagem de aprovadas e soma o valor aprovado ao valor aprovado total e ao saldo de crédito. Na recusa, soma 1 à contagem de recusadas e soma o valor da transação ao valor recusado total. (AC-14, AC-15, AC-16) [CLM-0372, CLM-0373, CLM-0408]
- **BR-12** Cada autorização decidida e registrada gera um detalhe sob o resumo da mesma conta, com status de correspondência P (aprovada) ou D (recusada). Os status E (expirado) e M (correspondido) existem, mas não são atribuídos por esta funcionalidade. (AC-17) [CLM-0380, CLM-0411, CLM-0550]
- **BR-13** O código de autorização da resposta é a hora informada na solicitação. (AC-4) [CLM-0366]
- **BR-14** O valor da transação deve ser numérico, não negativo, com até 10 dígitos inteiros e até 2 casas decimais; o ID da transação deve estar presente, sem verificação de estrutura ou unicidade. Solicitação que viola essas condições é rejeitada. Valor zero não gera detalhe. (AC-19, AC-20, AC-21, AC-22) [CLM-0354, DEC-0027, DEC-0042, DEC-0044]
- **BR-15** "Não encontrado" em uma consulta é aviso; qualquer outra falha de consulta, de gravação ou de envio é erro crítico. Após um erro crítico não há processamento adicional da solicitação. Todo aviso ou erro crítico gera um registro de erro. (AC-23, AC-24, AC-25, AC-26, AC-27, AC-28) [CLM-0359, CLM-0384, CLM-0495]
- **BR-16** Cada solicitação é confirmada como uma unidade: resumo e detalhe são gravados juntos ou não são gravados; em falha, o trabalho da solicitação é desfeito. (AC-27, AC-29) [CLM-0383, DEC-0057]
- **BR-17** Os cálculos monetários usam decimal exato com duas casas, com arredondamento apenas na gravação. (AC-1, AC-10, AC-14) [DEC-0048]

## Non-functional requirements
- **NFR-1** [data] Valores monetários são decimais exatos com duas casas [DEC-0048]; os campos do resumo e do detalhe preservam o significado do legado, convertidos para tipos nativos, sem representação de mainframe [DEC-0016]; a hora da autorização do detalhe tem precisão de milissegundos e é hora do dia (hora, minuto, segundo, milissegundo), não um total de milissegundos [DEC-0024]. (AC-14, AC-15, AC-17)
- **NFR-2** [integration] O conteúdo e a ordem dos campos da resposta de autorização são um contrato de saída e são preservados para os sistemas consumidores [CLM-0391]; a resposta é entregue de forma assíncrona no destino indicado pela solicitação, com o identificador de correlação dela [CLM-0400, CLM-0471]. A referência cruzada, a conta e o cliente pertencem à aplicação Account & Card Master Data e são apenas consultados, nunca mantidos aqui. (AC-4, AC-5, AC-6)
- **NFR-3** [security] O número do cartão e os demais dados de autorização são protegidos por criptografia em repouso e em trânsito [DEC-0051]; o acesso às operações segue o provedor de identidade corporativo, com perfis e permissões por operação [DEC-0080]. Testes e especificações não usam números de cartão reais. (AC-4, AC-17, AC-23, AC-28)
- **NFR-4** [performance] O tempo máximo de resposta que caracteriza "tempo real" não está definido nas fontes (Q-1). A consulta da referência cruzada não pode comprometer os níveis de latência do serviço [CLM-0398]. Várias solicitações podem ser processadas ao mesmo tempo [CLM-0420]; a espera por um resumo bloqueado é de no máximo 10 segundos [DEC-0078]. (AC-30)
- **NFR-5** [audit] Avisos e erros críticos ficam em um registro centralizado e estruturado, com data, hora, identificação do programa e da transação, código de localização, nível, subsistema, dois códigos de erro, mensagem e chave do evento [CLM-0384, CLM-0385, CLM-0401]. (AC-23, AC-24, AC-25, AC-26, AC-27, AC-28)
- **NFR-6** [compatibility] Os códigos de resposta (00, 05) e os motivos de 4 dígitos são os do legado; a tabela de códigos das telas é apenas de exibição e não é usada aqui [DEC-0017]. (AC-1, AC-8, AC-10)

## Use cases
- **UC-1** Decidir uma solicitação de autorização de cartão (US-1, US-2, US-3, US-4, US-5) [CLM-0347, CLM-0348]
  - Actors: Processadores de pagamento, adquirentes e bandeiras (EXT-3), como solicitante; o sistema de autorização.
  - Preconditions: a solicitação indica o destino da resposta e um identificador de correlação; a aplicação Account & Card Master Data (EXT-4) está disponível.
  - Main flow:
    1. O solicitante entrega uma Solicitação de autorização (ENT-1) pela Fila MQ de requisição de autorização (EXT-1). [CLM-0413]
    2. O sistema recebe a solicitação, separa seus campos e converte o valor da transação para número. [CLM-0438]
    3. O sistema procura o número do cartão na Referência cruzada (ENT-6, EXT-4) e obtém o ID do cliente e o ID da conta. [CLM-0355]
    4. O sistema obtém a Conta (ENT-5) e o Cliente (ENT-8) em EXT-4. [CLM-0447, CLM-0451]
    5. O sistema procura o Resumo de autorizações pendentes (ENT-3) da conta. [CLM-0455]
    6. O sistema calcula o crédito disponível e o compara com o valor da transação. [CLM-0403]
    7. O sistema aprova: código de resposta 00, motivo 0000, valor aprovado igual ao valor da transação. [CLM-0464, CLM-0465]
    8. O sistema envia a Resposta de autorização (ENT-2) à Fila MQ de resposta de autorização (EXT-2), no destino indicado pela solicitação. [CLM-0470]
    9. O sistema atualiza ou cria o Resumo (ENT-3) e registra o Detalhe de autorização pendente (ENT-4). [CLM-0370]
    10. O sistema confirma o trabalho da solicitação como uma unidade. [CLM-0383]
  - Exception, from step 2: o valor da transação é inválido ou falta o ID da transação; a solicitação é rejeitada e não segue para a decisão (forma da rejeição: Q-3). [DEC-0027, DEC-0044]
  - Alternative, from step 3: o cartão não está na referência cruzada; o sistema grava um aviso, recusa com 05 e motivo 3100, segue para o passo 8 e não executa o passo 9. [CLM-0445, CLM-0433, DEC-0019]
  - Alternative, from step 4: a conta não é encontrada; o sistema grava um aviso, recusa com 05 e motivo 3100 e segue para o passo 8 (o registro do passo 9 neste caso depende de Q-6). [CLM-0449, CLM-0357]
  - Alternative, from step 4: o cliente não é encontrado e a conta existe; o sistema grava um aviso e continua no passo 5. [CLM-0358]
  - Alternative, from step 5: não há resumo para a conta; no passo 6 o crédito disponível é calculado com o limite de crédito e o saldo atual da conta, e no passo 9 o resumo é criado. [CLM-0361, CLM-0371]
  - Alternative, from step 6: o valor excede o crédito disponível; o sistema recusa com 05, motivo 4100 e valor aprovado 0, segue para o passo 8 e, no passo 9, soma aos totais de recusadas. [CLM-0362, CLM-0434, CLM-0373]
  - Exception, from step 3: a consulta da referência cruzada falha por motivo técnico; o sistema grava um erro crítico e encerra o processamento da solicitação, sem aprovar e sem registrar. [CLM-0446, CLM-0495]
  - Exception, from step 4: a consulta da conta ou do cliente falha por motivo técnico; mesmo tratamento do erro crítico. [CLM-0450, CLM-0454]
  - Exception, from step 5: a consulta do resumo falha por motivo técnico ou o resumo fica bloqueado por mais de 10 segundos; mesmo tratamento do erro crítico. [CLM-0457, DEC-0078]
  - Exception, from step 8: o envio da resposta falha; o sistema grava um erro crítico com o número do cartão como chave do evento. [CLM-0474]
  - Exception, from step 9: a gravação do resumo ou do detalhe falha; o sistema grava um erro crítico e desfaz o que a solicitação alterou. [CLM-0482, CLM-0489, DEC-0057]
  - Postconditions: o solicitante tem uma resposta com a decisão; quando o cartão foi reconhecido, o resumo da conta reflete a decisão e existe um detalhe da autorização; avisos e falhas estão no Registro de erro (ENT-7).

## External systems
- **EXT-1** Fila MQ de requisição de autorização
  - Direction: it calls us
  - Exchanges: entrega as solicitações de autorização, com o destino da resposta e o identificador de correlação. [CLM-0413]
- **EXT-2** Fila MQ de resposta de autorização
  - Direction: we call it
  - Exchanges: recebe a resposta de autorização (aprovação ou recusa), não persistente, válida por 50 segundos, com o identificador de correlação da solicitação. [CLM-0470, CLM-0472]
- **EXT-3** Processadores de pagamento, adquirentes e bandeiras
  - Direction: it calls us
  - Exchanges: originam as solicitações de autorização e consomem as respostas, por meio de EXT-1 e EXT-2.
- **EXT-4** Account & Card Master Data
  - Direction: we call it
  - Exchanges: consultamos a referência cruzada do cartão (ID do cliente e ID da conta), a conta (status, saldo atual, limite de crédito, limite de crédito de saque) e o cliente. [CLM-0394, CLM-0395]

## Data
- **ENT-1** Solicitação de autorização
  - Identity: none (a solicitação é ligada à resposta pelo identificador de correlação; o ID da transação não é único) [DEC-0044]
  - data: date, required [CLM-0353]
  - hora: text, required [CLM-0353]
  - número do cartão: text, required, personal data [CLM-0353]
  - tipo de autorização: text, optional [CLM-0353]
  - validade do cartão: text, optional [CLM-0353]
  - tipo e origem da mensagem: text, optional [CLM-0353]
  - código de processamento: text, optional [CLM-0353]
  - valor da transação: decimal, required [CLM-0354, DEC-0027]
  - MCC: text, optional [CLM-0353]
  - país adquirente: text, optional [CLM-0353]
  - modo de entrada POS: text, optional [CLM-0353]
  - dados do comerciante: text, optional [CLM-0353]
  - ID da transação: text, required [DEC-0044]
- **ENT-2** Resposta de autorização
  - Identity: none (ligada à solicitação pelo identificador de correlação) [CLM-0471]
  - número do cartão: text, required, personal data [CLM-0366]
  - ID da transação: text, required [CLM-0366]
  - código de autorização: text, required [CLM-0366]
  - código de resposta: enumeration, required, allowed: 00 | 05 [CLM-0363]
  - código do motivo: enumeration, required, allowed: 0000 | 3100 | 4100 | 4200 | 4300 | 5100 | 5200 | 9000 [CLM-0364, CLM-0465]
  - valor aprovado: decimal, required [CLM-0366]
- **ENT-3** Resumo de autorizações pendentes
  - Identity: um resumo por conta, localizado pelo ID da conta [CLM-0309, DEC-0077]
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
  - resumo: reference ENT-3, required [CLM-0381]
  - data da autorização: date, required [CLM-0378]
  - hora da autorização: text, required [CLM-0378, DEC-0024]
  - PAAUTHORIGDATE: date, required [CLM-0377]
  - PAAUTHORIGTIME: text, required [CLM-0377]
  - número do cartão: text, required, personal data [CLM-0376]
  - ID da transação: text, required [CLM-0376]
  - valor da transação: decimal, required [CLM-0376]
  - PAAUTHRESPCODE: enumeration, required, allowed: 00 | 05 [CLM-0280, CLM-0363]
  - código do motivo: text, required [CLM-0376]
  - PAAPPROVEDAMT: decimal, required [CLM-0404]
  - status de correspondência: enumeration, required, allowed: P | D | E | M [CLM-0380, CLM-0550]
  - limite de crédito: decimal, required [CLM-0379]
  - saldo de crédito: decimal, required [CLM-0379]
  - demais dados da solicitação (tipo de autorização, validade do cartão, tipo e origem da mensagem, código de processamento, MCC, país adquirente, modo de entrada POS, dados do comerciante): text, optional [CLM-0376]
  - PAAUTHFRAUD: enumeration, optional, allowed: F | R [CLM-0622]
  - PAFRAUDRPTDATE: date, optional
- **ENT-5** Conta
  - Identity: ACCTID [CLM-0447]
  - ACCTID: number, required [CLM-0447]
  - status da conta: text, optional [CLM-0395]
  - saldo atual: decimal, required [CLM-0395]
  - limite de crédito: decimal, required [CLM-0395]
  - limite de crédito de saque: decimal, required [CLM-0477]
- **ENT-6** Referência cruzada (XREF)
  - Identity: número do cartão [CLM-0355]
  - número do cartão: text, required, personal data [CLM-0355]
  - ID do cliente: number, required [CLM-0355, DEC-0043]
  - ID da conta: number, required [CLM-0355]
- **ENT-7** Registro de erro
  - Identity: none
  - data: date, required [CLM-0385]
  - hora: text, required [CLM-0385]
  - ID do programa: text, required [CLM-0385]
  - ID da transação: text, required [CLM-0385]
  - código de localização: text, required [CLM-0385]
  - nível: enumeration, required, allowed: aviso | crítico [CLM-0385, CLM-0384]
  - subsistema: text, required [CLM-0385]
  - códigos de erro: text, optional [CLM-0385]
  - mensagem: text, required [CLM-0385]
  - chave do evento: text, optional, personal data [CLM-0385]
- **ENT-8** Cliente
  - Identity: CUSTID [CLM-0451]
  - CUSTID: number, required [CLM-0451, DEC-0043]

## Out of scope
- Motivos de recusa 4200 (cartão inativo), 4300 (conta encerrada), 5100 (fraude de cartão) e 5200 (fraude de comerciante) e qualquer regra de fraude na decisão. [DEC-0003]
- Etapa de dados de perfil do legado, que não toma nenhuma decisão. [CLM-0365, CLM-0458]
- Purge e expiração de autorizações pendentes, e a passagem do status de correspondência para E (expirado) ou M (correspondido). [CLM-0257, CLM-0259]
- Telas de resumo e de detalhe das autorizações pendentes e a tabela de códigos de exibição; esta funcionalidade não tem nenhuma tela. [CLM-0255, DEC-0017]
- Marcação e registro de fraude (Registro de fraude, Gestão de fraude). [CLM-0256, CLM-0496]
- Descarga e carga das autorizações pendentes em arquivos e as cópias de auditoria em arquivo. [CLM-0570]
- Domínio de totalização de pagamentos (PAYMENTKEY, totais de pagamento). [DEC-0009]
- Migração dos dados do legado para o sistema novo. [DEC-0016]
- Manutenção dos cadastros de conta, cartão, cliente e referência cruzada, que pertencem à aplicação Account & Card Master Data.
- Alteração do saldo atual da conta: esta funcionalidade só altera o resumo e o detalhe de autorizações pendentes.
- Aprovação parcial de valor. [CLM-0362]

## Open questions
- [ ] **Q-1** Qual é o tempo máximo de resposta que define "tempo real" para uma solicitação de autorização? As fontes só dizem que os níveis de latência devem ser preservados [CLM-0398] e que a resposta vale por 50 segundos [CLM-0472], sem número de tempo de processamento. Opções: (a) o negócio informa o nível de serviço do legado (por exemplo, tempo máximo e percentual de solicitações dentro dele); (b) adotar apenas o limite de 50 segundos da validade da resposta. **Recommendation:** (a), porque 50 segundos é validade da resposta, não meta de tempo de resposta. Affects NFR-4.
- [ ] **Q-2** Além do valor da transação [DEC-0027, DEC-0042] e do ID da transação [DEC-0044], quais campos da solicitação são obrigatórios e validados? Em especial: número do cartão que não tem 16 dígitos, data ou hora ausentes (a DEC-0040 rejeita transação sem timestamp de fonte externa) e modo de entrada POS fora da tabela de valores válidos [DEC-0038]. Opções: (a) validar só valor e ID da transação, e copiar os demais campos como chegam [DEC-0068]; (b) exigir também data, hora e número do cartão de 16 dígitos; (c) validar todos os campos, incluindo o modo de entrada POS. **Recommendation:** (b), porque data e hora compõem o registro e o código de autorização, e o cartão é a chave da decisão. Affects AC-19, AC-20, BR-14, ENT-1.
- [ ] **Q-3** Como a solicitação inválida é rejeitada? A DEC-0027 diz "rejeitar a autorização com um motivo de recusa ou erro de formato", sem dizer qual. Opções: (a) responder ao solicitante com código 05 e motivo 9000 ("qualquer outra condição", CLM-0364); (b) responder com código 05 e um motivo novo, específico de formato; (c) não responder e apenas gravar registro de erro. E, em qualquer opção: grava-se detalhe da solicitação rejeitada (sim ou não)? **Recommendation:** (a), sem gravar detalhe, porque usa um código que já existe no contrato e não cria registro com valor inválido. Affects AC-19, AC-20, BR-14, UC-1.
- [ ] **Q-4** Qual é a decisão para uma solicitação com valor zero? A DEC-0042 só diz que zeros não são gravados. Opções: (a) aprovar (zero nunca excede o crédito disponível) e não gravar resumo nem detalhe; (b) rejeitar como solicitação inválida (Q-3). **Recommendation:** (b), porque uma aprovação sem registro não deixa trilha de auditoria. Affects AC-22, BR-14.
- [ ] **Q-5** O que acontece quando o cliente não é encontrado e a conta existe? CLM-0358 e CLM-0396 dizem que é só um aviso e que o cliente não entra na decisão; CLM-0433 e CLM-0466 dizem que o motivo é 3100 quando o cliente não é achado. Opções: (a) apenas aviso, decisão e motivo pelas demais regras (uma recusa por fundos insuficientes continua 4100); (b) recusar com 3100 sempre que o cliente não for encontrado; (c) não recusar, mas usar 3100 como motivo se a solicitação for recusada por outra regra. E a consulta do cliente continua existindo no sistema novo, já que não é usada na decisão? **Recommendation:** (a), mantendo a consulta e o aviso. Affects AC-25, BR-5, BR-8.
- [ ] **Q-6** Quando o cartão está na referência cruzada mas a conta não é encontrada: (1) se existe resumo para a conta, CLM-0357 manda recusar e CLM-0462 só recusa quando faltam o resumo e a conta (com resumo, CLM-0429 decide pelo resumo); (2) CLM-0370 manda gravar resumo e detalhe sempre que o cartão é encontrado, mas CLM-0476 preenche o limite do resumo com o limite da conta, que não existe. Opções: (a) recusar sempre com 3100 e não gravar resumo nem detalhe; (b) recusar sempre com 3100 e gravar a recusa no resumo e no detalhe; (c) com resumo existente, decidir pelo resumo e gravar; sem resumo, recusar. **Recommendation:** (a), porque sem conta não há dado confiável para o resumo. Affects AC-9, AC-17, BR-9, UC-1.
- [ ] **Q-7** Em uma falha técnica (erro crítico), o solicitante recebe alguma resposta? No legado o processamento termina com o erro em registro [CLM-0386, DEC-0022] e o trabalho é desfeito [DEC-0057]; a resposta é enviada antes da gravação do resumo e do detalhe, então uma falha na gravação pode ocorrer depois de o solicitante já ter recebido a decisão. Opções: (a) como no legado: sem resposta garantida, o solicitante trata a ausência de resposta; (b) responder recusa com código 05 e motivo 9000 sempre que possível; (c) só enviar a resposta depois de o resumo e o detalhe estarem gravados. **Recommendation:** (c) combinada com (b), para que nenhuma aprovação chegue ao solicitante sem registro. Affects AC-26, AC-27, AC-28, BR-15, UC-1.
- [ ] **Q-8** Os limites de operação do legado são requisitos do sistema novo? O legado processa no máximo 500 solicitações por ciclo [CLM-0351], espera até 5 segundos por uma nova solicitação [CLM-0352] e lê mensagens de até 500 posições [CLM-0440]. Opções: (a) são mecânica do legado e não entram como requisito; (b) preservar os três limites. **Recommendation:** (a), mantendo apenas uma definição do que fazer com solicitação maior que o tamanho aceito (rejeitar como inválida). Affects NFR-4, BR-14.
- [ ] **Q-9** Qual é o formato exato do valor aprovado na resposta? CLM-0366 indica 9 posições inteiras com supressão de zeros e 2 decimais; CLM-0468 indica 10 posições inteiras (a última sempre exibida) e 2 decimais. O valor zero sairia como ".00" no primeiro e "0.00" no segundo. Opções: (a) 10 posições inteiras, compatível com o valor de até 10 dígitos [CLM-0354]; (b) 9 posições inteiras. **Recommendation:** (a), confirmando com um sistema consumidor, porque o contrato deve ser preservado [CLM-0391]. Affects AC-4, NFR-2.
- [ ] **Q-10** O que acontece quando a conta já tem 100.000 detalhes [DEC-0075] e chega uma nova solicitação? Opções: (a) a solicitação é decidida, mas tratada como falha de gravação (erro crítico); (b) a solicitação é recusada com motivo 9000; (c) o limite não se aplica à autorização em tempo real. **Recommendation:** (c), deixando o controle de volume para o purge. Affects AC-17, AC-27.
- [ ] **Q-11** O detalhe gravado pela decisão em tempo real recebe também o status de registro A/R/H/C [DEC-0052], cuja lista oficial ainda está por definir [DEC-0023], além do código de resposta e do status de correspondência P/D? Opções: (a) não; grava só código de resposta e status de correspondência, como nas regras do legado [CLM-0380]; (b) sim, com um valor inicial a definir pelo negócio. **Recommendation:** (a), até existir a lista oficial. Affects AC-17, BR-12, ENT-4.
- [ ] **Q-12** O limite de crédito e o saldo de crédito gravados no detalhe [CLM-0379] são os da conta ou os do resumo, e o saldo é o de antes ou o de depois de somar a aprovação? Opções: (a) os valores usados na decisão (do resumo, se existe; da conta, se não), antes da atualização; (b) os valores do resumo depois da atualização. **Recommendation:** (a), porque mostram a base da decisão na auditoria. Affects AC-17, ENT-4.
- [ ] **Q-13** Qual é o tamanho máximo do valor da transação aceito e gravado no detalhe? CLM-0354 e a DEC-0027 tratam o valor com até 10 dígitos inteiros e 2 casas decimais; a DEC-0076 define o TRANSACTIONAMOUNT de PAUTDTL1 com 9 dígitos sem sinal, com o sinal dado por TRANSACTIONTYPE, um termo do domínio de totalização que a DEC-0009 tirou do escopo. Opções: (a) a DEC-0076 vale só para a totalização, e aqui o valor tem até 10 dígitos inteiros e 2 casas; (b) a DEC-0076 vale também para o detalhe desta funcionalidade, e valor acima do limite dela é rejeitado como inválido. **Recommendation:** (a), porque é o que a regra do legado desta decisão e a DEC-0027 descrevem. Affects AC-19, BR-14, ENT-1, ENT-4.
- [ ] **Q-14** Os registros de erro da recepção de solicitações do legado são requisitos do sistema novo? O legado grava erro crítico M001 "REQ MQ OPEN ERROR" quando não consegue abrir a fila de requisição [CLM-0419, CLM-0422], erro crítico M003 "FAILED TO READ REQUEST MQ" em falha de leitura da fila [CLM-0442], aviso M005 "FAILED TO CLOSE REQUEST MQ" em falha de fechamento [CLM-0491] e erro crítico I001 "IMS SCHD FAILED" [CLM-0426], ligado ao IMS, que será removido [DEC-0001]. Opções: (a) manter M001, M003 e M005 para falhas de abertura, leitura e fechamento da Fila MQ de requisição de autorização, e descartar I001; (b) nenhum deles é requisito, por serem mecânica do legado; (c) manter os quatro, com I001 para falha de acesso ao armazenamento das autorizações pendentes. **Recommendation:** (a), porque as três falhas de fila continuam possíveis no sistema novo e I001 perde o sentido sem o IMS. Affects BR-15, NFR-5, UC-1.
- [ ] **Q-15** O Registro de erro mantém os valores literais do legado: ID do programa COPAUA0C e ID da transação CP00 [CLM-0493], e as mensagens que citam o IMS (I002, I003, I004), mesmo com o IMS removido [DEC-0001]? Opções: (a) manter todos os literais, para quem já consulta o registro por esses valores; (b) manter só os códigos de localização e trocar a identificação e as mensagens pelas do sistema novo. **Recommendation:** (a), porque é o que as fontes descrevem; mudar exige saber quem consome o registro. Affects AC-26, AC-27, NFR-5, ENT-7.
