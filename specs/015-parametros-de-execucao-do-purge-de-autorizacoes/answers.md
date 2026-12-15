# Answers to the spec's questions

The human's decisions, recorded by the Cockpit. The clarify phase applies to the spec the answers to open questions.

## Round of 2026-12-15T16:00:14+00:00 — answered by administrator (via cockpit)

- **Q-1** [DEC-0223]: Aceito a recomendação: (a), porque o pedido enumera os quatro parâmetros e o purge da 011 como alvo, e o CLM-0576 é o requisito que esta funcionalidade foi aceita para cobrir. Affects BR-1, UC-1, Out of scope.
- **Q-2** [DEC-0221]: Aceito a recomendação: (a), porque o pedido fala em "log de depuração", e o legado só exibe essas mensagens [CLM-0279]; (a) não guarda nada novo. Affects AC-1 a AC-7, BR-4, NFR-1.
- **Q-3** [DEC-0222]: Aceito a recomendação: (a), a menor que atende o pedido; (b) não acrescenta dado novo (o ID da conta já vai nas mensagens de exclusão) e é uma escolha razoável se a operação quiser localizar a leitura sem olhar a mensagem seguinte. Affects AC-2, BR-4, NFR-3.
- **Q-4** [DEC-0224]: Aceito a recomendação: (a), porque o pedido não fala em mudar os limites, não muda nada já entregue e o CLM-0576 é atendido pela leitura de valores de 5 posições (AC-9). Affects AC-9, BR-2, ENT-1.

