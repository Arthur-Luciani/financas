# Cofre: domínio e modelo de dados

O vocabulário do Cofre: as palavras de cada contexto, o que significam, como se relacionam e os ADRs que as
decidiram. Os porquês estão nos ADRs (`docs/adr/`, a partir do [ADR-0014](adr/0014-livro-em-partida-dobrada.md)); o
como, no código e no Javadoc; as invariantes, nos testes ([ADR-0051](adr/0051-entender-antes-de-decidir.md), item 4).
Esta página descreve o que existe e só muda quando um conceito muda.

> Os diagramas são Mermaid: o GitHub renderiza direto (inclusive em repositório privado), e a
> IntelliJ também, com o plugin Mermaid.

---

## 1. A ideia em uma frase

O Pluggy (Open Finance) entrega as **contas** e os **lançamentos** do banco. Cada lançamento vira uma
**transação** num **livro em partida dobrada**: o lançamento de fato na conta corrente e uma
**contrapartida** que diz para onde o dinheiro foi ou de onde veio (uma **categoria**, outra conta sua,
o saldo inicial). A contrapartida nasce em "A classificar" e é decidida pelo app (automático, **regras**,
**favorecidos**) ou pelo usuário na **revisão**. Em cima do livro vêm as leituras: o **Mês**, as
**Transações**, as **Contas** (era o Início), as **Tendências**, os **Recorrentes** e o **A fazer**. Toda decisão passa
por uma **alteração** do histórico, que se desfaz.

```mermaid
flowchart LR
    PLUGGY[/"Pluggy<br/>contas, transações, saldo"/] --> SRC[Fontes<br/>conciliação, registros de origem]
    SRC -->|"fato + A classificar"| LEDGER[Livro<br/>contas, transações, lançamentos, âncoras]
    CLS[Classificação<br/>favorecidos, regras, revisão] -->|"troca a contrapartida"| LEDGER
    LEDGER --> INS([Leituras<br/>Mês, Transações, Contas, Tendências, Recorrentes, A fazer])
    CLS --> INS
    HIST[(Histórico<br/>alterações, antes/depois)] -.- LEDGER
    HIST -.- CLS
```

As telas e o que cada uma mostra estão no [`README.pt-BR.md`](../README.pt-BR.md); as rotas da API, no
[`docs/api.md`](api.md).

---

## 2. Contextos e pacotes

O código fica em `back/src/main/java/dev/financas/`, um pacote por contexto (ADR-0015), cada um com
`domain`, `application`, `infra` e `web`, e um sub-pacote por agregado (ADR-0001).

| Contexto | Pacote | As palavras dele |
|---|---|---|
| Livro | `ledger` | conta, categoria, conta de sistema, conta a receber, transação, lançamento, fato, contrapartida, natureza, saldo, âncora, cobertura |
| Classificação | `classification` | favorecido, identificador, apelido, regra, regra do favorecido, resolução, revisão, marca de revisão, palpite, sugestão, racha, empresa, pedido do email |
| Fontes | `sources` | conexão, mapa de contas, registro de origem, sincronização, conciliação, fonte parada |
| Leituras | `insights` | Mês, Transações, Contas, Tendências, Recorrentes, A fazer |
| Histórico | `history` | alteração, causa, fotografia, desfazer, evento de domínio |
| Aplicação | `boot` | monta tudo: banco, backup, acesso pelo celular (ADR-0023, ADR-0025), a demonstração (ADR-0024), a migração do app antigo (ADR-0022) |

```mermaid
flowchart BT
    ledger --> history
    classification --> ledger
    sources --> ledger
    insights --> ledger
    insights --> classification
    classification --> history
    sources --> history
    boot --> ledger & classification & sources & insights & history
```

- `domain` é Java puro; `application` define os ports e `infra` os implementa; `web` só valida, chama o caso de uso
  e serializa. O ArchUnit verifica isso e as dependências acima.
- O front (`front/`, Angular) fala com a API pelos tipos gerados do contrato (ADR-0020, ADR-0032).

---

## 3. O Livro (`ledger`)

```mermaid
classDiagram
    direction LR
    class Account {
        name  "único sem caixa"
        klass  "ASSET | LIABILITY | EXPENSE | INCOME | EQUITY"
        type  "CHECKING, CATEGORY, RECEIVABLE, SYSTEM..."
        parent  "dois níveis"
        archived
        openedOn, closedOn
    }
    class Transaction {
        date  "data da operação"
        title, note
        extraordinary
        source  "AUTO | RULE | MANUAL"
    }
    class Entry {
        amount  "com sinal"
        postedOn  "data na conta"
        status  "PENDING | POSTED | REMOVED"
        role  "FACT | COUNTER"
        channel  "só no fato"
        counterparty  "a informada pela fonte"
    }
    class BalanceAssertion {
        date
        balance
    }
    Transaction "1" *-- "2..*" Entry : somam zero
    Entry "*" --> "1" Account
    Account "0..1" <-- "*" Account : mãe
    Account "1" -- "*" BalanceAssertion
```

- **Conta**: uma entidade só, com **classe** e **tipo** (ADR-0014, item 2). A classe dá o sinal: ativo e despesa
  crescem no positivo; passivo, receita e patrimônio, no negativo. Nome único sem diferenciar caixa, dois níveis (a
  filha herda classe e tipo da mãe), posição entre as irmãs; arquivar a mãe arquiva as filhas.
- **Categoria**: uma conta de despesa ou de receita; a tela continua chamando-as de "categorias".
- **Conta acompanhada**: a que recebe lançamentos de fato da fonte e entra no patrimônio, na cobertura e nas âncoras
  (a corrente).
- **Conta a receber** (`RECEIVABLE`, ADR-0048): ativo **não acompanhado**, uma filha por devedor (uma pessoa ou um
  grupo, "Ana e Bruno") sob a mãe "A receber". O saldo dela é o que o devedor deve; saldo negativo é o que o usuário
  deve. Como é ativo, o que vai para ela é transferência, fora do gasto do Mês e do patrimônio.
- **Contas de sistema**, as de que o próprio Livro precisa:

  | Conta | Classe | Para quê |
  |---|---|---|
  | A classificar | patrimônio | a contrapartida de quem ainda não foi classificado |
  | Saldo inicial | patrimônio | o saldo de abertura de cada conta acompanhada |
  | Contas próprias não acompanhadas | ativo | o destino de uma regra para uma conta sua que não é acompanhada (hoje a migração do app antigo e a demonstração) |
  | Receitas | receita | entradas sem regra |
  | Rendimentos | receita | o rendimento da conta |

- **Transação**: um conjunto de **lançamentos** que **soma zero**. Gastar R$ 10 é `corrente −10 / Mercado +10`; o
  salário é `corrente +4.100 / Receitas −4.100`.
- **Fato** e **contrapartida**: o fato é o lançamento numa conta acompanhada que veio da fonte e só muda por revisão
  da fonte; a contrapartida é a decisão. **Classificar** é trocar a conta da contrapartida; **dividir** é ter várias;
  **juntar** funde duas transações (transferência entre contas suas, estorno).
- **Natureza**: gasto, receita, reembolso, transferência, pagamento de dívida, estorno, ajuste, pendente. Derivada das
  classes das contas, nunca guardada.
- **Meio** (Pix, TED, boleto, débito, crédito, tarifa, rendimento, saque, depósito, estorno, outro) e **contraparte
  informada** (nome, documento, tipo de pessoa, conta): o que a fonte diz do fato.
- **Status** do fato: pendente e efetivado aparecem; removido (sumiu da fonte) fica guardado e não conta.
- **Extraordinário** (fora da rotina): a transação que o Mês pode deixar de fora do dia a dia.
- **Saldo**: sempre calculado pelos lançamentos, efetivado ou com pendentes.
- **Âncora**: "no fim deste dia o saldo era X", segundo a fonte. A mais antiga dá o **saldo de abertura**, contra
  "Saldo inicial" (ADR-0021), refeito junto com a alteração que mexe nos lançamentos da conta. Cada âncora confere o
  saldo calculado.
- **Cobertura**: que trechos de cada conta estão conferidos por âncoras; o mês é coberto, parcial ou sem dados
  (ADR-0019, item 1).

ADRs: [0014](adr/0014-livro-em-partida-dobrada.md), [0019](adr/0019-leituras-sobre-o-livro.md),
[0021](adr/0021-inicio-do-historico.md), [0048](adr/0048-contas-a-receber.md).

---

## 4. A Classificação (`classification`)

```mermaid
flowchart LR
    ID[identificadores<br/>documento, conta, nome] --> PAYEE[favorecido<br/>apelido]
    PAYEE --> RULE[regra<br/>condições → ações]
    RULE -->|"contrapartida, nome,<br/>extraordinário"| TX[transação]
    COMPANY[empresa<br/>pelo CNPJ] -.->|"nome, ramo"| PAYEE
    TX --> RES[resolução<br/>favorecido, nome, regras seguidas]
    REVIEW[revisão] -->|"só esta ou Sempre para"| TX
    REVIEW --> MARK[marca de revisão]
    ORDER[pedido do email] -.->|"título"| TX
```

**Quem está do outro lado**

- **Favorecido**: o padrão de quem está do outro lado de um fato. Tem **identificadores** (documento, conta
  bancária, nomes), cada um de no máximo um favorecido, e um **apelido**. A resolução procura por documento, depois
  conta, depois nome. Não tem conta própria: a conta dele é uma regra (ADR-0036).
- **Juntar e separar favorecidos**: dois favorecidos viram um, ou um identificador sai para outro; "São diferentes"
  dispensa a sugestão de juntar.
- **Empresa**: o que o cadastro de empresas (BrasilAPI) diz de um CNPJ: nome fantasia, razão social, CNAE principal e
  a descrição dele (o **ramo**), ou "o CNPJ não existe". Consultada uma vez por CNPJ, quando um favorecido ganha um
  CNPJ ou uma contraparte o informa; CPF nunca. É fato externo: não passa por alteração nem se desfaz (ADR-0041,
  ADR-0045, ADR-0046).
- **Nome mostrado**: apelido > nome da empresa > nome informado pela fonte (escrito em caixa normal, ADR-0030) >
  descrição do lançamento. É calculado, nunca gravado; a origem (apelido, empresa, fonte) vai junto. A transação é
  chamada pelo título, senão pelo nome da regra, senão pelo do favorecido (ADR-0046).

**Regras**

- **Regra**: condições sobre o fato, que precisam casar todas (favorecido, contraparte e descrição com "é",
  "contém" ou "começa com", meios, direção, valor, dia do mês, conta, documento), e ações (nome, conta de
  contrapartida, extraordinário).
- **Regra do favorecido**: a que tem como condição só o favorecido (com ou sem direção) e como ação só uma conta. É o
  "Sempre para" da revisão e do diálogo de regra (ADR-0038). A conta é uma categoria ou uma conta sua; uma conta sua
  já é transferência pela classe, e a classificação não reconhece um "sou eu".
- **Especificidade e prioridade**: vale antes a regra com mais condições; a prioridade (a ordem manual) desempata
  entre as de mesma especificidade; regras desligadas ficam guardadas (ADR-0036).
- **Cascata da contrapartida** (ADR-0017, item 4): a escolha à mão fica → estorno pareado pela fonte → a primeira
  regra que dá uma conta que serve → entrada em conta de ativo vai para Rendimentos ou Receitas → pendente. Nome e
  extraordinário seguem cascatas parecidas.
- **Classificador sob demanda** (ADR-0052, item 6): cada operação monta o classificador só com as candidatas das
  transações que ela olha: os favorecidos donos dos identificadores delas (com todas as regras deles), as regras
  sem favorecido que podem casar (o banco filtra por conta, documento, direção, valor, dia e texto), as contas que
  essas regras citam e as dos lançamentos, e os nomes de empresa desses CNPJs. O banco filtra, o domínio decide: o
  resultado é o mesmo do cadastro inteiro (`Candidates`).
- **Origem da classificação**: `AUTO` (o app, sem regra), `RULE` (uma regra), `MANUAL` (o usuário).
- **Reaplicar**: ao fim de cada alteração, o app classifica as pendentes; mudar o cadastro reaplica só nas pendentes,
  e as já classificadas ficam onde estão (ADR-0033, item 3). O desfazer não reaplica: só restaura.
- **Resolução**: para cada transação, o favorecido, o nome, as regras que ela seguiu e a chave do nome informado
  pela fonte, gravados para as telas só lerem. A **identidade** de quem está do outro lado é o favorecido, senão a
  chave do nome sem cadastro, a mesma que o classificador dá; é por ela que a lista de Favorecidos agrupa e procura no
  banco (ADR-0055).
- **Lista de Favorecidos por página** (ADR-0055): a contagem por identidade, a ordem (mais transações, depois o nome
  mostrado), a busca e os filtros saem do banco, pela resolução; só os itens da página são montados (o movimento, as
  dicas de regra, a ficha e as regras de cada um). O nome mostrado é o da resolução da primeira transação com nome
  informado; sem ela, o do cadastro (apelido, nome da empresa ou o primeiro identificador). As sugestões de juntar, o
  filtro "Juntar?" e a contagem do chip também saem do banco, por consulta e sem pares guardados: os começos de cada
  nome com 20 letras ou mais procurados entre os nomes, e o mesmo CNPJ base, sem os pares dispensados.
- **Prévia**: o que uma regra criada, editada ou apagada muda antes de gravar; "aplicar também" leva junto as já
  classificadas escolhidas.

**Revisão**

- **Revisão**: a fila de pendentes do mês. A decisão é "só esta" (`MANUAL`) ou "Sempre para" o favorecido, que grava
  a regra dele e leva junto as pendentes iguais. O nome digitado é o título desta transação (ADR-0033, item 2).
- **Palpites**: até três contas sugeridas, com o motivo: para onde foram as do favorecido, depois as dos favorecidos
  do mesmo ramo (ADR-0041), depois as de nome parecido; nenhum sem base (`docs/heuristicas.md`).
- **Marca de revisão**: cada transação que saiu da fila por uma decisão aponta para a escolhida e guarda se foi
  "Sempre para" ou uma regra criada ali (ADR-0033, item 4). A fila mostra as revisadas com o como de cada uma; uma
  revisada se muda na própria revisão (item 5). A transação que volta a ficar pendente perde a marca.
- **Sugestões** (ADR-0040): só com base, três ou mais escolhas à mão que a regra casaria, todas na mesma conta. A
  correção repetida, o favorecido que **pede regra** (ADR-0039) e a junção (valores opostos, datas próximas).
  "Não sugerir" fica guardado pela assinatura, fora do histórico.

**Dividir a conta e o pedido**

- **Racha** (ADR-0048): dividir uma saída entre a parte do usuário, numa categoria, e uma parte por devedor, na conta
  a receber dele. O Pix de quem deve, mandado à mão para a conta a receber, ensina a regra "favorecido, entrada →
  conta do devedor".
- **Pedido do email** (ADR-0042, ADR-0044): para cada gasto, o pedido de compra achado no Gmail pelo valor e pela
  data, lido por um modelo local. O resultado é "achou" (com os itens), "nada" ou "ambíguo". O "achou" dá o título da
  transação numa alteração "Pedidos do email", que se desfaz; o título escrito pela pessoa fica. A busca em si é fato
  externo.

ADRs: [0017](adr/0017-classificacao-no-livro.md), [0030](adr/0030-nomes-do-banco-em-caixa-normal.md),
[0033](adr/0033-classificacao-previsivel.md), [0036](adr/0036-regras-por-especificidade.md),
[0038](adr/0038-card-de-regra.md), [0039](adr/0039-favorecidos-que-pedem-regra.md),
[0040](adr/0040-sugestao-de-regra-so-com-base.md), [0041](adr/0041-consulta-de-cnpj.md),
[0042](adr/0042-pedidos-do-email.md), [0044](adr/0044-pedidos-pelo-modelo-local-e-configuracao-pela-tela.md),
[0046](adr/0046-um-nome-mostrado-por-dado.md), [0048](adr/0048-contas-a-receber.md).

---

## 5. As Fontes (`sources`)

- **Conexão**: o item do Pluggy, o estado que ele informou e a última sincronização.
- **Mapa de contas**: liga cada conta da fonte a uma conta do Livro (a corrente vira uma conta acompanhada na
  primeira leitura) ou a ignora (cartão, por enquanto).
- **Registro de origem**: o que a fonte entregou, como chegou, só de inclusão; o de transação aponta para o
  lançamento de fato que gerou ou revisou ("Como veio do banco").
- **Sincronização** (ADR-0018): na subida, no "Sincronizar agora" e a cada hora, quando o Pluggy tem novidade. Entra
  numa alteração que não se desfaz. A primeira leitura vai desde o **início do histórico** (ADR-0021).
- **Conciliação**: para cada transação da fonte, nova, revisão, a mesma ou removida. A revisão muda o fato e mantém as
  decisões; a classificação feita no pendente sobrevive quando ele é efetivado.
- **Âncora**: o saldo que a fonte informa vira âncora do fim do dia anterior.
- **Fonte parada**: o Pluggy mais de 36 h sem atualizar; o "A fazer" e o Sistema avisam e levam ao Meu Pluggy.

O domínio não conhece o vocabulário da fonte: a tradução fica neste contexto.

ADRs: [0018](adr/0018-fontes-pluggy-sob-demanda.md), [0021](adr/0021-inicio-do-historico.md).

---

## 6. O Histórico (`history`)

- **Alteração** (ADR-0016, ADR-0050; "change set" no código): toda decisão entra numa. Uma alteração dentro de outra
  entra na de fora, alteração vazia não é gravada, e mudar algo fora de uma alteração é erro.
- **Fotografia**: o antes e o depois de cada agregado que a alteração mudou (transação, conta, favorecido, regra,
  marca de revisão); sem antes é criado, sem depois é apagado.
- **Causa**: por que a alteração existe. O que vem da fonte fica registrado, mas não se desfaz:

  | Causa | Desfaz? |
  |---|---|
  | `TRANSACTION`, `ACCOUNTS`, `REVIEW`, `RULES`, `PAYEES`, `MIGRATION`, `DEMO`, `ORDERS`, `UNDO` | sim |
  | `SYNC`, `ANCHOR` (fatos da fonte) | não |

- **Desfazer**: confere que cada agregado está como a alteração deixou (senão, diz quais alterações mexeram depois),
  grava uma alteração nova, e desfazer o desfazer é refazer. Os fatos que a fonte revisou depois ficam como estão.
- **Evento de domínio** (ADR-0045): o que aconteceu, levantado pela entidade, gravado na mesma transação de banco e
  entregue depois do commit ao trabalho em segundo plano (a consulta da empresa, a busca do pedido). A tela "Em segundo
  plano" do Sistema mostra o que falhou.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../.github/readme/eventos-de-dominio-escuro.svg">
  <img src="../.github/readme/eventos-de-dominio-claro.svg" width="960" alt="Em cima, o caminho de um evento: a entidade o levanta, o repositório que grava o publica e o registro grava a publicação na mesma transação; com rollback, a publicação some e ninguém é acordado; depois do commit, o listener assíncrono chama o caso de uso, que relê o estado. Embaixo, os estados de uma publicação: pendente; concluída quando dá certo; esperando a fonte quando ela está fora, com espera crescente, sem nunca parar; falhou quando o erro é do próprio item; parada na quinta falha, até o Tentar de novo do Sistema.">
</picture>

1. A entidade levanta o evento ao mudar de estado.
2. O repositório que grava publica, e a publicação é gravada na mesma transação.
3. Commit. Com rollback, a publicação some junto, e ninguém é acordado.
4. Depois do commit, o trabalho chama o caso de uso, que relê o estado e descarta o evento que deixou de valer.
5. A publicação: deu certo, **concluída**; fonte fora, **esperando a fonte** (espera crescente, sem nunca parar) e de
   novo **pendente**; erro do próprio item, **falhou**, e na 5ª falha **parada**, até o "Tentar de novo" do Sistema.

ADRs: [0016](adr/0016-historico-generico-por-fotografia.md), [0045](adr/0045-eventos-de-dominio.md),
[0050](adr/0050-alteracao-e-change-set.md).

---

## 7. As leituras (`insights`)

| Leitura | O que conta |
|---|---|
| **Mês** | pela data da operação: gasto por categoria de topo (reembolso abate), entradas por categoria de receita, "Sem categoria" com as saídas pendentes, "Sobrou" = entradas − gasto; dia a dia sem os extraordinários, ou com eles |
| **Transações** | a busca por período, natureza, categoria, conta, favorecido e texto, e só as ainda pendentes no banco; sem período (o favorecido ou a conta), uma página por vez, com o total e o gasto de todas |
| **Contas** (era o Início) | o patrimônio das contas acompanhadas, o saldo, a curva e o livro mês a mês pela data de cada lançamento, com a cobertura; os devedores com saldo em aberto (ADR-0029, ADR-0048) |
| **Tendências** | os números do Mês, mês a mês; média só dos meses cobertos; variação relevante |
| **Recorrentes** | o que se repete nos gastos, mês a mês; "Não é recorrente" fica guardado |
| **A fazer** | meses a revisar, contas sem dados novos, saldos que não batem, conexões com erro ou paradas |

O mês parcial aparece marcado e fica fora das médias (ADR-0019). Os critérios que adivinham (o recorrente, o
palpite) estão em [`docs/heuristicas.md`](heuristicas.md).

ADRs: [0019](adr/0019-leituras-sobre-o-livro.md), [0027](adr/0027-navegacao-historia-e-vocabulario.md),
[0029](adr/0029-inicio-so-com-a-conta.md).

---

## 8. A vida de uma transação

```mermaid
sequenceDiagram
    participant P as Pluggy
    participant S as Fontes
    participant L as Livro
    participant C as Classificação
    participant H as Histórico
    participant U as Usuário
    P->>S: transação nova (JSON)
    S->>L: corrente −87,40 / A classificar +87,40 (alteração SYNC)
    L->>C: fim da alteração: classificar a pendente
    C->>L: regra ou favorecido → Mercado (RULE), ou fica pendente
    U->>C: revisão: Mercado, Sempre para o favorecido
    C->>L: contrapartida em Mercado (RULE) + regra do favorecido, e as pendentes dele vão junto
    C->>C: marca de revisão nela e nas que saíram junto (vão para "Revisadas")
    U->>C: depois: a regra muda de conta
    C->>L: só as pendentes mudam, e a de Mercado fica (salvo "aplicar também")
    C->>H: alteração REVIEW (antes/depois)
    U->>H: Desfazer
    H->>L: volta à fotografia de antes (alteração UNDO)
    P->>S: o pendente foi efetivado (outro id, mesmo valor)
    S->>L: revisão do fato: status POSTED, decisões ficam
```

---

## 9. Modelo de dados (SQLite)

Um banco SQLite: o do Cofre instalado em `C:\ProgramData\Domus\Cofre\dados\cofre.db`, o de desenvolvimento em
`~/.financas/cofre.db`. O schema é o das migrações Flyway em
[`back/src/main/resources/db/cofre`](../back/src/main/resources/db/cofre), com backup automático antes de migrar um
banco com dados. Dinheiro em `TEXT` decimal com duas casas, datas em `TEXT` ISO, enums pelo nome, `AUTOINCREMENT` em
tudo (o desfazer recria com o mesmo id).

São 22 tabelas. O diagrama mostra as que se ligam a algo: **linha cheia** é chave estrangeira no banco, **tracejada** é
ligação lógica, sem chave estrangeira (de propósito: a marca de revisão e a resolução sobrevivem à transação juntada e
desfeita; a empresa casa pelo valor do CNPJ).

```mermaid
erDiagram
    account ||--o{ account : "parent_id"
    account ||--o{ entry : "account_id"
    account ||--o{ balance_assertion : "account_id"
    account |o--o| ledger_transaction : "opening_balance_of"
    account |o--o{ rule : "account_id (condição)"
    account |o--o{ rule : "counter_account_id"
    account |o--o{ source_account : "account_id"
    ledger_transaction ||--|{ entry : "transaction_id"
    ledger_transaction ||--o| transaction_resolution : "transaction_id"
    ledger_transaction ||--o| order_search : "transaction_id"
    ledger_transaction ||..o| review_mark : "transaction_id, decided_with"
    payee ||--o{ payee_identifier : "payee_id"
    payee |o--o{ rule : "payee_id"
    payee |o..o{ transaction_resolution : "payee_id"
    rule |o..o{ transaction_resolution : "name_rule_id, account_rule_id, extraordinary_rule_id"
    payee_identifier |o..o| company : "value = cnpj (DOCUMENT)"
    source_connection ||--o{ source_account : "connection_id"
    source_connection ||--o{ source_record : "connection_id"
    entry |o--o{ source_record : "entry_id"
    source_record |o..o{ balance_assertion : "source_record_id"
    change_set |o--o| change_set : "undoes_change_set_id"
    change_set ||--o{ aggregate_change : "change_set_id"

    account {
        INTEGER id PK
        TEXT name UK
        TEXT klass
        TEXT type
        INTEGER parent_id FK
        INTEGER position
        INTEGER archived
        TEXT system_code UK
        TEXT opened_on
        TEXT closed_on
        TEXT details "JSON"
    }
    ledger_transaction {
        INTEGER id PK
        TEXT date
        TEXT title
        TEXT note
        INTEGER extraordinary
        TEXT source
        INTEGER opening_balance_of FK
    }
    entry {
        INTEGER id PK
        INTEGER transaction_id FK
        INTEGER account_id FK
        TEXT amount
        TEXT posted_on
        TEXT status
        TEXT role
        TEXT channel
        TEXT description
        TEXT counterparty_name
        TEXT counterparty_document
        TEXT counterparty_person_type
        TEXT counterparty_bank
        TEXT counterparty_branch
        TEXT counterparty_account_number
    }
    balance_assertion {
        INTEGER id PK
        INTEGER account_id FK
        TEXT date
        TEXT balance
        INTEGER source_record_id
    }
    payee {
        INTEGER id PK
        TEXT nickname
        TEXT created_at
        TEXT updated_at
    }
    payee_identifier {
        TEXT kind
        TEXT value
        INTEGER payee_id FK
    }
    rule {
        INTEGER id PK
        INTEGER priority
        INTEGER enabled
        INTEGER payee_id FK
        TEXT counterparty_op
        TEXT counterparty_text
        TEXT description_op
        TEXT description_text
        TEXT channels "JSON"
        TEXT direction
        TEXT amount_min
        TEXT amount_max
        INTEGER day_min
        INTEGER day_max
        INTEGER account_id FK
        TEXT document
        TEXT title
        INTEGER counter_account_id FK
        INTEGER extraordinary
        TEXT created_at
        TEXT updated_at
    }
    transaction_resolution {
        INTEGER transaction_id PK, FK
        INTEGER payee_id
        TEXT payee_name
        TEXT payee_name_source
        TEXT name
        TEXT name_source
        INTEGER name_rule_id
        INTEGER account_rule_id
        INTEGER extraordinary_rule_id
        TEXT counterparty_key
    }
    review_mark {
        INTEGER transaction_id PK
        INTEGER decided_with
        INTEGER remembered
        INTEGER by_rule
    }
    company {
        TEXT cnpj PK
        INTEGER found
        TEXT trade_name
        TEXT legal_name
        TEXT cnae
        TEXT cnae_description
        TEXT consulted_at
    }
    order_search {
        INTEGER transaction_id PK, FK
        TEXT result
        TEXT order_date
        TEXT items "JSON"
        TEXT reader
        TEXT message_id
        TEXT searched_at
        TEXT named_at
    }
    source_connection {
        INTEGER id PK
        TEXT source
        TEXT external_id
        TEXT status
        TEXT status_detail
        TEXT last_sync_at
        TEXT source_updated_at
    }
    source_account {
        INTEGER id PK
        INTEGER connection_id FK
        TEXT external_id
        TEXT kind
        TEXT name
        INTEGER account_id FK
    }
    source_record {
        INTEGER id PK
        INTEGER connection_id FK
        TEXT kind
        TEXT external_id
        TEXT provider_id
        TEXT payload "JSON"
        TEXT digest
        TEXT received_at
        INTEGER entry_id FK
    }
    change_set {
        INTEGER id PK
        TEXT at
        TEXT cause
        TEXT summary
        INTEGER undoes_change_set_id FK
    }
    aggregate_change {
        INTEGER id PK
        INTEGER change_set_id FK
        TEXT aggregate_type
        INTEGER aggregate_id
        TEXT before "JSON"
        TEXT after "JSON"
    }
```

As soltas, sem ligação com as outras:

- `rule_suggestion_dismissed`, `join_suggestion_dismissed` e `payee_merge_dismissed`: o "Não sugerir", o "Não é a
  mesma coisa" e o "São diferentes", pela assinatura da sugestão.
- `recurring_dismissed`: o "Não é recorrente", pela chave do grupo.
- `event_publication`: o registro das publicações de eventos de domínio (o estado, as tentativas, a última falha e a
  próxima tentativa).
- `one_time_task`: as tarefas que rodam uma vez só, na primeira subida depois de uma atualização.

O que mora em `TEXT` sem `CHECK`: `account.type` (os tipos de conta, inclusive `RECEIVABLE`), `entry.channel`,
`change_set.cause` e `aggregate_change.aggregate_type`. Em JSON: `account.details` (instituição e identificação da conta bancária),
`rule.channels` (os meios), `order_search.items`, `source_record.payload` e `aggregate_change.before` e `after` (as
fotografias). `change_set` e `aggregate_change` são só de inclusão (gatilhos recusam `UPDATE` e `DELETE`);
`source_record` também, pelo código.

A soma zero é regra do domínio, não do banco: os testes de fluxo varrem o banco depois de cada teste.

---

## 10. A migração do app antigo

O app antigo (v0, PDF do Santander, `~/.financas/financas.db`) saiu na v1.0.0. O cadastro dele é migrado uma vez
pelo jar na linha de comando (ADR-0022): categorias viram contas de despesa, favorecidos viram favorecidos (o "sou
eu" vira a regra do favorecido para "Contas próprias não acompanhadas"), regras viram regras e os recorrentes
ignorados vêm junto. Nenhuma decisão das transações do PDF migra: elas só ensinam ao favorecido o nome que o Pluggy
usa. Tudo entra numa alteração `MIGRATION`, que se desfaz no Histórico.

---

## 11. Onde olhar primeiro

| Quero entender… | Comece por |
|---|---|
| a transação e a soma zero | `ledger/domain/transaction/Transaction.java` |
| as contas e categorias | `ledger/domain/account/ChartOfAccounts.java` |
| como a contrapartida é decidida | `classification/domain/classifier/Classifier.java` |
| o que roda ao fim de cada alteração | `classification/application/ClassifyOnChangeSetClose.java` |
| a sincronização | `sources/application/sync/`, `sources/domain/reconciliation/Reconciliation.java` |
| o histórico e o desfazer | `history/application/ChangeRecorder.java`, `history/domain/ChangeSet.java` |
| o Mês | `insights/domain/month/MonthSummary.java` |
| os testes de fluxo | `back/src/test/java/dev/financas/boot/support/FlowTest.java` |
| o plano e as decisões | `docs/plan/README.md`, `docs/adr/` |
