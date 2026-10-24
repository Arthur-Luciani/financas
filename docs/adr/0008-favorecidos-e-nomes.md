---
status: substituido-em-parte
substituido-por: [14, 17, 33]
---

# ADR-0008: Favorecidos, regras com condição e o nome da transação

## Status
Aceito (2026-09-29). As três entregas estão feitas. Evolui o ADR-0002 (a regra deixa de ser só "favorecido → categoria")
e muda o agrupamento do ADR-0007.

**Depois do corte (v1.0.0, 2026-10-12):** Evoluído pelo ADR-0014 (item 7) e pelo ADR-0017 (item 8): o favorecido tem identificadores (documento, conta, nomes) e conta padrão no lugar da categoria padrão; "sou eu" vira transferência.

**Sem favorecido genérico (2026-10-23):** Substituído em parte pelo [ADR-0033](0033-classificacao-previsivel.md), item 1: o favorecido genérico (PIX Marketplace) deixou de existir e pode ter categoria padrão como qualquer outro (#257).

**O nome é da transação na revisão (2026-10-23):** Substituído em parte pelo [ADR-0033](0033-classificacao-previsivel.md), item 2: na revisão, "Sempre para" grava só a categoria padrão, o nome digitado é desta transação, o escopo pelo valor saiu e o Lembrar começa em "Sempre para" para qualquer favorecido (item 5; #262). A sidebar segue como no item 5.

## Contexto
Hoje o nome que aparece em toda tela é o favorecido cru do extrato:
`JOAQUIM PEDRO ALVES BARRO` no lugar de "Salário", `Beltrano Augusto Pereira` no lugar de
"Futebol". O usuário quer dar nome às coisas, mas sem que o Pix de churrasco para a mesma
pessoa vire "Futebol".

O que o extrato do Santander oferece para identificar a contraparte:

| Campo | Exemplos reais |
|---|---|
| descrição | `TED CONTA SALARIO`, `PIX ENVIADO`, `PIX ENVIADO OPEN FINANCE` |
| favorecido | `JOAQUIM PEDRO ALVES BARRO`, `Beltrano Augusto Pereira` |
| nº do documento | sempre `-` em Pix e TED |

Não há CPF, CNPJ nem chave Pix. **O nome é a única identidade, e ele varia:** o Pix via
Open Finance corta em 25 caracteres e vem em maiúsculas (`ROSANA APARECIDA DIAS LIM`),
e o Pix comum vem inteiro. Por outro lado, a descrição separa bem alguns casos: o salário
é o único `TED CONTA SALARIO`.

## Decisões

### 1. Favorecido vira cadastro (`Payee`)
Um favorecido reúne:
- **nomes do extrato** (aliases): uma ou mais chaves normalizadas (`Counterparty.key`).
  Cada chave pertence a no máximo um favorecido;
- **apelido** (opcional): o nome exibido quando nenhuma regra dá nome à transação;
- **categoria padrão** (opcional): o antigo "sempre para este favorecido". Favorecido
  genérico (PIX Marketplace) não pode ter categoria padrão, pelo mesmo motivo do ADR-0002;
- **"sou eu"**: marca contas do próprio usuário. Saída para "sou eu" é transferência
  própria e vai sozinha para "Não é gasto". Entradas já vão para lá. A origem é `RULE`
  (e não `AUTO`, como previsto de início): a categoria vem do cadastro, então desmarcar
  "sou eu" devolve essas saídas para a revisão, como qualquer mudança de cadastro.

**Criado sob demanda.** Uma chave sem cadastro continua funcionando como hoje. O
favorecido nasce na primeira vez que o usuário configura algo (apelido, categoria padrão,
regra, junção). Assim não é preciso preencher nada no import.

**Juntar favorecidos.** Quando a chave cortada é prefixo de outra (≥ 20 caracteres, o
corte do Open Finance), a tela de Favorecidos **sugere** juntar. A junção nunca é
automática, porque um erro misturaria duas pessoas.

### 2. Regras com condição (`PayeeRule`)
Cada favorecido tem uma lista **ordenada** de regras. Uma regra tem:

| Condição (pelo menos uma) | Como é guardada |
|---|---|
| valor exato ou faixa | `amount_min`/`amount_max` em valor absoluto; exato = min igual a max |
| direção | `IN` (entrada) / `OUT` (saída) / nula = qualquer uma |
| descrição | igual a uma das descrições já vistas para o favorecido (`TED CONTA SALARIO`) |

| Resultado (pelo menos um) | |
|---|---|
| **nome** | "Futebol", "Salário" |
| **categoria** | Esporte, Não é gasto… |

A regra sem condição **não existe**: esse papel é da categoria padrão e do apelido do
favorecido. Isso deixa claro na tela o que é "o padrão" e o que é "a exceção".

**Qual regra vale:** a primeira da lista que casar. O que ela não define vem do padrão do
favorecido: apelido para o nome, categoria padrão para a categoria.

Exemplos com os dados reais:

| Favorecido | Regra | Resultado |
|---|---|---|
| Eu (`JOAQUIM PEDRO ALVES BARRO`, "sou eu") | descrição = `TED CONTA SALARIO` | nome **Salário** |
| ou, se quiser separar | entrada entre 3.000 e 4.000 | **Salário** |
| | entrada entre 1.500 e 2.000 | **Adiantamento** |
| Beltrano (apelido) | saída de exatamente 55,00 | **Futebol** · Esporte |
| Beltrano | *(nenhuma casa: churrasco de 120)* | nome "Beltrano", vai para a revisão |

A faixa atende o salário, que varia com os descontos. O futebol usa valor exato.

### 3. O nome da transação
A transação ganha um **nome manual** opcional (`bank_transaction.title`, até 60
caracteres). O nome exibido segue esta ordem:

> **nome manual → nome da regra que casou → apelido do favorecido → favorecido do extrato**

- O nome manual vale só para aquela transação e nenhuma regra o sobrescreve (como o
  `MANUAL` da categoria).
- **O favorecido do extrato aparece sempre, menor, embaixo do nome.** É o que permite
  auditar.
- Só o nome manual é gravado. O resto é **calculado na leitura**, pela mesma razão do
  ADR-0002 (o volume é pequeno). Mudar o nome de uma regra ou o apelido muda todas as
  telas na hora, sem migração.
- **Nome ≠ anotação.** O nome é curto e identifica ("Bateria"). A anotação (ADR-0006) é o
  detalhe ("pedal e baqueta"). Anotação colada não vira nome.
- A API devolve os dois (`name` e `originalName`) mais a origem do nome (`MANUAL`, `RULE`,
  `NICKNAME`, `ORIGINAL`). O front não repete a regra de resolução.
- **O campo Nome é o próprio título** (na gaveta e na revisão), editado no lugar: não
  ocupa altura a mais. Apagar o nome ou deixá-lo igual ao favorecido tira o nome.
- **Mudar só o nome não mexe na categoria.** Uma transação `RULE` renomeada continua
  `RULE`; a gaveta só manda a correção de categoria quando ela mudou.

### 4. Categorização
A ordem do `AutoCategorizer` passa a ser (sempre só em pendentes, idempotente):

1. Entradas → "Não é gasto" (`AUTO`), como hoje.
2. **Saída para favorecido "sou eu" → "Não é gasto" (`RULE`, ver item 1).**
3. Estorno pareado → "Não é gasto" (`AUTO`), como hoje.
4. **Regra do favorecido que casa e define categoria; senão, a categoria padrão** → `RULE`.

**Retroatividade.** Toda mudança no cadastro de um favorecido (apelido, categoria padrão,
regras, junção) reaplica a categorização nas transações daquele favorecido que estão
pendentes ou em `RULE`. `MANUAL` e `AUTO` são preservadas. Se uma transação `RULE` deixar
de casar com qualquer coisa que dê categoria, ela **volta para pendente**, porque o
motivo da categoria sumiu. O nome não precisa ser reaplicado, já que é calculado.

Consequência: `RULE` passa a significar "a categoria veio do cadastro do favorecido", e
não mais "da regra da chave X".

### 5. As regras nascem do uso, não de formulário
> Na revisão, substituído pelo [ADR-0033](0033-classificacao-previsivel.md), item 2: "Lembrar a categoria:
> Só esta | Sempre para …", que grava só a categoria padrão; o nome é desta transação; sem "Sempre que for
> R$ X" (regra com condição é na sidebar). O resto vale para a gaveta.

Na **gaveta de correção** e na **revisão**:

- campo **Nome** (na revisão, atalho `T`), com o nome exibido atual como placeholder;
- **"Aplicar a"** com três escopos:
  - ○ **Só esta**: nome manual e categoria `MANUAL`;
  - ○ **Sempre para Beltrano**: grava o nome como apelido e a categoria como categoria
    padrão;
  - ○ **Sempre que for R$ 55 para Beltrano**: cria uma regra com valor exato e a direção
    da transação, já preenchida. Um "editar condição" abre a faixa (`entre __ e __`) e a
    descrição.
- O escopo inicial segue a heurística de hoje: estabelecimento → "sempre para", pessoa ou
  genérico → "só esta". Para genérico, "sempre para" fica desabilitado, mas "sempre que
  for R$ X" é permitido (assinatura cobrada pelo Mercado Pago, por exemplo).
- A gaveta mostra quantas transações o escopo alcança, como já faz hoje com o
  `rule-scope`.
- **A gaveta não rola:** tudo cabe na altura da tela, com os botões no pé, a partir de
  600px de altura. O campo Nome e o terceiro escopo precisam caber nesse orçamento. A
  anotação não é editável na gaveta, só aparece para leitura na linha de cima.
- **Desfazer (Z) na revisão** reverte também o que foi criado ou alterado no favorecido.
  O `ReviewResult` carrega o estado anterior do cadastro, não só o id da regra criada.

### 6. Tela Favorecidos (`/favorecidos`)
Lista todos os favorecidos vistos (cadastrados ou não), com a busca da tela Transações:

- nome (apelido ou do extrato), quantidade de transações, total e último mês;
- selo "juntar com…" quando houver sugestão de prefixo;
- ao abrir: aliases, apelido, categoria padrão, "sou eu" e regras (reordenar, editar,
  excluir), cada regra com quantas transações casam hoje.

É a tela para **ver e ajustar**. O caminho normal continua sendo a gaveta e a revisão.

### 7. Recorrentes agrupam pelo nome
O `RecurringDetector` passa a agrupar por **identidade de classificação**, e não mais pela
chave do favorecido:

- regra que casou e dá nome → `rule:{id}` ("Futebol");
- senão, favorecido cadastrado → `payee:{id}` (junta os aliases);
- senão, a chave → `key:{chave}`.

Assim o churrasco não entra no futebol nem estraga a tolerância de ±20%. A tabela
`recurring_ignored` passa a guardar essa identidade, e as chaves já ignoradas são migradas
para `key:` ou `payee:`.

## Modelo

```mermaid
classDiagram
    direction LR
    class Payee {
        Long id
        String nickname
        Long defaultCategoryId
        boolean self
        Set~String~ aliases
    }
    class PayeeRule {
        Long id
        long payeeId
        int position
        Direction direction
        BigDecimal amountMin
        BigDecimal amountMax
        String description
        String title
        Long categoryId
        matches(transaction) bool
    }
    class Transaction {
        String counterparty
        String title  "nome manual"
        Long categoryId
        CategorySource categorySource
    }
    Payee "1" *-- "*" PayeeRule
    Payee ..> Transaction : alias = Counterparty.key(counterparty)
    PayeeRule --> Category : categoryId
    Payee --> Category : defaultCategoryId
```

A resolução é **domínio puro**: `Classification.of(payee, transaction)` devolve a regra que
casou, o nome exibido com a origem, e a categoria sugerida. A usam o `AutoCategorizer`, a
reaplicação, as respostas da API e os recorrentes.

## Migração (V8 e V9)

A V7 (entrega 1) só acrescenta `bank_transaction.title`. A V8 (entrega 2) cria `payee` e
`payee_alias` e migra `categorization_rule`; a coluna "sou eu" se chama `is_self`. A V9
(entrega 3) cria `payee_rule` e muda `recurring_ignored`. O desenho completo:

```sql
CREATE TABLE payee (
    id                  INTEGER PRIMARY KEY AUTOINCREMENT,
    nickname            TEXT,
    default_category_id INTEGER REFERENCES category (id),
    self                INTEGER NOT NULL DEFAULT 0,
    created_at          TEXT    NOT NULL,
    updated_at          TEXT    NOT NULL
);

CREATE TABLE payee_alias (
    counterparty_key TEXT    PRIMARY KEY,
    payee_id         INTEGER NOT NULL REFERENCES payee (id) ON DELETE CASCADE
);

CREATE TABLE payee_rule (
    id          INTEGER PRIMARY KEY AUTOINCREMENT,
    payee_id    INTEGER NOT NULL REFERENCES payee (id) ON DELETE CASCADE,
    position    INTEGER NOT NULL,
    direction   TEXT,                -- IN | OUT | nulo
    amount_min  TEXT,                -- decimal em texto, valor absoluto
    amount_max  TEXT,
    description TEXT,
    title       TEXT,
    category_id INTEGER REFERENCES category (id),
    created_at  TEXT    NOT NULL,
    updated_at  TEXT    NOT NULL,
    CHECK (direction IS NOT NULL OR amount_min IS NOT NULL OR description IS NOT NULL),
    CHECK (title IS NOT NULL OR category_id IS NOT NULL)
);

-- cada regra antiga vira um favorecido com o mesmo id, a chave como alias e a
-- categoria como padrao
INSERT INTO payee (id, default_category_id, created_at, updated_at)
    SELECT id, category_id, created_at, updated_at FROM categorization_rule;
INSERT INTO payee_alias (counterparty_key, payee_id)
    SELECT counterparty_key, id FROM categorization_rule;
DROP TABLE categorization_rule;

-- recorrentes ignorados passam a guardar a identidade de agrupamento
UPDATE recurring_ignored SET counterparty_key =
    COALESCE((SELECT 'payee:' || payee_id FROM payee_alias a
              WHERE a.counterparty_key = recurring_ignored.counterparty_key),
             'key:' || counterparty_key);
ALTER TABLE recurring_ignored RENAME COLUMN counterparty_key TO group_key;
```

As transações `RULE` de hoje continuam corretas sem backfill: a categoria padrão do novo
favorecido é a mesma da regra antiga.

## API

| Método | Rota | Para |
|---|---|---|
| `PUT` | `/api/transactions/{id}` | correção da gaveta: `categoryId`, `extraordinary`, `title`, `scope` (`ONLY_THIS`, `PAYEE`, `RULE` + condição) |
| `GET` | `/api/transactions/{id}/rule-scope?scope=…` | quantas transações o escopo alcança |
| `POST` | `/api/review/{id}` | igual à gaveta, com o mesmo `scope` no lugar do `remember` |
| `GET` | `/api/payees` | favorecidos vistos, com sugestões de junção |
| `POST` | `/api/payees` | cria a partir de uma chave (idempotente) |
| `PUT` | `/api/payees/{id}` | apelido, categoria padrão, "sou eu" |
| `POST` | `/api/payees/{id}/merge` | junta outro favorecido ou chave neste |
| `DELETE` | `/api/payees/{id}/aliases/{key}` | separa uma chave |
| `POST/PUT/DELETE` | `/api/payees/{id}/rules[/{ruleId}]` | regras |
| `PUT` | `/api/payees/{id}/rules/order` | reordena |

Pacotes (ADR-0001): o agregado `rule` vira `payee` em todas as camadas
(`domain.payee`, `application.payee`, `infra.payee`, `presentation.web.payee`).

## Entregas

1. **Nome manual** (feita). Coluna `title` (V7), `name`/`originalName`/`nameSource` na
   API, `PUT /api/transactions/{id}/title`, `title` na decisão da revisão (o desfazer
   devolve o nome anterior). Nome com o favorecido menor ao lado em Mês, Transações e
   Revisão; os Recorrentes seguem mostrando o favorecido, porque agrupam por ele até a
   entrega 3. Já resolve o churrasco.
2. **Favorecido** (feita). V8, `Payee` com aliases, apelido, categoria padrão e "sou eu",
   `AutoCategorizer` passo 2, escopo "sempre para" gravando apelido e categoria, tela
   Favorecidos com a junção. Resolve o salário e os nomes cortados. Também feito: o
   nome digitado com "sempre para" (gaveta) ou "lembrar" (revisão) vira apelido
   (`PUT /api/transactions/{id}/name` com `scope`); a revisão esconde "lembrar" para
   favorecido genérico; o desfazer restaura o cadastro de antes (`ReviewResult.payeeChange`)
   e reaplica. As regras antigas viraram favorecidos com a mesma categoria padrão. A
   tabela `payee_rule` e a mudança em `recurring_ignored` ficam para a V9 (entrega 3).
3. **Regras com condição** (feita). V9, `PayeeRule` (lista ordenada no agregado
   `Payee`), escopo "Quando for R$ X" na gaveta (`POST /api/transactions/{id}/rule`, com
   faixa editável e "só esta descrição"; a regra nova vai na frente), `L` com três
   estados na revisão (`scope` `AMOUNT`; o desfazer tira a regra), regras na tela
   Favorecidos (`PUT /api/payees/{id}/rules`, com quantas casam hoje) e recorrentes pela
   identidade. Diferenças do desenho: a regra não tem id estável (a lista é trocada
   inteira), então a identidade do recorrente é `payee:{id}:{NOME DA REGRA}` e não
   `rule:{id}`; e `payeeName` na API é sempre o nome do favorecido (apelido ou extrato),
   não o nome da regra. Resolve o futebol.

**Revisão da sidebar (2026-10-02, `docs/prototipos/3/`).** A gaveta virou "sidebar" com o
desenho da segunda rodada do Claude Design, enxugado para caber neste modelo. "Aplicar a"
com três chips virou "Só esta | Regra": a regra é sempre do favorecido da transação
(fixo), sem condição grava apelido e categoria padrão (o antigo "sempre para") e com
condição de valor (igual, entre, até, a partir de) ou de descrição grava uma `PayeeRule`.
A transação diz qual regra segue (`matchedRule` na API), e salvar a partir dela **edita a
mesma regra no lugar** (`Payee.withRuleReplaced`) em vez de pôr outra na frente. Ficaram
de fora do desenho: regras globais (sem favorecido), número/id de regra, tela Regras,
"contém" na descrição, extraordinário como ação da regra e "aplicar às passadas"
opcional (a regra sempre reaplica, como antes).

Cada entrega atualiza `docs/dominio.md`, que descreve o que existe, não o que foi planejado.

## Consequências
- Dá para configurar tudo sem sair da gaveta. A tela Favorecidos é para consertar.
- Uma regra de nome mal feita não quebra nada: o favorecido do extrato continua visível
  embaixo, e o nome manual resolve o caso isolado.
- Volta para pendente a transação que perde o motivo da categoria (item 4). É mais honesto
  que deixar uma categoria "órfã", mas pode reabrir revisões de meses antigos. O toast da
  correção deve dizer quantas voltaram.
- Pix **recebido** de uma pessoa (ex.: amigo devolvendo a parte do churrasco) continua
  `AUTO` em "Não é gasto". Regra que classifique entrada como reembolso de uma categoria
  fica para depois.
