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
- **US-4** Como emissor do cartão, quero que solicitações com dados inválidos sejam rejeitadas com uma recusa, para que nenhuma decisão seja tomada sobre valores ou identificadores incorretos. [DEC-0027, DEC-0042, DEC-0044, DEC-0094]
- **US-5** Como equipe de operação, quero que avisos e falhas do processamento sejam registrados e que uma falha técnica não deixe registros parciais nem aprovação sem registro, para diagnosticar problemas e manter os dados consistentes. [CLM-0384, DEC-0057, DEC-0096]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado um cartão de 16 dígitos presente na referência cruzada e ligado a uma conta existente, cujo resumo de autorizações pendentes tem limite de crédito 5.000,00 e saldo de crédito 1.200,00 (crédito disponível 3.800,00), quando chega uma solicitação de 3.000,00 para esse cartão, então a resposta traz código de resposta 00, motivo 0000 e valor aprovado 3.000,00. [CLM-0360, CLM-0362, CLM-0435, CLM-0465]
- **AC-2** (US-1) Dado um cartão presente na referência cruzada, ligado a uma conta com limite de crédito 2.000,00 e saldo atual 500,00 (crédito disponível 1.500,00) e sem resumo de autorizações pendentes, quando chega uma solicitação de 1.000,00, então a resposta traz código 00, motivo 0000 e valor aprovado 1.000,00. [CLM-0361, CLM-0430, CLM-0464]
- **AC-3** (US-1) Dado um crédito disponível de 1.500,00, quando chega uma solicitação de exatamente 1.500,00, então a autorização é aprovada pelo valor total (só há recusa quando o valor excede o disponível). [CLM-0362]
- **AC-4** (US-1) Dado que uma solicitação foi decidida (aprovada ou recusada), quando a resposta é montada, então ela contém, nesta ordem e separados por vírgula: o número do cartão da solicitação, o ID da transação da solicitação, o código de autorização (igual à hora informada na solicitação), o código de resposta, o código do motivo e o valor aprovado; o valor aprovado segue o formato do contrato do legado, com 10 posições inteiras (zeros à esquerda suprimidos, a última posição inteira sempre exibida), ponto como separador decimal e 2 casas decimais: o valor zero sai como "0.00" e o valor 3.000,00 sai como "3000.00". [CLM-0366, CLM-0468, CLM-0469, CLM-0391, DEC-0098]
- **AC-5** (US-1) Dado que uma solicitação indica o destino da resposta e traz um identificador de correlação, quando a decisão é tomada, então a resposta é enviada ao destino indicado na própria solicitação, como mensagem de resposta, com o mesmo identificador de correlação da solicitação. [CLM-0400, CLM-0470, CLM-0471]
- **AC-6** (US-1) Dado que uma resposta foi enviada, quando ninguém a consome em 50 segundos, então ela expira e deixa de estar disponível; a resposta não é persistente. [CLM-0368, CLM-0472]
- **AC-7** (US-1) Dado um crédito disponível de 100,00, quando chega uma solicitação de 500,00 cujo tipo ou código de processamento indica crédito ou estorno, então ela é tratada como débito e comparada ao crédito disponível como qualquer outra (recusada, motivo 4100). [DEC-0021]
- **AC-8** (US-2) Dado um número de cartão que não existe na referência cruzada, quando chega uma solicitação para esse cartão, então a resposta traz código de resposta 05, motivo 3100 e valor aprovado 0. [CLM-0356, CLM-0432, CLM-0433]
- **AC-9** (US-2) Dado um cartão presente na referência cruzada cuja conta não é encontrada no cadastro de contas, exista ou não resumo de autorizações pendentes para essa conta, quando chega uma solicitação para esse cartão, então a resposta traz código 05, motivo 3100 e valor aprovado 0. [CLM-0357, CLM-0462, CLM-0466, DEC-0087]
- **AC-10** (US-2) Dado um resumo com limite de crédito 5.000,00 e saldo de crédito 4.900,00 (crédito disponível 100,00), quando chega uma solicitação de 100,01, então a resposta traz código 05, motivo 4100 e valor aprovado 0. [CLM-0429, CLM-0434, CLM-0463]
- **AC-11** (US-2) Dado que existe uma conta com limite de crédito 2.000,00 e saldo atual 1.900,00, sem resumo de autorizações pendentes, quando chega uma solicitação de 150,00, então a resposta traz código 05, motivo 4100 e valor aprovado 0. [CLM-0430, CLM-0434]
- **AC-12** (US-2) Dado um resumo com limite de crédito 5.000,00 e saldo de crédito 4.900,00, e a conta correspondente com limite de crédito 5.000,00 e saldo atual 0,00, quando chega uma solicitação de 500,00, então o crédito disponível considerado é o do resumo (100,00) e a autorização é recusada com motivo 4100. [CLM-0360, DEC-0018]
- **AC-13** (US-2) Dado que existe uma conta cujo status não é ativo e com crédito disponível suficiente, quando chega uma solicitação, então ela é aprovada; nenhuma resposta desta funcionalidade traz os motivos 4200, 4300, 5100 ou 5200. [CLM-0416, DEC-0003]
- **AC-14** (US-3) Dado um resumo existente com contagem de aprovadas 2, valor aprovado 800,00, saldo de crédito 1.200,00 e saldo de saque 50,00, quando uma solicitação de 300,00 é aprovada para a conta, então o resumo passa a ter contagem de aprovadas 3, valor aprovado 1.100,00, saldo de crédito 1.500,00 e saldo de saque 0, e a contagem e o valor de recusadas não mudam. [CLM-0372, CLM-0374, CLM-0478]
- **AC-15** (US-3) Dado que existe uma conta com limite de crédito 2.000,00 e limite de crédito de saque 400,00, sem resumo, quando uma solicitação de 1.000,00 é aprovada, então é criado um resumo com o ID da conta e o ID do cliente da referência cruzada, limite de crédito 2.000,00, limite de saque 400,00, contagem de aprovadas 1, valor aprovado 1.000,00, saldo de crédito 1.000,00, saldo de saque 0 e contagem e valor de recusadas zerados. [CLM-0371, CLM-0475, CLM-0476, CLM-0477, CLM-0478]
- **AC-16** (US-3) Dado um resumo existente com contagem de recusadas 1, valor recusado 200,00 e saldo de crédito 4.900,00, quando uma solicitação de 500,00 é recusada por fundos insuficientes, então o resumo passa a ter contagem de recusadas 2 e valor recusado 700,00, e o saldo de crédito, a contagem de aprovadas e o valor aprovado não mudam. [CLM-0373, CLM-0479]
- **AC-17** (US-3) Dada uma solicitação válida decidida para um cartão presente na referência cruzada e com conta existente, quando o registro é feito, então existe um novo detalhe de autorização pendente sob o resumo da mesma conta, com os dados da solicitação, o código de resposta, o motivo e o valor aprovado, a data e a hora originais informadas na solicitação, a data e a hora em que o sistema decidiu, e status de correspondência P se aprovada ou D se recusada; o limite de crédito e o saldo de crédito do detalhe são os usados na decisão, antes da atualização do resumo (os do resumo, se ele existia; o limite de crédito e o saldo atual da conta, se não existia): no caso de AC-14, o detalhe traz saldo de crédito 1.200,00, e não 1.500,00; o detalhe não recebe o status de registro A/R/H/C. [CLM-0376, CLM-0377, CLM-0378, CLM-0379, CLM-0380, CLM-0381, DEC-0087, DEC-0088, DEC-0089]
- **AC-18** (US-3) Dado um número de cartão que não existe na referência cruzada, quando a solicitação é recusada, então nenhum resumo é criado ou alterado e nenhum detalhe é registrado. [DEC-0019]
- **AC-31** (US-3) Dado um resumo existente com limite de crédito 5.000,00 e limite de saque 500,00, e a conta correspondente com limite de crédito 6.000,00 e limite de crédito de saque 800,00, quando uma solicitação para a conta é decidida e registrada, então o resumo passa a ter limite de crédito 6.000,00 e limite de saque 800,00. [CLM-0476, CLM-0477]
- **AC-32** (US-3) Dado um cartão presente na referência cruzada cuja conta não é encontrada, e um resumo existente para essa conta com contagem de recusadas 1 e valor recusado 200,00, quando a solicitação é recusada, então o resumo permanece com contagem de recusadas 1 e valor recusado 200,00, nenhum resumo é criado e nenhum detalhe é registrado. [DEC-0087]
- **AC-33** (US-3) Dada uma conta existente cujo resumo já tem 100.000 detalhes de autorização pendente, quando uma nova solicitação válida para a conta é decidida, então o resumo é atualizado e um novo detalhe é registrado como em AC-17, sem recusa nem erro por causa da quantidade de detalhes. [DEC-0086]
- **AC-19** (US-4) Dado que uma solicitação traz um valor da transação que não é numérico, está vazio, é negativo, tem mais de 10 dígitos inteiros ou tem mais de 2 casas decimais, quando ela é recebida, então ela não segue para a decisão, a resposta traz código de resposta 05, motivo 9000 e valor aprovado 0, nenhum detalhe é registrado e o resumo não muda (nem o saldo de crédito, nem os totais de aprovadas, nem os de recusadas); na resposta, o número do cartão, o ID da transação e o código de autorização saem como chegaram na solicitação, e o que falta sai vazio, mantendo a ordem dos seis campos e as vírgulas de AC-4; é gravado um registro de erro de nível aviso para a rejeição, cujo código de localização novo e cuja mensagem ainda estão por definir (Q-20). [DEC-0027, DEC-0042, DEC-0090, DEC-0094, DEC-0100, DEC-0101]
- **AC-20** (US-4) Dado que uma solicitação não tem ID da transação, quando ela é recebida, então ela é rejeitada da mesma forma que em AC-19 (código 05, motivo 9000, valor aprovado 0, sem detalhe, resumo inalterado e registro de erro de nível aviso), e na resposta o campo do ID da transação sai vazio, com as duas vírgulas que o delimitam mantidas. [DEC-0044, DEC-0094, DEC-0100, DEC-0101]
- **AC-21** (US-4) Dado que uma solicitação traz um ID da transação que repete o de uma solicitação anterior ou tem qualquer formato, quando ela é recebida, então ela é decidida normalmente; a estrutura e a unicidade do ID da transação não são verificadas. [DEC-0044]
- **AC-22** (US-4) Dado que uma solicitação tem valor da transação igual a zero, quando ela é recebida, então ela é rejeitada da mesma forma que em AC-19 (código 05, motivo 9000, valor aprovado 0, resumo inalterado e registro de erro de nível aviso) e nenhum detalhe de autorização pendente é registrado para ela. [DEC-0042, DEC-0094, DEC-0095, DEC-0101]
- **AC-34** (US-4) Dado que uma solicitação não tem data, não tem hora ou traz um número de cartão que não tem exatamente 16 dígitos, quando ela é recebida, então ela é rejeitada da mesma forma que em AC-19 (resumo inalterado e registro de erro de nível aviso incluídos); na resposta, o código de autorização sai vazio quando a hora está ausente, e o número do cartão sai como chegou, mesmo sem ter 16 dígitos (vazio, se ausente); da data e da hora só a presença é verificada, e o modo de entrada POS e os demais campos não são validados e são copiados como chegam. [DEC-0068, DEC-0093, DEC-0094, DEC-0100, DEC-0101]
- **AC-35** (US-4) Dado que uma solicitação tem mais de 500 posições, o tamanho aceito do contrato de entrada, quando ela é recebida, então ela é rejeitada da mesma forma que em AC-19 (código 05, motivo 9000, valor aprovado 0, sem detalhe, resumo inalterado e registro de erro de nível aviso), e na resposta os campos copiados da solicitação saem como chegaram, vazios quando faltam; uma solicitação de exatamente 500 posições não é rejeitada pelo tamanho. [DEC-0094, DEC-0097, DEC-0100, DEC-0101, DEC-0102]
- **AC-23** (US-5) Dado um cartão que não existe na referência cruzada, quando a solicitação é processada, então é gravado um registro de erro de nível aviso, com código de localização A001, mensagem "CARD NOT FOUND IN XREF" e o número do cartão como chave do evento. [CLM-0445, CLM-0385]
- **AC-24** (US-5) Dado um cartão presente na referência cruzada cuja conta não é encontrada, quando a solicitação é processada, então é gravado um registro de erro de nível aviso, com código de localização A002 e mensagem "ACCT NOT FOUND IN XREF"; a solicitação é recusada como em AC-9 e nada é gravado no resumo nem no detalhe, como em AC-32. [CLM-0449, DEC-0087]
- **AC-25** (US-5) Dado um cartão presente na referência cruzada, com conta existente e cliente não encontrado, quando a solicitação é processada, então é gravado um registro de erro de nível aviso, com código de localização A003 e mensagem "CUST NOT FOUND IN XREF", e o processamento continua com a avaliação do crédito disponível; a decisão e o motivo seguem as demais regras (aprovada com 0000 se há crédito disponível; recusada com 4100 se não há), e o cliente não encontrado nunca leva ao motivo 3100. [CLM-0358, CLM-0453, DEC-0085]
- **AC-26** (US-5) Dado que ocorre uma falha técnica (diferente de "não encontrado") na consulta da referência cruzada, da conta, do cliente ou do resumo, quando a solicitação é processada, então é gravado um registro de erro de nível crítico com o código de localização e a mensagem literais do legado correspondentes (C001 "FAILED TO READ XREF FILE", C002 "FAILED TO READ ACCT FILE", C003 "FAILED TO READ CUST FILE", I002 "IMS GET SUMMARY FAILED"), ID do programa COPAUA0C e ID da transação CP00; a solicitação não é aprovada, nenhum resumo ou detalhe é criado ou alterado, e o solicitante recebe uma resposta com código 05, motivo 9000 e valor aprovado 0. [CLM-0446, CLM-0450, CLM-0454, CLM-0457, CLM-0493, CLM-0495, DEC-0022, DEC-0092, DEC-0096]
- **AC-27** (US-5) Dado que uma solicitação foi decidida (aprovação ou recusa) e ocorre uma falha ao atualizar ou criar o resumo, ou ao registrar o detalhe, quando a solicitação é processada, então é gravado um registro de erro de nível crítico com a mensagem literal do legado (I003 "IMS UPDATE SUMRY FAILED" ou I004 "IMS INSERT DETL FAILED"), ID do programa COPAUA0C e ID da transação CP00; tudo o que a solicitação alterou é desfeito (não fica resumo atualizado sem detalhe nem detalhe sem resumo atualizado), e a resposta enviada ao solicitante traz código 05, motivo 9000 e valor aprovado 0, mesmo que a decisão tivesse sido aprovação: nenhuma resposta com código 00 é enviada sem que o resumo e o detalhe estejam gravados. [CLM-0482, CLM-0489, CLM-0493, DEC-0057, DEC-0092, DEC-0096]
- **AC-28** (US-5) Dado que ocorre uma falha ao enviar a resposta ao destino indicado, quando a solicitação é processada, então é gravado um registro de erro de nível crítico, com código de localização M004, mensagem "FAILED TO PUT ON REPLY MQ" e o número do cartão como chave do evento, e nenhuma outra resposta é tentada para a solicitação; o resumo e o detalhe gravados para essa solicitação são desfeitos (o resumo fica com os valores de antes da solicitação, ou não existe se foi criado por ela, e não existe detalhe dela), de modo que o resultado é o do legado: sem resposta, sem registro. [CLM-0474, DEC-0096, DEC-0103]
- **AC-29** (US-5) Dado que duas solicitações são processadas em sequência, quando a segunda falha (inclusive no envio da resposta) ou é recusada, então o resumo e o detalhe confirmados pela primeira permanecem inalterados: cada solicitação é confirmada como uma unidade própria, depois do envio da sua resposta. [CLM-0383, CLM-0437, DEC-0103]
- **AC-30** (US-5) Dado o resumo de uma conta bloqueado por outro processamento, quando uma solicitação para a mesma conta espera mais de 10 segundos pelo resumo, então a espera termina com erro, tratado como a falha técnica de AC-26 (registro de erro crítico, sem aprovação, sem registros parciais, resposta com código 05, motivo 9000 e valor aprovado 0). [DEC-0078, DEC-0096]
- **AC-36** (US-5) Dado que a Fila MQ de requisição de autorização não pode ser aberta, quando o sistema inicia a recepção de solicitações, então é gravado um registro de erro de nível crítico, de subsistema MQ, com código de localização M001, mensagem "REQ MQ OPEN ERROR" e os dois códigos de erro devolvidos pela fila, e a recepção de solicitações é encerrada. [CLM-0419, CLM-0422, DEC-0091]
- **AC-37** (US-5) Dado que a leitura de uma solicitação na Fila MQ de requisição de autorização falha por motivo diferente de "não há solicitação disponível", quando o sistema tenta receber a solicitação, então é gravado um registro de erro de nível crítico, com código de localização M003 e mensagem "FAILED TO READ REQUEST MQ"; a ausência de solicitação disponível não é erro e não gera registro de erro. [CLM-0441, CLM-0442, DEC-0091]
- **AC-38** (US-5) Dado que o fechamento da Fila MQ de requisição de autorização falha, quando o sistema encerra a recepção de solicitações, então é gravado um registro de erro de nível aviso, de subsistema MQ, com código de localização M005 e mensagem "FAILED TO CLOSE REQUEST MQ", e o resumo e o detalhe já confirmados das solicitações anteriores permanecem inalterados. [CLM-0491, DEC-0091]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** O cartão é validado pela referência cruzada, pesquisada pelo número do cartão de 16 dígitos; quando encontrado, ela fornece o ID do cliente (9 dígitos) e o ID da conta (11 dígitos). (AC-1, AC-2, AC-8) [CLM-0355, DEC-0043]
- **BR-2** Crédito disponível: se existe resumo de autorizações pendentes da conta, é o limite de crédito do resumo menos o saldo de crédito do resumo; se não existe resumo e a conta foi encontrada, é o limite de crédito da conta menos o saldo atual da conta. As duas fórmulas são mantidas como no legado. (AC-1, AC-2, AC-10, AC-11, AC-12) [CLM-0360, CLM-0361, DEC-0018]
- **BR-3** A autorização é recusada por fundos insuficientes quando o valor da transação excede o crédito disponível; caso contrário, é aprovada pelo valor total. Não há aprovação parcial. (AC-1, AC-2, AC-3, AC-10, AC-11) [CLM-0362]
- **BR-4** Código de resposta: 00 para aprovada e 05 para recusada. Valor aprovado: o valor total da transação se aprovada, zero se recusada. (AC-1, AC-8, AC-9, AC-10) [CLM-0363, CLM-0404, DEC-0017]
- **BR-5** Motivo: 0000 por padrão (aprovada); 3100 quando o cartão não é encontrado na referência cruzada ou a conta não é encontrada; 4100 para fundos insuficientes; 9000 para solicitação inválida e para falha técnica. O cliente não encontrado não altera o motivo. O motivo tem 4 dígitos. (AC-1, AC-8, AC-9, AC-10, AC-11, AC-19, AC-25, AC-26, AC-27) [CLM-0465, CLM-0433, CLM-0434, CLM-0364, DEC-0017, DEC-0085, DEC-0087, DEC-0094, DEC-0096]
- **BR-6** Os motivos 4200 (cartão inativo), 4300 (conta encerrada), 5100 (fraude de cartão) e 5200 (fraude de comerciante) não são avaliados nem emitidos nesta funcionalidade; o status da conta é lido, mas não entra na decisão. (AC-13) [DEC-0003, CLM-0416]
- **BR-7** Toda solicitação é tratada como débito, sem distinção por tipo de transação. (AC-7) [DEC-0021]
- **BR-8** Os dados do cliente não entram na decisão de autorização nem no motivo; a consulta do cliente é mantida, e a ausência do cliente gera apenas aviso quando a conta existe. (AC-25) [CLM-0396, CLM-0358, DEC-0085]
- **BR-9** O resumo e o detalhe só são gravados quando o cartão é encontrado na referência cruzada e a conta é encontrada; quando a conta não é encontrada, nada é gravado, mesmo que exista resumo para ela. (AC-17, AC-18, AC-32) [CLM-0370, DEC-0019, DEC-0087]
- **BR-10** Na gravação do resumo: se ele existe, é atualizado; se não existe, é criado zerado, com o ID da conta e o ID do cliente da referência cruzada. O limite de crédito do resumo recebe o limite de crédito da conta e o limite de saque recebe o limite de crédito de saque da conta. O saldo de saque do resumo é sempre zero. (AC-14, AC-15, AC-16, AC-31) [CLM-0371, CLM-0475, CLM-0476, CLM-0477, CLM-0374]
- **BR-11** Na aprovação, o resumo soma 1 à contagem de aprovadas e soma o valor aprovado ao valor aprovado total e ao saldo de crédito. Na recusa, soma 1 à contagem de recusadas e soma o valor da transação ao valor recusado total. (AC-14, AC-15, AC-16) [CLM-0372, CLM-0373, CLM-0408]
- **BR-12** Cada autorização decidida e registrada gera um detalhe sob o resumo da mesma conta, com status de correspondência P (aprovada) ou D (recusada). Os status E (expirado) e M (correspondido) existem, mas não são atribuídos por esta funcionalidade. O detalhe não recebe o status de registro A/R/H/C: só o código de resposta e o status de correspondência. (AC-17) [CLM-0380, CLM-0411, CLM-0550, DEC-0088]
- **BR-13** O código de autorização da resposta é a hora informada na solicitação. Na resposta de rejeição de uma solicitação inválida, o número do cartão, o ID da transação e o código de autorização saem como chegaram na solicitação, e o que falta sai vazio (o código de autorização sai vazio quando a hora está ausente), mantendo a ordem dos campos e as vírgulas da resposta. (AC-4, AC-19, AC-20, AC-34, AC-35) [CLM-0366, DEC-0100]
- **BR-14** Uma solicitação é válida quando: o valor da transação é numérico, maior que zero, com até 10 dígitos inteiros e até 2 casas decimais; o ID da transação, a data e a hora estão presentes; o número do cartão tem exatamente 16 dígitos; e ela não tem mais de 500 posições, o tamanho aceito do contrato de entrada. A estrutura e a unicidade do ID da transação não são verificadas; o modo de entrada POS e os demais campos não são validados e são copiados como chegam. A solicitação inválida não segue para a decisão e é respondida com código 05, motivo 9000 e valor aprovado 0, sem detalhe e sem mudança no resumo, e gera um registro de erro de nível aviso, com um código de localização novo e uma mensagem ainda por definir (Q-20). (AC-19, AC-20, AC-21, AC-22, AC-34, AC-35) [CLM-0354, DEC-0027, DEC-0042, DEC-0044, DEC-0068, DEC-0090, DEC-0093, DEC-0094, DEC-0095, DEC-0097, DEC-0101, DEC-0102]
- **BR-15** "Não encontrado" em uma consulta, a rejeição de uma solicitação inválida e a falha ao fechar a Fila MQ de requisição de autorização são avisos; qualquer outra falha de consulta, de gravação, de envio da resposta ou de abertura ou leitura da fila de requisição é erro crítico. Após um erro crítico, o único processamento adicional da solicitação é responder ao solicitante com código 05, motivo 9000 e valor aprovado 0, sempre que possível; não é possível quando a falha é o próprio envio da resposta ou quando não há solicitação recebida (abertura ou leitura da fila). Todo aviso ou erro crítico gera um registro de erro. (AC-19, AC-20, AC-22, AC-23, AC-24, AC-25, AC-26, AC-27, AC-28, AC-30, AC-34, AC-35, AC-36, AC-37, AC-38) [CLM-0359, CLM-0384, CLM-0495, DEC-0091, DEC-0096, DEC-0101]
- **BR-16** Cada solicitação é confirmada como uma unidade: resumo e detalhe são gravados juntos ou não são gravados; em falha de consulta, de gravação ou de envio da resposta, o trabalho da solicitação é desfeito. A resposta só é enviada depois de o resumo e o detalhe estarem gravados e antes de a unidade ser confirmada, de modo que nenhuma aprovação chega ao solicitante sem registro e nenhum registro permanece de uma solicitação cuja resposta não pôde ser enviada. (AC-27, AC-28, AC-29) [CLM-0383, DEC-0057, DEC-0096, DEC-0103]
- **BR-17** Os cálculos monetários usam decimal exato com duas casas, com arredondamento apenas na gravação. (AC-1, AC-10, AC-14) [DEC-0048]
- **BR-18** O limite de 100.000 detalhes por conta não se aplica à autorização em tempo real: a quantidade de detalhes de uma conta não impede nem altera a decisão e o registro; o controle de volume fica com o purge. (AC-33) [DEC-0075, DEC-0086]

## Non-functional requirements
- **NFR-1** [data] Valores monetários são decimais exatos com duas casas [DEC-0048]; os campos do resumo e do detalhe preservam o significado do legado, convertidos para tipos nativos, sem representação de mainframe [DEC-0016]; a hora da autorização do detalhe tem precisão de milissegundos e é hora do dia (hora, minuto, segundo, milissegundo), não um total de milissegundos [DEC-0024]. (AC-14, AC-15, AC-17)
- **NFR-2** [integration] O conteúdo e a ordem dos campos da resposta de autorização são um contrato de saída e são preservados para os sistemas consumidores [CLM-0391]; o valor aprovado da resposta tem 10 posições inteiras (zeros à esquerda suprimidos, a última sempre exibida), ponto decimal e 2 casas decimais, e o valor zero sai como "0.00" [CLM-0468, DEC-0098]. A confirmação desse formato com um sistema consumidor faz parte da decisão e está pendente: é uma verificação a fazer, não uma pergunta aberta, e inclui confirmar se as posições suprimidas ocupam espaço na resposta [DEC-0098]. A resposta é entregue de forma assíncrona no destino indicado pela solicitação, com o identificador de correlação dela [CLM-0400, CLM-0471]. A referência cruzada, a conta e o cliente pertencem à aplicação Account & Card Master Data e são apenas consultados, nunca mantidos aqui. (AC-4, AC-5, AC-6)
- **NFR-3** [security] O número do cartão e os demais dados de autorização são protegidos por criptografia em repouso e em trânsito [DEC-0051]; o acesso às operações segue o provedor de identidade corporativo, com perfis e permissões por operação [DEC-0080]. Testes e especificações não usam números de cartão reais. (AC-4, AC-17, AC-23, AC-28)
- **NFR-4** [performance] Os 50 segundos são a validade da resposta, não a meta de tempo de resposta [DEC-0099]; o tempo máximo de resposta e o percentual de solicitações dentro dele, que caracterizam "tempo real", compõem o nível de serviço: o tempo máximo de resposta de uma solicitação é de 1 minuto [DEC-0104], e o percentual de solicitações que devem ser respondidas dentro dele ainda não foi informado e segue pendente em Q-1. A consulta da referência cruzada não pode comprometer os níveis de latência do serviço [CLM-0398]. Várias solicitações podem ser processadas ao mesmo tempo [CLM-0420]; a espera por um resumo bloqueado é de no máximo 10 segundos [DEC-0078]. Os limites de operação do legado (no máximo 500 solicitações por ciclo, espera de 5 segundos por uma nova solicitação e leitura de até 500 posições) não são requisitos do sistema novo [DEC-0097]; o tamanho aceito de uma solicitação é de 500 posições, como regra do contrato de entrada e não como mecânica de leitura [DEC-0102]. (AC-30, AC-35)
- **NFR-5** [audit] Avisos e erros críticos ficam em um registro centralizado e estruturado, com data, hora, identificação do programa e da transação, código de localização, nível, subsistema, dois códigos de erro, mensagem e chave do evento [CLM-0384, CLM-0385, CLM-0401]. O registro mantém os valores literais do legado: ID do programa COPAUA0C, ID da transação CP00 e as mensagens que citam o IMS (I002, I003, I004) [CLM-0493, DEC-0092]. As falhas de abertura, leitura e fechamento da Fila MQ de requisição de autorização são registradas com M001, M003 e M005 [DEC-0091]. A rejeição de uma solicitação inválida é registrada como aviso, com um código de localização novo, que o legado não tem, e uma mensagem, ambos ainda por definir pelo negócio (Q-20) [DEC-0101]. (AC-19, AC-20, AC-22, AC-23, AC-24, AC-25, AC-26, AC-27, AC-28, AC-34, AC-35, AC-36, AC-37, AC-38)
- **NFR-6** [compatibility] Os códigos de resposta (00, 05) e os motivos de 4 dígitos são os do legado; a tabela de códigos das telas é apenas de exibição e não é usada aqui [DEC-0017]. (AC-1, AC-8, AC-10)

## Use cases
- **UC-1** Decidir uma solicitação de autorização de cartão (US-1, US-2, US-3, US-4, US-5) [CLM-0347, CLM-0348]
  - Actors: Processadores de pagamento, adquirentes e bandeiras (EXT-3), como solicitante; o sistema de autorização.
  - Preconditions: a solicitação indica o destino da resposta e um identificador de correlação; a aplicação Account & Card Master Data (EXT-4) está disponível.
  - Main flow:
    1. O solicitante entrega uma Solicitação de autorização (ENT-1) pela Fila MQ de requisição de autorização (EXT-1). [CLM-0413]
    2. O sistema recebe a solicitação, separa seus campos, converte o valor da transação para número e verifica se a solicitação é válida. [CLM-0438, DEC-0093]
    3. O sistema procura o número do cartão na Referência cruzada (ENT-6, EXT-4) e obtém o ID do cliente e o ID da conta. [CLM-0355]
    4. O sistema obtém a Conta (ENT-5) e o Cliente (ENT-8) em EXT-4. [CLM-0447, CLM-0451]
    5. O sistema procura o Resumo de autorizações pendentes (ENT-3) da conta. [CLM-0455]
    6. O sistema calcula o crédito disponível e o compara com o valor da transação. [CLM-0403]
    7. O sistema aprova: código de resposta 00, motivo 0000, valor aprovado igual ao valor da transação. [CLM-0464, CLM-0465]
    8. O sistema atualiza ou cria o Resumo (ENT-3) e registra o Detalhe de autorização pendente (ENT-4). [CLM-0370, DEC-0096]
    9. O sistema envia a Resposta de autorização (ENT-2) à Fila MQ de resposta de autorização (EXT-2), no destino indicado pela solicitação, só depois de o passo 8 estar concluído e antes da confirmação do passo 10. [CLM-0470, DEC-0096, DEC-0103]
    10. O sistema confirma o trabalho da solicitação como uma unidade, depois de a resposta ter sido enviada. [CLM-0383, DEC-0103]
  - Exception, from step 1: a Fila MQ de requisição de autorização não pode ser aberta; o sistema grava um erro crítico M001 "REQ MQ OPEN ERROR" e encerra a recepção de solicitações; não há solicitação a responder. [CLM-0419, CLM-0422, DEC-0091]
  - Exception, from step 2: a leitura da solicitação na fila falha por motivo diferente de "não há solicitação disponível"; o sistema grava um erro crítico M003 "FAILED TO READ REQUEST MQ"; não há solicitação a responder. [CLM-0442, DEC-0091]
  - Exception, from step 2: a solicitação é inválida (valor da transação inválido ou zero, ID da transação, data ou hora ausentes, número do cartão que não tem 16 dígitos, ou solicitação com mais de 500 posições); o sistema recusa com 05, motivo 9000 e valor aprovado 0, grava um aviso no Registro de erro (código de localização e mensagem ainda por definir, Q-20), não executa os passos 3 a 8, não altera o resumo, não registra detalhe e segue para o passo 9, com os campos copiados da solicitação como chegaram e vazios quando faltam. [DEC-0027, DEC-0044, DEC-0093, DEC-0094, DEC-0095, DEC-0097, DEC-0100, DEC-0101, DEC-0102]
  - Alternative, from step 3: o cartão não está na referência cruzada; o sistema grava um aviso, recusa com 05 e motivo 3100, não executa os passos 4 a 8 e segue para o passo 9. [CLM-0445, CLM-0433, DEC-0019]
  - Alternative, from step 4: a conta não é encontrada; o sistema grava um aviso, recusa com 05 e motivo 3100, não executa os passos 5 a 8, mesmo que exista resumo para a conta, e segue para o passo 9. [CLM-0449, CLM-0357, DEC-0087]
  - Alternative, from step 4: o cliente não é encontrado e a conta existe; o sistema grava um aviso e continua no passo 5; a decisão e o motivo seguem as demais regras. [CLM-0358, DEC-0085]
  - Alternative, from step 5: não há resumo para a conta; no passo 6 o crédito disponível é calculado com o limite de crédito e o saldo atual da conta, e no passo 8 o resumo é criado. [CLM-0361, CLM-0371]
  - Alternative, from step 6: o valor excede o crédito disponível; o sistema recusa com 05, motivo 4100 e valor aprovado 0; no passo 8 soma aos totais de recusadas e registra o detalhe, e segue para o passo 9. [CLM-0362, CLM-0434, CLM-0373]
  - Exception, from step 3: a consulta da referência cruzada falha por motivo técnico; o sistema grava um erro crítico, não aprova, não registra, não executa os passos 4 a 8 e responde pelo passo 9 com 05, motivo 9000 e valor aprovado 0. [CLM-0446, CLM-0495, DEC-0096]
  - Exception, from step 4: a consulta da conta ou do cliente falha por motivo técnico; mesmo tratamento do erro crítico, com a resposta 05 e motivo 9000. [CLM-0450, CLM-0454, DEC-0096]
  - Exception, from step 5: a consulta do resumo falha por motivo técnico ou o resumo fica bloqueado por mais de 10 segundos; mesmo tratamento do erro crítico, com a resposta 05 e motivo 9000. [CLM-0457, DEC-0078, DEC-0096]
  - Exception, from step 8: a gravação do resumo ou do detalhe falha; o sistema grava um erro crítico, desfaz o que a solicitação alterou e responde pelo passo 9 com 05, motivo 9000 e valor aprovado 0, mesmo que a decisão tivesse sido aprovação. [CLM-0482, CLM-0489, DEC-0057, DEC-0096]
  - Exception, from step 9: o envio da resposta falha; o sistema grava um erro crítico M004 com o número do cartão como chave do evento, não tenta outra resposta e desfaz o que o passo 8 gravou, em vez de confirmá-lo no passo 10: não fica resposta nem registro da solicitação. [CLM-0474, DEC-0096, DEC-0103]
  - Alternative, from step 10: ao encerrar a recepção de solicitações, o fechamento da Fila MQ de requisição de autorização falha; o sistema grava um aviso M005 "FAILED TO CLOSE REQUEST MQ", e o que já foi confirmado permanece. [CLM-0491, DEC-0091]
  - Postconditions: o solicitante tem uma resposta com a decisão, enviada só depois do registro e antes da confirmação da unidade, salvo quando o envio falha; quando a solicitação é válida e o cartão e a conta foram reconhecidos, o resumo da conta reflete a decisão e existe um detalhe da autorização; quando o cartão ou a conta não foram reconhecidos, nenhum resumo ou detalhe foi criado ou alterado; quando a solicitação é inválida, o resumo não mudou, não há detalhe e há um aviso no Registro de erro; quando o envio da resposta falhou, o solicitante não tem resposta e o resumo e o detalhe da solicitação foram desfeitos; avisos e falhas estão no Registro de erro (ENT-7). [DEC-0101, DEC-0103]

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
  - data: date, required [CLM-0353, DEC-0093]
  - hora: text, required [CLM-0353, DEC-0093]
  - número do cartão: text, required, personal data [CLM-0353, DEC-0093]
  - tipo de autorização: text, optional [CLM-0353]
  - validade do cartão: text, optional [CLM-0353]
  - tipo e origem da mensagem: text, optional [CLM-0353]
  - código de processamento: text, optional [CLM-0353]
  - valor da transação: decimal, required [CLM-0354, DEC-0027, DEC-0090]
  - MCC: text, optional [CLM-0353]
  - país adquirente: text, optional [CLM-0353]
  - modo de entrada POS: text, optional [CLM-0353]
  - dados do comerciante: text, optional [CLM-0353]
  - ID da transação: text, required [DEC-0044]
- **ENT-2** Resposta de autorização
  - Identity: none (ligada à solicitação pelo identificador de correlação) [CLM-0471]
  - número do cartão: text, optional, personal data [CLM-0366, DEC-0100]
  - ID da transação: text, optional [CLM-0366, DEC-0100]
  - código de autorização: text, optional [CLM-0366, DEC-0100]
  - código de resposta: enumeration, required, allowed: 00 | 05 [CLM-0363]
  - código do motivo: enumeration, required, allowed: 0000 | 3100 | 4100 | 4200 | 4300 | 5100 | 5200 | 9000 [CLM-0364, CLM-0465, DEC-0094, DEC-0096]
  - valor aprovado: decimal, required [CLM-0366, CLM-0468, DEC-0098]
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
  - valor da transação: decimal, required [CLM-0376, DEC-0090]
  - PAAUTHRESPCODE: enumeration, required, allowed: 00 | 05 [CLM-0280, CLM-0363]
  - código do motivo: text, required [CLM-0376]
  - PAAPPROVEDAMT: decimal, required [CLM-0404]
  - status de correspondência: enumeration, required, allowed: P | D | E | M [CLM-0380, CLM-0550]
  - limite de crédito: decimal, required [CLM-0379, DEC-0089]
  - saldo de crédito: decimal, required [CLM-0379, DEC-0089]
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
  - ID do programa: text, required [CLM-0385, CLM-0493, DEC-0092]
  - ID da transação: text, required [CLM-0385, CLM-0493, DEC-0092]
  - código de localização: text, required [CLM-0385]
  - nível: enumeration, required, allowed: aviso | crítico [CLM-0385, CLM-0384]
  - subsistema: text, required [CLM-0385]
  - códigos de erro: text, optional [CLM-0385]
  - mensagem: text, required [CLM-0385, DEC-0092]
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
- Status de registro A/R/H/C no detalhe gravado pela decisão em tempo real. [DEC-0088]
- Limite de 100.000 detalhes por conta e qualquer controle de volume de detalhes, que ficam com o purge. [DEC-0086]
- Limites de operação do legado: 500 solicitações por ciclo, espera de 5 segundos por uma nova solicitação e a mecânica de leitura do legado, de até 500 posições; o tamanho aceito de 500 posições por solicitação não está fora do escopo: é regra do contrato de entrada (BR-14, AC-35). [DEC-0097, DEC-0102]
- Registro de erro I001 "IMS SCHD FAILED". [DEC-0091]
- Validação do modo de entrada POS e dos demais campos da solicitação que não são o valor, o ID da transação, a data, a hora e o número do cartão. [DEC-0093]
- Limite de 9 dígitos do valor definido para a totalização (DEC-0076), que não vale para o valor da transação desta funcionalidade. [DEC-0090]

## Open questions
- [ ] **Q-1** Qual é o nível de serviço do legado para uma solicitação de autorização: o tempo máximo de resposta e o percentual de solicitações dentro dele? Nota: a pergunta pede dois números. Na primeira rodada foi escolhido que o negócio informa o nível de serviço do legado e que os 50 segundos são a validade da resposta [CLM-0472], não a meta de tempo de resposta [DEC-0099]. Na segunda rodada a resposta foi só "1 minuto" [DEC-0104]: o tempo máximo de resposta de 1 minuto já está em NFR-4, mas o percentual de solicitações dentro dele não foi informado, e por isso a pergunta continua aberta, só para o percentual. A confirmar na mesma resposta: 1 minuto é maior que os 50 segundos de validade da resposta (AC-6) e que a espera máxima de 10 segundos pelo resumo (AC-30); as três medidas são diferentes e não se contradizem (a validade conta a partir do envio da resposta), mas 1 minuto é um tempo longo para "tempo real", e a resposta não diz se ele foi medido no legado, do qual as fontes só mandam preservar os níveis de latência [CLM-0398], ou se é uma meta nova. Opções: (a) 1 minuto é o teto de todas as solicitações (percentual de 100%); (b) 1 minuto vale para um percentual menor, que o negócio escreve na resposta (por exemplo, "99%"); (c) o tempo máximo é revisto para um valor menor, e o negócio escreve na resposta o novo tempo e o percentual. **Recommendation:** (a), porque é a leitura direta da resposta já dada e torna NFR-4 verificável sem outro número; se o legado tem um nível de serviço medido mais apertado, a opção (c) é a que o preserva [CLM-0398]. Affects NFR-4.
- [x] **Q-2** Decision: opção (b): além do valor e do ID da transação, a data, a hora e o número do cartão de 16 dígitos são obrigatórios; o modo de entrada POS e os demais campos não são validados e são copiados como chegam. [DEC-0093]
- [x] **Q-3** Decision: opção (a): a solicitação inválida é respondida ao solicitante com código 05 e motivo 9000, sem gravar detalhe. [DEC-0094]
- [x] **Q-4** Decision: opção (b): a solicitação com valor zero é rejeitada como solicitação inválida. [DEC-0095]
- [x] **Q-5** Decision: opção (a): cliente não encontrado gera apenas aviso; a decisão e o motivo seguem as demais regras; a consulta do cliente e o aviso são mantidos. [DEC-0085]
- [x] **Q-6** Decision: opção (a): quando a conta não é encontrada, a solicitação é sempre recusada com motivo 3100 e não se grava resumo nem detalhe, mesmo que exista resumo. [DEC-0087]
- [x] **Q-7** Decision: opção (c) combinada com (b): a resposta só é enviada depois de o resumo e o detalhe estarem gravados e, em falha técnica, o solicitante recebe recusa com código 05 e motivo 9000 sempre que possível. [DEC-0096]
- [x] **Q-8** Decision: opção (a): os limites de operação do legado não são requisitos; fica só a definição de que a solicitação maior que o tamanho aceito é rejeitada como inválida. [DEC-0097]
- [x] **Q-9** Decision: opção (a): o valor aprovado da resposta tem 10 posições inteiras e 2 decimais, e o zero sai como "0.00"; o formato deve ser confirmado com um sistema consumidor. [DEC-0098]
- [x] **Q-10** Decision: opção (c): o limite de 100.000 detalhes por conta não se aplica à autorização em tempo real; o controle de volume fica com o purge. [DEC-0086]
- [x] **Q-11** Decision: opção (a): o detalhe não recebe o status de registro A/R/H/C; grava só o código de resposta e o status de correspondência, até existir a lista oficial. [DEC-0088]
- [x] **Q-12** Decision: opção (a): o limite de crédito e o saldo de crédito do detalhe são os usados na decisão (do resumo, se existe; da conta, se não), antes da atualização. [DEC-0089]
- [x] **Q-13** Decision: opção (a): a DEC-0076 vale só para a totalização; aqui o valor da transação tem até 10 dígitos inteiros e 2 casas decimais. [DEC-0090]
- [x] **Q-14** Decision: opção (a): manter M001, M003 e M005 para falhas de abertura, leitura e fechamento da Fila MQ de requisição de autorização, e descartar I001. [DEC-0091]
- [x] **Q-15** Decision: opção (a): o Registro de erro mantém todos os literais do legado: ID do programa COPAUA0C, ID da transação CP00 e as mensagens que citam o IMS (I002, I003, I004). [DEC-0092]
- [x] **Q-16** Decision: opção (a): o tamanho aceito de uma solicitação é de 500 posições, como tamanho aceito do contrato de entrada e não como mecânica de leitura; a solicitação com mais de 500 posições é rejeitada como inválida. [DEC-0102]
- [x] **Q-17** Decision: opção (a): na resposta de rejeição de uma solicitação inválida, os campos copiados da solicitação saem como chegaram, e o que falta sai vazio, mantendo a ordem e as vírgulas da resposta. [DEC-0100]
- [x] **Q-18** Decision: opção (b): a solicitação inválida rejeitada não muda o resumo, e é gravado um registro de erro de nível aviso com um código de localização novo, a definir pelo negócio. [DEC-0101]
- [x] **Q-19** Decision: opção (a): quando o envio da resposta falha, o resumo e o detalhe da solicitação são desfeitos; a resposta é enviada antes da confirmação da unidade, e o resultado é o do legado (sem resposta, sem registro). [DEC-0103]
- [ ] **Q-20** Qual é o código de localização e qual é a mensagem literal do registro de erro de nível aviso gravado quando uma solicitação inválida é rejeitada? A DEC-0101 decide que o aviso existe, com um código de localização novo, a definir pelo negócio; o legado não tem código nem mensagem para esse caso, e a decisão também não diz o subsistema nem a chave do evento desse registro. Opções: (a) um único código e uma única mensagem para toda solicitação inválida, no padrão dos avisos do legado [CLM-0445]: código A004 (o seguinte a A001, A002 e A003, e que não aparece nas fontes aceitas), mensagem "INVALID AUTH REQUEST", o mesmo subsistema dos avisos A001 a A003 e, na chave do evento, o número do cartão como chegou; esses valores são uma proposta desta spec e não vêm de nenhuma fonte; (b) um único código e uma única mensagem, com outros valores, que o negócio escreve na resposta; (c) um código e uma mensagem para cada causa de rejeição (valor inválido ou zero, ID da transação ausente, data ou hora ausente, número do cartão sem 16 dígitos, mais de 500 posições), que o negócio escreve na resposta. **Recommendation:** (a), porque um único aviso basta para a equipe de operação localizar as rejeições e segue o padrão dos avisos que já existem; até a resposta, os critérios só exigem que o aviso seja gravado, sem fixar código, mensagem, subsistema nem chave do evento. Affects AC-19, AC-20, AC-22, AC-34, AC-35, BR-14, BR-15, NFR-5, UC-1.
