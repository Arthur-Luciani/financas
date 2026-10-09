# 3. Referências

O que a academia, os ledgers de engenharia, os apps de finanças pessoais e os padrões de
dados dizem sobre **transação, conta e operação financeira**. Para cada referência, o que
tirar para o Cofre e o que não tirar.

O mapa geral: há **três famílias de modelo**, e quase tudo cai numa delas.

| Família | Ideia | Quem |
|---|---|---|
| **Partida dobrada** | Toda operação move valor entre contas; as pernas somam zero. Categorias e contrapartes também são contas | Pacioli, Fowler, Ellerman, Beancount, GnuCash, Firefly, TigerBeetle, Modern Treasury, Square Books |
| **Eventos econômicos (REA)** | Modele o fenômeno (recursos, eventos, agentes); contas e débito/crédito são **visões** calculadas | McCarthy, Geerts & McCarthy, ISO 15944-4 |
| **Lançamento por conta + vínculos** | Cada conta tem a sua lista de lançamentos com sinal; transferência é um vínculo entre dois lançamentos | Actual, YNAB, Maybe, Plaid/Pluggy (na forma de entregar dados) |

O Cofre hoje é a terceira família com uma conta só. O documento 4 discute qual caminho
seguir.

---

## 3.1 Fundamentos acadêmicos

### McCarthy (1982): o modelo REA

William E. McCarthy, *The REA Accounting Model: A Generalized Framework for Accounting
Systems in a Shared Data Environment*, The Accounting Review 57(3), 554–578.
[Resumo](https://en.wikipedia.org/wiki/Resources,_Events,_Agents).

**Ideia central.** Um sistema contábil deve representar o **fenômeno econômico**, não os
artefatos da escrituração. Três primitivas: **recurso** (dinheiro, bens, serviços),
**evento econômico** (o que move o recurso) e **agente** (quem participa: você, a outra
parte). Os eventos vêm em pares ligados por **dualidade**: para cada coisa que sai, alguma
coisa entra (pago R$ 30 ↔ recebo o almoço). Débito, crédito e contas como "contas a
receber" deixam de ser objetos guardados: "double-entry bookkeeping disappears in an REA
system"; o computador gera essas visões a partir dos eventos.

**O que tirar para o Cofre:**
- A pergunta certa para modelar é "**que evento econômico aconteceu?**" e não "que linha
  o banco imprimiu?". Uma compra no cartão e o pagamento da fatura são **dois eventos**,
  ligados: a compra cria uma dívida, o pagamento a extingue.
- **Agente** é conceito de primeira classe: a contraparte (pessoa, empresa, você mesmo)
  tem identidade própria, não é um texto da linha.
- Saldos e totais são **derivados**. O Cofre já faz isso com o Mês e as Tendências.

**O que não tirar:** o REA é feito para empresas, onde o "recurso recebido" (estoque,
serviço) é rastreado. Numa finança pessoal ninguém rastreia o almoço recebido: a
**categoria** faz esse papel ("para onde foi"). Levar o REA ao pé da letra criaria
entidades que ninguém vai preencher.

### Geerts & McCarthy (2002): o REA estendido

Guido L. Geerts, William E. McCarthy, *An Ontological Analysis of the Economic Primitives
of the Extended-REA Enterprise Information Architecture*, International Journal of
Accounting Information Systems (2002).

**Ideia central.** Acrescenta ao REA básico: **compromissos** (*commitments*, promessas de
eventos futuros, como um pedido ou um contrato), **direitos/obrigações** (*claims*, o que
fica em aberto quando um lado da dualidade aconteceu e o outro ainda não) e uma camada de
**tipos e políticas** (regras sobre o que deveria acontecer).

**O que tirar para o Cofre:**
- **Compromisso** = parcelas futuras de uma compra, a fatura a vencer, uma assinatura, os
  "lançamentos futuros" do Open Finance (`LANCAMENTO_FUTURO`). Hoje o Cofre só olha para
  trás (os Recorrentes são detectados); o compromisso é o que permitiria olhar para frente.
- **Claim** = o saldo do cartão de crédito: comprei (um lado aconteceu), ainda não paguei
  (o outro não). A fatura em aberto é exatamente isso.
- **Camada de políticas** = o motor de regras do Cofre (ADR-0012) já é isso: tipos
  ("quando for Pix para Beltrano de R$ 55") que classificam eventos.

### ISO/IEC 15944-4

*Business transaction scenarios — Accounting and economic ontology.* A padronização do REA
como ontologia de transações de negócio. Útil como vocabulário de referência; não traz nada
além do Geerts & McCarthy para um app pessoal.

### Ellerman (2014): a matemática da partida dobrada

David Ellerman, *On Double-Entry Bookkeeping: The Mathematical Treatment*, Accounting
Education 23(5), 483–501. [arXiv:1407.1898](https://arxiv.org/abs/1407.1898).

**Ideia central.** A partida dobrada é, matematicamente, o **grupo das diferenças** (o
"grupo de Pacioli"): uma conta T é um par ordenado [débito // crédito] de números sem
sinal, e dois pares são iguais quando as diferenças são iguais. É a mesma construção que
leva dos naturais aos inteiros. Números com sinal e pares débito/crédito são
**representações equivalentes**.

**O que tirar para o Cofre:**
- Confirma o ADR-0009: sinal × indicador débito/crédito é escolha de **representação**,
  não de domínio. Não há nada a ganhar trocando o sinal por um campo D/C.
- O que a partida dobrada tem de valioso **não é** o débito/crédito: é o **invariante de
  conservação** (as pernas de uma operação somam zero; dinheiro não aparece nem some). É
  esse invariante que interessa para transferências e pagamento de fatura.

### Fowler: *Accounting Patterns* e *Analysis Patterns*

Martin Fowler, *Analysis Patterns* (1996), capítulo 6, e o texto que o substitui,
[*Accounting Patterns*](https://martinfowler.com/apsupp/accounting.pdf).

**Ideia central.** "The fundamental picture [is] reacting to an event to produce
accounting entries." Os padrões:

| Padrão | O que é |
|---|---|
| **Event** | Algo que aconteceu e interessa ao negócio. **Imutável**: "Once an event is created its source data can never be changed" |
| **Accounting Entry** | A consequência do evento para o que se acompanha |
| **Account** | Coleção de entries com comportamento: saldo, entradas e saídas num período |
| **Accounting Transaction** | Liga entries que se compensam. **Two-legged** (uma de cada lado) ou **multi-legged** (n entries somando zero) |
| **Posting Rule** | Transforma um tipo de evento em entries; tem vigência (*effectivity*) |
| **Agreement** | Escolhe as posting rules que valem para um evento |
| **Reversal / Replacement / Difference Adjustment** | Três formas de corrigir: estornar e refazer, substituir, ou lançar a diferença |

E uma passagem que descreve o problema do Cofre quase literalmente:

> "Source data on a credit card charge would include how much the charge was for, who the
> vendor was etc. Processing data might include which statement it appeared on. It's
> worth considering whether to split the source and the processing data into separate
> objects."

**O que tirar para o Cofre:**
- **Separar o dado de origem (o que a fonte disse) do dado de processamento (em que
  extrato apareceu, como foi lido)**. É a raiz do acoplamento A1/A5.
- **Comece com operações de duas pernas.** "Two legged transactions are the easiest to
  work with so if that's the way the business works it's not worth trying to build multi
  legged transactions." E: "It's easy to start with two legged and change to multi legged
  later on." Transferência e pagamento de fatura são de duas pernas; dividir uma compra em
  categorias é que pediria várias.
- **Na operação de duas pernas, as entries podem ser opcionais**, e só precisam existir
  quando as pernas diferem em mais que o sinal. O exemplo dele: uma transferência que leva
  três dias para chegar, com uma data em cada conta. É exatamente a transferência entre
  bancos.
- As **regras do Cofre são posting rules** de classificação. O Fowler sugere vigência
  (*effectivity*): "a regra vale de tal data em diante". Hoje a regra do Cofre vale para
  todo o passado; é uma opção a conhecer.
- O ADR-0010 já usa os ajustes (substituição) e o evento imutável.

### Fowler: tempo e eventos retroativos

[*Temporal Property*](https://martinfowler.com/eaaDev/TemporalProperty.html),
*Retroactive Event*, *Bitemporal History*; JUXT,
[*Bitemporality: More Than a Design Pattern*](https://juxt.pro/blog/bitemporality-more-than-a-design-pattern).

**Ideia central.** Um fato tem pelo menos dois tempos: **quando aconteceu** e **quando o
sistema soube**. Um evento retroativo chega depois e muda o passado.

**O que tirar para o Cofre:** com o Open Finance isso vira rotina: o pendente que vira
efetivado com outra data, a compra de ontem que só aparece amanhã, o histórico de 12 meses
que chega na primeira sincronização e cobre meses que vieram por PDF. O Cofre já guarda o
"quando soube" no histórico (`change_batch.at`); o que falta é tratar as **datas do fato**
como mais de uma (compra, lançamento, fatura, vencimento) e escolher qual define o mês de
um gasto (documento 4, D8).

### Helland (2015): imutabilidade

Pat Helland, *Immutability Changes Everything*, CIDR 2015. Já citado no ADR-0010: guardar
os fatos para sempre, acrescentar em vez de sobrescrever, calcular o resto. Vale tal e
qual para os registros de origem do Pluggy.

### Kleppmann (2011): contabilidade para cientistas da computação

Martin Kleppmann, *Accounting for Computer Scientists* (blog, 2011).

**Ideia central.** Contas são **nós** de um grafo; operações são **arestas** que levam
valor de um nó a outro. Receitas e despesas também são nós: o salário sai do nó
"Empregador", a compra vai para o nó "Mercado". O saldo de um nó é o que entrou menos o que
saiu.

**O que tirar para o Cofre:** a imagem mais simples para decidir se algo é gasto. Gasto é
valor que **sai do conjunto das suas contas** para um nó de despesa. Transferência entre
contas suas é uma aresta **dentro** do conjunto, e não muda o seu patrimônio.

### Evans (2003) e Vernon (2013): contextos delimitados

Eric Evans, *Domain-Driven Design*; Vaughn Vernon, *Implementing Domain-Driven Design*.

**O que tirar para o Cofre:** **Bounded Context** e **Anticorruption Layer**. A ingestão
(PDF, Pluggy) fala outra língua (`PIX ENVIADO OPEN FINANCE`, `operationType`,
`creditCardMetadata`) e precisa de uma camada que traduza para a linguagem do domínio
**antes** de chegar nele. O ADR-0001 já tentou isso ("o texto do Santander só existe no
parser"), mas a tradução parou no meio: o esquema da linha e o tipo do Santander passaram
para o domínio.

---

## 3.2 Ledgers de engenharia

### TigerBeetle

[Data modeling](https://docs.tigerbeetle.com/coding/data-modeling/).

**Ideia central.** Só existem **contas** e **transferências**; toda transferência debita uma
conta e credita outra no mesmo *ledger* (moeda). A conta guarda débitos e créditos
**efetivados** e **pendentes** separados. Transferências podem ser em **duas fases**
(pendente → efetivar ou anular). O campo `code` diz "o porquê" (tipo de conta, motivo da
transferência), separado da mecânica. Tudo é imutável.

**O que tirar para o Cofre:**
- **Pendente é estado de primeira classe**, com saldo próprio. É o `PENDING` do Pluggy.
- **O motivo (natureza) separado da mecânica (meio)**. Resolve a mistura do `TransactionKind`.
- O sinal de uma conta depende da classe dela: `debits − credits` para ativo e despesa,
  `credits − debits` para passivo e receita.

**O que não tirar:** a escala (milhões de transações por segundo) e os ids de 128 bits. O
Cofre tem dezenas de lançamentos por mês.

### Modern Treasury (Ledgers)

[Transaction status and balances](https://docs.moderntreasury.com/docs/transaction-status-and-balances),
[How to think about ledger balances](https://www.moderntreasury.com/journal/how-to-think-about-ledger-balances).

**Ideia central.** *Ledger transaction* com *ledger entries*; status `pending` (mutável),
`posted` (imutável) e `archived` (cancelada). Três saldos por conta: **pendente** (efetivado
+ pendente), **efetivado** e **disponível** (efetivado + saídas pendentes). Cada conta tem
um **normal balance** (débito ou crédito), que define o sinal.

**O que tirar para o Cofre:** os três saldos explicam o que o banco mostra (saldo × saldo
disponível × limite do cartão) e respondem "quanto eu tenho" e "quanto eu já gastei
contando o que ainda vai cair". A regra "pendente é mutável, efetivado é imutável" casa
com o comportamento do Pluggy.

### Square Books (2019)

Square, *Books, an immutable double-entry accounting database service*. Partida dobrada
imutável em escala; correção sempre por lançamento novo. Já citado no ADR-0009/0010; reforça
o caminho de fatos imutáveis.

---

## 3.3 Finanças pessoais

### Beancount e a contabilidade em texto puro

[Documentação](https://beancount.github.io/docs/); Ledger e hledger seguem a mesma linha.

**Ideia central.** Partida dobrada completa, em texto. Cinco tipos de conta: `Assets`,
`Liabilities`, `Equity`, `Income`, `Expenses`. Uma transação tem **payee** (com quem) e
**narration** (o que foi), e **postings** que somam zero. **Categorias são contas** de
despesa (`Expenses:Mercado`). Diretivas `open`/`close` dão vida às contas; **`balance`**
afirma o saldo de uma conta numa data e falha se não bater; `pad` cria o ajuste que falta.
Uma *flag* marca o lançamento como conferido (`*`) ou pendente (`!`). Compra no cartão:
`Expenses:X` contra `Liabilities:Cartao`, **na data da compra**; pagar a fatura é
`Liabilities:Cartao` contra `Assets:Corrente`, sem despesa.

**O que tirar para o Cofre:**
- **Asserção de saldo** é a generalização exata da conferência do extrato (ADR-0001 item 3):
  o extrato mensal são duas asserções (início e fim), e o "saldo de cada dia" são outras.
- **Conta com abertura e encerramento.**
- **payee × narration** é o favorecido × nome/anotação do Cofre.
- O tratamento do cartão: gasto na compra, pagamento é transferência.

**O que não tirar sem pensar:** categorias como contas. Funciona muito bem em texto, mas no
Cofre a categoria tem hierarquia, arquivamento, "conta como gasto", regras e resolução.
Transformar categoria em conta mexe no que hoje é o patrimônio do app (documento 4, D3).

### GnuCash

**Ideia central.** *Transaction* com *Splits* (as pernas), cada split com valor na moeda da
transação e quantidade na moeda da conta, memo e **estado de conciliação** (`n` novo, `c`
conferido, `y` conciliado com o extrato). Tipos de conta: banco, cartão, ativo, passivo,
receita, despesa, patrimônio, ações, fundos.

**O que tirar para o Cofre:** a conciliação é **por perna** (cada conta concilia com o seu
extrato) e é um estado, não um evento. Útil quando a mesma operação aparece em duas contas
com datas diferentes.

### Firefly III

[Transactions](https://docs.firefly-iii.org/explanation/financial-concepts/transactions/).

**Ideia central.** Partida dobrada por baixo, com uma interface que esconde isso. Três tipos
de operação: **saque** (ativo → despesa), **depósito** (receita → ativo) e **transferência**
(ativo → ativo). Contas de ativo, despesa, receita e passivo; o "favorecido" é uma conta de
despesa ou receita. Splits com restrições (num gasto só o destino divide; numa
transferência, origem e destino são os mesmos em todos os splits).

**O que tirar para o Cofre:** a **natureza da operação deriva das contas envolvidas**.
Origem ativo e destino ativo = transferência, sem conversa. É a forma mais limpa de acabar
com o "Não é gasto" como categoria.

### Actual Budget

[Transfers](https://actualbudget.org/docs/transactions/transfers).

**Ideia central.** Sem partida dobrada: cada conta tem as suas transações com sinal. A
transferência são **duas transações ligadas**, sincronizadas no valor e na contraparte
("updating one automatically updates the other"), mas com data e estado de conciliação
independentes ("each account is reconciled against its own statement"). Transferência
entre contas do orçamento **não tem categoria**; entre uma conta de orçamento e uma fora
dele, só o lado de dentro tem. O nome do favorecido como veio do banco fica guardado à
parte (`imported_payee`).

**O que tirar para o Cofre:** é o caminho de **menor distância** do modelo atual. Mostra
também a distinção **conta no orçamento × fora do orçamento** (a aplicação automática pode
ser uma conta acompanhada, mas fora do "dia a dia").

### YNAB

[Credit card activity](https://support.ynab.com/en_us/credit-card-activity-an-overview-Sk2mLluA9).

**Ideia central.** A compra no cartão é categorizada **na compra**; pagar a fatura é uma
**transferência** da corrente para o cartão, sem categoria. (O YNAB ainda move dinheiro do
orçamento da categoria para a "categoria de pagamento do cartão", mas isso é orçamento, fora
do escopo.)

**O que tirar para o Cofre:** confirma o tratamento do cartão por competência. É o padrão de
mercado em PFM.

### Maybe Finance (open source)

[github.com/maybe-finance/maybe](https://github.com/maybe-finance/maybe), `app/models/`.

**Ideia central.** O modelo mais próximo do tamanho do Cofre, e feito para receber dados de
agregador (Plaid):

| Modelo | O que é |
|---|---|
| `Account` | Classificação `asset`/`liability` e um tipo delegado (`Depository`, `CreditCard`, `Investment`, `Loan`, `Property`, `Vehicle`, `Crypto`, `OtherAsset`, `OtherLiability`) com os dados próprios de cada tipo |
| `Entry` | Um lançamento numa conta (data, nome, valor, moeda), com tipo delegado: `Transaction`, `Valuation` ou `Trade` |
| `Transaction` | Categoria, merchant, tags e um `kind`: `standard`, `funds_movement`, `cc_payment`, `loan_payment`, **`one_time`** ("excluded from budget analytics") |
| `Transfer` | Liga uma transação de saída e uma de entrada, de contas diferentes, com valores opostos e datas próximas; status `pending`/`confirmed`; `RejectedTransfer` guarda o "não é transferência" |
| `Valuation` | Âncora de saldo: `opening_anchor`, `current_anchor`, `reconciliation` |
| `PlaidItem`, `PlaidAccount` | O lado da fonte, separado, com o **payload bruto** (`raw_payload`) |

**O que tirar para o Cofre:**
- **Conta com classe + tipo delegado** resolve "contas com mais de um tipo" sem herança.
- **Valuation = âncora de saldo**, separada das transações.
- **Transfer como vínculo confirmável e rejeitável**: o app sugere, o usuário confirma, e a
  rejeição fica lembrada (como o "Não sugerir" das regras e o "não é recorrente").
- **`one_time` é o extraordinário do Cofre**, e `funds_movement`/`cc_payment` são a natureza
  da operação, separada da categoria.
- **A fonte vive à parte do domínio**, com o dado bruto guardado.

**O que não tirar:** o `kind` está na transação e é desnormalizado quando a transferência
nasce ou morre. No Cofre a natureza pode ser **resolvida** como já se faz com a categoria
(origem `AUTO`/`RULE`/`MANUAL`, histórico, prévia).

---

## 3.4 Padrões de dados e fontes

### Open Finance Brasil (especificação)

[OpenBanking-Brasil/areadesenvolvedor](https://github.com/OpenBanking-Brasil/areadesenvolvedor),
`documentation/source/swagger/parts/schemas/`.

**Conta (`accounts`).** Tipos `CONTA_DEPOSITO_A_VISTA`, `CONTA_POUPANCA`,
`CONTA_PAGAMENTO_PRE_PAGA`; subtipos `INDIVIDUAL`, `CONJUNTA_SIMPLES`, `CONJUNTA_SOLIDARIA`.
Cartão de crédito, investimentos e operações de crédito são APIs à parte.

**Transação da conta (`AccountTransactionsData`).**

| Campo | O que é |
|---|---|
| `transactionId` | id na instituição |
| `completedAuthorisedPaymentType` | `TRANSACAO_EFETIVADA` ou `LANCAMENTO_FUTURO` |
| `creditDebitType` | `CREDITO` ou `DEBITO`; o valor (`amount`) vem sem sinal |
| `type` | `TED`, `DOC`, `PIX`, `TRANSFERENCIA_MESMA_INSTITUICAO`, `BOLETO`, `CONVENIO_ARRECADACAO`, `PACOTE_TARIFA_SERVICOS`, `TARIFA_SERVICOS_AVULSOS`, `FOLHA_PAGAMENTO`, `DEPOSITO`, `SAQUE`, `CARTAO`, `ENCARGOS_JUROS_CHEQUE_ESPECIAL`, `RENDIMENTO_APLIC_FINANCEIRA`, `PORTABILIDADE_SALARIO`, `RESGATE_APLIC_FINANCEIRA`, `OPERACAO_CREDITO`, `OUTROS` |
| `transactionName` | texto livre da instituição |
| `transactionDate` | data de lançamento (efetivada) ou data prevista (futura) |
| `partieCnpjCpf`, `partiePersonType` | documento e tipo (`PESSOA_NATURAL`/`PESSOA_JURIDICA`) da contraparte |
| `partieCompeCode`, `partieBranchCode`, `partieNumber`, `partieCheckDigit` | conta da contraparte |

**Transação do cartão (`CreditCardAccountsTransaction`).** `billId` (a fatura), `lineName`,
`creditDebitType`, `transactionType` (`PAGAMENTO`, `TARIFA`,
`OPERACOES_CREDITO_CONTRATADAS_CARTAO`, `ESTORNO`, `CASHBACK`, `OUTROS`), `paymentType`
(`A_VISTA`/`A_PRAZO`), `chargeIdentificator` e `chargeNumber` (parcela e quantidade),
`transactionDate` (data original) × `billPostDate` (quando entrou na fatura), `payeeMCC`,
valor em reais e na moeda original.

**O que tirar para o Cofre:**
- A **contraparte vem identificada** (documento, tipo de pessoa, conta). A identidade por
  nome vira plano B.
- **Lançamento futuro** existe e tem data prevista.
- O cartão traz a **fatura**, as **parcelas** e **duas datas**.
- O vocabulário de tipos é **meio + alguns casos de natureza** (`RENDIMENTO_…`, `RESGATE_…`,
  `TARIFA_…`). Ele vai para o tradutor; o domínio fica com meio e natureza separados.

### Pluggy

[Transactions](https://docs.pluggy.ai/docs/transactions), [Accounts](https://docs.pluggy.ai/docs/accounts),
[Credit card bills](https://docs.pluggy.ai/docs/credit-card-bills), [Investments](https://docs.pluggy.ai/docs/investments).

| Conceito | O que importa |
|---|---|
| **Item** | Uma conexão com uma instituição; tem as contas |
| **Account** | `type` `BANK`/`CREDIT`; `subtype` `CHECKING_ACCOUNT`, `SAVINGS_ACCOUNT`, `CREDIT_CARD`; `balance` (no cartão: fatura aberta, positivo = devido); `bankData` (inclui `automaticallyInvestedBalance` e cheque especial); `creditData` (limite, fechamento, vencimento, mínimo, bandeira) |
| **Transaction** | `id` (hash; **pode mudar** se data/descrição/valor mudam muito), `providerId` (id da instituição, estável no Open Finance), `status` `PENDING`/`POSTED`, `type` `DEBIT`/`CREDIT`, `amount` (no cartão, positivo = compra), `balance` depois da transação (quando há), `operationType` (o `type` do Open Finance), `paymentData` (pagador, recebedor com documento e conta, `reason`, `paymentMethod`, boleto), `creditCardMetadata` (parcela, total de parcelas, `purchaseDate`, `payeeMCC`, `billId`), `merchant` (nome, razão social, CNPJ, CNAE) e uma `category` do enriquecimento |
| **Bill** | Fatura: vencimento, total, mínimo, encargos, pagamentos |
| **Investment** | Tipo (CDB, LCI, fundos, Tesouro, ações…), saldo bruto e líquido, transações `BUY`/`SELL`/`TAX`/`TRANSFER`. "Cofrinhos" e "caixinhas" aparecem como CDB |

Dois avisos da documentação que são problema de domínio, não de integração:
- "Most changes — including the PENDING → POSTED transition — arrive as in-place update",
  mas mudanças grandes recriam a transação com **outro id**.
- "A transaction can occasionally disappear from a sync and reappear in a later one":
  remoção precisa ser idempotente. E "Pluggy does not auto-deduplicate" entre conexões.

**O que tirar para o Cofre:** o Pluggy entrega o mundo como **contas com lançamentos por
conta**, cada uma com o seu sinal, e com o lado de cada fonte separado (Item). Nada vem
ligado: o pagamento da fatura aparece na corrente e no cartão como coisas separadas, a
transferência para outra conta sua aparece nas duas pontas sem vínculo. **Ligar é trabalho
do domínio.**

### Plaid: pendente → efetivado

[Transaction states](https://plaid.com/docs/transactions/transactions-data/),
[How Plaid reconciles pending and posted transactions](https://plaid.com/blog/finding-the-right-fit-how-plaid-reconciles-pending-and-posted-transactions).

O efetivado chega como transação **nova**, e o pendente é removido; quando o Plaid consegue
casar os dois, preenche `pending_transaction_id`. O casamento é um modelo de
probabilidade, porque valor, data e descrição mudam entre um e outro. **Lição:** a
identidade de um lançamento ao longo do ciclo de vida é um problema do contexto de
ingestão, e as decisões do usuário (categoria, nome, anotação) precisam sobreviver a ela.

### ISO 20022 (camt.053) e OFX

[camt.053 structure](https://docs.numeral.io/docs/camt053-xsd-business-logic).

**camt.053.** O extrato bancário padrão: *Statement* → *Entry* (`Ntry`, com status
*booked*/*pending*, data de lançamento e data-valor) → *EntryDetails* → *TransactionDetails*.
Um lançamento na conta pode ter **vários** detalhes (um lote de pagamentos). O **Bank
Transaction Code** tem três níveis: domínio (`PMNT`, pagamentos), família (`ICDT` crédito
enviado, `RCDT` crédito recebido…) e subfamília.

**OFX.** `TRNTYPE`, `FITID` (id estável da instituição) e `TRNAMT` com sinal.

**O que tirar para o Cofre:** o padrão internacional separa **o lançamento na conta** dos
**detalhes da transação**, e codifica o tipo **em níveis** em vez de um enum achatado.
Também distingue **data de lançamento** e **data-valor**.

---

## 3.5 Síntese: onde as referências concordam

| Tema | Consenso |
|---|---|
| **Conta** | Conceito de primeira classe, com tipo e classe (ativo/passivo). Todo mundo |
| **Fatos imutáveis** | O dado de origem nunca muda; corrigir é acrescentar. Fowler, Helland, Square, TigerBeetle, Modern Treasury |
| **Origem separada do processamento** | Fowler (source × processing data), Maybe (`PlaidAccount` com `raw_payload`), Actual (`imported_payee`), DDD (ACL) |
| **Transferência não é gasto nem categoria** | Firefly, Actual, YNAB, Maybe, Beancount |
| **Cartão: gasto na compra, pagamento é transferência** | Beancount, YNAB, Maybe (`cc_payment`), Firefly |
| **Natureza ≠ meio** | ISO 20022 (código em níveis), TigerBeetle (`code`), Maybe (`kind`), Open Finance (`type` × `creditDebitType`) |
| **Saldo informado é âncora; saldo calculado é soma** | Beancount (`balance`), Maybe (`Valuation`), GnuCash (conciliação) |
| **Pendente é um estado** | TigerBeetle, Modern Treasury, Plaid, Pluggy, Open Finance, Beancount (`!`) |

Onde **não** concordam, e por isso é decisão (documento 4):
- **Partida dobrada completa** (Beancount, GnuCash, Firefly) × **lançamento por conta com
  vínculos** (Actual, YNAB, Maybe). O REA diz que nenhum dos dois precisa ser a forma
  guardada.
- **Categoria como conta** (Beancount) × **categoria como atributo** (todos os outros).
