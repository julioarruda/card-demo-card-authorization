# Spec: Totalização de folha de pagamento

- **Feature:** 013-totalizacao-de-folha-de-pagamento
- **Source:** `specs/013-totalizacao-de-folha-de-pagamento/request.md` (pedido de negócio), proposta P-020 da capacidade CAP-008 e decisões do projeto em `context.md`
- **Date:** 2026-12-05
- **Format:** spec-3

## Problem
O sistema não gera hoje nenhum resumo da folha de pagamento. O pedido é uma execução que lê os registros de entrada de folha, cada um identificado por uma chave de funcionário e período, e gera para cada um o resumo: pagamento bruto como soma dos componentes de remuneração, impostos retidos, deduções, pagamento líquido (bruto menos impostos e deduções) e horas trabalhadas limitadas a 999,99. Cada componente lido vira um detalhe, gravado na ordem da entrada e numerado a partir de 001.

A DEC-0009 tinha posto fora do escopo os claims de "funcionário e período, PAYMENTKEY, item de pagamento". A DEC-0208 traz para o escopo esta totalização de folha, e só ela, substituindo a DEC-0009 só para ela; o resto do domínio de folha continua fora. [DEC-0208]

## Users and goals
- **Operação** (quem executa a totalização de folha): quer que cada execução deixe, para cada chave de funcionário e período lida, um resumo com bruto, impostos, deduções, líquido e horas, e os detalhes que o compõem, sem corrigir nem rejeitar os valores da entrada.

Nesta spec os valores dos exemplos estão no formato brasileiro (3.000,00 = três mil) e os dados são fictícios. As chaves dos exemplos têm 14 caracteres: o ID do funcionário são os 8 primeiros caracteres e o período os 6 últimos. [DEC-0209]

Registros de entrada usados nos exemplos:
- **R1**: chave "FUNC0001202603"; horas regulares 160,00; horas extras 10,50; lançamentos, nesta ordem: salário 3.000,00; bônus 500,00; hora extra 250,00; adicional 100,00; imposto federal 400,00; imposto estadual 150,00; imposto local 50,00; seguridade social 300,00; dedução 200,00.
- **R2**: chave "FUNC0002202603"; horas regulares 100,00; horas extras 0,00; lançamentos, nesta ordem: salário 1.500,00; imposto federal 100,00.

## User stories
- **US-1** Como operação, quero que a execução leia os registros de entrada de folha e gere, para cada chave de funcionário e período, um resumo com pagamento bruto, impostos retidos, deduções, pagamento líquido e horas trabalhadas, para conhecer os valores de cada funcionário no período. [CLM-1244, CLM-1245, DEC-0208]
- **US-2** Como operação, quero que cada lançamento do registro de entrada seja gravado como um detalhe do resumo, na ordem da entrada e numerado a partir de 001, para conferir de que o resumo é composto. [CLM-1257, CLM-1259, DEC-0208]
- **US-3** Como operação, quero que uma nova execução substitua por inteiro o resumo e os detalhes da chave, e que as falhas de leitura e de gravação fiquem registradas, para poder repetir a execução sem misturar valores. [DEC-0066, DEC-0208]

## Acceptance criteria
- **AC-1** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então é gravado o resumo da chave "FUNC0001202603" com pagamento bruto 3.850,00 (salário 3.000,00 + bônus 500,00 + hora extra 250,00 + adicional 100,00). [CLM-1244, CLM-1249, DEC-0211]
- **AC-2** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave "FUNC0001202603" tem impostos retidos 900,00 (imposto federal 400,00 + estadual 150,00 + local 50,00 + seguridade social 300,00). [CLM-1250, DEC-0211]
- **AC-3** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave "FUNC0001202603" tem deduções 200,00 (o lançamento do tipo dedução) e pagamento líquido 2.750,00 (3.850,00 − 900,00 − 200,00). [CLM-1253, DEC-0211, DEC-0215]
- **AC-4** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o cabeçalho do resumo tem o ID do funcionário "FUNC0001" (8 primeiros caracteres da chave) e o período "202603" (6 últimos), exatamente como estão na entrada, sem nenhuma transformação. [CLM-1245, CLM-1248, DEC-0209]
- **AC-5** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave "FUNC0001202603" tem horas trabalhadas 170,50 (160,00 regulares + 10,50 extras). [CLM-1251, DEC-0216]
- **AC-6** (US-1) Dado o registro R1 com horas regulares 900,00 e horas extras 150,00, quando a totalização de folha é executada, então o resumo da chave tem horas trabalhadas 999,99, nenhum aviso é registrado, e o bruto, os impostos, as deduções e o líquido são os mesmos da AC-1 à AC-3. [CLM-1251, DEC-0216]
- **AC-7** (US-1) Dado um registro de entrada da chave "FUNC0003202603" com os lançamentos salário 1.000,00, bônus −100,00, imposto federal 200,00 e dedução 900,00, quando a totalização de folha é executada, então o resumo da chave tem bruto 900,00, impostos 200,00, deduções 900,00 e líquido −200,00, e nenhum registro é rejeitado, nenhum valor é corrigido e nenhum aviso é registrado. [CLM-1254, DEC-0068, DEC-0213, DEC-0215]
- **AC-8** (US-1) Dado o registro R1 com a chave "ab-01  /2026XY" (14 caracteres, com letras minúsculas, espaços e símbolos) no lugar de "FUNC0001202603", quando a totalização de folha é executada, então o registro é processado como os demais: o resumo da chave "ab-01  /2026XY" tem os valores da AC-1 à AC-5, com o ID do funcionário "ab-01  /" e o período "2026XY". [CLM-1246, DEC-0068, DEC-0209, DEC-0213]
- **AC-9** (US-1) Dado, nesta ordem, um registro de entrada com a chave de 15 caracteres "FUNC00012026031" e o registro R2, quando a totalização de folha é executada, então nenhum resumo nem detalhe é gravado para o registro de chave de 15 caracteres, é registrado um erro de validação sem a chave, o resumo e os detalhes de R2 são gravados e a execução termina normalmente. [DEC-0079, DEC-0214]
- **AC-10** (US-2) Dado o registro de entrada R1, quando a totalização de folha é executada, então são gravados 9 detalhes do resumo da chave "FUNC0001202603", numerados de 001 a 009 na ordem dos lançamentos da entrada (001 salário 3.000,00 … 009 dedução 200,00), cada um com o ID do funcionário "FUNC0001", o período "202603", o tipo de pagamento e o valor do lançamento sem alteração, e a descrição do tipo dada pela tabela estática de tipos de pagamento, que é o nome do tipo (por exemplo, 001 com a descrição "salário"). [CLM-1257, CLM-1259, DEC-0209, DEC-0211]
- **AC-11** (US-2) Dado um registro de entrada da chave "FUNC0004202603" com os lançamentos, nesta ordem, bônus 100,00; salário 2.000,00; bônus 0,00; imposto federal 300,00, quando a totalização de folha é executada, então são gravados 4 detalhes: 001 bônus 100,00; 002 salário 2.000,00; 003 bônus 0,00; 004 imposto federal 300,00, sem ordenar por tipo nem por valor, sem juntar os dois bônus e sem omitir o lançamento de valor zero. [CLM-1259, DEC-0211, DEC-0213]
- **AC-12** (US-2) Dado, nesta ordem, um registro de entrada da chave "FUNC0005202603" com 1.000 lançamentos e o registro R2, quando a totalização de folha é executada, então nenhum resumo nem detalhe é gravado para a chave "FUNC0005202603", é registrado um erro sem a chave informando que o registro passa de 999 lançamentos, o resumo e os detalhes de R2 são gravados e a execução termina normalmente. [DEC-0214]
- **AC-13** (US-3) Dado o resumo da chave "FUNC0001202603" já gravado com bruto 9.999,00, impostos 1.000,00, deduções 0,00, líquido 8.999,00, horas 50,00 e 12 detalhes numerados de 001 a 012, e o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave passa a ter exatamente os valores da AC-1 à AC-5 (nada é somado aos valores anteriores) e a chave passa a ter só os 9 detalhes da AC-10. [CLM-1247, DEC-0066, DEC-0212]
- **AC-14** (US-1) Dado os registros de entrada R1 e R2, nesta ordem, quando a totalização de folha é executada, então o resumo da chave "FUNC0002202603" tem bruto 1.500,00, impostos 100,00, deduções 0,00, líquido 1.400,00 e horas 100,00, sem nenhum valor de R1, e os seus 2 detalhes são numerados 001 e 002. [CLM-1247, CLM-1257]
- **AC-15** (US-1) Dado nenhum registro de entrada de folha e o resumo da chave "FUNC0001202603" gravado numa execução anterior, quando a totalização de folha é executada, então nenhum resumo nem detalhe é criado, alterado ou excluído e a execução termina normalmente. [DEC-0210]
- **AC-16** (US-3) Dado os registros de entrada R1 e R2, nesta ordem, quando a leitura do segundo registro falha por motivo técnico, então a totalização registra um erro com a descrição técnica da falha e o total de registros lidos (1), sem chave nem valores, o resumo e os detalhes de R1 continuam gravados e a execução termina com erro, com código de retorno 16. [DEC-0022, DEC-0057, DEC-0058]
- **AC-17** (US-3) Dado o resumo da chave "FUNC0001202603" da AC-13 e os registros de entrada R1 e R2, nesta ordem, quando a gravação do resumo de R1 falha por motivo técnico, então a totalização registra um erro com a descrição técnica da falha, sem chave nem valores, o resumo e os 12 detalhes da chave "FUNC0001202603" ficam como estavam antes da execução, o resumo e os detalhes de R2 são gravados e a execução termina normalmente. [DEC-0073]
- **AC-18** (US-2) Dado um registro de entrada da chave "FUNC0006202603" com os lançamentos, nesta ordem, salário 1.000,00; comissão 50,00 (tipo que não está na tabela estática de tipos de pagamento); imposto federal 100,00, quando a totalização de folha é executada, então são gravados 3 detalhes: 001 salário 1.000,00; 002 comissão 50,00 com descrição em branco; 003 imposto federal 100,00, e o resumo da chave tem bruto 1.000,00, impostos 100,00, deduções 0,00 e líquido 900,00, sem nenhum registro recusado nem erro registrado. [DEC-0068, DEC-0211]
- **AC-19** (US-3) Dado, nesta ordem, o registro de entrada R1 e um segundo registro com a mesma chave "FUNC0001202603", horas regulares 100,00, horas extras 0,00 e os lançamentos salário 1.500,00 e imposto federal 100,00, quando a totalização de folha é executada, então o resumo da chave tem bruto 1.500,00, impostos 100,00, deduções 0,00, líquido 1.400,00 e horas 100,00, a chave tem só 2 detalhes, numerados 001 e 002, nenhum valor de R1 é somado e nenhum registro é recusado. [CLM-1247, DEC-0066, DEC-0212]

## Business rules
- **BR-1** Cada registro de entrada de folha é identificado por uma chave de 14 caracteres (PAYMENTKEY), a concatenação do ID do funcionário e do identificador do período de pagamento. O formato da chave não é validado: ela é usada exatamente como está, sem completar, cortar nem formatar. Uma chave com mais de 14 caracteres é recusada com erro de validação. (AC-1, AC-8, AC-9) [CLM-1244, CLM-1245, CLM-1246, DEC-0068, DEC-0079, DEC-0213, DEC-0217]
- **BR-2** O resumo de cada registro começa zerado: bruto, deduções, impostos e líquido partem de zero, e nada de outro registro, mesmo da mesma chave, nem de uma execução anterior entra nos seus totais. O ID do funcionário são os 8 primeiros caracteres da chave e o período os 6 últimos (AAAAMM, período mensal); os dois são copiados para o cabeçalho do resumo sem transformação. (AC-4, AC-8, AC-13, AC-14, AC-19) [CLM-1247, CLM-1248, DEC-0209, DEC-0212]
- **BR-3** O pagamento bruto é a soma de todos os lançamentos de salário, bônus, hora extra e adicional do registro. Um lançamento de tipo fora da tabela estática não entra no bruto. (AC-1, AC-7, AC-18) [CLM-1249, DEC-0211]
- **BR-4** Os impostos retidos são a soma dos lançamentos de imposto federal, estadual, local e de seguridade social do registro. Um lançamento de tipo fora da tabela estática não entra nos impostos. (AC-2, AC-7, AC-18) [CLM-1250, DEC-0211]
- **BR-5** As deduções são a soma dos lançamentos do tipo dedução do registro. O pagamento líquido é bruto − impostos retidos − deduções, calculado depois de agregados todos os lançamentos do registro. Nenhum valor negativo de bruto, impostos ou deduções é rejeitado ou corrigido, e o líquido pode ficar negativo. (AC-3, AC-7, AC-18) [CLM-1253, CLM-1254, DEC-0068, DEC-0213, DEC-0215]
- **BR-6** As horas trabalhadas são o total das horas regulares e extras do registro, limitado a 999,99 por registro: um total acima de 999,99 passa a 999,99 e as casas além da segunda são descartadas, nunca arredondadas, sem nenhum aviso. (AC-5, AC-6) [CLM-1251, DEC-0216]
- **BR-7** Cada lançamento do registro vira um detalhe do resumo, com o mesmo ID do funcionário e período do resumo, número de linha de 3 dígitos que começa em 001 e soma 1 a cada detalhe, tipo de pagamento, valor copiado sem alteração (inclusive zero ou negativo) e descrição tirada da tabela estática de tipos de pagamento. A tabela tem os nove tipos salário, bônus, hora extra, adicional, imposto federal, imposto estadual, imposto local, seguridade social e dedução, e a descrição de cada um é o seu nome; um lançamento de tipo fora da tabela vira detalhe com descrição em branco, sem recusa. Os detalhes são gravados na ordem exata da entrada, sem ordenação, filtro nem agrupamento. Um registro com mais de 999 lançamentos é recusado: não gera resumo nem detalhes. (AC-10, AC-11, AC-12, AC-14, AC-18) [CLM-1257, CLM-1259, DEC-0211, DEC-0213, DEC-0214]
- **BR-8** Cada chave tem um único resumo. Quando a chave já tem resumo, ele é substituído por inteiro pelo novo, e os detalhes que a chave tinha são substituídos pelos novos, inclusive quando vêm de um registro anterior da mesma execução: o último registro lido da chave vence. (AC-13, AC-19) [DEC-0066, DEC-0212]
- **BR-9** Um registro recusado (BR-1, BR-7) não gera resumo nem detalhes, deixa como estava o que a chave já tinha, é registrado como erro sem a chave e não interrompe a execução, que segue e termina normalmente. Não há limite de negócio para o número de registros por execução. (AC-9, AC-12) [DEC-0214]
- **BR-10** Cada execução é em lote, iniciada pela operação, e lê todos os Registros de entrada de folha que existem no sistema no momento da execução, sem marcá-los. Se a leitura de um registro de entrada falha, a totalização registra o erro e termina com código de retorno 16; o que já foi gravado fica gravado. Se a gravação do resumo ou dos detalhes de uma chave falha, a totalização registra o erro, a chave fica como estava antes da execução e a execução segue com o registro seguinte. Sem nenhum registro de entrada, a execução termina normalmente sem criar, alterar nem excluir nada. (AC-15, AC-16, AC-17) [DEC-0022, DEC-0057, DEC-0058, DEC-0073, DEC-0210]

## Non-functional requirements
- **NFR-1** [data] A totalização cria e substitui só os Resumos de folha (ENT-3) e os Detalhes de folha (ENT-4); lê os Registros de entrada de folha (ENT-1) e os seus lançamentos (ENT-2) sem alterá-los. São entidades novas, e o Registro de pagamento e os Totais de pagamento da funcionalidade 012 não mudam [DEC-0217]. Os valores monetários e as horas são decimais exatos com 2 casas [DEC-0048]. O resumo e os detalhes de uma chave são gravados juntos: ou todos mudam, ou nenhum (BR-10). Os dados ficam no banco relacional do sistema [DEC-0002]. (AC-13, AC-17)
- **NFR-2** [integration] Not applicable: a totalização não troca dados com outro sistema; lê os registros de entrada e grava os resumos e detalhes no próprio sistema, sem o IMS [DEC-0001].
- **NFR-3** [security] A chave e o ID do funcionário identificam uma pessoa e os valores de folha são dela: os erros registrados trazem só a descrição técnica da falha e totais de registros, nunca a chave, o ID do funcionário nem os valores. Testes e especificações usam só chaves e valores fictícios. (AC-9, AC-12, AC-16, AC-17)
- **NFR-4** [performance] Not applicable: o pedido não define meta de tempo nem de volume para a totalização.

## Use cases
- **UC-1** Executar a totalização de folha de pagamento (US-1, US-2, US-3) [CLM-1244, DEC-0208]
  - Actors: operação, que inicia a execução em lote, sem interação com usuário; o sistema. [DEC-0210]
  - Preconditions: existem, ou não, Registros de entrada de folha (ENT-1) e Resumos de folha (ENT-3) de execuções anteriores.
  - Main flow:
    1. A operação inicia a execução da totalização de folha. [DEC-0210]
    2. O sistema lê o próximo Registro de entrada de folha (ENT-1), na ordem da entrada, entre todos os que existem no momento da execução, sem marcá-lo. [CLM-1244, DEC-0210]
    3. O sistema zera um novo resumo e copia para o cabeçalho o ID do funcionário (8 primeiros caracteres da chave) e o período (6 últimos) do registro. [CLM-1247, CLM-1248, DEC-0209]
    4. O sistema soma os lançamentos (ENT-2) do registro em bruto, impostos retidos e deduções, calcula o líquido e as horas trabalhadas limitadas a 999,99, e monta um detalhe para cada lançamento, na ordem da entrada, numerado a partir de 001; um lançamento de tipo fora da tabela estática vira detalhe com descrição em branco e não entra em nenhum total. [CLM-1249, CLM-1250, CLM-1251, CLM-1253, CLM-1257, CLM-1259, DEC-0211]
    5. O sistema grava o Resumo de folha (ENT-3) e os Detalhes de folha (ENT-4) da chave, substituindo por inteiro o resumo e os detalhes que a chave já tinha, inclusive de um registro anterior da mesma execução, e volta ao passo 2. [DEC-0066, DEC-0212]
    6. Quando não há mais registros, a execução termina normalmente.
  - Alternative, from step 2: não há nenhum registro de entrada; o sistema termina normalmente sem criar, alterar nem excluir nada. [DEC-0210]
  - Exception, from step 2: a leitura do registro falha; o sistema registra o erro (ENT-5) com o total de registros lidos e termina com código de retorno 16; o que já foi gravado fica gravado. [DEC-0022, DEC-0057, DEC-0058]
  - Exception, from step 3: a chave tem mais de 14 caracteres; o sistema registra um erro de validação (ENT-5) sem a chave, não grava nada para o registro e volta ao passo 2. [DEC-0079, DEC-0214]
  - Exception, from step 4: o registro tem mais de 999 lançamentos; o sistema registra o erro (ENT-5) sem a chave, não grava nada para o registro e volta ao passo 2. [DEC-0214]
  - Exception, from step 5: a gravação falha; o sistema registra o erro (ENT-5), a chave fica como estava antes da execução e o sistema volta ao passo 2. [DEC-0073]
  - Postconditions: cada chave lida e não recusada tem um único resumo com os valores do último registro lido dela e só os detalhes desse registro; os Registros de entrada de folha continuam como estavam.

## Data
Entidades novas no projeto (ENT-1 a ENT-4), sem mudar o Registro de pagamento nem os Totais de pagamento da funcionalidade 012; a chave é o termo PAYMENTKEY do modelo de domínio [DEC-0217]. O Registro de erro (ENT-5) já está no modelo de domínio.
- **ENT-1** Registro de entrada de folha (lido da origem PAUTP0 no legado; traz a chave, as horas e uma lista ordenada de lançamentos) [CLM-1244, DEC-0211, DEC-0217]
  - Identity: a PAYMENTKEY
  - PAYMENTKEY: text, required, personal data (14 caracteres; ID do funcionário + identificador do período) [CLM-1245, DEC-0217]
  - horas regulares: decimal, required (2 casas) [CLM-1251]
  - horas extras: decimal, required (2 casas) [CLM-1251]
- **ENT-2** Lançamento de folha (componente do registro de entrada) [DEC-0211, DEC-0217]
  - Identity: o registro de entrada e a posição na entrada
  - registro de entrada: reference ENT-1, required
  - posição: number, required (ordem do lançamento na entrada) [CLM-1259]
  - tipo de pagamento: text, required (os tipos da tabela estática são salário, bônus, hora extra, adicional, imposto federal, imposto estadual, imposto local, seguridade social e dedução; um tipo fora da tabela é aceito sem validação) [CLM-1249, CLM-1250, DEC-0211]
  - valor: decimal, required (2 casas; pode ser zero ou negativo) [CLM-1254, DEC-0213]
- **ENT-3** Resumo de folha (PAUTSUM0 no legado) [DEC-0217]
  - Identity: a PAYMENTKEY; um por chave [DEC-0066, DEC-0212]
  - ID do funcionário: text, required, personal data (8 primeiros caracteres da chave) [CLM-1248, DEC-0209]
  - período de pagamento: text, required (6 últimos caracteres da chave, AAAAMM) [CLM-1248, DEC-0209]
  - pagamento bruto: decimal, required (2 casas) [CLM-1247, CLM-1249]
  - impostos retidos: decimal, required (2 casas) [CLM-1247, CLM-1250]
  - deduções: decimal, required (2 casas; soma dos lançamentos do tipo dedução) [CLM-1247, DEC-0215]
  - pagamento líquido: decimal, required (2 casas; pode ser negativo) [CLM-1247, CLM-1253]
  - horas trabalhadas: decimal, required (2 casas; máximo 999,99) [CLM-1251, DEC-0216]
- **ENT-4** Detalhe de folha [DEC-0217]
  - Identity: o resumo e o número da linha
  - resumo: reference ENT-3, required
  - ID do funcionário: text, required, personal data (8 primeiros caracteres da chave) [CLM-1257, DEC-0209]
  - período de pagamento: text, required (6 últimos caracteres da chave, AAAAMM) [CLM-1257, DEC-0209]
  - número da linha: text, required (3 dígitos, de "001" a "999") [CLM-1257, DEC-0214]
  - tipo de pagamento: text, required (copiado do lançamento, ENT-2) [CLM-1257, DEC-0211]
  - valor: decimal, required (copiado do lançamento sem alteração, inclusive zero ou negativo) [CLM-1257, DEC-0213]
  - descrição: text, optional (da tabela estática de tipos de pagamento, igual ao nome do tipo; em branco para tipo fora da tabela) [CLM-1257, DEC-0211]
- **ENT-5** Registro de erro (só nas falhas e recusas)
  - Identity: none
  - mensagem: text, required
  - descrição técnica da falha: text, optional
  - total de registros lidos: number, optional

## Out of scope
- Validar os registros de entrada além da BR-1: formato da chave, sinal ou faixa dos valores, coerência entre lançamentos e horas, período válido, tipo de pagamento fora da tabela. Recusar valor negativo ou deixar de gravar detalhe de valor zero: a DEC-0042 não vale para a folha. [CLM-1246, CLM-1254, DEC-0068, DEC-0211, DEC-0213]
- Receber, carregar, registrar, alterar, ordenar ou excluir Registros de entrada de folha; marcá-los como já totalizados; receber um lote de outro sistema. [DEC-0210]
- Calcular impostos, alíquotas, encargos ou deduções a partir de regras de folha: os valores vêm prontos na entrada.
- Somar o resumo novo ao que a chave já tinha, ou guardar versões anteriores do resumo e dos detalhes. [DEC-0066]
- Acumular num só resumo os registros da mesma chave lidos na mesma execução, ou recusar o segundo registro da chave. [DEC-0212]
- Arredondar as horas, registrar aviso quando passam de 999,99, ou cortar os dígitos mais altos como o legado. [DEC-0216]
- Numerar detalhes além de 999 (com 4 dígitos), ou terminar a execução no primeiro registro recusado. [DEC-0214]
- Mudar os Registros de pagamento e os Totais de pagamento da funcionalidade 012, ou estendê-los para a folha, ou qualquer funcionalidade de autorização. [DEC-0217]
- O resto do domínio de folha e pagamentos: interpretar a chave além de separar o ID do funcionário e o período, dígito verificador EAN13, pagamento ao funcionário. [DEC-0208]
- Consultar, exibir ou exportar resumos e detalhes; relatório ao fim da execução.
- Histórico ou trilha de auditoria das mudanças, e notificações.
- Agendar as execuções; tela ou operação para iniciar, acompanhar ou interromper a totalização; mudar parâmetros durante uma execução. [DEC-0210]
- Várias execuções ao mesmo tempo, ou várias instâncias repartindo os registros.
- Manter o nome PAUTBUNL, a origem PAUTP0, PSB ou chamadas do IMS, porque o IMS é removido no sistema novo. [DEC-0001]

## Open questions
- [x] **Q-1** Decision: a totalização de folha, e só ela, entra no escopo, substituindo a DEC-0009 só para ela; o resto do domínio de folha continua fora. [DEC-0208]
- [x] **Q-2** Decision: o registro de entrada, o lançamento, o resumo e o detalhe de folha são entidades novas (ENT-1 a ENT-4), sem mudar as da funcionalidade 012; a chave usa o termo PAYMENTKEY. [DEC-0217]
- [x] **Q-3** Decision: o registro traz a chave, as horas regulares e extras e uma lista ordenada de lançamentos com tipo e valor; a tabela estática tem os nove tipos nomeados pelos claims, com o nome como descrição; um detalhe por lançamento; um tipo fora da tabela vira detalhe com descrição em branco e não entra em nenhum total, sem validação. [DEC-0211]
- [x] **Q-4** Decision: as deduções são a soma dos lançamentos do tipo dedução. [DEC-0215]
- [x] **Q-5** Decision: ID do funcionário nos 8 primeiros caracteres da chave e período nos 6 últimos (AAAAMM, período mensal). [DEC-0209]
- [x] **Q-6** Decision: cada registro gera o resumo e os detalhes da sua chave, substituindo por inteiro o que a chave tinha, inclusive de um registro anterior da mesma execução (o último vence). [DEC-0212]
- [x] **Q-7** Decision: o total de horas acima de 999,99 passa a 999,99 e as casas além da segunda são descartadas sem arredondar, sem aviso. [DEC-0216]
- [x] **Q-8** Decision: mantém o legado: nenhum valor negativo é rejeitado, a chave não tem o formato validado e os lançamentos de valor zero viram detalhes; a DEC-0042 não vale para a folha. [DEC-0213]
- [x] **Q-9** Decision: máximo de 999 lançamentos por registro; o registro com mais de 999 lançamentos ou chave com mais de 14 caracteres não gera nada, é registrado como erro sem a chave e a execução segue e termina normalmente; sem limite de negócio para o número de registros por execução. [DEC-0214]
- [x] **Q-10** Decision: execução em lote, sem interação com usuário, iniciada pela operação, com código de retorno conforme a DEC-0022; cada execução lê todos os Registros de entrada de folha que existem no momento, sem marcá-los; sem registros, termina normalmente sem mudar nada. [DEC-0210]
