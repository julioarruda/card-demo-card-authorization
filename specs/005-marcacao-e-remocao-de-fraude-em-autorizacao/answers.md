# Answers to the spec's questions

The human's decisions, recorded by the Cockpit. The clarify phase applies to the spec the answers to open questions.

## Round of 2026-12-04T10:50:26+00:00 — answered by aprovador aprovador (via cockpit)

- **Q-1** [DEC-0149]: Aceito a recomendação: (a): as fontes descrevem um sistema externo que chama a transação [CLM-0498] e a DEC-0080 exige permissões por operação; uma tela futura pode chamar a mesma operação com a mesma permissão, em outra funcionalidade. Affects UC-1, EXT-1, NFR-3.
- **Q-2** [DEC-0147]: Aceito a recomendação: (a): preserva o contrato com o chamador [CLM-0533, CLM-0540] e o formato de 6 posições do legado, sem inventar informação que o armazenamento não dá. Affects AC-9, AC-10, BR-9, NFR-2.
- **Q-3** [DEC-0145]: Aceito a recomendação: (a): mantém um único conjunto de regras para o Registro de fraude, não deixa um pedido malformado alterar um registro e dá ao chamador uma causa legível; o texto "INVALID INPUT" segue o estilo em maiúsculas das demais mensagens. Affects AC-8, AC-11 a AC-15, BR-10, UC-1.
- **Q-4** [DEC-0146]: Aceito a recomendação: (a): segue a DEC-0022 e o padrão do Registro de erro da 004 para falhas técnicas, sem encher o log com recusas que o chamador já recebeu. Affects BR-12, NFR-5, ENT-2, AC-9, AC-10.
- **Q-5** [DEC-0148]: Aceito a recomendação: (a): mantém um único domínio para o Registro de fraude e não reabre a funcionalidade 004; o status P, D, E ou M continua disponível no Detalhe de autorização pendente. Affects AC-16, BR-11, ENT-1.

