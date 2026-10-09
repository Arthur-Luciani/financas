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
- [ ] `AccountClass`, `AccountType`, `Account`, contas de sistema, hierarquia e arquivamento
- [ ] `Entry`, `Transaction`, soma zero
- [ ] classificar, dividir, juntar, separar, revisar fato, decisões
- [ ] natureza derivada (tabela do ADR-0014 + casos de borda)
- [ ] saldo, âncoras, conferência, cobertura, saldo de abertura
- [ ] builders de teste
- [ ] propriedades jqwik
- [ ] ArchUnit verde (domínio puro)

## Critério de pronto
Todos os casos da tabela do ADR-0014 cobertos por testes de domínio; as propriedades jqwik
passam; o domínio não tem dependência de Spring/JDBC (ArchUnit); CI verde.

## Handoff
_(preencher ao terminar a fase)_
