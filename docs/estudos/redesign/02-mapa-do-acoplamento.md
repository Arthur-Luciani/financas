# 2. Mapa do acoplamento

Onde a importação do PDF vazou para o domínio, por que isso é acoplamento e o que impede.
Os caminhos são relativos a `back/src/main/java/dev/financas/`, salvo indicação.

## Resumo

```mermaid
flowchart LR
    subgraph hoje["Hoje: o extrato é a espinha"]
        PDF[/PDF Santander/] --> ST[Statement<br/>conta = texto<br/>mês, saldos]
        ST -->|"linha N"| TX[Transaction<br/>fatos do PDF + decisões]
        ST --> CONTA([tela Conta])
        ST --> MESES([meses existentes:<br/>Visão geral, Tendências,<br/>Recorrentes])
        TX -->|"kind do Santander"| AUTO[AutoCategorizer<br/>Mês, front]
        TX -->|"Não é gasto"| CAT[Category]
    end
```

| # | Acoplamento | Gravidade para o Pluggy |
|---|---|---|
| A1 | A transação pertence a um extrato e é identificada pela linha | **Bloqueia** |
| A2 | A conta não existe; é um texto dentro do extrato | **Bloqueia** |
| A3 | O saldo só existe nas bordas do documento mensal | **Bloqueia** a tela Conta |
| A4 | "Os meses que existem" são os meses importados | **Bloqueia** Visão geral, Tendências e Recorrentes |
| A5 | Os fatos da transação são o esquema da linha do Santander | Alta |
| A6 | `TransactionKind` mistura meio, direção e natureza, no vocabulário do Santander | Alta |
| A7 | A natureza da operação virou categoria ("Não é gasto") | **Alta, e vira bug** com cartão de crédito (gasto contado duas vezes) |
| A8 | A contraparte é um nome; a identidade, o nome normalizado | Média: o Open Finance traz CPF/CNPJ |
| A9 | Uma convenção de sinal para uma única conta de ativo | Alta com cartão (passivo) |
| A10 | Não há status: tudo é efetivado | Alta: o Open Finance tem pendentes e lançamentos futuros |
| A11 | A ingestão é um lote mensal | Média: o Pluggy é contínuo (webhooks) |
| A12 | O front conhece os tipos do Santander | Baixa |

O que **não** está acoplado, e é o patrimônio a preservar: `Category`, `Rule` +
`Classifier` (exceto as condições de tipo e descrição), `Payee` como conceito, o histórico
(`ChangeRecorder`), a `Resolution`, o algoritmo do `RecurringDetector` e o cálculo do
`GetMonthSummaryUseCase` (exceto um `if`).

---

## A1. A transação pertence a um extrato

**Onde:**
- `domain/transaction/Transaction.java:23`: `private final long statementId;` e `sequence`
  (a posição da linha no PDF).
- `Transaction.java:79`: o único jeito de criar uma transação nova é
  `fromStatementLine(statementId, sequence, StatementLine, now)`.
- Esquema: `bank_transaction(statement_id, line_number)` é chave única.
- `TransactionRepository.findByStatement`, usado pela Conta, pelo import, pela releitura e
  pela lista de extratos.

**Por que é acoplamento:** a identidade de uma movimentação financeira é "a linha N do
documento X". Num sistema financeiro, a movimentação pertence à **conta**; o documento é
uma prova de que ela aconteceu. O Fowler chama isso de separar *source data* de
*processing data*: "Processing data might include which statement it appeared on. It's
worth considering whether to split the source and the processing data into separate
objects" (*Accounting Patterns*, ver documento 3).

**O que impede:**
- Uma transação vinda do Pluggy não tem extrato nem linha. Para caber hoje, seria preciso
  inventar um "extrato" por sincronização, o que contamina o resto (A3, A4).
- Um lançamento visto por duas fontes (o PDF de agosto e o Pluggy) seria duas transações.
- Não dá para digitar um gasto em dinheiro (não há extrato).

## A2. A conta não existe

**Onde:**
- `domain/statement/Statement.java`: `String account` (`"santander:0938/01.027295-4"`).
- `application/account/GetAccountUseCase.java:155`: `parse(account)` tira banco, agência e
  número do texto com `indexOf(':')` e `indexOf('/')`.
- `GetAccountUseCase` agrupa extratos por esse texto para descobrir quais contas existem.

**Por que é acoplamento:** conta é o conceito central de qualquer sistema financeiro
(REA: o *resource*; Fowler: o *Account*; Beancount, GnuCash, Firefly, Actual, Maybe,
Pluggy, Open Finance: todos têm). Aqui ela é um efeito colateral de ter importado um PDF.

**O que impede:**
- Ter mais de uma conta (cartão de crédito, poupança, a aplicação automática, conta em
  outro banco).
- Dizer que tipo de conta é (corrente, cartão…), se é ativo ou passivo, o nome que o
  usuário dá a ela, se está encerrada.
- Transferência entre contas próprias como operação (A7).

## A3. O saldo só existe nas bordas do documento

**Onde:**
- `Statement.openingBalance`/`closingBalance` e `Statement.continuesFrom` (`Statement.java:53`).
- `GetAccountUseCase`: o saldo "atual" é o `closingBalance` do último extrato; a curva é
  o saldo inicial do extrato mais as transações dele, mês a mês.

**Por que é acoplamento:** o conceito de domínio é "**o saldo informado pela instituição
numa data**" (uma âncora, ou *balance assertion* no Beancount; *Valuation* no Maybe) e
"**o saldo calculado** pela soma dos lançamentos". O extrato mensal é um caso particular:
duas âncoras (início e fim do mês). O Pluggy informa o saldo atual da conta, e às vezes
o saldo depois de cada transação (`balance`).

**O que impede:** a tela Conta de mostrar o saldo de hoje; conferir saldos sem documento
mensal; ter saldo de cartão (que é a fatura em aberto, um passivo).

## A4. "Os meses que existem" são os meses importados

**Onde:**
- `application/overview/GetOverviewUseCase.java:50`: os meses vêm de
  `statementRepository.findAll()`; `:53`, "a importar" vai até o mês anterior ao atual
  ("o extrato só sai com o mês fechado").
- `application/trend/GetTrendsUseCase.java:57` e `application/recurring/GetRecurringUseCase.java:66`:
  a janela de análise é recortada pelos meses importados; mês sem extrato é nulo.

**Por que é acoplamento:** o conceito de domínio é **cobertura**: "de quando a quando eu
conheço o que aconteceu nesta conta". Com o PDF, cobertura = meses importados. Com o
Pluggy, cobertura = do início do histórico que a instituição libera (no Open Finance, em
geral até 12 meses para trás; a conferir com o conector) até a última sincronização. O mês é uma **visão de calendário**, não um documento.

**O que impede:** analisar o mês corrente (hoje ele não existe até fechar); misturar
contas com coberturas diferentes; o "A fazer" deixa de fazer sentido como "importar agosto".

## A5. Os fatos da transação são o esquema da linha do Santander

**Onde:**
- `Transaction` guarda `description`, `counterparty`, `documentNumber`, `purchaseDate`,
  `rawText`: exatamente as colunas da `StatementLine`.
- `Transaction.withFacts(int sequence, StatementLine line)` (`:125`) e
  `hasFactsOf(StatementLine)` (`:145`): a revisão de fatos só sabe receber uma linha de
  extrato.
- `transaction_fact_change` guarda a fotografia desses campos.

**Por que é acoplamento:** cada fonte tem o seu esquema. O Open Finance entrega, para a
conta corrente, `transactionId`, `creditDebitType`, `type` (PIX, TED, BOLETO,
RENDIMENTO_APLIC_FINANCEIRA…), `partieCnpjCpf`, `partiePersonType`, banco/agência/conta da
contraparte. Para o cartão: `billId`, `chargeIdentificator`/`chargeNumber` (parcelas),
`transactionDate` × `billPostDate`, `payeeMCC`. O Pluggy acrescenta `merchant` (CNPJ,
CNAE), `paymentData` (pagador, recebedor, motivo) e `creditCardMetadata`. Nada disso cabe na
`StatementLine`.

**O caminho apontado pela literatura:** um **registro de origem** imutável com o payload
bruto (o que já se faz com o `raw_text` e o PDF guardado, ADR-0010) e um **lançamento
normalizado** com os fatos que o domínio entende. O tradutor de cada fonte faz a ponte (a
*anticorruption layer* do DDD).

## A6. `TransactionKind` mistura três coisas, no vocabulário do Santander

**Onde:**
- `domain/transaction/TransactionKind.java`: `DEBIT_CARD`, `PIX_SENT`, `PIX_RECEIVED`,
  `PIX_RETURNED`, `TRANSFER_SENT`, `TRANSFER_RECEIVED`, `BILL_PAYMENT`, `INVESTMENT_YIELD`,
  `OTHER`.
- `infra/statement/SantanderStatementParser.java:77-87`: o mapa de texto do PDF para o
  enum.

| Valor | Meio | Direção | Natureza |
|---|---|---|---|
| `PIX_SENT` | Pix | saída | ? |
| `PIX_RETURNED` | Pix | entrada | **estorno** |
| `TRANSFER_RECEIVED` | TED | entrada | ? (o salário é `TED CONTA SALARIO`) |
| `BILL_PAYMENT` | boleto | saída | ? (gasto, ou pagamento da fatura do cartão?) |
| `INVESTMENT_YIELD` | — | entrada | **rendimento** |
| `DEBIT_CARD` | cartão de débito | qualquer | ? |

**Quem depende do tipo** (e portanto de uma decisão tomada pelo parser do Santander):

| Lugar | O que decide |
|---|---|
| `application/transaction/AutoCategorizer.java:39` | `INCOME = {TRANSFER_RECEIVED, PIX_RECEIVED, INVESTMENT_YIELD}` → "Não é gasto" |
| `AutoCategorizer.pairRefunds` | estorno só existe entre `PIX_RETURNED` e `PIX_SENT` |
| `GetMonthSummaryUseCase` | `PIX_RETURNED` positivo não é "entrada" |
| `GetAccountUseCase` | rendimento não é destaque na curva |
| `Transaction.originalName` (`:187`) | `INVESTMENT_YIELD` vira "Rendimento da aplicação" |
| `Transaction.remembersByDefault` (`:204`) | Pix/TED + "parece pessoa" → não lembrar |
| `domain/rule/Rule.java:107` | condição "tipo" das regras |
| `front/src/app/transaction/transaction-view.ts:21`, `month-page.ts:143`, `transactions-page.ts:124`, `rule/rule-form.ts` | estorno, rendimentos somados, rótulos |

**O que impede:** o Open Finance tem outro vocabulário (18 tipos na conta, 6 no cartão) e
outra separação (`creditDebitType` à parte). Traduzir para este enum perde informação
(`RESGATE_APLIC_FINANCEIRA`, `TARIFA_SERVICOS_AVULSOS`, `ESTORNO` no cartão, `CASHBACK`) e
mantém a natureza da operação decidida pelo tradutor. O ISO 20022 resolve com um código
em três níveis (domínio / família / subfamília); o TigerBeetle, com um `code` que é "o
porquê", separado da mecânica.

## A7. A natureza da operação virou categoria

**Onde:**
- `domain/category/Category.java:22`: `NOT_SPENDING`, categoria do sistema.
- Vão para ela: entradas (`AUTO`), estorno pareado (`AUTO`), saída para "sou eu" (`RULE`),
  e o que o usuário puser lá (transferência própria, por exemplo).
- `GetMonthSummaryUseCase`: o que não "conta como gasto" e é positivo vira entrada.

**Por que é acoplamento:** "Não é gasto" não é uma categoria de gasto; é a resposta para
"**que tipo de operação é esta?**". Com uma conta só, a única forma de dizer "isto é
transferência para mim mesmo" era classificar a perna que se via. Firefly, Actual, YNAB e
Maybe tratam transferência como **operação entre contas**, sem categoria. O Actual: "Transfers
between two On Budget accounts don't have a category because the funds never left your
budget."

**O que impede, e onde vira bug:** o cartão de crédito. Com o Pluggy, a compra no cartão
chega como lançamento na conta-cartão, e o pagamento da fatura chega como saída na conta
corrente (hoje `BILL_PAYMENT` ou `OTHER`, que contam como gasto). Sem a noção de
"pagamento de fatura = transferência da corrente para o cartão", **o mesmo gasto é contado
duas vezes**: na compra e no pagamento. Com "Não é gasto" dá para remendar à mão, mas o
modelo não sabe que as duas pernas são a mesma operação.

## A8. A contraparte é um nome

**Onde:**
- `Transaction.counterparty` (texto), `domain/transaction/Counterparty.java`: `key()`
  normaliza o nome; `GENERIC` (`:20`) é uma lista fixa; `looksLikePerson` (`:58`) é
  heurística sobre palavras.
- `payee_alias.counterparty_key`: a identidade do favorecido é o nome normalizado.
- Juntar nomes cortados em 25 caracteres (ADR-0008).

**Por que é acoplamento:** o ADR-0008 já diz: "Não há CPF, CNPJ nem chave Pix. **O nome é
a única identidade, e ele varia**". Isso é verdade para o PDF. O Open Finance informa o
documento (`partieCnpjCpf`), o tipo de pessoa e a conta da contraparte; o Pluggy acrescenta
o `merchant` com CNPJ e CNAE.

**O que impede:** usar a identidade boa quando ela existe. "Sou eu" poderia ser derivado (o
CPF da contraparte é o seu; a conta de destino é uma das suas) em vez de cadastrado.

## A9. Uma convenção de sinal para uma conta de ativo

**Onde:** ADR-0009 ("negativo = saída, do ponto de vista da conta"); `TransactionKind.accepts`.

**Por que importa agora:** a convenção está certa **por conta**, e o ADR-0009 já previa:
"A partida dobrada explícita fica para quando aparecer 'dividir transação' ou **mais de
uma conta**." No cartão de crédito (passivo), o Pluggy usa o sinal ao contrário: "Positive
amounts indicate debits/charges increasing balance owed". Somar contas exige saber se cada
uma é ativo ou passivo (o *normal balance* do Modern Treasury e do TigerBeetle).

## A10. Não há status

**Onde:** não existe campo; toda transação do PDF já está efetivada.

**O que impede:** o Open Finance tem `completedAuthorisedPaymentType` =
`TRANSACAO_EFETIVADA` | `LANCAMENTO_FUTURO`; o Pluggy, `status` = `PENDING` | `POSTED` (fatura
aberta, parcelas futuras). Um pendente pode mudar de valor, de id ou sumir (Plaid e Pluggy
documentam isso). O domínio precisa decidir se pendente aparece no Mês, se entra na
revisão e o que acontece com as decisões quando ele vira efetivado.

## A11. A ingestão é um lote mensal

**Onde:**
- `ChangeCause.IMPORT`, `AutoCategorizer.categorizePending` ao fim do import e na subida.
- `ChangeRecorder`: "transação nova do extrato não é mudança a desfazer".
- `POST /api/notes/{period}` logo depois do import.

**O que impede:** o Pluggy avisa por webhook a cada mudança (transação criada, atualizada,
removida). As políticas valem (lançamento novo não é decisão; mudança de fato vai para o
histórico), mas a unidade deixa de ser "o mês".

## A12. O front conhece os tipos do Santander

**Onde:** `front/src/app/transaction/transaction-api.ts` (union de tipos e rótulos),
`transaction-view.ts:21`, `month-page.ts:143`, `transactions-page.ts:124`, `rule/rule-form.ts`.

**O que impede:** pouco por si só, mas espalha a decisão de A6: "rendimento" e "estorno"
são conceitos que o backend deveria entregar prontos (a natureza da operação), e não
deduzir de um tipo de fonte.

---

## Como os acoplamentos se ligam

```mermaid
flowchart TB
    A2[A2 conta não existe] --> A3[A3 saldo do documento]
    A2 --> A7[A7 natureza virou categoria]
    A2 --> A9[A9 sinal de uma conta só]
    A1[A1 transação do extrato] --> A4[A4 meses = importados]
    A1 --> A5[A5 fatos = linha do PDF]
    A5 --> A6[A6 tipo do Santander]
    A5 --> A8[A8 contraparte = nome]
    A6 --> A7
    A6 --> A12[A12 front]
    A1 --> A11[A11 lote mensal]
    A5 --> A10[A10 sem status]
```

As duas raízes são **A1** (a transação pertence ao documento) e **A2** (a conta não existe).
Resolvidas essas, o resto vira consequência: A5/A6/A8/A10 se resolvem com um contexto de
ingestão que traduz cada fonte, e A3/A4/A7/A9 se resolvem com conta, âncora de saldo e
operação como conceitos de primeira classe.
