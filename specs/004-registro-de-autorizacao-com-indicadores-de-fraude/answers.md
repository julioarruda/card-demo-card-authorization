# Answers to the spec's questions

The human's decisions, recorded by the Cockpit. The clarify phase applies to the spec the answers to open questions.

## Round of 2026-12-04T09:08:39+00:00 — answered by administrator (via cockpit)

- **Q-1** [DEC-0142]: Aceito a recomendação: (a), porque as fontes dizem que todos os campos vêm de sistemas a montante e que os indicadores são definidos por motores externos; com (c), a resposta ao remetente entra no escopo com as mensagens da DEC-0047. Affects UC-1, EXT-1, NFR-2.
- **Q-2** [DEC-0140]: Aceito a recomendação: (a), porque a DEC-0006 foi a resposta humana a essa mesma contradição; a palavra "sobrescreve" do pedido é atendida pela troca do indicador e da data. Affects BR-13, AC-29, AC-30.
- **Q-3** [DEC-0135]: Aceito a recomendação: (a): a data do sistema é sempre uma data de calendário válida, o que atende o pedido sem reabrir a decisão. Affects BR-11, AC-18, ENT-1.
- **Q-4** [DEC-0136]: Aceito a recomendação: (a), porque o pedido pede explicitamente normalização, validação e rejeição com erro em log. Affects BR-2 a BR-12, US-2, US-3.
- **Q-5** [DEC-0141]: Aceito a recomendação: Y ou N, com "N" como padrão quando o motor externo não informou nada, o que atende a DEC-0049 (definir um valor padrão na inserção); P, D, E e M continuam sendo o status de correspondência do Detalhe de autorização pendente. Affects BR-10, AC-17, ENT-1.
- **Q-6** [DEC-0132]: Aceito a recomendação: interpretar o ponto decimal e o sinal antes de remover os demais caracteres ("123.45" vira 123; "-123" é rejeitado); conta ou cliente ausente, ou sem dígitos, rejeita o evento; o cliente segue a mesma limpeza da conta, porque o pedido exige "conta e cliente numéricos". Affects BR-8, AC-15, AC-23, AC-24, ENT-1.
- **Q-7** [DEC-0133]: Aceito a recomendação: o zero só impede o registro quando é o valor da transação; valor aprovado zero é aceito (recusa); valor aprovado ausente rejeita o evento; a comparação usa os valores já arredondados, que são os registrados. Affects BR-7, AC-14, AC-22, AC-25, AC-26.
- **Q-8** [DEC-0137]: Aceito a recomendação: (a), um único registro por evento, que mantém a trilha simples e segue o padrão do Registro de erro já usado na 001. Affects BR-12, BR-15, NFR-5, AC-7, AC-19 a AC-28.
- **Q-9** [DEC-0138]: Aceito a recomendação: (i) rejeitar o evento; (ii) completar com espaços à direita ou truncar, como os demais textos de tamanho fixo; (iii) nove espaços; (iv) rejeitar o evento. Affects BR-2, BR-4, BR-6, AC-11, AC-13.
- **Q-10** [DEC-0134]: Aceito a recomendação: (a), porque converter contraria CLM-1061 e ignorar o deslocamento gravaria um instante errado. Affects BR-3, AC-21.
- **Q-11** [DEC-0139]: Aceito a recomendação: entram, registrados como recebidos, sem normalização nem validação, porque o esquema do legado deve ser replicado e as fontes dizem que os campos chegam como estão [CLM-1013]. Affects ENT-1, BR-6, NFR-1.

