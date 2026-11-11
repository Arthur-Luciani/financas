# Cofre: domínio e modelo de dados

Um mapa do que existe hoje, para entender o projeto sem ler o código inteiro. As decisões e os
porquês estão nos ADRs (`docs/adr/`, a partir do [ADR-0014](adr/0014-livro-em-partida-dobrada.md));
aqui fica o **como está**.

> Os diagramas são Mermaid: o GitHub renderiza direto (inclusive em repositório privado), e a
> IntelliJ também, com o plugin Mermaid.

---

## 1. A ideia em uma frase

O Pluggy (Open Finance) entrega as **contas** e os **lançamentos** do banco. Cada lançamento vira uma
**transação** num **livro em partida dobrada**: o lançamento de fato na conta corrente e uma
**contrapartida** que diz para onde o dinheiro foi ou de onde veio (uma **categoria**, outra conta sua,
o saldo inicial). A contrapartida nasce em "A classificar" e é decidida pelo app (automático, **regras**,
**favorecidos**) ou pelo usuário na **revisão**. Em cima do livro vêm as leituras: o **Mês**, as
**Transações**, o **Início** (a conta), as **Tendências**, os **Recorrentes** e o **A fazer**. Toda decisão passa
por uma alteração do **histórico**, que se desfaz.

```mermaid
flowchart LR
    PLUGGY[/"Pluggy<br/>contas, transações, saldo"/] --> SRC[Fontes<br/>conciliação, registros de origem]
    SRC -->|"fato + A classificar"| LEDGER[Livro<br/>contas, transações, lançamentos, âncoras]
    CLS[Classificação<br/>favorecidos, regras, revisão] -->|"troca a contrapartida"| LEDGER
    LEDGER --> INS([Leituras<br/>Mês, Transações, Início, Tendências, Recorrentes, A fazer])
    CLS --> INS
    HIST[(Histórico<br/>alterações, antes/depois)] -.- LEDGER
    HIST -.- CLS
```

### As funções, uma a uma

- **Sincronização com o Pluggy** (ADR-0018, ADR-0021): na subida, no "Sincronizar agora" e a cada
  hora com o app ligado. Pendentes e efetivados, revisões e remoções vindas do banco; a classificação
  feita no pendente sobrevive quando ele é efetivado. O saldo informado vira âncora e confere o saldo
  calculado; a primeira âncora calcula o saldo de abertura. O início do histórico é configurável. Se o
  Pluggy ficar mais de 36 h sem atualizar, o "A fazer" e a seção Conexão avisam e levam ao Meu Pluggy.
- **Livro em partida dobrada** (ADR-0014): cada transação tem o lançamento de fato na conta e a
  contrapartida (categoria de despesa ou de receita, outra conta sua, saldo inicial), e soma zero. A
  natureza (gasto, receita, reembolso, transferência, estorno, ajuste) sai das contas. Juntar
  transações (transferência entre contas suas, estorno) e dividir.
- **Classificação** (ADR-0017): automático (rendimento e entradas, estorno pareado pela fonte),
  **regras** (favorecido, nome, descrição, meio, direção, valor, dia, conta, documento → nome,
  categoria, extraordinário), **favorecidos** (nomes, documento, conta, apelido; a conta dele é uma regra)
  e a **revisão** do mês, com a lista ao lado do cartão em dois blocos ("A revisar" e "Revisadas", com o como de cada uma, que se muda ali mesmo), com o palpite do Cofre e o motivo (`↵`, alternativas `1` e `2`), o efeito da escolha antes do clique ("Ao escolher"), a busca de categoria e atalhos (`/` buscar, `L` lembrar a
  categoria, `E` fora da rotina, `T` nome, `R` regra, `S` pular, `Z` desfazer). Prévia do que uma regra muda e sugestões (regra pela correção
  repetida ou pelo favorecido que pede regra, só com 3 escolhas à mão que concordam; junção).
- **Telas**: Início (`/inicio`; `/conta` leva a ele: só a conta, com o
  patrimônio, o saldo efetivado e com pendentes, a conferência, a curva e o livro mês a mês com a
  cobertura; ADR-0029), Mês (gasto por categoria, entradas, "Sobrou", dia a dia × com extraordinários),
  Transações, Tendências, Recorrentes, Revisão, a sidebar de correção (com "Como veio do banco" e o
  histórico da transação), os Cadastros (Categorias e **O que o Cofre aprendeu**, `/aprendido`: cada
  favorecido com o nome, a conta da regra dele, como aparece no banco e as regras dele; as sem favorecido
  em "Regras gerais"; a lista inteira, na ordem em que valem, em `/aprendido/regras`; `/favorecidos` e
  `/regras` levam a ela) e o **Sistema** (`/sistema`, pela engrenagem no pé da barra lateral: Conexão
  com o banco, Abrir no celular, Versão e Histórico; as rotas antigas `/conexoes`, `/celular`, `/sobre`
  e `/atividade` levam à seção; ADR-0027).
- **Histórico** (ADR-0016): toda decisão é uma alteração com o antes e o depois, e se desfaz (desfazer o
  desfazer é refazer). O que vem do banco fica registrado, mas não se desfaz.
- **Esconder valores**: o olho ao lado do logo troca todo valor em reais por "••••".

---

## 2. Contextos e pacotes

O código fica em `back/src/main/java/dev/financas/`, um pacote por contexto (ADR-0015), cada um com
`domain`, `application`, `infra` e `web`, e um sub-pacote por agregado (ADR-0001).

| Contexto | Pacote | O que tem |
|---|---|---|
| Livro | `ledger` | contas (inclusive categorias), transações, lançamentos, âncoras de saldo |
| Classificação | `classification` | favorecidos, regras, `Classifier`, resolução, revisão, correção, sugestões |
| Fontes | `sources` | conexões, mapa de contas, registros de origem, conciliação, cliente do Pluggy |
| Leituras | `insights` | Mês, Transações, Início (a conta), Tendências, Recorrentes, A fazer, cobertura |
| Histórico | `history` | alterações, antes e depois, desfazer |
| Aplicação | `boot` | `CofreApplication`, banco, backup, SPA, erros da API, filtro de `Host`, health e acesso pelo celular (o Cofre instalado, ADR-0025), migração do app antigo, perfil `demo` (a demonstração isolada, ADR-0024: `GET /api/health` traz `demo`; a fonte de demonstração `DemoGateway`, a vida fictícia `DemoLife` e a semeadura, que grava o cadastro na alteração `DEMO`) |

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

- `domain` é Java puro (sem Spring, JDBC, Jackson); `application` define os ports (repositórios,
  relógio, cliente do Pluggy) e `infra` os implementa; `web` só valida, chama o caso de uso e
  serializa. O ArchUnit (`ArchitectureTest`) verifica tudo isso e as dependências acima.
- O front (`front/`, Angular) fala com a API por `front/src/app/api/` (ADR-0020).

---

## 3. O Livro (`ledger`)

```mermaid
classDiagram
    direction LR
    class Account {
        Long id
        String name  "único sem caixa, até 40"
        AccountClass klass  "ASSET | LIABILITY | EXPENSE | INCOME | EQUITY"
        AccountType type  "CHECKING, CATEGORY, SYSTEM..."
        Long parentId  "dois níveis"
        int position
        boolean archived
        SystemAccount system
        LocalDate openedOn
        LocalDate closedOn
        AccountDetails details  "BankDetails"
    }
    class Transaction {
        Long id
        LocalDate date  "data da operação"
        String title
        String note
        boolean extraordinary
        ClassificationSource source  "AUTO | RULE | MANUAL"
    }
    class Entry {
        Long id
        AccountRef account
        BigDecimal amount  "com sinal"
        LocalDate postedOn  "data na conta"
        EntryStatus status  "PENDING | POSTED | REMOVED"
        EntryRole role  "FACT | COUNTER"
        Channel channel  "só no fato"
        String description
        ReportedCounterparty counterparty
    }
    class BalanceAssertion {
        long accountId
        LocalDate date
        BigDecimal balance
        Long sourceRecordId
    }
    Transaction "1" *-- "2..*" Entry : somam zero
    Entry "*" --> "1" Account
    Account "0..1" <-- "*" Account : parentId
    Account "1" -- "*" BalanceAssertion
```

**Contas** (`domain.account`). Uma entidade só, com classe e tipo (ADR-0014, item 2). Categoria é uma
conta de despesa ou de receita; a tela continua chamando-as de "categorias". O `ChartOfAccounts` guarda
as regras do conjunto: nome único sem caixa entre todas as contas, dois níveis (a filha herda classe e
tipo da mãe), posição entre as irmãs, arquivar a mãe arquiva as filhas.

**Contas a receber** (`RECEIVABLE`, ADR-0048). Tipo de conta de classe ativo e **não acompanhado**
(`isTracked()` falso: não recebe lançamento de fato e fica fora de patrimônio, cobertura e âncoras). Uma mãe de
topo "A receber" (criada na primeira divisão, não numa migração) e uma filha por devedor, uma pessoa ou um grupo
("Ana e Bruno"). O saldo da filha é o que o devedor deve (a soma dos lançamentos, como em qualquer conta). Como
é ativo, o que vai para ela é transferência na natureza derivada, fora do gasto do Mês.

| Conta de sistema (`SystemAccount`) | Classe | Para quê |
|---|---|---|
| A classificar (`SUSPENSE`) | patrimônio | a contrapartida de quem ainda não foi classificado |
| Saldo inicial (`OPENING_BALANCE`) | patrimônio | o saldo de abertura de cada conta acompanhada |
| Contas próprias não acompanhadas (`OWN_UNTRACKED`) | ativo | o destino de uma regra de favorecido para uma conta sua que não é acompanhada (hoje a migração do app antigo e a demonstração) |
| Receitas (`INCOME`) | receita | entradas sem regra (`AUTO`) |
| Rendimentos (`YIELD`) | receita | rendimento da conta (`AUTO`) |

**Transação e lançamentos** (`domain.transaction`). Toda transação soma zero (o domínio recusa outra
coisa). O sinal segue a classe: ativo e despesa crescem no positivo; passivo, receita e patrimônio, no
negativo. Gastar R$ 10 é `corrente −10 / Mercado +10`; o salário é `corrente +4.100 / Receitas −4.100`.

- O **fato** é o lançamento numa conta acompanhada que veio da fonte; só muda por revisão da fonte. A
  **contrapartida** é a decisão. Classificar é trocar a conta da contrapartida (`classify`); dividir é
  ter várias (`Allocation`); juntar funde duas transações, descartando as contrapartidas em "A
  classificar" (transferência entre contas suas, estorno).
- A **natureza** é derivada das classes (`Nature`, `NatureRules`), nunca guardada: gasto, receita,
  reembolso, transferência, pagamento de dívida, estorno, ajuste, pendente.
- O **meio** (`Channel`: PIX, TED, BOLETO, DEBIT, CREDIT, FEE, YIELD, WITHDRAWAL, DEPOSIT, REVERSAL,
  OTHER) e a contraparte informada (`ReportedCounterparty`: nome, documento, tipo de pessoa, conta) são
  do fato.
- O **status** do fato: pendente e efetivado aparecem; removido (sumiu da fonte) fica guardado e não
  conta.

**Saldos** (`domain.balance`). O saldo é sempre calculado pelos lançamentos (`Balance`, efetivado ou
com pendentes). A **âncora** (`BalanceAssertion`) diz "no fim deste dia o saldo era X" segundo a fonte;
a âncora mais antiga calcula o **saldo de abertura** (`OpeningBalance`, contra "Saldo inicial", datado
no `openedOn` da conta quando ele vem antes, ADR-0021). A abertura é refeita ao gravar uma âncora e
ao fim de toda alteração que mexe nos lançamentos de uma conta acompanhada (`OpeningBalanceOnChangeSetClose`),
mudada no lugar e na mesma alteração: desfazê-la desfaz também a troca. `BalanceCheck` confere cada âncora e
`Coverage` diz que trechos estão conferidos (ADR-0019, item 1).

---

## 4. A Classificação (`classification`)

**Favorecido** (`domain.payee`): o padrão de quem está do outro lado. Tem **identificadores** (documento
só com dígitos, conta `banco|agência|número`, nomes normalizados por `CounterpartyNames.key`), cada um
de no máximo um favorecido; e apelido. Não guarda conta nem marca: a conta de um favorecido é uma **regra do
favorecido** (abaixo), a única fonte (ADR-0036; a tabela `payee` não tem mais as colunas `default_account_id` e
`self`, recriada na V10). A resolução procura por documento, depois conta, depois nome.

**Racha** (`application.split`, ADR-0048). `SplitBillUseCase` divide uma **saída** de um fato só (não saldo de
abertura) com `Transaction.split` `MANUAL`: a parte do usuário numa categoria de despesa e uma parte por devedor na
conta "A receber" dele (a conta vem por id ou pelo nome, que `ReceivableAccounts` acha sem diferenciar caixa ou cria,
com a mãe). Para cada favorecido cadastrado ligado ao devedor, cria a regra do favorecido "entrada → conta do devedor"
no fim da ordem, salvo se ela já existe. Tudo numa alteração `TRANSACTION`, que o desfazer reverte inteira.

**O Pix de quem deve** (`CorrectTransactionUseCase`, escopo `ONLY_THIS`, ADR-0048, item 5). Mandar à mão a **entrada** de
um fato só, com contraparte identificável, para uma filha `RECEIVABLE` cadastra o favorecido (pelo documento ou pela
conta, como "Sempre para") e a regra "favorecido, entrada → conta do devedor" no fim da ordem, na mesma alteração, sem
duplicar; a transação fica `MANUAL`. Saída, entrada sem contraparte ou juntada só classificam. `GET /api/receivables`
(`GetReceivablesUseCase`) lista as filhas não arquivadas com saldo diferente de zero (`WITH_PENDING`, hoje), o maior
primeiro, com a data do último lançamento e o total; saldo negativo é o que o usuário deve. Fica fora do patrimônio. A busca de Transações aceita `categoryId` sem período (como já aceitava `payeeId`): tudo o que tem aquela contrapartida, de qualquer data; é o que o link do devedor no Início usa.

**Regra** (`domain.rule`): condições sobre o lançamento de fato, todas precisam casar (favorecido,
contraparte e descrição com `IS`/`CONTAINS`/`STARTS_WITH`, meios, direção, valor, dia do mês, conta,
documento) e ações (nome, conta de contrapartida, extraordinário). A **regra do favorecido**
(`PayeeRules`) é a que tem como condição só o favorecido (com ou sem direção) e como ação só uma conta: é o
"Sempre para" da revisão e do diálogo de regra (a sidebar da transação só abre o diálogo; ADR-0038); a tela "O que o Cofre aprendeu" a lista com as outras regras dele. A conta é uma categoria ou
uma conta sua, mas não a conta onde estão as transações dele; uma conta sua (ativo ou passivo) já é uma
transferência, pela classe da conta, e a classificação não reconhece um "sou eu". Não há "conta padrão" do
favorecido: o que decide é a regra que casa com a transação, a mais específica ou a mais abrangente, e sem regra a
transação fica pendente. Vale antes a regra com **mais
condições** (a especificidade é a contagem simples dos campos preenchidos; valor, dia do mês e meios contam um
cada, ADR-0036); a prioridade (menor vale antes) desempata entre as de mesma especificidade; regras desligadas
ficam guardadas. `RuleOrder` renumera a ordem manual; a nova entra no topo dela, e por isso vale primeiro só
dentro da sua especificidade (a regra do favorecido criada por "Sempre para" entra abaixo das existentes).

**Classifier** (`domain.classifier`), a cascata da contrapartida (ADR-0017, item 4): `MANUAL` fica →
estorno pareado (juntar, `AUTO`) → 1ª regra ligada, por especificidade e depois prioridade, que dá uma conta
que serve (`RULE`; inclui a regra do favorecido) → entrada numa conta de ativo → Rendimentos ou
Receitas (`AUTO`) → pendente. Nome e extraordinário seguem cascatas parecidas (manual, regra, apelido,
informado). O nome informado que vem todo em maiúsculas é escrito por `DisplayNames` ("Padaria do Ze", ADR-0030);
o título, o nome de regra e o apelido ficam como foram escritos. A `Resolution` (favorecido, nome, regras
seguidas) é gravada por transação (`transaction_resolution`) para as telas só lerem. O favorecido nasce sem apelido
(#464): o nome do banco já aparece escrito direito e o do CNPJ vale sobre ele. "Padronizar nomes" grava como apelido,
numa alteração, o nome do banco escrito direito dos favorecidos sem apelido que não mostram o nome da empresa
(`StandardizePayeeNamesUseCase`).

**Quando roda**: ao fim de cada alteração do histórico (`ClassifyOnChangeSetClose`). Se a alteração mexeu no
cadastro, reaplica só nas pendentes (`Reclassifier.reapply`, ADR-0033, item 3): as já classificadas, mesmo
as `RULE` e `AUTO`, ficam, e apagar ou desligar uma regra deixa as transações onde estão. Também classifica as pendentes com fato novo e sempre refaz a resolução das
tocadas. O desfazer não reaplica nada: só restaura as fotografias. A demonstração e a migração do app
antigo, cujo cadastro nasce inteiro depois das transações, reaplicam em tudo (`reapplyAll`). A transação
classificada pelo app segue (na `Resolution`) a 1ª regra que casa e dá a conta em que ela está; o nome
dado por regra é derivado e acompanha a regra. Regra e favorecido guardam quando foram criados e mudados
(`Stamp`, carimbado pelo repositório que anota no histórico; reordenar não conta), só para mostrar.

**Revisão e correção** (`application.review`, `application.correction`): a fila de pendentes por mês;
a revisão decide "só esta" (`MANUAL`) ou "Sempre para" o favorecido, que grava a regra do favorecido (cria, ou edita a que decide a transação; as
pendentes iguais saem da fila juntas), e o nome digitado é sempre o título desta transação (ADR-0033, item
2). Cada item da fila traz até 3 **palpites** com o motivo
(`domain.guess.CategoryGuesses`, #262): para onde foram as já classificadas do favorecido, a conta mais usada
primeiro; depois a conta mais usada de cada favorecido do **mesmo ramo** (a mesma classe, os 5 primeiros dígitos, do CNAE
principal que o cadastro de empresas devolveu para o CNPJ do favorecido, ADR-0041; sem CNPJ consultado não há ramo, nem para
votar nem para receber); e por fim a de cada favorecido de nome parecido (começo comum de 5 letras, sem
pessoa, e sem regra para conta sua), na mesma direção (saída ou entrada) e só com contas que ainda servem de contrapartida;
nenhum sem base.
A decisão grava a **marca de revisão** (`domain.review.ReviewMark`, item 4) na escolhida e nas que saíram da
fila com ela, na mesma alteração (com "Sempre para", o cadastro novo é reaplicado ali dentro para elas já saírem):
cada uma aponta para a escolhida e guarda se foi "Sempre para" ou uma regra criada no diálogo da revisão (`POST /api/review/{id}` com escopo `RULE`; a lista diz "por uma regra"), e o desfazer a apaga junto com a alteração. A
transação que volta para a fila perde a marca (`ForgetReviewOnChangeSetClose`). A fila do mês traz as pendentes e
as revisadas, cada revisada com o como: a escolhida é "só esta" ou "sempre para", as outras "saíram junto com a
de …". O que se classifica fora da revisão (sidebar, regra, junção) não ganha marca. Uma revisada se muda na
própria revisão (`ReviewUseCase.edit`, item 5), numa alteração de revisão nova, com prévia (`previewEdit`, os mesmos
critérios): só esta muda (`MANUAL`), esta passa a ser a escolhida (`ReviewMark.edited`), e a regra do favorecido
não muda; as da alteração guardam a marca que tinham (a que saiu junto de uma decisão antiga muda sozinha). As outras já classificadas não mudam, e o fora da rotina desta fica. A sidebar corrige com escopo "só esta", pelo favorecido (a regra dele e o apelido) ou por uma regra (cria
ou edita), com prévia (`RulePreview`: o que muda (as pendentes e esta), as já classificadas que mudariam
só com "aplicar também", o que sai, o que fica escondido por outra regra, as manuais que casariam); o
"aplicar também" (`adopt`) leva junto as já classificadas escolhidas. **Sugestões** (`domain.suggestion`, ADR-0040): só com base, isto é, 3 ou mais
escolhas à mão anteriores que a regra casaria, todas na mesma conta. Primeiro a correção repetida (a conta padrão do
favorecido; para pessoa, uma regra de valor), depois o favorecido que **pede regra** (`RuleHints`, ADR-0039: nos últimos 90 dias, 3 ou
mais à mão e categorias diferentes, mesmo valor repetido ou trocas da categoria da regra; a regra proposta é a faixa
do único grupo de escolhas à mão em que o valor cai, sem a própria transação; sem base, nada; o motivo também sai em `ruleHint` na lista de favorecidos, com a mesma proposta, calculada com a transação aberta mais recente do favorecido ou, sem aberta, a mais recente da janela). A sugestão em forma de regra não sai para quem segue uma regra (aceitar a editaria), e junções (valores opostos, datas próximas, contraparte que é você). "Não sugerir"
fica guardado pela assinatura, fora do histórico.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="../.github/readme/eventos-de-dominio-escuro.svg">
  <img src="../.github/readme/eventos-de-dominio-claro.svg" width="960" alt="Em cima, o caminho de um evento: a entidade o levanta, o repositório que grava o publica e o registro grava a publicação na mesma transação; com rollback, a publicação some e ninguém é acordado; depois do commit, o listener assíncrono chama o caso de uso, que relê o estado. Embaixo, os estados de uma publicação: pendente; concluída quando dá certo; esperando a fonte quando ela está fora, com espera crescente, sem nunca parar; falhou quando o erro é do próprio item; parada na quinta falha, até o Tentar de novo do Sistema.">
</picture>

1. A entidade levanta o evento ao mudar de estado (a nova instância traz o evento).
2. O repositório que grava publica, e o registro grava a publicação na `event_publication`, na mesma transação.
3. Commit. Com rollback, a publicação some junto, e nenhum listener roda.
4. Depois do commit, em outra transação, o listener (assíncrono, um executor por trabalho) chama o caso de uso, que
   relê o estado e descarta o evento que deixou de valer.
5. A publicação: deu certo, **concluída**; fonte fora, **esperando a fonte** (1 min, 5 min, 30 min, 2 h e depois a cada
   12 h, sem nunca parar) e de novo **pendente**; erro do próprio item, **falhou**, que conta, e na 5ª falha **parada**,
   até o "Tentar de novo" do Sistema.


**Eventos de domínio** (ADR-0045, `history` e `boot/infra/events`). A mecânica que as consultas em segundo plano vão usar (os eventos de verdade chegam nas etapas seguintes da #421). `DomainEvent` é um record com os dados do que aconteceu; a entidade que levanta eventos implementa `Raises` e o repositório que grava os publica pelo `DomainEventPublisher` depois do `save`, sempre dentro da transação (sem transação, recusa). O registro de publicações do núcleo do Spring Modulith grava a publicação na mesma transação (tabela `event_publication`, `SqliteEventPublicationRepository`, porque o módulo JDBC do Modulith recusa SQLite) e entrega o evento depois do commit, num executor de uma thread por trabalho (`EventExecutors`). O `EventRetry` reenvia o que falhou: fonte fora (`SourceUnavailableException`) espera 1 min, 5 min, 30 min, 2 h e depois 12 h, sem nunca parar; erro do item para na 5ª falha. Com o app desligado a espera não corre: na subida ela recomeça. Toda classe do domínio com estado declara `equals` e `hashCode` (o ArchUnit confere).

**Consulta de CNPJ** (ADR-0041, ADR-0045, `classification/*/company`). Quando um favorecido ganha um CNPJ completo (14 dígitos, sem máscara) — ao nascer, por `withIdentifier` ou ao juntar —, o `Payee` levanta `PayeeDocumentAdded(payeeId, cnpj)`, o `RecordingPayeeRepository` o publica depois do `save` e, depois do commit, o `ConsultCompanyOnDocumentAdded` (executor `eventos-cnpj`) chama o `ConsultCompanyUseCase` com o CNPJ; CPF nunca. O CNPJ de quem chega sem favorecido cadastrado também é consultado (ADR-0046): a `Transaction` levanta `CounterpartyDocumentReported(transactionId, cnpj)` quando ganha um fato cuja contraparte informa CNPJ completo que os fatos dela ainda não tinham (transação nova ou revisão da fonte; CPF e documento mascarado nunca), e o `ConsultCompanyOnDocumentReported` (mesma fila `eventos-cnpj`) chama o mesmo caso de uso. O caso de uso relê o estado: com resposta guardada não faz nada (uma consulta por CNPJ, para sempre; só a achada sem a descrição do ramo é consultada de novo, para completá-la); senão consulta na BrasilAPI, haja ou não favorecido com o CNPJ. Não há rodada, teto nem leitura de todos os favorecidos. Na primeira subida depois da atualização, a tarefa única `cnpj-pendentes` (`one_time_task`) publica o evento do que estava sem resposta, a `cnpj-contrapartes` publica `CounterpartyDocumentReported` para cada CNPJ de contraparte do livro sem resposta, e a `cnpj-ramo` o publica (sem transação) para cada empresa achada sem a descrição do ramo. Guarda a empresa (`Company`: nome fantasia, razão social, CNAE principal de 7 dígitos e a descrição dele, o ramo da ficha do favorecido;
`displayName()` é a fantasia, senão a razão social; `cnaeClass()` são os 5 primeiros dígitos do CNAE) ou "o CNPJ não existe",
na tabela `company`, e não consulta de novo. Fora do ar (rede, 429, 5xx) não guarda nada e lança `CompanyRegistryUnavailable` (fonte fora): a publicação espera e é reenviada, sem nunca parar. É fato externo:
não passa por alteração nem se desfaz. O nome do CNPJ (`CompanyNames`, só leitura da resposta guardada) é o nome do favorecido que não tem apelido
(ADR-0046): o `PayeeNames` (domínio, ao lado do `DisplayNames`) calcula o nome mostrado pela ordem apelido > nome do
CNPJ > nome informado pela fonte (formatado) > descrição do lançamento, e a origem (`PayeeNameSource`: `NICKNAME`,
`COMPANY`, `REPORTED`) vai junto. O CNPJ vale pelo identificador `DOCUMENT` do favorecido ou, sem cadastro, pelo documento
da contraparte informada. É calculado, não gravado: o apelido é só o que a pessoa escreveu. O `Classifier` recebe o mapa
CNPJ → nome da empresa e a `Resolution` traz `payeeName` e `payeeNameSource` (coluna `payee_name_source`, V19); quando uma
resposta nova chega, o `ConsultCompanyUseCase` refaz as resoluções gravadas. A transação é chamada pelo título, senão pela
regra, senão pelo nome do favorecido. O "Padronizar nomes" não propõe mais o nome do CNPJ: só o nome do banco escrito direito.

**Busca de pedidos no email** (ADR-0042, ADR-0044, ADR-0045, `classification/*/order`). Com o `email.properties` configurado, a busca é por
evento, sem rodada, teto nem leitura de todas as transações. A `Transaction` levanta `ExpenseRecorded(transactionId, date, amount)` quando
passa de "não é gasto" a "é gasto confirmado" (`isConfirmedExpense()`: alguma parte `EXPENSE`, ou a saída ainda em "A classificar"; um só
lançamento de fato, confirmado, em conta acompanhada) — ao chegar assim, ao ser reclassificada ou ao ser confirmada pela fonte; o gasto
reclassificado de uma categoria para outra não levanta de novo. O `RecordingTransactionRepository` o publica depois do `save` e, depois do
commit, o `SearchOrderOnExpenseRecorded` (executor `eventos-pedidos`) chama o `SearchOrderUseCase`, que relê a transação e, se ela é gasto
com data a partir do `desde` e sem resultado guardado, procura no Gmail (IMAP, `X-GM-RAW`, o valor com vírgula numa janela de 5 dias antes a 1
depois da data do gasto), confere que o texto do email (o HTML convertido em texto por `MailText`) cita o valor do gasto (`AmountInText`) e só
então o entrega ao modelo local (`OrderModel`, implementado por `OllamaOrderModel` no Ollama da própria máquina, ADR-0044), que devolve `é
pedido` e os itens. Gmail ou Ollama fora lançam `OrderSourceUnavailable` (fonte fora): nada é guardado e a publicação espera, sem nunca
parar, até a fonte voltar. Casa por nome (`OrderMatching`): pedidos com o mesmo nome (`Order.name()`) são "achou", com o email mais antigo; nenhum
é "nada"; nomes diferentes são "ambíguo". O mesmo pedido disputado por duas transações fica com a de data mais perto, e à mesma distância as
duas ficam ambíguas (o desempate lê só os "achou" daquele `Message-ID`). O resultado é o `OrderSearch` (`order_search`: data, itens, leitor — o
nome do modelo — e o `Message-ID`; nunca o corpo do email), e passar a "achou" levanta `OrderFound`. A busca é fato externo: não passa por alteração
e não cria nem muda lançamento. O `ApplyOrderNameOnOrderFound` chama o `ApplyOrderNameUseCase`, que dá o nome: o que foi comprado
(`Order.name()`: o primeiro item, ou "{primeiro} e mais {n}", cortado em 60 sem partir o sufixo) vira o `title` da transação numa alteração
`ORDERS` ("Pedidos do email"), que se desfaz pelo Histórico. O `title` só é gravado pela pessoa (o nome de regra e o do CNPJ são derivados na
leitura), então a transação com `title` fica como está e o nome do pedido vale sobre o da regra. Cada resultado é aplicado uma vez
(`order_search.named_at`, V14): depois de desfeito, o nome não volta. Categoria e anotação não são tocadas. O "desde" é o `SearchWindow`: ao
recuar, ou ao configurar o email pela primeira vez pela tela Sistema, levanta `EmailSinceMovedBack(before, after)` (o `SearchWindowRepository`
o publica), e o `SearchOrdersOnSinceMovedBack` busca as saídas do período que ficou de fora (editar o `email.properties` à mão não publica). Na
primeira subida depois da atualização, a tarefa única `pedidos-pendentes` publica `ExpenseRecorded` para os gastos nunca buscados. Cada busca
deixa uma linha no log.

**"Buscar de novo" e "Em segundo plano"** (ADR-0045, itens 7 e 13). O "buscar de novo" é comando, não evento: `GET /api/orders/{transactionId}` devolve o
resultado guardado (`FOUND`, `NOTHING`, `AMBIGUOUS`, o nome do pedido, quando foi buscado e se o email está configurado; 404 sem busca) e `POST
/api/orders/{transactionId}/search` (`OrderResultUseCase.searchAgain`) chama o `SearchOrderUseCase` direto, de forma síncrona: 409 se já achou, ou
se o email não está configurado, ou se o gasto é anterior ao "desde"; 422 se a transação não é gasto; 503 com o motivo se o Gmail ou o modelo está
fora (nada é gravado). O "achou" novo levanta `OrderFound` e o nome entra pelo evento. `GET /api/background` lista as publicações que falharam
(o trabalho, a que se refere, o erro, as tentativas, se parou, espera a fonte ou tenta de novo) e `POST /api/background/retry` reenvia as paradas
com as contagens zeradas; a leitura vem do registro de publicações pelo port `BackgroundPublications`. A tabela guarda o tipo da última falha
(`last_failure`: `SOURCE` ou `ITEM`).

**Configuração pela API** (ADR-0044). O que a tela Sistema precisa para configurar as três integrações, sem passar pelo domínio nem pelo
histórico (é configuração, não decisão sobre o dinheiro): `GET` e `PUT /api/connections/settings` e `POST /api/connections/settings/test`
(o Pluggy: `clientId`, `itemId`, `since`; `PluggySettingsUseCase`, gravado no `pluggy.properties` por `PluggySettingsFile`, teste pelo
`POST /auth`), e `GET` e `PUT /api/orders/settings` e `POST /api/orders/settings/test/{gmail|ollama|modelo}` (o Gmail e o modelo local:
`usuario`, `desde`, `ignorar`, `ollama`, `modelo`; `EmailSettingsUseCase`, gravado no `email.properties` por `EmailSettings`). O arquivo continua
sendo a fonte e é reescrito inteiro de forma atômica (as chaves que a tela não conhece ficam); `clientSecret` e `senhaDeApp` são só de
escrita: nenhuma resposta os devolve, o `GET` diz só `secretConfigured` / `passwordConfigured`, e o segredo vazio ou ausente no `PUT`
mantém o gravado (`null` mantém qualquer campo, `""` apaga a chave). O `PUT` só aceita `application/json` (415 no resto), recusa `desde` que
não é data ISO e `ollama` fora da própria máquina (400), e o teste usa o que está gravado e responde 200 com `{ok, message}` (a falha do teste
não é erro da API). Variáveis de ambiente do Pluggy continuam valendo antes do arquivo (`fromEnvironment`). Na demonstração o estado vem
vazio e gravar ou testar responde 409 "Na demonstração nada é gravado nem testado."

---

## 5. As Fontes (`sources`)

- **Conexão** (`Connection`): o item do Pluggy, o estado que ele informou e a última sincronização. O
  **mapa de contas** liga cada conta da fonte a uma conta do Livro (a corrente vira uma conta
  acompanhada na primeira leitura) ou a ignora (cartão, por enquanto).
- **Registro de origem** (`SourceRecord`): o JSON como chegou, só de inclusão, com o digest; o de
  transação aponta para o lançamento de fato que gerou ou revisou.
- **Sincronização** (ADR-0018): na subida, no "Sincronizar agora" e a cada hora (só quando o Pluggy tem
  novidade). Lê fora da transação de banco e aplica numa alteração `SYNC`, que não se desfaz. A primeira
  leitura vai desde o início do histórico (`since`, ADR-0021) ou 12 meses; as outras, 30 dias. **Fonte
  parada**: o Meu Pluggy atualiza o banco a cada 24 h, mas o Cofre não consegue forçar (o item recusa o
  `PATCH`); `Connection.stoppedFor` dá há quanto tempo o Pluggy não atualiza quando passa de
  `Connection.STALE_AFTER` (36 h), e a conexão leva isso em `stoppedForHours`. O "A fazer" e a seção
  Conexão avisam, com o link para o Meu Pluggy (sempre visível na seção).
- **Conciliação** (`Reconciliation`): para cada transação da fonte, novo, revisão, o mesmo ou removido.
  Casa pelo id, pelo `providerId` ou o pendente que sumiu com o efetivado mais parecido. A revisão muda
  o fato e mantém as decisões.
- **Âncora**: o saldo do retrato, gravado no fim do dia anterior.
- A tradução do Pluggy fica em `infra.pluggy` (`PluggyTranslator`): meio, contraparte, data em São
  Paulo. O domínio não conhece o vocabulário da fonte.

---

## 6. O Histórico (`history`)

Toda decisão entra numa **alteração** (`ChangeRecorder.within`): uma alteração dentro de outra entra na de fora,
alteração vazia não é gravada, mudar algo fora de uma alteração é erro. Cada alteração guarda a **fotografia** JSON de
cada agregado antes e depois (`aggregate_change`; nulo antes = criado, nulo depois = apagado). Os
contextos registram os seus tipos (`TrackedAggregate`: transação, conta, favorecido, regra).

| Causa (`ChangeCause`) | Desfaz? |
|---|---|
| `TRANSACTION`, `ACCOUNTS`, `REVIEW`, `RULES`, `PAYEES`, `MIGRATION`, `DEMO`, `ORDERS`, `UNDO` | sim |
| `SYNC`, `ANCHOR` (fatos da fonte) | não |

Desfazer confere o estado (cada agregado tem de estar como a alteração deixou; senão, 409 com as alterações que
mexeram depois), grava uma alteração nova (`UNDO`) e desfazer o desfazer é refazer. Os fatos que a fonte
revisou depois não contam: o desfazer leva de volta as decisões e deixa os fatos como estão.

---

## 7. As leituras (`insights`)

| Leitura | O que conta |
|---|---|
| **Mês** (`MonthSummary`) | pela data da operação: gasto por categoria de topo (reembolso abate), entradas por categoria de receita, "Sem categoria" com as saídas pendentes, "Sobrou" = entradas − gasto; visão dia a dia (sem extraordinários) ou com eles |
| **Transações** (`TransactionSearch`) | os filtros da tela (período, natureza, categoria, conta, favorecido, texto) e o gasto entre meses |
| **Conta** (`AccountActivity`, `NetWorth`) | o "Para onde foi" do Início: patrimônio das contas acompanhadas, saldo, curva e livro mês a mês pela data de cada lançamento (entradas e saídas por transação, nunca somadas no dia; o estorno dentro do mês não conta), com a cobertura |
| **Tendências** (`Trends`, `Comparison`) | os mesmos números do Mês por mês; média só dos meses cobertos; variação relevante (20% e R$ 50) |
| **Recorrentes** (`RecurringDetector`) | o que gasta, agrupado pelo `groupKeyOf` (regra que dá nome, favorecido ou nome informado); ≥ 2 meses e ≥ 60% dos meses, até 2 por mês, o total ou um pagamento do mês perto da mediana, e perto do mesmo dia salvo o que se paga à mão (Pix, TED, boleto) |
| **A fazer** (`Overview`) | meses a revisar, contas sem dados novos, saldos que não batem, conexões com erro |

A **cobertura** (`MonthCoverage`) diz se cada mês está coberto, parcial ou sem dados; o parcial aparece
marcado e fica fora das médias (ADR-0019).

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

Banco em `~/.financas/cofre.db`, migrações Flyway em `back/src/main/resources/db/cofre` (backup
automático antes de migrar um banco com dados). Dinheiro em `TEXT` decimal com duas casas, datas em
`TEXT` ISO, enums pelo nome, `AUTOINCREMENT` em tudo (o desfazer recria com o mesmo id).

| Migração | Tabelas |
|---|---|
| V1 | (base) |
| V2 Livro | `account` (com as três contas de sistema), `ledger_transaction`, `entry`, `balance_assertion` |
| V3 Histórico | `change_batch` (virou `change_set` na V21), `aggregate_change` (gatilhos: só de inclusão) |
| V4 Classificação | Receitas e Rendimentos; `payee`, `payee_identifier`, `rule`, `transaction_resolution`, `rule_suggestion_dismissed`, `join_suggestion_dismissed` (e, na V20, `payee_merge_dismissed`, o "São diferentes" do juntar favorecidos) |
| V5 Fontes | `source_connection`, `source_account`, `source_record` (só de inclusão) |
| V6 Leituras | `recurring_dismissed` |
| V7 Datas do cadastro | `created_at` e `updated_at` em `rule` e `payee` (nulos nos de antes) |
| V8 Marca de revisão | `review_mark` (a transação, a escolhida com que saiu da fila e se foi "Sempre para"; sem chave estrangeira, para a marca da transação juntada voltar com o desfazer da junção) |
| V9 Padrão e "sou eu" viram regras | cria as regras do favorecido a partir de `payee.default_account_id` e `payee.self` |
| V10 Favorecido sem padrão e "sou eu" | recria `payee` sem `default_account_id` e `self` (fica `id`, `nickname`, datas), fora da transação do Flyway e com `foreign_keys` desligado só durante a troca, para a cascata não apagar `payee_identifier` |
| V11 Marca de revisão por regra | `review_mark.by_rule` (0 ou 1): a decisão foi uma regra criada na revisão (as de antes ficam em 0) |
| V12 Consulta de CNPJ | `company` (CNPJ, achou ou não, nome fantasia, razão social, CNAE principal, instante da consulta): a resposta da BrasilAPI, sem alteração |
| V14 Nome do pedido aplicado | `order_search.named_at`: quando o nome do pedido foi aplicado (ou dispensado, por já haver nome da pessoa) |
| V13 Pedidos do email | `order_search` (a transação, o resultado `FOUND`/`NOTHING`/`AMBIGUOUS` e, no achou, data, itens, leitor, `Message-ID`, instante da busca; a loja, o número, o total, a parcela e o tradutor da V13 saíram na V16): sem alteração, some com a transação |
| V15 Layout dos emails | `order_search.layout` e `order_email` (assinatura do layout; saíram na V16) |
| V16 Pedidos pelo modelo | apaga os resultados `NOTHING` e `AMBIGUOUS` (o modelo busca de novo); `order_email` e as colunas de loja, número, total, parcela e layout saem; `translator` vira `reader` (#422, ADR-0044) |
| V18 Tipo da última falha | `event_publication.last_failure` (`SOURCE` ou `ITEM`): a tela "Em segundo plano" diz se a publicação espera a fonte ou parou por erro do item (#421) |
| V17 Eventos de domínio | `event_publication` (o registro de publicações do Spring Modulith: evento, listener, estado, tentativas, `last_error`, contagens de falha por tipo e `next_retry_at`) e `one_time_task` (tarefas únicas da atualização); sem alteração (#421, ADR-0045) |
| V21 Alteração | o histórico passa a se chamar alteração (#513, ADR-0050): `change_batch` → `change_set`, `undoes_batch_id` → `undoes_change_set_id`, `aggregate_change.batch_id` → `change_set_id`; gatilhos de só inclusão e índices recriados com os nomes novos |

```mermaid
erDiagram
    account ||--o{ account : "parent_id"
    ledger_transaction ||--|{ entry : "transaction_id"
    account ||--o{ entry : "account_id"
    account ||--o{ balance_assertion : "account_id"
    ledger_transaction ||--o| transaction_resolution : "transaction_id"
    ledger_transaction ||--o| review_mark : "transaction_id"
    payee ||--o{ payee_identifier : "payee_id"
    payee ||--o{ rule : "payee_id"
    account ||--o{ rule : "counter_account_id"
    source_connection ||--o{ source_account : ""
    source_connection ||--o{ source_record : ""
    source_record }o--o| entry : "entry_id"
    change_set ||--o{ aggregate_change : "change_set_id"
```

A soma zero é regra do domínio, não do banco: os testes de fluxo varrem o banco depois de cada teste.

---

## 10. A migração do app antigo (`boot.*.migration`)

O app antigo (v0, PDF do Santander, `~/.financas/financas.db`) saiu na v1.0.0. O cadastro dele é
migrado uma vez pelo jar na linha de comando (`--cofre.migration.v0-db`, ADR-0022): categorias viram contas de despesa
(árvore, ordem, arquivadas; "Não é gasto" não migra), favorecidos viram favorecidos (nomes, apelido;
o "sou eu" vira a regra do favorecido para "Contas próprias não acompanhadas"), regras viram regras (tipo → meio, categoria → contrapartida) e os recorrentes
ignorados vêm com os ids novos. Nenhuma decisão das transações do PDF migra: elas só ensinam ao
favorecido o nome que o Pluggy usa, casando pelo valor e pela data (até 3 dias). Tudo entra numa alteração
`MIGRATION`, que se desfaz no Histórico (Sistema); o relatório fica em `~/.financas/migracao-v0-<data>.txt`.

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
