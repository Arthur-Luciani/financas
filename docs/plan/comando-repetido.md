# Comando repetido nas gravações: uma leitura por operação e o sensor em falha

Issue: [#565](https://github.com/Arthur-Luciani/financas/issues/565). Decisões: [ADR-0052](../adr/0052-sensores-do-acesso-ao-banco.md)
(itens 1 e 3), [ADR-0016](../adr/0016-historico-generico-por-fotografia.md) e, desde a etapa 5,
[ADR-0053](../adr/0053-leituras-da-transacao-do-banco.md). Processo: [`processo.md`](processo.md),
itens 4 (contrato e entrega) e 7 (o Piloto).

Depois da [#558](https://github.com/Arthur-Luciani/financas/issues/558), os sensores de leitura completa, plano e escala
já reprovam o CI e saem zerados, mas o sensor de **comando repetido** segue em aviso com **779 achados** no
`back/target/sensores/resumo.md` (medido em `ed2b53f`). Quase tudo está no caminho das gravações: os repositórios
`Recording*` releem o "antes" e o "depois" um por um (e de novo quando o mesmo agregado muda mais de uma vez na mesma
alteração), o `JdbcTransactionRepository.saveAll` consulta lançamento a lançamento em laço, o
`ClassifyOnChangeSetClose` remonta o classificador e relê as mesmas transações mais de uma vez, o desfazer
(`UndoChangeSetUseCase`) relê cada agregado até 4 vezes um por um, e a sincronização (`SyncApplier` /
`SourceFactsUseCase`) lê conta e grava transação uma por vez. Esta entrega elimina todas as releituras e N+1 apontados
pelo relatório e vira o sensor de comando repetido (`SensorMode.REPEATED`) para **falha**, fechando 100% dos sensores do
ADR-0052 no CI. As etapas andam na branch `entrega/565-comando-repetido`.

**Decidido no discovery** (comentário na issue): nenhuma das áreas tocadas (`history`, `ledger`, `classification`,
`sources`, `boot/sensors`) é quente pelo `area-quente.mjs`; o **"antes" continua vindo do banco na primeira gravação**
de cada agregado na alteração (ADR-0016 preservado), lido em lote com `IN`, e o `OpenChangeSet` / `ChangeRecorder` evita
reler o "antes" nas gravações seguintes do mesmo agregado na mesma alteração; o "depois" sai do retorno de `saveAll`
(já relido em lote do banco), sem segundo `findById` em laço; o sensor de comando repetido passa a `FAIL` **sem lista
de exceções**; nenhuma etapa tem `Revisar: sim`, pois nenhum comportamento visível muda (o histórico e o desfazer seguem
iguais).

**Fora do escopo:** mudanças no comportamento visível das telas ou da API; o modelo de leitura dedicado da lista de
Favorecidos → [#574](https://github.com/Arthur-Luciani/financas/issues/574) (aqui só se tira eventual releitura
residual, sem redesenhar o `GET /api/payees`); a gravação em laço (`INSERT`/`UPDATE`) e `USE TEMP B-TREE` (fora do
ADR-0052); `deploy/` e `installer/`.

**Em toda etapa:** o PR cola o total de achados do `back/target/sensores/resumo.md` antes e depois (com o detalhamento
das rotas/sites que a etapa zerou), anota o tempo dos fluxos (soma das classes `*FlowTest` no Surefire) antes e depois,
mantém `domain` Java puro (sem dependência de Spring ou JDBC) e não cria lista de exceções no sensor.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [O "antes" da alteração e a gravação em lote dos repositórios](#1-o-antes-da-alteração-e-a-gravação-em-lote-dos-repositórios) | não |
| 2 | [Fechamento da alteração sem remontar classificador nem reler lotes](#2-fechamento-da-alteração-sem-remontar-classificador-nem-reler-lotes) | não |
| 3 | [Desfazer em lote](#3-desfazer-em-lote) | não |
| 4 | [Sincronização em lote](#4-sincronização-em-lote) | não |
| 5 | [A peça das leituras da transação e o ADR](#5-a-peça-das-leituras-da-transação-e-o-adr) | não |
| 6 | [Transações e classificação sem reler na transação](#6-transações-e-classificação-sem-reler-na-transação) | não |
| 7 | [Favorecidos, regras e contas sem reler na transação](#7-favorecidos-regras-e-contas-sem-reler-na-transação) | não |
| 8 | [Leituras e eventos sem comando repetido](#8-leituras-e-eventos-sem-comando-repetido) | não |
| 9 | [Sensor de comando repetido em falha e orçamento das gravações na escala](#9-sensor-de-comando-repetido-em-falha-e-orçamento-das-gravações-na-escala) | não |

## 1. O "antes" da alteração e a gravação em lote dos repositórios

**Revisar:** não — refatoração interna de persistência e histórico; o comportamento e as fotografias do ADR-0016 não mudam.

### Objetivo
Eliminar os N+1 e releituras gerados pelos repositórios `Recording*` e pelo `JdbcTransactionRepository.saveAll` ao gravar
agregados numa alteração.

### Onde mexe
- `back/src/main/java/dev/financas/history/domain/OpenChangeSet.java` e
  `back/src/main/java/dev/financas/history/application/ChangeRecorder.java`: expor consulta para saber se um
  `AggregateKey` já tem "antes" anotado na alteração aberta (e, quando útil, o último "depois" gravado).
- `back/src/main/java/dev/financas/ledger/application/transaction/RecordingTransactionRepository.java`: ler os "antes"
  ainda não registrados no `ChangeRecorder` numa única chamada `delegate.findByIds(...)` em vez de um `findById` por id;
  registrar o "depois" a partir da lista devolvida por `delegate.saveAll(...)` (já carregada do banco), sem um segundo
  laço de `delegate.findById`.
- `back/src/main/java/dev/financas/ledger/infra/transaction/JdbcTransactionRepository.java`: em `saveAll`, trocar os
  laços de `requireNoEntryFromOutside`, `exists` (cabeçalho e lançamento), `removeEntriesThatLeft` e a leitura final
  (`kept.keySet().stream().map(this::findById)`) por consultas em lote com `IN` (preservando a ordem de `kept`).
- `back/src/main/java/dev/financas/ledger/application/account/RecordingAccountRepository.java`,
  `back/src/main/java/dev/financas/classification/application/payee/RecordingPayeeRepository.java`,
  `back/src/main/java/dev/financas/classification/application/rule/RecordingRuleRepository.java` e
  `back/src/main/java/dev/financas/classification/application/review/RecordingReviewMarkRepository.java`: pular a leitura
  do "antes" quando o `ChangeRecorder` já tem o primeiro "antes" daquela chave (exceto quando o `before` é necessário
  para o `stamped(...)` de `Payee`/`Rule`, caso em que o último estado conhecido na alteração aberta evita reler do
  banco).
- `back/src/main/java/dev/financas/ledger/infra/account/JdbcAccountRepository.java`,
  `back/src/main/java/dev/financas/classification/infra/payee/JdbcPayeeRepository.java` e
  `back/src/main/java/dev/financas/classification/infra/rule/JdbcRuleRepository.java`: eliminar `exists` / releituras
  repetidas dentro de `save` onde o relatório apontar.

### Comportamentos
- `OpenChangeSetTest`, `UndoPropertyTest`, `SnapshotRoundTripTest` e todos os `*FlowTest` continuam verdes sem mudar
  expectativa.
- Novas asserções unitárias em `OpenChangeSetTest` cobrindo a consulta de chave já anotada (inclusive quando um agregado
  volta ao estado inicial e sai da alteração).
- Em `saveAll` com várias transações e lançamentos, o `JdbcTransactionRepository` faz no máximo uma consulta por etapa
  (`requireNoEntryFromOutside`, `exists`, `removeEntriesThatLeft`, carga final), e o `RecordingTransactionRepository` não
  relê o que já tem "antes" na alteração.

### Decidido
- O primeiro "antes" de cada agregado na alteração **sempre vem do banco** (ADR-0016 preservado), nunca do objeto passado
  pelo chamador. Nas gravações seguintes do mesmo agregado dentro da mesma alteração, o `OpenChangeSet` já guarda o
  primeiro "antes" (e o último "depois"), evitando a releitura.
- `domain` (`OpenChangeSet`) continua Java puro.

### Parar se
- Algum caso de `saveAll` em `JdbcTransactionRepository` precisar de consulta por linha que o sensor de comando repetido
  acuse e não dê para expressar com `IN` sem quebrar a invariante de "fatos não se apagam".
- Algum teste de `UndoPropertyTest` ou `SnapshotRoundTripTest` divergir no estado gravado de `before`/`after`.

### Pronto quando
- `cd back && mvn -B test -Dskip.installnodenpm -Dskip.npm` verde (incluindo os sensores que já estão em `FAIL`).
- No `back/target/sensores/resumo.md`, os achados de `JdbcTransactionRepository.exists`,
  `JdbcTransactionRepository.requireNoEntryFromOutside` e `JdbcTransactionRepository.removeEntriesThatLeft` caem a zero
  em gravações em lote, e o total de achados cai de forma clara (PR cola antes/depois e o tempo dos `*FlowTest`).
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- `OpenChangeSet.changeOf(key)` e `ChangeRecorder.openChange(key)`: a mudança já anotada de um agregado na alteração
  aberta (primeiro antes, último depois), vazia se ele ainda não mudou nela ou voltou ao que era. Testes novos no
  `OpenChangeSetTest` (ainda não está, está, apagado, voltou ao que era, gravou sem mudar).
- Os cinco `Recording*` (transação, conta, favorecido, regra, marca de revisão) tomam o antes do `ChangeRecorder`
  quando o agregado já mudou na alteração; senão, do banco. O `RecordingTransactionRepository.saveAll` lê os antes que
  faltam num `findByIds` só e tira o depois do retorno do `delegate.saveAll` (que já relê do banco), sem o segundo laço
  de `findById`.
- `JdbcTransactionRepository.saveAll`: o dono dos lançamentos (`requireNoEntryFromOutside`), os lançamentos que saíram
  (`removeEntriesThatLeft`) e a releitura final são uma consulta com `IN` cada (em pedaços de 400), na ordem de
  `kept`; os `DELETE` também em lote. O `exists` de cabeçalho e lançamento sumiu: com id, o `UPDATE` vai primeiro e
  só se insere se ele não achou a linha. O mesmo `UPDATE` primeiro tirou o `exists` do `save` das contas, favorecidos e
  regras.
- Teste novo `JdbcTransactionRepositoryTest.savingManyTransactionsReadsEachThingOnceForTheWholeSave`: um `saveAll`
  com junção, duas classificações, uma recriação e uma exclusão, sob uma `WorkUnit`, sem achado do
  `RepeatedStatementSensor` e sem `SELECT count(*)`. Para isso, `TestDatabase.observedCopyIn` (o banco-modelo com o
  `JdbcObserver`).
- Teste novo `RecordingTransactionRepositoryTest` (sem Spring, com o `JdbcObserver`): a segunda gravação da mesma
  transação numa alteração não relê o antes (só a releitura do delegate), o primeiro antes de várias transações vem
  numa leitura só, e o registro fica com o primeiro antes (do banco) e o último depois. Reprova o
  `RecordingTransactionRepository` antigo (3 leituras em vez de 1; 5 em vez de 2).
- ADR-0016: o Status e o Contexto dizem que o "relido do banco" vale para o primeiro antes de cada agregado no lote.

**Medido** (`mvn -B test -Dskip.installnodenpm -Dskip.npm`, `back/target/sensores/resumo.md`):

| | antes (`1b0b5c7`) | depois |
|---|---|---|
| Achados de comando repetido | 779 | 740 |
| `JdbcTransactionRepository.exists` | 40 | 0 |
| `JdbcAccountRepository` / `JdbcPayeeRepository` / `JdbcRuleRepository.exists` | 4 / 4 / 5 | 0 / 0 / 0 |
| `JdbcTransactionRepository.requireNoEntryFromOutside` | 23 | 15 |
| `JdbcTransactionRepository.removeEntriesThatLeft` | 21 | 18 |
| Tempo dos `*FlowTest` (soma do Surefire) | 152,4 s | 144,9 s |

**Pegadinhas.**
- Os achados que sobram de `requireNoEntryFromOutside` e `removeEntriesThatLeft` são todos de **várias chamadas** de
  `saveAll` na mesma requisição (uma transação por chamada): o `Reclassifier.save` em laço (etapa 2), o desfazer
  (etapa 3), a sincronização (etapa 4) e o resto (etapa 5). Dentro de um `saveAll`, cada leitura já é uma só (o teste
  novo prova). Somem quando o chamador grava em lote.
- O sensor normaliza `IN (?…)`: duas consultas com `IN` na mesma requisição contam como N+1 mesmo com listas
  diferentes. Por isso o lote tem de vir do chamador.
- O antes tirado do lote é o último depois que passou por um repositório que anota. Uma escrita que não passa por
  eles (a cascata de `review_mark` ao apagar a transação, o `releaseIdentifiersFor` do desfazer) não o atualiza. Para o
  registro não muda nada (o lote guarda o primeiro antes); só o carimbo de favorecido e regra usa esse estado (Javadoc
  do `ChangeRecorder.openChange`).

**Pendências.**
- Os laços de `saveAll` uma transação por vez nos chamadores → etapas 2 a 5 deste plano.
- `JdbcRuleRepository.existsWithPayee` em N+1 no desfazer (7 vezes) → etapa 3 deste plano.
- O `findById` depois do `save` em conta, favorecido e regra (o depois relido) continua um por gravação; vira N+1
  quando o chamador grava vários em laço → etapa 5 deste plano (onde o relatório apontar).

**Code review** (`/code-review` sobre `origin/entrega/565-comando-repetido...HEAD`): quatro notas, nenhum defeito.
O antes em memória que fica velho numa escrita fora dos repositórios → resolvida aqui (documentado no
`ChangeRecorder.openChange`; não muda o registro); ADR-0016 dizendo "relidos do banco" → resolvida aqui; o Javadoc do
`RecordingTransactionRepository` → resolvida aqui; a ordem do import no `TestDatabase` → resolvida aqui.

**Parecer do `conferir-contrato`** (`f7752e8`, reprovado): faltava o teste de que o `RecordingTransactionRepository`
não relê o antes que a alteração já tem → resolvida aqui (`RecordingTransactionRepositoryTest`).

## 2. Fechamento da alteração sem remontar classificador nem reler lotes

**Revisar:** não — refatoração interna do fechamento da alteração e do `Reclassifier`; nenhum comportamento visível muda.

### Objetivo
Evitar que o fechamento de uma alteração (`ClassifyOnChangeSetClose` e o recálculo de saldo de abertura) remonte o
`Classifier` mais de uma vez, releia transações já carregadas na alteração ou execute uma segunda leitura vazia no
`Reclassifier.inBatches`.

### Onde mexe
- `back/src/main/java/dev/financas/classification/application/Reclassifier.java`:
  - em `inBatches`, encerrar imediatamente quando `lot.size() < batch` (evitando a segunda chamada desnecessária que
    devolve lista vazia e dispara N+1 no sensor);
  - em `save(List<Transaction>, UnaryOperator<Transaction>)`, juntar as transações alteradas numa lista e chamar
    `transactions.saveAll(moved, List.of())` uma única vez por lote em vez de `transactions.save(next)` no laço;
  - aceitar/reaproveitar transações já lidas e `Classifier` já montado entre `reapply`, `classifyArrived` e
    `refreshResolutions` no fechamento da alteração, evitando remontar `classifierFor(...)` (e repetir `findOwners`,
    `findCandidates`, `findSystemAccounts`, `findByIds`, `byCnpj`) para o mesmo conjunto.
- `back/src/main/java/dev/financas/classification/application/ClassifyOnChangeSetClose.java`: coordenar `reapply`,
  `classifyArrived` e `refreshResolutions` reutilizando as transações tocadas (do `OpenChangeSet` ou lidas uma vez) e o
  `Classifier` montado para o fechamento.
- `back/src/main/java/dev/financas/ledger/application/balance/OpeningBalances.java` (e o `ChangeSetClosing` de saldo de
  abertura): ler `findByAccount` (âncoras), `findOpeningCandidates` e `balances` uma única vez por conta tocada no
  fechamento, sem repetir na mesma unidade.

### Comportamentos
- Todas as propriedades de classificação (`ClassificationPropertyTest`, `PayeeRulesEquivalenceTest`, `ScaleFlowTest`,
  `ScaleManyFlowTest`) e todos os `*FlowTest` continuam verdes.
- `Reclassifier.inBatches` com menos itens que `batch` chama `batches.after` apenas uma vez (teste unitário cobrindo o
  caso `< batch`, `== batch` e `> batch`).
- Uma alteração que cria ou edita transação/favorecido/regra não executa `JdbcCandidateRuleRepository.findCandidates`,
  `JdbcPayeeRepository.load`, `JdbcAccountRepository.findSystemAccounts` nem `JdbcCompanyEntryRepository.findByCnpjs`
  duas vezes para o mesmo conjunto no fechamento.

### Decidido
- O `inBatches` continua com a mesma assinatura e tamanho de lote (`BATCH = 500`), apenas parando quando o lote vem
  incompleto (`lot.size() < batch`), já que não há próxima página.
- Se o orçamento de comandos em `ScaleFlowTest.BUDGET` diminuir (por exemplo em `POST /api/review/{id}`), atualizar o
  número para o valor menor medido (como previsto no Javadoc do `BUDGET`).

### Parar se
- Algum fluxo de `reapply` + `refreshResolutions` com mais de 500 transações (mais de um lote real) disparar o sensor de
  comando repetido nos testes de escala ou de fluxo e exigir decisão sobre paginação de lote no `RepeatedStatementSensor`.

### Pronto quando
- `cd back && mvn -B test -Dskip.installnodenpm -Dskip.npm` verde (sensores em `FAIL` zerados).
- O `back/target/sensores/resumo.md` mostra queda expressiva nos achados de `JdbcCandidateRuleRepository.findCandidates`,
  `JdbcPayeeRepository.load`, `JdbcAccountRepository.findSystemAccounts`, `JdbcCompanyEntryRepository.findByCnpjs` e
  `JdbcBalanceAssertionRepository.findByAccount` (PR cola antes/depois e o tempo dos `*FlowTest`).
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- `Reclassifier.inBatches` para no lote incompleto: não pede o lote vazio depois do último. Propriedade nova no
  `BatchesPropertyTest` (`aShortBatchIsTheLastOneAsked`: com `n` transações e lote `b`, `n / b + 1` leituras; cobre
  `< b`, `== b` e `> b`). Vale para todos os que passam em lotes (correção, regras, resoluções na partida).
- `Reclassifier.save` grava as que o classificador mudou num `saveAll` só por lote, em vez de um `save` por transação.
- `Reclassifier.classifyOnClose` (chamado pelo `ClassifyOnChangeSetClose`) troca a sequência `reapply` →
  `classifyArrived` → `refreshResolutions`:
  - as tocadas saem do último depois de cada uma na alteração aberta (o `RecordingTransactionRepository` já o releu do
    banco no `saveAll`, etapa 1), sem `findByIds`;
  - com o cadastro mudado, uma passada só por todas (`findBatch`): em cada lote, o mesmo classificador reaplica nas
    pendentes e refaz a resolução; depois, as que chegaram e a resolução só das que a chegada mudou;
  - sem cadastro mudado, um classificador para as que chegaram, as saídas das devoluções e as tocadas (se cabem num
    lote), usado também na resolução; a devolução e as classificadas gravadas num `saveAll` só; a conta
    "A classificar" sai do classificador, sem `findSystem`.
  - o `classifyArrived(Collection<Long>)` público virou privado (só o fechamento o usava).
- `OpeningBalanceOnChangeSetClose` → `OpeningBalances.refresh(Collection<Long>)`: as âncoras de todas as contas tocadas
  numa leitura (`BalanceAssertionRepository.findByAccounts`, com `IN`); a conta sem âncora não lê mais nada (antes, um
  `findById` e um `findByAccount` por conta tocada).
- Teste novo `ClosingFlowTest`: a unidade de trabalho abre só em volta dos `ChangeSetClosing` (uma alteração por fora
  do caso de uso) e as leituras do classificador, dos lotes, das resoluções e das âncoras não se repetem; chegadas com
  devolução, cadastro mudado com chegada, e âncora com três contas tocadas. Reprova o código de antes nos três.
- `ScaleFlowTest.BUDGET` de `POST /api/review/{id}`: 57 → 51 (medido: 51 com pouco e com muito histórico).

**Medido** (`mvn -B test -Dskip.installnodenpm -Dskip.npm`, `back/target/sensores/resumo.md`; vezes = soma das
repetições das linhas daquele site):

| | antes (`e4d24d3`) | depois |
|---|---|---|
| Achados de comando repetido | 740 | 501 |
| `JdbcCandidateRuleRepository.findCandidates` (linhas / vezes) | 75 / 210 | 33 / 110 |
| `JdbcPayeeRepository.load` | 145 / 545 | 82 / 413 |
| `JdbcAccountRepository.findSystemAccounts` | 35 / 107 | 21 / 64 |
| `JdbcCompanyEntryRepository.findByCnpjs` | 21 / 50 | 12 / 27 |
| `JdbcBalanceAssertionRepository.findByAccount` | 18 / 57 | 7 / 31 |
| `JdbcAccountRepository.findByIds` | 50 / 142 | 29 / 85 |
| Tempo dos `*FlowTest` (soma do Surefire) | 158,8 s | 154,8 s |

**Pegadinhas.**
- O sensor normaliza o SQL: toda carga de transações (`load`) repete a consulta dos lançamentos
  (`FROM entry e JOIN account a … transaction_id IN`), e a releitura do `saveAll` repete a de cabeçalho por id. No fim
  da alteração isso ainda aparece (o `findByFact` da devolução, a releitura do `saveAll` da classificação e a da
  abertura). Por isso o `ClosingFlowTest` olha só as leituras que esta etapa tira.
- Os achados que sobram do classificador vêm de fora do fechamento: o caso de uso monta um classificador antes (a
  revisão, a correção, a prévia, os favorecidos) e o fechamento monta outro; e o `ReviewUseCase.decide` com "Sempre
  para" chama `reapply()` dentro da alteração, que o fechamento repete. Mexer nisso é passar o classificador do caso
  de uso para o fechamento.
- Com o cadastro mudado, a resolução do último lote espera a chegada (as que a chegada muda costumam estar nele): assim
  a resolução de cada uma é lida uma vez. Com mais de um lote (mais de 500 transações) e a saída de uma devolução num
  lote anterior, o fechamento monta um segundo classificador; os testes não têm esse tamanho.
- O classificador montado para o "antes" das transações serve depois de classificá-las: as candidatas saem dos fatos
  (que a classificação não muda), e a conta que a classificação põe vem de uma regra candidata ou é de sistema.

**Pendências.**
- O caso de uso e o fechamento montando dois classificadores, e o `reapply()` do `ReviewUseCase.decide` → #565
  (etapa 5).
- A abertura com mais de uma conta com âncora tocada lê conta, aberturas, candidatas, saldo e primeiro dia uma vez
  por conta (N+1 entre contas); a âncora gravada pelo `AnchorsUseCase.record` refaz a abertura e o fechamento a refaz
  de novo (`POST /api/accounts/{id}/anchors` e a sincronização) → etapas 4 e 5 deste plano.
- A consulta dos lançamentos repetida entre cargas de transações na mesma requisição → etapa 5 deste plano.

## 3. Desfazer em lote

**Revisar:** não — otimização interna do desfazer; a semântica de conflito e restauração (ADR-0016) permanece idêntica.

### Objetivo
Fazer o `UndoChangeSetUseCase` ler todos os agregados envolvidos uma única vez em lote por tipo (com `IN`) antes de
restaurar, e registrar o "depois" sem reler agregado por agregado.

### Onde mexe
- `back/src/main/java/dev/financas/history/application/TrackedAggregate.java`: adicionar método em lote
  `Map<Long, T> findByIds(Collection<Long> ids)` (mantendo `find(long id)` para compatibilidade ou delegando).
- `back/src/main/java/dev/financas/ledger/infra/transaction/TrackedTransactions.java`,
  `back/src/main/java/dev/financas/ledger/infra/account/TrackedAccounts.java`,
  `back/src/main/java/dev/financas/classification/infra/payee/TrackedPayees.java`,
  `back/src/main/java/dev/financas/classification/infra/rule/TrackedRules.java` e
  `back/src/main/java/dev/financas/classification/infra/review/TrackedReviewMarks.java`: implementar `findByIds` usando
  os métodos em lote dos respectivos repositórios (`findByIds` / `findByTransactions`).
- `back/src/main/java/dev/financas/history/application/UndoChangeSetUseCase.java`:
  - carregar o estado atual de todos os `AggregateKey` dos passos uma única vez em lote por tipo;
  - reutilizar esse mapa na verificação de conflitos (`asLeft`), no registro do `before` e na montagem do `restore(run)`
    (eliminando 3 passadas de `find(id)` um por um);
  - após os `restore`, carregar o "depois" em lote por tipo (uma consulta por tipo, com `IN`) para `recorder.changed`;
  - no caminho de conflito (`stillHasEffect` / `onlyRevisedFacts`), evitar reler o mesmo `changeSetId` em laço no
    `ChangeHistory`.

### Comportamentos
- `UndoPropertyTest`, `DemoUndoFlowTest`, `OldPayeeChangeSetUndoFlowTest`, `UndoAfterSyncFlowTest` e todos os demais
  `*FlowTest` continuam verdes sem mudança de expectativa.
- `POST /api/history/{id}/undo` não aparece mais com N+1 ou releitura de `JdbcTransactionRepository.load`,
  `JdbcAccountRepository.findById`, `JdbcPayeeRepository.load`, `JdbcRuleRepository.findById` nem
  `JdbcReviewMarkRepository.findByTransaction`.

### Decidido
- O "depois" do desfazer continua vindo do banco (em uma leitura em lote por tipo após `restore`), preservando o
  ADR-0016 de comparar estados lidos do mesmo jeito.
- A ordem de execução dos `runsOfTheSameType(steps)` no `restore` não muda.

### Parar se
- Algum `TrackedAggregate.restore(...)` depender de efeito colateral entre dois passos do mesmo tipo que impeça ler o
  "antes" de todos os tipos de uma vez antes dos `restore`.

### Pronto quando
- `cd back && mvn -B test -Dskip.installnodenpm -Dskip.npm` verde.
- No `back/target/sensores/resumo.md`, `POST /api/history/{id}/undo` sai com zero achados (PR cola antes/depois e o tempo
  dos `*FlowTest`).
- `node tools/verificar.mjs` verde.

### Handoff

**Decisão da parada** (`/seguir A` na issue, 2026-12-08): o "Pronto quando" de `POST /api/history/{id}/undo` com zero
achados vale como "sem as leituras de um agregado por vez do desfazer"; o que sobra no desfazer (a releitura das
transações entre o antes, a gravação e o depois, o `save` relendo pelo id e o fechamento) é zerado na etapa 5. O
"Decidido" (o "depois" lido do banco, em lote por tipo) fica como está.

**Feito.**
- `TrackedAggregate.findByIds(Collection<Long>)` (o `find(long)` virou `default` em cima dele) e
  `withFactsOf(List, List)` em lote (o padrão chama o de um por um). Os cinco `Tracked*` implementam o `findByIds` com
  o lote do repositório (`findByIds`; a marca de revisão, `findByTransactions`).
- `UndoChangeSetUseCase`: o estado de agora de todos os agregados numa leitura por tipo, usado no conflito, no "antes"
  do registro e nos fatos dos estados que voltam; o "depois" numa leitura por tipo depois dos `restore` (Decidido). Um
  tipo já restaurado num trecho anterior (juntar e separar movem fatos entre transações) relê os de agora do trecho
  seguinte do mesmo tipo; os outros tipos não mexem nele. A ordem dos `runsOfTheSameType` e a dos registros (a dos
  passos) não mudam. No conflito, a alteração e o encadeamento dela são lidos uma vez cada (um mapa no desfazer).
- `TrackedTransactions.withFactsOf` em lote: os fatos que faltam às referências numa consulta só
  (`JdbcTransactionRepository.findByEntryIds`, nova) e a conta "A classificar" só se algum fato mudou. O `restore`
  confere as contas dos lançamentos num `findByIds`.
- `TrackedAccounts.restore`: os nomes contra os candidatos de todos os nomes de uma vez
  (`JdbcAccountRepository.findNameCandidates(Collection)`, novo, com o plano atualizado a cada conta que volta), e os
  apagados conferidos numa leitura por condição (`JdbcTransactionRepository.accountsWithEntries`,
  `BalanceAssertionRepository.findByAccounts`, `JdbcAccountRepository.childrenOf`; a filha apagada antes da mãe não
  conta, como antes). `TrackedPayees`: os apagados e as regras deles (`findByPayees`) de uma vez, sem o
  `existsWithPayee`. `TrackedRules`: o favorecido e as contas de todas as regras que voltam num `findByIds` cada.
- Teste novo `UndoBatchFlowTest`: desfazer e refazer um cadastro (contas com subcategorias, favorecidos, regras) e uma
  classificação de três transações, sem leitura de um agregado por vez (o estado de agora, os fatos, a conta
  "A classificar", as conferências, a alteração). Reprova o código de antes nos dois.

**Medido** (`mvn -B test -Dskip.installnodenpm -Dskip.npm`, `back/target/sensores/resumo.md`):

| | antes (`6f5f943`) | depois |
|---|---|---|
| Achados de comando repetido | 501 | 481 |
| `POST /api/history/{id}/undo` (linhas) | 70 | 50 |
| `JdbcRuleRepository.existsWithPayee`, `JdbcTransactionRepository.hasEntries`, `JdbcAccountRepository.hasChildren` / `findNameCandidates`, `JdbcBalanceAssertionRepository.findByAccount` no desfazer | 1 / 1 / 1 / 2 / 1 | 0 |
| `JdbcTransactionRepository.load` / `JdbcPayeeRepository.load` / `JdbcAccountRepository.findById` / `findSystem` no desfazer | 23 / 12 / 10 / 7 | 12 / 14 / 2 / 3 |
| `JdbcChangeHistory.find` / `changesOf` no desfazer (o conflito) | 1 / 1 | 1 / 1 |
| Tempo dos `*FlowTest` (soma do Surefire) | 142,8 s | 151,9 s (com o `UndoBatchFlowTest` novo, ~5 s) |

**Por que parou** (resolvido pela decisão acima). O "Pronto quando" pede `POST /api/history/{id}/undo` com **zero** achados, e o próprio contrato o
impede: o sensor conta o mesmo SQL normalizado duas vezes na requisição, e o "Decidido" manda ler o "depois" numa
leitura em lote por tipo depois dos `restore`, com o mesmo SQL do "antes" (`… WHERE t.id IN (?…)`, e a carga dos
lançamentos que toda leitura de transações faz). Além disso, o `saveAll` relê o que gravou com o mesmo SQL, o
`save` de conta, favorecido e regra relê pelo id um por gravação, e o fechamento da alteração (classificação, abertura)
lê transações de novo: tudo isso o plano põe na etapa 5 (Handoffs das etapas 1 e 2). O que sobra no desfazer é desse
tipo (os 50 da tabela).

**Pegadinhas.**
- O sensor normaliza `IN (?…)`: o lote antes e o lote depois do mesmo tipo contam como N+1 entre si.
- O "antes" de um tipo restaurado depois de outro do mesmo tipo (juntar com uma marca de revisão no meio) tem de ser
  relido; o `UndoChangeSetUseCase` o faz por trecho.
- As linhas de `JdbcPayeeRepository.load` subiram (12 → 14): as leituras por id viraram lote, e o lote antes, as conferências do
  `restore` e o lote depois contam entre si. As de `JdbcChangeHistory` que sobram no conflito são de
  alterações diferentes do encadeamento (o mapa só tira a releitura da mesma).
- `history` não tem invariante do jqwik (`node tools/invariantes.mjs history`); o `UndoPropertyTest` é de `boot`.

**Pendências.**
- O "Pronto quando" desta etapa → resolvida (`/seguir A` na issue: lido como "sem as leituras um por um"; o resto
  na etapa 5).
- O `save` de conta, favorecido e regra relendo pelo id a cada gravação no refazer → etapa 5 deste plano (já
  anotado no Handoff da etapa 1).
- A carga das transações e dos lançamentos repetida entre o antes, a gravação e o depois → etapa 5 deste plano.
- `JdbcReviewMarkRepository.findByTransactions` sem pedaços: o desfazer agora lê todas as marcas da alteração numa
  consulta, e o `IN` passaria do teto do SQLite numa alteração enorme → resolvida aqui (`Chunks.of`, em ordem de id).
- `JdbcBalanceAssertionRepository.findByAccounts` sem pedaços → descartada (o `IN` é de contas apagadas numa
  alteração, dezenas no máximo; o `Chunks` é de `classification`, que `ledger` não alcança).
- Desfazer que devolve a uma conta um nome que outra, criada na mesma alteração, tomou é recusado (`TrackedAccounts.restore`
  grava antes de apagar; já era assim antes desta etapa) → #597.
- O refazer do cadastro no `UndoBatchFlowTest` não distingue a leitura de agora um por um da releitura do `save`
  (o filtro `SAVE_REREAD` cobre as duas) → etapa 5 deste plano (sem a releitura do `save`, o filtro sai e o teste
  passa a pegar as duas).

## 4. Sincronização em lote

**Revisar:** não — otimização interna da sincronização; o resultado de conciliação, registros de origem e âncoras não muda.

### Objetivo
Eliminar as releituras e N+1 da sincronização (`POST /api/connections/{id}/sync`): leitura repetida de conta, conta
`SUSPENSE`, conexão e registros de origem, e gravação de transações uma a uma dentro do laço de conciliação.

### Onde mexe
- `back/src/main/java/dev/financas/ledger/application/transaction/SourceFactsUseCase.java`: adicionar método em lote
  (para a sincronização de uma conta) que recebe os novos fatos, revisões e remoções, lê `Account` e `SUSPENSE` uma única
  vez, lê as transações revisadas/removidas em lote (com `IN` por `entryId`), e grava tudo numa única chamada
  `transactions.saveAll(...)` (preservando os métodos unitários `arrive`/`revise`/`remove` para chamadores avulsos).
- `back/src/main/java/dev/financas/ledger/application/transaction/TransactionRepository.java` e
  `back/src/main/java/dev/financas/ledger/infra/transaction/JdbcTransactionRepository.java` (e
  `RecordingTransactionRepository.java`): se necessário, método `findByEntryIds(Collection<Long> entryIds)` com `IN`.
- `back/src/main/java/dev/financas/sources/application/record/SourceRecordRepository.java` e
  `back/src/main/java/dev/financas/sources/infra/record/JdbcSourceRecordRepository.java`: método em lote `saveAll(...)`
  que busca os registros existentes por chave/digest em lote (em vez de um `SELECT * FROM source_record WHERE ...` por
  registro).
- `back/src/main/java/dev/financas/sources/application/sync/SyncApplier.java`:
  - usar a gravação em lote de fatos e de registros de origem em `reconcileAccount`;
  - evitar reler `Connection` / `source_account` e `findNameCandidates` repetidas vezes no mesmo `applyInChangeSet`.

### Comportamentos
- Todos os testes de sincronização (`UndoAfterSyncFlowTest`, `ScaleFlowTest`, `ScaleManyFlowTest` e demais `*Sync*Test`)
  continuam verdes.
- `POST /api/connections/{id}/sync` não faz mais N+1 de `JdbcTransactionRepository.load`, `JdbcAccountRepository.findById`,
  `JdbcAccountRepository.findSystem` nem `JdbcSourceRecordRepository.save`.

### Decidido
- A ordem determinística das transações criadas (`Comparator.comparing(SourceTransaction::date).thenComparing(SourceTransaction::externalId)`)
  e o vínculo de cada `SourceRecord` ao `entryId` gerado continuam idênticos.
- A contagem no `Tally` e o resumo da alteração `SYNC` não mudam.

### Parar se
- A busca em lote de `source_record` precisar de índice novo que o sensor do plano reprove sem migração prevista — nesse
  caso, criar a migração Flyway nova em `back/src/main/resources/db/cofre` com o índice (como previsto no ADR-0052) ou
  parar se houver dúvida de modelagem.

### Pronto quando
- `cd back && mvn -B test -Dskip.installnodenpm -Dskip.npm` verde.
- No `back/target/sensores/resumo.md`, `POST /api/connections/{id}/sync` sai com zero achados (PR cola antes/depois e o
  tempo dos `*FlowTest`).
- `node tools/verificar.mjs` verde.

### Handoff

**Parada e decisão** (na issue): o "Pronto quando" pede `POST /api/connections/{id}/sync` com zero achados, e o que
sobra na sincronização é do mesmo tipo que parou a etapa 3 (a carga das transações e dos lançamentos repetida entre a
conciliação, a gravação e o fim da alteração, e a âncora refazendo a abertura que o fim da alteração refaz de novo). O
usuário respondeu `/seguir A`: a etapa entra como está, com o "Pronto quando" lido como "sem os N+1 por transação da
sincronização", e o resto (âncora, cargas repetidas, `findByFact`) é zerado na etapa 5 → etapa 5 deste plano.

**Feito.**
- `SourceFactsUseCase.applyAll(accountId, arrivals, revisions, removals)`: a conta e "A classificar" lidas uma vez, as
  transações revisadas e removidas numa leitura só (`TransactionRepository.findByEntryIds`, que passou ao port, sem
  repetir a transação que cai em dois pedaços), duas revisões na mesma transação (os fatos de uma junção) somadas, e
  tudo num `saveAll`. Os `arrive`/`revise`/`remove` avulsos ficam.
- `SyncApplier.reconcileAccount`: junta as chegadas, revisões e remoções do plano da conciliação numa chamada do
  `applyAll`; os registros de origem vão depois, num `SourceRecordRepository.saveAll` (só `INSERT … ON CONFLICT DO
  NOTHING`, sem reler: ninguém usa o id do registro de transação), na mesma ordem de antes (os sem tradução, e os
  vínculos na ordem da conciliação). A ordem das transações criadas e o `Tally` não mudam (Decidido).
- A janela (`LinkedFacts.oldestOpenPending`) virou uma consulta só (`SourceRecordRepository.oldestOpenPending`, junção de
  `source_record` com `entry`), sem carregar os vínculos e as transações da conta que a conciliação carrega de novo.
- `JdbcConnectionRepository.save` devolve a conexão com o id, sem reler (os vínculos só são incluídos e nenhum caminho
  muda um; quem grava é a sincronização, sob a trava, ou a conexão nova). O `SourcesPersistenceTest` confere o vínculo
  no banco.
- A conta nova confere os nomes das 5 primeiras tentativas numa leitura (`AccountNames.tries`, com teste;
  `AccountRepository.findNameCandidates(Collection)` passou ao port), comparados como o Livro grava (`normalizeName`).
- `ForgetReviewOnChangeSetClose`: as pendentes saem do último depois de cada transação na alteração (todas as escritas
  de transação fora do desfazer passam pelo `RecordingTransactionRepository`, e o desfazer não entra aqui) e as marcas
  numa leitura (`ReviewMarkRepository.deleteAll`, com o antes em lote no `RecordingReviewMarkRepository`); antes, um
  `findById` e um `findByTransaction` por transação mudada, em toda alteração.
- Teste novo `SyncBatchFlowTest`: a primeira sincronização (conta nova), uma que remove três fatos (dois numa transação
  juntada) e uma que os traz de volta, sem leitura um por um (registro, conexão, mapa, vínculos, transação por
  lançamento ou por id, marca, nome) e com "system_code" no máximo 3 vezes. Reprova o código de antes.

**Medido** (`mvn -B install -Dskip.installnodenpm -Dskip.npm`, `back/target/sensores/resumo.md`; linhas / vezes):

| | antes (`9d1fb9d`) | depois |
|---|---|---|
| Achados de comando repetido | 482 | 424 |
| `POST /api/connections/{id}/sync` | 59 / 1271 | 25 / 108 |
| `JdbcSourceRecordRepository.save` | 7 / 157 | 0 |
| `JdbcTransactionRepository.load` por id (`t.id = ?`) | 4 / 117 | 0 |
| `JdbcReviewMarkRepository.findByTransaction` | 3 / 71 | 0 |
| `JdbcAccountRepository.findSystem` | 4 / 137 | 1 / 3 |
| `JdbcAccountRepository.findById` | 6 / 150 | 3 / 10 |
| `JdbcTransactionRepository.removeEntriesThatLeft` | 4 / 134 | 2 / 5 |
| `JdbcConnectionRepository`, `findLinked`, `findNameCandidates` | 6 / 14 | 0 |
| Tempo dos `*FlowTest` (soma do Surefire) | 146,0 s | 144,9 s (com o `SyncBatchFlowTest` novo) |

**O que sobra na sincronização** (as 25 linhas):
- a âncora: `AnchorsUseCase.record` refaz a abertura e lista as âncoras (relendo a conta e as transações dela), e o
  fim da alteração refaz a abertura de novo (âncoras, abertura, candidatas, saldos, primeiro dia, "Saldo inicial") →
  etapa 5 deste plano (já anotado no Handoff da etapa 2);
- a carga das transações e dos lançamentos repetida entre a conciliação (`findByAccount`), o `applyAll`, a gravação, a
  classificação e a abertura (o `IN (?…)` normalizado conta como N+1 entre cargas) → etapa 5 deste plano;
- a saída de cada devolução procurada uma a uma no fim da alteração (`Reclassifier.classifyArrived` →
  `findByFact`, 12 vezes nas fixtures) → etapa 5 deste plano.

**Pegadinhas.**
- Uma conexão com mais de uma conta corrente acompanhada concilia uma conta por vez: o `applyAll`, a conta e
  "A classificar" se repetem entre as contas. As fixtures têm uma só; o plano pede o lote "para a sincronização de uma
  conta".
- O `ReviewMarkRepository.deleteAll` ainda apaga uma linha por `DELETE` (escrita, fora do ADR-0052).

**Code review** (`/code-review` sobre `origin/entrega/565-comando-repetido...HEAD`): o nome com espaços repetidos
parecendo livre na conta nova (já era assim) → resolvida aqui (`normalizeName`); a chave do nome duplicada no
`SyncApplier` → resolvida aqui (`AccountNames.key`); `findByEntryIds` devolvendo a mesma transação duas vezes →
resolvida aqui; o `save` da conexão sem reler e o pendente tirado do último depois no `ForgetReviewOnChangeSetClose` →
descartadas (nenhum caminho muda um vínculo, e toda escrita de transação fora do desfazer passa pelo repositório que
anota, acima); o `DELETE` uma a uma das marcas → descartada (escrita, fora do ADR-0052).

## 5. A peça das leituras da transação e o ADR

**Revisar:** não — peça interna de persistência; nenhum comportamento visível muda, e o histórico do ADR-0016 continua
com o antes e o depois do banco.

**Decisão da parada** (`/seguir A` na issue, 2026-12-08): zerar os 425 achados que sobravam depois da etapa 4 pedia um
redesenho estrutural (o "Parar se" da antiga etapa 5, "Zerar as rotas e eventos restantes"). Quase todos eram a mesma
leitura feita por camadas diferentes da mesma requisição, e o antes e o depois lidos do banco com o mesmo SQL já eram
achado por definição. Ficou decidido: um contexto de leitura por transação do banco nos repositórios Jdbc (o que já
foi lido e não mudou na mesma transação não se relê; toda gravação esquece o tipo gravado), com ADR novo; a antiga
etapa 5 vira as etapas 5 a 8 abaixo, e a antiga 6 vira a 9, sem outra mudança. O que os Handoffs das etapas 1 a 4
mandam "para a etapa 5" está nas etapas 6 a 8, pela área.

### Objetivo
Criar a peça que guarda o que a transação do banco já leu, registrar a decisão num ADR e provar a peça numa leitura
real (as contas de sistema), sem ainda adotá-la nas outras áreas.

### Onde mexe
- `back/src/main/java/dev/financas/history/application/TransactionReads.java` (novo): o port, com `read(tipo, chave,
  leitura)`, `wrote(tipo)` e o `NONE` (sem memória, para os testes de repositório sem Spring).
- `back/src/main/java/dev/financas/history/infra/SpringTransactionReads.java` (novo): o mapa preso à transação do
  Spring como recurso, solto no fim (confirmada ou desfeita), suspenso e devolvido no `REQUIRES_NEW`.
- `back/src/main/java/dev/financas/ledger/infra/account/JdbcAccountRepository.java`: `findSystem` e
  `findSystemAccounts` saem de uma leitura das contas de sistema por transação; `save` e `delete` esquecem as contas.
- `docs/adr/0053-leituras-da-transacao-do-banco.md` (novo) e o índice `docs/adr/README.md`.
- Testes: `SpringTransactionReadsTest` (novo) e `JdbcAccountRepositoryTest`; `TestDatabase.observedDataSourceIn`.

### Comportamentos
- Na mesma transação, a mesma leitura (tipo e chave) vai ao banco uma vez; uma gravação do tipo a esquece; outro tipo
  não é esquecido.
- Fora de uma transação, toda leitura vai ao banco; depois que a transação termina (confirmada ou desfeita), nada fica.
- Uma transação nova dentro de outra (`REQUIRES_NEW`) começa vazia e, ao terminar, a de fora volta com o que tinha.
- As contas de sistema são lidas uma vez por transação, e de novo depois de uma conta gravada.

### Decidido
- O port fica em `history.application` (o único contexto que todos podem usar, ArchUnit) e a implementação em
  `history.infra`; os repositórios recebem o port no construtor, com um construtor sem ele (`NONE`) para os testes.
- Não é cache entre requisições: sem transação de verdade, nada se guarda (ADR-0053, item 2).
- Só o repositório que grava o tipo lê o tipo pela peça, e chama `wrote` em toda gravação dele (ADR-0053, item 3).
- Sem lista de exceções no sensor.

### Parar se
- A peça não funcionar com a transação do Spring do app (as leituras não ficarem presas a ela, ou ficarem depois dela).
- Algum teste existente mudar de resultado com as contas de sistema lidas pela peça.

### Pronto quando
- `cd back && mvn -B install -Dskip.installnodenpm -Dskip.npm` verde.
- `SpringTransactionReadsTest` e o teste novo do `JdbcAccountRepositoryTest` provam os comportamentos acima.
- O total de achados de comando repetido do `back/target/sensores/resumo.md` não sobe, e as linhas de
  `JdbcAccountRepository.findSystem` e `findSystemAccounts` caem; o PR cola o antes e o depois e o tempo dos
  `*FlowTest`.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- `TransactionReads` (port em `history.application`, com o `NONE` sem memória) e `SpringTransactionReads` (em
  `history.infra`): o mapa por tipo e chave preso à transação do Spring como recurso, solto no fim (confirmada ou
  desfeita); no `REQUIRES_NEW`, a de dentro começa vazia, a de fora volta com o que tinha, e uma gravação na de dentro
  esquece o tipo também na de fora. Fora de transação de verdade, nada se guarda.
- `JdbcAccountRepository`: `findSystem` e `findSystemAccounts` saem de uma leitura de todas as contas de sistema por
  transação (`systemAccounts()`); `save` e `delete` esquecem as contas (`wrote("account")`). Nenhuma outra classe
  escreve na tabela `account` (conferido por grep). Construtor sem o port para os testes de repositório.
- ADR-0053 (novo), o índice dos ADRs e o Status do ADR-0016; o plano com a antiga etapa 5 dividida nas etapas 5 a 8 e a
  antiga 6 como 9.
- Testes: `SpringTransactionReadsTest` (novo: mesma leitura, gravação esquecendo só o tipo, sem transação, depois da
  confirmada e da desfeita, `REQUIRES_NEW` nos dois sentidos, leitura dentro de outra leitura);
  `JdbcAccountRepositoryTest.theSystemAccountsAreReadOnceATransactionUntilAnAccountIsSavedOrDeleted` (novo);
  `TestDatabase.observedDataSourceIn`.

**Medido** (`mvn -B install -Dskip.installnodenpm -Dskip.npm`, `back/target/sensores/resumo.md`):

| | antes (`91ec28d`) | depois |
|---|---|---|
| Achados de comando repetido | 425 | 405 |
| Linhas das contas de sistema (`findSystem`, `findSystemAccounts`, agora `systemAccounts`) | 28 | 8 |
| Leituras das contas de sistema numa sincronização (`SyncBatchFlowTest`) | até 3 | 1 |
| Plano, Escala, Leitura completa | 0 / 0 / 0 | 0 / 0 / 0 |
| Tempo dos `*FlowTest` (soma do Surefire) | 149,9 s | 155,2 s |

O tempo varia entre execuções na mesma máquina (as etapas anteriores mediram de 144,9 s a 158,8 s); nada nesta etapa
lê mais.

**Pegadinhas.**
- As 8 linhas que sobram das contas de sistema são de rotas que leem **sem transação** (`GET /api/payees`,
  `GET /api/rules`, as prévias de regra e de correção) ou que leem antes da transação do caso de uso abrir (a revisão,
  a correção): a peça não guarda nada fora de uma transação de verdade. A correção é abrir a transação (só de leitura,
  se for leitura) no caso de uso, ou passar adiante (ADR-0053, Consequências).
- O sensor nomeia o site pela lambda (`JdbcAccountRepository.lambda$systemAccounts$0`): ao procurar no `resumo.md`,
  procure por `systemAccounts`.
- O `UndoBatchFlowTest` e o `SyncBatchFlowTest` procuravam `system_code = ?`, que não existe mais: os dois procuram
  `system_code IN` agora, e o da sincronização aperta o limite de 3 para 1.
- Para adotar a peça num tipo, conferir antes que só o repositório dele escreve na tabela (o `review_mark` apagado em
  cascata com a transação, por exemplo, não passaria pelo `wrote`).

**Pendências.**
- As contas de sistema lidas fora da transação ou antes dela (as 8 linhas) → etapas 6 (revisão, correção) e 8
  (leituras) deste plano.
- O `PROPAGATION_NESTED` (ponto de salvamento desfeito) não devolve o mapa ao que era → descartada (o Cofre não usa
  `NESTED`; anotado no Javadoc do `SpringTransactionReads`).
- O contrato das etapas 6 a 9 que o `piloto.yml` lê da `main` (o portão confere o `Revisar` pelo plano da `main`, que
  ainda tem as etapas 1 a 6 antigas): sem o plano novo na `main`, o portão das etapas 7 a 9 não acha o contrato e
  espera o usuário → #601.

**Code review** (`/code-review` sobre `origin/entrega/565-comando-repetido...HEAD`): os testes do desfazer e da
sincronização procurando o SQL antigo das contas de sistema → resolvida aqui; a gravação num `REQUIRES_NEW` sem
esquecer o tipo na de fora → resolvida aqui (e teste); o `delete` sem teste do `wrote` → resolvida aqui; os comentários
que mandavam o resto "para a etapa 5" → resolvida aqui (etapas 6 e 7); as contas de sistema inteiras lidas fora de
transação para devolver uma → descartada (são 7 linhas fixas, e Escala e Leitura completa seguem em zero).

## 6. Transações e classificação sem reler na transação

**Revisar:** não — adoção da peça do ADR-0053; nenhum comportamento visível muda.

### Objetivo
Zerar os achados de comando repetido das cargas de transações e da classificação nas gravações: a transação lida pelo
caso de uso, pelo `Recording*` (o antes), pelo `saveAll` (o depois) e pelo fechamento da alteração; a consulta dos
lançamentos repetida em toda carga; e o classificador remontado pelo caso de uso e pelo fechamento.

### Onde mexe
- `back/src/main/java/dev/financas/ledger/infra/transaction/JdbcTransactionRepository.java` (`load`, `findById`,
  `findByIds`, `findByFact`, `findByEntryIds`, a releitura do `saveAll`): pela peça, por id; toda gravação de transação
  esquece as transações. A carga dos lançamentos numa consulta só por carga (com junção, se preciso).
- `back/src/main/java/dev/financas/classification/infra/rule/JdbcCandidateRuleRepository.java` e o que o classificador
  lê (`classification/application/...`, o `Reclassifier`, o `ReviewUseCase.decide` com o `reapply()`): o que o caso de
  uso e o fechamento leem para montar o classificador sai da peça.
- Rotas: `POST /api/transactions/{id}/correction`, `POST /api/review/{id}` (e `/edit`), `POST /api/history/{id}/undo`,
  `POST /api/connections/{id}/sync`, `POST /api/transactions` e as de transação (`/split-bill`, `/join`, `/separate`,
  `/classify`, `/split`, `PATCH /api/transactions/{id}`), conferidas no `resumo.md` ao começar.

### Comportamentos
- Nenhuma resposta da API muda; o histórico e o desfazer continuam iguais (ADR-0016, como o ADR-0053 item 4 o precisa).
- As rotas acima não têm achado de comando repetido de transação, lançamento ou classificador.

### Decidido
- A peça do ADR-0053, sem cache entre requisições e sem lista de exceções.
- O antes e o depois do histórico continuam vindo do banco: a primeira leitura na transação e a releitura depois da
  gravação (que esqueceu o tipo).

### Parar se
- Alguma escrita na tabela de transações ou de lançamentos acontecer fora do `JdbcTransactionRepository` (cascata do
  banco, SQL de outro repositório, o desfazer) sem jeito de esquecer o tipo nela.
- Um achado das rotas acima exigir mudança de comportamento visível.

### Pronto quando
- `cd back && mvn -B install -Dskip.installnodenpm -Dskip.npm` verde.
- O `resumo.md` sem achado de `JdbcTransactionRepository` nem do classificador nas rotas acima; o PR cola o antes e o
  depois e o tempo dos `*FlowTest`.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- `JdbcTransactionRepository` pela peça (ADR-0053): as transações por id no tipo `transaction`, esquecidas só nas
  gravadas e apagadas (`TransactionReads.wrote(tipo, chaves)`, nova); as consultas e as somas no tipo
  `transaction-query`, esquecidas inteiras em toda gravação; o `saveAll` confere antes de gravar com o estado que a
  transação do banco já leu (sem `exists`, `requireNoEntryFromOutside` e `removeEntriesThatLeft` em laço) e relê o
  gravado e o apagado numa consulta só. De quem passa por todas (`findBatch`, `findPendingBatch`), só o lote de agora
  fica para as leituras pelo id (o "antes" do histórico e a gravação do lote saem dele), e o seguinte esquece o anterior;
  o `findAll` não fica.
- `findByFacts` (as saídas das devoluções numa procura só) e `openingBalancesAmong` (juntar, correção e edição da
  revisão lendo as transações numa consulta).
- Regras candidatas pela peça, por favorecido e por sujeito (`JdbcCandidateRuleRepository.ofPayees`/`ofSubjects`), no
  tipo `rule`, que o `JdbcRuleRepository` (o único que grava a tabela) esquece em toda gravação.
- Correção, revisão e edição da revisão devolvem a resolução lida na mesma transação (`Corrected.resolution`), sem a
  segunda leitura do controller; a resposta da API não muda.
- O sensor de comando repetido recomeça a contagem a cada gravação da tabela lida (resposta A da parada; emenda no
  ADR-0052, nota no ADR-0053) e rotula o N+1 por trecho.
- Testes: `TransactionReadsInTransactionTest` (gravação esquecendo só o que toca; só o último lote guardado),
  `CandidateRulesInTransactionTest`, `SpringTransactionReadsTest` (`readAll` e `wrote` por chave),
  `JdbcTransactionRepositoryTest` (`findByFacts`, `openingBalancesAmong`), `RepeatedStatementSensorTest` e `SqlTest`.

**Medido** (`mvn -B install -Dskip.installnodenpm -Dskip.npm`, `back/target/sensores/resumo.md`):

| | antes (entrega, `0277978`) | depois |
|---|---|---|
| Achados de comando repetido | 405 | 209 |
| Linhas de `JdbcTransactionRepository` nas rotas da etapa | 110 | 0 |
| Linhas do classificador (`JdbcCandidateRuleRepository`) nas rotas da etapa | 29 | 8 |
| Plano, Escala, Leitura completa | 0 / 0 / 0 | 0 / 0 / 0 |
| Tempo dos `*FlowTest` (soma do Surefire) | 160,6 s | 162,8 s |
| Testes do back | 1527 | 1542 |

**Decisões.**
- Parada 1 (`/seguir A`): o sensor recomeça a contagem na gravação da tabela lida, em vez de lista de exceções.
- Parada 2 (`/seguir A`): o "Pronto quando" lido como "sem achado de `JdbcTransactionRepository` nas rotas da etapa e
  sem releitura do classificador"; as 8 linhas de N+1 das candidatas depois de uma mudança no cadastro vão para a
  etapa 7.

**Pegadinhas.**
- Guardar os lotes inteiros faria a transação de quem passa pelo livro todo (edição de regra no escopo "regra", o
  fechamento com o cadastro mudado) segurar o livro inteiro: por isso só o lote de agora fica. Sem guardar nenhum, o
  "antes" do histórico relê o lote que acabou de vir (2 linhas N+1 em `POST /api/review/{id}` e na correção).
- O sensor lê as tabelas pelo texto do SQL: a tabela apagada em cascata e a que vem depois de vírgula no `FROM` não
  recomeçam a contagem (anotado no ADR-0052); nenhuma leitura das rotas cai nisso hoje.

**Pendências.**
- As 8 linhas de N+1 de `JdbcCandidateRuleRepository` (`POST /api/review/{id}` 5, a correção 2, o desfazer 1): o
  classificador montado de novo para sujeitos novos depois de uma mudança no cadastro → etapa 7 deste plano (resposta A
  da parada).
- As contas de sistema lidas fora de transação (Handoff da etapa 5) → etapas 7 e 8 deste plano.
- Os achados de `JdbcTransactionRepository` em `POST /api/orders/{transactionId}/search` e nos `eventos-pedidos` →
  etapa 8 deste plano (leituras e eventos).

**Code review** (`/code-review` sobre `origin/entrega/565-comando-repetido...HEAD`): os lotes guardados até o fim da
transação (o livro inteiro na memória) → resolvida aqui (só o lote de agora; teste); o N+1 rotulado entre trechos
diferentes → resolvida aqui (teste); a cascata e o `FROM a, b` fora das tabelas que o sensor vê → resolvida aqui (anotado
no ADR-0052, sem leitura das rotas que caia nisso).

## 7. Favorecidos, regras e contas sem reler na transação

**Revisar:** não — adoção da peça do ADR-0053; nenhum comportamento visível muda.

### Objetivo
Zerar os achados de comando repetido de favorecidos, regras, contas, empresas e âncoras nas gravações: o `findById`
depois do `save`, o favorecido e as contas relidos pelo classificador e pelo fechamento, a âncora refazendo a abertura.

### Onde mexe
- `back/src/main/java/dev/financas/classification/infra/payee/JdbcPayeeRepository.java` (`load`),
  `classification/infra/rule/JdbcRuleRepository.java`, `ledger/infra/account/JdbcAccountRepository.java` (`findById`,
  `findByIds`), `classification/infra/company/` (`findByCnpjs`) e `ledger/infra/balance/JdbcBalanceAssertionRepository.java`:
  pela peça, cada um esquecendo o seu tipo em toda gravação.
- `ledger/application/balance/AnchorsUseCase.java` e `OpeningBalances`: a abertura refeita uma vez por requisição.
- Rotas: `POST /api/payees` (e `/merge`, `/standardize`, `/separate`, `PUT /api/payees/{id}`), `POST /api/rules` (e
  `PUT`, `DELETE`, `/order`, `/move`), `POST /api/accounts/{id}/anchors`, `/close`, `/move`, `PATCH /api/accounts/{id}`,
  e o que sobrar delas nas rotas da etapa 6.

### Comportamentos
- Nenhuma resposta da API muda; o histórico e o desfazer continuam iguais.
- As rotas acima não têm achado de comando repetido.

### Decidido
- A peça do ADR-0053, sem cache entre requisições e sem lista de exceções.
- `GET /api/payees` não muda aqui (etapa 8; o modelo de leitura dedicado é a #574).
- Decisão da parada (`/seguir A` na issue, 2026-12-08): o N+1 do sensor só conta entre leituras que saem do mesmo
  ponto do código (a mesma pilha, como num laço); a releitura da mesma chave conta sempre (emenda ao ADR-0052, item 1;
  nota no ADR-0053). Os laços que sobram nas rotas desta etapa se corrigem no código.

### Parar se
- Alguma escrita nessas tabelas acontecer fora do repositório do tipo sem jeito de esquecer o tipo nela.
- Um achado das rotas acima exigir mudança de comportamento visível.

### Pronto quando
- `cd back && mvn -B install -Dskip.installnodenpm -Dskip.npm` verde.
- O `resumo.md` sem achado nas rotas acima; o PR cola o antes e o depois e o tempo dos `*FlowTest`.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- Favorecidos (pelo id e pelo dono do identificador), regras (pelo id e por favorecido, a mesma chave das candidatas),
  contas pelo id, empresas pelo CNPJ e âncoras por conta pela peça do ADR-0053, cada repositório esquecendo o seu tipo
  em toda gravação; o classificador lê as regras citadas numa consulta (`JdbcPayeeRepository`, `JdbcRuleRepository`,
  `JdbcCandidateRuleRepository`, `JdbcAccountRepository`, `JdbcCompanyEntryRepository`,
  `JdbcBalanceAssertionRepository`, `Reclassifier`).
- O sensor de comando repetido (resposta A da parada): cada execução guarda a pilha do código do Cofre
  (`WorkUnit.Execution.stack`, o `JdbcObserver`), e o N+1 é por pilha; a releitura, como antes. Emenda no ADR-0052
  (item 1 e Status), nota no ADR-0053, `docs/desenvolvimento.md`.
- Os laços que sobravam: a junção de favorecidos confere as contas das regras numa leitura
  (`EditPayeesUseCase.requireRulesServe`); a divisão lê as contas das partes numa leitura
  (`ClassifyTransactionUseCase.split`); o desfazer lê as contas de todas as regras que voltam antes do primeiro trecho
  de regras (`TrackedAggregate.prepare`, novo, padrão vazio; `TrackedRules.prepare`); o "Padronizar nomes" para no
  lote incompleto e grava só o apelido, sem a conferência das regras que relia o agrupamento das contrapartes a cada
  favorecido (`StandardizePayeeNamesUseCase`).
- As rotas de favorecido (`POST /api/payees`, `PUT /api/payees/{id}`, `/merge`, `/separate`) leem o "atualizado em" e
  as empresas do favorecido na mesma transação da edição (`EditPayeesUseCase.shown`), sem a segunda leitura das regras
  e das empresas no controller; a resposta não muda.
- Testes: `RepeatedStatementSensorTest` (o N+1 por ponto do código, a releitura de outro ponto),
  `RegistryEditsReadOnceFlowTest` (novo: criar e mostrar o favorecido, juntar, dividir e padronizar sem achado),
  `UndoBatchFlowTest` (refazer um cadastro com favorecido e regra alternados sem N+1 de contas),
  `RegistryReadsInTransactionTest`, `JdbcAccountRepositoryTest` e `JdbcBalanceAssertionRepositoryTest` (a peça).

**Medido** (`mvn -B install -Dskip.installnodenpm -Dskip.npm`, `back/target/sensores/resumo.md`):

| | antes (entrega, `b301c5a`) | só a peça (`a233da2`) | só o sensor novo | depois |
|---|---|---|---|---|
| Achados de comando repetido | 209 | 146 | 60 | 51 |
| Linhas dos repositórios da etapa nas rotas de gravação | 136 | 71 | 10 | 2 (as prévias, → etapa 8) |
| Plano, Escala, Leitura completa | 0 / 0 / 0 | 0 / 0 / 0 | 0 / 0 / 0 | 0 / 0 / 0 |
| Testes do back | 1542 | 1547 | 1550 | 1555 |

Os repositórios da etapa são os de favorecido, regra, regra candidata, conta, empresa e âncora; as duas primeiras
colunas vêm da medição da parada. Nas rotas da etapa (favorecidos, regras, contas e o que sobrava delas nas da etapa 6)
não sobra achado. Tempo dos `*FlowTest` (soma do Surefire): 137,5 s nesta máquina; a etapa 6 anotou 162,8 s em outra.
Nada aqui lê mais: as leituras só caem.

**Decisões.**
- Parada (`/seguir A`): o N+1 por ponto do código, a releitura sempre (acima).
- A pilha inteira do código do Cofre é a chave do ponto (classe, método e linha de cada quadro), sem o suporte de
  teste: duas voltas do mesmo laço têm a mesma pilha; o caso de uso e o classificador, não.
- A edição e o que a tela mostra do favorecido numa transação: `EditPayeesUseCase.shown` recebe a edição como
  `Supplier` chamado pelo proxy (a transação de dentro entra na de fora), em vez de seis métodos novos.
- "Padronizar nomes" grava pelo repositório: só o apelido muda, os identificadores ficam, e a conferência das regras não
  tem o que achar (a mesma da edição do apelido, que já gravava direto).

**Pegadinhas.**
- O `prepare` do desfazer roda antes do **primeiro trecho do tipo**, não antes de tudo: um trecho de contas restaurado
  antes esquece as contas lidas (ADR-0053), e a leitura preparada se perderia.
- Nos testes do próprio sensor que usam o banco, a pilha sai vazia (o suporte de teste não conta) e tudo é "o mesmo
  ponto": os testes do N+1 por ponto montam as execuções à mão.
- O relatório mostra só o site (o primeiro quadro, quase sempre o repositório); para saber de onde um achado vem, a
  `stack` do `WorkUnit.Execution` tem a pilha inteira.

**Pendências.**
- `POST /api/review/{id}/edit`: a marca da revisão e a resolução relidas (o "antes" do histórico e a resposta) → etapa 8
  deste plano (o que sobra; os tipos não são desta etapa, e a marca é apagada em cascata com a transação, pegadinha da
  etapa 5).
- As prévias (`POST /api/rules/preview`, `POST /api/transactions/{id}/correction/preview`) relendo as contas de sistema
  fora de transação → etapa 8 deste plano (leituras, como o Handoff da etapa 5 mandou).
- `POST /api/orders/{transactionId}/search`, os eventos e as rotas de leitura → etapa 8 deste plano.
- `AnchorsUseCase` e `OpeningBalances` ("a abertura refeita uma vez por requisição", no "Onde mexe") → descartada (sem
  mudança nos dois): as âncoras lidas por conta pela peça (`JdbcBalanceAssertionRepository`) bastaram, e o `resumo.md`
  não tem achado de `balance_assertion` nem das rotas `/anchors`, `/close`, `/move` e `PATCH /api/accounts/{id}`; o que
  sobra de âncora está nas rotas de leitura (`GET /api/month`, `/overview`, `/net-worth`) → etapa 8.

**Verificado:** `cd back && mvn -B install -Dskip.installnodenpm -Dskip.npm` verde (1555 testes), `node tools/verificar.mjs`
("nada a apontar") e `node --test tools/*.test.mjs` (478 passam). O "Padronizar nomes" segue com os testes de
`PayeesFlowTest` verdes (a prévia e o resultado não mudam).

**Code review** (`/code-review` sobre `origin/entrega/565-comando-repetido...HEAD`): o N+1 por ramos diferentes a cada
volta, que o sensor novo não vê → resolvida aqui (anotado no ADR-0052, o preço da regra decidida na parada); o
"Padronizar nomes" sem a conferência das regras → descartada (só o apelido muda, e a conferência por favorecido era ela
mesma o laço que relia o agrupamento, as regras e as contas); o `prepare` sem transação → resolvida aqui (Javadoc: só
vale na transação do desfazer, que é a única que o chama); as âncoras de muitas contas num `IN` só → resolvida aqui (em
pedaços de 400, como as contas).

## 8. Leituras e eventos sem comando repetido

**Revisar:** não — limpeza interna das releituras e N+1 restantes; nenhum comportamento visível muda.

### Objetivo
Zerar o que sobra da seção "Comando repetido" do `back/target/sensores/resumo.md`: as rotas de leitura com releitura
residual e os eventos em segundo plano.

### Onde mexe
- Eventos e busca de pedidos: `eventos-pedidos`, `POST /api/orders/{transactionId}/search` e `eventos-cnpj`
  (`JdbcOrderSearchRepository.findByTransactionId` / `findFoundByMessageId` e ouvintes de evento).
- Rotas de leitura com releitura residual: `GET /api/payees`, `GET /api/receivables`, `GET /api/net-worth`,
  `GET /api/review`, `GET /api/overview`, `GET /api/rules`, `GET /api/history`, `GET /api/month/{period}`,
  `GET /api/accounts`, `GET /api/connections`, `GET /api/recurring`, `GET /api/health` (ler uma vez e passar adiante,
  ou uma transação só de leitura no caso de uso para a peça valer, ADR-0053; sem redesenhar o modelo de leitura de
  Favorecidos da #574).
- O que ainda sobrar no `resumo.md` depois das etapas 6 e 7.

### Comportamentos
- Todos os testes existentes continuam verdes, sem mudança de resposta da API nem de comportamento visível.
- A seção "Comando repetido" do `back/target/sensores/resumo.md` sai **completamente vazia** ("Nenhum achado") ao rodar a
  suíte inteira de testes do back.

### Decidido
- Corrigir na origem ("leia uma vez e passe adiante", "uma consulta só, com `IN` ou junção", ou a peça do ADR-0053
  dentro de uma transação), nunca com cache entre requisições nem lista de exceções no sensor.
- `GET /api/payees` só elimina releituras/N+1 dentro da implementação atual; o modelo de leitura dedicado continua na
  #574.

### Parar se
- Algum achado restante exigir mudança de comportamento visível, quebra de contrato da API ou o modelo de leitura da
  #574.
- Algum laço legítimo de paginação em lotes (com mais de 500 registros reais em teste) for acusado como N+1 pelo
  `RepeatedStatementSensor` sem jeito limpo de distinguir sem exceção arbitrária.

### Pronto quando
- `cd back && mvn -B test -Dskip.installnodenpm -Dskip.npm` verde.
- `back/target/sensores/resumo.md` tem **zero achados** na seção "Comando repetido" (e continua zerado nas outras três).
- O PR cola o `resumo.md` e o tempo dos `*FlowTest` antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.**
- Saldos das rotas de leitura em lote: `TransactionRepository.balancesOf` (os pares conta e dia numa consulta por
  pedaço), `firstPostedOnOf`, `lastPostedOnOf` e `accountsWithEntries` no port; o `CoverageReader` monta a cobertura de
  todas as contas com as âncoras, os saldos e os primeiros dias numa leitura cada (`of(List<Account>)`), e o patrimônio
  (`GetAccountActivityUseCase.netWorth`) e o "A receber" (`GetReceivablesUseCase`) leem os saldos de todas as contas de
  uma vez. Zera `GET /api/net-worth`, `/overview`, `/month/{period}` e `/receivables`.
- Transação só de leitura nos casos de uso que só leem, para a peça do ADR-0053 valer neles: a lista de favorecidos
  (`ListPayeesUseCase.execute`), a de regras e as prévias de regra (`EditRulesUseCase.page`, `preview`,
  `previewDelete`), a prévia da correção (`CorrectTransactionUseCase.preview`), a Revisar (`ReviewUseCase.month`) e as
  sugestões (`SuggestionsUseCase.forTransaction`). A lista de favorecidos monta as regras dos favorecidos e as gerais
  numa chamada só (o uso das regras lido uma vez).
- A resolução (`JdbcResolutionRepository.find`) e a marca da revisão (`JdbcReviewMarkRepository.findByTransaction`) de
  uma transação pela peça, cada uma esquecida na gravação; das resoluções em lote (`findByTransactions`), só o último
  lote fica, como nas transações (a atualização das resoluções passa pelo livro inteiro numa transação), e as marcas em
  lote vão sempre ao banco; a resolução, que some em cascata com a transação, no tipo `TransactionReads.GONE_WITH_TRANSACTION`,
  que o `JdbcTransactionRepository` esquece nos ids que apaga (nota no ADR-0053). Zera `POST /api/review/{id}/edit`.
- Pedidos do email: a busca de novo passa a transação já lida (`SearchOrderUseCase.execute(Transaction, …)`) e pergunta
  "já achou?" sem ler o resultado (`OrderSearchRepository.isFound`); a busca de um período passa as transações do
  período e acha as já buscadas numa consulta (`executeAll`, `searchedAmong`); o desempate lê as datas e os resultados
  das outras numa leitura cada (`findByIds`, `findByTransactionIds`). Zera `eventos-pedidos` e
  `POST /api/orders/{transactionId}/search`.
- `GET /api/history`: a alteração mais nova numa consulta própria (`ChangeHistory.newest`), sem pedir a primeira página
  de novo. `GET /api/connections`: os vínculos de todas as conexões numa consulta (`JdbcConnectionRepository.withLinks`).
  `GET /api/health`: a versão do banco numa consulta à tabela do Flyway, em vez do `Flyway.info()`, que lia o catálogo do
  SQLite duas vezes.
- Testes: `ResolutionAndMarkReadsInTransactionTest` (novo: a resolução e a marca lidas uma vez, esquecidas na gravação,
  só o último lote de resoluções guardado, e a resolução esquecida com a transação apagada), `JdbcTransactionRepositoryTest` (os saldos e os dias de várias contas
  iguais aos de uma), `JdbcChangeHistoryTest` (`newest`), `OrderEventFlowTest` (o pedido disputado: a primeira vira
  ambígua pelo desempate).

**Medido** (`mvn -B install -Dskip.installnodenpm -Dskip.npm`, `back/target/sensores/resumo.md`):

| | antes (entrega, `bf9a8d8`) | depois |
|---|---|---|
| Achados de comando repetido | 51 | 0 ("Nenhum achado") |
| Plano, Escala, Leitura completa | 0 / 0 / 0 | 0 / 0 / 0 |
| Tempo dos `*FlowTest` (soma do Surefire) | 133,8 s | 134,1 s |
| Testes do back | 1555 | 1561 |

O tempo varia entre execuções na mesma máquina (uma medição intermediária desta etapa deu 129,0 s); nada aqui lê mais.
Na Escala, os comandos por rota só caem (`GET /api/payees` 18 → 15, `/api/rules/suggestions` 14 → 12, `/api/review`
12 → 11, `POST /api/review/{id}` 25 → 24); os orçamentos não mudam.

**Decisões.**
- A cascata do banco na peça: um tipo só (`GONE_WITH_TRANSACTION`), pela chave do id da transação, que quem apaga
  transações esquece; o `ledger` não conhece a tabela da resolução, só o tipo da peça (nota no ADR-0053, item 3).
- As perguntas de sim ou não ("já foi buscada?", "já achou?") são consultas próprias, que não leem o resultado: quem o
  lê é a gravação, na transação dela, depois da busca na rede (o desempate continua vendo o que outra busca gravou
  enquanto esta rodava).
- A busca de um período segue gravando uma transação por vez (o resultado aparece à medida que sai, e uma falha da
  fonte no meio guarda o que já foi buscado); a gravação de cada uma recomeça a contagem do sensor na tabela dela. Ela
  parte das transações, da configuração e das já buscadas lidas no começo: a gravação, que lê o resultado na transação
  dela, não troca o que outra busca gravou enquanto esta rodava (a de novo, outra publicação), como a de novo já não
  trocava um "achou".

**Pegadinhas.**
- A transação só de leitura (`readOnly = true`) é para a peça valer; nenhum desses casos de uso grava, e as prévias
  calculam sem gravar.
- Um gasto reclassificado ou um "desde" mudado no meio de uma busca de período longa não para a busca daquele
  período: ela parte do que leu no começo (antes relia a transação e a configuração a cada uma, o N+1 da etapa). O
  "desde" mudado publica a busca do período novo à parte.
- O `balancesOf` deixa de fora a conta sem data; quem o chama sem nenhuma conta não chama (o `IN` vazio não existe).

**Pendências.**
- O sensor de comando repetido em `FAIL` e os orçamentos das gravações na escala → etapa 9 deste plano.

**Verificado:** `cd back && mvn -B install -Dskip.installnodenpm -Dskip.npm` verde, `node tools/verificar.mjs` ("nada a
apontar").

**Code review** (`/code-review` sobre `origin/entrega/565-comando-repetido...HEAD`): a resolução em lote guardada até o
fim da transação (o livro inteiro na atualização das resoluções) → resolvida aqui (só o último lote fica, como nas
transações; o lote das marcas vai sempre ao banco); a busca de período sobrescrevendo o que outra busca gravou no meio → resolvida aqui (a
gravação não troca o resultado gravado enquanto esta rodava); a configuração e a transação lidas no começo da busca de
período → descartada (reler a cada uma é o N+1 que a etapa tira; pegadinha acima); a versão do banco contando as linhas
`DELETE` e `SCHEMA` do Flyway → resolvida aqui; o `wrote` da cascata depois do `DELETE` → resolvida aqui (antes, como
os outros); o `@Nullable` do `newest` → resolvida aqui; o pedaço de ids repetido no repositório dos pedidos → resolvida
aqui (`Chunks`).

## 9. Sensor de comando repetido em falha e orçamento das gravações na escala

**Revisar:** não — ativa o último sensor do ADR-0052 em `FAIL` e fixa os orçamentos das gravações quentes na escala.

### Objetivo
Passar `SensorMode.REPEATED` para `FAIL` (sem lista de exceções), incluir as gravações quentes no fluxo de escala com
orçamento fixo de comandos, e atualizar a documentação e o resumo do CI para refletir que todos os sensores do banco
reprovam o build.

### Onde mexe
- `back/src/test/java/dev/financas/boot/support/sensors/SensorMode.java`: mudar `REPEATED` de `WARN` para `FAIL` e
  atualizar o Javadoc.
- `back/src/test/java/dev/financas/boot/web/scale/ScaleFlowTest.java`:
  - atualizar `BUDGET` de `POST /api/review/{id}` (e de qualquer outra rota cujo número caiu nas etapas 1 a 8);
  - acrescentar as gravações quentes ao fluxo de escala com orçamento fixo de comandos e linhas iguais com muito
    histórico: `POST /api/transactions/{id}/correction`, `POST /api/history/{id}/undo` e `POST /api/rules` (além de
    `POST /api/review/{id}`, que já está lá).
- `docs/adr/0052-sensores-do-acesso-ao-banco.md`: anotar no Status e no item 3 que a #565 passou o sensor de comando
  repetido para falha (todos os sensores em falha, sem exceções).
- `docs/desenvolvimento.md`, seção "Sensores do banco": atualizar o modo do sensor de comando repetido e a lista de rotas
  do fluxo de escala.
- `.github/workflows/ci.yml`: atualizar o texto do passo "Sensores do banco" se ainda disser que algum sensor só avisa.

### Comportamentos
- Com `SensorMode.REPEATED = FAIL`, qualquer releitura ou N+1 numa requisição HTTP ou execução em segundo plano reprova o
  teste que a gerou e o CI.
- `RepeatedStatementSensorTest` continua provando que o sensor detecta releitura, N+1 e `IN` repetido.
- `ScaleFlowTest` e `ScaleManyFlowTest` passam com os orçamentos estáveis em duas execuções seguidas, incluindo as
  gravações quentes.

### Decidido
- **Sem lista de exceções** para o sensor de comando repetido (mesma regra da #558).
- Orçamento fixo de comandos para as gravações quentes no fluxo de escala, com linhas iguais entre pouco e muito
  histórico (uma consulta a mais reprova mesmo sem crescer).
- `POST /api/connections/{id}/sync` não precisa entrar em `ScaleFlowTest` se depender do tamanho do histórico sincronizado
  (por definição, sincronizar 12 meses grava mais transações do que 1 mês); ele já fica protegido pelo sensor de comando
  repetido em `FAIL`.

### Parar se
- Alguma gravação quente adicionada ao `ScaleFlowTest` variar de contagem de comandos entre execuções (orçamento instável)
  ou crescer em linhas com mais histórico fora do período sem motivo legítimo.

### Pronto quando
- `cd back && mvn -B clean install` verde com todos os sensores em `FAIL` (incluindo `REPEATED`).
- `back/target/sensores/resumo.md` sai sem nenhum achado em todas as seções; o PR cola o `resumo.md` inteiro e o tempo
  dos `*FlowTest` antes e depois da entrega inteira.
- `node tools/verificar.mjs` e `node --test tools/*.test.mjs` verdes.

### Handoff

**Por que parou** (a sessão de 2026-12-09). O `POST /api/rules` no fluxo de escala, com a regra do favorecido do
painel, executa 33 comandos com pouco histórico e 88 com muito, e lê 49 linhas contra 346. As leituras são as mesmas
nas duas medidas (24 comandos); o que cresce são as gravações da regra nova em cada transação do favorecido (o
`UPDATE` do cabeçalho, o `INSERT`/`UPDATE` dos lançamentos, a resolução e a linha do histórico, 5 por transação: 2
transações com pouco histórico, 13 com muito). A regra vale para o histórico inteiro, então crescer é legítimo, como o
"Decidido" já diz da sincronização; mas o "Decidido" desta etapa pede orçamento fixo e linhas iguais para o
`POST /api/rules`, e o `ScaleSensor` conta toda gravação como comando. Está na branch: o `REPEATED` em `FAIL`, os
orçamentos baixados ao medido, a correção e o desfazer no fluxo de escala (24 e 25 comandos, iguais com pouco e muito
histórico) e as docs; o `POST /api/rules` ficou fora até a decisão.

**Decisão da parada** (`/seguir A`, 2026-12-09): o `POST /api/rules` fica fora do `ScaleFlowTest`, como a
sincronização, protegido pelo sensor de comando repetido em falha; o motivo está no Javadoc do `ScaleFlowTest` e em
`docs/desenvolvimento.md`, "Sensores do banco".

**Feito.**
- `SensorMode.REPEATED` em `FAIL`, sem lista de exceções: os quatro sensores reprovam o build.
- `ScaleFlowTest.BUDGET` baixado ao que cada rota executa hoje e com as gravações quentes: `POST /api/review/{id}`
  (51 → 24), `POST /api/transactions/{id}/correction` (24) e `POST /api/history/{id}/undo` (25), medidas nos dois
  bancos com os mesmos comandos e as mesmas linhas; as mesmas contagens em duas execuções seguidas do `ScaleFlowTest` e
  do `ScaleManyFlowTest`.
- ADR-0052 (Status e item 3), `docs/desenvolvimento.md` ("Sensores do banco") e o texto do passo "Sensores do banco"
  do `ci.yml` dizendo que todos os sensores reprovam.

**Medido** (a entrega inteira; `main` = `2154c8c`, medido nesta máquina com `mvn -B install -Dskip.installnodenpm
-Dskip.npm`; depois, `mvn -B clean install`):

| | antes (`main`) | depois |
|---|---|---|
| Achados de comando repetido | 779 | 0 ("Nenhum achado") |
| Plano, Escala, Leitura completa | 0 / 0 / 0 | 0 / 0 / 0 |
| Tempo dos `*FlowTest` (soma do Surefire) | 129,3 s (66 classes) | 126,9 s (70 classes) |
| Testes do back | 1503 | 1561 |

A etapa 1 anotou 152,4 s antes da entrega em outra máquina; o tempo varia entre máquinas e execuções.

**Pegadinhas.**
- O `POST /api/rules` executa as mesmas 24 leituras com pouco e muito histórico; o que cresce são 5 comandos de
  gravação por transação do favorecido. Medir uma rota que grava o histórico inteiro no fluxo de escala pede outra
  medida (só leituras), que o "Decidido" desta etapa não pediu.

**Pendências.** Nenhuma.

**Verificado:** `cd back && mvn -B clean install` verde (1561 testes, `resumo.md` sem nenhum achado), o `ScaleFlowTest`
e o `ScaleManyFlowTest` mais duas vezes com as mesmas contagens, `node tools/verificar.mjs` ("nada a apontar") e
`node --test tools/*.test.mjs` (478 verdes).

**Code review** (`/code-review` sobre `origin/entrega/565-comando-repetido...HEAD`): o desfazer achava a alteração pela
mais nova do histórico, e não pela da correção → resolvida aqui (o `changeSetId` da resposta da correção); as gravações
medidas sem conferir a resposta (uma recusa mediria o caminho do erro dentro do orçamento) → resolvida aqui (`.ok()`
nas três); o `GET /api/history` entre duas medidas, fora de uma → resolvida aqui (saiu com a primeira).
