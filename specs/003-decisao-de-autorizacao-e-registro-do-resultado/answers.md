# Answers to the spec's questions

The human's decisions, recorded by the Cockpit. The clarify phase applies to the spec the answers to open questions.

## Round of 2026-12-03T22:11:23+00:00 — answered by administrator (via cockpit)

- **Q-1** [DEC-0122]: Aceito a recomendação: (b), porque o pedido pede a ordem completa e os dados de status existem (o status da conta já é lido [CLM-0416], e o registro do cartão está entre os itens usados da Account & Card Master Data [CLM-1593] e foi migrado pela DEC-0015), enquanto nenhuma fonte define quando um cartão ou um comerciante é fraudulento. Affects AC-6, AC-10, BR-3, BR-4, UC-1, Out of scope; supersedes DEC-0003 if (b) or (c).
- **Q-2** [DEC-0123]: Aceito a recomendação: (a), porque o motivo do legado é "cartão não ativo" [CLM-0406], e o registro do cartão é o dado que diz se ele está ativo. A validade não tem regra em nenhuma fonte. Affects BR-3, BR-4, UC-1, EXT-3 e um novo dado de cartão em Data.
- **Q-3** [DEC-0124]: Aceito a recomendação: (a), porque a fonte descreve o status da conta como um indicador de conta ativa [CLM-0416] e não cita outros valores. Affects AC-1, AC-2, AC-6, BR-3, BR-4.
- **Q-4** [DEC-0125]: Aceito a recomendação: (c), porque o Registro de fraude é uma marcação feita depois da autorização [CLM-0496], e nenhuma fonte liga esse registro, ou a Gestão de fraude, à decisão em tempo real. Affects BR-3, BR-4, UC-1, External systems.
- **Q-5** [DEC-0126]: Aceito a recomendação: (a), porque o complemento servia para ordenar a chave do banco IMS, que a DEC-0001 remove, e a conversão de representação é da migração, fora do escopo. Affects BR-9, NFR-1, ENT-4.

## Round of 2026-12-03T22:19:37+00:00 — answered by administrator (via cockpit)

- **Q-6** [DEC-0127]: Aceito a recomendação: (a), porque o motivo 3100 já significa cartão ou conta não reconhecidos [CLM-0466], e a 001 trata da mesma forma a referência cruzada e a conta não encontradas, sem gravar resumo nem detalhe [DEC-0019, DEC-0087]. Affects BR-1, BR-3, BR-7, UC-1 (exceção do passo 2), Q-7.
- **Q-7** [DEC-0129]: Aceito a recomendação: (a), porque segue o padrão de um código por consulta das fontes e mantém a trilha capaz de dizer qual consulta falhou. Affects AC-15, BR-1, NFR-5, UC-1 (exceções do passo 2).
- **Q-8** [DEC-0128]: Aceito a recomendação: (a), porque é a leitura literal da DEC-0124 e evita aprovar uma conta cujo estado não se conhece. Affects BR-4, AC-6, UC-1 (passos 3 e 6), ENT-5.

