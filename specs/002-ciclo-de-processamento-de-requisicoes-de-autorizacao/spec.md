# Spec: Ciclo de processamento das solicitações de autorização

- **Feature:** 002-ciclo-de-processamento-de-requisicoes-de-autorizacao
- **Source:** `specs/002-ciclo-de-processamento-de-requisicoes-de-autorizacao/request.md` (pedido de negócio, que completa a funcionalidade entregue `specs/001-autorizar-ou-recusar-cartao-em-tempo-real/spec.md`) e regras do legado Card Authorization (IMS/DB2/MQ) em `context.md`
- **Date:** 2026-12-03
- **Format:** spec-3

## Problem
A funcionalidade 001 decide cada solicitação de autorização (validação, decisão, registro no resumo e no detalhe, resposta e registro de erro). Falta definir o ciclo de processamento em que essas solicitações são recebidas, como no legado: o programa é iniciado por um gatilho que identifica a fila de requisição [CLM-0399, CLM-0417], obtém o acesso ao banco de autorizações [CLM-0423], recebe as solicitações em lotes de até 500 por ciclo, esperando até 5 segundos por cada uma [CLM-0351, CLM-0352], devolve cada resposta na fila de resposta [CLM-0367] e, ao terminar, fecha a fila e encerra o acesso [CLM-0382]. Hoje o sistema novo lê continuamente de uma fila fixa, sem limite por ciclo, sem obter nem encerrar o acesso ao banco de autorizações por ciclo, e sem registrar a falha desse acesso. Esta funcionalidade dá ao processamento um início, um fim e um volume conhecidos, e registra como erro crítico as falhas de obtenção do acesso e de envio da resposta [CLM-0369, CLM-0426].

## Users and goals
- **Processadores de pagamento, adquirentes e bandeiras** (sistemas solicitantes): querem que toda solicitação deixada na fila seja recebida e respondida na fila de resposta indicada por ela.
- **Equipe de operação**: quer que cada ciclo tenha volume limitado e termine sozinho quando a fila se esvazia, que os recursos do ciclo (fila e acesso ao banco de autorizações) sejam liberados ao final e que as falhas de início do ciclo e de envio da resposta fiquem no Registro de erro como erro crítico.

As regras de decisão, de validação, de registro, de formato da resposta e os códigos do Registro de erro da spec 001 valem sem mudança; esta spec as referencia, não as repete.

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como sistema solicitante, quero que as solicitações deixadas na Fila MQ de requisição de autorização sejam recebidas em ciclos e que cada uma receba sua resposta na fila de resposta indicada por ela, para concluir a transação do portador. [CLM-0351, CLM-0367]
- **US-2** Como equipe de operação, quero que cada ciclo processe no máximo 500 solicitações e termine quando nenhuma solicitação chegar em até 5 segundos, para que o volume de cada ciclo seja conhecido e o ciclo não fique preso a uma fila vazia. [CLM-0351, CLM-0352, CLM-0441]
- **US-3** Como equipe de operação, quero que o ciclo, ao iniciar, identifique a fila de requisição pelo gatilho e obtenha o acesso ao banco de autorizações, e que, ao terminar, feche a fila e encerre o acesso, para que nenhum recurso fique preso entre ciclos. [CLM-0382, CLM-0417, CLM-0423]
- **US-4** Como equipe de operação, quero que a falha ao obter o acesso ao banco de autorizações e a falha ao enviar uma resposta sejam registradas como erro crítico no Registro de erro, para diagnosticar o que impediu o processamento. [CLM-0369, CLM-0426]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado um ciclo iniciado com 3 solicitações válidas na fila de requisição, quando o ciclo as processa, então cada uma é decidida e registrada conforme a spec 001 e recebe uma resposta, e elas são processadas uma de cada vez: a solicitação seguinte só é lida depois de a anterior ter sua resposta enviada e seu trabalho confirmado como uma unidade própria. [CLM-0383, CLM-0437, CLM-0473]
- **AC-2** (US-1) Dado um ciclo com duas solicitações que indicam destinos de resposta diferentes, quando o ciclo as processa, então a resposta de cada uma vai ao destino indicado por ela, com o identificador de correlação dela, como em 001 AC-5. [CLM-0367, CLM-0470, CLM-0471]
- **AC-3** (US-2) Dado que há 600 solicitações na fila de requisição quando o ciclo inicia, quando o ciclo processa, então ele processa exatamente 500, não lê a 501ª, fecha a fila e encerra o acesso ao banco de autorizações; as 100 restantes permanecem na fila, não lidas e sem resposta deste ciclo. [CLM-0351, CLM-0402, CLM-0436, CLM-0382]
- **AC-4** (US-2) Dado um ciclo que já processou 120 solicitações e uma fila que ficou vazia, quando a leitura seguinte espera 5 segundos sem que chegue solicitação, então o ciclo termina (fecha a fila e encerra o acesso ao banco de autorizações) e nenhum registro de erro é gravado pela falta de solicitação. [CLM-0352, CLM-0439, CLM-0441, CLM-0382]
- **AC-5** (US-2) Dado um ciclo esperando por uma solicitação com a fila vazia, quando uma solicitação chega 4 segundos depois do início da espera, então ela é lida e processada no mesmo ciclo, e a leitura seguinte volta a esperar até 5 segundos. [CLM-0352, CLM-0418]
- **AC-6** (US-2) Dado um ciclo iniciado com a fila de requisição vazia, quando 5 segundos passam sem que chegue solicitação, então o ciclo termina sem processar nenhuma solicitação, fecha a fila, encerra o acesso ao banco de autorizações e não grava registro de erro. [CLM-0441, CLM-0382]
- **AC-7** (US-2) Dado dois ciclos em andamento ao mesmo tempo na mesma fila de requisição, que tem 800 solicitações, quando os dois processam, então cada solicitação é lida por um único ciclo e respondida uma única vez, e nenhum dos dois ciclos processa mais de 500 solicitações. [CLM-0420, CLM-0351]
- **AC-8** (US-3) Dado um gatilho que identifica a fila de requisição de onde ler, quando o ciclo inicia, então ele obtém a identificação da fila e os dados de gatilho e lê as solicitações da fila identificada pelo gatilho, e não de uma fila fixa. [CLM-0399, CLM-0417]
- **AC-9** (US-3) Dado que a fila de requisição foi aberta no início do ciclo, quando o ciclo obtém o acesso ao banco de autorizações com sucesso, então só depois disso a primeira solicitação é lida. [CLM-0421, CLM-0423, CLM-0425]
- **AC-10** (US-3) Dado que o acesso ao banco de autorizações já consta como obtido quando o ciclo tenta obtê-lo, quando o ciclo inicia, então ele encerra esse acesso e o obtém de novo uma única vez e, se a nova obtenção tem sucesso, segue para a leitura das solicitações sem registro de erro. [CLM-0424, CLM-0425]
- **AC-11** (US-3) Dado um ciclo que obteve o acesso ao banco de autorizações e terminou, pelo limite de 500 ou pela falta de solicitação em 5 segundos, quando ele termina, então a fila de requisição é fechada e o acesso ao banco de autorizações é encerrado, e o resumo, o detalhe e as respostas das solicitações já confirmadas no ciclo permanecem inalterados. [CLM-0382, CLM-0490]
- **AC-12** (US-3) Dado que o fechamento da fila de requisição falha ao fim do ciclo, quando o ciclo termina, então é gravado o aviso M005 "FAILED TO CLOSE REQUEST MQ" como em 001 AC-38, e o acesso ao banco de autorizações ainda é encerrado. [CLM-0491]
- **AC-13** (US-3) Dado que a fila de requisição identificada pelo gatilho não pode ser aberta, quando o ciclo inicia, então é gravado o erro crítico M001 "REQ MQ OPEN ERROR" como em 001 AC-36, o ciclo não tenta obter o acesso ao banco de autorizações, não lê nenhuma solicitação e termina. [CLM-0419, CLM-0494]
- **AC-14** (US-4) Dado que a obtenção do acesso ao banco de autorizações falha (inclusive na nova tentativa de AC-10), quando o ciclo inicia, então é gravado um registro de erro de nível crítico, de subsistema IMS, com código de localização I001, mensagem "IMS SCHD FAILED", o código de retorno da falha nos códigos de erro, ID do programa COPAUA0C e ID da transação CP00; nenhuma solicitação é lida, a fila de requisição é fechada, não há tentativa de encerrar um acesso que não foi obtido e o ciclo termina. [CLM-0426, CLM-0490, CLM-0493, CLM-0494, CLM-0495]
- **AC-15** (US-4) Dado um ciclo que já confirmou 9 solicitações, quando o envio da resposta da 10ª falha, então é gravado o erro crítico M004 "FAILED TO PUT ON REPLY MQ", com o número do cartão como chave do evento, e o trabalho da 10ª é desfeito sem nova tentativa de resposta, como em 001 AC-28; as 9 primeiras permanecem confirmadas, com suas respostas já enviadas. O que o ciclo faz em seguida depende de Q-3. [CLM-0369, CLM-0474, CLM-0383]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** Um ciclo é a sequência de solicitações lidas da fila de requisição entre o início do ciclo e o seu término; cada ciclo processa no máximo 500 solicitações e continua lendo enquanto há solicitação disponível e o limite não foi atingido. (AC-3, AC-7) [CLM-0351, CLM-0402, CLM-0427, CLM-0436]
- **BR-2** Cada leitura espera até 5 segundos por uma solicitação; se nenhuma chega nesse prazo, não há mais solicitação disponível e o ciclo termina; a falta de solicitação não é erro e não gera registro de erro. (AC-4, AC-5, AC-6) [CLM-0352, CLM-0418, CLM-0439, CLM-0441]
- **BR-3** O ciclo termina quando atinge o limite de 500, quando nenhuma solicitação chega em 5 segundos, quando a fila de requisição não abre ou quando o acesso ao banco de autorizações não é obtido; os demais erros críticos durante o ciclo seguem Q-3. Ao terminar, o ciclo fecha a fila de requisição, se ela foi aberta, e encerra o acesso ao banco de autorizações, se ele foi obtido. As solicitações não lidas permanecem na fila. (AC-3, AC-4, AC-6, AC-11, AC-12, AC-13, AC-14) [CLM-0382, CLM-0490, CLM-0494]
- **BR-4** Dentro de um ciclo, as solicitações são processadas uma de cada vez, e cada uma é confirmada como uma unidade própria depois do envio da sua resposta e antes da leitura da seguinte. (AC-1, AC-11, AC-15) [CLM-0383, CLM-0437]
- **BR-5** O processamento de cada solicitação é o da spec 001, sem mudança: formato da solicitação e da resposta, validação (inclusive o tamanho aceito de 500 posições, critério de aceitação 35 da spec 001), decisão, registro no resumo e no detalhe, envio da resposta ao destino indicado pela solicitação e registros de erro A001 a A004, C001 a C003, I002 a I004, M001, M003, M004 e M005. A decisão começa como aprovação e passa a recusa por fundos insuficientes ou por cartão ou conta não encontrados; a falta apenas do resumo não recusa, porque o crédito disponível é então calculado pela conta, como decidido para a 001. (AC-1, AC-2) [CLM-0389, CLM-0390, CLM-0407, CLM-0428, CLM-0431, CLM-0440, DEC-0018]
- **BR-6** A fila de requisição lida por um ciclo é a identificada pelo gatilho que o iniciou; o ciclo também obtém os dados de gatilho. (AC-8) [CLM-0399, CLM-0417]
- **BR-7** O acesso ao banco de autorizações é obtido no início do ciclo, depois da abertura da fila de requisição e antes da primeira leitura, e é encerrado no fim do ciclo. Se o acesso já consta como obtido, o ciclo o encerra e o obtém de novo uma única vez. (AC-9, AC-10, AC-11, AC-13) [CLM-0423, CLM-0424, CLM-0425, CLM-0490]
- **BR-8** São erros críticos do ciclo, gravados no Registro de erro: a falha ao obter o acesso ao banco de autorizações (I001 "IMS SCHD FAILED", subsistema IMS, com o código de retorno) e a falha ao enviar uma resposta (M004 "FAILED TO PUT ON REPLY MQ", subsistema MQ, chave do evento igual ao número do cartão, como na 001). (AC-14, AC-15) [CLM-0369, CLM-0426, CLM-0474, CLM-0384]
- **BR-9** Vários ciclos podem estar em andamento ao mesmo tempo, lendo da mesma fila de requisição; cada solicitação é lida por um só ciclo, e o limite de 500 vale para cada ciclo. (AC-7) [CLM-0420]

## Non-functional requirements
- **NFR-1** [data] O ciclo não guarda dados próprios: o que ele grava se limita aos registros do Registro de erro (ENT-2); o resumo e o detalhe de cada solicitação seguem 001 NFR-1. As solicitações não lidas ao fim de um ciclo permanecem na fila, sem perda. (AC-3, AC-14, AC-15)
- **NFR-2** [integration] O ciclo troca dados apenas com a Fila MQ de requisição de autorização (EXT-1), de onde recebe o gatilho e as solicitações, com a Fila MQ de resposta de autorização (EXT-2), no destino indicado por cada solicitação, com o banco de autorizações do próprio sistema e com o Registro de erro [CLM-0387, DEC-0001]; o contrato da resposta segue preservado como em 001 NFR-2 [CLM-0390, CLM-0391]. (AC-2, AC-8, AC-9)
- **NFR-3** [security] O número do cartão das solicitações e das respostas, e a chave do evento dos registros de erro, são protegidos por criptografia em repouso e em trânsito [DEC-0051]; o acesso às operações segue o provedor de identidade corporativo [DEC-0080]. Testes e especificações não usam números de cartão reais. (AC-14, AC-15)
- **NFR-4** [performance] Cada ciclo processa no máximo 500 solicitações e cada leitura espera até 5 segundos por uma solicitação [CLM-0351, CLM-0352, CLM-0418]; esses dois limites contrariam o que foi decidido para a 001 (ver Q-1). O nível de serviço da 001 (95% das solicitações respondidas em até 1 minuto) continua valendo. (AC-3, AC-4, AC-5, AC-6, AC-7)
- **NFR-5** [audit] O registro de I001 tem os mesmos campos dos demais registros de erro: data, hora, ID do programa COPAUA0C, ID da transação CP00, código de localização, nível, subsistema, dois códigos de erro, mensagem e chave do evento, no mesmo registro centralizado da 001 [CLM-0384, CLM-0385, CLM-0401, CLM-0492, CLM-0493]. (AC-14, AC-15)

## Use cases
- **UC-1** Executar um ciclo de processamento das solicitações de autorização (US-1, US-2, US-3, US-4) [CLM-0350, CLM-0351]
  - Actors: Fila MQ de requisição de autorização (EXT-1), que entrega o gatilho e as solicitações; o sistema de autorização; Fila MQ de resposta de autorização (EXT-2); Processadores de pagamento, adquirentes e bandeiras (EXT-3), como solicitantes.
  - Preconditions: há solicitações na fila de requisição, ou um gatilho para ela (o que inicia um ciclo é Q-4).
  - Main flow:
    1. Um gatilho inicia o ciclo; o sistema obtém dele a identificação da fila de requisição e os dados de gatilho (ENT-1). [CLM-0399, CLM-0417]
    2. O sistema abre a Fila MQ de requisição de autorização (EXT-1) identificada pelo gatilho. [CLM-0421]
    3. O sistema obtém o acesso ao banco de autorizações. [CLM-0423, CLM-0425]
    4. O sistema espera até 5 segundos e lê uma Solicitação de autorização (ENT-3). [CLM-0352, CLM-0439]
    5. O sistema processa a solicitação como no UC-1 da spec 001: valida, decide, registra no resumo e no detalhe, envia a Resposta de autorização (ENT-4) à Fila MQ de resposta de autorização (EXT-2) indicada pela solicitação e confirma o trabalho da solicitação como uma unidade. [CLM-0367, CLM-0383, CLM-0437]
    6. Se o ciclo ainda não processou 500 solicitações, o sistema volta ao passo 4. [CLM-0427, CLM-0436]
    7. Com 500 solicitações processadas, o sistema fecha a fila de requisição. [CLM-0382]
    8. O sistema encerra o acesso ao banco de autorizações, e o ciclo termina. [CLM-0382, CLM-0490]
  - Alternative, from step 3: o acesso ao banco de autorizações já consta como obtido; o sistema o encerra, obtém de novo uma única vez e, com sucesso, segue para o passo 4. [CLM-0424]
  - Alternative, from step 4: nenhuma solicitação chega em 5 segundos; o sistema não grava registro de erro e segue para o passo 7. [CLM-0441]
  - Alternative, from step 7: o fechamento da fila de requisição falha; o sistema grava o aviso M005 no Registro de erro (ENT-2), como em 001 AC-38, e segue para o passo 8. [CLM-0491]
  - Exception, from step 2: a fila de requisição não abre; o sistema grava o erro crítico M001, como em 001 AC-36, não executa os passos 3 a 8 e o ciclo termina sem ler solicitação. [CLM-0419, CLM-0494]
  - Exception, from step 3: a obtenção do acesso falha, inclusive na nova tentativa; o sistema grava o erro crítico I001 "IMS SCHD FAILED" no Registro de erro (ENT-2), não executa os passos 4 a 6, segue para o passo 7 e não executa o passo 8. [CLM-0426, CLM-0490, CLM-0494]
  - Exception, from step 4: a leitura falha por motivo diferente da falta de solicitação; o sistema grava o erro crítico M003, como em 001 AC-37; a continuação do ciclo é Q-3. [CLM-0442]
  - Exception, from step 5: o envio da resposta falha; o sistema grava o erro crítico M004 e desfaz o trabalho da solicitação, como em 001 AC-28; a continuação do ciclo é Q-3. [CLM-0369, CLM-0474]
  - Postconditions: cada solicitação lida no ciclo foi processada e confirmada com sua resposta enviada, salvo quando o envio falhou; o ciclo leu no máximo 500 solicitações; a fila de requisição está fechada e o acesso ao banco de autorizações está encerrado; as solicitações não lidas permanecem na fila; as falhas estão no Registro de erro (ENT-2).

## External systems
- **EXT-1** Fila MQ de requisição de autorização
  - Direction: it calls us
  - Exchanges: entrega o gatilho que inicia o ciclo, com a identificação da fila e os dados de gatilho, e as solicitações de autorização, com o destino da resposta e o identificador de correlação. [CLM-0399, CLM-0413, CLM-0417]
- **EXT-2** Fila MQ de resposta de autorização
  - Direction: we call it
  - Exchanges: recebe a resposta de cada solicitação, no destino indicado por ela, com o identificador de correlação dela. [CLM-0367, CLM-0470]
- **EXT-3** Processadores de pagamento, adquirentes e bandeiras
  - Direction: it calls us
  - Exchanges: originam as solicitações e consomem as respostas, por meio de EXT-1 e EXT-2.

## Data
- **ENT-1** Gatilho do ciclo
  - Identity: none
  - fila de requisição: text, required [CLM-0399, CLM-0417]
  - dados de gatilho: text, optional [CLM-0417]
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
- Qualquer mudança nas regras da spec 001: validação, decisão, motivos de recusa, registro no resumo e no detalhe, formato e validade da resposta e os códigos A001 a A004, C001 a C003, I002 a I004, M001, M003, M004 e M005.
- Nova tentativa de envio de uma resposta que falhou (001 AC-28).
- Reprocessar, reencaminhar ou descartar as solicitações que ficam na fila ao fim de um ciclo: elas apenas permanecem na fila.
- Tornar configuráveis o limite de 500 solicitações por ciclo e a espera de 5 segundos.
- Uso dos dados de gatilho além de obtê-los no início do ciclo, até a resposta de Q-5.
- Purge de autorizações expiradas, seus parâmetros e seus checkpoints. [CLM-0257, CLM-0259]
- Telas de autorizações pendentes, marcação e registro de fraude. [CLM-0255, CLM-0256]
- Alertas ou monitoramento construídos a partir do Registro de erro.

## Open questions
- [ ] **Q-1** O pedido e as regras do legado [CLM-0351, CLM-0352] pedem no máximo 500 solicitações por ciclo e espera de até 5 segundos por solicitação, mas a decisão DEC-0097 da spec 001 (opção a) diz que esses limites são mecânica do legado e não requisitos do sistema novo, e a 001 os pôs em "Out of scope" e em NFR-4. Opções: (a) adotar os dois limites como requisitos, substituindo a DEC-0097 nesse ponto e mantendo o tamanho aceito de 500 posições (001 AC-35) como está; custo: a 001 deixa de ter leitura contínua sem limite; (b) manter a DEC-0097 e retirar desta spec AC-3 a AC-7, BR-1, BR-2 e NFR-4; custo: o pedido fica sem atendimento nesse ponto. **Recommendation:** (a), porque o pedido é posterior à DEC-0097, nomeia os dois limites e esta funcionalidade foi aceita para cobrir CLM-0351 e CLM-0352. Affects AC-3, AC-4, AC-5, AC-6, AC-7, BR-1, BR-2, NFR-4.
- [ ] **Q-2** O pedido e CLM-0426 pedem erro crítico I001 "IMS SCHD FAILED" quando a obtenção do acesso ao banco de autorizações falha, mas a decisão DEC-0091 da spec 001 descartou o I001 porque o IMS é removido [DEC-0001]. Também: a nova tentativa quando o acesso "já consta como obtido" [CLM-0424] ainda tem sentido sem o IMS? Opções: (a) reintroduzir o I001 com os literais do legado (mensagem "IMS SCHD FAILED", subsistema IMS), como a 001 manteve os literais de I002 a I004, para a falha de obtenção do acesso ao armazenamento das autorizações pendentes, com a nova tentativa única de AC-10; (b) reintroduzir o I001 com mensagem e subsistema do sistema novo, a definir pelo negócio; (c) manter a DEC-0091: sem obtenção de acesso por ciclo, e AC-9, AC-10, AC-14 e BR-7 saem. **Recommendation:** (a), porque o pedido o nomeia e mantém o Registro de erro coerente com I002 a I004. Affects AC-9, AC-10, AC-14, BR-7, BR-8, NFR-5.
- [ ] **Q-3** Depois de um erro crítico no meio do ciclo (falha de envio da resposta M004, de leitura M003, de consulta C001 a C003 ou I002, de gravação I003 ou I004), o ciclo continua com a solicitação seguinte ou termina? O legado termina imediatamente após qualquer erro crítico [CLM-0386, CLM-0494, CLM-0495]; o sistema entregue na 001 segue para a próxima solicitação. Opções: (a) como no legado: o ciclo termina, fecha a fila e encerra o acesso, e as solicitações não lidas ficam na fila para o próximo ciclo; custo: uma falha ligada a uma só solicitação (por exemplo, o destino de resposta dela) interrompe as demais até o próximo ciclo; (b) como hoje: o ciclo continua até o limite de 500 ou até 5 segundos sem solicitação, e só as falhas de início (M001, I001) terminam o ciclo; custo: diverge do legado. Em ambas, nada já confirmado é desfeito e nenhuma solicitação não lida se perde. **Recommendation:** (b), porque o erro fica confinado à solicitação que falhou, não atrasa as outras e mantém o que existe. Affects AC-15, BR-3, UC-1.
- [ ] **Q-4** O que inicia um ciclo e quando começa o seguinte, em especial quando um ciclo termina pelo limite de 500 com solicitações ainda na fila? No legado o ciclo é iniciado por um gatilho da fila de requisição [CLM-0350, CLM-0399]. Opções: (a) um ciclo é iniciado pela chegada de solicitações na fila, e um novo ciclo é iniciado sempre que, ao fim de um ciclo, ainda há solicitações na fila; (b) os ciclos se encadeiam continuamente: ao fim de um, outro começa, haja ou não solicitações; (c) os ciclos são iniciados em horários fixos. **Recommendation:** (a), porque segue o legado e evita que solicitações fiquem paradas na fila depois de um ciclo cheio. Affects AC-3, AC-8, UC-1.
- [ ] **Q-5** Para que servem os dados de gatilho obtidos no início do ciclo? As fontes só dizem que são obtidos [CLM-0417]. E se o gatilho não identifica a fila de requisição? Opções: (a) os dados de gatilho só são obtidos, sem outro uso, e um gatilho sem fila é tratado como falha de abertura da fila (M001); (b) o negócio informa um uso para os dados de gatilho e o tratamento do gatilho sem fila. **Recommendation:** (a), porque nenhuma fonte descreve outro uso e o M001 já cobre a fila que não pode ser aberta. Affects AC-8, AC-13, ENT-1.
- [ ] **Q-6** O que conta para o limite de 500 por ciclo? Opções: (a) toda solicitação lida da fila, qualquer que seja o resultado (aprovada, recusada, inválida rejeitada, falha técnica ou falha de envio da resposta); uma leitura que falha sem trazer solicitação não conta; (b) só as solicitações respondidas com sucesso. **Recommendation:** (a), porque o legado conta as mensagens lidas [CLM-0436] e assim o volume do ciclo é sempre limitado. Affects AC-3, BR-1.
- [ ] **Q-7** O que acontece quando o encerramento do acesso ao banco de autorizações falha ao fim do ciclo? Nenhuma fonte diz. Opções: (a) gravar um aviso no Registro de erro, com código de localização e mensagem novos, a definir pelo negócio; (b) gravar um erro crítico; (c) não gravar registro. **Recommendation:** (a), porque, como no fechamento da fila (M005), o trabalho já está confirmado, mas a operação precisa de rastro de um acesso que pode ter ficado preso. Affects AC-11, BR-3.
