# Spec: Consulta de conta e resumo de autorizações pendentes

- **Feature:** 007-consulta-de-conta-e-resumo-de-autorizacoes
- **Source:** `specs/007-consulta-de-conta-e-resumo-de-autorizacoes/request.md` (pedido de negócio) e regras do legado Card Authorization (IMS/DB2/MQ) em `context.md` (proposta P-014 da capacidade CAP-004)
- **Date:** 2026-12-05
- **Format:** spec-3

## Problem
No legado, a transação de resumo de autorizações (CPVS) permite ao usuário informar o ID de uma conta e ver, numa só tela, quem é o cliente, quais são os limites da conta e como estão as autorizações pendentes dela: quantas foram aprovadas e recusadas, os valores aprovados e recusados e os saldos de crédito e de saque [CLM-0255, CLM-0881, CLM-0882]. O sistema novo já decide as autorizações e mantém o Resumo de autorizações pendentes de cada conta (funcionalidades 001 e 003), mas não oferece nenhuma forma de um usuário consultar esse resumo junto com os dados da conta e do cliente. Sem esta funcionalidade, quem atende ou analisa uma conta não tem como ver a situação das autorizações pendentes nem conferir os limites e o titular, e não recebe nenhuma explicação quando a conta, o cliente ou o resumo não existem. Esta funcionalidade oferece essa consulta, somente de leitura, com mensagens claras em português para cada situação de erro, e a volta ao menu pela tecla F3 (a PF3 do legado) ou por uma ação visível "Voltar ao menu" [DEC-0162, DEC-0165].

## Users and goals
- **Usuário da consulta de autorizações** (pessoa da área de autorizações ou de atendimento que analisa ou atende contas de cartão, autenticada pelo provedor de identidade corporativo e com a permissão de consulta de conta e resumo de autorizações): quer informar o ID de uma conta e ver o titular, os limites e o resumo das autorizações pendentes dela, saber com clareza por que a consulta não trouxe dados quando algo não é encontrado, e voltar ao menu quando terminar. [DEC-0167]

Nesta spec os valores monetários dos exemplos estão no formato brasileiro (5.000,00 = cinco mil). Os dados dos exemplos são fictícios. Salvo menção em contrário, os exemplos usam a "conta-base": ID da conta 12345678901, presente na referência cruzada com o ID do cliente 123456789; conta com limite de crédito 5.000,00 e limite de crédito de saque 1.000,00; cliente 123456789 com nome "MARIA EXEMPLO", endereço "RUA DAS FLORES 100" / "CENTRO SAO PAULO SP" e telefone "(11) 90000-0000"; e um Resumo de autorizações pendentes da conta com contagem de aprovadas 3, valor aprovado 1.800,00, contagem de recusadas 1, valor recusado 200,00, saldo de crédito 1.800,00 e saldo de saque 0,00.

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como usuário da consulta de autorizações, quero informar o ID de uma conta, numérico de 11 dígitos, e ver os dados do cliente e os limites da conta, para identificar o titular e as condições de crédito da conta. [CLM-0820, CLM-0881, CLM-0896, DEC-0163]
- **US-2** Como usuário da consulta de autorizações, quero ver, na mesma consulta, o resumo das autorizações pendentes da conta, com as contagens e os valores de aprovadas e de recusadas e os saldos de crédito e de saque, para conhecer a situação das autorizações da conta. [CLM-0255, CLM-0882, DEC-0163]
- **US-3** Como usuário da consulta de autorizações, quero receber uma mensagem clara, em português e sem códigos técnicos, quando o ID informado é inválido, quando a conta, o cliente ou o resumo não são encontrados ou quando a consulta falha, para saber o que aconteceu e o que corrigir. [CLM-0821, CLM-0822, CLM-0844, DEC-0162]
- **US-4** Como usuário da consulta de autorizações, quero voltar ao menu com a tecla F3 (a PF3 do legado) ou com a ação visível "Voltar ao menu", e ser avisado quando usar uma tecla sem função na consulta, para navegar sem perder o controle da tela. [CLM-0884, CLM-0887, DEC-0165]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dado a conta-base, quando o usuário informa o ID da conta 12345678901 e confirma, então a consulta exibe o ID da conta 12345678901, o ID do cliente 123456789, o nome "MARIA EXEMPLO", as duas linhas do endereço "RUA DAS FLORES 100" e "CENTRO SAO PAULO SP", o telefone "(11) 90000-0000", o limite de crédito 5.000,00 e o limite de crédito de saque 1.000,00, ambos obtidos da Conta, sem nenhuma mensagem de erro; o número do cartão da referência cruzada não é exibido. [CLM-0820, CLM-0881, CLM-0894, CLM-0895, CLM-0896, CLM-0928, CLM-0932, CLM-0936, CLM-0939, DEC-0163]
- **AC-2** (US-2) Dado a conta-base, quando o usuário consulta a conta 12345678901, então a consulta exibe também o resumo de autorizações pendentes da conta, com os dados obtidos do Resumo de autorizações pendentes (e não da Conta): contagem de aprovadas 3, valor aprovado 1.800,00, contagem de recusadas 1, valor recusado 200,00, saldo de crédito 1.800,00 e saldo de saque 0,00; e, depois da consulta, a conta, o cliente e o resumo continuam exatamente como estavam. [CLM-0882, CLM-0940, DEC-0163]
- **AC-3** (US-2) Dado a conta-base sem nenhum Resumo de autorizações pendentes para a conta 12345678901, quando o usuário consulta essa conta, então a consulta exibe os dados do cliente e os limites da conta como em AC-1, exibe a mensagem "Não há autorizações pendentes para a conta 12345678901." e não exibe nenhum dado de resumo (contagens, valores aprovado e recusado e saldos de crédito e de saque ficam em branco, e não como zero); isso não é tratado como erro, nenhum resumo é criado e nada é registrado no Registro de erro. [CLM-0900, CLM-0941, DEC-0053, DEC-0163, DEC-0164]
- **AC-4** (US-3) Dado a consulta aberta, quando o usuário confirma com o ID da conta em branco, então a consulta exibe a mensagem "Informe o ID da conta.", não consulta a referência cruzada, a conta, o cliente nem o resumo, e não exibe nenhum dado. [CLM-0879, CLM-0897, CLM-0943, DEC-0162]
- **AC-5** (US-3) Dado a consulta aberta, quando o usuário confirma com o ID da conta "1234567890A", "12345 67890" ou "-1234567890", então a consulta exibe a mensagem "O ID da conta deve ser numérico.", não faz nenhuma consulta e não exibe nenhum dado. [CLM-0821, CLM-0844, CLM-0880, DEC-0162]
- **AC-6** (US-3) Dado a consulta aberta, quando o usuário confirma com o ID da conta numérico "1234567890" (10 dígitos) ou "123456789012" (12 dígitos), então a consulta exibe a mensagem "O ID da conta deve ter 11 dígitos.", não faz nenhuma consulta e não exibe nenhum dado; e o ID "00000000001", com 11 dígitos, é aceito e consultado. [CLM-0820, DEC-0162]
- **AC-7** (US-3) Dado que o ID da conta 99999999999 não existe na referência cruzada, quando o usuário consulta essa conta, então a consulta exibe a mensagem "Conta 99999999999 não encontrada.", sem códigos técnicos, não consulta a conta, o cliente nem o resumo, não exibe nenhum dado e deixa o campo do ID da conta pronto para correção, com o valor informado. [CLM-0821, CLM-0891, CLM-0929, DEC-0162]
- **AC-8** (US-3) Dado que o ID da conta 12345678901 existe na referência cruzada, mas a conta não é encontrada no cadastro de contas, quando o usuário consulta essa conta, então a consulta exibe a mensagem "Conta 12345678901 não encontrada no cadastro de contas.", sem códigos técnicos, não consulta o cliente nem o resumo, não exibe nenhum dado e deixa o campo do ID da conta pronto para correção. [CLM-0933, CLM-0935, DEC-0162]
- **AC-9** (US-3) Dado que a conta 12345678901 existe na referência cruzada e no cadastro de contas, ligada ao cliente 123456789, mas esse cliente não é encontrado no cadastro de clientes, quando o usuário consulta essa conta, então a consulta exibe a mensagem "Cliente 123456789 não encontrado.", sem códigos técnicos, não consulta o resumo, não exibe nenhum dado da conta, do cliente nem do resumo, e deixa o campo do ID da conta pronto para correção. [CLM-0937, DEC-0162]
- **AC-10** (US-3) Dado a conta-base, quando o usuário consulta a conta 12345678901 e a consulta da referência cruzada, da conta, do cliente ou do resumo falha por motivo técnico (por exemplo, a fonte está indisponível), então a consulta exibe, respectivamente, a mensagem "Erro de sistema ao consultar a referência cruzada da conta 12345678901. Tente novamente.", "Erro de sistema ao consultar a conta 12345678901. Tente novamente.", "Erro de sistema ao consultar o cliente 123456789. Tente novamente." ou "Erro de sistema ao consultar o resumo de autorizações da conta 12345678901. Tente novamente.", sem nenhum código técnico na mensagem, não faz as consultas seguintes, não exibe nenhum dado, e um único erro crítico é registrado no Registro de erro, com o ID da conta como chave do evento e os detalhes técnicos da falha. [CLM-0822, CLM-0930, CLM-0934, CLM-0938, CLM-0942, DEC-0022, DEC-0162]
- **AC-11** (US-3) Dado que a consulta exibe a mensagem de AC-7 para a conta 99999999999, quando o usuário informa o ID da conta 12345678901 da conta-base e confirma, então a mensagem anterior deixa de ser exibida e a consulta exibe os dados de AC-1 e AC-2; e, depois de qualquer resultado, a consulta continua aberta, pronta para receber outro ID de conta. [CLM-0821, CLM-0893]
- **AC-12** (US-4) Dado a consulta aberta, com ou sem um ID de conta digitado e com ou sem dados exibidos, quando o usuário pressiona a tecla F3 ou aciona a ação visível "Voltar ao menu", então, nos dois casos, o usuário é levado ao menu principal da Security & Navigation (ou, enquanto esse menu não existir, ao substituto que honra o mesmo contrato), sem que a referência cruzada, a conta, o cliente ou o resumo sejam consultados; e a ação "Voltar ao menu" está sempre visível na consulta. [CLM-0884, CLM-1595, CLM-1596, DEC-0165]
- **AC-13** (US-4) Dado a consulta exibindo os dados da conta-base, quando o usuário pressiona uma tecla sem função na consulta, por exemplo PF5, PF7, PF8 ou PF12, então a consulta exibe a mensagem "Tecla inválida.", sem códigos técnicos, não faz nenhuma consulta e mantém o ID da conta e os dados que já estavam na tela. [CLM-0844, CLM-0887, DEC-0162, DEC-0166]
- **AC-14** (US-1) Dado a conta-base, quando um usuário não autenticado pelo provedor de identidade corporativo, ou autenticado mas sem a permissão de consulta de conta e resumo de autorizações (por exemplo, um usuário que tem apenas permissões de outras operações), tenta consultar a conta 12345678901, então a consulta é recusada e nenhum dado da conta, do cliente ou do resumo é exibido; e um usuário de um perfil da área de autorizações ou de atendimento que recebeu essa permissão consegue consultar a conta como em AC-1. [DEC-0080, DEC-0167]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** O ID da conta é obrigatório e tem exatamente 11 dígitos numéricos (zeros à esquerda contam como dígitos). A validação segue esta ordem: em branco recebe "Informe o ID da conta."; com qualquer caractere que não seja dígito, inclusive espaço ou sinal, recebe "O ID da conta deve ser numérico."; numérico com quantidade de dígitos diferente de 11 recebe "O ID da conta deve ter 11 dígitos.". As mensagens são em português e sem códigos técnicos. Um ID inválido não dispara nenhuma consulta e não exibe nenhum dado. (AC-4, AC-5, AC-6) [CLM-0820, CLM-0844, CLM-0879, CLM-0880, CLM-0897, CLM-0943, DEC-0162]
- **BR-2** Com o ID válido, as consultas são feitas nesta ordem, e a primeira que não encontra o que procura ou falha interrompe as seguintes: (1) a referência cruzada, procurada pelo ID da conta, que fornece o ID do cliente; (2) a conta, pelo ID da conta da referência cruzada; (3) o cliente, pelo ID do cliente da referência cruzada; (4) o Resumo de autorizações pendentes, pelo ID da conta. A referência cruzada, a conta e o cliente são consultados na Account & Card Master Data, que é dona desses dados. (AC-1, AC-2, AC-7, AC-8, AC-9, AC-10) [CLM-0881, CLM-0894, CLM-0927, CLM-0928, CLM-0931, CLM-0932, CLM-0935, CLM-0936, CLM-0940]
- **BR-3** Quando todas as consultas encontram os dados, a consulta exibe: do cliente, o ID do cliente, o nome, as duas linhas do endereço e o telefone; da Conta, o ID da conta, o limite de crédito e o limite de crédito de saque; do Resumo de autorizações pendentes, a contagem de aprovadas, o valor aprovado, a contagem de recusadas, o valor recusado, o saldo de crédito e o saldo de saque. Os limites vêm sempre da Conta, e os saldos, as contagens e os valores vêm sempre do Resumo, nunca da Conta. Os valores monetários são exibidos com duas casas decimais, sem arredondamento além do que já está guardado. (AC-1, AC-2) [CLM-0882, CLM-0895, CLM-0896, CLM-0939, DEC-0048, DEC-0163]
- **BR-4** A falta de Resumo de autorizações pendentes para a conta não é erro: a consulta exibe os dados do cliente e os limites da conta, a mensagem "Não há autorizações pendentes para a conta <ID da conta>." e nenhum dado de resumo (os campos do resumo ficam em branco, e não como zero), e nada é registrado no Registro de erro. (AC-3) [CLM-0900, CLM-0941, DEC-0053, DEC-0162, DEC-0164]
- **BR-5** Quando a referência cruzada, a conta ou o cliente não é encontrado, a consulta exibe uma mensagem em português, sem códigos técnicos, que diz o que não foi encontrado e qual identificador foi procurado ("Conta <ID> não encontrada.", "Conta <ID> não encontrada no cadastro de contas." ou "Cliente <ID do cliente> não encontrado."), não exibe nenhum dado e deixa o campo do ID da conta pronto para correção. Esses casos não são registrados no Registro de erro, porque a mensagem já informa o usuário. (AC-7, AC-8, AC-9) [CLM-0821, CLM-0891, CLM-0929, CLM-0933, CLM-0937, DEC-0162]
- **BR-6** Uma falha técnica em qualquer das quatro consultas (resposta diferente de "encontrado" e "não encontrado") interrompe a consulta: a mensagem diz, em português e sem códigos técnicos, que houve erro de sistema e em qual consulta, nenhum dado é exibido e um único erro crítico é registrado no Registro de erro, com o ID da conta como chave do evento; os detalhes técnicos da falha ficam só no Registro de erro. O sistema não tenta de novo; o usuário pode repetir a consulta. (AC-10) [CLM-0822, CLM-0930, CLM-0934, CLM-0938, CLM-0942, DEC-0022, DEC-0162]
- **BR-7** A consulta é somente de leitura: não cria, não altera e não exclui a conta, o cliente, a referência cruzada nem o Resumo de autorizações pendentes. (AC-2, AC-3)
- **BR-8** Depois de qualquer resultado, de sucesso ou de erro, a consulta continua aberta e pronta para receber outro ID de conta; uma nova consulta substitui a mensagem e os dados anteriores. (AC-11) [CLM-0893]
- **BR-9** Na consulta, a confirmação do ID da conta dispara a consulta; a tecla F3 e a ação visível "Voltar ao menu" levam, as duas, ao menu principal da Security & Navigation sem consultar nada, e, enquanto esse menu não existir, a um substituto que honra o mesmo contrato. Qualquer outra tecla não tem função, inclusive PF7 e PF8, que ficam sem função até a funcionalidade própria da lista de autorizações pendentes; ela exibe "Tecla inválida." e mantém a tela como estava. (AC-12, AC-13) [CLM-0844, CLM-0884, CLM-0887, DEC-0165, DEC-0166]
- **BR-10** Só usuários autenticados pelo provedor de identidade corporativo e com a permissão própria de consulta de conta e resumo de autorizações podem usá-la. Essa permissão é dada aos perfis da área de autorizações e de atendimento; a permissão de outra operação não dá acesso a esta consulta. (AC-14) [DEC-0080, DEC-0167]

## Non-functional requirements
- **NFR-1** [data] A funcionalidade não guarda dados novos: lê o Resumo de autorizações pendentes já mantido pelas funcionalidades 001 e 003 e lê a referência cruzada, a conta e o cliente na Account & Card Master Data, sem guardar cópia deles. Os valores monetários são decimais exatos com duas casas [DEC-0048]; o ID da conta tem 11 dígitos [CLM-0820] e o ID do cliente tem 9 dígitos [DEC-0043]. (AC-1, AC-2, AC-3)
- **NFR-2** [integration] A referência cruzada, a conta e o cliente vêm da aplicação Account & Card Master Data (EXT-1), que é dona desses dados e é consultada por integração; a referência cruzada passa a ser consultada também pelo ID da conta, e não só pelo número do cartão, como nas funcionalidades 001 e 003 [CLM-0927, CLM-0931]. O menu principal pertence à aplicação Security & Navigation (EXT-2), que esta funcionalidade usa por integração e não constrói [CLM-1595, CLM-1596]. Enquanto uma dessas aplicações não estiver construída, vale um substituto que honre o mesmo contrato [DEC-0165]. (AC-1, AC-7, AC-8, AC-9, AC-10, AC-12)
- **NFR-3** [security] Só usuários autenticados pelo provedor de identidade corporativo e com a permissão própria de consulta de conta e resumo de autorizações têm acesso; essa permissão é dada aos perfis da área de autorizações e de atendimento, e permite restringir e auditar o acesso [DEC-0080, DEC-0167]. O nome, o endereço e o telefone do cliente são dados pessoais: são exibidos só a quem tem essa permissão e não aparecem no Registro de erro nem em outros logs. O número do cartão obtido da referência cruzada não é exibido e, se trafegar, é protegido por criptografia em trânsito [DEC-0051]. O ID da conta informado é validado antes de qualquer consulta (BR-1). Testes e especificações usam só dados fictícios. (AC-4, AC-5, AC-6, AC-14)
- **NFR-4** [performance] Not applicable: as fontes não definem meta de tempo de resposta nem de volume para a consulta; cada consulta faz no máximo quatro leituras (referência cruzada, conta, cliente e resumo) e nenhuma gravação.
- **NFR-5** [audit] As falhas técnicas deixam um único erro crítico no Registro de erro [DEC-0022]; consultas bem-sucedidas, IDs inválidos e dados não encontrados não são registrados, porque a mensagem já informa o usuário e o nível padrão de log é só de erros [DEC-0065]. (AC-3, AC-7, AC-10)
- **NFR-6** [usability] As mensagens são exibidas em português, sem códigos técnicos (como os códigos de resposta e de razão do legado ou códigos de mensagem), identificam o dado procurado (o ID da conta ou do cliente) e, nos erros de entrada e de dados não encontrados, deixam o campo do ID da conta pronto para correção; os detalhes técnicos ficam no Registro de erro [CLM-0929, CLM-0933, CLM-0937, DEC-0162]. (AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-13)

## Use cases
- **UC-1** Consultar a conta e o resumo de autorizações pendentes (US-1, US-2, US-3) [CLM-0255, CLM-0881, CLM-0882]
  - Actors: usuário da consulta de autorizações; o sistema de autorização; Account & Card Master Data (EXT-1).
  - Preconditions: o usuário está autenticado pelo provedor de identidade corporativo, tem a permissão de consulta de conta e resumo de autorizações e está com a consulta aberta [DEC-0080, DEC-0167].
  - Main flow:
    1. O usuário informa o ID da conta e confirma. [CLM-0820]
    2. O sistema valida que o ID tem exatamente 11 dígitos numéricos. [CLM-0844, CLM-0879, CLM-0880]
    3. O sistema procura a Referência cruzada (ENT-2) pelo ID da conta em EXT-1, a encontra e obtém o ID do cliente. [CLM-0894, CLM-0927, CLM-0928, CLM-0931]
    4. O sistema obtém a Conta (ENT-1) em EXT-1 pelo ID da conta da referência cruzada e a encontra. [CLM-0932, CLM-0935]
    5. O sistema obtém o Cliente (ENT-3) em EXT-1 pelo ID do cliente da referência cruzada e o encontra. [CLM-0936]
    6. O sistema procura o Resumo de autorizações pendentes (ENT-4) da conta e o encontra. [CLM-0940]
    7. O sistema exibe os dados do cliente, os limites da Conta e, do Resumo, as contagens e os valores de aprovadas e de recusadas e os saldos de crédito e de saque. [CLM-0882, CLM-0895, CLM-0939, DEC-0163]
    8. A consulta continua aberta, pronta para outro ID de conta. [CLM-0893]
  - Alternative, from step 6: não há resumo para a conta; no passo 7 o sistema exibe os dados do cliente e os limites da conta, a mensagem "Não há autorizações pendentes para a conta <ID da conta>." e nenhum dado de resumo (campos em branco, não zero), e segue para o passo 8. [CLM-0900, CLM-0941, DEC-0053, DEC-0164]
  - Exception, from step 1: o usuário não está autenticado ou não tem a permissão de consulta de conta e resumo de autorizações; a consulta é recusada e nenhum dado é exibido. [DEC-0080, DEC-0167]
  - Exception, from step 2: o ID está em branco, não é numérico ou não tem 11 dígitos; o sistema exibe a mensagem correspondente (BR-1), não executa os passos 3 a 7 e volta ao passo 1. [CLM-0879, CLM-0880, CLM-0897, CLM-0943, DEC-0162]
  - Exception, from step 3: a conta não está na referência cruzada; o sistema exibe "Conta <ID> não encontrada.", não executa os passos 4 a 7 e volta ao passo 1. [CLM-0821, CLM-0891, CLM-0929, DEC-0162]
  - Exception, from step 4: a conta não é encontrada no cadastro de contas; o sistema exibe "Conta <ID> não encontrada no cadastro de contas.", não executa os passos 5 a 7 e volta ao passo 1. [CLM-0933, DEC-0162]
  - Exception, from step 5: o cliente não é encontrado; o sistema exibe "Cliente <ID do cliente> não encontrado.", não executa os passos 6 e 7 e volta ao passo 1. [CLM-0937, DEC-0162]
  - Exception, from step 3: a consulta da referência cruzada, ou depois a da conta (passo 4), a do cliente (passo 5) ou a do resumo (passo 6), falha por motivo técnico; o sistema registra um erro crítico no Registro de erro (ENT-5), com os detalhes técnicos, exibe a mensagem de erro de sistema da consulta que falhou, sem códigos técnicos, não exibe nenhum dado, não executa as consultas seguintes e volta ao passo 1. [CLM-0822, CLM-0930, CLM-0934, CLM-0938, CLM-0942, DEC-0022, DEC-0162]
  - Postconditions: o usuário vê os dados do cliente, os limites da conta e o resumo de autorizações pendentes (ou a mensagem de que não há pendentes); nenhum dado foi criado, alterado ou excluído.
- **UC-2** Voltar ao menu (US-4) [CLM-0884, DEC-0165]
  - Actors: usuário da consulta de autorizações; Security & Navigation (EXT-2).
  - Preconditions: o usuário está com a consulta aberta.
  - Main flow:
    1. O usuário pressiona a tecla F3 ou aciona a ação visível "Voltar ao menu". [CLM-0884, DEC-0165]
    2. O sistema encerra a consulta sem consultar nada e leva o usuário ao menu principal da Security & Navigation (EXT-2). [CLM-0884, CLM-1595, CLM-1596, DEC-0165]
  - Alternative, from step 2: o menu principal da Security & Navigation ainda não existe; o sistema leva o usuário ao substituto que honra o mesmo contrato. [DEC-0165]
  - Exception, from step 1: o usuário pressiona uma tecla sem função na consulta, inclusive PF7 ou PF8; o sistema exibe "Tecla inválida.", mantém o ID e os dados que estavam na tela e não sai da consulta. [CLM-0844, CLM-0887, DEC-0162, DEC-0166]
  - Postconditions: o usuário está no menu principal (ou no seu substituto).

## External systems
- **EXT-1** Account & Card Master Data
  - Direction: we call it
  - Exchanges: consultamos a referência cruzada pelo ID da conta (recebemos o ID do cliente e o número do cartão, que não é exibido), a conta pelo ID da conta (limite de crédito e limite de crédito de saque) e o cliente pelo ID do cliente (nome, endereço e telefone); cada consulta responde "encontrado", "não encontrado" ou falha técnica. Os dados são dela e não são mantidos aqui. [CLM-0894, CLM-0895, CLM-0896, CLM-0927, CLM-0932, CLM-0936]
- **EXT-2** Security & Navigation
  - Direction: we call it
  - Exchanges: a tecla F3 e a ação visível "Voltar ao menu" levam o usuário da consulta ao menu principal, que pertence a essa aplicação; enquanto ele não existir, um substituto que honra o mesmo contrato; nenhum dado de conta é enviado. [CLM-0884, CLM-1595, CLM-1596, DEC-0165]

## Data
- **ENT-1** Conta (fornece só os limites exibidos; não fornece saldos, contagens nem valores de autorizações) [DEC-0163]
  - Identity: ACCTID
  - ACCTID: number, required [CLM-0820, CLM-0932]
  - limite de crédito: decimal, required [CLM-0895, DEC-0163]
  - limite de crédito de saque: decimal, required [CLM-0895, DEC-0163]
- **ENT-2** Referência cruzada (XREF)
  - Identity: número do cartão; nesta funcionalidade é procurada pelo ID da conta [CLM-0931]
  - número do cartão: text, required, personal data [CLM-0928]
  - ID da conta: number, required [CLM-0927, CLM-0931]
  - ID do cliente: number, required [CLM-0928, DEC-0043]
- **ENT-3** Cliente
  - Identity: CUSTID
  - CUSTID: number, required [CLM-0936, DEC-0043]
  - nome: text, required, personal data [CLM-0896, CLM-0939]
  - endereço linha 1: text, optional, personal data [CLM-0896, CLM-0939]
  - endereço linha 2: text, optional, personal data [CLM-0896, CLM-0939]
  - telefone: text, optional, personal data [CLM-0896, CLM-0939]
- **ENT-4** Resumo de autorizações pendentes (fonte única dos saldos, contagens e valores exibidos) [DEC-0163]
  - Identity: um resumo por conta, localizado pelo ID da conta [CLM-0940]
  - ID da conta: number, required [CLM-0940]
  - contagem de aprovadas: number, required [CLM-0882, DEC-0163]
  - valor aprovado: decimal, required [CLM-0882, DEC-0163]
  - contagem de recusadas: number, required [CLM-0882, DEC-0163]
  - valor recusado: decimal, required [CLM-0882, DEC-0163]
  - saldo de crédito: decimal, required [CLM-0882, DEC-0163]
  - saldo de saque: decimal, required [CLM-0882, DEC-0163]
- **ENT-5** Registro de erro (só nas falhas técnicas das consultas) [DEC-0022]
  - Identity: none
  - data: date, required
  - hora: text, required
  - nível: enumeration, required, allowed: aviso | crítico [DEC-0022]
  - mensagem: text, required
  - chave do evento: text, optional

## Out of scope
- A lista de autorizações pendentes da conta (até 5 por página, status A/D, data e hora), a navegação PF7/PF8 nessa lista, a seleção de uma autorização com "S" e a tela de detalhe da autorização (CPVD): ficam para uma funcionalidade própria futura, junto com o detalhe da autorização; nesta funcionalidade PF7 e PF8 são teclas sem função (AC-13). [CLM-0883, CLM-0885, CLM-0886, CLM-0888, CLM-0889, CLM-0890, CLM-0898, CLM-0899, DEC-0166]
- O agendamento e reagendamento de PSB e qualquer acesso ao IMS, porque o IMS é removido no sistema novo [CLM-0846, CLM-0892, CLM-0946, DEC-0001]; e o controle de atomicidade de gravações, porque esta consulta não grava nada [CLM-0847].
- As mensagens com os códigos de resposta e de razão do CICS ("Resp" e "Reas") e os códigos de mensagem do legado (como "COPA0011"), que não existem no sistema novo; os detalhes técnicos ficam só no Registro de erro. [CLM-0845, DEC-0162]
- Exibir o crédito disponível, o saldo atual da conta, o status da conta ou o número do cartão.
- Consultar por outro critério que não o ID da conta (número do cartão, nome ou documento do cliente).
- Criar, alterar ou excluir conta, cliente, referência cruzada ou Resumo de autorizações pendentes, que pertencem à Account & Card Master Data ou são mantidos pelas funcionalidades 001 e 003.
- O menu principal, o login e o controle de sessão, que pertencem à Security & Navigation; a definição dos perfis no provedor de identidade corporativo, além de atribuir a permissão desta consulta aos perfis da área de autorizações e de atendimento. [CLM-1596, DEC-0167]
- Marcação e remoção de fraude (funcionalidade 005) e purge de autorizações expiradas.

## Open questions
- [x] **Q-1** Sem Resumo de autorizações pendentes, mostrar zeros ou a mensagem da DEC-0053? Decision: mantida a DEC-0053; sem resumo, a consulta exibe a mensagem "Não há autorizações pendentes para a conta <ID da conta>." e deixa os campos do resumo em branco (AC-3, BR-4, UC-1); não substitui nenhuma decisão [DEC-0164]
- [x] **Q-2** De onde vêm os saldos e os totais exibidos? Decision: os limites de crédito e de saque vêm da Conta; os saldos, as contagens e os valores de aprovadas e de recusadas vêm do Resumo de autorizações pendentes (AC-1, AC-2, AC-3, BR-3, ENT-1, ENT-4) [DEC-0163]
- [x] **Q-3** Como o "PF3 volta ao menu" funciona no sistema novo? Decision: a tecla F3 e também uma ação visível "Voltar ao menu" levam ao menu principal da Security & Navigation, com um substituto que honra o mesmo contrato enquanto esse menu não existir (AC-12, BR-9, UC-2, EXT-2) [DEC-0165]
- [x] **Q-4** A lista de autorizações pendentes entra nesta funcionalidade? Decision: não; a lista (5 por página, PF7/PF8, seleção "S") fica para uma funcionalidade própria futura, junto com o detalhe da autorização, e por enquanto PF7 e PF8 são teclas sem função (AC-13, BR-9, Out of scope) [DEC-0166]
- [x] **Q-5** Os textos das mensagens seguem o legado ou passam a ser em português? Decision: mensagens em português, sem códigos técnicos (Resp/Reas/COPA); os detalhes técnicos ficam no Registro de erro (AC-4 a AC-10, AC-13, BR-1, BR-4, BR-5, BR-6, NFR-6) [DEC-0162]
- [x] **Q-6** Quais perfis podem usar esta consulta? Decision: uma permissão própria da consulta de conta e resumo de autorizações, dada aos perfis da área de autorizações e de atendimento (AC-14, BR-10, NFR-3) [DEC-0167]
