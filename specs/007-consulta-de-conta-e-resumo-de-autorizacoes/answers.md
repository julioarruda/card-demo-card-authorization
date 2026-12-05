# Answers to the spec's questions

The human's decisions, recorded by the Cockpit. The clarify phase applies to the spec the answers to open questions.

## Round of 2026-12-05T00:08:54+00:00 — answered by aprovador aprovador (via cockpit)

- **Q-1** [DEC-0164]: Aceito a recomendação: (a), porque segue a decisão já tomada e evita que zeros sejam lidos como um resumo existente sem movimento; (b) custa só mudar AC-3 e BR-4. Affects AC-3, BR-4, UC-1.
- **Q-2** [DEC-0163]: Aceito a recomendação: (a), porque a Conta do modelo de domínio não tem saldo de saque nem totais de autorizações, e o Resumo é o único lugar onde as funcionalidades 001 e 003 mantêm esses totais. Affects AC-1, AC-2, AC-3, BR-3, ENT-1, ENT-4.
- **Q-3** [DEC-0165]: Aceito a recomendação: (a), porque preserva o hábito dos usuários do legado sem esconder a ação de quem não conhece a tecla. Affects AC-12, BR-9, UC-2, EXT-2.
- **Q-4** [DEC-0166]: Aceito a recomendação: (a), porque o pedido trata só dos dados da conta e do resumo, e a lista depende das decisões de paginação e de data já tomadas (DEC-0046, DEC-0055), que cabem melhor junto com o detalhe. Affects AC-13, BR-9, Out of scope.
- **Q-5** [DEC-0162]: Aceito a recomendação: (a), porque o pedido pede "mensagens claras", a localidade do projeto é pt-BR e os códigos do CICS deixam de existir; os detalhes técnicos ficam no Registro de erro. Affects AC-4 a AC-10, AC-13, BR-1, BR-4, BR-5, BR-6, NFR-6.
- **Q-6** [DEC-0167]: Aceito a recomendação: (a), porque a consulta expõe nome, endereço e telefone, e uma permissão própria permite restringir e auditar o acesso. Affects AC-14, BR-10, NFR-3.

