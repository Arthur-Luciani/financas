# Cofre: domínio e modelo de dados

Um mapa do que existe hoje, para entender o projeto sem ler o código inteiro. As
decisões e os porquês estão nos ADRs (`docs/adr/`); aqui fica o **como está**.

> Os diagramas são Mermaid: o GitHub renderiza direto (inclusive em repositório privado),
> e a IntelliJ também, com o plugin Mermaid.

---

## 1. A ideia em uma frase

Uma vez por mês entra o **extrato** do banco. Cada linha vira uma **transação**, que
ganha uma **categoria** de três jeitos: sozinha (entrada, estorno), pelo **cadastro do
favorecido** (categoria padrão, "sou eu") ou pelo usuário na **revisão**. Em cima disso vêm as visões: o **mês**, as
**transações**, os **recorrentes** e a **visão geral** (o "A fazer").

```mermaid
flowchart LR
    PDF[/"PDF do extrato"/] --> ST[Extrato<br/>statement]
    ST -->|"1 linha = 1"| TX[Transação<br/>bank_transaction]
    NOTE[/"Anotações coladas<br/>390 aula de bateria"/] -.->|"pelo valor"| TX
    TX -->|"categoria de"| CAT[Categoria<br/>category]
    PAYEE[Favorecido<br/>payee + payee_alias] -->|"nomes do extrato → apelido, categoria padrão"| TX
    PAYEE --> CAT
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
| **Payee** | Favorecido: nomes do extrato, apelido, categoria padrão, "sou eu" | `domain.payee` | `payee`, `payee_alias` |

| Leitura (não é agregado) | Onde | Calculada a partir de |
|---|---|---|
| Resumo do mês (`MonthSummary`) | `application.transaction` | transações + categorias |
| Visão geral (`Overview`): meses, a importar, a revisar | `application.overview` | extratos + pendentes + favorecidos |
| Favorecidos (`ListPayeesUseCase.Entry`), com sugestões de juntar | `application.payee` | favorecidos + transações |
| Recorrentes (`RecurringPayment`) | `domain.recurring` + `application.recurring` | transações dos últimos 6 meses |
| Fila de revisão | `application.review` | transações pendentes |

```mermaid
flowchart TB
    subgraph web["presentation.web"]
        W1[statement] --- W2[transaction] --- W3[review] --- W4[category] --- W5[overview] --- W6[recurring]
    end
    subgraph app["application"]
        A1[statement] --- A2[transaction] --- A3[review] --- A4[category] --- A5[payee] --- A6[overview] --- A7[recurring]
    end
    subgraph dom["domain"]
        D1[statement] --- D2[transaction] --- D3[category] --- D4[payee] --- D5[recurring]
    end
    subgraph inf["infra"]
        I1[statement<br/>PDF + Santander] --- I2[transaction] --- I3[category] --- I4[payee] --- I5[recurring] --- I6[config<br/>SQLite, conversões]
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
        String rawText  "linhas do PDF, como vieram"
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
        RULE  "cadastro do favorecido"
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

    class Payee {
        Long id
        Set~String~ aliases  "chaves normalizadas"
        String nickname
        Long defaultCategoryId
        boolean self  "sou eu"
    }

    class Rule {
        Long id
        int priority  "menor vale antes"
        boolean enabled
        Long payeeId  "condição: o favorecido"
        TextMatch counterparty  "nome é/contém/começa com"
        TextMatch description  "é/contém"
        Set~TransactionKind~ kinds
        Direction direction  "IN / OUT / nulo"
        BigDecimal amountMin
        BigDecimal amountMax  "exato = min igual a max"
        Integer dayMin
        Integer dayMax
        String title
        Long categoryId
        boolean extraordinary
        matches(transaction, payeeId) bool
    }

    class PayeeBook {
        byKey(key) Payee
        of(transaction) Payee
    }

    class Classifier {
        nameOf(transaction) Name
        categoryFor(transaction) Long
        extraordinary(transaction) bool
        followedRule(transaction) Rule
        groupKeyOf(transaction) String
    }

    class QuickNote {
        BigDecimal amount
        LocalDate date
        String text
    }

    class RecurringPayment {
        String groupKey  "regra, favorecido ou chave"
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
    Payee --> Category : defaultCategoryId
    Rule ..> Payee : payeeId (condição, não FK)
    Rule --> Category : categoryId
    Payee ..> Transaction : aliases ∋ counterpartyKey (por valor, não FK)
    PayeeBook o-- Payee
    Classifier o-- PayeeBook
    Classifier o-- Rule
    QuickNote ..> Transaction : vira note (pelo valor)
    RecurringPayment ..> Transaction : detectado a partir de
```

Pontos que não saltam aos olhos:

- **`ParsedStatement` não é persistido.** É o extrato como foi lido. Só vira `Statement`
  (e as linhas viram `Transaction`) se `checkBalances()` bater: saldo inicial + linhas =
  saldo final, conferindo também o saldo de cada dia.
- **O favorecido se liga à transação pelos nomes do extrato normalizados, não por chave
  estrangeira.** `Counterparty.key("ZP* BLUVERDE")` = `"ZP BLUVERDE"` (maiúsculas, sem
  acento, sem pontuação). Essa chave não é gravada na transação: é calculada. Um
  favorecido pode ter várias (o Open Finance corta o nome em 25 caracteres), e cada chave
  pertence a no máximo um. Chave sem cadastro funciona sem favorecido.
- **O nome na tela não é o favorecido.** A API devolve `name` (o `title` dado pelo
  usuário, o da regra que casou, o apelido ou o que o extrato diz),
  `payeeName` (o nome do favorecido: apelido ou extrato), `originalName` (favorecido,
  descrição, ou "Rendimento da aplicação") e `nameSource` (`MANUAL` | `RULE` | `NICKNAME`
  | `ORIGINAL`).
- **A resolução é gravada (ADR-0012, item 9).** Nome, origem do nome, favorecido
  cadastrado, nome do favorecido e a regra que dá cada campo ficam em `bank_transaction`
  (`Resolution`). O `Reclassifier.refresh()` regrava ao fim de cada lote do histórico;
  as leituras não recalculam. Decidir (reaplicar, prévia, sugestões) usa o `Classifier`.
- **Regras (ADR-0012):** uma lista só, em ordem de prioridade, que não pertence a nenhum
  favorecido: o favorecido é uma condição como as outras (o cadastro, ou o nome do
  extrato é/contém/começa com um texto), junto com descrição (é/contém), tipo, direção,
  faixa de valor sem sinal e dia do mês. Todas as condições precisam casar. Cada campo é
  resolvido **separadamente** pelo `Classifier`: o nome vem da primeira regra que casa e dá
  nome; a categoria, da primeira que dá categoria (senão "sou eu", senão a categoria
  padrão); o extraordinário, de alguma que o marque. O padrão do favorecido (apelido,
  categoria padrão, "sou eu") é o que vale quando nenhuma regra define o campo. A API diz
  qual regra a transação segue (`matchedRule`: a da categoria, senão a do nome), e criar
  regra a partir de uma transação que já segue uma **edita essa regra no lugar**; senão a
  nova entra no topo. Regra que só identifica um favorecido genérico é recusada.
- **Antes de salvar, a prévia** (`RulePreviewer`) simula o cadastro com a mudança e diz o
  que muda, de quais regras a nova tira transações, quais regras acima a escondem e quais
  manuais ela casa (estas só mudam se o usuário as adotar).
- **Toda mudança no cadastro é reaplicada** (`Reclassifier`): todas as pendentes e `RULE`
  vão para o que o cadastro diz (inclusive o extraordinário, que numa `RULE` é das
  regras), e uma `RULE` que perde o motivo volta a ser pendente. `MANUAL` e `AUTO` ficam.
- **`Transaction` é imutável:** `categorize()`, `withNote()` etc. devolvem uma nova
  instância, e o repositório grava.
- **Toda decisão tem histórico** (ADR-0010): cada ação (revisão, correção, Favorecidos,
  import, anotação) é um lote em `change_batch` com o antes e o depois de cada transação,
  de cada favorecido e de cada regra. As tabelas do histórico são só de inclusão (o banco recusa alterar).
  Os casos de uso abrem o lote com `ChangeRecorder.within`; os repositórios que eles
  recebem anotam as mudanças; mudar uma decisão fora de um lote é erro. **Desfazer** um
  lote aplica os "antes" num lote novo (`UNDO`, ligado por `undoes_batch_id`), desde que
  nada do lote tenha mudado depois.
- **Os fatos do extrato ficam guardados** (ADR-0010): o PDF em `statement_file` (dentro
  do banco, para entrar no backup) e o texto de cada movimentação em `raw_text`. Reenviar
  o PDF de um mês importado antes disso guarda o arquivo e completa o texto, sem duplicar.
  Reler o mês (`ReprocessStatementUseCase`) corrige os fatos com o leitor atual mantendo as
  decisões; é um lote com os fatos de antes em `transaction_fact_change`, então dá para
  desfazer.
- **Tendências são leitura (ADR-0013).** Cada mês da janela é o resumo do Mês
  (`GetMonthSummaryUseCase`), então os números batem entre as telas; a janela não começa
  antes do primeiro extrato e o mês sem extrato fica nulo, fora das médias. Os favorecidos
  agrupam pela resolução gravada. Média, variação e destaques ficam no front.
- **`QuickNote` e `RecurringPayment` são valores de domínio, não tabelas.** A anotação
  acaba em `bank_transaction.note`; os recorrentes são recalculados a cada consulta.

---

## 4. A vida de uma transação

```mermaid
stateDiagram-v2
    [*] --> Pendente : importada do extrato

    Pendente --> AUTO : entrada (salário, rendimento, Pix recebido)<br/>ou estorno pareado
    Pendente --> RULE : cadastro do favorecido dá categoria
    Pendente --> MANUAL : revisão, sem "lembrar"
    Pendente --> RULE : revisão com "lembrar"<br/>(categoria padrão, as iguais saem juntas)

    MANUAL --> Pendente : desfazer (Z)
    RULE --> Pendente : desfazer (Z)

    RULE --> RULE : cadastro mudou ("sempre para X", Favorecidos)
    RULE --> Pendente : cadastro não dá mais categoria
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
3. **Cadastro do favorecido:** saída para "sou eu" → "Não é gasto"; senão, a categoria
   padrão (se não estiver arquivada) (`RULE`).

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
(`back/src/main/resources/db/migration`, V1 a V16).

```mermaid
erDiagram
    statement ||--o{ bank_transaction : "tem"
    statement ||--o| statement_file : "arquivo original"
    category ||--o{ bank_transaction : "categoriza"
    category ||--o{ category : "subcategorias (parent_id)"
    category ||--o{ payee : "categoria padrão"
    payee ||--|{ payee_alias : "nomes do extrato"
    category ||--o{ rule : "categoria da regra"

    statement {
        INTEGER id PK
        TEXT account "UK com period; santander:agência/conta"
        TEXT period "UK com account; 2026-08"
        TEXT opening_balance "decimal em texto"
        TEXT closing_balance
        TEXT file_hash "SHA-256 do PDF"
        TEXT imported_at
    }

    statement_file {
        INTEGER statement_id PK "FK"
        BLOB content "o PDF como foi enviado"
        INTEGER size
        TEXT stored_at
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
        TEXT raw_text "linhas do PDF desta movimentação"
        TEXT created_at
        INTEGER payee_id "resolução: favorecido cadastrado"
        TEXT payee_name "resolução: apelido ou extrato"
        TEXT name "resolução: nome mostrado"
        TEXT name_source "MANUAL | RULE | NICKNAME | ORIGINAL"
        INTEGER name_rule_id "regra que dá o nome"
        INTEGER category_rule_id "regra que dá a categoria"
        INTEGER extraordinary_rule_id "regra que marca extraordinário"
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

    payee {
        INTEGER id PK
        TEXT nickname "apelido"
        INTEGER default_category_id FK "categoria padrão"
        INTEGER is_self "0/1: sou eu"
        TEXT created_at
        TEXT updated_at
    }

    payee_alias {
        TEXT counterparty_key PK "favorecido normalizado"
        INTEGER payee_id FK
    }

    rule {
        INTEGER id PK
        INTEGER priority "menor vale antes"
        INTEGER enabled
        INTEGER payee_id "condição; sem FK"
        TEXT counterparty_op "IS | CONTAINS | STARTS_WITH"
        TEXT counterparty_text "normalizado"
        TEXT description_op
        TEXT description_text
        TEXT kinds "PIX_SENT,DEBIT_CARD"
        TEXT direction "IN | OUT | nulo"
        TEXT amount_min "valor sem sinal"
        TEXT amount_max
        INTEGER day_min
        INTEGER day_max
        TEXT title "nome que a regra dá"
        INTEGER category_id FK
        INTEGER extraordinary
    }

    recurring_ignored {
        TEXT group_key PK "rule:7, payee:3, key:ZAMP S A"
        TEXT created_at
    }

    change_batch ||--o{ transaction_change : "antes e depois"
    change_batch ||--o{ payee_change : "fotografias"

    change_batch {
        INTEGER id PK
        INTEGER undoes_batch_id FK "o lote que este desfaz"
        TEXT at
        TEXT cause "IMPORT | STARTUP | REVIEW | DRAWER | NOTES | PAYEE | UNDO"
        TEXT summary "Revisão: Futebol → Hobbies › Futebol"
    }

    transaction_change {
        INTEGER batch_id FK
        INTEGER transaction_id "sem FK"
        TEXT category_source_title_note_before "e extraordinário"
        TEXT category_source_title_note_after
    }

    payee_change {
        INTEGER batch_id FK
        INTEGER payee_id "sem FK"
        TEXT before "JSON; nulo = criado"
        TEXT after "JSON; nulo = removido"
    }

    change_batch ||--o{ transaction_fact_change : "fatos (releitura)"

    transaction_fact_change {
        INTEGER batch_id FK
        INTEGER transaction_id "sem FK"
        TEXT before "JSON completo; nulo = linha nova"
        TEXT after "JSON completo; nulo = linha que saiu"
    }
```

Convenções de armazenamento (`infra.config.JdbcConfig`):

| Tipo Java | Na coluna | Por quê |
|---|---|---|
| `BigDecimal` (dinheiro) | `TEXT` decimal (`"-9.90"`) | sem ponto flutuante, sem perder centavos |
| `LocalDate`, `YearMonth`, `Instant` | `TEXT` ISO (`2026-08-03`, `2026-08`) | ordena certo como texto |
| enums | `TEXT` com o nome | legível no banco |
| `boolean` | `INTEGER` 0/1 | SQLite não tem BOOLEAN |

**Valor com sinal, do ponto de vista da conta: negativo = saída** (ADR-0009). Não há campo
débito/crédito; o tipo precisa concordar com o sinal (`TransactionKind.accepts`: Pix
enviado só sai, rendimento só entra, débito no cartão e "outro" aceitam os dois).

**Migrações:** o app faz backup em `backups/` (ao lado do banco) antes de migrar, e uma
release nunca apaga o que a anterior usa: expandir numa release, contrair na seguinte
(ADR-0009).

Relações que **não** são chave estrangeira: `payee_alias.counterparty_key` casa com a
chave **calculada** do favorecido da transação (`Counterparty.key(counterparty)`), e
`recurring_ignored.group_key` com a identidade calculada por `Classifier.groupKeyOf`, e
`rule.payee_id` com o favorecido (sem FK: regra de favorecido que sumiu não casa com
nada). A `payee_rule` (V9) não é mais lida nem escrita desde a V14 e sai numa release
seguinte (ADR-0009).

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
mesmo grupo em ≥ 2 meses (e em ≥ 60% dos meses desde que apareceu), ≤ 2 vezes por mês,
valor a ±20% da mediana e dia do mês a ±7 dias. Com só 2 meses, o item é "provável". O
grupo é a regra que dá nome (`rule:7`), o favorecido cadastrado (`payee:3`) ou a
chave do extrato (`key:ZAMP S A`): o churrasco para a mesma pessoa não entra no futebol.
Candidatos: saídas do dia a dia, sem extraordinários, "não é gasto" nem favorecido
genérico (a não ser que uma regra dê nome a ela).

**Conta** (`GET /api/account`), sem tabela própria, uma entrada por conta:

- `balance` / `balanceDate`: o saldo final do último extrato e o último dia dele (o app não
  fala com o banco; a tela mostra a data);
- `months`: do primeiro ao último mês importado, em livro-caixa (saldo inicial, entradas,
  saídas, saldo final; tudo o que passou pela conta, inclusive "não é gasto"); buracos
  com `imported: false`; `continues` quando o mês abre com o saldo final do anterior;
- `days`: o saldo no fim de cada dia com movimento (saldo inicial + transações em ordem;
  o fim do mês vale o saldo final do extrato);
- `highlights`: entradas (menos rendimentos) e extraordinários, para marcar na curva.

É o estoque; o Mês é o fluxo ("sobrou no mês" = entradas − gastos), por isso o Mês não
usa a palavra "saldo".

---

## 9. Onde olhar primeiro

| Quero entender… | Arquivo |
|---|---|
| como o PDF vira linhas | `infra/statement/SantanderStatementParser.java` |
| a conferência de saldos | `domain/statement/ParsedStatement.java` (`checkBalances`) |
| o import inteiro | `application/statement/ImportStatementUseCase.java` |
| categorização automática | `application/transaction/AutoCategorizer.java` |
| a revisão e o "lembrar" | `application/review/CategorizeInReviewUseCase.java` |
| correção "só esta" × "sempre" | `application/transaction/RecategorizeUseCase.java`, `RenameUseCase.java` |
| favorecido, apelido, "sou eu" | `domain/payee/Payee.java` |
| regras e de onde vem nome, categoria e extraordinário | `domain/rule/Rule.java`, `Classifier.java`, `application/rule/Reclassifier.java`, `AddRuleUseCase.java` |
| a prévia de uma regra | `application/rule/RulePreviewer.java` |
| a tela Regras | `application/rule/EditRuleUseCase.java`, `front/src/app/rule/` |
| sugestões de regra | `application/rule/SuggestRulesUseCase.java` |
| favorecido normalizado e "parece pessoa" | `domain/transaction/Counterparty.java` |
| o resumo do mês | `application/transaction/GetMonthSummaryUseCase.java` |
| recorrentes | `domain/recurring/RecurringDetector.java` |
| tendências | `application/trend/GetTrendsUseCase.java`, `front/src/app/trend/trends.ts` (média, variação, destaques) |
| anotações | `domain/transaction/QuickNote.java`, `application/transaction/AttachNotesUseCase.java` |
| o schema | `back/src/main/resources/db/migration/V1..V16` |

ADRs: 0001 (arquitetura e fonte de dados) · 0002 (categorização e regras) ·
0003 (subcategorias) · 0004 (Cofre e arquitetura da informação) · 0005 (formato pelo
conteúdo) · 0006 (anotações) · 0007 (recorrentes) · 0008 (favorecidos e nomes) ·
0009 (valor com sinal, backup e migrações) · 0010 (fatos e decisões) · 0011 (base visual,
esconder valores, movimento e Conta) · 0012 (motor de regras) · 0013 (tendências).
