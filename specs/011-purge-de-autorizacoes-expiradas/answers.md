# Answers to the spec's questions

The human's decisions, recorded by the Cockpit. The clarify phase applies to the spec the answers to open questions.

## Round of 2026-12-05T20:08:07+00:00 — answered by aprovador aprovador (via cockpit)

- **Q-1** [DEC-0194]: Aceito a recomendação: (a), porque é o que o pedido desta funcionalidade pede em cada frase e o que as regras a cobrir descrevem [CLM-0259, CLM-0272, CLM-0273, CLM-0335]; esta spec está escrita assim. A opção (b) segue a DEC-0005, mas contradiz o pedido: o resumo nunca ficaria sem detalhes nem seria excluído, seria preciso decidir se os totais ainda diminuem e, para arquivar, criar um armazenamento novo (beyond the request). Affects AC-1, AC-6, AC-7, AC-9, AC-16, AC-17, BR-3, BR-6, NFR-1, UC-1.
- **Q-2** [DEC-0195]: Aceito a recomendação: (a), porque reusa a regra que as fontes já dão para valor inválido e o limite de 2 posições do CLM-0682; o limite das frequências é inferência. (c) deixa sem limite o tamanho de uma unidade de trabalho. Affects AC-12, BR-4, BR-9, BR-10.
- **Q-3** [DEC-0198]: Aceito a recomendação: (a), porque é o que o pedido e a DEC-0028 dizem e não acrescenta registro; (b) e (c) seguem a DEC-0070, que não foi decidida para o purge. Affects AC-9, BR-6, UC-1.
- **Q-4** [DEC-0196]: Aceito a recomendação: tratar como uma falha de exclusão (erro, desfazer o não confirmado e código de retorno 16), porque o ajuste faz parte da mesma unidade de trabalho da exclusão do detalhe. Affects AC-18, BR-8, UC-1.
- **Q-5** [DEC-0199]: Aceito a recomendação: sempre, porque a DEC-0014 decidiu isso para o purge e a outra opção exigiria o indicador de depuração, que o pedido não pede (beyond the request: um parâmetro a mais e o seu padrão). Affects AC-22, BR-10, NFR-5.
- **Q-6** [DEC-0193]: Aceito a recomendação: não, porque o pedido não pede rastreio; incluí-lo é beyond the request (um parâmetro a mais, com padrão "N", e uma mensagem por leitura e exclusão). Affects Out of scope.
- **Q-7** [DEC-0197]: Aceito a recomendação: não manter, porque a nova execução retoma o trabalho sem ele (BR-9); mantê-lo é beyond the request (um contador e um formato que ninguém lê). Affects BR-9, Out of scope.

