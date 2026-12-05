# Tasks: Lista paginada de autorizações pendentes

- **Feature:** 008-lista-paginada-de-autorizacoes-pendentes
- **Plan:** specs/008-lista-paginada-de-autorizacoes-pendentes/plan.md

Tarefas pequenas, na ordem de execução. `[P]` = pode rodar em paralelo com a anterior.
Marque `[x]` ao concluir. Cada tarefa com arquivos indica o seu componente (`— component: <name>`), e os seus arquivos ficam dentro dele.

Não há pré-requisito P-n. O único elemento de outra funcionalidade contrariado é 007 AC-13/BR-9, listado em "Supersedes". O teste dele é ajustado em T-09, a mesma tarefa que muda o comportamento (plano, "Impacto em funcionalidades entregues").

- [x] **T-01** Escrever os testes de aceitação de AC-1 a AC-24, que devem falhar, no arquivo próprio da funcionalidade. O arquivo tem `// Feature: 008-lista-paginada-de-autorizacoes-pendentes` na primeira linha e o slug no Javadoc da classe (plano, "Test strategy").
  - Criar a porta `PendingAuthorizationDetailReader`, só com as assinaturas `readPage(accountId, fromDate, fromTime, limit)` e `findByKey(accountId, date, time)`.
  - Criar o substituto `ScriptedPendingAuthorizationDetailReader`. Ele envolve o bean `jpaPendingAuthorizationDetailReader` (por `@Qualifier`), falha quando o teste manda, conta as leituras e guarda o limite e as linhas de cada leitura (NFR-4).
  - A configuração do teste importa `AuthorizationAcceptanceTest.FakePortsConfiguration`, o `ScriptedPendingAuthorizationSummaryReader` da 007 e o `StubJwtDecoder.Registrar`.
  - Semear por JDBC a conta-base (A1 a A12, a mais recente primeiro) e a conta-dois (B1 a B7). Limpar antes de cada teste as tabelas de navegação, `error_log`, Detalhe e Resumo.
  - Rodar a suíte inteira:
    - os testes novos falham, porque o contexto não sobe sem o adaptador e as tabelas;
    - os de 001 a 007 continuam passando, porque nada em `api/src/main` muda além da porta nova.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-23, AC-24 — component: api — files: api/src/test/java/com/example/demo/authorization/PendingAuthorizationListAcceptanceTest.java, api/src/test/java/com/example/demo/authorization/support/ScriptedPendingAuthorizationDetailReader.java, api/src/main/java/com/example/demo/service/PendingAuthorizationDetailReader.java
- [x] **T-02** Mudança na tabela existente `pending_authorization_detail` (ENT-1): a migração V4 troca a restrição `ck_pad_match_status` para aceitar P, D, E e M (D-12). É uma mudança de restrição, sem coluna nova, e a 001 continua gravando só P e D.
  - Rodar a suíte inteira, porque a tabela é da 001 e usada por 001 a 007.
  - covers: AC-23 — component: api — files: api/src/main/resources/db/migration/V4__Allow_all_match_statuses_on_pending_authorization_detail.sql — depends on: T-01
- [x] **T-03** [P] Criar as tabelas do estado de navegação (ENT-3), `authorization_list_navigation` e `authorization_list_navigation_page`, na migração V5 (plano, "Data model"). Criar também as entidades JPA e os repositórios.
  - Sem FK para `pending_authorization_summary` (D-3).
  - `AuthorizationListNavigationPageRepository.deleteByUserId`.
  - covers: AC-7, AC-12, AC-13, AC-14, AC-18 — component: api — files: api/src/main/resources/db/migration/V5__Create_authorization_list_navigation_tables.sql, api/src/main/java/com/example/demo/entity/AuthorizationListNavigation.java, api/src/main/java/com/example/demo/entity/AuthorizationListNavigationPage.java, api/src/main/java/com/example/demo/entity/AuthorizationListNavigationPageId.java, api/src/main/java/com/example/demo/repository/AuthorizationListNavigationRepository.java, api/src/main/java/com/example/demo/repository/AuthorizationListNavigationPageRepository.java — depends on: T-01
- [ ] **T-04** Criar a porta `AuthorizationListNavigationStore` e o adaptador `JpaAuthorizationListNavigationStore` sobre as tabelas `authorization_list_navigation` e `authorization_list_navigation_page`.
  - A porta tem o registro `AuthorizationListNavigationState`: conta, página, há próxima, chave de início da próxima e as cinco chaves das linhas, como texto de 17 dígitos.
  - Operações: `find`, `findPageFirstKey`, `saveDisplayedPage` (cabeçalho + chave da página, uma transação), `saveRows` e `discard` (páginas e cabeçalho, uma transação).
  - Falhas de acesso sobem como exceção.
  - covers: AC-7, AC-12, AC-13, AC-14, AC-15, AC-16, AC-18 — component: api — files: api/src/main/java/com/example/demo/service/AuthorizationListNavigationStore.java, api/src/main/java/com/example/demo/repository/JpaAuthorizationListNavigationStore.java — depends on: T-03
- [x] **T-05** [P] Implementar a leitura da tabela `pending_authorization_detail` por página (D-4):
  - Em `PendingAuthorizationDetailRepository`, métodos só de leitura, sem mudar `countByAccountId`:
    - a página do início;
    - a página a partir da chave, inclusive;
    - a ordem `authorization_date DESC, authorization_time DESC`, com limite;
    - `findByAccountIdAndAuthorizationDateAndAuthorizationTime`.
  - O adaptador `JpaPendingAuthorizationDetailReader` (bean `jpaPendingAuthorizationDetailReader`), `@Transactional(readOnly = true)`, sem bloqueio.
  - O valor `AuthorizationKey`: `parse` de 17 dígitos com data válida e `toText`.
  - Rodar a suíte inteira, porque o repositório é da 001.
  - covers: AC-1, AC-7, AC-8, AC-12, AC-13, AC-22 — component: api — files: api/src/main/java/com/example/demo/repository/PendingAuthorizationDetailRepository.java, api/src/main/java/com/example/demo/repository/JpaPendingAuthorizationDetailReader.java, api/src/main/java/com/example/demo/service/AuthorizationKey.java — depends on: T-01
- [x] **T-06** [P] Criar o vocabulário da operação `interact-account-authorization-summary` estendida:
  - V005 em `ErrorLocation`;
  - `OPEN_SCREEN`, `RETURN_FROM_DETAIL` e `isListNavigation()` em `SummaryScreenAction`, sem mudar `isNavigation()`;
  - os novos resultados de `SummaryScreenOutcome` (plano, "Data model");
  - `selections` no pedido, com `row` lido como texto;
  - `authorization_list` e `selected_authorization` na resposta, em snake_case e com nulos omitidos;
  - a propriedade `authorization.authorization-detail-url` (`${AUTHORIZATION_DETAIL_URL:/authorization-detail}`).

  O serviço da 007 ainda não usa nada disso: PF7 e PF8 continuam "Tecla inválida." até T-09.
  - covers: AC-6, AC-9, AC-10, AC-11, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21 — component: api — files: api/src/main/java/com/example/demo/enums/ErrorLocation.java, api/src/main/java/com/example/demo/enums/SummaryScreenAction.java, api/src/main/java/com/example/demo/enums/SummaryScreenOutcome.java, api/src/main/java/com/example/demo/dto/AuthorizationSummaryInteractionDto.java, api/src/main/java/com/example/demo/dto/AuthorizationSummaryScreenDto.java, api/src/main/java/com/example/demo/config/AuthorizationProperties.java, api/src/main/resources/application.properties — depends on: T-01
- [x] **T-07** [P] Criar `AuthorizationListRowFormatter` (BR-3, BR-4, D-9), com métodos sobre valores simples:
  - data original: com 6 dígitos, mês 01–12 e dia 01–31, vira MM/DD/AA; qualquer outro texto sai como guardado;
  - status: A com "00", D com qualquer outro código;
  - valor aprovado: formato brasileiro com duas casas, `setScale(2, UNNECESSARY)`, sem sinal e sem `double`.
  - covers: AC-1, AC-2, AC-5, AC-23, AC-24 — component: api — files: api/src/main/java/com/example/demo/service/AuthorizationListRowFormatter.java — depends on: T-01
- [ ] **T-08** Implementar `AuthorizationListService` (D-4 a D-7, D-10, D-13):
  - página 1 a partir do início;
  - PF8 e PF7 pelas chaves guardadas, sem limite de páginas, com `end_of_list` e `start_of_list` sem leitura;
  - `RETURN_FROM_DETAIL` pela chave da página atual;
  - `OPEN_SCREEN` e o descarte do estado;
  - `no_list_displayed` sem estado;
  - a seleção na ordem de D-7, com a releitura por conta e chave, sem consultar a conta nem o Resumo;
  - na falha técnica, um único V005 com a chave = ID da conta, a página mantida e as chaves das linhas apagadas.
  - Cada leitura usa limite 6 (NFR-4).
  - covers: AC-3, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-18, AC-19, AC-20, AC-21, AC-22 — component: api — files: api/src/main/java/com/example/demo/service/AuthorizationListService.java — depends on: T-04, T-05, T-06, T-07
- [ ] **T-09** Ligar a lista à operação `interact-account-authorization-summary`:
  - Em `AccountAuthorizationSummaryService`:
    - ENTER sem linha marcada descarta o estado e consulta como na 007;
    - com Resumo, pede a página 1 e devolve `authorization_list`;
    - na falha da lista, 503 com os dados da 007 e sem lista;
    - ENTER com linha marcada vai à seleção;
    - PF7, PF8, `OPEN_SCREEN` e `RETURN_FROM_DETAIL` vão ao `AuthorizationListService`;
    - as demais teclas continuam "Tecla inválida." sem tocar o estado;
    - PF3 e BACK_TO_MENU, como na 007.
  - O controlador passa `Authentication.getName()`.
  - Ajustar o teste da 007 que cita o elemento substituído (007 AC-13/BR-9): `AccountAuthorizationSummaryAcceptanceTest.test_ac13_tecla_sem_funcao_responde_tecla_invalida_sem_consultar` deixa de enviar PF7 e PF8, e o Javadoc dele passa a citar AC-7, AC-11, AC-16 e AC-17 desta funcionalidade. PF5, PF12 e "XYZ" continuam.
  - Rodar a suíte inteira: os AC-1 a AC-24 desta funcionalidade passam, e os testes de 001 a 007 continuam passando.
  - covers: AC-1, AC-2, AC-3, AC-4, AC-5, AC-6, AC-7, AC-8, AC-9, AC-10, AC-11, AC-12, AC-13, AC-14, AC-15, AC-16, AC-17, AC-18, AC-19, AC-20, AC-21, AC-22, AC-23, AC-24 — component: api — files: api/src/main/java/com/example/demo/service/AccountAuthorizationSummaryService.java, api/src/main/java/com/example/demo/controller/AccountAuthorizationSummaryController.java, api/src/test/java/com/example/demo/authorization/AccountAuthorizationSummaryAcceptanceTest.java — depends on: T-02, T-08
- [x] **T-10** [P] No `web`, estender os tipos da operação `interact-account-authorization-summary` (API-1):
  - as ações `OPEN_SCREEN` e `RETURN_FROM_DETAIL`;
  - `selections`, `AuthorizationList`, `AuthorizationListRow` e `SelectedAuthorization`;
  - os novos `error_code`;
  - o `target` `authorization_detail`.

  O serviço e a rota de repasse não mudam: já devolvem o corpo e o status, inclusive 409. Rodar `npm run lint`.
  - covers: AC-1, AC-7, AC-16, AC-18 — component: web — files: web/src/types/authorization-summary.ts — depends on: T-01
- [ ] **T-11** No `web`, estender a tela `/authorization-summary` (D-15):
  - **Abertura:** `OPEN_SCREEN`, ou, com `?resume=1`, o cabeçalho restaurado do `sessionStorage` e `RETURN_FROM_DETAIL`.
  - **Lista:** cinco linhas fixas, com o campo de seleção (1 caractere) só nas preenchidas; as linhas e as marcas são limpas antes de cada página.
  - **ENTER:** com marcas, envia `selections`.
  - **Tratamento da resposta:**
    - `authorization_list` troca só as linhas e põe `account_id` no campo;
    - `authorization_list_unavailable` fora do ENTER limpa as linhas e mantém o cabeçalho;
    - os avisos e as recusas mudam só a mensagem;
    - `navigation` `authorization_detail` guarda a seleção e o cabeçalho e navega.
  - Uma interação por vez.
  - Texto de ajuda: F7 volta, F8 avança, S + Enter abre o detalhe.
  - Rodar `npm run lint` e fazer a verificação manual na conta-base:
    - Enter → cinco linhas;
    - F8 duas vezes → linhas 3 a 5 vazias e sem campo;
    - F8 → aviso de fim;
    - F7 na página 1 → aviso de início;
    - ID apagado + F8 → o ID volta ao campo;
    - F5 → "Tecla inválida." com a página mantida;
    - S em duas linhas → "Selecione apenas uma autorização.".
  - covers: AC-1, AC-3, AC-7, AC-8, AC-9, AC-11, AC-16, AC-17, AC-18, AC-19, AC-21 — component: web — files: web/src/app/authorization-summary/page.tsx — depends on: T-10
- [ ] **T-12** [P] No `web`, criar a página substituta do detalhe da autorização, `/authorization-detail` (D-11), dentro de `ProtectedRoute`.
  - Ela lê a seleção do `sessionStorage` e mostra a conta com 11 dígitos, a chave e o ID da transação, com o aviso de que é provisória.
  - "Voltar à lista" leva a `/authorization-summary?resume=1`. Sem seleção guardada, volta direto à consulta.
  - Rodar `npm run lint` e fazer a verificação manual: S na linha 2 da página 2 → a conta 12345678901, a chave de A7 e "TX0000000007"; voltar → página 2 com A6 a A10 e o cabeçalho da conta.
  - covers: AC-18 — component: web — files: web/src/app/authorization-detail/page.tsx — depends on: T-10
- [ ] **T-13** Rodar a suíte inteira e confirmar que tudo passa: `mvn -q test` no `api` (001 a 007 e os AC-1 a AC-24 desta funcionalidade) e `npm run lint` no `web` — depends on: T-01, T-02, T-03, T-04, T-05, T-06, T-07, T-08, T-09, T-10, T-11, T-12
