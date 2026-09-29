# Cofre: domínio e modelo de dados

Um mapa do que existe hoje, para entender o projeto sem ler o código inteiro. As
decisões e os porquês estão nos ADRs (`docs/adr/`); aqui fica o **como está**.

> Os diagramas são Mermaid: o GitHub renderiza direto (inclusive em repositório privado),
> e a IntelliJ também, com o plugin Mermaid.

---

## 1. A ideia em uma frase

Uma vez por mês entra o **extrato** do banco. Cada linha vira uma **transação**, que
ganha uma **categoria** de três jeitos: sozinha (entrada, estorno), por uma **regra**
aprendida ou pelo usuário na **revisão**. Em cima disso vêm as visões: o **mês**, as
**transações**, os **recorrentes** e a **visão geral** (o "A fazer").

```mermaid
flowchart LR
    PDF[/"PDF do extrato"/] --> ST[Extrato<br/>statement]
    ST -->|"1 linha = 1"| TX[Transação<br/>bank_transaction]
    NOTE[/"Anotações coladas<br/>390 aula de bateria"/] -.->|"pelo valor"| TX
    TX -->|"categoria de"| CAT[Categoria<br/>category]
    RULE[Regra aprendida<br/>categorization_rule] -->|"favorecido → categoria"| TX
    RULE --> CAT
    TX --> MES([Mês])
    TX --> TRX([Transações])
    TX --> REC([Recorrentes])
    TX --> OV([Visão geral / A fazer])
```

---

## 2. Agregados e pacotes

Cada camada tem um sub-pacote por agregado (ADR-0001). Os agregados de verdade são
quatro; o resto são leituras (views) montadas em `application`.

| Agregado | O que é | `domain` | Tabela |
|---|---|---|---|
| **Statement** | Um extrato mensal importado (uma conta, um mês) | `domain.statement` | `statement` |
| **Transaction** | Uma movimentação da conta, com categoria, extraordinário e anotação | `domain.transaction` | `bank_transaction` |
| **Category** | Categoria ou subcategoria (dois níveis) | `domain.category` | `category` |
| **CategorizationRule** | "Favorecido X vai para a categoria Y" | `domain.rule` | `categorization_rule` |

| Leitura (não é agregado) | Onde | Calculada a partir de |
|---|---|---|
| Resumo do mês (`MonthSummary`) | `application.transaction` | transações + categorias |
| Visão geral (`Overview`): meses, a importar, a revisar | `application.overview` | extratos + pendentes + regras |
| Recorrentes (`RecurringPayment`) | `domain.recurring` + `application.recurring` | transações dos últimos 6 meses |
| Fila de revisão | `application.review` | transações pendentes |

```mermaid
flowchart TB
    subgraph web["presentation.web"]
        W1[statement] --- W2[transaction] --- W3[review] --- W4[category] --- W5[overview] --- W6[recurring]
    end
    subgraph app["application"]
        A1[statement] --- A2[transaction] --- A3[review] --- A4[category] --- A5[rule] --- A6[overview] --- A7[recurring]
    end
    subgraph dom["domain"]
        D1[statement] --- D2[transaction] --- D3[category] --- D4[rule] --- D5[recurring]
    end
    subgraph inf["infra"]
        I1[statement<br/>PDF + Santander] --- I2[transaction] --- I3[category] --- I4[rule] --- I5[recurring] --- I6[config<br/>SQLite, conversões]
    end
    web --> app --> dom
    inf -.->|implementa os ports| app
```

`application` define os **ports** (ex.: `TransactionRepository`, `StatementReader`) e
`infra` os implementa. `domain` não conhece Spring nem JDBC.

---

## 3. Modelo de domínio

```mermaid
classDiagram
    direction LR

    class Statement {
        Long id
        String account  "santander:0938/01.027295-4"
        YearMonth period
        BigDecimal openingBalance
        BigDecimal closingBalance
        String fileHash
        continuesFrom(previous) bool
    }

    class ParsedStatement {
        String account
        YearMonth period
        BigDecimal openingBalance
        BigDecimal closingBalance
        List~StatementLine~ lines
        checkBalances() BalanceCheck
    }

    class StatementLine {
        LocalDate postingDate
        TransactionKind kind
        String description
        String counterparty
        LocalDate purchaseDate
        BigDecimal amount  "negativo = saída"
        BigDecimal balanceAfter
    }

    class Transaction {
        Long id
        long statementId
        LocalDate date
        LocalDate purchaseDate
        TransactionKind kind
        String counterparty
        BigDecimal amount
        Long categoryId  "nulo = pendente"
        CategorySource categorySource
        boolean extraordinary
        String note
        String title  "nome dado pelo usuário"
        counterpartyKey() String
        remembersByDefault() bool
    }

    class TransactionKind {
        <<enum>>
        DEBIT_CARD
        PIX_SENT
        PIX_RECEIVED
        PIX_RETURNED
        TRANSFER_SENT
        TRANSFER_RECEIVED
        BILL_PAYMENT
        INVESTMENT_YIELD
        OTHER
    }

    class CategorySource {
        <<enum>>
        AUTO  "sistema: entrada, estorno"
        RULE  "regra aprendida"
        MANUAL  "usuário, só esta"
    }

    class Category {
        Long id
        Long parentId  "nulo = topo"
        String name
        int position  "ordem = atalho"
        boolean countsAsSpending
        String code  "NOT_SPENDING"
        boolean archived
    }

    class CategorizationRule {
        Long id
        String counterpartyKey
        long categoryId
    }

    class QuickNote {
        BigDecimal amount
        LocalDate date
        String text
    }

    class RecurringPayment {
        String counterpartyKey
        BigDecimal typicalAmount
        List~YearMonth~ months
        boolean confident
    }

    ParsedStatement "1" *-- "*" StatementLine
    ParsedStatement ..> Statement : vira, se os saldos batem
    StatementLine ..> Transaction : vira
    Statement "1" <-- "*" Transaction : statementId
    Transaction --> TransactionKind
    Transaction --> CategorySource
    Transaction "*" --> "0..1" Category : categoryId
    Category "0..1" <-- "*" Category : parentId (subcategoria)
    CategorizationRule --> Category : categoryId
    CategorizationRule ..> Transaction : counterpartyKey (por valor, não FK)
    QuickNote ..> Transaction : vira note (pelo valor)
    RecurringPayment ..> Transaction : detectado a partir de
```

Pontos que não saltam aos olhos:

- **`ParsedStatement` não é persistido.** É o extrato como foi lido. Só vira `Statement`
  (e as linhas viram `Transaction`) se `checkBalances()` bater: saldo inicial + linhas =
  saldo final, conferindo também o saldo de cada dia.
- **A regra se liga à transação pelo favorecido normalizado, não por chave estrangeira.**
  `Counterparty.key("ZP* BLUVERDE")` = `"ZP BLUVERDE"` (maiúsculas, sem acento, sem
  pontuação). Essa chave não é gravada na transação: é calculada.
- **O nome na tela não é o favorecido.** A API devolve `name` (o `title` dado pelo
  usuário ou, sem ele, o que o extrato diz), `originalName` (favorecido, descrição, ou
  "Rendimento da aplicação") e `nameSource` (`MANUAL` | `ORIGINAL`). As regras e os
  recorrentes continuam pelo favorecido do extrato (ADR-0008).
- **`Transaction` é imutável:** `categorize()`, `withNote()` etc. devolvem uma nova
  instância, e o repositório grava.
- **`QuickNote` e `RecurringPayment` são valores de domínio, não tabelas.** A anotação
  acaba em `bank_transaction.note`; os recorrentes são recalculados a cada consulta.

---

## 4. A vida de uma transação

```mermaid
stateDiagram-v2
    [*] --> Pendente : importada do extrato

    Pendente --> AUTO : entrada (salário, rendimento, Pix recebido)<br/>ou estorno pareado
    Pendente --> RULE : favorecido tem regra
    Pendente --> MANUAL : revisão, sem "lembrar"
    Pendente --> RULE : revisão com "lembrar"<br/>(cria a regra, as iguais saem juntas)

    MANUAL --> Pendente : desfazer (Z)
    RULE --> Pendente : desfazer (Z)

    RULE --> RULE : regra corrigida ("sempre para X")
    RULE --> MANUAL : corrigida "só esta"
    MANUAL --> RULE : corrigida "sempre para X"
    MANUAL --> MANUAL : corrigida "só esta"

    note right of AUTO
        Não é editável na gaveta:
        só mostra a explicação.
    end note
    note right of MANUAL
        Nenhuma regra sobrescreve
        uma escolha MANUAL.
    end note
```

A **categorização automática** (`AutoCategorizer`) roda depois de cada import e na subida
do app. Ela só mexe em pendentes e é idempotente, nesta ordem:

1. **Entradas** (TED/Pix recebido, rendimento) → "Não é gasto" (`AUTO`).
2. **Estorno:** Pix devolvido + o Pix enviado de mesmo valor e favorecido → os dois em
   "Não é gasto" (`AUTO`).
3. **Regras:** favorecido com regra (e categoria não arquivada) → categoria da regra (`RULE`).

---

## 5. O import, passo a passo

```mermaid
sequenceDiagram
    actor U as Usuário
    participant M as Modal Importar
    participant I as ImportStatementUseCase
    participant R as ContentStatementReader
    participant F as SantanderStatementParser
    participant A as AutoCategorizer
    participant N as AttachNotesUseCase

    U->>M: solta o PDF (+ anotações)
    M->>I: POST /api/statements
    I->>R: read(bytes)
    R->>R: é PDF? (cabeçalho %PDF-)<br/>é OFX? recusa com mensagem
    R->>F: recognizes(texto)? (marcas do extrato)
    F-->>I: ParsedStatement (conta, mês, saldos, linhas)
    alt mês já importado (conta + mês)
        I-->>M: ALREADY_IMPORTED (nada gravado)
    else saldos não batem
        I-->>M: BALANCE_MISMATCH (nada gravado)
    else ok
        I->>I: grava Statement + Transactions
        I->>A: categorizePending()
        I-->>M: IMPORTED (lidas, pendentes, avisos de mês faltando)
    end
    opt havia anotações
        M->>N: POST /api/notes/{mês}
        N-->>M: associadas / ambíguas (usuário escolhe) / sem par / não entendidas
    end
```

---

## 6. Modelo de dados (SQLite)

Arquivo em `~/.financas/financas.db`, com o schema versionado pelo Flyway
(`back/src/main/resources/db/migration`, V1 a V7).

```mermaid
erDiagram
    statement ||--o{ bank_transaction : "tem"
    category ||--o{ bank_transaction : "categoriza"
    category ||--o{ category : "subcategorias (parent_id)"
    category ||--o{ categorization_rule : "destino"

    statement {
        INTEGER id PK
        TEXT account "UK com period; santander:agência/conta"
        TEXT period "UK com account; 2026-08"
        TEXT opening_balance "decimal em texto"
        TEXT closing_balance
        TEXT file_hash "SHA-256 do PDF"
        TEXT imported_at
    }

    bank_transaction {
        INTEGER id PK
        INTEGER statement_id FK "UK com line_number"
        INTEGER line_number "ordem no extrato"
        TEXT posted_on "data do lançamento"
        TEXT purchased_on "data da compra (débito)"
        TEXT kind "TransactionKind"
        TEXT description "DEBITO VISA ELECTRON BRASIL"
        TEXT counterparty "estabelecimento / favorecido"
        TEXT document_number
        TEXT amount "negativo = saída"
        INTEGER category_id FK "nulo = pendente"
        TEXT category_source "AUTO | RULE | MANUAL"
        INTEGER extraordinary "0/1"
        TEXT note "anotação do usuário"
        TEXT title "nome dado pelo usuário"
        TEXT created_at
    }

    category {
        INTEGER id PK
        TEXT name UK "único no app todo"
        INTEGER position "ordem entre irmãs"
        INTEGER counts_as_spending "0/1"
        TEXT code UK "NOT_SPENDING"
        INTEGER parent_id FK "nulo = topo"
        INTEGER archived "0/1"
    }

    categorization_rule {
        INTEGER id PK
        TEXT counterparty_key UK "favorecido normalizado"
        INTEGER category_id FK
        TEXT created_at
        TEXT updated_at
    }

    recurring_ignored {
        TEXT counterparty_key PK "marcado: não é recorrente"
        TEXT created_at
    }
```

Convenções de armazenamento (`infra.config.JdbcConfig`):

| Tipo Java | Na coluna | Por quê |
|---|---|---|
| `BigDecimal` (dinheiro) | `TEXT` decimal (`"-9.90"`) | sem ponto flutuante, sem perder centavos |
| `LocalDate`, `YearMonth`, `Instant` | `TEXT` ISO (`2026-08-03`, `2026-08`) | ordena certo como texto |
| enums | `TEXT` com o nome | legível no banco |
| `boolean` | `INTEGER` 0/1 | SQLite não tem BOOLEAN |

Relações que **não** são chave estrangeira: `categorization_rule.counterparty_key` e
`recurring_ignored.counterparty_key` casam com a chave **calculada** do favorecido da
transação (`Counterparty.key(counterparty)`).

---

## 7. Como uma transação conta no mês

A mesma regra vale no resumo do mês (backend) e na lista de Transações (front,
`transaction-view.ts`):

| Situação | Exemplo | Entra no gasto? | Aparece como |
|---|---|---|---|
| Saída com categoria que conta como gasto | Débito · GIASSI → Mercado | **Sim** | a categoria |
| Saída pendente | Pix · Pessoa C, sem categoria | **Sim**, em "Sem categoria" | Sem categoria |
| Saída marcada **extraordinário** | Pix · bateria R$ 9.459 | Só no "com extraordinários" | a categoria + selo |
| Entrada ("Não é gasto") | TED salário, rendimento | Não; vai para **Entradas** | Entrada |
| Estorno pareado | Pix 22,57 + Pix devolvido 22,57 | Não (os dois se anulam) | Não é gasto · estorno |
| Outra coisa em "Não é gasto" | transferência própria | Não | Não é gasto |
| Entrada numa categoria de gasto | reembolso marcado como Restaurantes | **Subtrai** do gasto da categoria | a categoria |

- **Gasto do dia a dia** = gasto sem extraordinários. **Gasto total** = com eles.
- **Saldo do mês** = entradas − gasto total.
- O total de uma categoria de topo = **soma das partes** (subcategorias + "Geral"). Cada
  transação está em um lugar só.

---

## 8. Leituras derivadas

**Visão geral** (`GET /api/overview`), a base do "A fazer":

- `months`: do primeiro ao último mês importado; os buracos vêm com `imported: false`;
- `toImport`: buracos + meses já fechados depois do último (o extrato só sai com o mês fechado);
- `toReview`: um item por mês com pendentes (quantidade e valor sem categoria);
- `ruleCount`.

**Recorrentes** (`GET /api/recurring`), recalculados a cada consulta nos últimos 6 meses:
mesmo favorecido em ≥ 2 meses (e em ≥ 60% dos meses desde que apareceu), ≤ 2 vezes por
mês, valor a ±20% da mediana e dia do mês a ±7 dias. Com só 2 meses, o item é "provável".
Candidatos: saídas do dia a dia, sem extraordinários, "não é gasto" nem favorecido genérico.

---

## 9. Onde olhar primeiro

| Quero entender… | Arquivo |
|---|---|
| como o PDF vira linhas | `infra/statement/SantanderStatementParser.java` |
| a conferência de saldos | `domain/statement/ParsedStatement.java` (`checkBalances`) |
| o import inteiro | `application/statement/ImportStatementUseCase.java` |
| categorização automática | `application/transaction/AutoCategorizer.java` |
| a revisão e o "lembrar" | `application/review/CategorizeInReviewUseCase.java` |
| correção "só esta" × "sempre" | `application/transaction/RecategorizeUseCase.java` |
| favorecido normalizado e "parece pessoa" | `domain/transaction/Counterparty.java` |
| o resumo do mês | `application/transaction/GetMonthSummaryUseCase.java` |
| recorrentes | `domain/recurring/RecurringDetector.java` |
| anotações | `domain/transaction/QuickNote.java`, `application/transaction/AttachNotesUseCase.java` |
| o schema | `back/src/main/resources/db/migration/V1..V7` |

ADRs: 0001 (arquitetura e fonte de dados) · 0002 (categorização e regras) ·
0003 (subcategorias) · 0004 (Cofre e arquitetura da informação) · 0005 (formato pelo
conteúdo) · 0006 (anotações) · 0007 (recorrentes).
