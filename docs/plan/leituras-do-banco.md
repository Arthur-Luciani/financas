# Leituras do banco: nenhuma lista sem limite, e os sensores em falha

Issue: [#558](https://github.com/Arthur-Luciani/financas/issues/558). Decisões: [ADR-0052](../adr/0052-sensores-do-acesso-ao-banco.md),
itens 3 e 6 (emendados no discovery). Processo: [`processo.md`](processo.md), itens 4 (contrato e entrega) e 7 (o Piloto).

Hoje o Cofre lê tabelas inteiras para usar uma parte: o classificador é montado com o cadastro inteiro a cada pedido, a
Revisar de um mês lê todas as transações, as resoluções são lidas todas para usar as de uma lista, e o front carrega o
plano de contas inteiro. Os sensores da #556 apontam isso em `back/target/sensores/resumo.md` (902 achados em `0db098c`:
80 de leitura completa, 156 do plano, 9 de escala e 657 de comando repetido). Esta entrega faz **nenhuma lista sem
limite** (ADR-0052, item 6): toda leitura é limitada por ids ou chave, por um período limitado, por uma página, por um
lote ou por um agregado; e, no fim, os sensores de leitura completa, do plano e de escala passam a reprovar o CI. As
etapas andam na branch `entrega/558-leituras-do-banco`.

**Decidido no discovery** (comentário na issue): a área não foi tratada como quente (o mapa de `classification` foi feito
a pedido); **nenhuma leitura completa é legítima**, nem de cadastro, e a lista de exceções do `FullReadSensorTest` fica
vazia; o classificador passa a ser montado **sob demanda**, com o banco filtrando as candidatas e o `Classifier` decidindo;
o palpite, a sugestão "repetida" e as junções ganham **consulta própria** com o mesmo resultado; o que passa por todas
anda **em lotes**; Favorecidos, Regras e o plano de contas **paginam no servidor**; lista filtrada por um período
limitado (um mês, ou a janela fixa de uma tela) é aceita sem `LIMIT`; o orçamento de comandos das rotas quentes é fixo e as
linhas com muito histórico não passam das com pouco; a chave é **por sensor**. Nenhuma etapa tem `Revisar: sim` (decisão
do usuário).

**Fora do escopo:** o comando repetido nas gravações (o "antes" da alteração, o desfazer, a sincronização) e a chave
dele em falha → [#565](https://github.com/Arthur-Luciani/financas/issues/565); o nome da regra gravado como decisão
→ [#512](https://github.com/Arthur-Luciani/financas/issues/512), que decide depois desta, com o caminho já limitado;
telemetria no uso real → [#450](https://github.com/Arthur-Luciani/financas/issues/450); a gravação em laço e o
`USE TEMP B-TREE` (ADR-0052, Consequências); `deploy/` e `installer/`. **O que se vê não muda**, salvo a paginação da
Revisar quando a fila do mês passa de uma página (etapa 2) e a tela Categorias paginada (etapa 8); os fluxos atuais
continuam passando sem mudar a expectativa.

**Em toda etapa**: o PR cola o trecho do `resumo.md` antes e depois (os achados que a etapa tirou e a tabela de escala),
anota o tempo dos fluxos (soma das classes `*FlowTest` no Surefire) antes e depois, e nenhuma etapa fala com o Pluggy, o
Gmail, o Ollama, a BrasilAPI nem o GitHub de verdade (o `FlowTest` como está, e o `FakePluggy` nos fluxos de escala).
`domain` continua Java puro: mudam os ports da `application` e a `infra`. Consulta nova que o sensor do plano apontar
ganha índice numa migração Flyway nova em `back/src/main/resources/db/cofre` (a última hoje é a `V21`).

| # | Etapa | Revisar |
|---|---|---|
| 1 | [O classificador sob demanda](#1-o-classificador-sob-demanda) | não |
| 2 | [As telas pelo mês e pelos ids](#2-as-telas-pelo-mês-e-pelos-ids) | não |
| 3 | [Os agregados no SQL](#3-os-agregados-no-sql) | não |
| 4 | [Sugestões e junções com consulta própria](#4-sugestões-e-junções-com-consulta-própria) | não |
| 5 | [O que passa por todas, em lotes](#5-o-que-passa-por-todas-em-lotes) | não |
| 6 | [Os cadastros por pergunta](#6-os-cadastros-por-pergunta) | não |
| 7 | [Favorecidos e Regras paginados no servidor](#7-favorecidos-e-regras-paginados-no-servidor) | não |
| 8 | [O plano de contas sob demanda](#8-o-plano-de-contas-sob-demanda) | não |
| 9 | [Os sensores em falha](#9-os-sensores-em-falha) | não |

## 1. O classificador sob demanda

**Revisar:** não — decisão do usuário; a propriedade de equivalência é o portão.

### Objetivo
O classificador deixa de ser o retrato do cadastro inteiro: é montado para um conjunto de transações, com o banco
devolvendo só as candidatas, e decide o mesmo que decidiria com o cadastro inteiro.

### Onde mexe
- `classification/application/Reclassifier.java`: o `classifier()` sem argumento (`:62`) dá lugar a um
  `classifierFor(Collection<Transaction>)`; cada chamador (os 33 usos de `classifier()` em `ReviewUseCase`,
  `SuggestionsUseCase`, `CorrectTransactionUseCase`, `EditRulesUseCase`, `ListPayeesUseCase`,
  `StandardizePayeeNamesUseCase`, `SplitBillUseCase`, `GetResolutionUseCase`, `GetRecurringUseCase` e
  `MigrateFromV0UseCase`) passa as transações que vai classificar, e a mesma operação monta uma vez e passa adiante.
- Um port novo na `classification/application` (o cadastro das candidatas), com a implementação na `infra`:
  - os favorecidos donos dos identificadores das contrapartes (`PayeeIdentifier.of`), por `payee_identifier`;
  - as regras que podem casar: as do favorecido achado, as da conta, as do documento e as sem favorecido, filtradas
    pela direção, faixa de valor e dia; as de texto, por `instr(chave, texto) > 0`, com a chave de cada transação
    calculada em Java (`CounterpartyNames.key`) e passada ao SQL (uma lista `VALUES`, sem coluna nova);
  - as contas pelos ids que as regras candidatas apontam, e as contas de sistema por `system_code`;
  - os nomes de empresa só dos CNPJs dos favorecidos achados.
- `classification/application/company/CompanyNames.java`: `load`, `byCnpj` e `activityClasses` passam a receber os
  CNPJs pedidos (consulta por `cnpj IN (…)`, com teto de ids por chamada).
- `classification/domain/classifier/Classifier.java`: só se o domínio precisar saber que o cadastro é parcial (por
  exemplo, `system` achar as de sistema); nenhuma regra de casamento sai do domínio.

### Comportamentos
- **Propriedade nova (jqwik, domínio)**: para cadastros e transações aleatórios, o classificador montado com as
  candidatas que o filtro devolve decide o mesmo (`apply`, `reapply`, `resolve`, `payeeOf`, `matching`) que o montado
  com o cadastro inteiro. O filtro das candidatas é uma função pura no domínio (o que o SQL replica); um teste de
  persistência confere que o SQL devolve as mesmas candidatas que a função, com fixtures de cada condição (favorecido,
  conta, documento, direção, valor, dia, texto `IS`, `CONTAINS`, `STARTS_WITH`).
- Os fluxos atuais passam sem mudar a expectativa.
- O sensor de leitura completa deixa de apontar `Reclassifier.classifier` e `CompanyNames.*`; a tabela de escala mostra
  `GET /api/transactions/{id}/resolution` igual.

### Decidido
- **O banco filtra, o domínio decide** (ADR-0052, item 6): a ordem das regras, o desempate e a resolução continuam no
  `Classifier`; o SQL devolve um superconjunto das que podem casar.
- A chave do texto é calculada em Java e passada ao SQL: o texto da regra já é gravado normalizado (`TextMatch.java:26`),
  e assim não há coluna nova nem migração de dados.
- Uma montagem por operação: quem monta passa o classificador aos passos seguintes, sem cache entre requisições.

### Parar se
- A equivalência falhar por uma condição de regra que o SQL não consegue filtrar sem trazer todas as regras.
- Algum chamador precisar do cadastro inteiro por regra de negócio (não por conveniência): parar e perguntar na issue.
- O `instr` sobre a lista `VALUES` der `SCAN` numa tabela que cresce com o histórico.

### Pronto quando
- `cd back && mvn -B clean install` verde; a propriedade de equivalência e o teste das candidatas no SQL passam.
- O `resumo.md` não tem mais `Reclassifier.classifier` nem `CompanyNames` na seção de leitura completa; o PR cola o antes
  e o depois.
- O PR traz o tempo dos fluxos antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito**: o `Candidates` (domínio, `classification/domain/classifier`) é o filtro puro: os identificadores das
  contrapartes, os sujeitos dos fatos (`Candidates.Subject`: conta, documento, direção, valor, dia, chave do nome e da
  descrição), o `mayMatch` das regras, as contas citadas e os CNPJs; e o `Candidates.of`, que tira o classificador do
  cadastro inteiro em memória (a referência). O `Reclassifier.classifier()` deu lugar ao `classifierFor(txs)` e ao
  `classifierFor(txs, Also)`; o `Also` (application) diz o que a operação cita além das transações (favorecidos e
  contas por id, regras por id; o favorecido citado traz todas as regras dele). Os ports ganharam
  `PayeeRepository.findOwners`/`findByIds`, `AccountRepository.findSystemAccounts`/`findByIds` e
  `CompanyEntryRepository.findByCnpjs`; o port novo `CandidateRuleRepository` (o `JdbcCandidateRuleRepository`, com a
  lista `VALUES` e o `instr`). O `CompanyNames` só tem `load`, `byCnpj` e `activityClasses` pelos CNPJs (e o `of(payee)`).
  Tudo em pedaços (`classification/infra/Chunks`, 400 valores; 100 sujeitos por consulta).
- **Testes**: `CandidatesPropertyTest` (jqwik: `apply`, `reapply`, `resolve`, `decide`, `payeeOf`, `matching`,
  `followedRule`, `groupKeyOf`, `payeeNameOf`, `hasRuleToOwnAccount` e `canCounter` iguais; e as candidatas são um
  subconjunto com toda regra que casa; quebrar o filtro do dia de propósito reprova) e `CandidatesPersistenceTest` (o
  SQL devolve o mesmo que o `mayMatch`, condição por condição, um sujeito por vez e 300 de uma vez, e as leituras por
  chave). O `FullReadSensorTest` passou a conferir que `CompanyNames` e `Reclassifier.classifier` não aparecem.
- **Decisões**: as regras de um favorecido achado entram todas, ligadas ou não (o `PayeeRules`, o
  `hasRuleToOwnAccount` e o `lastChange` olham todas, sem filtrar pela direção); as sem favorecido entram ligadas e
  admitidas por algum sujeito, e o meio não filtra (superconjunto). As contas dos lançamentos das transações entram
  (o palpite pergunta `canCounter` pelas contas do histórico). Os nomes de empresa entram pelos CNPJs dos favorecidos e
  pelos documentos informados. Quem percorre todas as transações (prévia, sugestões, reaplicar, a lista de
  favorecidos) monta com todas: continua equivalente, e as etapas 2, 5 e 7 limitam essas leituras.
- **Relatório dos sensores** (`mvn -B clean install`, 1462 testes): 902 → 1152 achados. Leitura completa 80 → 70: saíram
  `Reclassifier.classifier` (4), `Reclassifier.payees`, `CompanyNames.load`/`activityClasses` e os chamadores de
  `CompanyNames` (`ReviewUseCase.queue`, `StandardizePayeeNamesUseCase.candidates`, `PayeeController.changed`,
  `ListPayeesUseCase.execute`) e uma das duas de `CorrectTransactionUseCase.preview`; entraram `EditRulesUseCase.list`
  (`RuleRepository.findAll`) e `ListPayeesUseCase.execute` (`PayeeRepository.findAll`), as listas que a etapa 7 pagina.
  Plano 156 → 119; escala igual (9 rotas; `GET /api/transactions/{id}/resolution` 10/10 comandos, 14/14 linhas).
  Comando repetido 657 → 954 → ver a pegadinha.
- **Tempo dos fluxos** (soma das 60 classes `*FlowTest` no Surefire): 121,1 s antes, 126,8 s depois.
- **Pegadinha**: o comando repetido subiu porque a montagem sobre todas as transações vira várias consultas em pedaços
  (`JdbcPayeeRepository.load`, `findCandidates`) e algumas operações montam mais de uma vez (a correção remonta depois
  de gravar o favorecido ou a regra, como antes). É aviso, e cai quando as etapas 2 e 5 limitarem o que entra
  → resolvida nas etapas 2 e 5 (o resto das gravações, #565).
- **Para a etapa 2**: o `classifierFor` já recebe só as transações que a tela olha; filtrar a Revisar pelo mês reduz
  junto as consultas do classificador. O `refreshResolutions(ids)` ainda lê transação por transação (`findById` +
  `resolutions.find` num laço) → etapa 5.

## 2. As telas pelo mês e pelos ids

**Revisar:** não — decisão do usuário.

### Objetivo
As telas que mostram um mês, uma lista ou uma transação leem só o mês ou os ids pedidos: o mês vira filtro no SQL, e as
resoluções e marcas são lidas pelos ids da lista.

### Onde mexe
- `classification/application/review/ReviewUseCase.java`: `month` e `queue` (`:148`, `:158`) leem as pendentes e as
  revisadas do mês por consulta (`findByPeriod` mais a pendência no SQL); `pendingIds` (`:321`), `previewEdit` (`:252`),
  `edit` (`:267`) e `plan` (`:301`) leem só o grupo da decisão (as marcas por `decided_with`, as pendentes pelo mês ou
  pelos ids).
- `classification/application/Reclassifier.java`: `resolutionsOf` (`:178`) lê as resoluções pelos ids da lista
  (`ResolutionRepository`, `transaction_id IN (…)` com teto de ids por chamada, em mais de uma consulta se passar).
- `classification/application/review/ReviewMarkRepository.java` e `classification/infra/review/JdbcReviewMarkRepository.java`:
  a leitura pelas marcas da mesma decisão.
- `insights/application/search/SearchTransactionsUseCase.java` (`:54`): o filtro por favorecido ou categoria sem período
  vira consulta filtrada e paginada no servidor (`limit`/`offset` e o total por `COUNT`); com período, o período.
- `insights/application/month/GetMonthUseCase.java`, `insights/application/overview/GetOverviewUseCase.java`: o que
  ainda ler além do mês.
- `ledger/application/transaction/TransactionRepository.java` e `ledger/infra/transaction/JdbcTransactionRepository.java`:
  os métodos novos (pendentes do mês, por ids, busca paginada); o `load` com `WHERE 1 = 1` deixa de ser chamado por esses
  caminhos.
- Front: `front/src/app/review/review-page.ts` e o `app-pagination` (`shared/ui/pagination.ts`) no fim da fila da
  Revisar; `front/src/app/transaction/transactions-page.ts` passa a pedir a página ao servidor na busca sem período;
  `front/src/app/api/insights-api.ts` e `classification-api.ts`; `contrato/openapi.json` e `schema.d.ts` regenerados.

### Comportamentos
- Fluxos via HTTP (estendendo o `FlowTest`): a fila e as revisadas do mês são as mesmas de hoje com transações em outros
  meses; a busca por favorecido sem período devolve a mesma lista que hoje, página a página, com o total; a decisão na
  Revisar marca as mesmas transações que hoje.
- A fila da Revisar com mais pendentes que `PAGE_SIZE` mostra a paginação, e decidir a última pendente da página leva à
  próxima (spec do Vitest e uma jornada em `tools/e2e/`).
- Tabela de escala: `GET /api/review`, `GET /api/month/{period}`, `GET /api/transactions/search` e `GET /api/overview`
  leem as mesmas linhas com pouco e com muito histórico.

### Decidido
- **Período limitado basta** (ADR-0052, item 6): o mês filtrado no SQL é aceito sem `LIMIT` (pergunta do usuário: "por
  que só não faz um select com filtro por mês?").
- A busca sem período pagina no servidor; as Transações já têm o `app-pagination`, e o visual não muda.
- A Revisar ganha o `app-pagination` no fim da fila só quando a fila do mês passa de `PAGE_SIZE` (o componente já some
  com uma página só); o desenho é o da tela Transações (o mesmo componente, no fim da lista), em 1440×900 e 390×844.
- O palpite da Revisar continua lendo o que lê hoje até a etapa 3; esta etapa não muda o que ele usa.

### Parar se
- A fila da Revisar depender de uma transação de outro mês para algum campo que hoje aparece (o "decidida com").
- A paginação da Revisar mudar o atalho de teclado ou a ordem da fila.

### Pronto quando
- `cd back && mvn -B clean install` verde; os fluxos novos passam; `npm test` e `npm run lint` verdes em `front/`.
- A tabela de escala do `resumo.md` mostra as quatro rotas com as mesmas linhas nas duas medidas; o PR cola a tabela.
- Os prints do `comprovar-pr` da Revisar com a paginação (1440×900 e 390×844) e das Transações na busca por favorecido.
- `node tools/e2e/rodar.mjs` verde; o PR traz o tempo dos fluxos antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

- **A resposta da parada** (`/seguir A`): a etapa faz o mês, os ids e a busca paginada; o que ainda cresce nas quatro
  rotas é o palpite (o histórico inteiro, etapa 3), a cobertura (`CoverageReader`, etapa 3) e, na busca, as linhas do
  próprio favorecido (a página e as contrapartidas do gasto, que crescem com as transações dele e param na página).
- **Feito**: a Revisar lê o mês por `findByPeriod` (fila e revisadas da mesma leitura); a escolhida de outro mês (o
  "decidida com") vem por `TransactionRepository.findByIds`, em pedaços de 400; o grupo da mudança de uma revisada vem por
  `ReviewMarkRepository.findByDecision` (o índice `review_mark_decided_with`, da V8) e `findByIds`; as que saem da fila
  junto com a decisão saem das mudanças da alteração aberta (`ChangeRecorder.openChanges`: pendente no primeiro antes,
  não mais no último depois), sem as duas leituras do livro do `pendingIds`. O `Reclassifier.resolutionsOf` lê as
  resoluções pelos ids da lista (`ResolutionRepository.findByTransactions`, com o `Chunks`). A busca sem período (favorecido
  ou conta) pagina no banco: o port `insights/application/search/SearchRepository` (o `JdbcSearchRepository`) dá os ids
  da página (`LIMIT`/`OFFSET`), o total (`COUNT`) e as contrapartidas do gasto, somadas no Java pela regra do Mês
  (`Spending.counts`, a mesma do `Spending.of`); a resposta ganhou `total`, e a rota, `offset` e `limit` (50 sem pedir, até
  200). Com a busca por texto ou a natureza, o filtro do banco passa em lotes de 200 pelo `TransactionSearch` e só a
  página fica. A V22 põe o índice em `transaction_resolution (payee_id)`. No front, as Transações sem período pedem a
  página ao servidor (`offset`, `limit`, e a paginação conta o `total`); a Revisar ganhou o `app-pagination` no fim de
  "A revisar" (o `Pagination` e o `shared/pagination.ts` de sempre, nada novo em `shared/`), com a página seguindo a
  pendente aberta e a escolhida na paginação até abrir outra.
- **Testes**: `ReviewMarkFlowTest` (o mês lido pelas datas é o livro inteiro cortado pelo mês, fila e revisadas, com a
  escolhida de outro mês), `TransactionSearchFlowTest` (a busca pelo favorecido página a página é a lista inteira, com o
  total e o gasto de todas; texto e natureza em lotes; a conta sem período; os limites da página), `SpendingTest` (o
  domínio do `counts`), as specs da Revisar (50 por vez, a página 2, decidir a última da página leva à próxima, a
  pendente aberta traz a página dela) e das Transações (a página do servidor), e a jornada nova em
  `tools/e2e/revisar.e2e.mjs` (55 pendentes lançadas à mão em jan/2025 e desfeitas no fim).
- **Decisões**: o filtro de favorecido no banco usa a resolução gravada (`transaction_resolution.payee_id`), que a
  subida (`ResolutionsOnStartup`) e o fim de cada alteração mantêm; a resolução que falta (calculada na hora no
  `resolutionsOf`) não entra no filtro do banco. O `leftTheQueue` vale porque o `decide` é a alteração de fora (só o
  `CorrectionController` o chama) e as gravações passam pelo `RecordingTransactionRepository`. O "Parar se" do "decidida
  com" não disparou: a escolhida de outro mês vem pelo id, sem ler o outro mês. O atalho de teclado e a ordem da fila não
  mudam (a paginação só corta a lista do lado).
- **Pegadinhas**: a classe de fluxo copia o banco por classe, então datas novas em `TransactionSearchFlowTest` não podem
  cair em setembro de 2026 (o mês que o primeiro teste lê inteiro). O `HealthFlowTest` confere a versão do schema e a
  lista das migrações: migração nova pede os dois.
- **Pendências**: `GET /api/review` sem mês ainda lê o livro inteiro (`ReviewUseCase.ofTheMonth`; a tela sempre manda o mês,
  os fluxos `DemoFlowTest` e `FirstSyncFlowTest` não) → etapa 9 da #558 (exigir o mês, com a lista de exceções vazia);
  o plano de contas inteiro na busca (`SearchTransactionsUseCase`, `AccountRepository.findAll`) → etapa 8; o palpite e a
  cobertura → etapa 3; o `JdbcResolutionRepository.findAll` do `refreshResolutions(null)` → etapa 5; três cópias do
  corte em pedaços de 400 (`Chunks`, `JdbcAccountRepository.MAX_IDS`, `JdbcTransactionRepository.IDS_PER_QUERY`, em
  contextos que não se enxergam) → descartada (juntar pede um pacote comum que as dependências entre contextos não preveem; cada uma tem dez linhas).

## 3. Os agregados no SQL

**Revisar:** não — decisão do usuário.

### Objetivo
O que é conta sobre o histórico (os votos do palpite, as contagens, somas e datas por favorecido, o uso das regras, a
última data e a cobertura de uma conta) vira `GROUP BY` no SQL, e só o resultado agregado vem para o Java.

### Onde mexe
- `classification/domain/guess/CategoryGuesses.java` (`:169`): passa a receber os grupos já contados (por identidade e
  direção: a conta, quantas, a mais recente) em vez das transações; `ReviewUseCase.queue` (`:169`) os pede ao port.
- `classification/application/payee/ListPayeesUseCase.java` (`:165`), `EditPayeesUseCase.java` (`:210`),
  `StandardizePayeeNamesUseCase.java` (`:93`): a contagem, a soma e as datas por favorecido por consulta agregada.
- `classification/application/rule/EditRulesUseCase.java` (`list`, `:76`): o uso de cada regra (quantas e a última)
  agregado no SQL.
- `insights/application/coverage/CoverageReader.java` (`:69`) e `insights/application/receivable/GetReceivablesUseCase.java`
  (`:61`): a última data e o que a cobertura usa, por consulta agregada por conta.
- `insights/application/trend/GetTrendsUseCase.java` e `insights/application/recurring/GetRecurringUseCase.java`: a janela
  fixa deles fica (período limitado); só o que eles leem além dela.
- Os ports e a `infra` correspondentes (`TransactionRepository`/`JdbcTransactionRepository` ou um port de leitura do
  `classification`).

### Comportamentos
- Testes de domínio do `CategoryGuesses` reescritos sobre os grupos, com os mesmos casos de hoje (`CategoryGuessesTest`);
  um teste de persistência confere que a consulta agregada dá os mesmos grupos que a contagem em Java sobre as mesmas
  transações.
- Fluxos: os palpites da Revisar, os números da lista de Favorecidos, o uso das Regras, a cobertura e o a receber são os
  mesmos de hoje.
- Tabela de escala: `GET /api/payees`, `GET /api/rules` e o palpite dentro de `GET /api/review` leem as mesmas linhas com
  pouco e com muito histórico (o agregado tem uma linha por grupo, não por transação).

### Decidido
- O agregado é consulta, não tabela de contagem mantida: nada novo a manter na gravação.
- O palpite continua usando o histórico inteiro (ADR-0052, item 6, "agregado"): a janela não muda (`heuristicas.md`,
  "Palpite de categoria da revisão").

### Parar se
- Algum agregado precisar de uma informação que só o Java calcula (a identidade do favorecido pelo `Classifier`) e não
  houver como agrupar no SQL sem trazer as transações: parar e propor o caminho na issue.

### Pronto quando
- `cd back && mvn -B clean install` verde; os testes de domínio e de persistência dos agregados passam.
- A tabela de escala mostra as rotas da etapa sem crescer; o PR cola a tabela e a seção de leitura completa antes e depois.
- O PR traz o tempo dos fluxos antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

- **A resposta da parada** (`/seguir A`): a janela fixa e o agregado por mês valem como leitura limitada (ADR-0052,
  item 6). `GET /api/payees` ainda cresce na tabela de escala (46 → 91 linhas) só pela janela de 90 dias das dicas de
  regra (`RuleHints.WINDOW_DAYS`), que no "muito histórico" tem três meses e no "pouco", um; `GET /api/overview`
  (11 → 22), por uma linha por mês com pendente (é o que a tela lista). A janela das dicas fica com a etapa 4, que já faz
  dela o período da consulta; como o sensor de escala trata uma janela fixa e uma linha por mês fica com a etapa 9.
- **Feito**: o port `classification/application/tally/TallyRepository` (o `JdbcTallyRepository`) agrega o histórico em
  duas formas: `classified()`, os grupos do palpite (`CategoryGuesses.Tally`: contraparte informada, direção, conta,
  quantas, a mais recente; na ordem da primeira transação) e `byCounterparty()`, os grupos pela contraparte do primeiro
  fato (`CounterpartyTally`: a conta do fato nas de um fato só, quantas, a soma dos fatos, a primeira, a mais recente e a
  pendente mais recente). O favorecido de cada grupo sai da contraparte (o `Classifier` ganhou `payeeOf`, `payeeNameOf` e
  `identityOf` por `ReportedCounterparty`; o `Reclassifier.classifierFor(txs, also, contrapartes)` acha os favorecidos e
  os CNPJs delas), então o "Parar se" da identidade não disparou: a identidade depende só da contraparte, que é a mesma em
  todo o grupo. Usam os grupos: o palpite da Revisar (`ReviewUseCase.guesses`), a lista de Favorecidos (contagem, soma,
  datas, contas dos fatos, contagem por identificador, a contraparte e o nome informados, as junções), a padronização dos
  nomes e o destino do favorecido (`EditPayeesUseCase.factAccountIdsOf`). As dicas de regra da lista leem só a janela
  (`findByPeriod` de `WINDOW_DAYS`, que é o que o `RuleHints.inWindow` já filtrava) e a amostra de cada dica pelo id. O uso
  das regras é `ResolutionRepository.ruleUses()` (a V23 põe índice nas três colunas de regra da resolução). A cobertura
  (`CoverageReader.of`) não traz mais as transações: o saldo de cada âncora numa consulta
  (`TransactionRepository.balances`), o primeiro dia (`firstPostedOn`); o a receber, o último dia (`lastPostedOn`); a
  Visão geral, os meses a revisar por `insights/application/overview/PendingMonthRepository`. O `balance` passou a somar
  em centavos inteiros no SQL (`CAST(round(valor * 100) AS INTEGER)`, exato para duas casas). O `Overview.of` recebe os
  meses; `Overview.toReview` ficou como a conta em Java. A conta (`GetAccountActivityUseCase.activity`) lê as transações
  dela à parte, como antes. Tendências e Recorrentes já liam só a janela: o que passava dela era a cobertura.
- **Testes**: `CategoryGuessesTest` sobre os grupos (`CategoryGuesses.tallies`, os mesmos 21 casos e dois novos dos
  grupos); `TallyPersistenceTest` (os dois agregados do SQL iguais à contagem em Java, com transferência de dois fatos,
  pendentes, dividida, contraparte nula e só com conta); `ClassificationPersistenceTest` (o uso das regras, uma vez por
  transação); `JdbcTransactionRepositoryTest` (saldos, primeiro e último dia iguais a `Balance.of` e
  `Coverage.startOfData`); `JdbcPendingMonthRepositoryTest` (igual a `Overview.toReview`).
- **Decisões**: as consultas partem do cadastro (a conta, a regra, "A classificar") com `CROSS JOIN`, que fixa a ordem no
  SQLite, e chegam aos lançamentos pelos índices: nenhuma tem `SCAN` de tabela que cresce (o sensor do plano não aponta
  nenhuma). O uso das regras lê a resolução gravada (como a busca da etapa 2): a que falta não conta. Os grupos do palpite
  não separam a conta do fato (o palpite nunca separou).
- **Relatório dos sensores** (`mvn -B clean install`, 1475 testes): 1129 → 1088 achados. Leitura completa 65 → 60: saíram
  `ReviewUseCase.queue`, `EditRulesUseCase.list` e `ListPayeesUseCase.execute` (`TransactionRepository.findAll`),
  `StandardizePayeeNamesUseCase.candidates` e `EditPayeesUseCase.transactionsOf` (`TransactionRepository.findAll`); o
  `PayeeRepository.payees()` do destino ficou (agora em `factAccountIdsOf`, etapa 6). Plano 104 → 86. Escala 9 → 6:
  `GET /api/review` 63/327 → 41/41, `GET /api/rules` 37/389 → 5/5, `GET /api/month/{period}` 71/335 → 49/49; `GET
  /api/payees` 38/302 → 46/91 (a janela) e `GET /api/overview` 32/296 → 11/22 (uma linha por mês com pendente).
- **Tempo dos fluxos** (soma das 60 classes `*FlowTest` no Surefire): 126,9 s antes, 131,2 s depois.
- **Pendências**: a janela das dicas em `GET /api/payees` → etapa 4 da #558 (a resposta da parada); `GET /api/overview`
  com uma linha por mês com pendente → etapa 9 da #558 (como o sensor de escala trata o agregado por mês e a janela); o comando repetido por conta acompanhada nas leituras da
  cobertura e do a receber (`balances`, `firstPostedOn`, `lastPostedOn`, uma por conta, como o `findByAccount` de antes)
  → aviso, fora das chaves da etapa 9; a tela da conta ainda lê as transações dela inteiras (`findByAccount`) → descartada
  (leitura pela chave da conta, que o ADR-0052, item 6, aceita, e que esta etapa não mudou); a tela da conta lê a
  cobertura no banco (3 a 4 comandos) e depois as transações dela inteiras → descartada (são comandos fixos, que não
  crescem com o histórico, e a cobertura fica uma só para a conta e para as acompanhadas); o `factAccountIdsOf` do destino roda o agregado do histórico inteiro a cada regra de favorecido
  gravada (uma linha por grupo, não por transação) e lê o cadastro de favorecidos → etapa 6 da #558 (o cadastro por
  pergunta); a soma em centavos no SQL passa por REAL (`round(valor * 100)`), exata para valores de duas casas abaixo
  de 2^53 centavos → resolvida (a conta nunca volta em `double`: o resultado é um inteiro que vira `BigDecimal` de
  escala 2); a leitura da contraparte copiada em `JdbcTallyRepository` (a do `JdbcTransactionRepository` é privada do
  `ledger`, e o `classification` não usa a `infra` dele) → descartada (seis colunas, conferidas pelo `TallyPersistenceTest`
  contra o Livro); as contas dos fatos contadas em dois lugares → resolvida aqui (`CounterpartyTally.factAccountIds`).

## 4. Sugestões e junções com consulta própria

**Revisar:** não — decisão do usuário.

### Objetivo
A sugestão de regra do painel e as sugestões de junção leem só as transações que a regra delas usa, com o mesmo
resultado na tela.

### Onde mexe
- `classification/application/suggestion/SuggestionsUseCase.java`: `forTransaction` (`:59`) e `joins` (`:88`).
- `classification/domain/suggestion/RuleSuggestions.java`: a "repetida" (`:164`) recebe as escolhas à mão do mesmo
  favorecido ou contraparte (sem janela, como hoje); a "pede regra" (`:117`) recebe as da janela de
  `RuleHints.WINDOW_DAYS`.
- `classification/domain/suggestion/RuleHints.java` (`:86`): a janela vira o período da consulta.
- `classification/domain/suggestion/JoinSuggestions.java` (`:61`): recebe os grupos de mesmo valor absoluto que têm par
  possível (as transações de mesmo valor absoluto com datas a até `REVERSAL_DAYS` uma da outra).
- `DismissalRepository` (`classification/application/suggestion/`): os descartes lidos pelas assinaturas pedidas.
- Os ports e a `infra` das consultas novas.

### Comportamentos
- Teste de domínio novo, que hoje falta (o mapa o mostrou): a "repetida" conta escolhas à mão de qualquer época (três
  de março sustentam a sugestão em novembro).
- Teste de domínio: as junções com só os grupos candidatos dão o mesmo que com todas as transações (os casos do
  `JoinSuggestionsTest` repetidos com a entrada filtrada).
- Fluxos: `GET /api/rules/suggestions?transactionId=` e `GET /api/join-suggestions` devolvem o mesmo que hoje.
- Tabela de escala: as duas rotas leem as mesmas linhas com pouco e com muito histórico.

### Decidido
- **Consulta própria com o mesmo resultado** (decisão do usuário): nenhuma janela nova; o comportamento é o de hoje.
- As junções olham o histórico inteiro por valor, mas só os pares que a regra aceita (até `TRANSFER_DAYS` ou
  `REVERSAL_DAYS`): a consulta junta a transação com as de mesmo valor absoluto em datas próximas, com índice se o plano
  pedir.

### Parar se
- A consulta das junções não conseguir ficar sem `SCAN` em `entry` ou `ledger_transaction` com um índice razoável.
- O resultado de algum caso do `JoinSuggestionsTest` ou do `RuleSuggestionsTest` mudar.

### Pronto quando
- `cd back && mvn -B clean install` verde; o teste novo da "repetida" e os das junções filtradas passam.
- A tabela de escala mostra as duas rotas sem crescer; o PR cola a tabela.
- O PR traz o tempo dos fluxos antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito**: o port `classification/application/suggestion/SuggestionCandidateRepository` (o
  `JdbcSuggestionCandidateRepository`) dá às duas rotas só o que a regra delas olha. **A sugestão de regra**
  (`SuggestionsUseCase.forTransaction`): as contrapartes distintas das classificadas à mão (de qualquer época) e das da
  janela (`RuleHints.windowStart`), um agregado; o cadastro (`PayeeRepository.findOwners` e o `Payees`) diz quais são a
  mesma do painel (o favorecido, ou o nome normalizado sem ele, para a repetida; a identidade, para o "pede regra"); as
  transações vêm pelos nomes informados delas (`withCounterpartyNames`), e o domínio filtra o resto. A janela só é lida
  com ao menos `RuleHints.MIN_MANUAL` escolhas à mão dela pelos nomes (sem elas o `RuleHints` não acharia motivo), e a
  transação que não pode ter sugestão (`RuleSuggestions.keyOf` vazio: mais de um fato, classificada pelo app, sem nome)
  não lê nada. O `RuleSuggestions.forTransaction` ganhou a forma com as duas listas à parte (`sameCounterparty` e
  `window`); a de antes passa a mesma lista às duas. **As junções** (`joins`): os grupos inteiros de mesmo valor absoluto
  com um par possível (`JoinSuggestions.candidates`, a referência em Java; `joinCandidates` no SQL: dois fatos únicos de
  transações diferentes que somam zero a até `JoinSuggestions.MAX_DAYS` dias, depois o grupo do valor), e os descartes
  dos pares que a regra aceita (`JoinSuggestions.signatures`). **Os descartes** (`DismissalRepository`): `find` pelas
  assinaturas e `findStartingWith` pelo começo delas (o intervalo da chave primária, numa consulta só); a sugestão de
  regra lê os de `REPEATED:<chave>:` e `NEEDS_RULE:<identidade>:`, e a lista de Favorecidos, os `NEEDS_RULE:` das
  identidades da janela (→ resolvida aqui, era a mesma leitura completa). A V24 põe os índices parciais dos fatos: pelo
  nome informado e pelo valor em centavos com a data.
- **Testes**: `RuleSuggestionsTest` (a repetida com três de março sustenta em novembro, sem janela; o "pede regra" só
  pela janela entregue à parte); `JoinSuggestionsTest` (todos os casos conferem que os grupos candidatos e os descartes
  dos pares aceitos dão o mesmo, e o caso novo dos grupos inteiros); `SuggestionCandidatesPersistenceTest` (o SQL das
  junções é o `JoinSuggestions.candidates`, e as junções dele são as de todas; as contrapartes e os nomes por escopo;
  os descartes por assinatura e por prefixo); `DemoFlowTest` (para cada transação da demonstração, a rota dá as
  sugestões do domínio sobre o histórico inteiro e todos os descartes, e as junções também).
- **Decisões**: os nomes vão como a fonte informou (o índice é sobre a coluna), um superconjunto que o domínio filtra; a
  contraparte sem nome entra pelo `IS NULL` (o favorecido achado pelo documento). Os grupos das junções vêm inteiros, de
  qualquer época, porque a ordem dos pares empatados depende da ordem dos grupos (o "Parar se" não disparou: nenhum
  caso mudou). As duas consultas de todas as épocas partem das contas, como as da etapa 3; nenhuma tem `SCAN` de tabela
  que cresce.
- **Relatório dos sensores** (`mvn -B clean install`, 1482 testes): 1088 → 1078 achados. Leitura
  completa 60 → 55: saíram `SuggestionsUseCase.forTransaction` e `joins` (`TransactionRepository.findAll` e
  `DismissalRepository.findAll`, quatro) e o `DismissalRepository.findAll(RULE)` da lista de Favorecidos; ficou o de
  `MERGE` (veja as pendências). Plano 86 → 82 (os `SCAN` das duas rotas). Escala 6 → 4: `GET /api/rules/suggestions`
  12/12 comandos e 37/301 linhas → 15/15 e 25/25; `GET /api/join-suggestions` 10/10 e 34/298 → 2/2 e 5/5. Comando
  repetido 936 → 937 (aviso).
- **Tempo dos fluxos** (soma das 60 classes `*FlowTest` no Surefire): 138,0 s antes, 139,3 s depois.
- **Pendências**: os descartes de junção de favorecidos na lista de Favorecidos (`ListPayeesUseCase`,
  `DismissalRepository.findAll(MERGE)`) → etapa 7 da #558 (a lista paginada calcula as junções da página); a janela das
  dicas em `GET /api/payees` (46 → 91 linhas, da parada da etapa 3) → etapa 9 da #558 (como o sensor de escala trata a
  janela fixa), sem mudança aqui: a lista olha todas as identidades da janela, não uma.

## 5. O que passa por todas, em lotes

**Revisar:** não — decisão do usuário.

### Objetivo
O que precisa passar por todas as transações anda em lotes de tamanho fixo por id, com memória constante; e o que só
mexe nas pendentes lê só as pendentes.

### Onde mexe
- `classification/application/Reclassifier.java`:
  - `reapply` (`:72`) lê só as pendentes (o que o `Classifier.reapply` muda; `ClassificationPropertyTest.java:143`);
  - `reapplyAll` (`:84`) e `refreshResolutions(null)` (`:141`) em lotes por id (keyset), lendo as resoluções do lote;
  - `refreshResolutions(ids)` (`:147`) sem o N+1: as transações e as resoluções dos ids em lote;
  - `refreshResolutionsOfCnpj` (`:156`) acha no SQL as transações do CNPJ (pelo favorecido com o identificador ou pela
    contraparte que informa o documento);
  - `classifyArrived` (`:114`) lê as candidatas a devolução (o mesmo valor absoluto, `RefundPairs`) em vez de todas.
- `classification/application/rule/EditRulesUseCase.java` (`preview`, `:177`; `previewDelete`, `:186`) e
  `classification/application/correction/CorrectTransactionUseCase.java` (`preview`, `:205` e `:239`): a prévia
  (`RulePreview`) soma lote a lote, com o mesmo relatório.
- `boot/application/migration/MigrateFromV0UseCase.java` e `boot/application/demo/SeedDemoUseCase.java`: o que leem
  inteiro, em lotes.
- `classification/infra/resolution/ResolutionsOnStartup.java`: a subida pelo caminho em lotes.
- `TransactionRepository`/`JdbcTransactionRepository` e `ResolutionRepository`/`JdbcResolutionRepository`: a leitura por
  lote (`id > ? ORDER BY id LIMIT ?`) e por ids.

### Comportamentos
- Propriedade (jqwik): reaplicar e refazer as resoluções em lotes dá o mesmo que de uma vez, para qualquer tamanho de
  lote (inclusive 1).
- Fluxos: editar uma regra muda o que muda hoje (`ClassifiedStaysFlowTest`), a prévia mostra o mesmo relatório, a
  devolução que chega junta com a saída antiga (`RefundFlowTest`), o CNPJ que ganha nome dá nome às transações dele
  (`CompanyEventFlowTest`).
- O comando repetido do `refreshResolutions(ids)` (o `findById` e o `resolutions.find` num laço) some do `resumo.md`.

### Decidido
- **Filtro e lotes** (decisão do usuário): nada de teto que recusa; o lote tem tamanho fixo numa constante.
- A prévia continua sobre o histórico inteiro (é o que ela mostra), somando por lote.
- A #512 decide depois: esta etapa não muda o que a resolução guarda nem quando é refeita.

### Parar se
- A prévia precisar de duas passadas pelo histórico e o relatório mudar com o tamanho do lote.
- A semente da demonstração ficar mais de 20% mais lenta.

### Pronto quando
- `cd back && mvn -B clean install` verde; a propriedade dos lotes passa.
- O `resumo.md` não tem mais `Reclassifier`, `EditRulesUseCase.preview`, `CorrectTransactionUseCase.preview`,
  `MigrateFromV0UseCase` nem a semente na leitura completa; o PR cola o antes e o depois.
- O PR traz o tempo dos fluxos e da semente da demonstração antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito**: `Reclassifier.inBatches` (a paginação pela chave: `id > ? ORDER BY id LIMIT ?`, lote de `Reclassifier.BATCH` = 500)
  e as leituras novas dos ports: `TransactionRepository.findBatch`/`findPendingBatch` (as pendentes pela conta "A
  classificar") e `findByFact` (as candidatas a original de uma devolução: mesmo valor em centavos pelo índice da V24, na
  conta, até o dia), `AccountRepository.findBatch` e `ResolutionRepository.transactionsOfDocument`. O
  `ResolutionRepository.findAll` saiu. `reapply` lê só as pendentes; `reapplyAll` e `refreshResolutions(null)` (a subida, a
  demonstração, a migração) andam em lotes, cada um com o `classifierFor` do lote; `refreshResolutions(ids)` lê por
  `findByIds` e as resoluções do lote por `findByTransactions` (o N+1 acabou); `refreshResolutionsOfCnpj` acha no SQL as
  candidatas (a resolução gravada dos favorecidos do CNPJ e o documento informado sem máscara, pelo índice da V25) e o
  classificador decide; `classifyArrived` lê as chegadas e, para cada devolução, só as saídas candidatas. A prévia
  (`EditRulesUseCase.preview`/`previewDelete`, `CorrectTransactionUseCase.preview`) soma lote a lote em
  `PreviewReport.Combined` (cada lote com o cadastro de agora e o simulado dele; a origem da correção entra em todo lote);
  a migração lê as contas em lotes (`accountsWhere`) e os donos dos nomes por `findOwners`, no lugar de `payees()`.
- **Testes**: `BatchesPropertyTest` (jqwik: cada transação é visitada uma vez, em ordem de id, para qualquer lote, até 1),
  `BatchesFlowTest` (a prévia da regra e da correção é igual para lotes de 1, 2, 3, 4, 9 e 1000; reaplicar e refazer em
  lotes de 1 não mudam o que já está certo), `JdbcTransactionRepositoryTest` (lotes, pendentes, candidatas da devolução),
  `ClassificationPersistenceTest` (o CNPJ pelo favorecido gravado e pelo documento com e sem máscara); os fluxos
  `ClassifiedStaysFlowTest`, `PreviewFlowTest`, `RefundFlowTest` e `CompanyEventFlowTest` seguem sem mudar a expectativa.
  O `FullReadSensorTest` confere que `Reclassifier`, as duas prévias e a `MigrateFromV0UseCase` saíram.
- **Decisões**: a V25 põe o índice parcial do documento do fato (a expressão tira `. / - ` e espaço, como o
  `PayeeIdentifier.normalizedDocument` para os documentos completos); o filtro do banco é superconjunto e o domínio
  decide. A prévia da correção sempre inclui a origem no classificador do lote, de onde sai o favorecido ou a regra dela.
- **Relatório dos sensores** (`mvn -B clean install`): 1078 → 820 achados. Leitura completa 55 → 42 (saíram
  `Reclassifier`, as duas prévias e a `MigrateFromV0UseCase`); plano 82 → 27; escala igual (4 rotas, as da etapa 9);
  comando repetido 937 → 747 (aviso).
- **Tempo dos fluxos** (soma das classes `*FlowTest` no Surefire): 127,4 s antes (60 classes), 139,8 s depois (61, com a
  nova; a máquina oscila). **Semente da demonstração** (`semeada em … ms`, jar da entrega contra o da branch, 4+4 subidas
  alternadas): 1,6–1,9 s nos dois, sem diferença.
- **Pendências**: o `GET /api/review` sem mês, a janela de `GET /api/payees`, o uma-linha-por-mês de `GET /api/overview` e
  `POST /api/review/{id}` (89 → 353 linhas) → etapa 9 da #558 (os sensores de escala); o resto da leitura completa →
  etapas 6, 7 e 8 como no plano.

## 6. Os cadastros por pergunta

**Revisar:** não — decisão do usuário.

### Objetivo
Quem lê um cadastro para fazer uma pergunta faz a pergunta no SQL: `EXISTS` no lugar de `findAll().anyMatch`, a conta
pelo id ou pelo nome, os ancestrais por consulta recursiva, e uma leitura por operação.

### Onde mexe
- `ledger/infra/account/TrackedAccounts.java` (`:60`, `:72`) e `classification/infra/payee/TrackedPayees.java` (`:53`):
  `EXISTS`.
- `classification/application/payee/EditPayeesUseCase.java` (`:77`, `:114`, `:134`, `:147`, `:180`, `:209`, `:229`,
  `:230`, `:258`, `:283`): as regras do favorecido por favorecido, o favorecido pelo identificador ou nome, uma leitura
  por operação.
- `ledger/application/account/ReceivableAccounts.java` (`:35`, `:47`), `CreateAccountUseCase.java` (`:47`),
  `UpdateAccountUseCase.java` (`:37`, `:44`, `:49`), `MoveAccountUseCase.java` (`:29`): o nome livre por `EXISTS`, os
  filhos e os ancestrais por consulta (recursiva para mover). O `ChartOfAccounts` recebe só o pedaço do plano que a
  invariante usa (o ramo de quem move, os irmãos de quem nasce).
- `sources/application/sync/SyncApplier.java` (`:165`): a conta nova sem reler as contas.
- `insights/application/coverage/CoverageReader.java` (`:65`) e `insights/application/receivable/GetReceivablesUseCase.java`
  (`:48`): as acompanhadas e as a receber por consulta.
- `classification/application/rule/EditRulesUseCase.java` (`:153`, `:192`), `CorrectTransactionUseCase.java` (`:342`),
  `SplitBillUseCase.java` (`:159`): as regras pela pergunta (as do favorecido, a do topo).
- `insights/application/month/GetMonthUseCase.java` (`:51`), `trend/GetTrendsUseCase.java` (`:67`),
  `recurring/GetRecurringUseCase.java` (`:64`, `:77`, `:78`): as contas pelos ids que o mês usa; os descartes pelas
  assinaturas pedidas.
- `sources/application/connection/ConnectionsUseCase.java` (`:29`) e `sync/SyncConnectionUseCase.java` (`:90`): as
  conexões com limite (a lista do Sistema paginada como o Histórico; a sincronização de todas em lotes).
- `classification/web/payee/PayeeController.java` (`:106`): os nomes de empresa só dos CNPJs da resposta.

### Comportamentos
- Fluxos: criar, renomear, mover, arquivar e restaurar conta, juntar e separar favorecido, sincronizar uma conta nova e
  as telas do Mês, Tendências, Recorrentes, a receber e cobertura dão o mesmo que hoje.
- Teste de domínio do `ChartOfAccounts` com o pedaço do plano: mover para um descendente continua recusado, o nome
  repetido continua recusado.
- O `resumo.md` não tem mais nenhuma das classes desta etapa na leitura completa.

### Decidido
- A invariante do plano de contas recebe o que ela precisa (o ramo, os irmãos), não o plano inteiro (decisão do usuário:
  nenhuma leitura completa é legítima, nem o `ChartOfAccounts`).
- A lista de conexões do Sistema pagina como o Histórico (`HistoryController.java:31`, `limit`/`offset`).

### Parar se
- Alguma invariante do `ChartOfAccounts` precisar do plano inteiro por regra de negócio.
- A consulta recursiva dos ancestrais não rodar no SQLite do sqlite-jdbc.

### Pronto quando
- `cd back && mvn -B clean install` verde; os testes de domínio do `ChartOfAccounts` passam.
- A seção de leitura completa do `resumo.md` só tem o que as etapas 7 e 8 tiram (as listas de Favorecidos, Regras e o
  plano de contas); o PR cola o antes e o depois.
- O PR traz o tempo dos fluxos antes e depois.
- `node tools/verificar.mjs` verde.

### Handoff

- **Feito**: o `AccountRepository` responde por pergunta (`findNameCandidates`, `hasChildren`, `findChildren`, `findSiblings`,
  `nextPosition`, `findTopLevelOfType`, `findTracked`, `findChildrenOfType`), e criar, renomear, arquivar, restaurar e mover
  conta, o racha (`ReceivableAccounts`) e o desfazer (`TrackedAccounts`) usam só o pedaço do plano que a invariante lê: o
  `ChartOfAccounts` não mudou, recebe a lista menor (os nomes de mesmo comprimento, as filhas, a mãe, as irmãs). O
  `RuleRepository` ganhou `findByPayee`, `existsWithPayee`, `findByIds`, `findByPriorityBetween`, `minPriority`,
  `maxPriority` e `count`; `EditPayeesUseCase`, `SplitBillUseCase`, `TrackedPayees` e `CorrectTransactionUseCase` perguntam
  por favorecido ou pelo topo em vez de ler todas. O `PayeeRepository.payees()` saiu: `owning(identificadores)` monta o
  retrato só dos donos. Mês, Tendências e Recorrentes leem as contas pelos ids que o mês usa
  (`MonthSummary.accountIds`) e os descartes pelas chaves pedidas (`RecurringDismissalRepository.findAmong`);
  `CoverageReader` e a receber leem `findTracked`/`findChildrenOfType`; a conta nova da sincronização pergunta o nome a cada
  tentativa (`AccountNames.suggest` com predicado); as conexões saem por página (`GET /api/connections?limit&offset`) e a
  sincronização de todas anda em lotes de 50 por id.
- **Testes**: `JdbcAccountRepositoryTest` e o novo `RulesQuestionsPersistenceTest` (as perguntas do SQL);
  `FullReadSensorTest` confere que `TrackedAccounts`, `TrackedPayees`, `EditPayeesUseCase`, `ReceivableAccounts`,
  `CoverageReader` e `SyncApplier` saíram; os fluxos existentes passam sem mudar a expectativa.
- **Decisões**: (1) a lista de conexões pagina com `limit`/`offset` e devolve o mesmo array, sem `total` (o plano dizia "como
  o Histórico"; a tela não muda e o teto é 200); (2) regra nova no topo recebe a menor prioridade menos 1, sem renumerar as
  outras (a ordem efetiva é a mesma; só os números mudam); (3) pôr uma regra acima de outra (`EditRulesUseCase.putAbove`) só
  reatribui as prioridades entre as duas; (4) o nome da conta é comparado por candidatas de mesmo comprimento no SQL e pelo
  domínio sem diferenciar caixa, porque o SQLite só dobra a caixa do ASCII; (5) `reorder` lê as regras pelos ids do pedido e
  confere o total por `count()`.
- **Relatório dos sensores** (`mvn -B clean install`): 820 → 761 achados. Leitura completa 42 → 8; plano 27 e escala 4,
  iguais (etapa 9); comando repetido 747 → 722 (aviso). A seção de leitura completa só tem Favorecidos, Regras e plano de
  contas, além de `SearchTransactionsUseCase` (plano de contas) e `ReviewUseCase.ofTheMonth` (a Revisar sem mês).
- **Tempo dos fluxos**: 130,7 s antes, 130,4 s depois (61 classes `*FlowTest`).
- **Pendências**: `SearchTransactionsUseCase` (`:102`, `:127`) lê o plano de contas para o filtro por categoria → etapa 8;
  `ReviewUseCase.ofTheMonth` (`findAll` sem mês) → etapa 9; `ListPayeesUseCase`, `StandardizePayeeNamesUseCase` e
  `EditRulesUseCase.list` → etapa 7; `ListAccountsUseCase` → etapa 8; `PayeeController:106` já lê só os CNPJs da resposta →
  descartada (já limitado na etapa 5); o `npm test` e o lint do front não rodaram (só o `schema.d.ts` mudou) → CI.


## 7. Favorecidos e Regras paginados no servidor

**Revisar:** não — decisão do usuário.

### Objetivo
A lista de Favorecidos e a de Regras passam a pedir a página, a busca e os filtros ao servidor, com as contagens dos
filtros vindas do servidor; o que se vê não muda.

### Onde mexe
- `classification/web/payee/PayeeController.java` (`GET`, `:109`) e `classification/web/rule/RuleController.java`
  (`GET`, `:80`): `limit`, `offset`, a busca e o filtro, e a resposta com o total e as contagens de cada filtro.
- `classification/application/payee/ListPayeesUseCase.java` e `classification/application/rule/EditRulesUseCase.java`
  (`list`): a página, a busca e o filtro no SQL.
- Front: `front/src/app/learned/learned-page.ts` (`:136`, `:137`, `:203`, `:209`) e `front/src/app/rule/rules-page.ts`
  (`:45`, `:46`, `:62`, `:75`) trocam o `pageSlice` e o filtro em memória pela página do servidor, com a página na URL
  (`urlPage`) como hoje; `front/src/app/api/classification-api.ts`; `contrato/openapi.json` e `schema.d.ts`.

### Comportamentos
- Fluxos: a busca e cada filtro (os chips de Favorecidos: "Juntar?" e os outros; os de Regras: "Desligadas", "Sem uso")
  devolvem os mesmos itens de hoje, página a página, e as contagens são as de hoje.
- Specs do Vitest: a troca de página, de filtro e de busca pede a página nova; a busca volta à página 1
  (`resetPageOnChange`).
- Tabela de escala: `GET /api/payees` e `GET /api/rules` com orçamento de linhas igual nas duas medidas.

### Decidido
- **Paginar no servidor** (decisão do usuário), com `limit`/`offset` como o Histórico.
- O desenho é o de hoje: as duas telas já paginam no front com o `app-pagination` e os chips com contagem; nenhum
  artboard novo. Os prints do `comprovar-pr` mostram as telas iguais, em 1440×900 e 390×844.
- A busca casa como hoje (as mesmas colunas, sem acento e sem caixa); a regra de casamento vai para o SQL com a mesma
  normalização (`CounterpartyNames.key` aplicado ao termo em Java).
- **Emenda (decisões do usuário nas paradas, com a autonomia dada em 15/11):** Regras ordenam e paginam no SQL (a
  especificidade como soma de `CASE`), com `position` por regra, `GET /api/rules/{id}` e subir/descer por
  `PUT /api/rules/{id}/move` (`delta` e escopo `ALL`/`PAYEE`/`GENERAL`); a busca de Regras e o filtro "Sem uso" varrem em
  lotes de 200 pela mesma ordem. Favorecidos seguem a opção B: a lista derivada continua montada em memória (cadastro
  em lotes de 200) e a busca, o filtro e a página se aplicam a ela, sem tabela nova; a página traz as regras de cada
  favorecido, as regras gerais vêm limitadas às 50 primeiras, e `focus` devolve a página de um favorecido. O ↑/↓ e o
  painel valem só na página aberta. O "Juntar?" fica em Java, e o modelo de leitura que o tiraria de lá é a #574.

### Parar se
- Algum filtro de hoje depender de algo que só o Java calcula sobre a lista inteira e não couber numa consulta.
- A busca no SQL der resultado diferente da de hoje em algum caso dos fluxos ou das specs.

### Pronto quando
- `cd back && mvn -B clean install` verde; `npm test` e `npm run lint` verdes em `front/`.
- Os prints do `comprovar-pr` das duas telas (com busca, com filtro, na página 2) em 1440×900 e 390×844.
- `node tools/e2e/rodar.mjs` verde.
- O `resumo.md` não tem mais `ListPayeesUseCase` nem `EditRulesUseCase.list` na leitura completa.
- `node tools/verificar.mjs` verde.

### Handoff

- **Decisões** (o usuário deu autonomia depois de quatro paradas; valeram as recomendadas): Regras ordenam, pesquisam e
  paginam no SQL (a especificidade é a soma de um `CASE` por condição, a mesma do `Rule.Conditions.specificity`), com o
  lugar de cada regra na ordem inteira (`position`, uma consulta `ROW_NUMBER()` só dos ids da página). Subir e descer
  viram `PUT /api/rules/{id}/move` (`delta` e `scope`: `ALL`, `PAYEE` ou `GENERAL`): o servidor acha a vizinha por uma
  consulta e troca a prioridade só entre as duas (`putAbove`); o `PUT /order` fica na API, sem uso da tela. Favorecidos
  seguem a opção B: a lista continua montada em memória pelos agregados, com o cadastro lido em lotes de 200
  (`PayeeRepository.findAfter`), e a busca, o filtro e a página são aplicados a ela; a página já traz as regras de cada
  favorecido, e as regras gerais vêm limitadas às 50 primeiras (com o total e a faixa "mais regras: Todas as regras").
  O "Juntar?" ficou como era (calculado em Java); só a leitura dos descartes passou a pedir as assinaturas dos pares
  candidatos (`DismissalRepository.find`) em vez de ler a tabela.
- **Feito**: `GET /api/rules` e `GET /api/payees` devolvem uma página (`limit` até 200, `offset`, `q`, `filter`), com o
  total e as contagens; `GET /api/rules/{id}` (o diálogo e a gaveta pedem a regra que a transação seguiu, não a lista).
  Front: `RulesPage` e `LearnedPage` pedem a página ao servidor (a busca espera 250 ms, `debouncedSearch`), e o ↑/↓ percorre
  só a página aberta (trocar de página fecha o painel); a URL `?favorecido=` pede `focus` e o servidor devolve a página
  dele. `FullReadSensorTest` agora exige que `ListPayeesUseCase` e `EditRulesUseCase` não leiam tabela inteira.
- **Testes**: `RulePageFlowTest`, `PayeePageFlowTest` (um cenário cada, o banco é um só por classe); os specs das duas
  telas simulam o servidor; saíram os specs de `moveInGroup`, `groupRules`, `matchesFilter` e `matchesQuery`
  (o servidor decide, e os fluxos cobrem).
- **Pegadinhas**: os fluxos antigos leem `{items}` da página (os helpers `list()` desembrulham); os seletores de
  favorecido (`split-dialog`, `rule-dialog`) ainda precisam da lista inteira e a leem página a página
  (`ClassificationApi.payees()`) → #573 (o seletor sob demanda). O ↑/↓ entre páginas e o painel aberto numa página que
  saiu eram do cálculo no front: mudou, como decidido. A busca de Regras casa a frase e o nome da conta de destino (não o
  caminho completo da conta); a de Favorecidos, o nome, os identificadores e as contas de destino.
- **Prints**: a demonstração tem 40 favorecidos e 32 regras, uma página só; os prints mostram a busca e os filtros nas duas
  telas (1440×900 e 390×844), e a página 2 fica coberta pelos specs (`rules-page.spec.ts` e `learned-page.spec.ts`, com 120
  itens) → descartada (a demo não tem dados para a segunda página).
- **Pendências descobertas**: o seletor de favorecido com a lista inteira → #573; Favorecidos ainda monta a lista toda em
  memória a cada página (opção B) e o "Juntar?" é O(n²) → #574 (modelo de leitura do favorecido, junto com a
  decisão sobre guardar os pares).

## 8. O plano de contas sob demanda

**Revisar:** não — decisão do usuário.

### Objetivo
O front deixa de carregar todas as contas: os nomes vêm de um cache por id, o seletor de categoria busca no servidor por
nível e por texto, e a tela Categorias pagina.

### Onde mexe
- `front/src/app/ledger/account-store.ts`: o `AccountStore` vira cache por id; `get(id)` junta os ids que faltam e busca
  em lote (`GET /api/accounts?ids=…`, com teto de ids por chamada); `all`, `options` e `tracked` saem ou passam a pedir
  ao servidor. Os 19 arquivos que o usam (`shared/ui/category-picker.ts`, `shared/undo.ts`, `category/categories-page.ts`,
  `trend/trends-page.ts`, `review/review-page.ts`, `recurring/recurring-page.ts`, `app.ts`, `system/sync.ts`,
  `system/connections-section.ts`, `transaction/transactions-page.ts`, `transaction/split-dialog.ts`,
  `transaction/month-page.ts`, `transaction/transaction-drawer.ts`, `rule/rules-page.ts`, `rule/rule-editor.ts`,
  `rule/rule-dialog.ts`, `learned/learned-page.ts`, `shared/ui/components-page.ts`) se ajustam.
- `front/src/app/shared/ui/category-picker.ts` e `.html`: sem busca, as categorias de topo da direção e os filhos ao
  expandir (`GET /api/accounts/options?direction=&parent=`); com busca, as que casam até um limite (`q=`, `limit=`).
- `front/src/app/category/categories-page.ts` e `.html`: a árvore achatada (topo e filhos na ordem de hoje) em páginas de
  `PAGE_SIZE` linhas, com o `app-pagination` no fim; as arquivadas, nas últimas páginas.
- `ledger/web/account/AccountController.java`, `ledger/application/account/ListAccountsUseCase.java` (`:30`),
  `AccountRepository`/`JdbcAccountRepository`: por ids, por nível, por busca, a página da árvore (keyset pela posição), as
  acompanhadas da barra lateral com limite e "ver todas".
- `front/src/app/api/ledger-api.ts` (`:14`), `contrato/openapi.json`, `schema.d.ts`.

### Comportamentos
- Fluxos: as rotas novas (por ids, por nível, por busca, a página da árvore) devolvem o que o plano de contas de hoje
  mostraria naquela posição.
- Specs do Vitest: o cache pede só os ids que faltam e uma vez; o seletor expande um topo e busca por texto; a tela
  Categorias troca de página; toda alteração de conta invalida o cache (como hoje recarrega a lista).
- Jornadas em `tools/e2e/`: classificar pela busca do seletor; criar categoria pelo "Buscar ou criar"; mover uma
  categoria na tela Categorias.
- O `resumo.md` não tem mais `ListAccountsUseCase` na leitura completa.

### Decidido
- **Cache por id** para os nomes (decisão do usuário): as views continuam trazendo ids; o contrato delas não muda.
- **Nível e busca no servidor** no seletor (decisão do usuário): o visual do seletor é o de hoje (o "Buscar ou criar", os
  grupos por topo, a seta para expandir).
- **Paginada por linhas** na tela Categorias (decisão do usuário): o visual de cada linha não muda; o `app-pagination`
  no fim, como em Favorecidos e Regras. Desenho: o da tela de hoje com a paginação das Regras; sem artboard novo, os
  prints em 1440×900 e 390×844.
- A barra lateral mostra as contas acompanhadas até um limite, com "ver todas" levando à tela das contas (decisão do
  usuário: toda lista tem limite).

### Parar se
- Alguma tela precisar do plano inteiro para uma conta que não cabe no cache por id (uma soma por árvore feita no front).
- O seletor por nível não conseguir mostrar o "transferência" (as contas suas) como hoje.
- O desenho de alguma tela mudar além da paginação da tela Categorias.

### Pronto quando
- `cd back && mvn -B clean install` verde; `npm test`, `npm run lint` e `npm run format:check` verdes em `front/`.
- `node tools/e2e/rodar.mjs` verde, com as jornadas novas.
- Os prints do `comprovar-pr` do seletor (sem busca, expandido, com busca), da tela Categorias (página 1 e a última, com
  as arquivadas) e da barra lateral, em 1440×900 e 390×844.
- `node tools/verificar.mjs` verde.

### Handoff

- **Decisões**: o contrato dá a forma; o que ele deixou aberto foi decidido assim (sem ninguém na frente, pelo desenho que
  menos muda o que se vê). `GET /api/accounts` virou uma página (`limit` até 200, `offset`) com filtros (`klass`, `type`,
  `ids`, `parentId`, `children`, `tracked`); com `ids` (até 100) devolve também as mães, para o rótulo "Lazer › Futebol"
  vir num pedido só. O seletor ganhou `/options/tops` (as de topo de uma classe, com quantas filhas ativas têm),
  `/options/children?parent=…`, `/options/own` e `/options/search` (o caminho inteiro, em lotes de 200 pelo `findBatch`,
  com o `exact` que esconde o "Criar"); a tela Categorias, `/tree` (a árvore das ativas, cada linha com o lugar entre as
  irmãs `rank`/`siblings`, e depois as arquivadas). A busca de contas casa como a do front casava (`normalize` das regras).
- **Feito**: back (`AccountFilter`, `AccountOptionsUseCase`, `AccountTreeUseCase`, `ListAccountsUseCase` por página/ids; a
  busca de transações lê só as contas das contrapartidas, não o plano). Front: `AccountStore` é um cache por id (`get` e
  `label` juntam os ids que faltam num pedido em lote; toda alteração renova o cache e sobe `version`); `AccountOptions`
  (`ledger/account-options.ts`) carrega as de topo e as filhas só ao abrir a mãe; o `CategoryPicker` usa a busca do servidor
  (espera 120 ms; "Buscando…" até a resposta, para o ↵ não criar com o texto velho); a tela Categorias pagina por linhas
  (`app-pagination`, página na URL) e recarrega com a `version`; o filtro de categoria de Transações, o seletor de contas
  acompanhadas da regra e as contas a receber do racha pedem o que precisam. `FullReadSensorTest` agora exige que
  `ListAccountsUseCase` e `SearchTransactionsUseCase` não leiam o plano inteiro.
- **Testes**: `AccountsOnDemandFlowTest` (ids com mães, tops, filhas, suas contas, busca e exato, a árvore em páginas com as
  arquivadas por último, a lista sempre em página); specs do front com `flushAccountRequests` (`ledger/testing.ts`), que
  responde as rotas novas como o servidor; jornadas novas em `tools/e2e/categorias.e2e.mjs` (classificar pela busca, criar
  pelo "Buscar ou criar", mover na tela Categorias) e `buscarCategoria` em `suporte.mjs` (as jornadas esperam a resposta da
  busca antes do ↵).
- **Pegadinhas**: a busca do seletor agora é assíncrona, então quem digita e dá ↵ sem esperar não escolhe nada (as jornadas
  e os specs esperam). No catálogo (`/componentes`), a categoria criada fica só no cache e não entra na lista (ela vem do
  servidor). `ensureLoaded` e `AccountStore.all/options/tracked` saíram.
- **Pendências descobertas**: a "barra lateral com as contas acompanhadas e 'ver todas'" do contrato não existe no app (a
  barra mostra as Visões, o A fazer e o Sistema; as contas aparecem no Início, por outra rota) → descartada (nada a
  limitar). `ReviewUseCase.ofTheMonth` e `StandardizePayeeNamesUseCase.candidates` ainda leem uma tabela inteira no
  sensor de leitura completa → não são do plano de contas; ficam para a etapa 9 resolver ou excetuar → #558 (etapa 9).

## 9. Os sensores em falha

**Revisar:** não — decisão do usuário.

### Objetivo
A chave passa a ser por sensor, e a leitura completa, o plano e a escala passam a reprovar o CI, sem exceções; as rotas
quentes ganham orçamento fixo de comandos.

### Onde mexe
- `back/src/test/java/dev/financas/boot/support/sensors/SensorMode.java`: uma chave por sensor (leitura completa, plano e
  escala em `FAIL`; comando repetido em `WARN`, com o comentário de que a #565 a vira).
- `back/src/test/java/dev/financas/FullReadSensorTest.java`: a regra passa a reprovar o `findAll` de um port **e** todo
  método de interface em `..application..` que devolve coleção (`List`, `Set`, `Map`, `Collection`, `Stream`) sem
  parâmetro (ADR-0052, item 6); o `PayeeRepository.payees()` e o `CompanyNames` saem da lista de "outras leituras" se não
  existirem mais; `EXCEPTIONS` continua vazia.
- `back/src/test/java/dev/financas/boot/support/sensors/ScaleSensor.java` e `boot/web/scale/ScaleFlowTest.java`: o
  orçamento de comandos de cada rota quente, fixado no teste com o número medido depois das etapas 1 a 8; achado quando a
  rota passa do orçamento ou lê mais linhas com muito histórico.
- O que o sensor do plano ainda apontar: o índice que falta, numa migração nova em `db/cofre`.
- `.github/workflows/ci.yml`: o passo "Sensores do banco" diz quais sensores reprovam e quais só avisam.
- `docs/desenvolvimento.md`, seção "Sensores do banco": a chave por sensor e os orçamentos.

### Comportamentos
- Autotestes: a fixture que chama um port sem parâmetro que devolve lista reprova o `FullReadSensorTest`; a rota de
  fixture que passa do orçamento reprova o `ScaleSensorTest`; os autotestes de hoje continuam passando.
- Com a chave em falha, `mvn -B clean install` verde: as seções de leitura completa, do plano e de escala do `resumo.md`
  dizem "Nenhum achado"; a de comando repetido segue avisando.

### Decidido
- **Chave por sensor** (decisão do usuário; ADR-0052, item 3, emendado): o comando repetido fica em aviso, com a #565.
- **Orçamento de comandos fixo e linhas iguais** (decisão do usuário): uma consulta a mais numa rota quente reprova mesmo
  sem crescer.
- Lista de exceções vazia (decisão do usuário: nenhuma leitura completa é legítima).

### Parar se
- Sobrar um achado de leitura completa, do plano ou de escala que nenhuma etapa anterior previu: parar e perguntar na issue
  (não entra exceção).
- Alguma rota quente variar de comandos entre execuções (o orçamento ficaria instável).

### Pronto quando
- `cd back && mvn -B clean install` verde com a chave em falha; o `resumo.md` sem achados de leitura completa, do plano e
  de escala; o PR cola o `resumo.md` inteiro.
- Trocando localmente um método de port por um que lê tudo, o build reprova (o PR diz que foi feito).
- O PR traz o tempo dos fluxos antes (o de `0db098c`) e depois da entrega inteira.
- `node tools/verificar.mjs` e `node --test tools/*.test.mjs` verdes.

### Handoff

- **Feito**: `SensorMode` com uma chave por sensor (`FULL_READ`, `PLAN` e `SCALE` em `FAIL`; `REPEATED` em `WARN`, com a
  #565) e o relatório com o modo de cada seção; `GET /api/review` exige o mês (`ReviewUseCase` sem `findAll`; contrato e
  `schema.d.ts` regenerados); `StandardizePayeeNamesUseCase` lê o cadastro em lotes (`findAfter`); o plano em zero (o
  `load` do `JdbcTransactionRepository` filtra por `t.id IN (SELECT …)`, o `JdbcChangeHistory` troca o `OR :upTo IS NULL`
  por `id <= :upTo`); o `ScaleSensor` com orçamento fixo de comandos por rota (`ScaleFlowTest.BUDGET`, os números
  medidos nas duas classes de escala, estáveis em duas execuções) e a rota sem orçamento como achado. A regra do
  `FullReadSensorTest` vale para todo método sem parâmetro de um repositório (`…Repository` em `..application..`) que
  devolve coleção de entidades (com `id()`); o agregado do banco (`TallyRepository`) e o que não é do banco
  (`BackgroundPublications`, `ReleaseCatalog`) ficam de fora pela regra, sem lista de exceções. Os dois métodos de
  conta que sobravam ganharam chave: `findSystemAccounts(codes)` e `findByTypes(types)` (no lugar de `findTracked()`).
  Escala: `spendingCounters` da busca agrega por conta e sinal no SQL (7→62 linhas, a página de 50, listada em
  `ROWS_MAY_GROW`); `OpeningBalances.refresh` (o `POST /api/review/{id}` lia todas as transações da conta) soma o saldo
  e acha o primeiro dia no banco (`balance`, `firstPostedOnExcept`) e traz só as candidatas a abertura
  (`findOpeningCandidates`), com `OpeningBalance.forAnchor` sobrecarregado para receber a soma (89→67 linhas, 353→67
  com muito histórico).
- **Decisões** (a resposta A da parada): a regra de leitura completa é a dos repositórios que devolvem entidades; as
  rotas `GET /api/payees` (janela fixa de 90 dias), `GET /api/overview` (um agregado por mês) e `GET /api/transactions/search`
  (uma página) podem ler mais linhas, cada uma com o motivo em `ScaleFlowTest.ROWS_MAY_GROW`; comando a mais continua
  reprovando.
- **Tempo e verificação**: `mvn -B install -Dskip.installnodenpm -Dskip.npm` verde (1500 testes, 3 min 14 s no ambiente
  de nuvem); o `resumo.md` sai só com a seção "Comando repetido" (772 achados, em aviso, da #565). O tempo "antes" de
  `0db098c` não foi medido nesta sessão (→ descartada: a sessão não tem o commit antigo montado; o "depois" está aqui). Trocar um método de port por um que lê tudo reprova: o
  `FullReadSensorTest` prova com a fixture `WholeListRepository` (→ resolvida aqui).
- **Pendências**: o comando repetido nas gravações (→ #565, já aberta); `AnchorsUseCase`/`LinkedFacts`/
  `GetAccountActivityUseCase` seguem lendo as transações de uma conta (limitadas pela chave, a conta; não reprovam) (→ descartada: a conta é a chave, e o sensor não as acusa). O `GET /api/review`
  passou a exigir o mês (→ resolvida aqui: contrato e `schema.d.ts` regenerados, `docs/api.md` atualizado).
