# Answers to the spec's questions

The human's decisions, recorded by the Cockpit. The clarify phase applies to the spec the answers to open questions.

## Round of 2026-12-02T21:08:25+00:00 — answered by administrator (via cockpit)

- **Q-1** [DEC-0099]: I accept the recommendation: (a), porque 50 segundos é validade da resposta, não meta de tempo de resposta. Affects NFR-4.
- **Q-2** [DEC-0093]: I accept the recommendation: (b), porque data e hora compõem o registro e o código de autorização, e o cartão é a chave da decisão. Affects AC-19, AC-20, BR-14, ENT-1.
- **Q-3** [DEC-0094]: I accept the recommendation: (a), sem gravar detalhe, porque usa um código que já existe no contrato e não cria registro com valor inválido. Affects AC-19, AC-20, BR-14, UC-1.
- **Q-4** [DEC-0095]: I accept the recommendation: (b), porque uma aprovação sem registro não deixa trilha de auditoria. Affects AC-22, BR-14.
- **Q-5** [DEC-0085]: I accept the recommendation: (a), mantendo a consulta e o aviso. Affects AC-25, BR-5, BR-8.
- **Q-6** [DEC-0087]: I accept the recommendation: (a), porque sem conta não há dado confiável para o resumo. Affects AC-9, AC-17, BR-9, UC-1.
- **Q-7** [DEC-0096]: I accept the recommendation: (c) combinada com (b), para que nenhuma aprovação chegue ao solicitante sem registro. Affects AC-26, AC-27, AC-28, BR-15, UC-1.
- **Q-8** [DEC-0097]: I accept the recommendation: (a), mantendo apenas uma definição do que fazer com solicitação maior que o tamanho aceito (rejeitar como inválida). Affects NFR-4, BR-14.
- **Q-9** [DEC-0098]: I accept the recommendation: (a), confirmando com um sistema consumidor, porque o contrato deve ser preservado [CLM-0391]. Affects AC-4, NFR-2.
- **Q-10** [DEC-0086]: I accept the recommendation: (c), deixando o controle de volume para o purge. Affects AC-17, AC-27.
- **Q-11** [DEC-0088]: I accept the recommendation: (a), até existir a lista oficial. Affects AC-17, BR-12, ENT-4.
- **Q-12** [DEC-0089]: I accept the recommendation: (a), porque mostram a base da decisão na auditoria. Affects AC-17, ENT-4.
- **Q-13** [DEC-0090]: I accept the recommendation: (a), porque é o que a regra do legado desta decisão e a DEC-0027 descrevem. Affects AC-19, BR-14, ENT-1, ENT-4.
- **Q-14** [DEC-0091]: I accept the recommendation: (a), porque as três falhas de fila continuam possíveis no sistema novo e I001 perde o sentido sem o IMS. Affects BR-15, NFR-5, UC-1.
- **Q-15** [DEC-0092]: I accept the recommendation: (a), porque é o que as fontes descrevem; mudar exige saber quem consome o registro. Affects AC-26, AC-27, NFR-5, ENT-7.

## Round of 2026-12-02T21:19:21+00:00 — answered by administrator (via cockpit)

- **Q-1** [DEC-0104]: 1 minuto
- **Q-16** [DEC-0102]: I accept the recommendation: (a), porque nenhuma solicitação aceita hoje pelo legado passa de 500 posições e o contrato de entrada fica igual. Affects AC-35, BR-14, NFR-4.
- **Q-17** [DEC-0100]: I accept the recommendation: (a), porque mantém a ordem dos campos do contrato [CLM-0391] e o solicitante ainda identifica a resposta pelo identificador de correlação [CLM-0471]. Affects AC-19, AC-20, AC-34, AC-35, BR-13, UC-1.
- **Q-18** [DEC-0101]: I accept the recommendation: (b), porque o resumo e o detalhe são gravados juntos [CLM-0383] e a equipe de operação precisa de um rastro para diagnosticar rejeições. Affects AC-19, AC-20, AC-22, AC-34, AC-35, BR-14, BR-15, UC-1.
- **Q-19** [DEC-0103]: I accept the recommendation: (a), porque segue a DEC-0057 e não deixa crédito ocupado por uma aprovação que o solicitante não recebeu. Affects AC-28, AC-29, BR-16, UC-1 (ordem dos passos 9 e 10).

## Round of 2026-12-02T21:27:25+00:00 — answered by administrator (via cockpit)

- **Q-1** [DEC-0105]: 1 minuto e 95%
- **Q-20** [DEC-0106]: I accept the recommendation: (a), porque um único aviso basta para a equipe de operação localizar as rejeições e segue o padrão dos avisos que já existem; até a resposta, os critérios só exigem que o aviso seja gravado, sem fixar código, mensagem, subsistema nem chave do evento. Affects AC-19, AC-20, AC-22, AC-34, AC-35, BR-14, BR-15, NFR-5, UC-1.

