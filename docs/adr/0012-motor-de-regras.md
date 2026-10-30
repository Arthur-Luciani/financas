---
status: substituido-em-parte
substituido-por: [27, 33, 36, 40]
---

# ADR-0012: Motor de regras — regra como entidade, prévia, tela Regras e sugestões

## Status
Aceito (2026-10-03). As quatro entregas estão feitas (a 4 em 2026-10-04). Evolui o ADR-0008 (a `PayeeRule` deixa de ser do favorecido) e
retoma o que a revisão da sidebar deixou de fora: regras globais, id estável, tela
Regras, "contém", extraordinário como ação.

**Depois do corte (v1.0.0, 2026-10-12):** Continua valendo sobre o Livro: meio no lugar do tipo, conta de contrapartida no lugar da categoria e as condições novas de conta e documento (ADR-0014, ADR-0017). A tela Regras marca "sem uso" a regra ligada que nenhuma transação seguiu no mês atual nem nos dois anteriores, com um filtro, para achar a regra quebrada sem procurar (a "descrição é" migrada do PDF que não casa com a descrição do Pluggy, #41).

**Depois da navegação nova (2026-10-19):** Substituído em parte pelo [ADR-0027](0027-navegacao-historia-e-vocabulario.md), item 4, só no item 6: a tela Regras entrou em O que o Cofre aprendeu (`/aprendido`), com as regras de cada favorecido abertas na linha dele, as sem favorecido em "Regras gerais" e a lista inteira, na ordem em que valem, em `/aprendido/regras` (`/regras` leva a ela). O motor, a ordem global, a prévia e as sugestões continuam.

**Sem favorecido genérico (2026-10-23):** Substituído em parte pelo [ADR-0033](0033-classificacao-previsivel.md), item 1: a regra cuja única condição é um favorecido antes genérico (PIX Marketplace) passou a valer (#257), e as sugestões deixaram de filtrar esses nomes.

**O já classificado não muda sozinho (2026-10-24):** Substituído em parte pelo [ADR-0033](0033-classificacao-previsivel.md), item 3, no item 4 ("a regra sempre se reaplica a pendentes e `RULE`") e na reaplicação: criar, editar, desligar ou apagar uma regra alcança só as pendentes; as já classificadas mudam só com "aplicar também" (o `adopt`, que passou a valer também para as `RULE` e `AUTO`), e a prévia as lista à parte (`classified`). A transação classificada segue a regra que dá a conta em que ela está; a regra mudada depois não a puxa (#259).

**Regras por especificidade (2026-10-25):** Substituído em parte pelo [ADR-0036](0036-regras-por-especificidade.md): a ordem passa a ser por especificidade (contagem de condições), com a `priority` só desempatando (item 3), e a categoria padrão e o "sou eu" saem da cascata de categoria do item 2 e viram regras.

**Só com base (2026-10-30):** Substituído em parte pelo [ADR-0040](0040-sugestao-de-regra-so-com-base.md) no item 7: a correção repetida pede 3 escolhas à mão anteriores, todas na mesma conta, e a sugestão por nome parecido saiu.

## Contexto
Em agosto/2026, **15 das 46 transações** (um terço) foram categorizadas à mão (`MANUAL`).
Os motivos:

| Caso | Exemplo real | Por que a regra de hoje não pega |
|---|---|---|
| Variações do mesmo estabelecimento | `AuroraVilanova` (o favorecido Aurora existe) | a regra é do favorecido e a chave tem que ser igual; não há "contém" |
| Estabelecimento novo | Uber, Ingresso.com, Milky Lover | nada a aprender; daqui para frente só pega se a correção virar regra |
| Genérico | PIX Marketplace (4×, 2 extraordinárias) | sem favorecido útil, e regra não marca extraordinário |
| Pessoa | Pix para pessoas | precisa de condição de valor ou descrição (já existe) |

A limitação de fundo é que **toda regra mora dentro de um favorecido** (`Payee.rules`) e
casa a descrição só por igualdade. Não existe regra que atravesse favorecidos ("tudo que
contém UBER é Transporte"), a regra não tem id (a lista é trocada inteira, e o recorrente
precisa de `payee:{id}:{NOME}` como identidade), e não há como ver todas as regras juntas,
saber o que uma regra nova vai mudar antes de salvar, nem perceber que uma regra esconde
outra.

## Decisões

### 1. Regra é um agregado próprio (`Rule`)
`domain.rule.Rule`, com id estável, **prioridade global** (uma lista só, a primeira que
casa vence), um interruptor `enabled` e:

| Condições (todas precisam casar; pelo menos uma) | |
|---|---|
| **favorecido cadastrado** | `payeeId`: cobre todos os nomes do extrato dele (aliases) |
| **nome do favorecido no extrato** | `é` / `contém` / `começa com` um texto, comparado pela chave normalizada (`Counterparty.key`) |
| **descrição** | `é` / `contém`, normalizada do mesmo jeito (`PIX ENVIADO`, `TED CONTA SALARIO`) |
| **tipo** | um ou mais `TransactionKind` (Pix enviado, débito…) |
| **direção** | entrada / saída / qualquer |
| **valor** | igual, entre, até, a partir de (valor absoluto, como hoje) |
| **dia do mês** | de `d1` a `d2` (data de lançamento) |

| Ações (pelo menos uma) | |
|---|---|
| **nome** | "Futebol", "Uber" |
| **categoria** | com subcategoria, como hoje |
| **extraordinário** | marca a transação como fora da rotina |

- O favorecido **deixa de ser o dono** da regra e vira uma condição. O que é do
  favorecido continua nele: apelido, categoria padrão e "sou eu". É "o padrão"; a regra é
  "a exceção", como no ADR-0008.
- Regra cuja única condição é um favorecido genérico (PIX Marketplace) é recusada, pelo
  mesmo motivo da categoria padrão (ADR-0002). Com outra condição (valor), pode.
- Um texto de `contém` com menos de 3 caracteres é recusado: pegaria quase tudo.

### 2. Resolução por campo, em cascata
Cada campo é resolvido **separadamente**, com o primeiro que o definir:

| Campo | Ordem |
|---|---|
| nome | nome manual → 1ª regra que casa **e dá nome** → apelido → nome do extrato |
| categoria | `MANUAL` → `AUTO` (entradas, estorno) → 1ª regra que casa **e dá categoria** → "sou eu" → categoria padrão → pendente |
| extraordinário | `MANUAL` → 1ª regra que casa **e marca** → não |

Muda uma coisa do ADR-0008: lá, a primeira regra que casava encerrava a busca e o resto
vinha do padrão. Agora uma regra só de nome ("Futebol") não impede que outra, abaixo, dê a
categoria. Com regras globais isso é necessário: "contém UBER → Transporte" e
"R$ 8,58 → nome Uber Rápido" convivem. Para as regras migradas o resultado é o mesmo,
porque elas são de um favorecido só e não se sobrepõem.

A resolução é domínio puro: `Classifier.classify(transaction, rules, payees)` devolve uma
`Classification` com nome + origem + regra, categoria + origem + regra, e extraordinário +
regra. Quem usa: `AutoCategorizer`, reaplicação, respostas da API, recorrentes e prévia.

**O extraordinário de uma transação `RULE` é da regra.** Hoje não há nenhuma transação
`RULE` extraordinária, então nada muda nos dados. Marcar extraordinário à mão numa
transação que segue regra faz dela `MANUAL` ("Só esta"), como já acontece com a categoria.

### 3. Prioridade
- Uma lista global, reordenável na tela Regras.
- **Regra nova entra no topo** (a mais nova e mais específica vence, como hoje dentro do
  favorecido). Editar uma regra mantém a posição dela.
- A prévia (item 5) mostra quando a regra nova tira transações de outra, ou quando outra
  acima dela já as pega. Nesse caso, um botão "pôr acima de X" resolve.

### 4. Sidebar e revisão continuam sendo o caminho principal
"Só esta | Regra" fica. Na opção Regra:
- a condição de favorecido nasce como **"é Aurora"** (cadastrado sob demanda, como hoje) e
  pode virar **"nome contém AURORA"**, já preenchido com o maior trecho em comum entre o
  nome desta transação e os do favorecido;
- o editor de condição ganha `contém` na descrição, tipo e dia do mês. Valor e direção
  ficam como estão;
- ganha a ação extraordinário: com Regra escolhida, o checkbox Extraordinário vira ação da
  regra;
- salvar a partir de uma transação que segue uma regra **edita essa regra no lugar**
  (`matchedRule` passa a ser o id da regra da categoria; senão, o da regra do nome).

### 5. Prévia e conflitos
`POST /api/rules/preview` recebe a regra em rascunho (e o id, se for edição) e devolve, sem
gravar:

- **muda:** as transações pendentes ou `RULE` cujo resultado muda, com antes → depois
  (nome, categoria, extraordinário);
- **tirada de outras regras:** quantas transações deixam de seguir cada regra existente;
- **escondida por:** a regra mais acima que continua pegando transações que esta casaria;
- **manuais:** as `MANUAL` que casam. Elas não mudam, mas a prévia oferece "passar estas
  a seguir a regra" (com a lista, cada uma marcável). É o "aplicar às passadas" que ficou
  de fora no ADR-0008, só que mais preciso.

A sidebar troca o "muda 4 transações" de hoje por esse número, que abre a lista. A tela
Regras usa a mesma prévia ao editar.

A regra sempre se reaplica a pendentes e `RULE`, como hoje. O que muda é que agora dá
para ver o efeito antes de salvar.

### 6. Tela Regras (`/regras`)
- Todas as regras na ordem de prioridade, cada uma em prosa ("Saída · nome contém AURORA
  → Restaurantes e lanches"), com quantas transações seguem a regra hoje e o último mês
  em que alguma casou.
- Reordenar (arrastar ou ↑/↓), ligar e desligar, editar (painel à direita com a prévia) e
  excluir. Excluir mostra a prévia ao contrário: o que volta para pendente ou cai na regra
  de baixo.
- Busca e filtro por categoria e por favorecido.
- A tela Favorecidos mostra as regras **daquele favorecido** (condição `payeeId`) e leva
  para a tela Regras filtrada. O editor de regras dela sai: só existe um lugar para
  editar regra.

### 7. Sugestão de regra
Determinística (sem modelo), calculada na leitura:

- **Correção repetida:** 2 ou mais transações `MANUAL` com o mesmo favorecido e a mesma
  categoria (a atual inclusive) → "Criar regra: Aurora → Restaurantes? (pegaria N)".
- **Nome parecido:** uma pendente cuja chave contém, ou é contida por, um nome de
  favorecido que já tem categoria (mínimo de 5 caracteres) → "AuroraVilanova parece
  Aurora: criar 'nome contém AURORA'?".
- Genéricos e "sou eu" não geram sugestão. Pessoa só gera com valor igual nas duas
  transações (o futebol).

Aparece na revisão (sobre a transação da vez) e no aviso depois de salvar na sidebar
("Só esta"). Aceitar abre a Regra já preenchida, com a prévia. "Não sugerir de novo" é
guardado pela assinatura da sugestão (tabela `rule_suggestion_dismissed`).

Sugestão por modelo de linguagem (estabelecimento nunca visto → categoria provável) fica
para depois e aproveita a integração do OCR.

### 8. Recorrentes e histórico
- A identidade do recorrente passa a ser `rule:{id}` quando uma regra dá nome. Senão,
  continua `payee:{id}` ou `key:{chave}`. Os `recurring_ignored` com `payee:{id}:{NOME}`
  são migrados (hoje não há nenhum).
- `rule_change` guarda a fotografia JSON da regra antes e depois de cada lote, como o
  `payee_change`. Um `RecordingRuleRepository` decora o de JDBC, e o desfazer restaura a
  regra (inclusive a posição). Nova causa de lote: `RULES` (tela Regras).
- As fotografias antigas de favorecido trazem `rules`. Desfazer um lote anterior à V14
  restaura apelido, categoria padrão e "sou eu", e ignora as regras (hoje há um lote
  assim, "Regras de Primor").

### 9. A resolução é gravada (V16)
Até aqui a categoria era gravada, mas o nome era recalculado pelo `Classifier` a cada
leitura. Agora tudo o que responde "o que é esta transação" fica no banco, junto dela:
`payee_id`, `payee_name`, `name`, `name_source`, e a regra que dá cada campo
(`name_rule_id`, `category_rule_id`, `extraordinary_rule_id`). É o valor `Resolution` da
`Transaction`. Assim as telas e as consultas (tendências, busca, perguntas em SQL) só leem.

- **Decidir calcula, ler lê.** O `Classifier` continua sendo o motor: a reaplicação, a
  prévia, as sugestões e os recorrentes (análise) usam o cadastro. As respostas da API,
  a Conta, a tela Regras e Favorecidos ("quantas seguem") leem o gravado.
- **Refeita ao fim de cada lote.** O `ChangeRecorder`, ao fechar o lote de fora, chama o
  `DerivedState` (o `Reclassifier.refresh()`), que grava a resolução de quem mudou. Todo
  caminho que muda decisão, fato ou cadastro já passa por um lote, então o gravado não
  fica para trás: import, revisão, sidebar, Favorecidos, Regras, releitura e desfazer.
- **Não é decisão, então não vai para o histórico.** O histórico continua com as decisões
  (categoria, origem, extraordinário, nome manual, anotação) e com o cadastro antes e
  depois (`payee_change`, `rule_change`). Ao desfazer, o cadastro volta e a resolução é
  refeita a partir dele. Pôr o nome resolvido no histórico faria os lotes anteriores à
  V16 (que não têm nome) parecerem mexidos depois e travaria o desfazer deles.
- **Preenchimento na subida.** A V16 só cria as colunas (o SQL não avalia regras). A
  primeira subida preenche todas, sem lote no histórico (não muda decisão). Até lá, e numa
  transação nova no meio do lote que a criou, quem lê resolve na hora.
- `category_rule_id` é a primeira regra que casa e dá categoria, mesmo numa `MANUAL`: é a
  que a sidebar edita. A categoria padrão do favorecido e o "sou eu" não têm regra (nulo).

## Modelo

```mermaid
classDiagram
    direction LR
    class Rule {
        Long id
        int priority
        boolean enabled
        Long payeeId
        TextMatch counterparty
        TextMatch description
        Set~TransactionKind~ kinds
        Direction direction
        BigDecimal amountMin
        BigDecimal amountMax
        Integer dayMin
        Integer dayMax
        String title
        Long categoryId
        boolean extraordinary
        matches(transaction, payees) bool
    }
    class TextMatch {
        Op op  "IS | CONTAINS | STARTS_WITH"
        String text  "normalizado"
    }
    class Payee {
        String nickname
        Long defaultCategoryId
        boolean self
        Set~String~ aliases
    }
    class Classifier {
        classify(transaction, rules, payees) Classification
    }
    Rule --> Payee : payeeId (condição)
    Rule *-- TextMatch
    Classifier ..> Rule
    Classifier ..> Payee
```

Pacotes por agregado: `domain.rule`, `application.rule`, `infra.rule`,
`presentation.web.rule`. `Payee` perde `rules`, `ruleFor`, `withRule*`.

## Migração (V14, expandir)

```sql
CREATE TABLE rule (
    id                INTEGER PRIMARY KEY AUTOINCREMENT,
    priority          INTEGER NOT NULL,
    enabled           INTEGER NOT NULL DEFAULT 1,
    payee_id          INTEGER REFERENCES payee (id) ON DELETE CASCADE,
    counterparty_op   TEXT,            -- IS | CONTAINS | STARTS_WITH
    counterparty_text TEXT,
    description_op    TEXT,            -- IS | CONTAINS
    description_text  TEXT,
    kinds             TEXT,            -- "PIX_SENT,DEBIT_CARD"; nulo = qualquer
    direction         TEXT,            -- IN | OUT | nulo
    amount_min        TEXT,
    amount_max        TEXT,
    day_min           INTEGER,
    day_max           INTEGER,
    title             TEXT,
    category_id       INTEGER REFERENCES category (id),
    extraordinary     INTEGER NOT NULL DEFAULT 0,
    created_at        TEXT    NOT NULL,
    updated_at        TEXT    NOT NULL,
    CHECK (title IS NOT NULL OR category_id IS NOT NULL OR extraordinary = 1)
);

-- as regras de favorecido viram regras com a condicao "favorecido = X"; a ordem global
-- respeita a ordem dentro de cada favorecido (elas nao se sobrepoem entre favorecidos)
INSERT INTO rule (priority, payee_id, description_op, description_text, direction,
                  amount_min, amount_max, title, category_id, created_at, updated_at)
    SELECT ROW_NUMBER() OVER (ORDER BY payee_id, position), payee_id,
           CASE WHEN description IS NULL THEN NULL ELSE 'IS' END, UPPER(description),
           direction, amount_min, amount_max, title, category_id, created_at, updated_at
    FROM payee_rule;

CREATE TABLE rule_change (...);              -- como payee_change, so de inclusao
```

A `rule_suggestion_dismissed` (item 7) entra na migração da entrega 4.

`payee_rule` deixa de ser lida e escrita, mas **só é apagada numa release seguinte**
(ADR-0009: expandir, depois contrair). A regra "pelo menos uma condição" fica no domínio,
porque um CHECK com sete colunas opcionais seria ilegível.

## API

| Método | Rota | Para |
|---|---|---|
| `GET` | `/api/rules` | todas, em ordem, com quantas seguem cada uma e o último mês |
| `POST` | `/api/rules` | cria (no topo) |
| `PUT` | `/api/rules/{id}` | edita no lugar; liga e desliga |
| `DELETE` | `/api/rules/{id}` | exclui |
| `PUT` | `/api/rules/order` | reordena |
| `POST` | `/api/rules/preview` | prévia de um rascunho (criar, editar ou excluir) |
| `GET` | `/api/rules/suggestions?transactionId=` | sugestões para uma transação |
| `POST` | `/api/rules/suggestions/dismiss` | "não sugerir de novo" |
| `POST` | `/api/transactions/{id}/rule` | continua (sidebar), agora com as condições novas e `adopt` (ids das manuais que passam a seguir a regra) |

Saem `PUT /api/payees/{id}/rules` e `/rules/order` do favorecido.

## Entregas
1. **Modelo** (feita). V14, `Rule` + `Classifier` com resolução por campo, migração das
   `PayeeRule`, condições novas, ação extraordinário, `rule_change` e desfazer,
   recorrentes por `rule:{id}`, sidebar com `contém`, tipo e dia. Resolve o `AuroraVilanova`
   e o "PIX Marketplace de R$ X é extraordinário". Diferenças do desenho:
   - o editor de regras da tela Favorecidos continua até a entrega 3, agora sobre as regras
     que têm o favorecido como condição (`PUT /api/payees/{id}/rules` com id edita, sem id
     cria; o bloco do favorecido fica onde estava na lista geral);
   - juntar favorecidos passa as regras do que some para o que fica;
   - o padrão do favorecido ("Regra" sem condição na sidebar) não marca extraordinário: a
     sidebar pede uma condição, e o backend recusa;
   - "favorecido: qualquer um" na sidebar exige outra condição além da direção;
   - a condição de favorecido "contém" vem preenchida com o nome do extrato desta
     transação (não com o trecho comum entre os nomes do favorecido).
2. **Prévia e conflitos** (feita). `RulePreviewer` simula o cadastro antes e depois e
   compara transação a transação (nome, categoria, extraordinário). A sidebar chama
   `POST /api/transactions/{id}/rule/preview` a cada mudança do rascunho e mostra "Muda N
   transações"; "Ver o que muda" abre a prévia numa visão da própria sidebar (a lista rola
   por dentro). "Pôr acima" e as manuais marcadas vão no salvar (`aboveRuleId`, `adopt`).
   `POST /api/rules/preview` (criar, editar, excluir) fica pronto para a tela Regras.
   Diferenças do desenho: o `rule-scope` saiu (a prévia o substitui, inclusive para o
   padrão do favorecido, que agora também tem prévia); a prévia diz também quantas
   transações a regra pega (`matchCount`), para a sidebar distinguir "nada muda porque já
   está assim" de "não pega nada".
3. **Tela Regras** (feita). `/regras` no menu, depois de Favorecidos. Lista em ordem com
   a regra em prosa, quantas transações a seguem (nome, categoria ou extraordinário) e o
   último mês; subir e descer (só com a lista inteira na tela, sem filtro), ligar e
   desligar, editor no lugar com a prévia, excluir com a prévia da exclusão. Favorecidos
   mostra as regras do favorecido só para ler e leva para `/regras?favorecido={id}`; o
   `PUT /api/payees/{id}/rules` saiu. Diferenças do desenho: a busca é por texto (a prosa
   da regra e a categoria), não um filtro por categoria; as manuais que casam aparecem na
   prévia da tela só como contagem (adotar continua sendo pela sidebar); reordenar é por
   ↑/↓, sem arrastar. A tela é carregada sob demanda (assim como o catálogo de
   componentes), para o pacote inicial ficar abaixo do orçamento de 500 kB.
4. **Sugestões** (feita). `SuggestRulesUseCase` (`GET /api/rules/suggestions?transactionId=`)
   e `POST /api/rules/suggestions/dismiss` (V15, `rule_suggestion_dismissed`). Correção
   repetida de estabelecimento vira categoria padrão; de pessoa, só com o mesmo valor, vira
   regra de valor com o nome mais usado e adota as manuais. Diferenças do desenho:
   - "nome parecido" é **começo comum** de pelo menos 5 letras ("nome começa com
     AURORA"), não "contém": loja começa pela marca e a cidade vem no fim, e um favorecido
     com o nome da cidade (há um nos dados reais) faria toda compra na cidade virar sugestão.
     Nome de pessoa não gera "nome parecido" (BELTRANO … e BELTRANO … não são o mesmo);
   - a sugestão aparece **ao abrir a sidebar** (antes de salvar), e não no aviso depois de
     "Só esta": cabe numa linha acima da categoria e "Criar regra" já preenche o rascunho,
     com a prévia. Na revisão, aparece sobre a transação da vez e abre a sidebar preenchida;
     a fila recarrega quando ela salva;
   - transação escolhida à mão passa a abrir a sidebar em "Só esta" (antes abria em
     "Regra" se o favorecido tinha apelido, e aceitar a sugestão não mudava nada na tela);
   - com os dados reais de agosto não há sugestão: cada favorecido tem no máximo uma escolha
     manual e já tem categoria padrão.

Cada entrega atualiza `docs/dominio.md` e o README.

## Consequências
- Um motor só: nome, categoria e extraordinário vêm do mesmo lugar, com a mesma ordem, e
  a tela explica de onde veio cada um.
- A reaplicação deixa de ser só "as transações deste favorecido": uma regra global pode
  mexer em qualquer transação pendente ou `RULE`. Com o volume de um usuário (centenas
  por ano), reaplicar tudo a cada mudança é barato. A prévia evita surpresas.
- Regra global ruim ("contém BAR") pode pegar demais. A prévia, o mínimo de 3 caracteres
  e o desfazer cobrem isso.
- A cascata por campo deixa a explicação ("nome pela regra 3, categoria pela regra 7")
  um pouco mais longa. A API devolve as duas regras, e a sidebar mostra só a da categoria
  quando forem a mesma.
