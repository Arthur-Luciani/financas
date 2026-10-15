---
fase: R1
status: concluida
pr: 5
depende: [R0]
---

# R1 — Livro: domínio

## Objetivo
O coração do ADR-0014 em Java puro, escrito em **TDD**: contas, transações em partida dobrada,
natureza derivada, saldos e âncoras. Sem banco, sem Spring, sem API.

## Escopo
Tudo em `dev.financas.ledger.domain`, com sub-pacotes por agregado (`account`, `transaction`,
`balance`).

**Conta (`account`)**
- `AccountClass`: `ASSET`, `LIABILITY`, `EXPENSE`, `INCOME`, `EQUITY`, com o sinal normal de cada
  uma (ADR-0014, item 1).
- `AccountType` (corrente, poupança, conta de pagamento, investimento, dinheiro, conta própria não
  acompanhada, cartão de crédito, empréstimo, categoria, sistema), cada tipo com a sua classe.
- `Account`: nome, classe, tipo, `parentId` (dois níveis, como o ADR-0003: a filha tem a classe da
  mãe), posição, arquivada, código de sistema, abertura/encerramento, detalhes por tipo
  (`AccountDetails`; nesta fase só o que a corrente precisa: instituição e identificação).
- Contas de sistema: `A_CLASSIFICAR`, `SALDO_INICIAL`, `PROPRIAS_NAO_ACOMPANHADAS`.
- Regras: nome obrigatório; arquivar a mãe arquiva as filhas; restaurar a filha exige a mãe ativa;
  conta de sistema não é arquivada nem renomeada; conta encerrada não recebe lançamento depois da
  data de encerramento.
- Nomes únicos (sem diferenciar caixa) é regra de **conjunto**: um serviço de domínio ou uma
  verificação no caso de uso (R2) com a lista; o teste do domínio cobre a função que decide.

**Transação (`transaction`)**
- `Entry`: conta, valor com sinal, data na conta, status (`PENDING`, `POSTED`, `REMOVED`), papel
  (`FACT` ou `COUNTER`), e, só no fato: meio (`Channel`), descrição, contraparte informada
  (`ReportedCounterparty`: nome, documento, tipo de pessoa, conta).
- `Transaction`: data da operação, lançamentos (≥ 2), decisões (nome, anotação, extraordinário,
  origem da classificação `AUTO`/`RULE`/`MANUAL`).
- Invariante: **os lançamentos somam zero**; o construtor recusa o contrário.
- Operações (devolvem nova instância):
  - `classify(contraAccount, source)`: troca a contrapartida (a de "A classificar" ou a atual);
  - `split(List<(conta, valor)>)`: várias contrapartidas que somam o valor do fato (o modelo
    aceita; a interface só usa uma);
  - `join(other)`: funde duas transações, descartando as contrapartidas em "A classificar" e
    mantendo os fatos de ambas (transferência, estorno, pagamento de fatura); recusa se o
    resultado não soma zero;
  - `separate()`: desfaz a junção, devolvendo cada fato com contrapartida em "A classificar";
  - `reviseFact(entryId, novos fatos)`: muda valor/data/status de um fato; se o valor muda, a
    contrapartida acompanha (quando é uma só) para manter a soma zero;
  - decisões: `withTitle`, `withNote`, `withExtraordinary`.
- `isPending()`: tem lançamento em "A classificar".

**Natureza derivada**
- `Nature` (gasto, receita, transferência, pagamento de dívida, reembolso, estorno, ajuste,
  pendente) calculada a partir das classes das contas, conforme a tabela do ADR-0014, item 5.
- Os casos de borda decididos em teste: transação com contrapartida em despesa e outra em ativo
  (dividida entre gasto e transferência) → a natureza de cada parte; estorno parcial.

**Saldo (`balance`)**
- Saldo de uma conta numa data a partir dos lançamentos (efetivado; com pendentes), lido com o
  sinal da classe.
- `BalanceAssertion` (conta, data, saldo informado, fonte) e a conferência: calculado × informado,
  com a diferença.
- **Cobertura**: intervalos em que a conta tem âncoras consecutivas que batem.
- Saldo de abertura: dada a primeira âncora e os lançamentos, a transação contra `SALDO_INICIAL`
  que faz o calculado bater.

**Testes**
- TDD: os testes são escritos antes, um comportamento por vez. Lista inicial de comportamentos
  (ponto de partida, não teto): os casos da tabela "Os casos reais" do ADR-0014, cada um como
  teste.
- Builders de teste (`ContaBuilder`/`umaCorrente()`, `umGasto(…)`, `umaReceita(…)`).
- **jqwik**: para sequências aleatórias de criar, classificar, dividir, juntar, separar e revisar
  fato, toda transação resultante soma zero; o saldo de uma conta é a soma dos seus lançamentos;
  `separate(join(a, b))` devolve os mesmos fatos de `a` e `b`.

## Fora do escopo
Persistência, API e histórico (R2); favorecidos, regras e classificação automática (R3); fontes
(R4); cartão de crédito além da classe passivo (fatura, parcelas).

## Checklist
- [x] `AccountClass`, `AccountType`, `Account`, contas de sistema, hierarquia e arquivamento
- [x] `Entry`, `Transaction`, soma zero
- [x] classificar, dividir, juntar, separar, revisar fato, decisões
- [x] natureza derivada (tabela do ADR-0014 + casos de borda)
- [x] saldo, âncoras, conferência, cobertura, saldo de abertura
- [x] builders de teste
- [x] propriedades jqwik
- [x] ArchUnit verde (domínio puro)

## Critério de pronto
Todos os casos da tabela do ADR-0014 cobertos por testes de domínio; as propriedades jqwik
passam; o domínio não tem dependência de Spring/JDBC (ArchUnit); CI verde.

## Handoff

**Feito**
- `dev.financas.ledger.domain`, Java puro (só `java.*`), em três sub-pacotes:
  - `account`: `AccountClass` (sinal normal e `toNormal` para exibir), `AccountType` (classes que
    cada tipo admite; `CATEGORY` admite despesa ou receita), `SystemAccount` ("A classificar",
    "Saldo inicial", "Contas próprias não acompanhadas"), `Account` (record; fábricas `category`,
    `tracked`, `system`, `childOf`; `rename`, `archive`, `restore`, `close`, `acceptsEntryOn`,
    `ref`), `AccountRef`, `AccountDetails`/`BankDetails`, `ChartOfAccounts` (nomes únicos, arquivar
    a mãe com as filhas, restaurar a filha só com a mãe ativa, próxima posição).
  - `transaction`: `Entry` (record), `EntryStatus` (com `ofCounters`), `EntryRole`, `Channel`,
    `ReportedCounterparty`/`CounterpartyAccount`/`PersonType`, `ClassificationSource`,
    `Allocation`, `Transaction` (record; `pending`, `classify`, `split`, `join`, `separate`,
    `reviseFact`, `withTitle`/`withNote`/`withExtraordinary`, `isPending`, `natures`), `Nature`,
    `NaturePart`, `NatureRules`.
  - `balance`: `Balance.of` (`BalanceMode` `POSTED`/`WITH_PENDING`), `BalanceAssertion`,
    `BalanceCheck`, `Coverage` + `DateRange`, `OpeningBalance.forAnchor`.
  - `Money` (duas casas, recusa o que teria de arredondar).
- Testes (135): `AccountTest`, `ChartOfAccountsTest`, `TransactionTest`,
  `TransactionOperationsTest`, `NatureTest`, `RealCasesTest` (as 11 linhas da tabela "Os casos
  reais" do ADR-0014, um teste cada), `BalanceTest`, `AnchorTest`, `LedgerPropertyTest` (jqwik).
  Builders em `src/test/.../ledger/domain`: `Contas` (`umaCorrente()`, `umaCategoria(…)`,
  `aClassificar()`…) e `Transacoes` (`umFato`, `umaPendente`, `umGasto`, `umaReceita`).

**Critério de pronto, verificado**
- Casos do ADR-0014: `RealCasesTest`, uma linha da tabela por teste (mercado, futebol `RULE`,
  salário, rendimento, Pix devolvido, "sou eu", Pix recebido → receita ou reembolso, bateria
  extraordinária, saldo de abertura, compra no cartão, pagamento da fatura).
- jqwik (1.000 tentativas cada): sequências de até 40 operações → toda transação soma zero e
  nenhum fato some ou duplica; saldo = soma dos lançamentos (por conta, data e modo); com tudo
  efetivado, a soma dos saldos de todas as contas é zero; `separate(join(a, b))` devolve os fatos
  de `a` e `b`. A cobertura do jqwik exige que cada operação tenha sido feita ao menos uma vez
  (junção ~390 e separação ~50 por execução). Conferido no vermelho: um bug plantado no
  `reviseFact` derrubou a propriedade.
- ArchUnit: as 8 regras passam com classes reais em `ledger.domain`; conferido no vermelho com um
  `@Component` plantado em `Money`.
- `mvn install` local: 240 testes do back (105 + 135) e 52 do front, verdes, em ~51 s.
- CI: ver o PR desta fase.

**Medidas**
- Os testes do `ledger` rodam em ~1 s (as quatro propriedades, ~1 s juntas).

**Decisões**
- O lançamento guarda um `AccountRef` (id, classe, tipo, código de sistema): só o que nunca muda
  numa conta. A transação decide soma, pendência e natureza sem consultar o cadastro; nome,
  arquivamento e encerramento são verificados nas operações que recebem a `Account`.
- "A classificar" e "Saldo inicial" são classe **patrimônio** (tipo `SYSTEM`); "Contas próprias não
  acompanhadas" é ativo, tipo `OWN_UNTRACKED`. As contas de sistema são reconhecidas pelo código,
  não pelo id.
- Tudo no **sinal do livro**, inclusive âncora e saldo; `AccountClass.toNormal` converte para a
  exibição.
- As contrapartidas acompanham o status dos fatos (`EntryStatus.ofCounters`: todos removidos →
  removida; algum pendente → pendente; senão efetivada), e o construtor recusa o contrário.
- `classify` troca **todas** as contrapartidas por uma; recusa "A classificar", conta arquivada,
  encerrada na data e a conta do próprio fato. `classify` e `split` recusam: trocar uma
  classificação `MANUAL` por `RULE`/`AUTO` (o "MANUAL nunca é sobrescrito" vale no domínio) e
  classificar uma transação cujos fatos se anulam (transferência, estorno). `split` usa valores no sinal do livro e recusa "A
  classificar" e conta repetida.
- `join`: ficam os fatos e as contrapartidas que não são "A classificar"; data = a menor; id e
  decisões desta, completadas pelas da outra; recusa se não soma zero.
- **Estorno parcial**: o caminho é o reembolso (a devolução classificada na mesma categoria). O
  modelo aceita a forma em três pernas (estorno 20 + gasto 30, coberta no `NatureTest`), mas
  nenhuma operação a cria (o `join` recusa o que não soma zero).
- `separate`: cada fato vira uma transação pendente, datada pelo lançamento, sem decisões; a
  primeira mantém o id. O desfazer de verdade (com as decisões) é o histórico da R2.
- `reviseFact(entryId, novoFato, suspense)` recebe o fato inteiro como a fonte o vê; a conta não
  muda. Com uma contrapartida, ela acompanha (e sai se zerar); sem contrapartida ou com várias, a
  diferença vai para "A classificar" e a transação volta a pendente: a revisão da fonte nunca é
  recusada.
- Natureza por parte, sem os lançamentos removidos (removido não entra em análise): cada contrapartida pela classe (despesa positiva → gasto, negativa →
  reembolso; receita → receita; ativo → transferência; passivo positivo vindo de ativo →
  pagamento de dívida; patrimônio → ajuste; "A classificar" → pendente) e o que os fatos trocam
  entre si (estorno na mesma conta, pagamento de dívida, transferência).
- Saldo é o do fim do dia; a conferência usa o efetivado. Cobertura: cada âncora que bate cobre o
  seu dia; duas consecutivas que batem, o intervalo; uma que não bate interrompe.
- Saldo de abertura datado no primeiro lançamento não removido da conta antes da âncora (ou na
  âncora), nunca depois do encerramento; `AUTO`, fato sem meio com a descrição "Saldo inicial".
  **Quem chama passa as transações sem a abertura atual** e a substitui pelo resultado (ou a
  apaga, se vier vazio): o domínio não adivinha qual transação é a abertura, porque o usuário
  também pode classificar algo em "Saldo inicial".
- Subconta vale para todas as classes (ADR-0014, item 2), inclusive de conta bancária; a filha
  herda o tipo da mãe.
- Nomes únicos entre **todas** as contas (de todas as classes, inclusive arquivadas), sem caixa,
  como no v0; a mensagem diz "categoria" ou "conta" conforme a existente. Nome com no máximo 40.
- Lançamento de valor zero é recusado; datas nas mensagens em `dd/MM/yyyy`; classes e tipos têm
  rótulo em português (`label()`) para as mensagens.
- O teste de propriedades se chama `LedgerPropertyTest` (o plano dizia `LedgerProperties`): o
  Surefire só roda classes `*Test`.

**Pegadinhas**
- `Transaction`, `Entry` e `Account` são records: o construtor canônico é público e revalida tudo.
  A R2 reconstrói por ele (`AccountRef` vem do join com `account`).
- Nas propriedades, só classificar e dividir podem ser recusados; criar, revisar, juntar (com um
  par que se anula) e separar (com 2+ fatos) que lançarem exceção derrubam a propriedade. Ao
  acrescentar operação, decidir em qual grupo ela entra.

**Revisão (/code-review)**
- Corrigido: abertura que tratava qualquer transação em "Saldo inicial" como a abertura (e o vazio
  ambíguo quando a abertura ficava obsoleta), conta não gravada tratada como "a mesma" no
  `ChartOfAccounts`, `MANUAL` sobrescrito por regra, natureza contando lançamento removido,
  `classify` de transferência com mensagem enganosa, data da abertura com removidos ou depois do
  encerramento, mensagens com nome de enum em inglês, verificação de conta de sistema duplicada
  (`Account.requireSystem`).
- Não corrigido: subconta de conta bancária (o ADR-0014 diz que a hierarquia vale para todas as
  classes; se a R2 achar estranho na API, restringir lá com ADR).

**Pendências descobertas** (levadas para os arquivos das fases, marcadas com *(R1)*: R2, R3, R4)
- **Voltar a pendente** não existe no domínio: a R3 precisa (regra que perde o motivo volta a
  pendente, ADR-0012) — por exemplo `unclassify(suspense)`. → resolvida (R3: `unclassify` em `Transaction`).
- **Contrapartida numa conta acompanhada** ("sou eu" com conta específica) e depois o outro lado
  chegando: o `join` recusa (a contrapartida fica e soma com o fato novo). R3/R4 decidem a junção
  que troca essa contrapartida pelo fato. → [#43](https://github.com/Arthur-Luciani/financas/issues/43) (só importa com uma segunda conta acompanhada).
- `reviseFact` não muda a data da operação da transação; a R4 decide se a fonte pode mudá-la. → resolvida (ADR-0018, item 4: a fonte não muda a data da operação).
- Junção com um dos fatos removido pela fonte deixa o dinheiro "sumido" entre as contas (os saldos
  não somam zero sem os removidos); a conciliação da R4 deve apontar o caso. → resolvida (R4: `removedFromJoined` na sincronização e na tela de conexões).
