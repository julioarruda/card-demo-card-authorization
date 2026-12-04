# Spec: Estrutura e índice dos registros de fraude

- **Feature:** 006-estrutura-e-indice-dos-registros-de-fraude
- **Source:** `specs/006-estrutura-e-indice-dos-registros-de-fraude/request.md` (pedido de negócio) e regras do legado Card Authorization (IMS/DB2/MQ) em `context.md` (proposta P-013 da capacidade CAP-003)
- **Date:** 2026-12-04
- **Format:** spec-3

## Problem
No legado, a tabela de fraude guarda, para cada evento de autorização de cartão, os dados do cartão, da transação, do estabelecimento e do ponto de venda, além dos indicadores de correspondência e de fraude [CLM-0523, CLM-0983]. Um índice único com nome próprio, XAUTHFRD, combina o número do cartão (em ordem crescente) e o timestamp da autorização (em ordem decrescente). Ele impede dois registros para o mesmo cartão no mesmo instante e põe a autorização mais recente de cada cartão em primeiro lugar [CLM-1066, CLM-1067, CLM-1069]. As fontes pedem que o esquema dessa tabela seja replicado com tipos, tamanhos, obrigatoriedade e estrutura de índice [CLM-0524]. Também pedem que o domínio F/R do indicador de fraude e o nome do índice sejam preservados [CLM-0530, CLM-1074].

O sistema novo já grava o Registro de fraude pelo registro por evento (funcionalidade 004) e pela marcação de fraude (funcionalidade 005). Mas a estrutura desse registro e a estrutura que garante a unicidade ainda não foram especificadas como requisito próprio, e hoje elas diferem do legado em pontos visíveis:
- faltam campos do legado;
- alguns campos não têm o tamanho do legado;
- a unicidade não tem o nome XAUTHFRD exatamente;
- a ordem decrescente do timestamp não está definida.

Por decisão, duas dessas diferenças são aceitas e permanecem: os campos que hoje não têm limite de tamanho continuam sem limite [DEC-0151], e a estrutura de unicidade mantém o nome atual, que contém XAUTHFRD [DEC-0153]. Os nomes físicos do legado também não são exigidos, só a rastreabilidade dos nomes [DEC-0150]. Esta funcionalidade fecha as demais diferenças e oferece uma consulta dos Registros de fraude de um cartão na ordem do índice, com a autorização mais recente primeiro, que nenhuma funcionalidade entregue oferece [DEC-0154].

Sem esta funcionalidade, a Gestão de fraude e qualquer rotina que conheça o registro do legado não têm garantia de que o registro, os valores do indicador de fraude e o índice continuam reconhecíveis e íntegros, nem um meio de ver primeiro a autorização mais recente de cada cartão.

## Users and goals
- **Gestão de fraude** (área que analisa suspeitas de fraude e consome os registros de fraude): quer encontrar, para cada autorização, um único registro com os mesmos dados e os mesmos valores do legado. Quer também consultar os registros de um cartão e ver primeiro a autorização mais recente dele.
- **Registro por evento (funcionalidade 004) e marcação de fraude (funcionalidade 005)**: os fluxos que gravam o Registro de fraude. Eles dependem de o armazenamento recusar dados fora da estrutura e chaves repetidas, para tratar essas recusas pelas suas próprias regras. Passam a aceitar também, como dados opcionais, o código de identificação da autorização e o motivo da resposta [DEC-0152].

Nesta spec:
- Os valores monetários dos exemplos estão no formato brasileiro (1.500,00 = mil e quinhentos).
- Os timestamps estão em UTC.
- Os números de cartão dos exemplos são fictícios.
- Um texto entre aspas, como "SALE", é o texto exatamente como gravado.
- Nos exemplos, um espaço em branco que importa para o resultado é escrito como "·".
- "Gravação" é qualquer criação ou alteração de um Registro de fraude, venha de qual fluxo vier.
- "Divergência aceita" é uma diferença em relação ao esquema do legado que uma decisão do projeto manteve de propósito.

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como Gestão de fraude, quero que o Registro de fraude guarde, por autorização, os dados do cartão, da transação, do estabelecimento e do ponto de venda e os indicadores de correspondência e de fraude, com os tipos, tamanhos e obrigatoriedade do legado, salvo as divergências aceitas, para analisar as autorizações com dados completos e íntegros. [CLM-0523, CLM-0524, CLM-0983, DEC-0151, DEC-0152]
- **US-2** Como Gestão de fraude, quero que o próprio armazenamento impeça dois Registros de fraude com o mesmo número do cartão e o mesmo timestamp da autorização, para nunca ter duplicidade, qualquer que seja o fluxo que grava. [CLM-0984, CLM-1067, CLM-1071]
- **US-3** Como Gestão de fraude, quero que os Registros de fraude fiquem ordenados por cartão e, dentro de cada cartão, da autorização mais recente para a mais antiga, para ver primeiro a autorização mais recente. [CLM-1066, CLM-1070]
- **US-4** Como Gestão de fraude, quero que a estrutura lógica do registro, o domínio F e R do indicador de fraude e a rastreabilidade do índice ao nome XAUTHFRD sejam preservados, para continuar reconhecendo o registro, seus valores e seu índice como no legado. [CLM-0524, CLM-0530, CLM-1074, DEC-0150, DEC-0153, DEC-0156]
- **US-5** Como Gestão de fraude, quero consultar os Registros de fraude de um cartão e recebê-los da autorização mais recente para a mais antiga, para analisar primeiro a autorização mais recente do cartão. [CLM-1066, CLM-1070, DEC-0154]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456, quando é gravado um Registro de fraude com estes dados:
  - essa chave;
  - tipo de autorização "SALE", tipo de mensagem "AUTH01" e origem da mensagem "ACQSYS";
  - valor da transação 150,00 e valor aprovado 120,00;
  - MCC "5411" e país do adquirente "BRA";
  - ID do comerciante "M12345678901234", nome do comerciante "LOJA A", cidade "SAO PAULO", estado "SP" e CEP "01310100·";
  - modo de entrada do cartão 2 e ID da transação "TX0000000000001";
  - status de correspondência "N", indicador de fraude "Y" e data de relato 2026-03-20;
  - conta 12345678901 e cliente 123456789;

  então, lido pela chave, o registro devolve todos esses campos exatamente com esses valores. Isso inclui o valor aprovado diferente do valor da transação (aprovação parcial). [CLM-0983, CLM-0987, CLM-0988, CLM-0989, CLM-0993, CLM-0994, CLM-0996, CLM-0997, CLM-0998, CLM-0999, CLM-1000, CLM-1001, CLM-1002, CLM-1003, CLM-1004, CLM-1005, CLM-1006, CLM-1007, DEC-0043]
- **AC-2** (US-1) Dado um Registro de fraude gravado com o cartão "0000000011112222" e outro com o cartão "·999900001111222" (16 caracteres, com espaço à esquerda), quando os registros são lidos pela chave, então o número do cartão volta exatamente com os mesmos 16 caracteres: os zeros à esquerda e o espaço são preservados, sem conversão para número, sem remoção de espaços e sem preenchimento. [CLM-0985, CLM-1075, CLM-0527]
- **AC-3** (US-1) Dado que o ambiente onde o sistema roda está configurado com um fuso horário diferente de UTC (por exemplo, UTC-3), quando é gravado um Registro de fraude com o timestamp 2026-03-15 14:30:05.123456, então o registro, lido pela chave, devolve 2026-03-15 14:30:05.123456. O valor não é deslocado para 11:30:05 nem para 17:30:05 e mantém os 6 dígitos da fração de segundo. [CLM-0986, CLM-1076, DEC-0007]
- **AC-4** (US-1) Dado um Registro de fraude a gravar, quando o valor da transação e o valor aprovado são 9.999.999.999,99 e a conta é 99999999999, então o registro é gravado com esses valores exatos. Quando o valor da transação ou o valor aprovado é 10.000.000.000,00, ou a conta é 100000000000, então a gravação é rejeitada e nenhum Registro de fraude é criado ou alterado. [CLM-0993, CLM-0994, CLM-1007, DEC-0048]
- **AC-5** (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando falta um destes campos, então a gravação é rejeitada e nenhum Registro de fraude é criado ou alterado:
  - o número do cartão, o timestamp ou o tipo de autorização;
  - o ID do comerciante, o CEP ou o ID da transação;
  - o valor da transação ou o valor aprovado;
  - o status de correspondência, o indicador de fraude ou a data de relato;
  - a conta ou o cliente.

  Quando faltam só o nome, a cidade ou o estado do comerciante, a gravação é aceita e esses campos ficam vazios. [CLM-1006, CLM-1009, CLM-1075, CLM-1076]
- **AC-6** (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando um destes campos chega com mais caracteres que o tamanho do legado, então a gravação é rejeitada e nenhum Registro de fraude é criado ou alterado:
  - o número do cartão com 17 caracteres;
  - o tipo de autorização "SALES" (5 caracteres);
  - o país do adquirente "BRAZ" (4 caracteres);
  - o ID do comerciante com 16 caracteres;
  - o nome do comerciante com 23 caracteres;
  - o CEP com 10 caracteres.

  Com 16, 4, 3, 15, 22 e 9 caracteres, respectivamente, a gravação é aceita. [CLM-0985, CLM-0987, CLM-0997, CLM-0998, CLM-0999, CLM-1002]
- **AC-7** (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando o status de correspondência é "Y" ou "N", então a gravação é aceita. Quando ele é "P", "M", "y" ou "X", então a gravação é rejeitada e nenhum Registro de fraude é criado ou alterado. [CLM-1004, DEC-0049]
- **AC-8** (US-2) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456 e indicador de fraude "N", quando uma gravação tenta criar outro Registro de fraude com o mesmo cartão e o mesmo timestamp, com indicador de fraude "Y", então essa criação é rejeitada por violação de unicidade. Continua existindo um único registro para a chave, e ele permanece com indicador "N" e com todos os demais campos inalterados. [CLM-0984, CLM-1067, CLM-1071, DEC-0008]
- **AC-9** (US-2) Dado o Registro de fraude do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456, quando são criados um registro do mesmo cartão com o timestamp 2026-03-15 14:30:05.123457 (um microssegundo depois) e um registro do cartão 9999000011113333 com o timestamp 2026-03-15 14:30:05.123456, então os três registros coexistem. A unicidade vale para a combinação de cartão e timestamp, e não para o cartão sozinho. [CLM-0984, CLM-1069, DEC-0008]
- **AC-10** (US-2) Dado que existem os Registros de fraude do cartão 9999000011112222 com os timestamps 2026-03-15 14:30:05.123456 e 2026-03-15 14:30:05.123457, quando uma gravação tenta alterar o timestamp do segundo para 2026-03-15 14:30:05.123456, então a alteração é rejeitada por violação de unicidade e os dois registros permanecem como estavam. [CLM-1071, DEC-0008]
- **AC-11** (US-2) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456, quando duas gravações tentam criar ao mesmo tempo um registro para essa chave, então uma criação é aceita e a outra é rejeitada por violação de unicidade, e ao final existe um único registro para a chave. [CLM-1067, CLM-1071, CLM-1073, DEC-0008]
- **AC-12** (US-3) Dados estes Registros de fraude, gravados nesta ordem, com o número do cartão protegido em repouso como exige a NFR-3:
  - cartão 9999000011113333 às 2026-03-15 10:00:00.000000;
  - cartão 9999000011112222 às 2026-03-15 14:30:05.123456;
  - cartão 9999000011112222 às 2026-03-14 09:00:00.000000;
  - cartão 9999000011112222 às 2026-03-15 14:30:05.123457.

  Quando os registros são percorridos na ordem da estrutura de unicidade, a mesma que a consulta da US-5 usa, então a ordem é esta, independentemente da ordem de gravação:
  1. 9999000011112222 às 2026-03-15 14:30:05.123457;
  2. 9999000011112222 às 2026-03-15 14:30:05.123456;
  3. 9999000011112222 às 2026-03-14 09:00:00.000000;
  4. 9999000011113333 às 2026-03-15 10:00:00.000000.

  Ou seja: cartão em ordem crescente do número real, e não do valor protegido, e, dentro de cada cartão, timestamp em ordem decrescente. [CLM-1066, CLM-1070, DEC-0154, DEC-0155]
- **AC-13** (US-4) Dado o Registro de fraude do sistema novo, quando sua estrutura é comparada campo a campo com a do registro do legado (lista de ENT-1 e tamanhos de BR-2), então cada campo do legado existe no registro, com nome rastreável ao nome do legado, tipo equivalente, o mesmo tamanho e a mesma obrigatoriedade, salvo a divergência aceita de tamanho dos campos listados na BR-2. Nenhum campo do legado falta, inclusive o código de identificação da autorização e o motivo da resposta, que são opcionais, e não há campo que não exista no legado. Existe um mapeamento documentado de cada nome do legado para o nome do campo no sistema novo. Os nomes físicos do legado não são exigidos: o esquema CARDDEMO, a tabela AUTHFRDS e a grafia MERCHANTCATAGORYCODE não precisam aparecer. [CLM-0522, CLM-0523, CLM-0524, CLM-0990, CLM-0992, CLM-1009, DEC-0016, DEC-0150, DEC-0151, DEC-0152]
- **AC-14** (US-4) Dado o Registro de fraude do sistema novo, quando sua estrutura de unicidade é inspecionada, então ela atende a estas condições:
  - mantém o nome atual, que contém XAUTHFRD com prefixo e sufixo próprios; não precisa se chamar exatamente XAUTHFRD nem CARDDEMO.XAUTHFRD;
  - é única;
  - é composta exatamente por dois campos, nesta ordem: o número do cartão, em ordem crescente do número real, e o timestamp da autorização, em ordem decrescente;
  - está ativa, sem nenhum modo de gravação que a desabilite ou a contorne, e continua assim com a proteção em repouso do número do cartão.

  [CLM-1065, CLM-1066, CLM-1069, CLM-1070, CLM-1073, DEC-0050, DEC-0153, DEC-0155]
- **AC-15** (US-4) Dado que não existem Registros de fraude para a chave do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456 nem para a do mesmo cartão com o timestamp 2026-03-15 14:30:05.123457, quando a marcação de fraude grava o primeiro com a ação "F" (fraude confirmada) e o segundo com a ação "R" (fraude removida), então o primeiro registro guarda o indicador de fraude confirmada e o segundo o de fraude removida. Esses indicadores são, respectivamente, "Y" e "N", pelo mapeamento decidido. Quando uma gravação tenta guardar no indicador de fraude qualquer outro valor, como "X", "F", "R" ou vazio, a gravação é rejeitada e nenhum Registro de fraude é criado ou alterado: o indicador só admite os dois valores que representam o domínio F/R. [CLM-0530, CLM-0531, CLM-0622, CLM-1005, DEC-0039, DEC-0156]
- **AC-16** (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando ele traz também o código de identificação da autorização "TRM001" (6 caracteres) e o motivo da resposta "A123" (4 caracteres), então, lido pela chave, o registro devolve esses dois valores exatamente. Quando ele não traz esses dois dados, a gravação é aceita e os dois campos ficam vazios. Quando o código de identificação da autorização tem 7 caracteres ou o motivo da resposta tem 5, a gravação é rejeitada e nenhum Registro de fraude é criado ou alterado. [CLM-0990, CLM-0992, DEC-0152]
- **AC-17** (US-1) Dado que não existe Registro de fraude para o cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456, quando chega um evento válido do registro por evento (004) para essa chave com o código de identificação da autorização "TRM001" e o motivo da resposta "A123", então o Registro de fraude é criado com esses dois valores. O mesmo vale quando a criação vem de um pedido válido da marcação de fraude (005) com esses dados. Quando o evento ou o pedido não traz esses dois dados, ele não é rejeitado por isso, e o Registro de fraude é criado com os dois campos vazios. Num registro já existente para a chave, esses campos não mudam, como os demais campos fora do indicador de fraude e da data de relato. [CLM-0990, CLM-0992, DEC-0006, DEC-0152]
- **AC-18** (US-1) Dado um Registro de fraude a gravar com os dados de AC-1, quando ele traz tipo de mensagem "AUTHREQ01" (9 caracteres), origem da mensagem "ACQSYSTEM" (9), MCC "54110" (5), cidade do comerciante "SAO JOSE DOS CAMPOS" (19), estado do comerciante "SPX" (3), código de resposta "000" (3) e código de processamento "0000000" (7), então a gravação é aceita e, lido pela chave, o registro devolve esses valores inteiros, sem truncamento: esses campos não têm o limite de tamanho do legado, por divergência aceita. [DEC-0151]
- **AC-19** (US-5) Dados os quatro Registros de fraude de AC-12, quando a Gestão de fraude, autenticada e com a permissão da consulta, consulta os Registros de fraude do cartão 9999000011112222, então recebe exatamente os três registros desse cartão, cada um com os campos do registro, nesta ordem:
  1. 2026-03-15 14:30:05.123457;
  2. 2026-03-15 14:30:05.123456;
  3. 2026-03-14 09:00:00.000000.

  O registro do cartão 9999000011113333 não é devolvido, e nenhum Registro de fraude é criado ou alterado pela consulta. Quando consulta o cartão 9999000011113333, recebe só o registro desse cartão. [CLM-1066, CLM-1070, DEC-0154]
- **AC-20** (US-5) Dado que não existe Registro de fraude do cartão 9999000099998888, quando a Gestão de fraude, autenticada e com a permissão da consulta, consulta esse cartão, então a consulta é atendida com um resultado vazio, sem erro. [DEC-0154]
- **AC-21** (US-5) Dados os Registros de fraude de AC-2, com os cartões "0000000011112222" e "·999900001111222", quando a Gestão de fraude consulta o cartão "·999900001111222", então recebe só o registro desse cartão, comparado exatamente com os 16 caracteres, inclusive o espaço à esquerda. Quando a consulta chega sem número do cartão ou com um número que não tem exatamente 16 caracteres, como "999900001111222" (15) ou "99990000111122223" (17), então a consulta é recusada como inválida e nenhum registro é devolvido. [CLM-0985, CLM-1075, DEC-0154]
- **AC-22** (US-5) Dados os Registros de fraude de AC-12, quando a consulta do cartão 9999000011112222 é pedida por quem não está autenticado pelo provedor de identidade corporativo, ou por quem está autenticado mas não tem a permissão própria da consulta, então a consulta é recusada e nenhum registro é devolvido. [DEC-0080, DEC-0154]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** Existe um Registro de fraude por evento de autorização, identificado pela combinação do número do cartão e do timestamp da autorização. A unicidade é dessa combinação, e não do número do cartão sozinho: a decisão da chave composta prevalece sobre as fontes que tratam o cartão como chave única. (AC-8, AC-9, AC-10, AC-11) [CLM-0527, CLM-0544, CLM-0983, CLM-0984, CLM-1067, CLM-1069, DEC-0008]
- **BR-2** Os campos do Registro de fraude têm estes tipos e tamanhos do legado:
  - número do cartão: texto de 16 caracteres;
  - timestamp da autorização: data e hora com microssegundos;
  - tipo de autorização: texto de 4;
  - código de identificação da autorização: texto de 6, opcional;
  - motivo da resposta: texto de 4, opcional;
  - valor da transação e valor aprovado: decimal de 12 dígitos com 2 casas;
  - país do adquirente: texto de 3;
  - ID do comerciante: texto de 15;
  - nome do comerciante: texto de até 22;
  - CEP do comerciante: texto de 9;
  - modo de entrada do cartão: inteiro pequeno;
  - status de correspondência: 1 caractere;
  - indicador de fraude: 1 caractere;
  - data de relato: data;
  - conta: número de até 11 dígitos;
  - cliente: número de até 9 dígitos.

  Por divergência aceita do esquema do legado, estes campos são texto sem limite de tamanho e guardam o valor inteiro, como gravado: tipo de mensagem (6 no legado), origem da mensagem (6), MCC (4), cidade do comerciante (13), estado do comerciante (2), código de resposta (2) e código de processamento, cujo tamanho no legado deixa de ser necessário [DEC-0151]. Os campos que o registro já tem e que estas fontes não dimensionam mantêm o tamanho que já têm: validade do cartão com 4 caracteres e ID da transação com 15 caracteres. Os valores monetários são guardados em decimal exato. Uma gravação com valor acima do tamanho ou fora do tipo é rejeitada inteira. (AC-1, AC-4, AC-6, AC-13, AC-16, AC-18) [CLM-0985, CLM-0986, CLM-0987, CLM-0990, CLM-0992, CLM-0993, CLM-0994, CLM-0997, CLM-0998, CLM-0999, CLM-1002, CLM-1003, CLM-1004, CLM-1005, CLM-1007, DEC-0043, DEC-0048, DEC-0151, DEC-0152]
- **BR-3** Nenhum campo do Registro de fraude pode ficar vazio, exceto os que uma regra de negócio declara opcionais. São obrigatórios estes campos:
  - número do cartão, timestamp e tipo de autorização;
  - ID do comerciante, CEP e ID da transação;
  - valor da transação e valor aprovado;
  - status de correspondência, indicador de fraude e data de relato;
  - conta e cliente.

  Os demais campos são opcionais, como já aprovado no registro por evento da funcionalidade 004. Essa aprovação é a permissão explícita que a regra do legado exige. O código de identificação da autorização e o motivo da resposta também são opcionais e ficam vazios quando a origem não os envia [DEC-0152]. A data de relato está sempre preenchida, inclusive quando o indicador é de fraude confirmada. (AC-5, AC-13, AC-16, AC-17) [CLM-1006, CLM-1009, CLM-1075, CLM-1076, DEC-0152]
- **BR-4** O número do cartão é guardado exatamente como gravado, com 16 caracteres: sem conversão para número, sem remoção de espaços e sem preenchimento. (AC-2, AC-21) [CLM-0527, CLM-0985, CLM-1075]
- **BR-5** O timestamp da autorização é guardado com a precisão completa de microssegundos e representa o instante em UTC. O armazenamento nunca o converte de fuso horário, qualquer que seja o fuso configurado no ambiente. (AC-3) [CLM-0986, CLM-1076, DEC-0007]
- **BR-6** O indicador de fraude só admite os dois valores do domínio do legado: F, fraude confirmada, e R, fraude removida. F e R continuam sendo o domínio aceito, como ação da marcação e significado do indicador, e, pelo mapeamento decidido, são guardados como "Y" e "N", respectivamente; o registro não guarda "F" nem "R" literalmente. O status de correspondência do Registro de fraude só admite "Y" e "N". O armazenamento rejeita qualquer gravação com valor fora desses domínios. (AC-7, AC-15) [CLM-0530, CLM-0531, CLM-0622, CLM-1004, CLM-1005, DEC-0039, DEC-0049, DEC-0156]
- **BR-7** A unicidade do Registro de fraude é garantida por uma estrutura única que mantém o nome atual, o qual contém XAUTHFRD com prefixo e sufixo próprios; a diferença em relação ao nome exato do legado, CARDDEMO.XAUTHFRD, é uma divergência aceita. Ela é composta exatamente pelo número do cartão, em ordem crescente do número real, e pelo timestamp da autorização, em ordem decrescente, de modo que a autorização mais recente de cada cartão aparece primeiro. Essa é a ordem em que a consulta da BR-11 devolve os registros. (AC-12, AC-14, AC-19) [CLM-1065, CLM-1066, CLM-1069, CLM-1070, DEC-0050, DEC-0153, DEC-0154, DEC-0155]
- **BR-8** O próprio armazenamento rejeita, por violação de unicidade, qualquer criação ou alteração que produza uma combinação repetida de número do cartão e timestamp. Isso vale inclusive para gravações simultâneas. A estrutura de unicidade fica sempre ativa e não é desabilitada, ignorada nem contornada por nenhum fluxo, nem em alto volume. Essa rejeição é o que o registro por evento (004) e a marcação de fraude (005) tratam como "registro já existente", com a atualização só do indicador de fraude e da data de relato. Esta funcionalidade não muda essa atualização. (AC-8, AC-10, AC-11, AC-14, AC-17) [CLM-1067, CLM-1071, CLM-1073, DEC-0006]
- **BR-9** Uma gravação rejeitada pela estrutura (campo obrigatório ausente, tamanho, tipo ou domínio) ou pela unicidade não cria nem altera nenhum Registro de fraude, nem parcialmente. (AC-4, AC-5, AC-6, AC-7, AC-8, AC-10, AC-15, AC-16) [CLM-0524, CLM-1071]
- **BR-10** O registro por evento (004) e a marcação de fraude (005) aceitam, como dados opcionais do evento e do pedido, o código de identificação da autorização e o motivo da resposta, e os gravam no Registro de fraude quando a origem os envia. Quando a origem não os envia, o evento ou o pedido não é rejeitado por isso e os dois campos ficam vazios. O tratamento, nesses fluxos, de um valor maior que 6 ou 4 caracteres é a Q-8. (AC-16, AC-17) [CLM-0990, CLM-0992, DEC-0152]
- **BR-11** A consulta recebe um número do cartão e devolve todos os Registros de fraude com exatamente esse número, comparado nos 16 caracteres, sem remoção de espaços, do timestamp mais recente para o mais antigo, na ordem da estrutura de unicidade (BR-7). Um cartão sem registros dá um resultado vazio, sem erro. Uma consulta sem número do cartão ou com número que não tem exatamente 16 caracteres é recusada como inválida. A consulta só lê: não cria nem altera nenhum Registro de fraude. Se o resultado é devolvido inteiro ou em partes é a Q-10. (AC-19, AC-20, AC-21) [CLM-1066, CLM-1070, DEC-0154]
- **BR-12** Só quem está autenticado pelo provedor de identidade corporativo e tem a permissão própria da operação de consulta pode consultar os Registros de fraude. Um pedido sem autenticação ou sem essa permissão é recusado e não devolve nenhum registro. Quem recebe essa permissão é a Q-9. (AC-22) [DEC-0080, DEC-0154]

## Non-functional requirements
- **NFR-1** [data] O Registro de fraude replica a estrutura lógica do esquema do legado em campos, tipos equivalentes, tamanhos, obrigatoriedade e estrutura de índice, e essa correspondência é verificável campo a campo [CLM-0524, DEC-0150]. As divergências aceitas são só estas: os campos sem limite de tamanho da BR-2 [DEC-0151], o nome da estrutura de unicidade [DEC-0153] e os nomes físicos do legado, que não são exigidos, com o mapeamento de cada nome do legado documentado [DEC-0150]. Os tipos são convertidos para os tipos nativos da plataforma, sem a representação binária do legado [DEC-0016]. Os valores monetários ficam em decimal exato [DEC-0048], e o timestamp em UTC com microssegundos [DEC-0007]. A estrutura e a unicidade são impostas pelo próprio armazenamento, e não só pelos fluxos que gravam [CLM-1071]. Esta funcionalidade não exclui, não expurga e não migra Registros de fraude. (AC-1, AC-4, AC-8, AC-13, AC-16, AC-18)
- **NFR-2** [integration] A Gestão de fraude (EXT-1) chama a consulta e recebe, na mesma chamada, os Registros de fraude do cartão ou a recusa [DEC-0154]; se a consulta é usada pelo sistema de Gestão de fraude ou por pessoas da área é a Q-9. A estrutura e o índice não trocam dados com programas, serviços ou sistemas externos [CLM-0520, CLM-0521, CLM-1068]. A estrutura do registro fica sincronizada com os dados de entrada do registro por evento (004) e da marcação de fraude (005): uma mudança de layout é feita nos dois lados ao mesmo tempo, inclusive os dois campos opcionais acrescentados [CLM-0522, DEC-0152]. (AC-13, AC-17, AC-19, AC-22)
- **NFR-3** [security] O número do cartão é dado pessoal e continua protegido por criptografia em repouso e em trânsito [DEC-0051], inclusive nas respostas da consulta. A proteção em repouso preserva a unicidade e a ordem crescente pelo número real do cartão, como a criptografia do armazenamento como um todo; uma proteção campo a campo que faça a unicidade ou a ordem seguirem o valor protegido não é aceita [DEC-0155]. A consulta exige autenticação pelo provedor de identidade corporativo e uma permissão própria dessa operação [DEC-0080]. Testes e especificações não usam números de cartão reais nem dados pessoais reais. (AC-2, AC-12, AC-14, AC-19, AC-22)
- **NFR-4** [performance] A estrutura de unicidade fica ativa em qualquer volume de gravações, sem ser desabilitada ou contornada para ganhar desempenho [CLM-1073]. Gravações simultâneas da mesma chave terminam com um único registro [CLM-1071]. A consulta usa a ordem da estrutura de unicidade, sem reordenar os registros depois de lê-los [CLM-1066, DEC-0154]. As fontes não definem meta de tempo nem de volume, nem para a gravação nem para a consulta: não há requisito de tempo nesta spec. (AC-11, AC-14, AC-19)
- **NFR-5** [availability] A estrutura de unicidade faz parte da política de cópia e recuperação do Registro de fraude, que é o equivalente da diretriz COPY YES do legado. Depois de uma recuperação, a unicidade e a ordem continuam valendo sem reconstrução manual [CLM-1065, CLM-1072, DEC-0050]. (AC-14)
- **NFR-6** [compatibility] A estrutura de unicidade mantém o nome atual, que contém XAUTHFRD com prefixo e sufixo próprios; a divergência com a exigência de se chamar exatamente CARDDEMO.XAUTHFRD [CLM-1074] é aceita [DEC-0153]. Os nomes dos campos são rastreáveis aos do legado, com o mapeamento documentado, sem exigir os nomes físicos [CLM-0524, DEC-0050, DEC-0150]. O domínio F/R do indicador de fraude é preservado como o domínio aceito, com o mapeamento F→"Y" e R→"N" já usado nas funcionalidades 004 e 005 [CLM-0530, DEC-0039, DEC-0156]. (AC-13, AC-14, AC-15)

## Use cases
- **UC-1** Gravar um Registro de fraude na estrutura e no índice preservados (US-1, US-2, US-3, US-4) [CLM-0523, CLM-1069]
  - Actors: o registro por evento (funcionalidade 004) e a marcação de fraude (funcionalidade 005), que pedem a gravação; o armazenamento do Registro de fraude.
  - Preconditions: o fluxo que pede a gravação já validou e normalizou os dados pelas suas próprias regras.
  - Main flow:
    1. O fluxo pede a criação de um Registro de fraude (ENT-1) com o número do cartão, o timestamp da autorização e os demais campos, inclusive, quando a origem os envia, o código de identificação da autorização e o motivo da resposta. [CLM-0983, DEC-0152]
    2. O armazenamento verifica que os campos obrigatórios estão presentes e que cada campo respeita o tipo, o tamanho e o domínio do legado, salvo os campos sem limite de tamanho por divergência aceita. [CLM-0524, CLM-1009, DEC-0039, DEC-0151]
    3. O armazenamento verifica, pela estrutura de unicidade, que não existe registro com o mesmo número do cartão e o mesmo timestamp. [CLM-1067, CLM-1071]
    4. O armazenamento grava o registro, que passa a ocupar a sua posição na ordem da estrutura de unicidade: cartão crescente pelo número real e, dentro dele, timestamp decrescente. [CLM-1066, CLM-1070, DEC-0155]
  - Alternative, from step 1: o fluxo pede a alteração de um registro existente. Os passos 2 e 3 valem para os valores alterados, e uma alteração que tornaria a chave igual à de outro registro é rejeitada por violação de unicidade. [CLM-1071]
  - Exception, from step 2: falta um campo obrigatório, ou um campo excede o tamanho, não é do tipo ou está fora do domínio. A gravação é rejeitada inteira e nada é gravado. O fluxo que pediu trata a rejeição como falha de gravação, pelas suas próprias regras. [CLM-0524, CLM-1009]
  - Exception, from step 3: já existe registro para o mesmo cartão e timestamp. A criação é rejeitada por violação de unicidade e o registro existente fica inalterado. O fluxo que pediu segue a sua regra de registro existente, que atualiza só o indicador de fraude e a data de relato. [CLM-1071, DEC-0006]
  - Postconditions: existe um único Registro de fraude para a chave, com todos os campos na estrutura lógica do legado, salvo as divergências aceitas. Ele aparece na ordem da estrutura de unicidade, com a autorização mais recente de cada cartão primeiro.
- **UC-2** Consultar os Registros de fraude de um cartão, do mais recente para o mais antigo (US-5) [DEC-0154]
  - Actors: a Gestão de fraude (EXT-1), que pede a consulta (Q-9); o sistema.
  - Preconditions: a Gestão de fraude tem acesso ao sistema pelo provedor de identidade corporativo. [DEC-0080]
  - Main flow:
    1. A Gestão de fraude pede os Registros de fraude de um cartão, informando o número do cartão. [DEC-0154]
    2. O sistema verifica que quem pede está autenticado e tem a permissão própria da consulta. [DEC-0080]
    3. O sistema verifica que o número do cartão está presente e tem exatamente 16 caracteres.
    4. O sistema devolve os Registros de fraude (ENT-1) com exatamente esse número do cartão, na ordem da estrutura de unicidade: do timestamp mais recente para o mais antigo. [CLM-1066, CLM-1070, DEC-0154]
  - Alternative, from step 4: não existe Registro de fraude para o cartão. O sistema devolve um resultado vazio, sem erro.
  - Exception, from step 2: quem pede não está autenticado ou não tem a permissão da consulta. A consulta é recusada e nenhum registro é devolvido. [DEC-0080]
  - Exception, from step 3: o número do cartão está ausente ou não tem exatamente 16 caracteres. A consulta é recusada como inválida e nenhum registro é devolvido.
  - Postconditions: a Gestão de fraude recebeu os Registros de fraude do cartão, com a autorização mais recente primeiro; nenhum Registro de fraude foi criado ou alterado.

## External systems
- **EXT-1** Gestão de fraude
  - Direction: it calls us
  - Exchanges: pede a consulta com o número do cartão e recebe, na mesma chamada, os Registros de fraude desse cartão, do mais recente para o mais antigo, um resultado vazio ou a recusa. Se quem consulta é o sistema de Gestão de fraude ou pessoas da área é a Q-9. [DEC-0080, DEC-0154]

## Data
- **ENT-1** Registro de fraude
  - Identity: número do cartão mais timestamp da autorização (chave composta, estrutura única com o nome atual, que contém XAUTHFRD) [CLM-0984, CLM-1069, DEC-0008, DEC-0153]
  - CARDNUM: text, required, personal data [CLM-0985, CLM-1075, DEC-0155]
  - AUTHTS: date-time, required [CLM-0986, CLM-1076, DEC-0007]
  - AUTHTYPE: text, required [CLM-0987]
  - CARDEXPIRYDATE: text, optional
  - MESSAGETYPE: text, optional [CLM-0988, DEC-0151]
  - MESSAGESOURCE: text, optional [CLM-0989, DEC-0151]
  - AUTHIDCODE: text, optional [CLM-0990, DEC-0152]
  - AUTHRESPCODE: text, optional [DEC-0151]
  - AUTHRESPREASON: text, optional [CLM-0992, DEC-0152]
  - PROCESSINGCODE: text, optional [DEC-0151]
  - TRANSACTIONAMT: decimal, required [CLM-0993, DEC-0048]
  - APPROVEDAMT: decimal, required [CLM-0994, DEC-0048]
  - MERCHANTCATEGORYCODE: text, optional [CLM-0996, DEC-0150, DEC-0151]
  - ACQRCOUNTRYCODE: text, optional [CLM-0997]
  - MERCHANTID: text, required [CLM-0998]
  - MERCHANTNAME: text, optional [CLM-0999]
  - MERCHANTCITY: text, optional [CLM-1000, DEC-0151]
  - MERCHANTSTATE: text, optional [CLM-1001, DEC-0151]
  - MERCHANTZIP: text, required [CLM-1002]
  - POSENTRYMODE: number, optional [CLM-1003, DEC-0038]
  - TRANSACTIONID: text, required
  - MATCHSTATUS: enumeration, required, allowed: Y | N [CLM-1004, DEC-0049]
  - AUTHFRAUD: enumeration, required, allowed: Y | N [CLM-0530, CLM-1005, DEC-0039, DEC-0156]
  - FRAUDRPTDATE: date, required [CLM-1006]
  - ACCTID: number, required [CLM-1007]
  - CUSTID: number, required [DEC-0043]

## Out of scope
- Mudar as regras de normalização, validação e rejeição do registro por evento (004) e da marcação de fraude (005), como a ação F/R e o status S/F da resposta, exceto aceitar os dois dados opcionais da BR-10 [DEC-0152]. Também ficam de fora as mensagens "ADD SUCCESS", "UPDT SUCCESS", "SYSTEM ERROR DB2 CODE …" e "UPDT ERROR DB2 CODE …", a captura do código e do estado do erro, a hora e a data do sistema e a área de comunicação com o chamador. Tudo isso já foi entregue na 005. [CLM-0531, CLM-0532, CLM-0533, CLM-0534, CLM-0535, CLM-0536, CLM-0537]
- Mudar a regra da 004 que grava como recebidos o tipo e a origem da mensagem, o código de processamento, o MCC, a cidade, o estado e o código de resposta (BR-6 e AC-34 da 004), ou a validação da BR-10 da 005: esses campos continuam sem limite de tamanho. [DEC-0151]
- Guardar "F" e "R" literalmente no indicador de fraude, converter os registros já gravados ou mudar o mapeamento F→"Y" e R→"N" das funcionalidades 004 e 005. [DEC-0156]
- Adotar os nomes físicos do legado: o esquema CARDDEMO, a tabela AUTHFRDS e a grafia MERCHANTCATAGORYCODE. [DEC-0150]
- Renomear a estrutura de unicidade para exatamente XAUTHFRD ou CARDDEMO.XAUTHFRD. [DEC-0153]
- Proteger o número do cartão campo a campo de forma que a unicidade ou a ordem sigam o valor protegido. [DEC-0155]
- A composição do timestamp a partir da data AAMMDD e da hora HHMMSSmmm do pedido, já entregue na 005. A precisão de milissegundos citada pelo legado foi substituída pela de microssegundos. [CLM-0528, CLM-0529, DEC-0007]
- Replicar a representação binária e os tipos exatos do segmento de entrada do legado. Os dados são convertidos para tipos nativos. [CLM-0525, DEC-0016]
- Tornar o número do cartão único sozinho. [CLM-0527, CLM-0544, DEC-0008]
- Guardar no Registro de fraude os valores P, D, E e M do status de correspondência do Detalhe de autorização pendente. [CLM-0566, DEC-0049]
- Diretrizes físicas do DB2 sem equivalente na plataforma (volume de armazenamento, parâmetros literais do índice), que são mapeadas para o equivalente da plataforma. [DEC-0050]
- Consultar os Registros de fraude por outros critérios que não o número do cartão (período, comerciante, indicador de fraude), telas, relatórios e o uso dos registros pela Gestão de fraude (escores de risco, alertas, bloqueio). Esta funcionalidade só oferece a consulta por cartão da US-5. [DEC-0154]
- Excluir, expirar, expurgar ou migrar Registros de fraude do legado.
- Usar o Registro de fraude na decisão de autorização (motivos 5100 e 5200). [DEC-0003]

## Open questions
- [x] **Q-1** Decision: manter a DEC-0039: F e R continuam sendo o domínio aceito (a ação da marcação e o significado do indicador) e o registro guarda "Y"/"N"; nada já entregue muda. Aplicado em US-4, AC-15, BR-6, NFR-6, ENT-1 e Out of scope. [DEC-0156]
- [x] **Q-2** Decision: preservar a estrutura lógica (os mesmos campos, tipos equivalentes, tamanhos e obrigatoriedade, com nomes rastreáveis aos do legado); os nomes físicos (esquema CARDDEMO, tabela AUTHFRDS, grafia MERCHANTCATAGORYCODE) não são exigidos, e o mapeamento dos nomes do legado é documentado. Aplicado em US-4, AC-13, NFR-1, NFR-6, ENT-1 e Out of scope. [DEC-0150]
- [x] **Q-3** Decision: manter sem limite de tamanho o tipo de mensagem, a origem da mensagem, o MCC, a cidade, o estado, o código de resposta e o código de processamento; o esquema do legado não é preservado nesses campos, por divergência aceita; a BR-6 e o AC-34 da 004 e a BR-10 da 005 não mudam, e o tamanho do código de processamento deixa de ser necessário. Aplicado em US-1, AC-13, AC-18, BR-2, NFR-1, UC-1, ENT-1 e Out of scope. [DEC-0151]
- [x] **Q-4** Decision: incluir o código de identificação da autorização (6 caracteres) e o motivo da resposta (4 caracteres) como campos opcionais, vazios quando a origem não os envia, aceitos como dados opcionais do evento (004) e do pedido de marcação (005). Aplicado em US-1, AC-13, AC-16, AC-17, BR-2, BR-3, BR-10, NFR-2, UC-1 e ENT-1. [DEC-0152]
- [x] **Q-5** Decision: manter o nome atual da estrutura de unicidade, que contém XAUTHFRD com prefixo e sufixo próprios (nem exatamente XAUTHFRD, nem CARDDEMO.XAUTHFRD); a divergência com a CLM-1074 é aceita. Aplicado em US-4, AC-14, BR-7, NFR-1, NFR-6, ENT-1 e Out of scope. [DEC-0153]
- [x] **Q-6** Decision: a ordem "mais recente primeiro" precisa de uma consulta nesta funcionalidade: a consulta dos Registros de fraude de um cartão, devolvidos na ordem do índice, do mais recente para o mais antigo. Aplicado em US-5, AC-12, AC-19 a AC-22, BR-7, BR-11, BR-12, NFR-2 a NFR-4, UC-2, EXT-1 e Out of scope; os detalhes que as fontes não definem estão em Q-9 e Q-10. [DEC-0154]
- [x] **Q-7** Decision: proteção do número do cartão em repouso que preserva a unicidade e a ordem pelo número real, como a criptografia do armazenamento como um todo. Aplicado em AC-12, AC-14, BR-7, NFR-3, UC-1 e Out of scope. [DEC-0155]
- [ ] **Q-8** O que o registro por evento (004) e a marcação de fraude (005) fazem quando o código de identificação da autorização chega com mais de 6 caracteres ou o motivo da resposta com mais de 4 (DEC-0152)? Pela BR-6 da 004, os campos do esquema do legado sem regra de normalização são gravados como recebidos, e então o armazenamento rejeitaria a gravação pelo tamanho (AC-16). As opções são:
  - **(a)** Truncar no tamanho (6 e 4), como os textos de tamanho fixo da BR-4 da 004, sem rejeitar o evento ou o pedido. Acrescenta uma regra de normalização à 004 e à 005 para esses dois campos novos.
  - **(b)** Rejeitar o evento (aviso no Registro de erro, na 004) ou recusar o pedido ("INVALID INPUT: <regra violada>", na 005) antes de gravar. Acrescenta uma regra de validação nas duas.
  - **(c)** Deixar o armazenamento rejeitar a gravação, que os fluxos tratam como falha de gravação (erro crítico na 004; "SYSTEM ERROR DB2 CODE …" na 005). Não muda as regras da 004 e da 005, mas transforma um dado de origem longo em falha de sistema.
  - **(d)** Manter esses dois campos sem limite de tamanho, como a DEC-0151 fez com os demais campos gravados como recebidos. O esquema do legado deixa de ser preservado também nesses dois campos.

  **Recommendation:** (a), porque segue a regra de tamanho fixo já aprovada na 004, não gera novas rejeições nem falhas de sistema e mantém os tamanhos da DEC-0152. Affects AC-16, AC-17, BR-2, BR-10.
- [ ] **Q-9** Quem usa a consulta dos Registros de fraude (DEC-0154) e recebe a permissão própria dela (DEC-0080)? No modelo de domínio, a Gestão de fraude é tanto a área de analistas quanto um sistema externo, e a marcação de fraude da 005 só pode ser chamada pelo sistema de Gestão de fraude (DEC-0149). As opções são:
  - **(a)** Só o sistema de Gestão de fraude (EXT-1), autenticado e com a permissão própria da consulta, como na marcação de fraude; uma tela para analistas fica em outra funcionalidade.
  - **(b)** Analistas da área de Gestão de fraude, por uma tela, com a permissão própria da consulta. Exige especificar a tela nesta funcionalidade, e a Gestão de fraude deixa de ser EXT-1 aqui.
  - **(c)** Os dois, com a mesma permissão.

  **Recommendation:** (a), porque segue o modelo de acesso já decidido para a marcação de fraude (DEC-0149) e mantém esta funcionalidade sem tela. Affects US-5, AC-22, BR-12, NFR-2, NFR-3, UC-2, EXT-1.
- [ ] **Q-10** A consulta devolve todos os Registros de fraude do cartão de uma vez, ou em partes? As fontes não falam de volume nem de paginação da consulta. As opções são:
  - **(a)** Todos os registros do cartão numa única resposta, como hoje está em AC-19 e BR-11.
  - **(b)** Em páginas de tamanho fixo, com continuação a partir do último cartão e timestamp devolvidos (paginação por chave, sem limite de páginas, como a DEC-0055 decidiu para a navegação das autorizações pendentes). Exige definir o tamanho da página.
  - **(c)** Só os N registros mais recentes do cartão, sem continuação. Exige definir N.

  **Recommendation:** (b), porque a ordem da estrutura de unicidade permite continuar pela chave sem reler registros, segue o padrão de paginação já decidido no projeto e não limita a análise de cartões com muitas autorizações. Affects AC-19, BR-11, NFR-4, UC-2.
