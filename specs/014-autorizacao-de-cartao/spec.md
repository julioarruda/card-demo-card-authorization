# Spec: Nova funcionalidade de autorização de cartão (escopo a definir)

- **Feature:** 014-autorizacao-de-cartao
- **Source:** `specs/014-autorizacao-de-cartao/request.md` (pedido de negócio: "gostaria de implementar uma nova feature de autorizacao de cartao")
- **Date:** 2026-12-07
- **Format:** spec-3

## Problem
O pedido pede "uma nova feature de autorização de cartão", sem dizer qual capacidade, para quem, nem com que regras. A autorização de cartão já está especificada e entregue no sistema novo:
- a decisão em tempo real de aprovar ou recusar uma solicitação recebida por fila, com o registro do resultado no resumo e no detalhe de autorizações pendentes da conta e a resposta ao solicitante (funcionalidade 001) [CLM-0254, CLM-0347, CLM-0348, CLM-0349];
- o ciclo de recepção das solicitações (002);
- a ordem de prioridade dos motivos de recusa, com cartão inativo (4200) e conta encerrada (4300) (003);
- o registro de autorização com indicadores de fraude (004) e a marcação e remoção de fraude (005) [CLM-0256];
- a consulta de conta e do resumo de autorizações (007) e o detalhe da autorização com marcação de fraude pela tela (009) [CLM-0255];
- o purge das autorizações expiradas (011) [CLM-0257];
- a totalização de pagamentos por chave (012).

O pedido não nomeia nenhuma capacidade que essas funcionalidades não tenham. Esta spec não inventa uma: limita o escopo ao que o pedido sustenta, que é não mudar a autorização já entregue, e deixa para uma pessoa, em Q-1 a Q-3, a escolha da capacidade nova, a sua relação com o que existe e a origem das regras. Depois dessas respostas, a spec é retrabalhada com as histórias e os critérios da capacidade escolhida.

## Users and goals
- **Emissor do cartão (área de negócio)**: autor do pedido. Quer uma capacidade nova de autorização de cartão, ainda não definida (Q-1).
- **Processadores de pagamento, adquirentes e bandeiras** (sistemas solicitantes): querem continuar recebendo a aprovação ou a recusa das suas solicitações com as mesmas regras e o mesmo contrato de resposta, qualquer que seja a capacidade acrescentada [CLM-0391].

As regras da decisão, do registro, da resposta, da validação da solicitação e do Registro de erro são as das funcionalidades 001, 002 e 003 em vigor (o AC-13 e a BR-6 da 001 foram substituídos pela 003). Esta spec referencia essas regras e não as repete. Nesta spec, os valores monetários dos exemplos estão no formato brasileiro (3.000,00 = três mil).

## User stories
Every user story has at least one acceptance criterion.
- **US-1** Como sistema solicitante, quero que a nova funcionalidade de autorização de cartão mantenha a decisão, o registro e a resposta da autorização já entregues, para continuar recebendo aprovações e recusas com as mesmas regras e o mesmo contrato de resposta. [CLM-0391]

## Acceptance criteria
Each criterion is testable and has a unique ID; the tests cite that ID. Each criterion starts with the story it belongs to, "(US-n)", and follows Given / When / Then.
- **AC-1** (US-1) Dados os cenários de aprovação e de recusa dos critérios em vigor das funcionalidades 001 e 003, quando uma solicitação válida de cada cenário é processada depois da entrega desta funcionalidade, então a resposta traz o código de resposta, o motivo e o valor aprovado que esses critérios descrevem, com os mesmos campos, a mesma ordem e o mesmo formato do contrato de saída. O resumo e o detalhe da conta ficam como esses critérios descrevem. Os cenários são: aprovação pelo valor total quando o valor cabe no crédito disponível; recusa com motivo 4100 quando o valor excede o crédito disponível; recusa com 4200 por cartão inativo; recusa com 4300 por conta encerrada. Por exemplo, com crédito disponível de 3.800,00, uma solicitação de 3.000,00 recebe código 00, motivo 0000 e valor aprovado 3.000,00, e o resumo soma 1 à contagem de aprovadas, como no AC-1 e no AC-14 da 001. [CLM-0348, CLM-0349, CLM-0362, CLM-0391]
- **AC-2** (US-1) Dado um número de cartão que não existe na referência cruzada, ou um cartão da referência cruzada cuja conta não é encontrada, quando chega uma solicitação válida para esse cartão, então a resposta traz código de resposta 05, motivo 3100 e valor aprovado 0. Nenhum resumo é criado ou alterado e nenhum detalhe é registrado, como no AC-8, no AC-9, no AC-18 e no AC-32 da 001 e no AC-18 da 003. [CLM-0356, CLM-0357]
- **AC-3** (US-1) Dado o cenário de uma solicitação inválida (por exemplo, valor da transação não numérico, zero ou negativo, ou ID da transação ausente), ou de uma falha técnica em uma consulta ou em uma gravação, quando a solicitação é processada, então a resposta traz código de resposta 05, motivo 9000 e valor aprovado 0, nenhum resumo nem detalhe fica alterado por essa solicitação, e o Registro de erro recebe o aviso ou o erro crítico descrito nos critérios em vigor da 001 (do AC-19 ao AC-22, AC-26, AC-27, AC-34 e AC-35) e da 003 (AC-15). [CLM-0391]

## Business rules
Each rule ends by pointing to the criteria where it applies.
- **BR-1** A decisão de autorização, o registro no resumo e no detalhe, o contrato da resposta, a validação da solicitação e o Registro de erro são os das funcionalidades 001, 002 e 003 em vigor. Esta funcionalidade não os muda nem os repete. (AC-1, AC-2, AC-3) [CLM-0348, CLM-0349, CLM-0391]
- **BR-2** Enquanto Q-1 e Q-2 não forem respondidas, esta spec não substitui nenhum critério nem regra de funcionalidade entregue e não tem a seção "Supersedes". A capacidade nova só entra nesta spec depois de escolhida em Q-1, com regras e valores obtidos como Q-3 decidir. (AC-1, AC-2, AC-3)

## Non-functional requirements
- **NFR-1** [data] Esta funcionalidade, no escopo atual, não cria entidade nova nem atributo novo. Ela só lê e grava o Resumo de autorizações pendentes e o Detalhe de autorização pendente como as funcionalidades 001 e 003 já fazem. (AC-1, AC-2, AC-3)
- **NFR-2** [integration] O conteúdo, a ordem e o formato da Resposta de autorização são preservados para os sistemas consumidores [CLM-0391]. A Fila MQ de requisição de autorização, a Fila MQ de resposta de autorização e a Account & Card Master Data são usadas como na 001 e na 003, sem troca nova. (AC-1, AC-2, AC-3)
- **NFR-3** [security] Os requisitos de segurança das funcionalidades entregues valem sem mudança: os dados de autorização, entre eles o número do cartão, são criptografados em repouso e em trânsito [DEC-0051], e o acesso às operações segue o provedor de identidade corporativo [DEC-0080]. Esta funcionalidade não acrescenta entrada externa nem operação. Testes e especificações não usam números de cartão reais. (AC-1, AC-2, AC-3)
- **NFR-4** [performance] Not applicable: no escopo atual, a funcionalidade não acrescenta processamento à autorização. O nível de serviço da 001 continua valendo sem mudança.

## Use cases
- **UC-1** Decidir uma solicitação de autorização de cartão como já entregue (US-1) [CLM-0254, CLM-0347]
  - Actors: Processadores de pagamento, adquirentes e bandeiras (EXT-3), como solicitante; o sistema de autorização.
  - Preconditions: as funcionalidades 001, 002 e 003 estão entregues; a solicitação indica o destino da resposta.
  - Main flow:
    1. O solicitante entrega uma Solicitação de autorização (ENT-1) pela Fila MQ de requisição de autorização (EXT-1).
    2. O sistema valida a solicitação, reconhece o cartão e a conta e decide como na UC-1 da 001, com a ordem de motivos da 003, consultando a Account & Card Master Data (EXT-4). [CLM-0348]
    3. O sistema registra o resultado no Resumo de autorizações pendentes (ENT-3) e no Detalhe de autorização pendente (ENT-4). [CLM-0349]
    4. O sistema envia a Resposta de autorização (ENT-2) à Fila MQ de resposta de autorização (EXT-2), com o contrato de saída sem mudança. [CLM-0391]
  - Alternative, from step 2: o cartão não está na referência cruzada, ou a conta não é encontrada. O sistema recusa com código 05 e motivo 3100, não executa o passo 3 e segue para o passo 4 (AC-2). [CLM-0356, CLM-0357]
  - Exception, from step 2: a solicitação é inválida. O sistema recusa com código 05 e motivo 9000, grava o aviso no Registro de erro (ENT-5), não executa o passo 3 e segue para o passo 4 (AC-3).
  - Exception, from step 3: uma consulta ou uma gravação falha por motivo técnico. O sistema grava o erro crítico no Registro de erro (ENT-5), desfaz o que a solicitação alterou e responde no passo 4 com código 05 e motivo 9000 (AC-3).
  - Exception, from step 4: o envio da resposta falha. O tratamento é o do AC-28 da 001, sem mudança.
  - Postconditions: o solicitante, o resumo, o detalhe e o Registro de erro ficam como descrevem os critérios em vigor da 001 e da 003.

## External systems
- **EXT-1** Fila MQ de requisição de autorização
  - Direction: it calls us
  - Exchanges: entrega as solicitações de autorização, como na 001. [CLM-0254]
- **EXT-2** Fila MQ de resposta de autorização
  - Direction: we call it
  - Exchanges: recebe a resposta de autorização (aprovação ou recusa), com o contrato de saída preservado. [CLM-0391]
- **EXT-3** Processadores de pagamento, adquirentes e bandeiras
  - Direction: it calls us
  - Exchanges: originam as solicitações e consomem as respostas, por meio de EXT-1 e EXT-2.
- **EXT-4** Account & Card Master Data
  - Direction: we call it
  - Exchanges: consultamos a referência cruzada do cartão, o registro do cartão, a conta e o cliente, como na 001 e na 003; nada é mantido aqui.

## Data
- **ENT-1** Solicitação de autorização
  - Identity: none
  - número do cartão: text, required, personal data
  - valor da transação: decimal, required [CLM-0354]
  - ID da transação: text, required [DEC-0044]
- **ENT-2** Resposta de autorização
  - Identity: none
  - código de resposta: enumeration, required, allowed: 00 | 05 [CLM-0363]
  - código do motivo: enumeration, required, allowed: 0000 | 3100 | 4100 | 4200 | 4300 | 5100 | 5200 | 9000 [CLM-0364]
  - valor aprovado: decimal, required [CLM-0404]
- **ENT-3** Resumo de autorizações pendentes
  - Identity: um resumo por conta, pelo ID da conta [CLM-0309]
  - ID da conta: number, required [CLM-0309]
  - contagem de aprovadas: number, required [CLM-0409]
  - valor aprovado: decimal, required [CLM-0372]
  - contagem de recusadas: number, required [CLM-0410]
  - valor recusado: decimal, required [CLM-0373]
  - saldo de crédito: decimal, required [CLM-0408]
- **ENT-4** Detalhe de autorização pendente
  - Identity: a conta mais a data e a hora da autorização geradas pelo sistema [CLM-0414]
  - resumo: reference ENT-3, required [CLM-0381]
  - código de resposta: enumeration, required, allowed: 00 | 05 [CLM-0280, CLM-0363]
  - código do motivo: text, required [CLM-0376]
  - status de correspondência: enumeration, required, allowed: P | D | E | M [CLM-0380]
- **ENT-5** Registro de erro
  - Identity: none
  - código de localização: text, required [CLM-0385]
  - nível: enumeration, required, allowed: aviso | crítico [CLM-0384, CLM-0385]
  - mensagem: text, required [CLM-0385]
  - chave do evento: text, optional, personal data [CLM-0385]

## Out of scope
- Qualquer capacidade nova de autorização antes de a pessoa responder a Q-1. Isso inclui cada uma das opções de Q-1: avaliação de fraude de cartão (5100) e de comerciante (5200) na decisão, lista de autorizações pendentes da conta pela tela, descarga e carga das autorizações pendentes em arquivos e uso de dados de perfil na decisão. [DEC-0003, CLM-0255, CLM-0570, CLM-0365]
- Mudança de critério ou regra das funcionalidades entregues 001, 002, 003, 004, 005, 007, 009, 011 e 012 (Q-2).
- Repetir nesta spec requisitos já especificados nessas funcionalidades.
- Trilha de auditoria ou histórico de autorizações além do detalhe já gravado pela 001 e pela 003.
- Operação de administração ou de monitoramento das autorizações (painel, métricas, reprocessamento manual).
- Mudança, com o sistema rodando, de parâmetros da autorização (limites, prazos, códigos).
- Várias instâncias do serviço de autorização compartilhando estado além do que a 001 já define.
- Notificação ao portador ou ao emissor sobre autorizações (e-mail, SMS, push).
- Exportação ou relatório de autorizações.
- Aprovação parcial de valor, novos códigos de resposta ou de motivo e tratamento diferente de estornos ou créditos. [CLM-0362, DEC-0021]
- Manutenção dos cadastros de conta, cartão, cliente e referência cruzada, que pertencem à aplicação Account & Card Master Data.

## Open questions
- [ ] **Q-1** Qual capacidade nova de autorização de cartão o pedido quer, que as funcionalidades 001 a 012 não cobrem? (a) nenhuma: o pedido é atendido pela autorização em tempo real já entregue (001, com o ciclo da 002 e a ordem de motivos da 003), e a funcionalidade termina com os critérios de não regressão desta spec, sem custo de construção; (b) avaliar fraude de cartão (5100) e fraude de comerciante (5200) na decisão (beyond the request): o legado cita regras de fraude [CLM-0348], mas nenhuma fonte aceita define quando cada uma se aplica e esses motivos ficaram fora [DEC-0003]; custo: definir as regras (Q-3) e mudar a decisão entregue na 003 (Q-2); (c) lista de autorizações pendentes da conta pela tela, que a 007 e a 009 deixaram para uma funcionalidade própria [CLM-0255] (beyond the request); custo: uma tela nova, com paginação e seleção, da qual o detalhe da 009 depende; (d) descarga e carga das autorizações pendentes em arquivos [CLM-0570], que a 001 deixou fora (beyond the request); custo: processos em lote novos e layouts de arquivo; (e) uso de dados de perfil na decisão, hoje um passo vazio no legado [CLM-0365] (beyond the request); custo: nenhuma fonte define a regra, que teria de ser descrita do zero; (f) outra capacidade, descrita pela pessoa (beyond the request); custo: depende da descrição. **Recommendation:** (a). É a menor opção que atende o pedido: o pedido não nomeia nenhuma capacidade que falte às funcionalidades entregues, e a autorização de cartão já decide, registra e responde. Se a intenção era uma capacidade específica, escolha uma das opções de (b) a (f); a spec é então retrabalhada com as histórias e os critérios dela. Affects US-1, AC-1, AC-2, AC-3, BR-2, Out of scope.
- [ ] **Q-2** Se Q-1 não for (a), a capacidade nova pode mudar critérios ou regras de funcionalidades entregues? (a) não: ela só acrescenta, e os critérios em vigor da 001, da 002 e da 003 continuam valendo (AC-1 a AC-3); (b) sim (beyond the request): a spec ganha a seção "Supersedes", com os critérios substituídos; custo: ajustar os testes das funcionalidades afetadas e, se a resposta mudar, afetar os sistemas consumidores do contrato de saída [CLM-0391]. **Recommendation:** (a). Acrescentar sem mudar é a opção menor e preserva o contrato de resposta; só a opção (b) de Q-1 exige (b) aqui. Affects AC-1, AC-2, AC-3, BR-1, BR-2.
- [ ] **Q-3** Se Q-1 não for (a), de onde vêm as regras e os valores da capacidade nova (condições, limites, códigos, mensagens)? (a) só das afirmações aceitas das fontes do cliente e das decisões do projeto, e cada ponto que elas não definem vira uma pergunta nesta spec; (b) também de uma descrição que a pessoa acrescenta ao pedido (beyond the request); custo: uma nova rodada de esclarecimento antes do plano. **Recommendation:** (a). Não inventa regra, segue o que o projeto já aceitou e deixa o que falta para decisão humana. Affects BR-2.
