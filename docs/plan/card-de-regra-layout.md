# Card de regra: layout em seções, favorecido com busca e categoria compacta

Issue: [#345](https://github.com/Arthur-Luciani/financas/issues/345). Integra a
[#338](https://github.com/Arthur-Luciani/financas/issues/338) (título e meios). Decisões de base:
[ADR-0038](../adr/0038-card-de-regra.md) e [ADR-0027](../adr/0027-navegacao-historia-e-vocabulario.md). Processo:
[`processo.md`](processo.md), itens 4 e 7.

Redesenho do card de regra (`app-rule-editor`, `front/src/app/rule/`) **sem mudar o que ele faz**: o mesmo componente,
os mesmos dois modos (autônomo nas listas, embutido no diálogo), a mesma validação (`ruleOf`), a mesma prévia e o
mesmo teclado. Muda o desenho do card, o campo do favorecido cadastrado, o seletor de categoria dentro do card, o
título do diálogo e a lista de meios.

**O desenho** é a variação **A · Seções**, escolhida pelo usuário entre três no artifact
[Cofre — App](https://claude.ai/artifact/A1odyeBjAopdfj54MLrqWz), seção "Card de regra: variações (#345)": artboards
`RegraVarA` (computador, 600px) e `RegraVarACelular` (390×844), com o Tweaks › estado em vazio, com condições,
favorecido aberto e categoria aberta. As variações B e C ficam no canvas como registro. Como no
[`card-de-regra.md`](card-de-regra.md), as etapas não têm `### Desenho` (#299): o texto do "Decidido" é o contrato, o
artboard é a referência visual, e o usuário compara os prints com o canvas no PR final. Sem acesso ao artifact na
sessão, vale o texto.

**Fora do escopo:** o back e a API (o `GET /api/payees` já devolve o `transactionCount`); o comportamento do
`category-picker` na sidebar da transação e na revisão; criar favorecido pelo card; o artifact "Cofre — Fundamentos";
o contraste do `--ink-muted` (#328); `deploy/` e `installer/`.

O PR final da entrega (`entrega/345-card-de-regra-layout` → `main`) leva `Closes #345` e `Closes #338`.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [Seletor de categoria compacto no card](#1-seletor-de-categoria-compacto-no-card) | não |
| 2 | [Favorecido com busca e os mais usados](#2-favorecido-com-busca-e-os-mais-usados) | não |
| 3 | [O card em seções, o título e os meios](#3-o-card-em-seções-o-título-e-os-meios) | não |

## 1. Seletor de categoria compacto no card

**Revisar:** não — o usuário escolheu deixar as três etapas entrarem pelos portões e ver tudo no PR final.

### Objetivo
Dentro do card de regra, escolher a categoria abre uma lista suspensa ancorada ao campo, do tamanho do campo (com
um mínimo), com rolagem por dentro, e não mais o seletor que cobre o diálogo inteiro. Receitas e Suas contas começam
recolhidas. A pessoa não perde de vista que está definindo uma regra.

### Onde mexe
- `front/src/app/transaction/category-picker.ts`, `.html` e `.css`: dois inputs novos, `compact` (booleano, padrão
  `false`) e `touch` (booleano, padrão `false`), e o que eles mudam (abaixo). O modo de hoje (sidebar) e o `inline`
  (revisão) não mudam.
- `front/src/app/transaction/category-picker.spec.ts` (novo): as specs do modo compacto e uma que fixa o modo de hoje
  (lista no `.pop`, atalhos 1–9 nas de topo).
- `front/src/app/rule/rule-editor.html`: o `<app-category-picker>` do ENTÃO ganha `compact` e `[touch]="touch()"`.
- `front/src/app/rule/rule-editor.spec.ts` e `front/src/app/rule/rule-dialog.spec.ts`: o que muda de seletor (se uma
  spec abria o `.pop`).
- `tools/e2e/regra.e2e.mjs`: o seletor do card, se o caminho até a busca mudou (hoje: `app-category-picker .field` e
  `getByLabel('Buscar ou criar categoria')`).

Não mexe: `transaction-drawer.*`, `review-page.*`, `category-search.ts`, `pickerGroups` (`ledger/accounts.ts`).

### Comportamentos
Specs (Vitest) do `category-picker` com `compact`:
- O campo é o mesmo botão de hoje (o valor "Hobbies › Futebol", "Sem categoria"), sem o `<kbd>/</kbd>`; clicar abre a
  lista e põe o foco na busca.
- A lista abre **ancorada ao host**: o host fica `position: relative`; a lista, `position: absolute`, logo abaixo do
  campo (`top: calc(100% + 4px)`), `left: 0`, largura `max(100%, 320px)` limitada a `calc(100vw - 32px)`; a área das
  linhas tem `max-height: 280px` e rola por dentro. Sem véu sobre o contêiner.
- Sem atalhos 1–9, 0, - (nem a coluna `kbd` das linhas): o `shortcuts` é vazio no compacto, como no `inline`.
- Sem busca, o grupo principal (Despesas na saída, Receitas na entrada) vem aberto como hoje; os outros grupos
  aparecem como uma linha de título com a contagem e ▸ ("Receitas ▸ 4", "Suas contas ▸ 3"), que abre e fecha o grupo
  (clique ou ↵ com ela marcada). Com busca, a busca acha em todos os grupos, como hoje.
- Teclado como hoje: ↑/↓ andam, ↵ escolhe, Esc fecha a lista **sem** fechar o diálogo (o `stopPropagation` de hoje); o
  foco volta ao campo. Clique fora da lista fecha.
- Escolher emite `valueChange` e fecha; criar categoria ou subcategoria pelo rodapé continua.
- Com `touch`, as linhas têm `min-height: 44px` e a lista ocupa a largura do campo.
- O modo de hoje e o `inline`: as specs que já existem (`transaction-drawer.spec.ts`, `review-page.spec.ts`) passam sem
  mudança.

Jornada: `tools/e2e/regra.e2e.mjs` continua verde (escolher categoria no diálogo) e o axe
(`acessibilidade.e2e.mjs`) sem achado novo.

### Decidido
- **Um input no componente compartilhado**, não um componente novo: a lista, a busca e o criar são os mesmos; o
  compacto muda só onde a lista aparece, os atalhos e os grupos recolhidos. Por quê: a #345 pede o mesmo padrão nos
  dois lugares, e duplicar o seletor dividiria a busca.
- **Grupos recolhidos sempre que não são o principal**, e não só "quando a regra só aceita despesa": o editor já manda
  `direction` OUT para regra de saída ou sem sentido e IN para entrada; recolher os outros grupos vale para os dois e
  não esconde nada (a busca e o ▸ chegam lá).
- **A largura mínima de 320px**: no ENTÃO, o campo de categoria divide a linha com o Nome (etapa 3); sem o mínimo, a
  lista ficaria estreita demais para "Suas contas (transferência)".
- Referência visual: `RegraVarA` e `RegraVarACelular` com o estado "categoria aberta".

### Parar se
- Fazer a lista ancorada exigir mudar o `.pop` do modo de hoje ou o `.drop` do `inline` (o painel da transação ou a
  revisão mudariam).
- O diálogo cortar a lista (o `overflow` do corpo do diálogo) de um jeito que só se resolve mudando o diálogo além do
  que a etapa 3 prevê.
- O axe acusar achado novo que peça decisão de token ou de vocabulário.

### Pronto quando
- `cd front && npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde (regra e acessibilidade).
- `node tools/verificar.mjs` verde.
- Prints da demonstração (skill `comprovar-pr`) em 1440×900 e 390×844 do diálogo de regra com a categoria aberta, e um
  do painel da transação com o seletor aberto, igual ao da `main`.

### Handoff

- **Feito:** `category-picker` ganhou `compact` e `touch`: no compacto a lista abre ancorada ao host (`.pop.compact`,
  `max(100%, 320px)`, rolagem de 280px por dentro, véu transparente só para o clique fora), sem o `/`, sem atalhos, com
  Receitas e Suas contas recolhidas (linha `.row.group` com ▸/▾ e a contagem; o grupo com a escolha já nasce aberto) e o
  foco de volta ao campo ao escolher ou no Esc. O `rule-editor` usa `compact` e `[touch]`. Specs novas no
  `category-picker.spec.ts` (o arquivo já existia, com as das setas) e a de que o modo de hoje não mudou.
- **Pendente:** os prints (1440×900 e 390×844) do diálogo com a categoria aberta saem no PR final, com os das etapas 2 e 3 → resolvida (PR final da entrega).
- **Verificado:** `npm test` (446+), `lint`, `format:check`, `tools/e2e/rodar.mjs` (29 jornadas) e `verificar.mjs` verdes; as specs de
  `rule-editor`/`rule-dialog` e a `regra.e2e.mjs` passam sem edição.
- **Decisões:** o grupo que contém a categoria escolhida abre sozinho (senão a escolha ficaria escondida) → resolvida aqui.
- A dica da busca no compacto passa a "↑↓ ↵" (sem as setas ← →, que ali só valem nas mães) → resolvida aqui.
- **Pegadinhas:** o `.pop` do modo de hoje não mudou (as regras novas são todas `.pop.compact`); o ↑↓ também anda pelas
  linhas de grupo, e o ↵ nelas abre/fecha.
- **Pendências descobertas:** nenhuma.

## 2. Favorecido com busca e os mais usados

**Revisar:** não — o usuário escolheu deixar as três etapas entrarem pelos portões e ver tudo no PR final.

### Objetivo
Na condição "favorecido é" (o cadastrado), o `<select>` nativo com a lista inteira vira um campo com busca, no mesmo
padrão do seletor de categoria compacto: os mais usados em cima, com quantas transações cada um tem, e o resto de A a Z.

### Onde mexe
- `front/src/app/rule/payee-picker.ts`, `.html`, `.css` e `.spec.ts` (novos): o componente `app-payee-picker`.
- `front/src/app/rule/rule-editor.ts`: `PayeeOption` ganha `count: number` (o `transactionCount` do `PayeeEntry`) e
  `alias: string | null` (o outro nome: o `name` quando o mostrado é o apelido); `payeeOptionsOf` preenche os dois.
- `front/src/app/rule/rule-editor.html`: o `<select aria-label="Favorecido cadastrado">` sai; entra o
  `<app-payee-picker>` com `[options]="payees()"`, `[value]="f.payeeId"`, `[touch]="touch()"` e
  `(valueChange)="patch({ payeeId: $event })"`.
- `front/src/app/rule/rule-editor.spec.ts`, `rule-dialog.spec.ts`, `rules-page.spec.ts` e
  `front/src/app/learned/learned-page.spec.ts`: onde escolhiam o favorecido pelo `<select>`.
- `tools/e2e/regra.e2e.mjs` e `acessibilidade.e2e.mjs`: se escolhiam o favorecido pelo `<select>`.

Não mexe: o back, o contrato, o `RuleForm` (`payeeOp`, `payeeId`), o `<select>` do operador ("é o cadastrado",
"nome contém"…), que continua nesta etapa.

### Comportamentos
Specs (Vitest) do `app-payee-picker`:
- Fechado: um botão com o nome escolhido em negrito e ▾, ou "escolha…" sem escolha, `aria-haspopup="listbox"` e
  `aria-expanded`.
- Aberto: a busca no topo, com o foco; sem texto, a seção "Mais usados" com até **5** favorecidos de `count > 0`, do
  maior para o menor (empate: A a Z), cada um com "N transações" ("1 transação" no singular), e depois a seção "Todos,
  de A a Z" com **todos** (os mais usados também), em ordem alfabética pt-BR (`localeCompare` com `'pt-BR'`).
- Com texto: uma lista só, dos que têm o texto no nome ou no `alias` (sem acento e sem caixa, pelo `normalize` de
  `rule-form.ts`), ordenada por `count` decrescente e depois A a Z; nenhum → "Nenhum favorecido.".
- O escolhido aparece marcado (✓ e `aria-selected`).
- ↑/↓ andam pelas linhas escolhíveis, ↵ escolhe, Esc fecha a lista sem fechar o diálogo (`stopPropagation`) e devolve o
  foco ao botão; clique fora fecha; escolher emite `valueChange` com o id e fecha.
- A lista é ancorada como a da categoria compacta (etapa 1): abaixo do campo, largura `max(100%, 280px)` limitada a
  `calc(100vw - 32px)`, `max-height: 300px` com rolagem por dentro; com `touch`, linhas de 44px.
- No `rule-editor`: escolher pela lista muda o `payeeId` do rascunho, e a frase do topo e a prévia acompanham (como
  hoje com o `<select>`).

Jornadas: `regra.e2e.mjs` e `acessibilidade.e2e.mjs` verdes, axe sem achado novo.

### Decidido
- **A contagem é o `transactionCount` que o `GET /api/payees` já devolve** (`PayeeController.PayeeEntry`); a decisão do
  usuário foi "contagem no back", e ela já existe: nada muda no back.
- **Cinco mais usados**, e eles aparecem de novo em "Todos": quem procura pela ordem alfabética acha todo mundo no
  lugar esperado.
- **Sem criar favorecido** pelo card: fora do escopo (o "é o desta transação" já cadastra na hora, ADR-0038).
- **Componente em `rule/`**, não em `shared/`: só o card o usa.
- Referência visual: `RegraVarA` e `RegraVarACelular` com o estado "favorecido aberto".

### Parar se
- Algum lugar que hospeda o card (Regras, O que o Cofre aprendeu, diálogo) não tiver o `PayeeEntry` com o
  `transactionCount` à mão e precisar de outra chamada à API.
- Os favorecidos da demonstração não tiverem `transactionCount` (todos zero), o que deixaria "Mais usados" vazio nos
  prints: a sessão para e pergunta se a demonstração muda.

### Pronto quando
- `cd front && npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde.
- `node tools/verificar.mjs` verde.
- Prints da demonstração em 1440×900 e 390×844 do diálogo de regra com o favorecido aberto, sem texto e com uma busca.

### Handoff

- **Feito:** `app-payee-picker` (`rule/payee-picker.*`): botão com o nome em negrito ou "escolha…", lista ancorada
  (`max(100%, 280px)`, 300px de rolagem, 44px no `touch`) com busca por nome e apelido (`normalize`), "Mais usados"
  (até 5 de `count > 0`) e "Todos, de A a Z"; ↑/↓/↵/Esc (Esc com `stopPropagation`) e clique fora. `PayeeOption` ganhou
  `count` e `alias`; o `<select>` do favorecido saiu do `rule-editor`. O `<select>` do operador ficou.
- **Verificado:** `npm test` (463), `lint`, `format:check`, `tools/e2e/rodar.mjs` (29 jornadas, axe sem achado novo) e `verificar.mjs` verdes; `payee-picker.spec.ts` e uma spec nova no
  `rule-editor.spec.ts`. As jornadas `regra` e `acessibilidade` foram ajustadas para o campo novo.
- **Pendente:** os prints do favorecido aberto, sem texto e com busca (1440×900 e 390×844) saem no PR final → resolvida (PR final da entrega).
- **Decisões:** na busca, a dica à direita mostra o apelido (nome do banco) quando é ele que casou, senão a contagem → resolvida aqui.
- **Pegadinhas:** o `mousedown` das linhas é `preventDefault` para a busca não perder o foco antes do clique.
- **Pendências descobertas:** nenhuma.

## 3. O card em seções, o título e os meios

**Revisar:** não — o usuário escolheu deixar as três etapas entrarem pelos portões e ver tudo no PR final.

### Objetivo
O card deixa de ter campos soltos com rótulos pequenos à esquerda: QUANDO e ENTÃO viram duas seções com cabeçalho,
cada condição com o rótulo acima do campo, a prévia como rodapé do QUANDO, os meios no estilo do app (seis à vista e
"mais 5…"), e o diálogo passa a se chamar "Definir uma regra" (#338).

### Onde mexe
- `front/src/app/rule/rule-editor.html` e `rule-editor.css`: o novo desenho (abaixo). O `rule-editor.ts` só no que o
  desenho pede (meios comuns e raros, o "mais", as condições rápidas do estado vazio).
- `front/src/app/rule/rule-form.ts`: `FORM_CHANNELS` passa à ordem Pix, Débito, Crédito, Boleto, TED, Tarifa,
  Rendimento, Saque, Depósito, Estorno, Outro, e ganha `COMMON_CHANNELS` (os seis primeiros).
- `front/src/app/rule/rule-dialog.html` e `rule-dialog.css`: o título, a origem num bloco rebaixado, os espaços.
- As specs `rule-editor.spec.ts`, `rule-dialog.spec.ts`, `rule-form.spec.ts`, `rules-page.spec.ts`,
  `learned-page.spec.ts`: o que muda de seletor e de texto.
- `tools/e2e/regra.e2e.mjs` e `acessibilidade.e2e.mjs`: o que muda de seletor e de texto.

Não mexe: a validação e o rascunho (`ruleOf`, `RuleForm`, `RuleDraftChange`), a prévia (o que ela calcula e diz), o
teclado do diálogo, a lista de regras (`rule-list.*`) além de hospedar o card, o back.

### Comportamentos
Specs (Vitest), nos dois modos salvo onde dito:
- **Seção QUANDO**: um `<section aria-label="Quando">` com borda, cabeçalho "Quando" (o `section-title` no
  `--accent`) e, à direita, "+ Condição ▾" (o menu de hoje). Cada condição em uso é um bloco com o rótulo acima
  ("Favorecido", "Meio"…) e o × na mesma linha do rótulo, à direita; os controles embaixo. Blocos separados por uma
  linha (`--line`).
- **× só em condição com valor** (`isUsed`): a condição acrescentada e ainda vazia (o "+ Condição" sem escolher nada)
  mostra o rótulo e os controles, sem ×; ela não entra na regra (como hoje) e some ao reabrir o card.
- **Estado vazio**: enquanto nenhuma condição além do Sentido estiver em uso ou acrescentada (a regra nova de
  Regras já nasce com "Sentido: saída", `emptyForm`), a seção mostra, depois dos blocos que existem, "Comece por uma
  condição:" (ou "Vale para qualquer transação. Comece por uma condição:" quando não há bloco nenhum) e botões
  "+ Favorecido", "+ Descrição", "+ Meio", "+ Valor" e "+ Mais…" (este abre o menu de "+ Condição"); cada botão faz o
  que o item do menu faz. Com qualquer outra condição, a linha some e fica o "+ Condição ▾" do cabeçalho.
- **Prévia** como rodapé da seção QUANDO, num fundo rebaixado (`--surface-sunk`), com tudo o que ela mostra hoje
  (contagem, linhas, "Tira de", "Regras acima…", "Pôr acima", aplicar às classificadas, as escolhidas à mão). A frase
  ("Quando … → …") fica acima da seção, como hoje.
- **Seção ENTÃO**: `<section aria-label="Então">` com cabeçalho "Então" (no `--ok`); Categoria e Nome lado a lado
  (duas colunas iguais; uma coluna com `touch` ou com o card mais estreito que 480px), rótulo acima de cada um; "Fora
  da rotina" no estilo `.toggle extra` do app (o "Marca como fora da rotina" vira "Fora da rotina"); "Ligada", só no
  autônomo, ao lado. O "Tirar" da categoria continua.
- **Meios**: os seis comuns sempre à vista; os outros cinco atrás de "mais 5…", que vira "menos" quando aberto; um meio
  raro já marcado aparece sempre, mesmo fechado. Cada meio é um botão com `aria-pressed`; ligado: fundo
  `--accent-soft`, borda `--accent-line-strong`, texto `--accent`, peso 600; desligado: borda `--line-control`, texto
  `--ink-soft`; altura 30px (44px com `touch`). Sai o estilo de hoje (`.kind`).
- **Título do diálogo**: "Definir uma regra" ao criar; "Regra de <favorecido>" ao editar, com o nome que a origem já
  mostra (`reported()`). O botão segue "Criar regra" / "Salvar regra".
- **Origem no diálogo**: os mesmos dados de hoje (data, meio, favorecido, valor; "Do banco" com descrição e conta) num
  bloco com fundo `--surface-sunk`.
- **Celular** (`touch`): alvos de 44px, as seções com o mesmo desenho, uma coluna no ENTÃO; Salvar e Cancelar fixos
  embaixo, como hoje.
- Tudo o que as specs de hoje afirmam de comportamento (validar, prévia, "Pôr acima", adotar, Ctrl+↵, Esc, foco na
  primeira condição, foco de volta ao fechar) continua afirmado.

Jornadas: `regra.e2e.mjs` e `acessibilidade.e2e.mjs` verdes; axe sem achado novo em Regras e no diálogo.

### Decidido
- **Variação A** (seções com cabeçalho), escolhida pelo usuário entre A, B (frase com fichas) e C (prévia ao lado).
  Referência visual: `RegraVarA` e `RegraVarACelular`, estados vazio e com condições.
- **Título "Definir uma regra" / "Regra de <favorecido>"** (#338): segue a prancheta e o botão da revisão que abre o
  diálogo ("Definir uma regra… R"). A decisão vale também para a #338, fechada pelo PR final.
- **Meios: seis à vista e "mais 5…"** (#338): o usuário pediu os seis da prancheta com um "mais", no estilo do app e não
  os chips pretos de hoje (`.chips button.on`), que ele achou crus. Nada que a regra aceita some.
- **O mesmo desenho nas listas** (Regras, O que o Cofre aprendeu): o card é um componente só (ADR-0038); a linha
  expandida ganha as seções também.
- **"Fora da rotina"** sem o "Marca como": é o vocabulário do ADR-0027 e o rótulo da prancheta.
- **A prancheta já está atualizada**: as variações e a escolha ficaram no canvas no preparar; esta etapa não mexe no
  artifact.

### Parar se
- O desenho pedir mudar a validação, o rascunho ou a prévia (o que ela calcula), ou o teclado do ADR-0038.
- A linha expandida em Regras ou em O que o Cofre aprendeu ficar quebrada com as seções e o conserto pedir mudar a lista
  (`rule-list.*`, `learned-page.*`) além de espaço e largura.
- O axe acusar achado novo que peça decisão de token (por exemplo, o contraste do `--accent` no `section-title` sobre
  `--field`).
- Os prints ficarem diferentes do `RegraVarA` num ponto que o texto deste contrato não decide.

### Pronto quando
- `cd front && npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde (regra e acessibilidade, axe sem achado novo).
- `node tools/verificar.mjs` verde.
- Prints da demonstração (skill `comprovar-pr`) em 1440×900 e 390×844: o card vazio (Regras › + Nova regra, na lista),
  o diálogo com condições e a prévia, com o favorecido aberto e com a categoria aberta; e a linha expandida em Regras.

### Handoff

- **Feito:** o `rule-editor` em duas seções (`<section aria-label="Quando">` e `"Então"`) com cabeçalho; cada condição
  é um bloco com o rótulo acima e o × na linha do rótulo (só com valor); "+ Condição ▾" no cabeçalho do QUANDO; estado
  vazio com "Comece por uma condição:" e os atalhos (+ Favorecido, Descrição, Meio, Valor, Mais…); a prévia virou o
  rodapé (`--surface-sunk`) do QUANDO; ENTÃO com Categoria e Nome lado a lado (uma coluna no `touch` e com o card abaixo de 480px, por container query)
  e "Fora da rotina"/"Ligada" no estilo `.toggle`. Meios: `COMMON_CHANNELS` (Pix, Débito, Crédito, Boleto, TED, Tarifa)
  à vista e "mais 5…"/"menos"; raro marcado aparece sempre; botões `.chip` com `aria-pressed`. Diálogo: "Definir uma
  regra" / "Regra de <favorecido>" e a origem em bloco `--surface-sunk`.
- **Verificado:** `npm test` (468), `lint`, `format:check`, `tools/e2e/rodar.mjs` (29 jornadas, axe sem achado novo) e `verificar.mjs` verdes. As specs de `rules-page`, `learned-page` e `rule-form` e as jornadas `regra`/`acessibilidade` não precisaram mudar (`.cond`, `.cond-name` e o texto "Nova regra" seguem).
- **Pendente:** os prints (1440×900 e 390×844) do card vazio, com condições e prévia, favorecido e categoria abertos, e
  a linha expandida em Regras saem no PR final com os das etapas 1 e 2 → resolvida (PR final da entrega).
- **Decisões:** a condição esvaziada pela edição fica na tela sem ×, como o contrato manda (some ao reabrir o card);
  antes só o × a tirava → resolvida aqui. O "+ Mais…" do estado vazio abre o menu do cabeçalho → resolvida aqui.
- O ENTÃO vai a uma coluna com `touch` ou com o card abaixo de 480px (container query no `.editor`) → resolvida aqui.
- Editando uma regra cujo favorecido não tem nome nem descrição, o título é "Regra desta transação" (senão sairia "Regra de sem nome"); o `rule-dialog.ts` ganhou o `named` por isso → resolvida aqui.
- **Pegadinhas:** as classes `.cond`/`.cond-name`/`.conds` foram mantidas (specs e jornadas as usam); o foco inicial
  pula o × (`button:not(.x-btn)`).
- **Pendências descobertas:** nenhuma.
