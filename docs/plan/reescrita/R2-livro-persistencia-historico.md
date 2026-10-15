---
fase: R2
status: concluida
pr: 7
depende: [R1]
---

# R2 — Livro: persistência, API e histórico

## Objetivo
O Livro gravado no SQLite, com casos de uso, API e o histórico de decisões (ADR-0010)
generalizado para o modelo novo. Ao fim, dá para criar contas e categorias, lançar transações à
mão, classificar, juntar, desfazer e consultar saldos pela API do app novo.

## Escopo

O domínio do Livro já existe (R1): leia o **Handoff da R1** antes de começar. O que ele fixa para
esta fase está marcado com *(R1)* abaixo.

**Persistência (`ledger.infra`)**
- Migrações em `db/cofre`: `account`, `ledger_transaction`, `entry`, `balance_assertion`.
  Restrições no banco onde forem simples (FKs); a soma zero é do domínio (verificada também por um
  teste que varre o banco depois dos fluxos).
- *(R1)* Nome único é regra do domínio (`ChartOfAccounts.ensureNameAvailable`: todas as contas, de
  todas as classes, inclusive arquivadas, sem caixa por `Locale.ROOT`); o caso de uso a chama. No
  banco, `COLLATE NOCASE` só compara ASCII ("Ação" × "AÇÃO" passaria): serve de rede, não de regra.
- Repositórios (Spring Data JDBC ou JDBC direto, o que for mais limpo para o agregado
  transação + lançamentos) e conversões portadas da R0.
- *(R1)* `entry` guarda só `account_id`; o `AccountRef` (classe, tipo, código de sistema) vem do
  join com `account`. Classe, tipo e código de sistema não mudam depois de criada a conta.
- *(R1)* **Ids estáveis dos lançamentos de fato**: gravar a transação atualiza os lançamentos pelo
  id, nunca apaga e reinsere os fatos (o `reviseFact` acha o fato pelo id e a R4 vincula o registro
  de origem a ele). Contrapartidas podem ser recriadas. O status da contrapartida é gravado e o
  construtor da `Transaction` confere.
- Contas de sistema criadas pela migração, com `system_code` único e a forma de `SystemAccount`
  (nome, tipo, classe). *(R1)* Os casos de uso as carregam pelo código e as passam às operações que
  pedem (`Transaction.pending`, `separate`, `reviseFact`, `OpeningBalance.forAnchor`).
- *(R1)* **Gravar qual transação é o saldo de abertura de cada conta** (coluna ou marca, à escolha):
  `OpeningBalance.forAnchor` recebe as transações **sem** a abertura atual e o resultado a
  substitui (vazio = apagar a atual). Não dá para deduzir pela conta "Saldo inicial": o usuário
  também pode classificar algo nela.

**Histórico (`history`)**
- Lote (`change_batch`), causa, resumo, antes/depois por agregado (fotografia JSON), só de
  inclusão (gatilhos que recusam `UPDATE`/`DELETE`), desfazer qualquer lote sem conflito (pelo
  estado), desfazer o desfazer = refazer. Mesmo comportamento do v0 (`ChangeRecorder`,
  `RecordingTransactionRepository`, `UndoBatchUseCase`, `ChangeHistoryImpl`), portado sem
  importar.
- Genérico por tipo de agregado (transação, conta, e na R3 favorecido e regra), para os contextos
  usarem sem o histórico depender deles.
- Fatos e decisões: revisão de fato (R4) também gera registro, separado das decisões, como a V13.
- Juntar e separar são decisões (desfazíveis). *(R1)* `join` absorve a outra transação (ela
  some) e `separate` cria transações novas (a primeira mantém o id): a fotografia cobre criação e
  exclusão de agregado, e desfazer a junção recria a absorvida com o mesmo id e os mesmos ids de
  lançamento.
- *(R1)* Não há "voltar a pendente" no domínio (vem na R3): desfazer classificar é pela fotografia.

**Casos de uso e API (`ledger.application`, `ledger.web`)**
- Contas: criar, renomear, encerrar, listar (por classe). Categorias = contas de despesa/receita:
  criar (com mãe), renomear, reordenar, arquivar/restaurar (comportamento do ADR-0003).
- Transações: lançar à mão (fato numa conta acompanhada + contrapartida), classificar, dividir,
  juntar, separar, nome, anotação, extraordinário; listar por período e por conta; obter uma.
  *(R1)* Lançar à mão = `Entry.fact` + `Transaction.pending` + `classify(…, MANUAL)` no mesmo lote;
  a API classifica sempre como `MANUAL` (o domínio recusa `RULE`/`AUTO` sobre `MANUAL`).
- Saldos: saldo de uma conta numa data; âncoras de uma conta (com `BalanceCheck` e `Coverage`).
  *(R1)* Tudo no sinal do livro; decidir no contrato se a API devolve também o sinal da classe
  (`AccountClass.toNormal`) ou se o front converte. Saldo calculado em SQL tem de bater com
  `Balance.of` (removido nunca conta, pendente só com pendentes, data inclusive): um teste compara.
- Histórico: lotes recentes, linha do tempo de uma transação, desfazer.
- Respostas de erro num formato só (código + mensagem em PT-BR). *(R1)* O domínio lança
  `IllegalArgumentException` para entrada inválida (→ 400) e `IllegalStateException` para estado
  que não permite (arquivada, manual, nada a classificar → 409), já com a mensagem em PT-BR.
- *(R1)* Subconta de conta bancária: o domínio aceita (ADR-0014, item 2, "vale para todas as
  classes"). Se a API restringir a categorias, registrar em ADR.

**Testes**
- Persistência: ida e volta de conta, transação (com lançamentos e contraparte informada) e âncora;
  gatilhos do histórico recusando alteração.
- **Fluxos via HTTP** (SQLite dedicado):
  - criar corrente + categorias → lançar gasto → aparece pendente → classificar → saldo certo;
  - dois lançamentos (corrente e outra conta) → juntar como transferência → separar → desfazer;
  - juntar → desfazer o lote → as duas transações voltam com os mesmos ids de lançamento;
  - âncora → saldo de abertura gravado → nova âncora → a abertura é substituída, não duplicada;
  - classificar → desfazer o lote → volta pendente; desfazer com conflito → 409 com os lotes;
  - arquivar categoria com transações → continuam visíveis, a categoria some das opções.
- jqwik no nível do caso de uso (opcional se ficar lento): sequência de comandos pela aplicação
  mantém soma zero e desfazer volta ao estado anterior.

## Fora do escopo
Favorecidos, regras, revisão e sugestões (R3); Pluggy (R4); Mês, Tendências e demais leituras
(R5); front (R6).

## Checklist
- [x] migrações do Livro + contas de sistema
- [x] repositórios + testes de persistência
- [x] histórico genérico (lotes, fotografias, gatilhos, desfazer, conflito)
- [x] casos de uso de contas, categorias, transações e saldos
- [x] API + formato de erro
- [x] testes de fluxo listados acima
- [x] contrato da API documentado no handoff (para R3, R4 e R6)

## Critério de pronto
Os fluxos acima passam via HTTP com SQLite dedicado; nenhuma transação desequilibrada no banco
depois de todos os testes; o histórico desfaz classificar, juntar e separar; CI verde.

## Handoff

**Feito**
- Migrações `db/cofre/V2__livro.sql` (`account`, `ledger_transaction`, `entry`,
  `balance_assertion`; as três contas de sistema com a forma de `SystemAccount`) e
  `V3__historico.sql` (`change_batch`, `aggregate_change`, gatilhos só de inclusão).
- `ledger.application`: ports (`AccountRepository`, `TransactionRepository`,
  `BalanceAssertionRepository`), decoradores que gravam no histórico
  (`RecordingAccountRepository`, `RecordingTransactionRepository`, `@Primary`) e os casos de uso:
  contas (`ListAccounts`, `CreateAccount`, `UpdateAccount` = renomear/arquivar/restaurar,
  `MoveAccount`, `CloseAccount`), transações (`RecordTransaction` = lançar à mão,
  `ClassifyTransaction` = classificar/dividir, `JoinTransactions` = juntar/separar,
  `EditTransaction` = nome/anotação/extraordinário, `GetTransactions`), saldos (`GetBalance`,
  `Anchors` = gravar âncora com a abertura e listar conferidas com a cobertura).
- `ledger.infra`: `JdbcAccountRepository`, `JdbcTransactionRepository` (lançamentos pelo id,
  gravação em conjunto), `JdbcBalanceAssertionRepository`, `TrackedAccounts` e
  `TrackedTransactions` (fotografia JSON e desfazer).
- `ledger.domain`: `ChartOfAccounts.move` (TDD), o único acréscimo ao domínio da R1.
- `history` (genérico, ADR-0016): `domain` em TDD (`OpenBatch`, `ChangeBatch`, `AggregateKey`,
  `AggregateChange`, `UndoStep`, `ChangeCause`); `application` (`ChangeRecorder`, `Recorded`,
  `ChangeHistory`, `TrackedAggregate`/`TrackedAggregates`, `UndoBatchUseCase`,
  `GetHistoryUseCase`, `UndoConflictException`); `infra.JdbcChangeHistory`; `web.HistoryController`.
- `boot.web.ApiErrorHandler`: o formato de erro da API nova.
- Testes novos (75): `OpenBatchTest`, `ChangeBatchTest`, 6 de `ChartOfAccountsTest`;
  persistência (`JdbcAccountRepositoryTest`, `JdbcTransactionRepositoryTest`,
  `JdbcBalanceAssertionRepositoryTest`, `JdbcChangeHistoryTest`, `SnapshotRoundTripTest`); fluxos
  (`ClassifyFlowTest`, `JoinFlowTest`, `OpeningBalanceFlowTest`, `AccountsFlowTest`); propriedade
  `UndoPropertyTest`. Suporte: `TestDatabase` (persistência sem Spring), `Api` (cliente que não
  lança em 4xx), `LedgerFlowTest` (passos dos fluxos) e a varredura de soma zero no `FlowTest`.

**Critério de pronto, verificado**
- Fluxos via HTTP com SQLite dedicado, um teste cada: criar corrente + categorias → lançar →
  pendente → classificar → saldo (`ClassifyFlowTest`); juntar → separar → desfazer, e juntar →
  desfazer com os mesmos ids de lançamento (`JoinFlowTest`); âncora → abertura → nova âncora
  substitui sem duplicar (`OpeningBalanceFlowTest`); classificar → desfazer → pendente, e conflito
  → 409 com os lotes (`ClassifyFlowTest`); arquivar categoria com transações (`AccountsFlowTest`).
- Nenhuma transação desequilibrada: o `FlowTest` varre `entry` depois de **cada** teste de fluxo
  (soma por transação em `BigDecimal`). Conferido no vermelho com um lançamento alterado à mão.
- O histórico desfaz classificar, dividir, juntar, separar, editar, lançar à mão, renomear e
  reordenar (fluxos), e o `UndoPropertyTest` (jqwik, 60 tentativas de até 12 comandos pela
  aplicação) prova que desfazer qualquer lote volta exatamente ao estado anterior, inclusive os ids
  dos lançamentos, e que refazer volta ao posterior. A cobertura exige que cada comando dê certo ao
  menos uma vez. Conferido no vermelho: um desfazer que não apaga as transações criadas derrubou a
  propriedade.
- Saldo em SQL == `Balance.of` (`JdbcTransactionRepositoryTest`, todas as contas, dia a dia, nos
  dois modos, com pendente, removido e junção).
- ArchUnit: as 8 regras passam com classes reais em `domain`, `application`, `infra` e `web` do
  `ledger` e do `history`.
- `mvn install` local: 315 testes do back (81 do v0 + 234 novos) e 52 do front, verdes, em ~1 min 10 s.
- App novo pelo jar (banco temporário, porta 8092): health `"db":"3"`, criar conta e categoria,
  lançar já classificado, saldo, histórico e erro 400, tudo respondendo.
- CI: ver o PR desta fase.

**Medidas**
- Testes de fluxo: ~1 s por classe (contexto incluso). `UndoPropertyTest`: ~13 s (sobe o próprio
  contexto; é o teste mais lento do back). Persistência: ~0,1 s por classe, menos a de transações
  (~1 s, pela comparação de saldo dia a dia).

**Decisões** (as de arquitetura estão no [ADR-0016](../../adr/0016-historico-generico-por-fotografia.md))
- Histórico genérico: uma tabela de mudanças com a fotografia JSON do agregado inteiro; cada
  contexto registra o seu `TrackedAggregate`; fatos × decisões pela causa do lote
  (`ChangeCause.undoable()`): `ANCHOR` fica no histórico, mas não se desfaz (409).
- `JdbcClient` no Livro (não Spring Data JDBC), para os ids estáveis dos fatos. `save` é um caso
  de `saveAll(gravar, apagar)`: upserts primeiro, depois a limpeza; um fato só muda de transação se
  as duas estão na gravação, e nunca some.
- Juntar grava a que fica e apaga a absorvida num `saveAll`; separar grava as partes num `saveAll`.
  O desfazer aplica os passos seguidos do mesmo tipo de uma vez, pelo mesmo caminho.
- Abertura: coluna `ledger_transaction.opening_balance_of` (UNIQUE). Recalculada pela **âncora mais
  antiga** a cada âncora gravada: apagada e regravada só se a data ou o valor mudam. A transação
  de abertura não se classifica, divide nem junta à mão (409): ela é calculada pela âncora, e o
  desfazer nunca precisa recriar a marca (que não está na fotografia).
- Âncora: uma por conta e dia (a nova substitui); só em conta acompanhada (400).
- Detalhes da conta em JSON (`account.details`); a contraparte informada em colunas do `entry` (a
  R3 vai buscar por documento).
- Nome único: regra do domínio, chamada pelo caso de uso; o `NOCASE` do banco é rede (409 genérico
  se pegar).
- Encerrar conta recusa se ela tem lançamento não removido depois da data (409).
- Subconta: a API aceita `parentId` em qualquer classe, como o ADR-0014 (sem restrição, sem ADR).
- A API classifica sempre `MANUAL`; lançar à mão com `counterAccountId` é um lote só.
- `Recorded<T>` (valor + lote): os casos de uso que mudam algo devolvem o lote, e o `web` só
  serializa.

**Contrato da API** (app novo, porta 8082; JSON; datas `yyyy-MM-dd`; valores como número JSON com
duas casas, **no sinal do livro**; enums pelo nome)

| Método e caminho | Corpo / parâmetros | Resposta |
|---|---|---|
| `GET /api/accounts` | `klass?` (`ASSET`, `LIABILITY`, `EXPENSE`, `INCOME`, `EQUITY`), `includeArchived?` (padrão `false`) | `[Account]` por posição (lista plana; a árvore sai do `parentId`) |
| `POST /api/accounts` | `{name, type, klass?, parentId?, institution?, identification?, openedOn?}`; categoria = `type: CATEGORY` + `klass: EXPENSE/INCOME`; com `parentId`, tipo e classe vêm da mãe | `{account, batchId}` |
| `PATCH /api/accounts/{id}` | `{name?, archived?}` (ausente não muda) | `{account, batchId}` |
| `POST /api/accounts/{id}/move` | `{direction: UP/DOWN}` (entre as irmãs ativas da mesma classe) | `{account, batchId}` (`batchId` nulo no extremo) |
| `POST /api/accounts/{id}/close` | `{on}` | `{account, batchId}` |
| `GET /api/accounts/{id}/balance` | `date`, `mode?` (`POSTED` padrão, `WITH_PENDING`) | `{accountId, date, mode, balance, normalBalance}` (`normalBalance` = sinal da classe) |
| `GET /api/accounts/{id}/anchors` | | `{anchors: [{date, balance, computed, difference, matches}], coverage: [{from, to}], batchId: null}` |
| `POST /api/accounts/{id}/anchors` | `{date, balance}` | o mesmo, com `batchId` (nulo se a abertura não mudou) |
| `GET /api/transactions` | `from`, `to` (data da operação, inclusive), `accountId?` | `[Transaction]` por data e id |
| `GET /api/transactions/{id}` | | `Transaction` |
| `GET /api/transactions/{id}/history` | | `[Batch]`, do mais novo para o mais velho |
| `POST /api/transactions` | `{accountId, amount, postedOn, date?, status?, channel?, description?, counterAccountId?}` | `{transaction, batchId}` |
| `POST /api/transactions/{id}/classify` | `{accountId}` | `{transaction, batchId}` |
| `POST /api/transactions/{id}/split` | `{parts: [{accountId, amount}]}` (no sinal do livro: num gasto, positivos) | `{transaction, batchId}` |
| `POST /api/transactions/{id}/join` | `{otherId}` (fica o `id`; a outra deixa de existir) | `{transaction, batchId}` |
| `POST /api/transactions/{id}/separate` | | `{transactions: [Transaction], batchId}` (a primeira mantém o id) |
| `PATCH /api/transactions/{id}` | `{title?, note?, extraordinary?}` (ausente não muda; `""` limpa) | `{transaction, batchId}` |
| `GET /api/history` | `limit?` (padrão 50, máx. 500) | `[Batch]` |
| `POST /api/history/{id}/undo` | | `{batchId}` (o lote do desfazer; desfazê-lo é refazer; nulo se nada mudou) |

- `Account`: `{id, name, klass, type, category, parentId, position, archived, system, openedOn,
  closedOn, institution, identification}` (`category` = despesa ou receita; `system` = código da
  conta de sistema).
- `Transaction`: `{id, date, title, note, extraordinary, source, pending, natures: [{nature,
  amount}], entries: [Entry]}`; `Entry`: `{id, accountId, accountClass, accountType, accountSystem,
  amount, postedOn, status, role, channel, description, counterparty}`, os de fato primeiro. O nome
  da conta não vem: a tela usa `GET /api/accounts?includeArchived=true`.
- `Batch`: `{id, at, cause, summary, changeCount, undoes, undoneBy, undoable}`.
- Erros: `{code, message}` com `INVALID` (400: entrada inválida ou ilegível, regra do domínio
  sobre a entrada), `NOT_FOUND` (404), `CONFLICT` (409: o estado não permite, como conta arquivada,
  nome em uso, lote já desfeito ou de fonte, saldo de abertura mexido à mão), `UNDO_CONFLICT` (409,
  com `conflicts: [Batch]`, os lotes posteriores que ainda têm efeito; um lote desfeito e o
  desfazer dele ficam de fora), `INTERNAL` (500, erro do servidor; o detalhe vai para o log). Rota
  inexistente → 404 `NOT_FOUND`; método não suportado → 405 `INVALID`.

**Pegadinhas**
- `SpringApplicationBuilder.properties(...)` entra como propriedade **padrão**, que perde para o
  `cofre.yml`: um teste que subiu o contexto assim abriu o `~/.financas/cofre.db` de verdade (só o
  do app novo, que ainda estava vazio na V1). O arquivo foi restaurado do backup automático
  `cofre-…-antes-V3.db`. Para apontar outro banco, use argumentos (`run("--cofre.data.db-path=…")`)
  ou `@DynamicPropertySource`; o `UndoPropertyTest` confere o arquivo aberto antes de gravar.
- O `BackupBeforeMigrateTest` (R0) usava uma migração artificial `V2`, que colidiu com a V2 do
  Livro: passou a `V9999`, e a versão atual vem do Flyway. Arquivo renomeado em `src/test` deixa a
  cópia velha em `target/test-classes` até um `clean`.
- O estado intermediário de juntar/separar não é uma `Transaction` válida (falta o fato, não soma
  zero): nada pode ler entre os upserts e a limpeza. Por isso `saveAll` e o `restore` em conjunto.
- A fotografia do histórico tem de voltar igual (`equals` dos records): campo novo num agregado
  precisa entrar na fotografia, com leitura tolerante às fotografias antigas.
- O `ChangeRecorder` é por thread (`ThreadLocal`): caso de uso que dispare trabalho em outra thread
  precisa abrir o lote lá.

**Pendências descobertas**
- R3: registrar `TrackedAggregate` de favorecido e regra; causas novas (revisão, regras,
  favorecidos) em `ChangeCause`; "voltar a pendente" continua faltando no domínio. → resolvida (R3: `REVIEW`, `RULES` e `PAYEES` em `ChangeCause`; `unclassify` em `Transaction`).
- R4: decidir se a criação de transações pela sincronização entra no lote (no v0 o import não
  entrava) e criar a causa da sincronização (não desfazível, como `ANCHOR`); recalcular a abertura
  quando chegam lançamentos antes da primeira âncora (hoje só ao gravar âncora); a revisão de fato
  usa `saveAll`. → resolvida em parte (R4: causa `SYNC`, não desfazível); a abertura → [#35](https://github.com/Arthur-Luciani/financas/issues/35).
- R5: o saldo filtra em SQL e soma em Java (o `sum()` do SQLite sobre `TEXT` passa por `REAL`);
  medir quando as leituras do Mês somarem muitos lançamentos. → [#42](https://github.com/Arthur-Luciani/financas/issues/42).
- R6: valores chegam como número JSON (formatar sem passar por conta em ponto flutuante); a lista
  de contas é plana por posição. → resolvida (R6: valores formatados em `shared/format.ts`; árvore em `ledger/accounts.ts`).

**Revisão (/code-review)**
- Corrigido (cada um com teste de fluxo que reproduzia o problema): classificar e dividir aceitavam
  a transação de abertura; desfazer a criação de uma conta com âncora estourava a FK com mensagem
  genérica; refazer uma classificação numa conta que deixou de existir idem (agora 409 com o
  motivo); o conflito listava lotes já desfeitos e os desfazer deles, e mandava "desfazer antes" um
  lote de fonte; `NullPointerException` virava 400 e erro inesperado saía fora do formato (agora 500
  `INTERNAL`); o desfazer fazia unboxing de um lote nulo; a documentação dizia que a âncora fica no
  histórico (fica só a troca da abertura); `isOpeningBalance` virou uma consulta só.
- Não corrigido: o id do último lote volta por um segundo `ThreadLocal` no `ChangeRecorder` (o
  `recorded()` o esconde dos casos de uso; rever se aparecer lote aninhado que precise do id);
  releituras a mais no decorador de transações (desprezível no volume de um usuário); o
  achatamento de `BankDetails` e da contraparte repetido em view, fotografia e persistência (três
  formatos que não devem andar juntos; o `SnapshotRoundTripTest` pega o campo esquecido na
  fotografia).
