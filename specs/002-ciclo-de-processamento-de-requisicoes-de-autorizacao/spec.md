# Spec: Ciclo de processamento das solicitações de autorização

- **Feature:** 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
- **Source:** `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/request.md` (pedido de negócio, que completa a funcionalidade entregue `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/spec.md`) e regras do legado Card Authorization (IMS/DB2/MQ) em `context.md`
- **Date:** 2026-12-03
- **Format:** spec-3

## Problem
A funcionalidade 001 decide cada solicitação de autorização (validação, decisão, registro no resumo e no detalhe, resposta e registro de erro). Falta definir o ciclo de processamento em que essas solicitações são recebidas, como no legado: o programa é iniciado por um gatilho que identifica a fila de requisição [CLM-0399, CLM-0417], obtém o acesso ao banco de autorizações [CLM-0423], recebe as solicitações em lotes de até 500 por ciclo, esperando até 5 segundos por cada uma [CLM-0351, CLM-0352], devolve cada resposta na fila de resposta [CLM-0367] e, ao terminar, fecha a fila e encerra o acesso [CLM-0382]. Hoje o sistema novo lê continuamente de uma fila fixa, sem limite por ciclo, sem obter nem encerrar o acesso ao banco de autorizações por ciclo, e sem registrar a falha desse acesso. Esta funcionalidade dá ao processamento um início, um fim e um volume conhecidos, e registra como erro crítico as falhas de obtenção do acesso e de envio da resposta [CLM-0369, CLM-0426].

## Users and goals
- **Processadores de pagamento, adquirentes e bandeiras** (sistemas solicitantes): querem que toda solicitação deixada na fila seja recebida e respondida na fila de resposta indicada por ela.
- **Equipe de operação**: quer que cada ciclo tenha volume limitado e termine sozinho quando a fila se esvazia ou quando a leitura da fila falha seguidamente, que os recursos do ciclo (fila e acesso ao banco de autorizações) sejam liberados ao final e que as falhas de início do ciclo e de envio da resposta fiquem no Registro de erro como erro crítico.

As regras de decisão, de validação, de registro, de formato da resposta e os códigos do Registro de erro da spec 001 valem sem mudança; esta spec as referencia, não as repete. Esta spec muda a 001 em três pontos decididos: adota o limite de 500 solicitações por ciclo e a espera de 5 segundos como requisitos, substituindo nesse ponto a DEC-0097 da 001 [DEC-0116]; reintroduz o I001 para a falha ao obter o acesso ao banco de autorizações, revertendo nesse ponto a DEC-0091 da 001 [DEC-0114]; e acrescenta o aviso I005 "IMS TERM FAILED" para a falha ao encerrar esse acesso [DEC-0113, DEC-0119]. Acrescenta também o fim do ciclo depois de um número de falhas de leitura seguidas, parâmetro de negócio cujo valor está em Q-10 [DEC-0120].

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como sistema solicitante, quero que as solicitações deixadas na Fila MQ de requisição de autorização sejam recebidas em ciclos e que cada uma receba sua resposta na fila de resposta indicada por ela, para concluir a transação do portador. [CLM-0351, CLM-0367, DEC-0115]
- **US-2** Como equipe de operação, quero que cada ciclo processe no máximo 500 solicitações e termine quando nenhuma solicitação chegar em até 5 segundos ou quando a leitura da fila falhar um número de vezes seguidas definido pelo negócio, para que o volume de cada ciclo seja conhecido e o ciclo não fique preso a uma fila vazia ou que não pode ser lida. [CLM-0351, CLM-0352, CLM-0441, DEC-0116, DEC-0120]
- **US-3** Como equipe de operação, quero que o ciclo, ao iniciar, identifique a fila de requisição pelo gatilho e obtenha o acesso ao banco de autorizações, e que, ao terminar, feche a fila e encerre o acesso, para que nenhum recurso fique preso entre ciclos. [CLM-0382, CLM-0417, CLM-0423, DEC-0114]
- **US-4** Como equipe de operação, quero que a falha ao obter o acesso ao banco de autorizações e a falha ao enviar uma resposta sejam registradas como erro crítico no Registro de erro, para diagnosticar o que impediu o processamento. [CLM-0369, CLM-0426, DEC-0114]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado um ciclo iniciado com 3 solicitações válidas na fila de requisição, quando o ciclo as processa, então cada uma é decidida e registrada conforme a spec 001 e recebe uma resposta, e elas são processadas uma de cada vez: a solicitação seguinte só é lida depois de a anterior ter sua resposta enviada e seu trabalho confirmado como uma unidade própria. [CLM-0383, CLM-0437, CLM-0473]
- **AC-2** (US-1) Dado um ciclo com duas solicitações que indicam destinos de resposta diferentes, quando o ciclo as processa, então a resposta de cada uma vai ao destino indicado por ela, com o identificador de correlação dela, como em 001 AC-5. [CLM-0367, CLM-0470, CLM-0471]
- **AC-3** (US-2) Dado que há 600 solicitações na fila de requisição quando o ciclo inicia, quando o ciclo processa, então ele lê e processa exatamente 500, não lê a 501ª, fecha a fila e encerra o acesso ao banco de autorizações; as 100 restantes não são lidas nem respondidas por este ciclo e, como ainda há solicitações na fila ao fim dele, um novo ciclo é iniciado e as processa. [CLM-0351, CLM-0402, CLM-0436, CLM-0382, DEC-0115, DEC-0116, DEC-0118]
- **AC-4** (US-2) Dado um ciclo que já processou 120 solicitações e uma fila que ficou vazia, quando a leitura seguinte espera 5 segundos sem que chegue solicitação, então o ciclo termina (fecha a fila e encerra o acesso ao banco de autorizações) e nenhum registro de erro é gravado pela falta de solicitação. [CLM-0352, CLM-0439, CLM-0441, CLM-0382, DEC-0116]
- **AC-5** (US-2) Dado um ciclo esperando por uma solicitação com a fila vazia, quando uma solicitação chega 4 segundos depois do início da espera, então ela é lida e processada no mesmo ciclo, e a leitura seguinte volta a esperar até 5 segundos. [CLM-0352, CLM-0418, DEC-0116]
- **AC-6** (US-2) Dado um ciclo iniciado cuja fila de requisição está vazia quando ele vai ler a primeira solicitação (por exemplo, porque outro ciclo já leu as solicitações que chegaram), quando 5 segundos passam sem que chegue solicitação, então o ciclo termina sem processar nenhuma solicitação, fecha a fila, encerra o acesso ao banco de autorizações e não grava registro de erro. [CLM-0441, CLM-0382, DEC-0116]
- **AC-7** (US-2) Dado dois ciclos em andamento ao mesmo tempo na mesma fila de requisição, que tem 800 solicitações, quando os dois processam, então cada solicitação é lida por um único ciclo e respondida uma única vez, e nenhum dos dois ciclos processa mais de 500 solicitações. [CLM-0420, CLM-0351, DEC-0116]
- **AC-8** (US-3) Dado que chegaram solicitações à fila de requisição e o gatilho dessa chegada identifica a fila de onde ler, quando o ciclo inicia, então ele obtém a identificação da fila e os dados de gatilho, não faz outro uso dos dados de gatilho e lê as solicitações da fila identificada pelo gatilho, e não de uma fila fixa. [CLM-0399, CLM-0417, DEC-0115, DEC-0117]
- **AC-9** (US-3) Dado que a fila de requisição foi aberta no início do ciclo, quando o ciclo obtém o acesso ao banco de autorizações com sucesso, então só depois disso a primeira solicitação é lida. [CLM-0421, CLM-0423, CLM-0425, DEC-0114]
- **AC-10** (US-3) Dado que o acesso ao banco de autorizações já consta como obtido quando o ciclo tenta obtê-lo, quando o ciclo inicia, então ele encerra esse acesso e o obtém de novo uma única vez e, se a nova obtenção tem sucesso, segue para a leitura das solicitações sem registro de erro. [CLM-0424, CLM-0425, DEC-0114]
- **AC-11** (US-3) Dado um ciclo que obteve o acesso ao banco de autorizações e terminou, pelo limite de 500, pela falta de solicitação em 5 segundos ou pelas falhas de leitura seguidas de AC-21, quando ele termina, então a fila de requisição é fechada e o acesso ao banco de autorizações é encerrado (a falha desse encerramento segue AC-20), e o resumo, o detalhe e as respostas das solicitações já confirmadas no ciclo permanecem inalterados. [CLM-0382, CLM-0490, DEC-0113, DEC-0120]
- **AC-12** (US-3) Dado que o fechamento da fila de requisição falha ao fim do ciclo, quando o ciclo termina, então é gravado o aviso M005 "FAILED TO CLOSE REQUEST MQ" como em 001 AC-38, e o acesso ao banco de autorizações ainda é encerrado. [CLM-0491]
- **AC-13** (US-3) Dado que a fila de requisição identificada pelo gatilho não pode ser aberta, quando o ciclo inicia, então é gravado o erro crítico M001 "REQ MQ OPEN ERROR" como em 001 AC-36, o ciclo não tenta obter o acesso ao banco de autorizações, não lê nenhuma solicitação e termina. [CLM-0419, CLM-0494]
- **AC-14** (US-4) Dado que a obtenção do acesso ao banco de autorizações falha (inclusive na nova tentativa de AC-10), quando o ciclo inicia, então é gravado um registro de erro de nível crítico, de subsistema IMS, com código de localização I001, mensagem "IMS SCHD FAILED", o código de retorno da falha nos códigos de erro, ID do programa COPAUA0C e ID da transação CP00; nenhuma solicitação é lida, a fila de requisição é fechada, não há tentativa de encerrar um acesso que não foi obtido e o ciclo termina. [CLM-0426, CLM-0490, CLM-0493, CLM-0494, CLM-0495, DEC-0114]
- **AC-15** (US-4) Dado um ciclo que já confirmou 9 solicitações e tem mais solicitações na fila, quando o envio da resposta da 10ª falha, então é gravado o erro crítico M004 "FAILED TO PUT ON REPLY MQ", com o número do cartão como chave do evento, e o trabalho da 10ª é desfeito sem nova tentativa de resposta, como em 001 AC-28; as 9 primeiras permanecem confirmadas, com suas respostas já enviadas; o ciclo não termina: ele lê e processa a 11ª solicitação, e a 10ª conta para o limite de 500. [CLM-0369, CLM-0474, CLM-0383, DEC-0112, DEC-0118]
- **AC-16** (US-1) Dado que nenhum ciclo está em andamento e a fila de requisição está vazia, quando uma solicitação chega à fila, então um ciclo é iniciado por essa chegada e a lê e responde; enquanto a fila permanece vazia e nenhuma solicitação chega, nenhum ciclo é iniciado. [CLM-0350, CLM-0399, DEC-0115]
- **AC-17** (US-2) Dado que há 600 solicitações na fila de requisição quando o ciclo inicia e que, entre as 500 primeiras, uma é aprovada, uma é recusada, uma é inválida e rejeitada, uma tem falha de consulta (C001) e uma tem falha de envio da resposta (M004), quando o ciclo processa, então todas essas contam para o limite: o ciclo lê exatamente 500 solicitações, não lê a 501ª e termina. [CLM-0436, DEC-0112, DEC-0118]
- **AC-18** (US-2) Dado um ciclo que já leu 499 solicitações e uma fila com mais solicitações, quando a leitura seguinte falha por motivo diferente da falta de solicitação, sem trazer solicitação, e a leitura depois dela traz uma solicitação, então é gravado o erro crítico M003 "FAILED TO READ REQUEST MQ" como em 001 AC-37, essa falha isolada não conta para o limite nem termina o ciclo, e o ciclo lê e processa mais uma solicitação, a 500ª, antes de terminar pelo limite. [CLM-0442, DEC-0112, DEC-0118, DEC-0120]
- **AC-19** (US-3) Dado um gatilho que não identifica a fila de requisição, quando o ciclo inicia, então ele é tratado como falha de abertura da fila: é gravado o erro crítico M001 "REQ MQ OPEN ERROR" como em AC-13, o ciclo não tenta obter o acesso ao banco de autorizações, não lê nenhuma solicitação e termina. [DEC-0117]
- **AC-20** (US-3) Dado um ciclo que confirmou 30 solicitações e terminou, quando o encerramento do acesso ao banco de autorizações falha, então é gravado no Registro de erro um registro de nível aviso, de subsistema IMS, com código de localização I005, mensagem "IMS TERM FAILED", ID do programa COPAUA0C e ID da transação CP00; o resumo, o detalhe e as respostas das 30 solicitações permanecem inalterados, e o ciclo termina. [DEC-0113, DEC-0119]
- **AC-21** (US-2) Dado um ciclo que já confirmou 40 solicitações e uma fila com mais solicitações, quando as leituras seguintes falham por motivo diferente da falta de solicitação, sem trazer solicitação, tantas vezes seguidas quanto o número de falhas de leitura seguidas definido pelo negócio (BR-11, valor em Q-10), então cada uma dessas falhas grava o erro crítico M003 "FAILED TO READ REQUEST MQ" como em 001 AC-37, nenhuma delas conta para o limite de 500, o ciclo não faz nova leitura e termina: fecha a fila de requisição e encerra o acesso ao banco de autorizações como em AC-11; as solicitações não lidas permanecem na fila, e o resumo, o detalhe e as respostas das 40 solicitações já confirmadas permanecem inalterados. [CLM-0442, CLM-0382, DEC-0112, DEC-0118, DEC-0120]
- **AC-22** (US-2) Dado um ciclo cujas últimas leituras falharam, sem trazer solicitação, uma vez a menos que o número de falhas de leitura seguidas definido pelo negócio, quando a leitura seguinte traz uma solicitação, então ela é processada, a contagem de falhas seguidas volta a zero e o ciclo só termina por falhas de leitura se, depois dessa leitura, as leituras falharem de novo o número completo de vezes seguidas.

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** Um ciclo é a sequência de solicitações lidas da fila de requisição entre o início do ciclo e o seu término; cada ciclo lê no máximo 500 solicitações e continua lendo enquanto há solicitação disponível e o limite não foi atingido. Conta para o limite toda solicitação lida da fila, qualquer que seja o resultado (aprovada, recusada, inválida rejeitada, falha técnica ou falha de envio da resposta); uma leitura que falha sem trazer solicitação não conta. (AC-3, AC-7, AC-15, AC-17, AC-18) [CLM-0351, CLM-0402, CLM-0427, CLM-0436, DEC-0116, DEC-0118]
- **BR-2** Cada leitura espera até 5 segundos por uma solicitação; se nenhuma chega nesse prazo, não há mais solicitação disponível e o ciclo termina; a falta de solicitação não é erro e não gera registro de erro. (AC-4, AC-5, AC-6) [CLM-0352, CLM-0418, CLM-0439, CLM-0441, DEC-0116]
- **BR-3** O ciclo termina quando atinge o limite de 500, quando nenhuma solicitação chega em 5 segundos, quando as leituras falham (M003) o número de vezes seguidas definido pelo negócio (BR-11), quando a fila de requisição não abre (inclusive quando o gatilho não a identifica) ou quando o acesso ao banco de autorizações não é obtido. Os demais erros críticos durante o ciclo (falha de leitura M003 isolada, de consulta C001 a C003 ou I002, de gravação I003 ou I004 e de envio da resposta M004) não terminam o ciclo: ele segue com a solicitação seguinte; nada já confirmado é desfeito e nenhuma solicitação não lida se perde. Ao terminar, o ciclo fecha a fila de requisição, se ela foi aberta, e encerra o acesso ao banco de autorizações, se ele foi obtido; se o encerramento do acesso falha, é gravado no Registro de erro o aviso I005 "IMS TERM FAILED", nível aviso, subsistema IMS, e o trabalho já confirmado permanece. As solicitações não lidas permanecem na fila. (AC-3, AC-4, AC-6, AC-11, AC-12, AC-13, AC-14, AC-15, AC-18, AC-19, AC-20, AC-21) [CLM-0382, CLM-0490, CLM-0494, DEC-0112, DEC-0113, DEC-0117, DEC-0119, DEC-0120]
- **BR-4** Dentro de um ciclo, as solicitações são processadas uma de cada vez, e cada uma é confirmada como uma unidade própria depois do envio da sua resposta e antes da leitura da seguinte. (AC-1, AC-11, AC-15) [CLM-0383, CLM-0437]
- **BR-5** O processamento de cada solicitação é o da spec 001, sem mudança: formato da solicitação e da resposta, validação (inclusive o tamanho aceito de 500 posições, critério de aceitação 35 da spec 001), decisão, registro no resumo e no detalhe, envio da resposta ao destino indicado pela solicitação e registros de erro A001 a A004, C001 a C003, I002 a I004, M001, M003, M004 e M005. A decisão começa como aprovação e passa a recusa por fundos insuficientes ou por cartão ou conta não encontrados; a falta apenas do resumo não recusa, porque o crédito disponível é então calculado pela conta, como decidido para a 001. Aos códigos da 001 esta spec acrescenta o I001 (BR-8) e o aviso I005 "IMS TERM FAILED" de falha no encerramento do acesso ao banco de autorizações (BR-3), ambos do ciclo e não do processamento de cada solicitação. (AC-1, AC-2, AC-14, AC-20) [CLM-0389, CLM-0390, CLM-0407, CLM-0428, CLM-0431, CLM-0440, DEC-0018, DEC-0113, DEC-0114, DEC-0119]
- **BR-6** A fila de requisição lida por um ciclo é a identificada pelo gatilho que o iniciou; o ciclo também obtém os dados de gatilho, sem outro uso. Um gatilho que não identifica a fila de requisição é tratado como falha de abertura da fila (M001). (AC-8, AC-19) [CLM-0399, CLM-0417, DEC-0117]
- **BR-7** O acesso ao banco de autorizações é obtido no início de cada ciclo, depois da abertura da fila de requisição e antes da primeira leitura, é mantido durante o ciclo e é encerrado no fim do ciclo. Se o acesso já consta como obtido, o ciclo o encerra e o obtém de novo uma única vez. (AC-9, AC-10, AC-11, AC-13, AC-14, AC-20) [CLM-0423, CLM-0424, CLM-0425, CLM-0490, DEC-0114]
- **BR-8** São erros críticos do ciclo, gravados no Registro de erro: a falha ao obter o acesso ao banco de autorizações (I001 "IMS SCHD FAILED", subsistema IMS, com o código de retorno, com os literais do legado, como a 001 manteve os de I002 a I004) e a falha ao enviar uma resposta (M004 "FAILED TO PUT ON REPLY MQ", subsistema MQ, chave do evento igual ao número do cartão, como na 001). (AC-14, AC-15) [CLM-0369, CLM-0426, CLM-0474, CLM-0384, DEC-0114]
- **BR-9** Vários ciclos podem estar em andamento ao mesmo tempo, lendo da mesma fila de requisição; cada solicitação é lida por um só ciclo, e o limite de 500 vale para cada ciclo. (AC-7) [CLM-0420, DEC-0116]
- **BR-10** Um ciclo é iniciado pela chegada de solicitações à fila de requisição, por meio do gatilho dessa fila; sempre que, ao fim de um ciclo, ainda há solicitações na fila, um novo ciclo é iniciado. Sem solicitação na fila, nenhum ciclo é iniciado. (AC-3, AC-8, AC-16) [CLM-0350, CLM-0399, DEC-0115]
- **BR-11** O número de falhas de leitura (M003) seguidas que termina o ciclo é um parâmetro de negócio, cujo valor está em aberto (Q-10). Cada falha de leitura grava M003; uma falha de leitura isolada, abaixo desse número, não termina o ciclo e nenhuma falha de leitura conta para o limite de 500. (AC-18, AC-21) [DEC-0112, DEC-0118, DEC-0120]
- **BR-12** A contagem de falhas de leitura seguidas começa em zero no início de cada ciclo e volta a zero a cada leitura que traz uma solicitação; a espera de 5 segundos sem solicitação não é falha de leitura e termina o ciclo pela BR-2. (AC-22)

## Non-functional requirements
- **NFR-1** [data] O ciclo não guarda dados próprios: o que ele grava se limita aos registros do Registro de erro (ENT-2); o resumo e o detalhe de cada solicitação seguem 001 NFR-1. As solicitações não lidas ao fim de um ciclo permanecem na fila, sem perda. (AC-3, AC-14, AC-15, AC-20, AC-21)
- **NFR-2** [integration] O ciclo troca dados apenas com a Fila MQ de requisição de autorização (EXT-1), de onde recebe o gatilho e as solicitações, com a Fila MQ de resposta de autorização (EXT-2), no destino indicado por cada solicitação, com o banco de autorizações do próprio sistema e com o Registro de erro [CLM-0387, DEC-0001]; o contrato da resposta segue preservado como em 001 NFR-2 [CLM-0390, CLM-0391]. (AC-2, AC-8, AC-9)
- **NFR-3** [security] O número do cartão das solicitações e das respostas, e a chave do evento dos registros de erro, são protegidos por criptografia em repouso e em trânsito [DEC-0051]; o acesso às operações segue o provedor de identidade corporativo [DEC-0080]. Testes e especificações não usam números de cartão reais. (AC-14, AC-15)
- **NFR-4** [performance] Cada ciclo processa no máximo 500 solicitações e cada leitura espera até 5 segundos por uma solicitação [CLM-0351, CLM-0352, CLM-0418]; os dois limites são requisitos do sistema novo, adotados pela DEC-0116, que substitui nesse ponto a DEC-0097 da spec 001; o tamanho aceito de 500 posições, definido na spec 001, não muda. O nível de serviço da 001 (95% das solicitações respondidas em até 1 minuto) continua valendo. (AC-3, AC-4, AC-5, AC-6, AC-7, AC-17) [DEC-0116]
- **NFR-5** [audit] O registro de I001 e o aviso I005 "IMS TERM FAILED" de falha no encerramento do acesso ao banco de autorizações têm os mesmos campos dos demais registros de erro: data, hora, ID do programa COPAUA0C, ID da transação CP00, código de localização, nível, subsistema, dois códigos de erro, mensagem e chave do evento, no mesmo registro centralizado da 001 [CLM-0384, CLM-0385, CLM-0401, CLM-0492, CLM-0493]. (AC-14, AC-15, AC-20) [DEC-0113, DEC-0114, DEC-0119]

## Use cases
- **UC-1** Executar um ciclo de processamento das solicitações de autorização (US-1, US-2, US-3, US-4) [CLM-0350, CLM-0351, DEC-0115]
  - Actors: Fila MQ de requisição de autorização (EXT-1), que entrega o gatilho e as solicitações; o sistema de autorização; Fila MQ de resposta de autorização (EXT-2); Processadores de pagamento, adquirentes e bandeiras (EXT-3), como solicitantes.
  - Preconditions: chegaram solicitações à fila de requisição, ou, ao fim de um ciclo anterior, ainda havia solicitações nela. [DEC-0115]
  - Main flow:
    1. A chegada de solicitações à fila de requisição gera um gatilho, que inicia o ciclo; o sistema obtém dele a identificação da fila de requisição e os dados de gatilho (ENT-1), sem outro uso dos dados de gatilho. [CLM-0399, CLM-0417, DEC-0115, DEC-0117]
    2. O sistema abre a Fila MQ de requisição de autorização (EXT-1) identificada pelo gatilho. [CLM-0421]
    3. O sistema obtém o acesso ao banco de autorizações. [CLM-0423, CLM-0425, DEC-0114]
    4. O sistema espera até 5 segundos e lê uma Solicitação de autorização (ENT-3); toda solicitação lida conta para o limite de 500. [CLM-0352, CLM-0439, DEC-0116, DEC-0118]
    5. O sistema processa a solicitação como no UC-1 da spec 001: valida, decide, registra no resumo e no detalhe, envia a Resposta de autorização (ENT-4) à Fila MQ de resposta de autorização (EXT-2) indicada pela solicitação e confirma o trabalho da solicitação como uma unidade. [CLM-0367, CLM-0383, CLM-0437]
    6. Se o ciclo ainda não leu 500 solicitações, o sistema volta ao passo 4. [CLM-0427, CLM-0436, DEC-0116, DEC-0118]
    7. Com 500 solicitações lidas, o sistema fecha a fila de requisição. [CLM-0382]
    8. O sistema encerra o acesso ao banco de autorizações. [CLM-0382, CLM-0490]
    9. O ciclo termina; se ainda há solicitações na fila de requisição, um novo ciclo é iniciado. [DEC-0115]
  - Alternative, from step 3: o acesso ao banco de autorizações já consta como obtido; o sistema o encerra, obtém de novo uma única vez e, com sucesso, segue para o passo 4. [CLM-0424, DEC-0114]
  - Alternative, from step 4: nenhuma solicitação chega em 5 segundos; o sistema não grava registro de erro e segue para o passo 7. [CLM-0441]
  - Alternative, from step 7: o fechamento da fila de requisição falha; o sistema grava o aviso M005 no Registro de erro (ENT-2), como em 001 AC-38, e segue para o passo 8. [CLM-0491]
  - Alternative, from step 8: o encerramento do acesso ao banco de autorizações falha; o sistema grava no Registro de erro (ENT-2) o aviso I005 "IMS TERM FAILED", nível aviso, subsistema IMS; o trabalho já confirmado permanece, e o sistema segue para o passo 9. [DEC-0113, DEC-0119]
  - Exception, from step 1: o gatilho não identifica a fila de requisição; o sistema trata como falha de abertura da fila, grava o erro crítico M001, como em 001 AC-36, não executa os passos 2 a 8 e segue para o passo 9 sem ler solicitação. [DEC-0117]
  - Exception, from step 2: a fila de requisição não abre; o sistema grava o erro crítico M001, como em 001 AC-36, não executa os passos 3 a 8 e segue para o passo 9 sem ler solicitação. [CLM-0419, CLM-0494]
  - Exception, from step 3: a obtenção do acesso falha, inclusive na nova tentativa; o sistema grava o erro crítico I001 "IMS SCHD FAILED" no Registro de erro (ENT-2), não executa os passos 4 a 6, segue para o passo 7, não executa o passo 8 e segue para o passo 9. [CLM-0426, CLM-0490, CLM-0494, DEC-0114]
  - Exception, from step 4: a leitura falha por motivo diferente da falta de solicitação, sem trazer solicitação; o sistema grava o erro crítico M003, como em 001 AC-37; essa leitura não conta para o limite; se ela completa o número de falhas de leitura seguidas definido pelo negócio (BR-11, Q-10), o sistema segue para o passo 7; senão, segue para o passo 6. [CLM-0442, DEC-0112, DEC-0118, DEC-0120]
  - Exception, from step 5: o envio da resposta falha; o sistema grava o erro crítico M004 e desfaz o trabalho da solicitação, como em 001 AC-28; a solicitação conta para o limite, e o sistema segue para o passo 6. [CLM-0369, CLM-0474, DEC-0112, DEC-0118]
  - Exception, from step 5: uma consulta (C001 a C003, I002) ou uma gravação (I003, I004) falha; o sistema trata a falha como na spec 001, com o registro do erro crítico; a solicitação conta para o limite, e o sistema segue para o passo 6. [DEC-0112, DEC-0118]
  - Postconditions: cada solicitação lida no ciclo foi processada e confirmada com sua resposta enviada, salvo quando o processamento dela falhou, e nesse caso a falha está no Registro de erro (ENT-2); nada já confirmado foi desfeito; o ciclo leu no máximo 500 solicitações; a fila de requisição está fechada e o acesso ao banco de autorizações está encerrado, ou a falha desses passos está registrada como aviso; as solicitações não lidas permanecem na fila e, se há alguma, um novo ciclo foi iniciado. [DEC-0112, DEC-0115]

## External systems
- **EXT-1** Fila MQ de requisição de autorização
  - Direction: it calls us
  - Exchanges: entrega o gatilho que inicia o ciclo quando chegam solicitações, com a identificação da fila e os dados de gatilho, e as solicitações de autorização, com o destino da resposta e o identificador de correlação. [CLM-0399, CLM-0413, CLM-0417, DEC-0115]
- **EXT-2** Fila MQ de resposta de autorização
  - Direction: we call it
  - Exchanges: recebe a resposta de cada solicitação, no destino indicado por ela, com o identificador de correlação dela. [CLM-0367, CLM-0470]
- **EXT-3** Processadores de pagamento, adquirentes e bandeiras
  - Direction: it calls us
  - Exchanges: originam as solicitações e consomem as respostas, por meio de EXT-1 e EXT-2.

## Data
- **ENT-1** Gatilho do ciclo
  - Identity: none
  - fila de requisição: text, required (sem ela, o ciclo trata o gatilho como falha de abertura da fila) [CLM-0399, CLM-0417, DEC-0117]
  - dados de gatilho: text, optional (apenas obtidos, sem outro uso) [CLM-0417, DEC-0117]
- **ENT-2** Registro de erro
  - Identity: none
  - data: date, required [CLM-0385]
  - hora: text, required [CLM-0385]
  - ID do programa: text, required [CLM-0385, CLM-0493]
  - ID da transação: text, required [CLM-0385, CLM-0493]
  - código de localização: text, required [CLM-0385, CLM-0426]
  - nível: enumeration, required, allowed: aviso | crítico [CLM-0384, CLM-0385]
  - subsistema: text, required [CLM-0385, CLM-0426]
  - códigos de erro: text, optional [CLM-0385, CLM-0426]
  - mensagem: text, required [CLM-0385, CLM-0426]
  - chave do evento: text, optional, personal data [CLM-0385, CLM-0474]
- **ENT-3** Solicitação de autorização
  - Identity: none (ligada à resposta pelo identificador de correlação)
  - data: date, required [CLM-0353]
  - hora: text, required [CLM-0353]
  - número do cartão: text, required, personal data [CLM-0353]
  - tipo de autorização: text, optional [CLM-0353]
  - validade do cartão: text, optional [CLM-0353]
  - tipo e origem da mensagem: text, optional [CLM-0353]
  - código de processamento: text, optional [CLM-0353]
  - valor da transação: decimal, required [CLM-0354]
  - MCC: text, optional [CLM-0353]
  - país adquirente: text, optional [CLM-0353]
  - modo de entrada POS: text, optional [CLM-0353]
  - dados do comerciante: text, optional [CLM-0353]
  - ID da transação: text, required [CLM-0353]
- **ENT-4** Resposta de autorização
  - Identity: none (ligada à solicitação pelo identificador de correlação) [CLM-0471]
  - número do cartão: text, optional, personal data [CLM-0366]
  - ID da transação: text, optional [CLM-0366]
  - código de autorização: text, optional [CLM-0366]
  - código de resposta: enumeration, required, allowed: 00 | 05 [CLM-0363]
  - código do motivo: enumeration, required, allowed: 0000 | 3100 | 4100 | 4200 | 4300 | 5100 | 5200 | 9000 [CLM-0364]
  - valor aprovado: decimal, required [CLM-0366]

## Out of scope
- Qualquer mudança nas regras da spec 001: validação, decisão, motivos de recusa, registro no resumo e no detalhe, formato e validade da resposta e os códigos A001 a A004, C001 a C003, I002 a I004, M001, M003, M004 e M005. O I001 e o aviso I005 "IMS TERM FAILED" de falha no encerramento do acesso ao banco de autorizações são acrescentados por esta spec (BR-3, BR-8) e não mudam esses códigos.
- Nova tentativa de envio de uma resposta que falhou (001 AC-28).
- Reprocessar, reencaminhar ou descartar as solicitações que ficam na fila ao fim de um ciclo: elas apenas permanecem na fila, para o ciclo seguinte.
- Tornar configuráveis o limite de 500 solicitações por ciclo e a espera de 5 segundos.
- Uso dos dados de gatilho além de obtê-los no início do ciclo. [DEC-0117]
- Purge de autorizações expiradas, seus parâmetros e seus checkpoints. [CLM-0257, CLM-0259]
- Telas de autorizações pendentes, marcação e registro de fraude. [CLM-0255, CLM-0256]
- Alertas ou monitoramento construídos a partir do Registro de erro.

## Open questions
- [x] **Q-1** Decision: o limite de 500 solicitações por ciclo e a espera de até 5 segundos por solicitação são requisitos do sistema novo, substituindo nesse ponto a DEC-0097 da spec 001; o tamanho aceito de 500 posições, definido na spec 001, não muda. [DEC-0116]
- [x] **Q-2** Decision: o I001 é reintroduzido com os literais do legado (mensagem "IMS SCHD FAILED", subsistema IMS) para a falha ao obter o acesso ao banco de autorizações, com a nova tentativa única de AC-10; o acesso é obtido por ciclo, revertendo nesse ponto a DEC-0091 da spec 001. [DEC-0114]
- [x] **Q-3** Decision: depois de um erro crítico no meio do ciclo (M003, M004, C001 a C003, I002, I003, I004), o ciclo continua com a solicitação seguinte até o limite de 500 ou até 5 segundos sem solicitação; só as falhas de início (M001, I001) terminam o ciclo; nada já confirmado é desfeito e nenhuma solicitação não lida se perde. [DEC-0112]
- [x] **Q-4** Decision: um ciclo é iniciado pela chegada de solicitações à fila de requisição, e um novo ciclo é iniciado sempre que, ao fim de um ciclo, ainda há solicitações na fila. [DEC-0115]
- [x] **Q-5** Decision: os dados de gatilho só são obtidos, sem outro uso, e um gatilho que não identifica a fila de requisição é tratado como falha de abertura da fila (M001). [DEC-0117]
- [x] **Q-6** Decision: conta para o limite de 500 toda solicitação lida da fila, qualquer que seja o resultado (aprovada, recusada, inválida rejeitada, falha técnica ou falha de envio da resposta); uma leitura que falha sem trazer solicitação não conta. [DEC-0118]
- [x] **Q-7** Decision: a falha ao encerrar o acesso ao banco de autorizações ao fim do ciclo grava um aviso no Registro de erro, e o trabalho já confirmado permanece; o código de localização e a mensagem foram definidos em Q-8. [DEC-0113]
- [x] **Q-8** Decision: o aviso gravado quando o encerramento do acesso ao banco de autorizações falha ao fim do ciclo usa código de localização I005, mensagem "IMS TERM FAILED", subsistema IMS e nível aviso, seguindo a série I e os literais de I001 a I004. [DEC-0119]
- [x] **Q-9** Decision: o ciclo termina depois de um número de falhas de leitura (M003) seguidas, que é um parâmetro de negócio, com valor em Q-10; falhas de leitura isoladas continuam não terminando o ciclo nem contando para o limite de 500. [DEC-0120]
- [ ] **Q-10** Qual é o número de falhas de leitura (M003) seguidas que termina o ciclo [DEC-0120]? A decisão o torna um parâmetro de negócio sem dar o valor, e nenhuma fonte o dá; o legado termina na primeira falha [CLM-0494], mas o valor 1 equivaleria à opção (b) da Q-9, não aceita, e contradiria AC-18, então o valor é de pelo menos 2. Opções: (a) 3 falhas seguidas; custo: uma instabilidade breve da fila pode terminar o ciclo, e as solicitações não lidas esperam o ciclo seguinte (BR-10); (b) 5 falhas seguidas; custo: até 5 registros M003 por ciclo antes do fim, e um ciclo um pouco mais longo preso a uma fila que não pode ser lida; (c) 10 falhas seguidas; custo: até 10 registros M003 por ciclo e mais tempo de ciclo preso, e, como um novo ciclo é iniciado se há solicitações na fila (BR-10), a repetição multiplica esses registros; (d) um valor ajustável pela operação, com valor inicial definido pelo negócio; custo: diverge do limite de 500 e da espera de 5 segundos, que não são configuráveis ("Out of scope"), e exige definir quem ajusta o valor. Também a confirmar: a contagem volta a zero a cada leitura que traz solicitação (BR-12 e AC-22, inferência a partir de "seguidas"). **Recommendation:** (a), porque fica mais perto do legado, que termina na primeira falha, e ainda tolera uma falha isolada, como decidiu a DEC-0112. Affects AC-18, AC-21, AC-22, BR-11, BR-12, UC-1.
