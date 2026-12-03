# Answers to the spec's questions

The human's decisions, recorded by the Cockpit. The clarify phase applies to the spec the answers to open questions.

## Round of 2026-12-03T15:32:47+00:00 — answered by administrator (via cockpit)

- **Q-1** [DEC-0116]: Aceito a recomendação: (a), porque o pedido é posterior à DEC-0097, nomeia os dois limites e esta funcionalidade foi aceita para cobrir CLM-0351 e CLM-0352. Affects AC-3, AC-4, AC-5, AC-6, AC-7, BR-1, BR-2, NFR-4.
- **Q-2** [DEC-0114]: Aceito a recomendação: (a), porque o pedido o nomeia e mantém o Registro de erro coerente com I002 a I004. Affects AC-9, AC-10, AC-14, BR-7, BR-8, NFR-5.
- **Q-3** [DEC-0112]: Aceito a recomendação: (b), porque o erro fica confinado à solicitação que falhou, não atrasa as outras e mantém o que existe. Affects AC-15, BR-3, UC-1.
- **Q-4** [DEC-0115]: Aceito a recomendação: (a), porque segue o legado e evita que solicitações fiquem paradas na fila depois de um ciclo cheio. Affects AC-3, AC-8, UC-1.
- **Q-5** [DEC-0117]: Aceito a recomendação: (a), porque nenhuma fonte descreve outro uso e o M001 já cobre a fila que não pode ser aberta. Affects AC-8, AC-13, ENT-1.
- **Q-6** [DEC-0118]: Aceito a recomendação: (a), porque o legado conta as mensagens lidas [CLM-0436] e assim o volume do ciclo é sempre limitado. Affects AC-3, BR-1.
- **Q-7** [DEC-0113]: Aceito a recomendação: (a), porque, como no fechamento da fila (M005), o trabalho já está confirmado, mas a operação precisa de rastro de um acesso que pode ter ficado preso. Affects AC-11, BR-3.

## Round of 2026-12-03T15:46:20+00:00 — answered by administrator (via cockpit)

- **Q-8** [DEC-0119]: Aceito a recomendação: (a), porque mantém o Registro de erro coerente com I001 a I004, que tratam do mesmo acesso ao banco de autorizações. Affects AC-20, BR-3, NFR-5, UC-1.
- **Q-9** [DEC-0120]: Aceito a recomendação: (c), porque preserva a DEC-0112 para falhas isoladas e garante que o ciclo sempre termina. Affects AC-18, BR-3, UC-1.

## Round of 2026-12-03T15:52:24+00:00 — answered by administrator (via cockpit)

- **Q-10** [DEC-0121]: Aceito a recomendação: (a), porque fica mais perto do legado, que termina na primeira falha, e ainda tolera uma falha isolada, como decidiu a DEC-0112. Affects AC-18, AC-21, AC-22, BR-11, BR-12, UC-1.

