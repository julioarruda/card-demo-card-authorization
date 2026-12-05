# Spec: Totalização de folha de pagamento

- **Feature:** 013-totalizacao-de-folha-de-pagamento
- **Source:** `specs/013-totalizacao-de-folha-de-pagamento/request.md` (pedido de negócio), proposta P-020 da capacidade CAP-008 e decisões do projeto em `context.md`
- **Date:** 2026-12-05
- **Format:** spec-3

## Problem
O sistema não gera hoje nenhum resumo da folha de pagamento. O pedido é uma execução que lê os registros de entrada de folha, cada um identificado por uma chave de funcionário e período, e gera para cada um o resumo: pagamento bruto como soma dos componentes de remuneração, impostos retidos, deduções, pagamento líquido (bruto menos impostos e deduções) e horas trabalhadas limitadas a 999,99. Cada componente lido vira um detalhe, gravado na ordem da entrada e numerado a partir de 001.

A DEC-0009 pôs fora do escopo os claims de "funcionário e período, PAYMENTKEY, item de pagamento", e a proposta P-020 pede justamente que esta funcionalidade cubra os claims de folha CLM-1244 a CLM-1259. Esse conflito está na Q-1; esta spec é escrita supondo que a folha entra no escopo, e cai inteira se a resposta for manter a DEC-0009.

## Users and goals
- **Operação** (quem executa a totalização de folha): quer que cada execução deixe, para cada chave de funcionário e período lida, um resumo com bruto, impostos, deduções, líquido e horas, e os detalhes que o compõem, sem corrigir nem rejeitar os valores da entrada.

Nesta spec os valores dos exemplos estão no formato brasileiro (3.000,00 = três mil) e os dados são fictícios. As chaves dos exemplos têm 14 caracteres; a divisão em ID do funcionário (8 primeiros caracteres) e período (6 últimos) segue a recomendação da Q-5.

Registros de entrada usados nos exemplos:
- **R1**: chave "FUNC0001202603"; horas regulares 160,00; horas extras 10,50; lançamentos, nesta ordem: salário 3.000,00; bônus 500,00; hora extra 250,00; adicional 100,00; imposto federal 400,00; imposto estadual 150,00; imposto local 50,00; seguridade social 300,00; dedução 200,00.
- **R2**: chave "FUNC0002202603"; horas regulares 100,00; horas extras 0,00; lançamentos, nesta ordem: salário 1.500,00; imposto federal 100,00.

## User stories
- **US-1** Como operação, quero que a execução leia os registros de entrada de folha e gere, para cada chave de funcionário e período, um resumo com pagamento bruto, impostos retidos, deduções, pagamento líquido e horas trabalhadas, para conhecer os valores de cada funcionário no período. [CLM-1244, CLM-1245]
- **US-2** Como operação, quero que cada lançamento do registro de entrada seja gravado como um detalhe do resumo, na ordem da entrada e numerado a partir de 001, para conferir de que o resumo é composto. [CLM-1257, CLM-1259]
- **US-3** Como operação, quero que uma nova execução substitua por inteiro o resumo e os detalhes da chave, e que as falhas de leitura e de gravação fiquem registradas, para poder repetir a execução sem misturar valores. [DEC-0066]

## Acceptance criteria
- **AC-1** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então é gravado o resumo da chave "FUNC0001202603" com pagamento bruto 3.850,00 (salário 3.000,00 + bônus 500,00 + hora extra 250,00 + adicional 100,00). [CLM-1244, CLM-1249]
- **AC-2** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave "FUNC0001202603" tem impostos retidos 900,00 (imposto federal 400,00 + estadual 150,00 + local 50,00 + seguridade social 300,00). [CLM-1250]
- **AC-3** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave "FUNC0001202603" tem deduções 200,00 e pagamento líquido 2.750,00 (3.850,00 − 900,00 − 200,00). [CLM-1253]
- **AC-4** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o cabeçalho do resumo tem o ID do funcionário "FUNC0001" e o período "202603", exatamente como estão na entrada, sem nenhuma transformação. [CLM-1245, CLM-1248]
- **AC-5** (US-1) Dado o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave "FUNC0001202603" tem horas trabalhadas 170,50 (160,00 regulares + 10,50 extras). [CLM-1251]
- **AC-6** (US-1) Dado o registro R1 com horas regulares 900,00 e horas extras 150,00, quando a totalização de folha é executada, então o resumo da chave tem horas trabalhadas 999,99, e o bruto, os impostos, as deduções e o líquido são os mesmos da AC-1 à AC-3. [CLM-1251]
- **AC-7** (US-1) Dado um registro de entrada da chave "FUNC0003202603" com os lançamentos salário 1.000,00, bônus −100,00, imposto federal 200,00 e dedução 900,00, quando a totalização de folha é executada, então o resumo da chave tem bruto 900,00, impostos 200,00, deduções 900,00 e líquido −200,00, e nenhum registro é rejeitado, nenhum valor é corrigido e nenhum aviso é registrado. [CLM-1254, DEC-0068]
- **AC-8** (US-1) Dado o registro R1 com a chave "ab-01  /2026XY" (14 caracteres, com letras minúsculas, espaços e símbolos) no lugar de "FUNC0001202603", quando a totalização de folha é executada, então o registro é processado como os demais: o resumo da chave "ab-01  /2026XY" tem os valores da AC-1 à AC-5, com o ID do funcionário "ab-01  /" e o período "2026XY". [CLM-1246, DEC-0068]
- **AC-9** (US-1) Dado, nesta ordem, um registro de entrada com a chave de 15 caracteres "FUNC00012026031" e o registro R2, quando a totalização de folha é executada, então nenhum resumo nem detalhe é gravado para o registro de chave de 15 caracteres, é registrado um erro de validação sem a chave, e o resumo e os detalhes de R2 são gravados. [DEC-0079]
- **AC-10** (US-2) Dado o registro de entrada R1, quando a totalização de folha é executada, então são gravados 9 detalhes do resumo da chave "FUNC0001202603", numerados de 001 a 009 na ordem dos lançamentos da entrada (001 salário 3.000,00 … 009 dedução 200,00), cada um com o ID do funcionário "FUNC0001", o período "202603", o tipo de pagamento e o valor do lançamento sem alteração, e a descrição do tipo dada pela tabela estática de tipos de pagamento. [CLM-1257, CLM-1259]
- **AC-11** (US-2) Dado um registro de entrada da chave "FUNC0004202603" com os lançamentos, nesta ordem, bônus 100,00; salário 2.000,00; bônus 0,00; imposto federal 300,00, quando a totalização de folha é executada, então são gravados 4 detalhes: 001 bônus 100,00; 002 salário 2.000,00; 003 bônus 0,00; 004 imposto federal 300,00, sem ordenar por tipo nem por valor, sem juntar os dois bônus e sem omitir o lançamento de valor zero. [CLM-1259]
- **AC-12** (US-2) Dado, nesta ordem, um registro de entrada da chave "FUNC0005202603" com 1.000 lançamentos e o registro R2, quando a totalização de folha é executada, então nenhum resumo nem detalhe é gravado para a chave "FUNC0005202603", é registrado um erro sem a chave informando que o registro passa de 999 lançamentos, e o resumo e os detalhes de R2 são gravados.
- **AC-13** (US-3) Dado o resumo da chave "FUNC0001202603" já gravado com bruto 9.999,00, impostos 1.000,00, deduções 0,00, líquido 8.999,00, horas 50,00 e 12 detalhes numerados de 001 a 012, e o registro de entrada R1, quando a totalização de folha é executada, então o resumo da chave passa a ter exatamente os valores da AC-1 à AC-5 (nada é somado aos valores anteriores) e a chave passa a ter só os 9 detalhes da AC-10. [CLM-1247, DEC-0066]
- **AC-14** (US-1) Dado os registros de entrada R1 e R2, nesta ordem, quando a totalização de folha é executada, então o resumo da chave "FUNC0002202603" tem bruto 1.500,00, impostos 100,00, deduções 0,00, líquido 1.400,00 e horas 100,00, sem nenhum valor de R1, e os seus 2 detalhes são numerados 001 e 002. [CLM-1247, CLM-1257]
- **AC-15** (US-1) Dado nenhum registro de entrada de folha e o resumo da chave "FUNC0001202603" gravado numa execução anterior, quando a totalização de folha é executada, então nenhum resumo nem detalhe é criado, alterado ou excluído e a execução termina normalmente.
- **AC-16** (US-3) Dado os registros de entrada R1 e R2, nesta ordem, quando a leitura do segundo registro falha por motivo técnico, então a totalização registra um erro com a descrição técnica da falha e o total de registros lidos (1), sem chave nem valores, o resumo e os detalhes de R1 continuam gravados e a execução termina com erro, com código de retorno 16. [DEC-0022, DEC-0057, DEC-0058]
- **AC-17** (US-3) Dado o resumo da chave "FUNC0001202603" da AC-13 e os registros de entrada R1 e R2, nesta ordem, quando a gravação do resumo de R1 falha por motivo técnico, então a totalização registra um erro com a descrição técnica da falha, sem chave nem valores, o resumo e os 12 detalhes da chave "FUNC0001202603" ficam como estavam antes da execução, o resumo e os detalhes de R2 são gravados e a execução termina normalmente. [DEC-0073]

## Business rules
- **BR-1** Cada registro de entrada de folha é identificado por uma chave de 14 caracteres, a concatenação do ID do funcionário e do identificador do período de pagamento. O formato da chave não é validado: ela é usada exatamente como está, sem completar, cortar nem formatar. Uma chave com mais de 14 caracteres é recusada com erro de validação. (AC-1, AC-8, AC-9) [CLM-1244, CLM-1245, CLM-1246, DEC-0068, DEC-0079]
- **BR-2** O resumo de cada registro começa zerado: bruto, deduções, impostos e líquido partem de zero, e nada de outro registro nem de uma execução anterior entra nos seus totais. O ID do funcionário e o período do registro de entrada são copiados para o cabeçalho do resumo sem transformação. (AC-4, AC-13, AC-14) [CLM-1247, CLM-1248]
- **BR-3** O pagamento bruto é a soma de todos os lançamentos de salário, bônus, hora extra e adicionais do registro. (AC-1, AC-7) [CLM-1249]
- **BR-4** Os impostos retidos são a soma dos lançamentos de imposto federal, estadual, local e de seguridade social do registro. (AC-2, AC-7) [CLM-1250]
- **BR-5** O pagamento líquido é bruto − impostos retidos − deduções, calculado depois de agregados todos os lançamentos do registro. Nenhum valor negativo de bruto, impostos ou deduções é rejeitado ou corrigido, e o líquido pode ficar negativo. (AC-3, AC-7) [CLM-1253, CLM-1254, DEC-0068]
- **BR-6** As horas trabalhadas são o total das horas regulares e extras do registro, limitado a 999,99 por registro; o excedente é truncado, nunca arredondado. (AC-5, AC-6) [CLM-1251]
- **BR-7** Cada lançamento do registro vira um detalhe do resumo, com o mesmo ID do funcionário e período do resumo, número de linha de 3 dígitos que começa em 001 e soma 1 a cada detalhe, tipo de pagamento, valor copiado sem alteração e descrição tirada da tabela estática de tipos de pagamento. Os detalhes são gravados na ordem exata da entrada, sem ordenação, filtro nem agrupamento. Um registro com mais de 999 lançamentos é recusado: não gera resumo nem detalhes. (AC-10, AC-11, AC-12, AC-14) [CLM-1257, CLM-1259]
- **BR-8** Cada chave tem um único resumo. Quando a chave já tem resumo, ele é substituído por inteiro pelo novo, e os detalhes que a chave tinha são substituídos pelos novos. (AC-13) [DEC-0066]
- **BR-9** Um registro recusado (BR-1, BR-7) não gera resumo nem detalhes, deixa como estava o que a chave já tinha, é registrado como erro sem a chave e não interrompe a execução. (AC-9, AC-12)
- **BR-10** Se a leitura de um registro de entrada falha, a totalização registra o erro e termina com código de retorno 16; o que já foi gravado fica gravado. Se a gravação do resumo ou dos detalhes de uma chave falha, a totalização registra o erro, a chave fica como estava antes da execução e a execução segue com o registro seguinte. Sem nenhum registro de entrada, a execução termina normalmente sem criar, alterar nem excluir nada. (AC-15, AC-16, AC-17) [DEC-0022, DEC-0057, DEC-0058, DEC-0073]

## Non-functional requirements
- **NFR-1** [data] A totalização cria e substitui só os Resumos de folha (ENT-3) e os Detalhes de folha (ENT-4); lê os Registros de entrada de folha (ENT-1) e os seus lançamentos (ENT-2) sem alterá-los. Os valores monetários e as horas são decimais exatos com 2 casas [DEC-0048]. O resumo e os detalhes de uma chave são gravados juntos: ou todos mudam, ou nenhum (BR-10). Os dados ficam no banco relacional do sistema [DEC-0002]. (AC-13, AC-17)
- **NFR-2** [integration] Not applicable: a totalização não troca dados com outro sistema; lê os registros de entrada e grava os resumos e detalhes no próprio sistema, sem o IMS [DEC-0001].
- **NFR-3** [security] A chave e o ID do funcionário identificam uma pessoa e os valores de folha são dela: os erros registrados trazem só a descrição técnica da falha e totais de registros, nunca a chave, o ID do funcionário nem os valores. Testes e especificações usam só chaves e valores fictícios. (AC-9, AC-12, AC-16, AC-17)
- **NFR-4** [performance] Not applicable: o pedido não define meta de tempo nem de volume para a totalização.

## Use cases
- **UC-1** Executar a totalização de folha de pagamento (US-1, US-2, US-3) [CLM-1244]
  - Actors: operação, que inicia a execução em lote, sem interação com usuário; o sistema.
  - Preconditions: existem, ou não, Registros de entrada de folha (ENT-1) e Resumos de folha (ENT-3) de execuções anteriores.
  - Main flow:
    1. A operação inicia a execução da totalização de folha.
    2. O sistema lê o próximo Registro de entrada de folha (ENT-1), na ordem da entrada. [CLM-1244]
    3. O sistema zera um novo resumo e copia para o cabeçalho o ID do funcionário e o período do registro. [CLM-1247, CLM-1248]
    4. O sistema soma os lançamentos (ENT-2) do registro em bruto, impostos retidos e deduções, calcula o líquido e as horas trabalhadas limitadas a 999,99, e monta um detalhe para cada lançamento, na ordem da entrada, numerado a partir de 001. [CLM-1249, CLM-1250, CLM-1251, CLM-1253, CLM-1257, CLM-1259]
    5. O sistema grava o Resumo de folha (ENT-3) e os Detalhes de folha (ENT-4) da chave, substituindo por inteiro o resumo e os detalhes que a chave já tinha, e volta ao passo 2. [DEC-0066]
    6. Quando não há mais registros, a execução termina normalmente.
  - Alternative, from step 2: não há nenhum registro de entrada; o sistema termina normalmente sem criar, alterar nem excluir nada.
  - Exception, from step 2: a leitura do registro falha; o sistema registra o erro (ENT-5) com o total de registros lidos e termina com código de retorno 16; o que já foi gravado fica gravado. [DEC-0022, DEC-0057, DEC-0058]
  - Exception, from step 3: a chave tem mais de 14 caracteres; o sistema registra um erro de validação (ENT-5) sem a chave, não grava nada para o registro e volta ao passo 2. [DEC-0079]
  - Exception, from step 4: o registro tem mais de 999 lançamentos; o sistema registra o erro (ENT-5) sem a chave, não grava nada para o registro e volta ao passo 2.
  - Exception, from step 5: a gravação falha; o sistema registra o erro (ENT-5), a chave fica como estava antes da execução e o sistema volta ao passo 2. [DEC-0073]
  - Postconditions: cada chave lida e não recusada tem um único resumo com os valores do último registro lido dela e só os detalhes desse registro; os Registros de entrada de folha continuam como estavam.

## Data
Entidades novas no projeto (ENT-1 a ENT-4), sujeitas à Q-2; o Registro de erro (ENT-5) já está no modelo de domínio.
- **ENT-1** Registro de entrada de folha (lido da origem PAUTP0 no legado) [CLM-1244]
  - Identity: a chave de funcionário e período
  - chave: text, required, personal data (14 caracteres; ID do funcionário + identificador do período) [CLM-1245]
  - horas regulares: decimal, required (2 casas) [CLM-1251]
  - horas extras: decimal, required (2 casas) [CLM-1251]
- **ENT-2** Lançamento de folha (componente do registro de entrada)
  - Identity: o registro de entrada e a posição na entrada
  - registro de entrada: reference ENT-1, required
  - posição: number, required (ordem do lançamento na entrada) [CLM-1259]
  - tipo de pagamento: enumeration, required, allowed: salário | bônus | hora extra | adicional | imposto federal | imposto estadual | imposto local | seguridade social | dedução (lista sujeita à Q-3) [CLM-1249, CLM-1250]
  - valor: decimal, required (2 casas; pode ser zero ou negativo) [CLM-1254]
- **ENT-3** Resumo de folha (PAUTSUM0 no legado)
  - Identity: a chave de funcionário e período; um por chave [DEC-0066]
  - ID do funcionário: text, required, personal data [CLM-1248]
  - período de pagamento: text, required [CLM-1248]
  - pagamento bruto: decimal, required (2 casas) [CLM-1247, CLM-1249]
  - impostos retidos: decimal, required (2 casas) [CLM-1247, CLM-1250]
  - deduções: decimal, required (2 casas) [CLM-1247]
  - pagamento líquido: decimal, required (2 casas; pode ser negativo) [CLM-1247, CLM-1253]
  - horas trabalhadas: decimal, required (2 casas; máximo 999,99) [CLM-1251]
- **ENT-4** Detalhe de folha
  - Identity: o resumo e o número da linha
  - resumo: reference ENT-3, required
  - ID do funcionário: text, required, personal data [CLM-1257]
  - período de pagamento: text, required [CLM-1257]
  - número da linha: text, required (3 dígitos, de "001" a "999") [CLM-1257]
  - tipo de pagamento: enumeration, required, allowed: os mesmos do ENT-2 [CLM-1257]
  - valor: decimal, required (copiado do lançamento sem alteração) [CLM-1257]
  - descrição: text, required (da tabela estática de tipos de pagamento) [CLM-1257]
- **ENT-5** Registro de erro (só nas falhas e recusas)
  - Identity: none
  - mensagem: text, required
  - descrição técnica da falha: text, optional
  - total de registros lidos: number, optional

## Out of scope
- Validar os registros de entrada além da BR-1: formato da chave, sinal ou faixa dos valores, coerência entre lançamentos e horas, período válido. [CLM-1246, CLM-1254, DEC-0068]
- Receber, carregar, registrar, alterar, ordenar ou excluir Registros de entrada de folha; marcá-los como já totalizados; receber um lote de outro sistema.
- Calcular impostos, alíquotas, encargos ou deduções a partir de regras de folha: os valores vêm prontos na entrada.
- Somar o resumo novo ao que a chave já tinha, ou guardar versões anteriores do resumo e dos detalhes. [DEC-0066]
- Arredondar as horas, ou avisar quando passam de 999,99.
- Mudar os Registros de pagamento e os Totais de pagamento da funcionalidade 012, ou qualquer funcionalidade de autorização.
- O resto do domínio de folha e pagamentos: interpretar a chave além de separar o ID do funcionário e o período, dígito verificador EAN13, pagamento ao funcionário.
- Consultar, exibir ou exportar resumos e detalhes; relatório ao fim da execução.
- Histórico ou trilha de auditoria das mudanças, e notificações.
- Agendar as execuções; tela ou operação para iniciar, acompanhar ou interromper a totalização; mudar parâmetros durante uma execução.
- Várias execuções ao mesmo tempo, ou várias instâncias repartindo os registros.
- Manter o nome PAUTBUNL, a origem PAUTP0, PSB ou chamadas do IMS, porque o IMS é removido no sistema novo. [DEC-0001]

## Open questions
- [ ] **Q-1** A totalização de folha pertence ao escopo, apesar da DEC-0009? A DEC-0009 pôs fora do escopo os claims de "funcionário e período, PAYMENTKEY, item de pagamento" (citando CLM-1255 e CLM-1256, do mesmo grupo), e a proposta P-020 da capacidade CAP-008 pede esta funcionalidade cobrindo CLM-1244 a CLM-1259. Opções: (a) trazer para o escopo esta totalização de folha, e só ela, substituindo a DEC-0009 só para ela; o resto do domínio de folha continua fora; (b) manter a DEC-0009: esta funcionalidade não é feita e a spec é descartada. **Recommendation:** (a), porque o pedido e a proposta aceita pedem exatamente esta totalização, e a funcionalidade 012 já fez o mesmo para a totalização de pagamentos por chave; substitui a DEC-0009 (supersedes DEC-0009, só para esta totalização). Affects todas as AC e BR.
- [ ] **Q-2** O registro de entrada, o resumo e o detalhe de folha são entidades novas ou estendem o Registro de pagamento e os Totais de pagamento da funcionalidade 012? O modelo de domínio não tem entidades de folha; os Totais de pagamento têm contagem, crédito, débito e líquido somados a cada execução, e o Registro de pagamento tem só chave, valor e tipo crédito/débito. Opções: (a) entidades novas (ENT-1 a ENT-4), sem mudar as da 012; (b) estender o Registro de pagamento e os Totais de pagamento (beyond the request: muda as entidades e o comportamento da 012, que soma os totais a cada execução, ao contrário da substituição da DEC-0066, e exige refazer os testes dela). Em ambas, a chave de 14 caracteres é o mesmo conceito do termo PAYMENTKEY do modelo de domínio. **Recommendation:** (a), e usar o termo PAYMENTKEY para a chave, porque é o que o pedido precisa sem tocar na 012. Affects ENT-1 a ENT-4, NFR-1.
- [ ] **Q-3** Como é o registro de entrada, quais são os tipos de pagamento e qual é a tabela estática de descrições (CLM-1249, CLM-1250, CLM-1257, CLM-1259)? Os claims falam em "campos" de salário, bônus, hora extra e adicionais, mas também em detalhes gravados "sem filtro nem agrupamento", o que pede lançamentos que se repetem. Opções: (a) o registro traz a chave, as horas regulares e extras e uma lista ordenada de lançamentos com tipo e valor; os tipos são os nove que os claims nomeiam (salário, bônus, hora extra, adicional, imposto federal, imposto estadual, imposto local, seguridade social, dedução) e a descrição de cada um é o seu nome; um detalhe por lançamento; (b) o registro traz um campo fixo por componente, e cada campo vira um detalhe numa ordem fixa. Um lançamento de tipo fora da tabela: (a1) é copiado para o detalhe com descrição em branco e não entra em nenhum total, sem validação, como diz a DEC-0068; (a2) o registro é recusado como na BR-9. **Recommendation:** (a) com (a1), porque é a leitura que atende "na ordem da entrada, sem agrupamento" e não acrescenta validação; uma pessoa aprova ou muda a lista e as descrições. Affects AC-1, AC-2, AC-3, AC-10, AC-11, BR-3, BR-4, BR-7, ENT-1, ENT-2, ENT-4.
- [ ] **Q-4** Quais lançamentos compõem as deduções? O CLM-1253 tira as deduções do bruto e o CLM-1247 tem um total de deduções no resumo, mas nenhum claim diz o que é dedução. Opções: (a) a soma dos lançamentos do tipo "dedução"; (b) a soma de todo lançamento que não é remuneração nem imposto. **Recommendation:** (a), porque é o menor conjunto explícito e não depende da lista inteira de tipos. Affects AC-3, AC-7, BR-5.
- [ ] **Q-5** Como a chave de 14 caracteres se divide em ID do funcionário e identificador do período (CLM-1245, CLM-1248)? Os claims dizem só que é a concatenação dos dois. **Recommendation:** ID do funcionário nos 8 primeiros caracteres e período nos 6 últimos (AAAAMM, período mensal), como nos exemplos de chave da funcionalidade 012; uma pessoa aprova ou muda as posições. Affects AC-4, AC-8, AC-10, BR-2, ENT-3, ENT-4.
- [ ] **Q-6** O que acontece quando dois registros da mesma chave aparecem na mesma execução, e o que acontece com os detalhes numa reexecução? A DEC-0066 manda sobrescrever o resumo por inteiro na reexecução e o CLM-1247 zera o resumo antes de cada registro, mas nada fala dos detalhes já gravados nem de chaves repetidas na entrada; o CLM-1245 diz que a chave identifica unicamente o funcionário e o período. Opções: (a) cada registro gera o resumo e os detalhes da sua chave, substituindo por inteiro o que a chave tinha, inclusive de um registro anterior da mesma execução (o último vence); (b) acumular os registros da mesma chave num só resumo (beyond the request: contraria a DEC-0066 e o CLM-1247, e pede uma regra para o limite de horas entre registros e para a numeração dos detalhes); (c) recusar o segundo registro da chave (beyond the request: acrescenta uma validação). **Recommendation:** (a), porque segue a DEC-0066 e o CLM-1247 sem regra nova. Affects AC-13, BR-2, BR-8, UC-1.
- [ ] **Q-7** O que é "limitadas a 999,99 horas, truncadas, não arredondadas" (CLM-1251)? Opções: (a) o total acima de 999,99 passa a 999,99 e as casas além da segunda são descartadas sem arredondar, sem aviso; (b) como em (a) e registrar um aviso quando o total passa de 999,99 (beyond the request: acrescenta registro e regra de log); (c) reproduzir o corte dos dígitos mais altos do legado (1.050,00 viraria 50,00), que contraria o "limitadas a 999,99" do pedido. **Recommendation:** (a), porque é o que o pedido diz ("limitadas a 999,99") sem nada a mais. Affects AC-5, AC-6, BR-6.
- [ ] **Q-8** O sistema novo mantém os comportamentos do legado de não validar o formato da chave (CLM-1246) e não validar valores negativos (CLM-1254), e grava detalhes de valor zero (CLM-1259, sem filtro)? A DEC-0068 decidiu "sem validação, com cópia fiel", mas a DEC-0042 decidiu "rejeitar negativos e inválidos e não gravar zeros" para valores monetários, citando um claim de detalhe de folha (CLM-1258). Opções: (a) manter o legado: nenhum valor negativo é rejeitado e os lançamentos de valor zero viram detalhes; a DEC-0042 não vale para a folha; (b) aplicar a DEC-0042: recusar o registro com valor negativo e não gravar detalhe de valor zero, o que muda a numeração dos detalhes. **Recommendation:** (a), porque segue a DEC-0068, os claims que esta funcionalidade cobre e a escolha da funcionalidade 012 para os Registros de pagamento, e não acrescenta validação (supersedes DEC-0042, só para a folha). Affects AC-7, AC-8, AC-11, BR-1, BR-5, BR-7.
- [ ] **Q-9** Quais limites valem e como um registro fora deles é recusado? O número da linha tem 3 dígitos (CLM-1257), então cabem até 999 detalhes por resumo, e a DEC-0079 manda rejeitar a chave com mais de 14 caracteres, sem dizer o que acontece com o resto da execução. Opções: (a) máximo de 999 lançamentos por registro; o registro com mais de 999 lançamentos ou chave com mais de 14 caracteres não gera nada, é registrado como erro sem a chave e a execução segue e termina normalmente, como o descarte com registro da DEC-0064; (b) numerar além de 999 com 4 dígitos (beyond the request: muda o formato "001" do pedido); (c) terminar a execução com código de retorno 16 no primeiro registro recusado. Sem limite de negócio para o número de registros por execução, como na funcionalidade 012. **Recommendation:** (a), porque recusa só o registro inválido e segue o modo como o projeto já descarta registros inválidos em lote. Affects AC-9, AC-12, BR-7, BR-9, UC-1.
- [ ] **Q-10** Como a totalização é iniciada e quais registros cada execução lê? O CLM-1244 diz só que os registros vêm da origem PAUTP0, e o IMS é removido (DEC-0001). Opções: (a) execução em lote, sem interação com usuário, iniciada pela operação como o purge da 011 e a totalização da 012, com código de retorno conforme a DEC-0022; cada execução lê todos os Registros de entrada de folha que existem no sistema no momento da execução, sem marcá-los; sem registros, termina normalmente sem mudar nada; (b) como em (a) e com agendamento ou marcação dos registros já processados (beyond the request: acrescenta agenda ou estado nos registros de entrada). **Recommendation:** (a), porque o pedido descreve só a leitura e a geração do resumo. Affects AC-15, BR-10, UC-1.
