# Spec: Totalização de pagamentos por chave

- **Feature:** 012-totalizacao-de-pagamentos-por-chave
- **Source:** `specs/012-totalizacao-de-pagamentos-por-chave/request.md` (pedido de negócio) e decisões do projeto em `context.md`
- **Date:** 2026-12-05
- **Format:** spec-3

## Problem
O sistema não tem hoje nenhum total dos registros de pagamento. O pedido é uma execução que lê os registros de pagamento e acumula, para cada chave de 14 caracteres, a contagem de registros, o total de créditos, o total de débitos e o líquido. Esses totais são somados aos Totais de pagamento que já existem para a chave, ou criam um novo registro quando a chave ainda não tem totais. A hierarquia resumo e detalhe é preservada e nenhuma validação é acrescentada. A DEC-0009 tinha posto esse domínio fora do escopo; a DEC-0207 traz para o escopo esta totalização de pagamentos por chave, e só ela, substituindo a DEC-0009 apenas para esta totalização; o resto do domínio de pagamentos continua fora. [DEC-0207]

## Users and goals
- **Operação** (quem executa a totalização): quer que cada execução deixe, para cada chave de pagamento, a contagem, o total de créditos, o total de débitos e o líquido atualizados com os registros lidos, sem alterar os registros e sem rejeitar nenhum deles.

Nesta spec os valores monetários dos exemplos estão no formato brasileiro (120,00 = cento e vinte) e os dados são fictícios. As chaves dos exemplos têm 14 caracteres: "FUNC0001202603", "FUNC0002202603" e "FUNC0003202603".

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como operação, quero que a execução leia os registros de pagamento e acumule, por chave de 14 caracteres, a contagem, o total de créditos, o total de débitos e o líquido, sendo crédito só o tipo "C" e débito qualquer outro, para conhecer os totais de cada chave. [DEC-0207]
- **US-2** Como operação, quero que os totais acumulados de cada chave sejam somados aos Totais de pagamento que já existem para ela, ou criem um novo registro quando não existem, para manter os totais de cada chave atualizados. [DEC-0200, DEC-0207]
- **US-3** Como operação, quero que a totalização preserve a hierarquia resumo e detalhe e não aplique nenhuma validação adicional, para que os registros de pagamento continuem como estão e todos entrem nos totais. [DEC-0068, DEC-0207]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado três registros de pagamento da chave "FUNC0001202603", de tipo "C" e valor 100,00, de tipo "D" e valor 30,00 e de tipo "C" e valor 20,00, e nenhum Totais de pagamento dessa chave, quando a totalização é executada, então é criado o Totais de pagamento da chave "FUNC0001202603" com contagem 3, total de créditos 120,00, total de débitos 30,00 e líquido 90,00. [DEC-0202]
- **AC-2** (US-1) Dado quatro registros de pagamento da chave "FUNC0002202603", de tipos "D" (10,00), "X" (5,00), em branco (2,00) e "c" minúsculo (1,00), e nenhum Totais de pagamento dessa chave, quando a totalização é executada, então os quatro contam como débito: é criado o Totais de pagamento da chave com contagem 4, total de créditos 0,00, total de débitos 18,00 e líquido -18,00. [DEC-0202]
- **AC-3** (US-1) Dado, nesta ordem, um registro da chave "FUNC0001202603" de tipo "C" e valor 50,00, um da chave "FUNC0002202603" de tipo "D" e valor 20,00 e um da chave "FUNC0001202603" de tipo "D" e valor 10,00, e nenhum Totais de pagamento, quando a totalização é executada, então a chave "FUNC0001202603" fica com contagem 2, créditos 50,00, débitos 10,00 e líquido 40,00, e a chave "FUNC0002202603" com contagem 1, créditos 0,00, débitos 20,00 e líquido -20,00: cada registro entra só nos totais da sua chave, qualquer que seja a ordem. [DEC-0202]
- **AC-4** (US-2) Dado o Totais de pagamento da chave "FUNC0001202603" com contagem 5, créditos 200,00, débitos 50,00 e líquido 150,00, e os três registros de pagamento da AC-1, quando a totalização é executada, então o Totais de pagamento da chave passa a ter contagem 8, créditos 320,00, débitos 80,00 e líquido 240,00, e nenhum outro Totais de pagamento é criado para essa chave. [DEC-0200, DEC-0201, DEC-0202]
- **AC-5** (US-2) Dado o Totais de pagamento da chave "FUNC0003202603" com contagem 3, créditos 30,00, débitos 0,00 e líquido 30,00, e nenhum registro de pagamento dessa chave, quando a totalização é executada com os registros da AC-1, então o Totais de pagamento da chave "FUNC0003202603" continua com os mesmos valores. [DEC-0200]
- **AC-6** (US-3) Dado a execução da AC-4, quando a totalização termina, então os três registros de pagamento da chave "FUNC0001202603" continuam existindo com a mesma chave, o mesmo tipo e o mesmo valor, sob o Totais de pagamento da sua chave; nenhum registro de pagamento é criado, excluído, dividido, juntado ou passado para outra chave. [DEC-0201]
- **AC-7** (US-3) Dado o Totais de pagamento da chave "FUNC0001202603" com contagem 0, créditos 100,00, débitos 40,00 e líquido 0,00 (o líquido não é créditos menos débitos), e dois registros dessa chave de tipo "C", um de valor 0,00 e outro de valor 10,00, quando a totalização é executada, então o Totais de pagamento passa a ter contagem 2, créditos 110,00, débitos 40,00 e líquido 10,00: nenhum registro é rejeitado, nenhum total é corrigido e nenhum aviso é registrado. [DEC-0068, DEC-0200, DEC-0204]
- **AC-8** (US-1) Dado nenhum registro de pagamento e o Totais de pagamento da chave "FUNC0003202603" da AC-5, quando a totalização é executada, então nenhum Totais de pagamento é criado nem alterado e a execução termina normalmente. [DEC-0205]
- **AC-9** (US-2) Dado os registros de pagamento da AC-3, quando a gravação dos totais da chave "FUNC0001202603" falha por motivo técnico, então a totalização registra um erro com a descrição técnica da falha, sem a chave nem os valores, o Totais de pagamento da chave "FUNC0001202603" fica como estava antes da execução (nenhum dos quatro totais muda), os totais da chave "FUNC0002202603" são gravados e a execução termina normalmente. [DEC-0073]
- **AC-10** (US-1) Dado os registros de pagamento da AC-3, quando a leitura do segundo registro falha por motivo técnico, então a totalização registra um erro com a descrição técnica da falha e o total de registros lidos (1), sem a chave, nenhum Totais de pagamento é criado nem alterado e a execução termina com erro, com código de retorno 16. [DEC-0022, DEC-0203, DEC-0206]
- **AC-11** (US-2) Dado o Totais de pagamento da chave "FUNC0001202603" criado na AC-1 (contagem 3, créditos 120,00, débitos 30,00 e líquido 90,00) e os mesmos três registros de pagamento da AC-1 ainda existentes no sistema, quando a totalização é executada de novo, então os três registros são somados outra vez e o Totais de pagamento da chave passa a ter contagem 6, créditos 240,00, débitos 60,00 e líquido 180,00. [DEC-0200, DEC-0201]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** Cada execução lê todos os Registros de pagamento que existem no sistema no momento da execução, na ordem em que estão, e agrupa-os pela chave de 14 caracteres, comparada exatamente como está, sem completar, cortar nem formatar. Cada chave tem um único Totais de pagamento. (AC-1, AC-3, AC-4, AC-11) [DEC-0201]
- **BR-2** Cada registro lido soma 1 à contagem da sua chave, qualquer que seja o tipo. Quando o tipo é exatamente "C", o valor é somado ao total de créditos e ao líquido; com qualquer outro tipo, inclusive em branco ou "c" minúsculo, o valor é somado ao total de débitos e subtraído do líquido. O valor do registro não tem sinal: é o tipo que define se ele credita ou debita. (AC-1, AC-2, AC-3, AC-7) [DEC-0076]
- **BR-3** Quando a chave já tem Totais de pagamento, cada um dos quatro totais passa a ser o valor existente mais o acumulado da execução; quando não tem, é criado um Totais de pagamento da chave com os quatro totais iguais aos acumulados da execução. Uma chave sem registros na execução não tem o seu Totais de pagamento alterado. Uma nova execução sobre os mesmos registros soma-os outra vez aos totais. O líquido pode ficar negativo. Os valores têm 2 casas decimais; a contagem e os totais não têm limite de negócio, e a totalização não verifica capacidade nem estouro. (AC-1, AC-2, AC-3, AC-4, AC-5, AC-8, AC-11) [DEC-0200, DEC-0201, DEC-0202]
- **BR-4** A totalização preserva a hierarquia resumo e detalhe: cada registro de pagamento pertence ao Totais de pagamento da sua chave, e a totalização não cria, altera, exclui, divide, junta nem passa para outra chave nenhum registro de pagamento, nem os marca como já totalizados. (AC-6) [DEC-0201]
- **BR-5** Sem validação adicional: a totalização não rejeita nem corrige nenhum registro de pagamento nem Totais de pagamento, não confere se o líquido é créditos menos débitos nem se os totais são positivos, e soma também registros de valor zero. A DEC-0042 não se aplica aos Registros de pagamento: todo registro entra nos totais. (AC-7) [DEC-0068, DEC-0204]
- **BR-6** Os quatro totais de um Totais de pagamento são gravados juntos: ou todos mudam, ou nenhum. Se a gravação dos totais de uma chave falha, a totalização registra o erro e segue com as chaves seguintes; essa chave fica como estava antes da execução. (AC-9) [DEC-0073]
- **BR-7** Os totais só são gravados depois de lidos todos os registros de pagamento. Se a leitura de um registro falha, a totalização registra o erro, não grava nenhum total e termina com código de retorno 16; uma nova execução recomeça do início. Sem nenhum registro, a execução termina normalmente sem criar nem alterar nenhum Totais de pagamento. (AC-8, AC-10) [DEC-0022, DEC-0205, DEC-0206]

## Non-functional requirements
- **NFR-1** [data] A totalização cria e altera só os Totais de pagamento (ENT-1), e neles só a contagem, o total de créditos, o total de débitos e o líquido; lê os Registros de pagamento (ENT-2) sem alterá-los. Os valores monetários são decimais exatos [DEC-0048]. Os quatro totais de uma chave são gravados numa única operação (BR-6). (AC-4, AC-6, AC-9)
- **NFR-2** [integration] Not applicable: a totalização não troca dados com outro sistema; lê e grava só dados do próprio sistema; os Registros de pagamento são lidos do próprio sistema. [DEC-0201]
- **NFR-3** [security] A chave de pagamento identifica o funcionário e o período de pagamento e é tratada como dado pessoal: os erros registrados trazem só a descrição técnica da falha e totais de registros, nunca a chave nem os valores. Testes e especificações usam só chaves e valores fictícios. (AC-9, AC-10)
- **NFR-4** [performance] Not applicable: o pedido não define meta de tempo nem de volume para a totalização.

## Use cases
- **UC-1** Executar a totalização de pagamentos por chave (US-1, US-2, US-3) [DEC-0207]
  - Actors: operação, que inicia a execução em lote, sem interação com usuário, como o purge da funcionalidade 011 [DEC-0203]; o sistema.
  - Preconditions: existem, ou não, Registros de pagamento (ENT-2) e Totais de pagamento (ENT-1).
  - Main flow:
    1. A operação inicia a execução da totalização, em lote. [DEC-0203]
    2. O sistema lê o próximo Registro de pagamento (ENT-2) dentre todos os que existem no sistema no momento da execução, na ordem em que estão. [DEC-0201]
    3. O sistema soma 1 à contagem da chave do registro e soma o valor aos créditos e ao líquido, se o tipo é "C", ou aos débitos, subtraindo-o do líquido, com qualquer outro tipo; volta ao passo 2. [DEC-0076]
    4. Quando não há mais registros, o sistema procura, para cada chave acumulada, o Totais de pagamento (ENT-1) da mesma chave.
    5. O sistema grava nele os quatro totais existentes mais os acumulados da execução, e passa à chave seguinte. [DEC-0200]
    6. Gravadas todas as chaves, a execução termina normalmente.
  - Alternative, from step 2: não há nenhum registro de pagamento; o sistema termina normalmente sem criar nem alterar nenhum Totais de pagamento. [DEC-0205]
  - Alternative, from step 4: a chave não tem Totais de pagamento; o sistema cria um com a chave e os quatro totais acumulados na execução, e passa à chave seguinte.
  - Exception, from step 2: a leitura do registro falha; o sistema registra o erro com o total de registros lidos, não grava nenhum total e termina com código de retorno 16; uma nova execução recomeça do início. [DEC-0022, DEC-0206]
  - Exception, from step 5: a gravação dos totais da chave falha; o sistema registra o erro, a chave fica como estava e o sistema passa à chave seguinte. [DEC-0073]
  - Postconditions: cada chave com registros na execução tem o seu Totais de pagamento com os totais anteriores (ou zero, se não existia) mais os acumulados da execução; os Registros de pagamento continuam como estavam.

## Data
- **ENT-1** Totais de pagamento (PAUTSUM0 de totalização; o "resumo" do pedido)
  - Identity: a chave de pagamento (PAYMENTKEY); um por chave
  - PAYMENTKEY: text, required, personal data (14 caracteres)
  - TOTALCOUNT: number, required (sem limite de negócio) [DEC-0202]
  - CREDITAMOUNT: decimal, required (2 casas decimais; sem limite de negócio) [DEC-0048, DEC-0202]
  - DEBITAMOUNT: decimal, required (2 casas decimais; sem limite de negócio) [DEC-0048, DEC-0202]
  - NETAMOUNT: decimal, required (2 casas decimais; sem limite de negócio; pode ser negativo) [DEC-0048, DEC-0202]
- **ENT-2** Registro de pagamento (PAUTDTL1 de totalização; o "detalhe" do pedido)
  - Identity: none (vários registros podem ter a mesma chave)
  - PAYMENTKEY: text, required, personal data (14 caracteres; liga o registro ao ENT-1 da mesma chave)
  - TRANSACTIONAMOUNT: decimal, required (sem sinal; 2 casas decimais) [DEC-0076, DEC-0202]
  - TRANSACTIONTYPE: text, required (1 caractere; "C" é crédito, qualquer outro é débito)
- **ENT-3** Registro de erro (só nas falhas) [DEC-0022, DEC-0073]
  - Identity: none
  - mensagem: text, required
  - descrição técnica da falha: text, required
  - total de registros lidos: number, optional

## Out of scope
- Validar os registros de pagamento ou os totais: formato ou tamanho da chave, valores do tipo, forma de pagamento, número de referência, data do pagamento, coerência entre líquido, créditos e débitos. [DEC-0068]
- Receber, registrar, alterar, ordenar ou excluir Registros de pagamento; numerar os detalhes em sequência; receber um lote de entrada de outro sistema. [DEC-0201]
- Controlar ou marcar os Registros de pagamento já totalizados para não somá-los de novo numa nova execução. [DEC-0201]
- O resto do domínio de pagamentos: interpretar a chave (funcionário, período), calcular dígito verificador e qualquer outra funcionalidade de pagamentos além desta totalização. [DEC-0207]
- Limite de capacidade da contagem e dos totais, e verificação de estouro. [DEC-0202]
- Consultar, exibir ou exportar os totais; relatório ao fim da execução; um resumo de auditoria gravado fora do sistema.
- Histórico ou trilha de auditoria das mudanças nos totais, e notificações.
- Agendar as execuções, uma tela ou operação para iniciar, acompanhar ou interromper a totalização, e mudar parâmetros durante uma execução.
- Várias execuções ao mesmo tempo, ou várias instâncias repartindo as chaves.
- Manter o nome PAUTBUNL, um substituto do programa externo PAUTP0, PSB ou chamadas do IMS, porque o IMS é removido no sistema novo. [DEC-0001]
- Mudar o Resumo de autorizações pendentes ou qualquer outra funcionalidade de autorização.

## Open questions
- [x] **Q-1** A totalização de pagamentos por chave pertence ao escopo, apesar da DEC-0009? Decision: (a) esta spec traz a totalização de pagamentos por chave para o escopo, e só ela; o resto do domínio de pagamentos continua fora; substitui a DEC-0009 só para esta totalização [DEC-0207]
- [x] **Q-2** Os totais da execução são somados aos existentes ou os sobrescrevem (DEC-0066)? Decision: (a) o acumulado da execução é somado aos Totais de pagamento existentes; substitui a DEC-0066 [DEC-0200]
- [x] **Q-3** Quais registros de pagamento cada execução lê, e de onde vêm? Decision: (a) cada execução lê todos os Registros de pagamento que existem no sistema no momento da execução; uma nova execução sobre os mesmos registros soma-os outra vez aos totais [DEC-0201]
- [x] **Q-4** Como a totalização é iniciada? Decision: (a) execução em lote, sem interação com usuário, iniciada pela operação como o purge da funcionalidade 011; o código de retorno segue a DEC-0022 para lotes [DEC-0203]
- [x] **Q-5** Qual a capacidade e a precisão dos totais? Decision: (a) valores com 2 casas decimais e sem limite de negócio para a contagem e os totais, sem regra nem verificação de estouro [DEC-0202]
- [x] **Q-6** A DEC-0042 vale para os Registros de pagamento? Decision: (a) não; todo registro entra nos totais, inclusive os de valor zero [DEC-0204]
- [x] **Q-7** O que acontece numa execução sem nenhum registro de pagamento? Decision: (a) termina normalmente sem criar nem alterar nenhum Totais de pagamento [DEC-0205]
- [x] **Q-8** O que acontece quando a leitura dos registros falha no meio da execução? Decision: (a) não grava nenhum total, registra o erro e termina com código de retorno 16; uma nova execução recomeça do início [DEC-0206]
