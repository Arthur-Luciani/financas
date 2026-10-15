---
fase: R5
status: concluida
pr: 10
depende: [R3, R4]
---

# R5 — Leituras

## Objetivo
As telas de consulta do v0 sobre o Livro novo: Mês, Transações, Conta (agora com patrimônio),
Tendências, Recorrentes e o "A fazer", usando **cobertura** no lugar de meses importados
(ADR-0014, item 11).

## Escopo
Tudo em `dev.financas.insights`, lendo `ledger` e `classification`.

- **Mês**: gasto do dia a dia e com extraordinários por categoria (contas de despesa, total da
  mãe = soma das partes, ADR-0003), receitas por categoria, reembolso abatendo o gasto, "Sobrou",
  pendentes (de classificação e de status), transferências fora. Mês pela data da operação.
- **Transações**: lista do período com busca e filtros (categoria, natureza, extraordinário,
  pendente), lançamentos de cada transação, contraparte e meio.
- **Conta**: por conta acompanhada, saldo calculado (efetivado e com pendentes), última âncora e
  divergência, curva diária, livro mês a mês (saldo inicial, entradas, saídas, saldo final),
  destaques; **patrimônio** = ativos − passivos.
- **Tendências** (ADR-0013): janela de 6/12 meses, por categoria, médias e variação; mês sem
  cobertura nulo e fora das médias.
- **Recorrentes** (ADR-0007): `RecurringDetector` portado sobre transações de gasto; identidade do
  grupo (regra que dá nome, favorecido, chave); "não é recorrente".
- **A fazer / Visão geral**: a revisar por mês; contas sem dados desde uma data (conexão com erro
  ou desatualizada); divergências de saldo.
- API de cada leitura.
- *(R2)* O saldo filtra em SQL e soma em `BigDecimal` no Java (`sum()` do SQLite sobre `TEXT` passa
  por `REAL`): medir com as somas do Mês e da Conta, e decidir (somar em centavos inteiros no SQL,
  por exemplo) se pesar.

**Testes**
- Domínio em TDD para os cálculos puros (resumo do mês, detector de recorrentes, cobertura,
  curva). Os testes do v0 (`RecurringDetectorTest` e os de API de Mês, Tendências e Conta) são a
  referência de comportamento.
- Fluxos via HTTP com um Livro montado por fixture: o mesmo mês dá os mesmos números no Mês e nas
  Tendências; transferência e estorno fora do gasto; reembolso abatendo; mês sem cobertura fora
  das médias; patrimônio somando duas contas.

## Fora do escopo
Front (R6); orçamento; compromissos futuros; cartão.

## Checklist
- [x] Mês
- [x] Transações
- [x] Conta + patrimônio + cobertura e divergências
- [x] Tendências
- [x] Recorrentes + ignorados
- [x] A fazer
- [x] API + testes

## Critério de pronto
Cada leitura com teste de fluxo; números consistentes entre Mês e Tendências; CI verde; contrato da
API documentado no handoff para a R6.

## Handoff

**Feito** (as decisões de arquitetura estão no [ADR-0019](../../adr/0019-leituras-sobre-o-livro.md))
- `ledger` (transversal): `Coverage.of(checks, start)` e `Coverage.startOfData`: a primeira âncora
  que bate cobre desde o primeiro lançamento da conta. O `coverage` de `GET /api/accounts/{id}/anchors`
  (R2) muda junto (o `OpeningBalanceFlowTest` foi ajustado).
- `db/cofre/V6__leituras.sql`: `recurring_dismissed`.
- `insights.domain` (TDD): `coverage` (`MonthCoverage` com a folga `GRACE_DAYS`, `CoverageLevel`),
  `month` (`MonthSummary`, `CategoryGroup`, `Part`, `MonthLine`, `Totals`, `Spending`), `search`
  (`TransactionSearch`, `TransactionFilter`, `SearchLabels`), `account` (`AccountActivity`, `Day`,
  `MonthBook`, `Highlight`, `NetWorth`), `trend` (`Trends`, `Comparison`, `TrendMonth`,
  `CategoryTrend`, `PartTrend`, `PayeeTrend`, `PayeeKey`), `recurring` (`RecurringDetector`,
  `RecurringCandidate`, `RecurringPayment`, `RecurringOverview`, `RecurringItem`), `overview`
  (`Overview`, `MonthStatus`, `PendingMonth`, `StaleAccount`, `Divergence`, `AccountState`).
- `insights.application`: `CoverageReader`, `Names` (a resolução gravada via `Reclassifier`),
  `GetMonthUseCase`, `SearchTransactionsUseCase`, `GetAccountActivityUseCase`, `GetTrendsUseCase`,
  `GetRecurringUseCase` + port `RecurringDismissalRepository`, `GetOverviewUseCase`.
- `insights.infra`: `JdbcRecurringDismissalRepository`. `insights.web`: `MonthController`,
  `SearchController`, `AccountActivityController`, `TrendController`, `RecurringController`,
  `OverviewController`.
- Testes novos: domínio (`MonthCoverageTest`, `MonthSummaryTest`, `TransactionSearchTest`,
  `AccountActivityTest`, `NetWorthTest`, `ComparisonTest`, `TrendsTest`, `RecurringDetectorTest` com
  os 7 casos do v0 e mais 2, `RecurringCandidateTest`, `RecurringOverviewTest`, `OverviewTest`, e 4
  casos de cobertura em `AnchorTest`); fluxos (`MonthFlowTest`, `TrendsFlowTest`, `AccountFlowTest`,
  `TransactionSearchFlowTest`, `RecurringFlowTest`, `OverviewFlowTest`), sobre a base
  `InsightsFlowTest` (relógio parado em 10/10/2026, Livro montado pela API). O `HealthFlowTest` conta
  a V6.

**Critério de pronto, verificado**
- Cada leitura com teste de fluxo via HTTP e SQLite dedicado: Mês com reembolso abatendo,
  extraordinário fora do dia a dia, transferência e estorno juntados fora, pendente em "Sem
  categoria", mês pela data da operação (`MonthFlowTest`); Tendências com o mês sem cobertura (âncora
  que não bate em julho) nulo e fora da média, e o parcial também fora (`TrendsFlowTest`); patrimônio
  somando duas contas, curva, livro mês a mês, destaques e divergência (`AccountFlowTest`); busca e
  filtros (`TransactionSearchFlowTest`); recorrentes, genérico e extraordinário fora, "não é
  recorrente" e restaurar (`RecurringFlowTest`); a revisar por mês, conta parada, nunca conferida e
  divergência (`OverviewFlowTest`).
- **Números consistentes entre Mês e Tendências**: o `TrendsFlowTest` compara, para cada mês com dado
  da janela, o gasto, as entradas, o "Sobrou", as pendentes e o total de cada categoria nas duas
  respostas.
- Varredura de soma zero do `FlowTest` depois de cada fluxo; ArchUnit verde com classes reais do
  `insights` nas quatro camadas.
- `mvn clean install` local: 718 testes do back e 52 do front, verdes.
- **Medição (pendência da R2)**, com os dados reais (jar, banco temporário, porta 8095, credenciais da
  máquina; 458 transações, 12 meses): Mês 40–70 ms, Tendências de 12 meses 50–75 ms, Conta 30–70 ms,
  patrimônio 40–50 ms, Recorrentes 60–85 ms, A fazer 50–80 ms, busca de 12 meses 40–70 ms (a primeira
  chamada é a mais lenta). A soma em `BigDecimal` no Java não pesa: nada mudou no SQL.
- Com os dados reais: out/2025 parcial (desde 09/10), nov/2025 a set/2026 cobertos, 309 a revisar,
  patrimônio = saldo do Santander com a âncora batendo, nenhuma conta parada nem divergência. A âncora
  do Pluggy ficou em 08/10 (hoje 10/10): daí a folga de 3 dias.
- CI: ver o PR desta fase.

**Contrato da API** (acrescenta ao da R2, R3 e R4; JSON; datas `yyyy-MM-dd`, meses `yyyy-MM`; gasto e
entradas positivos; na Conta, valores no sinal da classe; nas âncoras, no sinal do livro)

| Método e caminho | Parâmetros / corpo | Resposta |
|---|---|---|
| `GET /api/month/{yyyy-MM}` | | `{period, coverage, spent: Totals, income, left, pendingCount, provisionalCount, spending: [Group], incomes: [Group]}` |
| `GET /api/transactions/search` | `from`, `to` (data da operação, até 400 dias), `q?`, `categoryId?`, `nature?`, `extraordinary?`, `pending?` | `{spent, transactions: [{transaction: Transaction (R2), name, payeeName}]}` |
| `GET /api/net-worth` | `date?` (padrão hoje) | `{date, assets, liabilities, total, accounts: [{accountId, name, klass, type, closedOn, balance, balanceWithPending, lastAnchor: Anchor, coverage: [{from, to}]}]}` |
| `GET /api/accounts/{id}/activity` | (conta acompanhada; categoria → 400) | `{accountId, balance, balanceWithPending, lastAnchor: Anchor, coverage, days: [{date, balance}], months: [{period, opening, income, outflow, closing, coverage}], highlights: [{transactionId, date, name, amount, extraordinary}]}` |
| `GET /api/trends` | `to?` (padrão: o último mês fechado com dado; o corrente só se for o único), `months` (1–12, padrão 6) | `{to, months: [{period, coverage, inProgress, spent: Totals, income, left, pendingCount, provisionalCount}], categories: [{accountId, values: [Totals], total: Comparison, dayToDay: Comparison, parts: [{accountId, values, total, dayToDay}], payees: [{payeeId, name, total: Totals, average: Totals, months}]}]}` |
| `GET /api/recurring` | `period?` (padrão: o último mês com dado) | `{period, months, items: [Item], dismissed: [Item], committed, dailySpent}` |
| `POST /api/recurring/dismiss`, `POST /api/recurring/restore` | `{groupKey}` (idempotentes) | 204 |
| `GET /api/overview` | | `{months: [{period, coverage}], lastMonth, toReview: [{period, count, outflow}], stale: [{accountId, name, since}], divergences: [{accountId, name, date, balance, computed, difference}]}` |

- `coverage` (de um mês): `COVERED`, `PARTIAL` ou `NONE` (ADR-0019, itens 1 e 2).
- `Totals`: `{total, dayToDay}` (com e sem os extraordinários).
- `Group`: `{accountId (nulo = "Sem categoria", sempre por último), totals, parts: [{accountId (nulo =
  "geral"), totals, lines: [{transactionId, date, name, amount, extraordinary, provisional}]}]}`; no
  gasto, o reembolso tem `amount` negativo.
- `Comparison`: `{last, average, baseMonths, diff, change (fração), isNew, relevant}`. Nas Tendências,
  `values` tem um item por mês da janela (nulo sem cobertura, zero coberto sem gasto).
- `Anchor`: `{date, balance, computed, difference, matches}` (no sinal do livro, como em `/anchors`).
- `Item` (recorrente): `{groupKey, name, latestTransactionId, typicalAmount, months, confident,
  paidAmount, paidOn, occurrences: [{transactionId, date, amount, name}]}`.
- `stale.since` nulo = conta com lançamentos nunca conferida.

**Decisões** (do usuário: cobertura da abertura até a última âncora que bate; mês parcial aparece e
fica fora das médias; patrimônio sem a conta própria não acompanhada; folga de 3 dias na cobertura,
depois de ver os dados reais)
- Média e variação passam para o back (`Comparison`), nas duas visões; o front só formata (muda o
  ADR-0013).
- A conta parada sai das âncoras do Livro (mais de 3 dias sem âncora, a mesma folga da cobertura), não
  das conexões: o `insights` não depende das Fontes.
- "Não é recorrente" fica fora do histórico, como as sugestões dispensadas da R3.
- A curva e o livro da Conta usam os efetivados; a abertura é o saldo da véspera do primeiro
  lançamento, não entrada.
- Tendências: a janela padrão termina no último mês fechado; o mês de hoje vem com `inProgress` e
  nunca é "relevante" (meio mês contra meses inteiros). A média por favorecido é só dos meses cobertos.
- Busca: até 400 dias por consulta; procura no nome, no favorecido, no nome informado, na descrição,
  na anotação e no valor (`87,40`, `87.40`, `4.100,00`).

**Pegadinhas**
- O Jackson dos testes lê `5000.00` como `5000.0`: compare com `isEqualByComparingTo` ou com o
  `money()` da `InsightsFlowTest`.
- Os métodos de uma classe de fluxo não têm ordem garantida: um teste que dependa do Livro montado
  por outro método quebra quando a ordem mudar (o `TrendsFlowTest` tinha um; virou um fluxo só).
- `cd` dentro de um comando em segundo plano do Bash pode não valer: use `mvn -f <pom>`.
- Migração nova muda o `HealthFlowTest` (versão do banco, tabelas e scripts).

**Pendências descobertas**
- Recorrentes com os dados reais: nada aparece sem regras. O futebol (R$ 55 todo mês) cai porque um
  mês tem 55 + 25 e um pagamento foi no dia 20; com a regra de nome do v0 ("Futebol") ele aparece. Um
  pagamento de R$ 390 em 5 meses, em dias de 2 a 29, cai pela regra dos ±7 dias. Ajustar os limites
  do ADR-0007 depois que as regras do v0 vierem (R7) ou quando o usuário quiser. → [#39](https://github.com/Arthur-Luciani/financas/issues/39).
- R6: a tela Conta mostra o `stale`/`divergences` do `/api/overview` junto do estado da conexão
  (`/api/connections`); o `trends.ts` do v0 vira só formatação (rótulos), com `Comparison` pronto. → resolvida (R6: `account/account-page`).
- R6: os nomes das categorias e contas não vêm nas leituras (só ids), como na R2: a tela usa
  `GET /api/accounts?includeArchived=true`. → resolvida (R6: `GET /api/accounts?includeArchived=true`).
- A cobertura é recalculada a cada leitura (lê as transações de cada conta acompanhada); se o volume
  crescer muito, guardar as faixas. → [#42](https://github.com/Arthur-Luciani/financas/issues/42).

**Revisão (/code-review)**
- Corrigido, cada um com teste: num passivo (cartão), toda compra virava destaque de entrada (agora
  entrada é o que entra na conta, no sinal do livro; `AccountActivityTest`); a média por favorecido
  somava os meses parciais e dividia só pelos cobertos (`TrendsTest`); o mês em andamento, coberto
  pela folga, era o último da janela por padrão e saía como queda "relevante" contra meses inteiros
  (agora a janela padrão termina no último mês fechado, o mês de hoje vem marcado `inProgress` e nunca
  é relevante; `TrendsTest`); conta encerrada com a última âncora divergente ficava no "A fazer" para
  sempre (`OverviewTest`); o "A fazer" lia o Livro duas vezes (agora usa as transações já lidas por
  conta); os nomes resolvidos eram montados em dois lugares (`Names.of`); o prefixo `rule:` da
  Classificação era repetido nas leituras (agora a aplicação pergunta à Classificação se uma regra dá
  nome); o limite de 400 dias aceitava 401 (`TransactionSearchFlowTest`); um ramo morto em `isGeneric`.
- Não corrigido: cada leitura recalcula a cobertura lendo as transações de todas as contas
  acompanhadas (medido: 40–85 ms com os dados reais; guardar as faixas se crescer); a Conta calcula a
  cobertura de novo dentro do domínio, pela mesma função (`Coverage.of`), sem risco de divergir.
