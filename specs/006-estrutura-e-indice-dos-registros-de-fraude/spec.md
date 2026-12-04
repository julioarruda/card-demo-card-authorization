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

Sem esta funcionalidade, a Gestão de fraude e qualquer rotina que conheça o registro do legado não têm garantia de que o registro, os valores do indicador de fraude e o índice continuam reconhecíveis e íntegros.

## Users and goals
- **Gestão de fraude** (área que analisa suspeitas de fraude e consome os registros de fraude): quer encontrar, para cada autorização, um único registro com os mesmos dados e os mesmos valores do legado. Quer também ver primeiro a autorização mais recente de cada cartão.
- **Registro por evento (funcionalidade 004) e marcação de fraude (funcionalidade 005)**: os fluxos que gravam o Registro de fraude. Eles dependem de o armazenamento recusar dados fora da estrutura e chaves repetidas, para tratar essas recusas pelas suas próprias regras.

Nesta spec:
- Os valores monetários dos exemplos estão no formato brasileiro (1.500,00 = mil e quinhentos).
- Os timestamps estão em UTC.
- Os números de cartão dos exemplos são fictícios.
- Um texto entre aspas, como "SALE", é o texto exatamente como gravado.
- Nos exemplos, um espaço em branco que importa para o resultado é escrito como "·".
- "Gravação" é qualquer criação ou alteração de um Registro de fraude, venha de qual fluxo vier.

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como Gestão de fraude, quero que o Registro de fraude guarde, por autorização, os dados do cartão, da transação, do estabelecimento e do ponto de venda e os indicadores de correspondência e de fraude, com os tipos, tamanhos e obrigatoriedade do legado, para analisar as autorizações com dados completos e íntegros. [CLM-0523, CLM-0524, CLM-0983]
- **US-2** Como Gestão de fraude, quero que o próprio armazenamento impeça dois Registros de fraude com o mesmo número do cartão e o mesmo timestamp da autorização, para nunca ter duplicidade, qualquer que seja o fluxo que grava. [CLM-0984, CLM-1067, CLM-1071]
- **US-3** Como Gestão de fraude, quero que os Registros de fraude fiquem ordenados por cartão e, dentro de cada cartão, da autorização mais recente para a mais antiga, para ver primeiro a autorização mais recente. [CLM-1066, CLM-1070]
- **US-4** Como Gestão de fraude, quero que o esquema do registro, o domínio F e R do indicador de fraude e o nome do índice XAUTHFRD sejam preservados, para continuar reconhecendo o registro, seus valores e seu índice como no legado. [CLM-0524, CLM-0530, CLM-1074]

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
- **AC-12** (US-3) Dados estes Registros de fraude, gravados nesta ordem:
  - cartão 9999000011113333 às 2026-03-15 10:00:00.000000;
  - cartão 9999000011112222 às 2026-03-15 14:30:05.123456;
  - cartão 9999000011112222 às 2026-03-14 09:00:00.000000;
  - cartão 9999000011112222 às 2026-03-15 14:30:05.123457.

  Quando os registros são percorridos na ordem do índice XAUTHFRD, então a ordem é esta, independentemente da ordem de gravação:
  1. 9999000011112222 às 2026-03-15 14:30:05.123457;
  2. 9999000011112222 às 2026-03-15 14:30:05.123456;
  3. 9999000011112222 às 2026-03-14 09:00:00.000000;
  4. 9999000011113333 às 2026-03-15 10:00:00.000000.

  Ou seja: cartão em ordem crescente e, dentro de cada cartão, timestamp em ordem decrescente. [CLM-1066, CLM-1070]
- **AC-13** (US-4) Dado o Registro de fraude do sistema novo, quando sua estrutura é comparada campo a campo com a do registro do legado (lista de ENT-1 e tamanhos de BR-2), então cada campo do legado existe no registro, com nome rastreável ao nome do legado, tipo equivalente, o mesmo tamanho e a mesma obrigatoriedade. Nenhum campo do legado falta, inclusive o código de identificação da autorização e o motivo da resposta, e não há campo que não exista no legado. [CLM-0522, CLM-0523, CLM-0524, CLM-0990, CLM-0992, CLM-1009, DEC-0016]
- **AC-14** (US-4) Dado o Registro de fraude do sistema novo, quando sua estrutura de unicidade é inspecionada, então ela atende a estas condições:
  - chama-se XAUTHFRD;
  - é única;
  - é composta exatamente por dois campos, nesta ordem: o número do cartão, em ordem crescente, e o timestamp da autorização, em ordem decrescente;
  - está ativa, sem nenhum modo de gravação que a desabilite ou a contorne.

  [CLM-1065, CLM-1066, CLM-1069, CLM-1070, CLM-1073, CLM-1074, DEC-0050]
- **AC-15** (US-4) Dado que não existem Registros de fraude para a chave do cartão 9999000011112222 com o timestamp 2026-03-15 14:30:05.123456 nem para a do mesmo cartão com o timestamp 2026-03-15 14:30:05.123457, quando a marcação de fraude grava o primeiro com a ação "F" (fraude confirmada) e o segundo com a ação "R" (fraude removida), então o primeiro registro guarda o indicador de fraude confirmada e o segundo o de fraude removida. Esses indicadores são, respectivamente, "Y" e "N", pelo mapeamento decidido. Quando uma gravação tenta guardar no indicador de fraude qualquer outro valor, como "X" ou vazio, a gravação é rejeitada e nenhum Registro de fraude é criado ou alterado: o indicador só admite os dois valores do domínio F/R. [CLM-0530, CLM-0531, CLM-0622, CLM-1005, DEC-0039]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** Existe um Registro de fraude por evento de autorização, identificado pela combinação do número do cartão e do timestamp da autorização. A unicidade é dessa combinação, e não do número do cartão sozinho: a decisão da chave composta prevalece sobre as fontes que tratam o cartão como chave única. (AC-8, AC-9, AC-10, AC-11) [CLM-0527, CLM-0544, CLM-0983, CLM-0984, CLM-1067, CLM-1069, DEC-0008]
- **BR-2** Os campos do Registro de fraude têm estes tipos e tamanhos do legado:
  - número do cartão: texto de 16 caracteres;
  - timestamp da autorização: data e hora com microssegundos;
  - tipo de autorização: texto de 4;
  - tipo de mensagem: texto de 6;
  - origem da mensagem: texto de 6;
  - código de identificação da autorização: texto de 6;
  - motivo da resposta: texto de 4;
  - valor da transação e valor aprovado: decimal de 12 dígitos com 2 casas;
  - MCC: texto de 4;
  - país do adquirente: texto de 3;
  - ID do comerciante: texto de 15;
  - nome do comerciante: texto de até 22;
  - cidade do comerciante: texto de 13;
  - estado do comerciante: texto de 2;
  - CEP do comerciante: texto de 9;
  - modo de entrada do cartão: inteiro pequeno;
  - status de correspondência: 1 caractere;
  - indicador de fraude: 1 caractere;
  - data de relato: data;
  - conta: número de até 11 dígitos;
  - cliente: número de até 9 dígitos.

  Os campos que o registro já tem e que estas fontes não dimensionam mantêm o tamanho que já têm: validade do cartão com 4 caracteres, ID da transação com 15 caracteres, código de resposta e código de processamento. Os valores monetários são guardados em decimal exato. Uma gravação com valor acima do tamanho ou fora do tipo é rejeitada inteira. (AC-1, AC-4, AC-6, AC-13) [CLM-0985, CLM-0986, CLM-0987, CLM-0988, CLM-0989, CLM-0990, CLM-0992, CLM-0993, CLM-0994, CLM-0996, CLM-0997, CLM-0998, CLM-0999, CLM-1000, CLM-1001, CLM-1002, CLM-1003, CLM-1004, CLM-1005, CLM-1007, DEC-0043, DEC-0048]
- **BR-3** Nenhum campo do Registro de fraude pode ficar vazio, exceto os que uma regra de negócio declara opcionais. São obrigatórios estes campos:
  - número do cartão, timestamp e tipo de autorização;
  - ID do comerciante, CEP e ID da transação;
  - valor da transação e valor aprovado;
  - status de correspondência, indicador de fraude e data de relato;
  - conta e cliente.

  Os demais campos são opcionais, como já aprovado no registro por evento da funcionalidade 004. Essa aprovação é a permissão explícita que a regra do legado exige. A data de relato está sempre preenchida, inclusive quando o indicador é de fraude confirmada. (AC-5, AC-13) [CLM-1006, CLM-1009, CLM-1075, CLM-1076]
- **BR-4** O número do cartão é guardado exatamente como gravado, com 16 caracteres: sem conversão para número, sem remoção de espaços e sem preenchimento. (AC-2) [CLM-0527, CLM-0985, CLM-1075]
- **BR-5** O timestamp da autorização é guardado com a precisão completa de microssegundos e representa o instante em UTC. O armazenamento nunca o converte de fuso horário, qualquer que seja o fuso configurado no ambiente. (AC-3) [CLM-0986, CLM-1076, DEC-0007]
- **BR-6** O indicador de fraude só admite os dois valores do domínio do legado: F, fraude confirmada, e R, fraude removida. Pelo mapeamento decidido, eles são guardados como "Y" e "N", respectivamente. O status de correspondência do Registro de fraude só admite "Y" e "N". O armazenamento rejeita qualquer gravação com valor fora desses domínios. (AC-7, AC-15) [CLM-0530, CLM-0531, CLM-0622, CLM-1004, CLM-1005, DEC-0039, DEC-0049]
- **BR-7** A unicidade do Registro de fraude é garantida por uma estrutura única, cujo nome XAUTHFRD é preservado. Ela é composta exatamente pelo número do cartão, em ordem crescente, e pelo timestamp da autorização, em ordem decrescente, de modo que a autorização mais recente de cada cartão aparece primeiro. (AC-12, AC-14) [CLM-1065, CLM-1066, CLM-1069, CLM-1070, CLM-1074, DEC-0050]
- **BR-8** O próprio armazenamento rejeita, por violação de unicidade, qualquer criação ou alteração que produza uma combinação repetida de número do cartão e timestamp. Isso vale inclusive para gravações simultâneas. A estrutura de unicidade fica sempre ativa e não é desabilitada, ignorada nem contornada por nenhum fluxo, nem em alto volume. Essa rejeição é o que o registro por evento (004) e a marcação de fraude (005) tratam como "registro já existente", com a atualização só do indicador de fraude e da data de relato. Esta funcionalidade não muda essa atualização. (AC-8, AC-10, AC-11, AC-14) [CLM-1067, CLM-1071, CLM-1073, DEC-0006]
- **BR-9** Uma gravação rejeitada pela estrutura (campo obrigatório ausente, tamanho, tipo ou domínio) ou pela unicidade não cria nem altera nenhum Registro de fraude, nem parcialmente. (AC-4, AC-5, AC-6, AC-7, AC-8, AC-10, AC-15) [CLM-0524, CLM-1071]

## Non-functional requirements
- **NFR-1** [data] O Registro de fraude replica o esquema do legado em campos, tipos, tamanhos, obrigatoriedade e estrutura de índice, e essa correspondência é verificável campo a campo [CLM-0524]. Os tipos são convertidos para os tipos nativos da plataforma, sem a representação binária do legado [DEC-0016]. Os valores monetários ficam em decimal exato [DEC-0048], e o timestamp em UTC com microssegundos [DEC-0007]. A estrutura e a unicidade são impostas pelo próprio armazenamento, e não só pelos fluxos que gravam [CLM-1071]. Esta funcionalidade não exclui, não expurga e não migra Registros de fraude. (AC-1, AC-4, AC-8, AC-13)
- **NFR-2** [integration] Not applicable: a estrutura e o índice dependem só do próprio Registro de fraude, sem troca com programas, serviços ou sistemas externos [CLM-0520, CLM-0521, CLM-1068]. A estrutura do registro fica sincronizada com os dados de entrada do registro por evento (004) e da marcação de fraude (005): uma mudança de layout é feita nos dois lados ao mesmo tempo [CLM-0522]. (AC-13)
- **NFR-3** [security] O número do cartão é dado pessoal e continua protegido por criptografia em repouso e em trânsito [DEC-0051]. Essa proteção não pode desfazer a unicidade nem a ordem crescente pelo número do cartão (Q-7). Testes e especificações não usam números de cartão reais nem dados pessoais reais. (AC-2, AC-12, AC-14)
- **NFR-4** [performance] A estrutura de unicidade XAUTHFRD fica ativa em qualquer volume de gravações, sem ser desabilitada ou contornada para ganhar desempenho [CLM-1073]. Gravações simultâneas da mesma chave terminam com um único registro [CLM-1071]. As fontes não definem meta de tempo nem de volume: não há requisito de tempo nesta spec. (AC-11, AC-14)
- **NFR-5** [availability] A estrutura de unicidade faz parte da política de cópia e recuperação do Registro de fraude, que é o equivalente da diretriz COPY YES do legado. Depois de uma recuperação, a unicidade e a ordem continuam valendo sem reconstrução manual [CLM-1065, CLM-1072, DEC-0050]. (AC-14)
- **NFR-6** [compatibility] O nome XAUTHFRD da estrutura de unicidade é preservado [CLM-1074]. Os nomes dos campos são rastreáveis aos do legado [CLM-0524, DEC-0050]. O domínio F/R do indicador de fraude é preservado como o domínio aceito, com o mapeamento F→"Y" e R→"N" já usado nas funcionalidades 004 e 005 [CLM-0530, DEC-0039]. (AC-13, AC-14, AC-15)

## Use cases
- **UC-1** Gravar um Registro de fraude na estrutura e no índice preservados (US-1, US-2, US-3, US-4) [CLM-0523, CLM-1069]
  - Actors: o registro por evento (funcionalidade 004) e a marcação de fraude (funcionalidade 005), que pedem a gravação; o armazenamento do Registro de fraude.
  - Preconditions: o fluxo que pede a gravação já validou e normalizou os dados pelas suas próprias regras.
  - Main flow:
    1. O fluxo pede a criação de um Registro de fraude (ENT-1) com o número do cartão, o timestamp da autorização e os demais campos. [CLM-0983]
    2. O armazenamento verifica que os campos obrigatórios estão presentes e que cada campo respeita o tipo, o tamanho e o domínio do legado. [CLM-0524, CLM-1009, DEC-0039]
    3. O armazenamento verifica, pela estrutura de unicidade XAUTHFRD, que não existe registro com o mesmo número do cartão e o mesmo timestamp. [CLM-1067, CLM-1071]
    4. O armazenamento grava o registro, que passa a ocupar a sua posição na ordem do índice: cartão crescente e, dentro dele, timestamp decrescente. [CLM-1066, CLM-1070]
  - Alternative, from step 1: o fluxo pede a alteração de um registro existente. Os passos 2 e 3 valem para os valores alterados, e uma alteração que tornaria a chave igual à de outro registro é rejeitada por violação de unicidade. [CLM-1071]
  - Exception, from step 2: falta um campo obrigatório, ou um campo excede o tamanho, não é do tipo ou está fora do domínio. A gravação é rejeitada inteira e nada é gravado. O fluxo que pediu trata a rejeição como falha de gravação, pelas suas próprias regras. [CLM-0524, CLM-1009]
  - Exception, from step 3: já existe registro para o mesmo cartão e timestamp. A criação é rejeitada por violação de unicidade e o registro existente fica inalterado. O fluxo que pediu segue a sua regra de registro existente, que atualiza só o indicador de fraude e a data de relato. [CLM-1071, DEC-0006]
  - Postconditions: existe um único Registro de fraude para a chave, com todos os campos na estrutura do legado. Ele aparece na ordem do índice XAUTHFRD, com a autorização mais recente de cada cartão primeiro.

## Data
- **ENT-1** Registro de fraude
  - Identity: número do cartão mais timestamp da autorização (chave composta, estrutura única XAUTHFRD) [CLM-0984, CLM-1069, DEC-0008]
  - CARDNUM: text, required, personal data [CLM-0985, CLM-1075]
  - AUTHTS: date-time, required [CLM-0986, CLM-1076, DEC-0007]
  - AUTHTYPE: text, required [CLM-0987]
  - CARDEXPIRYDATE: text, optional
  - MESSAGETYPE: text, optional [CLM-0988]
  - MESSAGESOURCE: text, optional [CLM-0989]
  - AUTHIDCODE: text, optional [CLM-0990]
  - AUTHRESPCODE: text, optional
  - AUTHRESPREASON: text, optional [CLM-0992]
  - PROCESSINGCODE: text, optional
  - TRANSACTIONAMT: decimal, required [CLM-0993, DEC-0048]
  - APPROVEDAMT: decimal, required [CLM-0994, DEC-0048]
  - MERCHANTCATEGORYCODE: text, optional [CLM-0996]
  - ACQRCOUNTRYCODE: text, optional [CLM-0997]
  - MERCHANTID: text, required [CLM-0998]
  - MERCHANTNAME: text, optional [CLM-0999]
  - MERCHANTCITY: text, optional [CLM-1000]
  - MERCHANTSTATE: text, optional [CLM-1001]
  - MERCHANTZIP: text, required [CLM-1002]
  - POSENTRYMODE: number, optional [CLM-1003, DEC-0038]
  - TRANSACTIONID: text, required
  - MATCHSTATUS: enumeration, required, allowed: Y | N [CLM-1004, DEC-0049]
  - AUTHFRAUD: enumeration, required, allowed: Y | N [CLM-0530, CLM-1005, DEC-0039]
  - FRAUDRPTDATE: date, required [CLM-1006]
  - ACCTID: number, required [CLM-1007]
  - CUSTID: number, required [DEC-0043]

## Out of scope
- Mudar as regras de normalização, validação e rejeição do registro por evento (004) e da marcação de fraude (005), como a ação F/R e o status S/F da resposta. Também ficam de fora as mensagens "ADD SUCCESS", "UPDT SUCCESS", "SYSTEM ERROR DB2 CODE …" e "UPDT ERROR DB2 CODE …", a captura do código e do estado do erro, a hora e a data do sistema e a área de comunicação com o chamador. Tudo isso já foi entregue na 005. [CLM-0531, CLM-0532, CLM-0533, CLM-0534, CLM-0535, CLM-0536, CLM-0537]
- A composição do timestamp a partir da data AAMMDD e da hora HHMMSSmmm do pedido, já entregue na 005. A precisão de milissegundos citada pelo legado foi substituída pela de microssegundos. [CLM-0528, CLM-0529, DEC-0007]
- Replicar a representação binária e os tipos exatos do segmento de entrada do legado. Os dados são convertidos para tipos nativos. [CLM-0525, DEC-0016]
- Tornar o número do cartão único sozinho. [CLM-0527, CLM-0544, DEC-0008]
- Guardar no Registro de fraude os valores P, D, E e M do status de correspondência do Detalhe de autorização pendente. [CLM-0566, DEC-0049]
- Diretrizes físicas do DB2 sem equivalente na plataforma (volume de armazenamento, parâmetros literais do índice), que são mapeadas para o equivalente da plataforma. [DEC-0050]
- Telas, consultas ou relatórios que listem os Registros de fraude (Q-6).
- Excluir, expirar, expurgar ou migrar Registros de fraude do legado.
- Usar o Registro de fraude na decisão de autorização (motivos 5100 e 5200). [DEC-0003]

## Open questions
- [ ] **Q-1** "Os domínios F e R devem ser preservados" quer dizer que o indicador de fraude passa a guardar literalmente "F" e "R" no registro? O pedido e as fontes do legado [CLM-0530, CLM-0567] dizem que o campo guarda F e R, sem transformação. A DEC-0039, já aplicada nas funcionalidades 004 e 005, mapeia F→"Y" e R→"N". As opções são:
  - **(a)** Manter a DEC-0039: F e R continuam sendo o domínio aceito (a ação da marcação e o significado do indicador) e o registro guarda "Y"/"N". Não muda nada já entregue.
  - **(b)** Guardar "F"/"R" literalmente. Essa opção substitui a DEC-0039 e muda a 004 (AC-16, AC-29, AC-30, BR-9, NFR-6) e a 005 (BR-2, AC-1, AC-3, AC-5, AC-6, AC-7, NFR-6). Exige converter os registros já gravados e decidir como o "N" do evento da 004 (não suspeito) vira "R" (fraude removida), que tem outro significado.

  **Recommendation:** (a), porque cumpre a preservação do domínio F/R sem reabrir uma decisão aplicada em duas funcionalidades entregues e sem confundir "não suspeito" com "fraude removida". Affects AC-15, BR-6, NFR-6, ENT-1.
- [ ] **Q-2** O que "o esquema deve ser preservado" inclui? As opções são:
  - **(a)** A estrutura lógica: os mesmos campos, tipos equivalentes, tamanhos e obrigatoriedade, com nomes rastreáveis aos do legado, como hoje.
  - **(b)** Também os nomes físicos: o esquema CARDDEMO, a tabela AUTHFRDS e os campos com os nomes exatos do legado, inclusive a grafia MERCHANTCATAGORYCODE. Isso muda os nomes já usados pelas funcionalidades 004 e 005.

  [CLM-0522, CLM-0523, CLM-0524, CLM-0996]

  **Recommendation:** (a), com o mapeamento de cada nome do legado documentado, porque a DEC-0050 trata as diretrizes físicas do DB2 como intenção a mapear para a plataforma e a DEC-0016 já converte os tipos. Affects AC-13, NFR-1, NFR-6.
- [ ] **Q-3** Os campos que a funcionalidade 004 hoje grava como recebidos, sem limite de tamanho, têm tamanho no legado: tipo de mensagem e origem da mensagem com 6, MCC com 4, cidade do comerciante com 13 e estado com 2 [CLM-0988, CLM-0989, CLM-0996, CLM-1000, CLM-1001]. O código de resposta tem 2, pelo glossário. As fontes não dão o tamanho do código de processamento. Ao impor esses tamanhos (CLM-0524 e o pedido), o que acontece com um valor maior? As opções são:
  - **(a)** Truncar no tamanho do legado, como os demais textos de tamanho fixo da 004.
  - **(b)** Rejeitar o evento ou o pedido.
  - **(c)** Manter sem limite. Com isso, o esquema não é preservado nesses campos.

  As opções (a) e (b) substituem em parte a BR-6 e o AC-34 da 004 e a BR-10 da 005. Também falta definir o tamanho do código de processamento.

  **Recommendation:** (a), com o código de processamento de 6 caracteres, como no exemplo "000000" da 004, porque segue a regra de tamanho fixo já aprovada e não gera novas rejeições. Affects AC-13, BR-2, ENT-1.
- [ ] **Q-4** O código de identificação da autorização (6 caracteres) e o motivo da resposta (4 caracteres) existem no registro do legado [CLM-0990, CLM-0992], mas não no Registro de fraude atual nem nos dados de entrada da 004 e da 005. As opções são:
  - **(a)** Incluir os dois campos como obrigatórios e preenchê-los com espaços quando a origem não os envia.
  - **(b)** Incluí-los como opcionais, vazios quando a origem não os envia, e aceitá-los como dados opcionais do evento (004) e do pedido de marcação (005).
  - **(c)** Não incluí-los. Com isso, o esquema não é preservado.

  **Recommendation:** (b), porque preserva o esquema, segue a regra dos demais campos opcionais aprovados na 004 e não exige mudança dos remetentes atuais. Affects AC-13, BR-2, BR-3, ENT-1.
- [ ] **Q-5** Qual forma exata tem o nome do índice? A CLM-1074 exige exatamente CARDDEMO.XAUTHFRD, sem variação de maiúsculas, prefixo ou sufixo. A DEC-0050 pede um equivalente com nome rastreável. Hoje a unicidade tem um nome que contém XAUTHFRD, mas com prefixo e sufixo próprios. As opções são:
  - **(a)** Exatamente XAUTHFRD.
  - **(b)** CARDDEMO.XAUTHFRD, que só faz sentido junto com a Q-2 (b).
  - **(c)** Manter o nome atual que contém XAUTHFRD.

  **Recommendation:** (a), porque cumpre o pedido de preservar o nome e a rastreabilidade da DEC-0050 sem exigir o esquema CARDDEMO. Affects AC-14, BR-7, NFR-6.
- [ ] **Q-6** A ordem "mais recente primeiro" precisa de uma consulta nesta funcionalidade, ou é só uma propriedade da estrutura de unicidade, verificada ao percorrer os registros na ordem do índice? Nenhuma funcionalidade entregue lista os Registros de fraude.

  **Recommendation:** só a propriedade da estrutura, verificada como em AC-12. A consulta ou a lista para a Gestão de fraude fica em funcionalidade própria, com seus próprios critérios. Affects AC-12, BR-7, Out of scope.
- [ ] **Q-7** A criptografia em repouso do número do cartão [DEC-0051] precisa manter a unicidade e a ordem crescente pelo número do cartão real [CLM-1066, CLM-1069]? Uma proteção aplicada campo a campo ordenaria pelo valor protegido, e não pelo número do cartão. As opções são:
  - **(a)** Proteção que preserva a unicidade e a ordem pelo número real, como a criptografia do armazenamento como um todo.
  - **(b)** Proteção campo a campo, aceitando que a ordem por cartão deixe de refletir o número real.

  **Recommendation:** (a), porque mantém AC-12 e AC-14 sem enfraquecer a proteção exigida pela DEC-0051. Affects NFR-3, AC-12, AC-14.
