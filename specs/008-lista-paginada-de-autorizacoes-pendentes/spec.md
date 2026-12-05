# Spec: Lista paginada de autorizações pendentes

- **Feature:** 008-lista-paginada-de-autorizacoes-pendentes
- **Source:** `specs/008-lista-paginada-de-autorizacoes-pendentes/request.md` (pedido de negócio) e regras do legado Card Authorization (IMS/DB2/MQ) em `context.md` (proposta P-015 da capacidade CAP-004)
- **Date:** 2026-12-05
- **Format:** spec-3

## Problem
No legado, a tela de resumo de autorizações (CPVS) não mostra só os totais da conta: abaixo deles, lista as autorizações pendentes da conta, até cinco por página, e o usuário pagina com PF8 e PF7 e escolhe uma delas com "S" para ver o detalhe [CLM-0255, CLM-0816, CLM-0818, CLM-0873]. O sistema novo já oferece a consulta da conta e do resumo (funcionalidade 007), mas deixou a lista de fora e mantém PF7 e PF8 sem função. Hoje, quem analisa uma conta vê quantas autorizações foram aprovadas e recusadas, mas não consegue ver quais foram, quando ocorreram, se foram aprovadas ou recusadas, o status de correspondência delas nem o valor, nem escolher uma para examinar. Esta funcionalidade completa a tela de resumo com essa lista paginada, somente de leitura. A lista avisa quando o usuário chega ao fim ou ao início, guarda a posição de cada página já vista para voltar exatamente a ela, sem limite de páginas [DEC-0055], e permite selecionar uma autorização para ver o detalhe.

## Users and goals
- **Usuário da consulta de autorizações** (o mesmo da funcionalidade 007: pessoa da área de autorizações ou de atendimento, autenticada pelo provedor de identidade corporativo e com a permissão de consulta de conta e resumo de autorizações) [DEC-0080]. Quer percorrer as autorizações pendentes da conta consultada, página a página, nos dois sentidos, sem se perder. Também quer saber quando não há mais nada antes ou depois e escolher uma autorização para examinar o detalhe dela.

Nesta spec, os valores monetários dos exemplos estão no formato brasileiro (1.250,00 = mil duzentos e cinquenta), como na funcionalidade 007 [DEC-0170]. Os dados dos exemplos são fictícios. Salvo menção em contrário, os exemplos usam a "conta-base" da spec 007 (ID da conta 12345678901, com cliente, conta e Resumo de autorizações pendentes). Nela há 12 Detalhes de autorização pendente, chamados A1 a A12 **na ordem da lista** (BR-2), com IDs da transação TX0000000001 a TX0000000012:
- A1 tem data original "261203", hora original "143015", tipo de autorização "01", código de resposta "00", status de correspondência "P" e valor aprovado 1.250,00.
- A2 tem data original "261203", hora original "120501", tipo "01", código de resposta "05", status de correspondência "D" e valor aprovado 0,00.

A "conta-dois" é a conta 10987654321, que existe na Account & Card Master Data com cliente e resumo. Ela tem 7 Detalhes de autorização pendente, B1 a B7 na ordem da lista.

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como usuário da consulta de autorizações, quero ver, na tela de resumo da conta consultada, até cinco autorizações pendentes por página, cada uma com o ID da transação, a data, a hora, o tipo, o status A ou D, o status de correspondência e o valor, para saber quais autorizações a conta teve e como foram decididas. [CLM-0816, CLM-0874, CLM-0923]
- **US-2** Como usuário da consulta de autorizações, quero avançar com PF8 e voltar com PF7 entre as páginas da lista, ser avisado quando já estou no fim ou no início, e voltar sempre exatamente à página que vi antes, para percorrer todas as autorizações da conta sem me perder. [CLM-0818, CLM-0875, CLM-0901, CLM-0902, CLM-0903, CLM-0904, DEC-0055]
- **US-3** Como usuário da consulta de autorizações, quero marcar uma linha da lista com "S" e confirmar, para abrir o detalhe dessa autorização. [CLM-0873]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. When the criterion comes from an accepted claim
from the client's sources or from a project decision (both listed in `context.md`), cite it in brackets at the end
(`[CLM-0012]`, `[DEC-0003]`); without a citation, the criterion is an inference.
Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado a conta-base, quando o usuário informa o ID da conta 12345678901 e confirma, sem marcar nenhuma linha, então a tela exibe os dados da conta e do resumo como na funcionalidade 007. Ela exibe também a página 1 da lista, com exatamente cinco linhas, A1 a A5, nessa ordem. Cada linha traz o ID da transação, a data, a hora, o tipo, o status, a correspondência e o valor. A linha de A1 exibe "TX0000000001", "12/03/26", "143015", "01", "A", "P" e "1.250,00". A data é a data original da autorização, e não a data corrente. Nenhuma mensagem de navegação é exibida. [CLM-0816, CLM-0824, CLM-0867, CLM-0874, CLM-0905, CLM-0908, CLM-0909, CLM-0919, CLM-0920, CLM-0923, CLM-0924, DEC-0046, DEC-0168, DEC-0170]
- **AC-2** (US-1) Dado a conta-base exibida na página 1, quando o usuário olha a linha de A2, então ela exibe o status "D", porque o código de resposta é "05", a correspondência "D" e o valor "0,00", que é o valor aprovado, e não o valor da transação. Uma autorização com código de resposta "00" é sempre exibida com status "A", e qualquer outro código é exibido com "D". Depois da exibição, os Detalhes de autorização pendente e o Resumo continuam exatamente como estavam. [CLM-0907, CLM-0909, CLM-0919, CLM-0922, DEC-0052, DEC-0170]
- **AC-3** (US-1) Dado a conta 12345678901 com só 3 Detalhes de autorização pendente, quando o usuário a consulta, então a página 1 exibe as 3 autorizações nas linhas 1 a 3. As linhas 4 e 5 ficam vazias e sem campo de seleção disponível. A lista não tem próxima página. [CLM-0905, CLM-0911, CLM-0924, CLM-0925]
- **AC-4** (US-1) Dado uma consulta que não exibe os dados da conta, ou que os exibe sem Resumo de autorizações pendentes, então nenhuma linha da lista é exibida e nenhuma linha pode ser selecionada. No primeiro caso, a consulta exibiu uma das mensagens de ID inválido, de "não encontrado" ou de erro de sistema da funcionalidade 007. No segundo, exibiu a mensagem "Não há autorizações pendentes para a conta 12345678901." da funcionalidade 007, que continua sendo exibida. [CLM-0925, DEC-0053]
- **AC-5** (US-1) Dado a conta-base com o valor aprovado de A1 igual a 12.345.678,90 e o de A3 igual a 0,50, quando a página 1 é exibida, então o valor de A1 aparece como "12.345.678,90" e o de A3 como "0,50". Os valores seguem o formato brasileiro, com "." como separador de milhar e "," como separador decimal, e nunca o formato do legado (o valor de A1 nunca aparece como "12345678.90"). Os valores sempre têm duas casas decimais, sem sinal e sem arredondamento além do que já está guardado. [CLM-0909, CLM-0919, DEC-0048, DEC-0170]
- **AC-6** (US-1) Dado a conta-base, quando o usuário consulta a conta 12345678901 e a leitura das autorizações pendentes falha por motivo técnico, então a tela exibe a mensagem "Erro de sistema ao consultar as autorizações pendentes da conta 12345678901. Tente novamente.", sem nenhum código técnico. Os dados da conta e do resumo já lidos continuam exibidos. Nenhuma linha da lista é exibida e nenhuma linha pode ser selecionada. O campo do ID da conta fica pronto para uma nova consulta. Um único erro crítico é registrado no Registro de erro, com o ID da conta como chave do evento e os detalhes técnicos da falha. [CLM-0915, DEC-0022]
- **AC-7** (US-2) Dado a conta-base exibida na página 1, quando o usuário pressiona PF8, então a tela exibe a página 2 com A6 a A10, nessa ordem e sem nenhuma linha da página 1. Nenhuma mensagem de navegação é exibida, e os dados da conta e do resumo continuam como estavam. [CLM-0818, CLM-0840, CLM-0876, CLM-0877, CLM-0903, CLM-0911, DEC-0168]
- **AC-8** (US-2) Dado a conta-base exibida na página 2, quando o usuário pressiona PF8, então a tela exibe a página 3 com A11 e A12 nas linhas 1 e 2. As linhas 3 a 5 ficam vazias, sem nenhum dado da página 2 e sem campo de seleção disponível. [CLM-0905, CLM-0925, CLM-0926]
- **AC-9** (US-2) Dado a conta-base exibida na página 3, que é a última, quando o usuário pressiona PF8, então a tela exibe a mensagem "Você já está no fim da lista de autorizações." e continua na página 3, com A11 e A12. Pressionar PF8 de novo exibe a mesma mensagem, sem avançar e sem exibir uma página vazia. [CLM-0826, CLM-0904, CLM-0911]
- **AC-10** (US-2) Dado a conta 12345678901 com exatamente 5 Detalhes de autorização pendente, quando o usuário a consulta, então a página 1 exibe as 5. Quando ele pressiona PF8, a tela exibe a mensagem "Você já está no fim da lista de autorizações." e continua na página 1 com as mesmas 5 autorizações, sem exibir uma página vazia. [CLM-0877, CLM-0904, CLM-0911]
- **AC-11** (US-2) Dado a conta-base exibida na página 1, quando o usuário pressiona PF7, então a tela exibe a mensagem "Você já está no início da lista de autorizações." e continua na página 1, com A1 a A5. [CLM-0825, CLM-0902]
- **AC-12** (US-2) Dado a conta-base exibida na página 3, depois de o usuário ter avançado com PF8 a partir da página 1, quando ele pressiona PF7, então a tela exibe a página 2 com exatamente A6 a A10, as mesmas que tinha mostrado antes. Quando ele pressiona PF7 de novo, a tela exibe a página 1 com exatamente A1 a A5. Nenhuma mensagem de navegação é exibida. [CLM-0825, CLM-0841, CLM-0901, CLM-0906, CLM-0910, CLM-0912, CLM-0917, DEC-0168]
- **AC-13** (US-2) Dado a conta 12345678901 com 110 Detalhes de autorização pendente, de A1 a A110 na ordem da lista, quando o usuário consulta a conta e pressiona PF8 21 vezes, então ele chega à página 22, com A106 a A110. Ao pressionar PF7, ele volta à página 21, com A101 a A105. Ao continuar com PF7, cada página exibe as mesmas autorizações que exibiu na ida, até a página 1, com A1 a A5. Não há limite de 20 páginas em nenhum dos dois sentidos. [CLM-0839, CLM-0875, CLM-0876, DEC-0055, DEC-0168]
- **AC-14** (US-2) Dado a conta-base exibida na página 3, quando o usuário informa o ID 10987654321 da conta-dois e confirma, então a tela exibe a conta-dois e a página 1 da lista dela, com B1 a B5. PF7 exibe "Você já está no início da lista de autorizações.", e PF8 exibe a página 2, com B6 e B7. Da mesma forma, se o usuário confirma de novo o ID 12345678901 enquanto está na página 3 dessa conta, sem marcar nenhuma linha, a tela volta à página 1, com A1 a A5. [CLM-0842]
- **AC-15** (US-2) Dado a conta-base exibida na página 2, quando o usuário pressiona PF8 ou PF7 e a leitura das autorizações pendentes falha por motivo técnico, então a tela exibe a mensagem "Erro de sistema ao consultar as autorizações pendentes da conta 12345678901. Tente novamente.", sem nenhum código técnico. Nenhuma linha da lista é exibida e um único erro crítico é registrado no Registro de erro, com o ID da conta como chave do evento. A página atual continua sendo a 2: quando a leitura volta a funcionar, PF8 exibe a página 3 e PF7 exibe a página 1. [CLM-0915, CLM-0918, DEC-0022]
- **AC-16** (US-2) Dado a tela de resumo sem lista exibida (nenhuma conta foi consultada, ou a última consulta terminou como em AC-4 ou AC-6), quando o usuário pressiona PF7 ou PF8, então a tela exibe a mensagem "Consulte uma conta para ver as autorizações pendentes." e não lê nenhuma autorização. Dado a conta-base exibida na página 2, quando o usuário apaga o ID da conta ou digita outro sem confirmar e pressiona PF8, então a navegação vale para a conta exibida: a tela exibe a página 3 da conta 12345678901 e mostra de novo esse ID no campo. [CLM-0842, DEC-0172]
- **AC-17** (US-2) Dado a conta-base exibida na página 2, quando o usuário pressiona uma tecla sem função na tela, por exemplo PF5 ou PF12, então a tela exibe "Tecla inválida." e mantém a página 2, com A6 a A10. A tecla F3 e a ação "Voltar ao menu" continuam levando ao menu principal, como na funcionalidade 007. [CLM-0818]
- **AC-18** (US-3) Dado a conta-base exibida na página 2, quando o usuário marca "S" na linha 2 (A7) e confirma, então ele é levado ao detalhe da autorização A7, identificada pela conta 12345678901 e pela chave de A7, sem que a conta e o resumo sejam consultados de novo. Enquanto a tela de detalhe da autorização não existir, o usuário é levado a um substituto que mostra a identificação da autorização escolhida: a conta 12345678901, a chave de A7 e o ID da transação "TX0000000007". Quando o usuário volta desse substituto, a tela de resumo exibe de novo a conta 12345678901 na página 2 da lista, com A6 a A10. Marcar "s" minúsculo tem o mesmo efeito. [CLM-0873, CLM-0874, DEC-0169]
- **AC-19** (US-3) Dado a conta-base exibida na página 2, quando o usuário marca "X" (ou qualquer valor diferente de "S" e "s") na linha 2 e confirma, então a tela exibe a mensagem "Seleção inválida. Marque S em uma autorização da lista." O usuário não é levado ao detalhe, e a página 2 continua com A6 a A10. [CLM-0873]
- **AC-20** (US-3) Dado a conta-base exibida na página 3, com A11 e A12, quando chega uma seleção "S" para a linha 4, que não tem autorização, então a seleção é recusada com a mensagem de AC-19. O usuário não é levado a nenhum detalhe, e a página 3 continua como estava. [CLM-0924, CLM-0925]
- **AC-21** (US-3) Dado a conta-base exibida na página 1, quando o usuário marca "S" nas linhas 1 e 3 e confirma, então a tela exibe a mensagem "Selecione apenas uma autorização." O usuário não é levado a nenhum detalhe, e a página 1 continua com A1 a A5. [DEC-0171]
- **AC-22** (US-3) Dado a conta-base, quando um usuário não autenticado, ou sem a permissão de consulta de conta e resumo de autorizações, tenta exibir a lista, navegar com PF7 ou PF8 ou selecionar uma autorização, então o pedido é recusado e nenhuma autorização é exibida. Dado a conta-base exibida, quando chega uma seleção que aponta para uma autorização da conta-dois, que não está na lista exibida, então a seleção é recusada com a mensagem de AC-19 e nenhum dado da conta-dois é exibido. [DEC-0080]
- **AC-23** (US-1) Dado a conta-base em que A3 tem status de correspondência "E" e A4 tem status de correspondência "M", quando o usuário consulta a conta 12345678901, então a página 1 exibe A1 a A5, nessa ordem, sem deixar A3 nem A4 de fora. A linha de A3 exibe a correspondência "E" e a de A4 exibe "M". [CLM-0550, DEC-0173]
- **AC-24** (US-1) Dado a conta-base em que a data original de A1 está guardada como "2612", fora do formato AAMMDD, quando a página 1 é exibida, então a linha de A1 exibe a data "2612", exatamente como guardada, sem reformatar e sem deixá-la em branco. As demais linhas continuam exibindo a data original no formato MM/DD/AA, e a linha de A2 exibe "12/03/26". [CLM-0867, CLM-0908, DEC-0174]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** A lista é exibida na tela de resumo logo abaixo dos dados da conta e do resumo da funcionalidade 007, sempre que essa consulta exibe os dados da conta e encontra o Resumo de autorizações pendentes. Ela mostra todos os Detalhes de autorização pendente da conta exibida, qualquer que seja o status de correspondência (P, D, E ou M), no máximo cinco por página, nas linhas 1 a 5. Sem os dados da conta ou sem Resumo, a lista fica vazia. (AC-1, AC-3, AC-4, AC-23) [CLM-0816, CLM-0824, CLM-0874, CLM-0905, DEC-0053, DEC-0173]
- **BR-2** A ordem da lista é a da chave da autorização (a data e a hora da autorização registradas pelo sistema): a mais recente primeiro, como resulta da chave guardada em complemento no legado. Essa ordem é a mesma em todas as páginas e nos dois sentidos da navegação. (AC-1, AC-7, AC-12, AC-13) [CLM-0414, CLM-0824, DEC-0004, DEC-0168]
- **BR-3** Cada linha exibe:
  - o ID da transação, como guardado;
  - a data original da autorização: guardada como AAMMDD, é exibida como MM/DD/AA; quando não está no formato AAMMDD, é exibida como guardada, sem reformatar;
  - a hora original da autorização, exibida como guardada, HHMMSS, sem validação nem modificação;
  - o tipo de autorização, como guardado, em branco quando não houver;
  - o status de aprovação (BR-4);
  - o status de correspondência, com a letra guardada (P, D, E ou M);
  - o valor aprovado, e não o valor da transação, no formato brasileiro (separador de milhar "." e separador decimal ","), com duas casas decimais e sem sinal, por exemplo 1.250,00, e não no formato do legado (1250.00).

  (AC-1, AC-2, AC-5, AC-23, AC-24) [CLM-0550, CLM-0867, CLM-0908, CLM-0909, CLM-0919, CLM-0920, CLM-0923, DEC-0046, DEC-0048, DEC-0170, DEC-0174]
- **BR-4** O status de aprovação exibido é "A" quando o código de resposta da autorização é "00" e "D" com qualquer outro código. Ele só existe para exibição e não é guardado nem confundido com o status do registro. (AC-1, AC-2) [CLM-0907, CLM-0922, DEC-0052]
- **BR-5** A lista tem próxima página quando existe pelo menos uma autorização depois da quinta linha da página exibida. PF8 com próxima página exibe as cinco autorizações seguintes. PF8 sem próxima página exibe "Você já está no fim da lista de autorizações.", mantém a página e nunca exibe uma página vazia, nem quando a conta tem um múltiplo exato de cinco autorizações. (AC-7, AC-8, AC-9, AC-10) [CLM-0826, CLM-0877, CLM-0903, CLM-0904, CLM-0911, CLM-0913, CLM-0914]
- **BR-6** PF7 na página 1 exibe "Você já está no início da lista de autorizações." e mantém a página. Em qualquer outra página, PF7 volta à página anterior, que começa na mesma autorização em que começava quando foi exibida e mostra as mesmas autorizações que mostrou antes. (AC-11, AC-12, AC-13) [CLM-0825, CLM-0841, CLM-0901, CLM-0902, CLM-0906, CLM-0912, CLM-0917]
- **BR-7** Para voltar corretamente, o sistema guarda, enquanto a lista de uma conta está aberta:
  - o número da página atual;
  - a chave da primeira autorização de cada página já exibida;
  - a chave de onde começa a próxima página;
  - as chaves das autorizações das linhas exibidas.

  Não há limite de páginas guardadas: o limite de 20 páginas do legado não vale no sistema novo. (AC-12, AC-13, AC-18) [CLM-0839, CLM-0840, CLM-0874, CLM-0875, CLM-0876, CLM-0910, DEC-0055]
- **BR-8** Uma nova consulta (confirmar um ID de conta sem marcar nenhuma linha, mesmo que seja o ID da conta já exibida) descarta todo o estado de navegação anterior e começa na página 1. PF7 e PF8 nunca mudam a conta exibida: valem sempre para a última conta confirmada. Se o usuário apagou ou mudou o ID da conta no campo sem confirmar, PF7 e PF8 navegam na conta exibida e mostram de novo o ID dela no campo. (AC-14, AC-16) [CLM-0842, DEC-0172]
- **BR-9** Antes de exibir uma página, as cinco linhas são limpas, para que nenhum dado de uma página anterior continue visível. Só as linhas com autorização oferecem o campo de seleção, e as linhas vazias não podem ser selecionadas. (AC-3, AC-8, AC-20) [CLM-0924, CLM-0925, CLM-0926]
- **BR-10** Uma seleção é válida quando exatamente uma linha com autorização da página exibida está marcada com "S" ou "s" e o usuário confirma. Nesse caso, o usuário é levado ao detalhe dessa autorização, identificada pela conta e pela chave da autorização. Enquanto a tela de detalhe não existir, ele é levado a um substituto que mostra essa identificação (a conta, a chave e o ID da transação) e, ao voltar, encontra a lista na mesma página em que estava. Qualquer outro valor de seleção, uma linha sem autorização ou uma autorização que não está na lista exibida é recusada com "Seleção inválida. Marque S em uma autorização da lista." Mais de uma linha marcada é recusada com "Selecione apenas uma autorização." e nenhum detalhe é aberto. Nos casos recusados, a página fica como estava. (AC-18, AC-19, AC-20, AC-21, AC-22) [CLM-0873, CLM-0874, DEC-0169, DEC-0171]
- **BR-11** Uma falha técnica na leitura das autorizações pendentes, ao exibir a primeira página ou ao navegar, interrompe a exibição da lista:
  - a mensagem diz, em português e sem códigos técnicos, que houve erro de sistema ao consultar as autorizações pendentes da conta;
  - nenhuma linha é exibida;
  - o campo do ID da conta fica pronto para uma nova consulta;
  - um único erro crítico é registrado no Registro de erro, com o ID da conta como chave do evento.

  O número da página atual não muda, e o sistema não tenta de novo. (AC-6, AC-15) [CLM-0915, CLM-0918, DEC-0022]
- **BR-12** A lista é somente de leitura: exibir, navegar e selecionar não criam, não alteram e não excluem Detalhes de autorização pendente nem o Resumo. (AC-2, AC-7)
- **BR-13** Na tela de resumo, PF8 avança e PF7 volta na lista. A confirmação consulta a conta ou abre a autorização selecionada. A tecla F3 e a ação "Voltar ao menu" seguem como na funcionalidade 007. As demais teclas continuam sem função e exibem "Tecla inválida." sem mudar a página. Sem lista exibida, PF7 e PF8 exibem "Consulte uma conta para ver as autorizações pendentes." (AC-7, AC-11, AC-16, AC-17) [CLM-0818, DEC-0172]
- **BR-14** Só usuários autenticados pelo provedor de identidade corporativo e com a permissão de consulta de conta e resumo de autorizações da funcionalidade 007 podem exibir a lista, navegar e selecionar. A seleção só abre autorizações da conta exibida. (AC-22) [DEC-0080]

## Non-functional requirements
Each requirement has a category in brackets: [data], [integration], [security], [performance], [availability],
[audit], [compatibility] or [usability]. The first four are required: write the requirement or
"Not applicable: <reason>". Point to the affected criteria when there are any.
- **NFR-1** [data] A funcionalidade não guarda dados de negócio novos: lê os Detalhes de autorização pendente já gravados pela funcionalidade 001. O único dado novo é o estado de navegação da lista (ENT-3), que é por usuário, vale só enquanto a lista daquela conta está aberta e é descartado a cada nova consulta (BR-8). Os valores monetários são decimais exatos com duas casas [DEC-0048]. (AC-1, AC-5, AC-13, AC-14)
- **NFR-2** [integration] Not applicable: a lista lê só os Detalhes de autorização pendente mantidos por este sistema. As consultas à Account & Card Master Data e a volta ao menu da Security & Navigation continuam as da funcionalidade 007, sem mudança.
- **NFR-3** [security] O acesso exige a autenticação pelo provedor de identidade corporativo e a permissão de consulta de conta e resumo de autorizações da funcionalidade 007 [DEC-0080]. As chaves guardadas no estado de navegação e o valor de seleção vindos da tela são validados: uma seleção só abre uma autorização que está na lista exibida da conta exibida, e nunca dá acesso à autorização de outra conta. A lista não exibe o número do cartão; se ele trafegar, é protegido por criptografia em trânsito [DEC-0051]. Testes e especificações usam só dados fictícios. (AC-20, AC-22)
- **NFR-4** [performance] Cada página exibida lê no máximo seis Detalhes de autorização pendente (as cinco linhas e mais uma para saber se há próxima página), qualquer que seja o número da página ou a quantidade de autorizações da conta, que pode chegar a 100.000 [CLM-0911, DEC-0055, DEC-0075]. As fontes não definem meta de tempo de resposta. (AC-7, AC-13)
- **NFR-5** [audit] Só as falhas técnicas de leitura deixam registro: um único erro crítico no Registro de erro [DEC-0022]. A exibição, a navegação, os avisos de fim e de início e as seleções recusadas não são registrados, porque o nível padrão de log é só de erros [DEC-0065]. (AC-6, AC-15)
- **NFR-6** [usability] Como na funcionalidade 007, as mensagens são exibidas em português e sem códigos técnicos (como o código de retorno do banco citado nas mensagens do legado). Os detalhes técnicos ficam no Registro de erro. (AC-6, AC-9, AC-11, AC-15, AC-16, AC-19, AC-21) [CLM-0902, CLM-0904, CLM-0915, CLM-0918]

## Use cases
When the feature has a flow that a person or another system follows (most features do). Each use case realises the
stories in parentheses on its first line, and every story is realised by a use case. Business words only: what the
actors do and what the system answers, never screens' widgets, routes or tables. Number the main flow's steps; each
alternative or exception says the step it starts from. Name the systems (`EXT-n`) and the data (`ENT-n`) where a step
involves them. Delete this section only when the feature has no such flow (a rule's change, a report's column).
- **UC-1** Ver a primeira página das autorizações pendentes da conta (US-1) [CLM-0816, CLM-0824]
  - Actors: usuário da consulta de autorizações.
  - Preconditions: o usuário está autenticado, tem a permissão de consulta de conta e resumo de autorizações e está na tela de resumo [DEC-0080].
  - Main flow:
    1. O usuário informa o ID da conta e confirma, sem marcar nenhuma linha.
    2. O sistema consulta e exibe os dados da conta e do Resumo de autorizações pendentes (ENT-2), como na funcionalidade 007.
    3. O sistema descarta o estado de navegação anterior e começa um novo na página 1 (ENT-3). [CLM-0842]
    4. O sistema lê, na ordem da lista (a mais recente primeiro), até seis Detalhes de autorização pendente (ENT-1) da conta, qualquer que seja o status de correspondência. [CLM-0824, CLM-0911, DEC-0168, DEC-0173]
    5. O sistema limpa as cinco linhas e exibe as cinco primeiras autorizações, cada uma com o ID da transação, a data, a hora, o tipo, o status A ou D, a correspondência e o valor aprovado no formato brasileiro. Só as linhas preenchidas ficam selecionáveis. [CLM-0907, CLM-0908, CLM-0909, CLM-0923, CLM-0924, CLM-0925, CLM-0926, DEC-0046, DEC-0170, DEC-0174]
    6. O sistema guarda a chave de cada linha exibida e a da primeira autorização da página, e registra se há próxima página, que existe quando foi lida uma sexta autorização. [CLM-0840, CLM-0874, CLM-0877, CLM-0910, CLM-0911]
  - Alternative, from step 2: a consulta da funcionalidade 007 não exibe os dados da conta, ou não encontra o Resumo. O sistema não lê autorizações, não exibe linhas e não deixa nenhuma linha selecionável, e o caso de uso termina. [DEC-0053]
  - Alternative, from step 4: a conta tem cinco autorizações ou menos. No passo 5, o sistema exibe as que houver, deixa as linhas restantes vazias e não selecionáveis e, no passo 6, registra que não há próxima página. [CLM-0905, CLM-0911]
  - Exception, from step 4: a leitura falha por motivo técnico. O sistema registra um erro crítico no Registro de erro (ENT-4) e exibe "Erro de sistema ao consultar as autorizações pendentes da conta <ID da conta>. Tente novamente." Os dados da conta e do resumo continuam exibidos, nenhuma linha é exibida, e o campo do ID da conta fica pronto para uma nova consulta. [CLM-0915, DEC-0022]
  - Postconditions: a página 1 da lista da conta está exibida e o estado de navegação está na página 1. Nada foi gravado além desse estado.
- **UC-2** Navegar entre as páginas da lista (US-2) [CLM-0818, CLM-0875]
  - Actors: usuário da consulta de autorizações.
  - Preconditions: a lista de uma conta está exibida, em uma página qualquer.
  - Main flow:
    1. O usuário pressiona PF8. [CLM-0818]
    2. O sistema verifica, no estado de navegação (ENT-3), que há próxima página. [CLM-0877]
    3. O sistema lê, a partir da chave de início da próxima página, até seis Detalhes de autorização pendente (ENT-1), limpa as linhas e exibe as cinco seguintes. [CLM-0840, CLM-0903, CLM-0905, CLM-0926]
    4. O sistema passa à página seguinte, guarda a chave da primeira autorização dela e as das linhas exibidas, e registra se há próxima página. [CLM-0876, CLM-0910, CLM-0911]
  - Alternative, from step 1: o usuário pressiona PF7 numa página maior que 1. O sistema volta uma página e se reposiciona na chave guardada da primeira autorização dela. Ele lê até seis autorizações a partir dessa chave e exibe as mesmas cinco que a página mostrou antes, depois segue para o passo 4 sem avançar o número da página. [CLM-0825, CLM-0841, CLM-0901, CLM-0906, CLM-0912, CLM-0917, DEC-0055]
  - Exception, from step 1: o usuário pressiona PF7 na página 1. O sistema exibe "Você já está no início da lista de autorizações." e mantém a página. [CLM-0902]
  - Alternative, from step 1: o usuário apagou ou mudou o ID da conta no campo sem confirmar. A navegação vale para a conta exibida: o sistema segue o fluxo nessa conta e mostra de novo o ID dela no campo. [CLM-0842, DEC-0172]
  - Exception, from step 1: não há lista exibida. O sistema exibe "Consulte uma conta para ver as autorizações pendentes." e não lê nada. [CLM-0842, DEC-0172]
  - Exception, from step 1: o usuário pressiona uma tecla sem função. O sistema exibe "Tecla inválida." e mantém a página. [CLM-0818]
  - Exception, from step 2: não há próxima página. O sistema exibe "Você já está no fim da lista de autorizações." e mantém a página, sem exibir uma página vazia. [CLM-0826, CLM-0904]
  - Exception, from step 3: a leitura falha por motivo técnico. O sistema registra um erro crítico no Registro de erro (ENT-4), exibe a mensagem de erro de sistema de UC-1, não exibe linhas e mantém o número da página atual. [CLM-0915, CLM-0918, DEC-0022]
  - Postconditions: a página pedida está exibida com as autorizações que lhe cabem. O estado de navegação permite voltar a qualquer página já vista, sem limite de páginas.
- **UC-3** Selecionar uma autorização para ver o detalhe (US-3) [CLM-0873, DEC-0169]
  - Actors: usuário da consulta de autorizações.
  - Preconditions: a lista de uma conta está exibida, com pelo menos uma autorização.
  - Main flow:
    1. O usuário marca "S" ou "s" em uma linha com autorização e confirma. [CLM-0873]
    2. O sistema verifica que só uma linha está marcada, que o valor é "S" ou "s" e que a linha tem uma autorização da lista exibida da conta exibida (ENT-3). [CLM-0874, CLM-0925]
    3. O sistema leva o usuário ao detalhe dessa autorização (ENT-1), identificada pela conta e pela chave da autorização, sem consultar de novo a conta e o resumo. Enquanto a tela de detalhe não existir, o detalhe é um substituto que mostra a conta, a chave e o ID da transação da autorização escolhida. [CLM-0873, DEC-0169]
    4. O usuário volta do substituto, e o sistema exibe de novo a lista da conta exibida na mesma página, com as mesmas autorizações (ENT-3). [DEC-0169]
  - Alternative, from step 1: nenhuma linha está marcada. A confirmação é uma nova consulta (UC-1).
  - Exception, from step 2: o valor marcado não é "S" nem "s", a linha não tem autorização, ou a autorização não está na lista exibida. O sistema exibe "Seleção inválida. Marque S em uma autorização da lista." e mantém a página.
  - Exception, from step 2: mais de uma linha está marcada. O sistema exibe "Selecione apenas uma autorização.", não abre nenhum detalhe e mantém a página. [DEC-0171]
  - Exception, from step 1: o usuário não está autenticado ou não tem a permissão. O pedido é recusado e nenhuma autorização é exibida. [DEC-0080]
  - Postconditions: o usuário viu a identificação da autorização escolhida e, ao voltar, está na mesma página da lista em que estava. Nada foi gravado.

## Data
The data the feature stores, changes or shows; delete this section when there is none. Use the domain model's names
when they are there; an entity of the domain model that the feature uses is declared here with the same name. One
attribute per line: `name: type, required|optional[, personal data][, allowed: a | b]`. Types: text, number, decimal,
date, date-time, boolean, enumeration (with its allowed values), reference ENT-n.
- **ENT-1** Detalhe de autorização pendente (só lido e exibido)
  - Identity: a conta mais a chave da autorização (data e hora da autorização registradas pelo sistema) [CLM-0414]
  - resumo da conta: reference ENT-2, required [CLM-0381]
  - data da autorização: date, required [CLM-0414]
  - hora da autorização: text, required [CLM-0414, DEC-0024]
  - PAAUTHORIGDATE (data original da autorização): text, required [CLM-0867, CLM-0908, DEC-0046]
  - PAAUTHORIGTIME (hora original da autorização): text, required [CLM-0908, CLM-0920]
  - ID da transação: text, required [CLM-0923]
  - tipo de autorização: text, optional [CLM-0353, CLM-0923]
  - PAAUTHRESPCODE (código de resposta): enumeration, required, allowed: 00 | 05 [CLM-0405]
  - status de correspondência: enumeration, required, allowed: P | D | E | M [CLM-0550, CLM-0621]
  - PAAPPROVEDAMT (valor aprovado): decimal, required [CLM-0909, CLM-0919]
- **ENT-2** Resumo de autorizações pendentes (só verificada a existência; consultado pela funcionalidade 007)
  - Identity: um resumo por conta, localizado pelo ID da conta [CLM-0309]
  - ID da conta: number, required [CLM-0309]
- **ENT-3** Estado de navegação da lista de autorizações (novo; por usuário, enquanto a lista de uma conta está aberta)
  - Identity: um por usuário com a tela de resumo aberta
  - conta exibida: reference ENT-2, required [CLM-0842]
  - número da página atual: number, required [CLM-0876]
  - chave da primeira autorização de cada página exibida: text, required (uma por página, sem limite de páginas) [CLM-0910, DEC-0055]
  - chave de início da próxima página: text, optional [CLM-0840]
  - há próxima página: boolean, required [CLM-0877, CLM-0911]
  - chaves das autorizações das linhas exibidas: text, optional (até cinco) [CLM-0874]
- **ENT-4** Registro de erro (só nas falhas técnicas de leitura da lista) [DEC-0022]
  - Identity: none
  - data: date, required
  - hora: text, required
  - nível: enumeration, required, allowed: aviso | crítico [DEC-0022]
  - mensagem: text, required
  - chave do evento: text, optional

## Supersedes
- 007-consulta-de-conta-e-resumo-de-autorizacoes: AC-13, BR-9 — replaced by AC-7, AC-11, AC-16, AC-17 and BR-13 of this spec. PF7 e PF8 deixam de ser teclas sem função na tela de resumo e passam a navegar na lista. A spec 007 deixou a lista, PF7, PF8 e a seleção "S" para uma funcionalidade própria futura (sua Q-4 e "Out of scope"), e este pedido é essa funcionalidade. As outras teclas sem função (PF5, PF12 etc.), F3 e "Voltar ao menu" continuam como a 007 define.

## Out of scope
- O conteúdo da tela de detalhe da autorização (CPVD): a hora em HH:MM:SS, o motivo da recusa, o status e a data do relatório de fraude, e a marcação e remoção de fraude com F5, inclusive a alternância da DEC-0041. A tela de detalhe fica para uma funcionalidade própria. Esta funcionalidade só leva o usuário ao detalhe da autorização escolhida e, enquanto essa tela não existir, a um substituto que mostra a identificação da autorização (AC-18). [CLM-0868, CLM-0870, CLM-0871, CLM-0872, DEC-0041, DEC-0169]
- A consulta do ID da conta, dos dados do cliente, dos limites e do resumo e a mensagem sem resumo, já entregues pela funcionalidade 007. A regra legada que zerava os campos do resumo sem resumo também fica de fora, porque foi substituída pela DEC-0053. [CLM-0823, CLM-0861, CLM-0863, CLM-0864, CLM-0865, CLM-0866, DEC-0053]
- A data e a hora correntes no cabeçalho de todas as telas, a reconstrução dos mapas com posições idênticas às do legado e a recriação dos códigos de transação CP00, CPVS e CPVD. São da moldura da aplicação e não da lista. [CLM-0852, CLM-0853, CLM-0856, CLM-0878]
- O limite de 20 páginas do legado, removido pela DEC-0055. [CLM-0839, CLM-0875]
- Filtrar, ordenar por outro critério ou mudar a quantidade de autorizações por página. Exibir o número do cartão, o valor da transação, o motivo da recusa ou o status do registro (A/R/H/C) na lista [DEC-0052].
- Criar, alterar, excluir, expirar ou arquivar autorizações (decisão, funcionalidades 001 e 003, e purge de autorizações expiradas).
- Excluir da lista os Detalhes de autorização pendente marcados ou arquivados pelo purge: a funcionalidade do purge decidirá se eles saem da lista. [DEC-0173]

## Open questions
- [x] **Q-1** Até onde vai a seleção "S" nesta funcionalidade: só leva ao detalhe da autorização escolhida ou inclui a tela de detalhe completa (HH:MM:SS, motivo, fraude, F5)? Decision: (a) a seleção só leva ao detalhe da autorização escolhida (conta e chave); a tela de detalhe completa fica para uma funcionalidade própria e, enquanto ela não existir, a seleção leva a um substituto que mostra a identificação da autorização e volta à mesma página da lista. [DEC-0169]
- [x] **Q-2** Em que ordem a lista mostra as autorizações: a mais recente primeiro (chave do legado em complemento) ou a mais antiga primeiro? Decision: (a) a mais recente primeiro, como resulta da chave do legado. [DEC-0168]
- [x] **Q-3** Em que formato o valor aparece na lista: brasileiro (1.250,00), como na 007, ou o do legado ZZZZZZZ9.99 (CLM-0909)? Decision: (a) formato brasileiro com duas casas, como na 007. [DEC-0170]
- [x] **Q-4** O que acontece quando o usuário marca "S" em mais de uma linha e confirma? Decision: (a) a seleção é recusada com "Selecione apenas uma autorização." e nenhum detalhe é aberto. [DEC-0171]
- [x] **Q-5** O que PF7 e PF8 fazem sem lista exibida, ou com o ID da conta mudado no campo sem confirmar? Decision: (a) sem lista, exibem "Consulte uma conta para ver as autorizações pendentes."; com o ID mudado sem confirmar, navegam na conta exibida e mostram de novo o ID dela. [DEC-0172]
- [x] **Q-6** As autorizações expiradas (status de correspondência E) ou marcadas pelo purge entram na lista? Decision: (a) a lista mostra todos os Detalhes de autorização pendente da conta, qualquer que seja o status de correspondência, e a funcionalidade do purge decidirá se os arquivados saem da lista. [DEC-0173]
- [x] **Q-7** Como exibir uma data original que não está no formato AAMMDD? Decision: (a) ela é exibida como guardada, sem reformatar. [DEC-0174]
