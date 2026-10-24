# Revisão e classificação previsível

Issue: [#262](https://github.com/Arthur-Luciani/financas/issues/262). Decisões:
[ADR-0033](../adr/0033-classificacao-previsivel.md). Desenho aprovado: canvas "Cofre — App", prancheta
**Revisar (#262)**, com a nota "Decidido (#262)" ao lado.

A revisão passa a escolher a categoria num passo só (palpite e busca), mostra o efeito do "Lembrar" antes
da escolha, lembra só a categoria, mostra o mês inteiro (a revisar e revisadas) e deixa mudar uma decisão
sem sair dela. No caminho, o "favorecido genérico" sai e mudar o cadastro deixa de reclassificar o que já
está classificado.

**Fora do escopo:** o celular; o componente de regras da sidebar (fica para depois); as heurísticas que
não são o genérico (#258); apontar favorecidos que talvez precisem de regra (#260).

## Como usar

Cada etapa é um PR e diz de qual issue é e como começar a sessão. As etapas com issue própria fecham a
issue delas (`Closes #N`) e citam a #262 (`Refs #262`); as etapas da #262 citam a #262, e a última a fecha.
Ao mergear, marque a etapa no checklist da #262 e preencha o Handoff aqui, no mesmo PR.

| # | Etapa | Issue | Depende de | Começar com |
|---|---|---|---|---|
| 1 | [Fora da rotina com Lembrar](#1-fora-da-rotina-com-lembrar) | [#261](https://github.com/Arthur-Luciani/financas/issues/261) | — | `/curta 261` |
| 2 | [A escolha num passo só](#2-a-escolha-num-passo-só) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | — | `/longa 262 2 docs/plan/revisao.md` |
| 3 | [Sem favorecido genérico](#3-sem-favorecido-genérico) | [#257](https://github.com/Arthur-Luciani/financas/issues/257) | — | `/longa 257 3 docs/plan/revisao.md` |
| 4 | [O nome é da transação e o Lembrar só lembra a categoria](#4-o-nome-é-da-transação-e-o-lembrar-só-lembra-a-categoria) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 1, 3 | `/longa 262 4 docs/plan/revisao.md` |
| 5 | [O cadastro não reclassifica o já classificado: o modelo](#5-o-cadastro-não-reclassifica-o-já-classificado-o-modelo) | [#259](https://github.com/Arthur-Luciani/financas/issues/259) | — | `/longa 259 5 docs/plan/revisao.md` |
| 6 | [O cadastro não reclassifica o já classificado: a prévia na sidebar](#6-o-cadastro-não-reclassifica-o-já-classificado-a-prévia-na-sidebar) | [#259](https://github.com/Arthur-Luciani/financas/issues/259) | 5 | `/longa 259 6 docs/plan/revisao.md` |
| 7 | ["Ao escolher": o efeito antes do clique](#7-ao-escolher-o-efeito-antes-do-clique) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 4 | `/longa 262 7 docs/plan/revisao.md` |
| 8 | [Marca de revisão e a lista do mês em dois blocos](#8-marca-de-revisão-e-a-lista-do-mês-em-dois-blocos) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 4 | `/longa 262 8 docs/plan/revisao.md` |
| 9 | [Mudar uma revisada na própria revisão](#9-mudar-uma-revisada-na-própria-revisão) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 5, 8 | `/longa 262 9 docs/plan/revisao.md` |
| 10 | [Palpite](#10-palpite) | [#262](https://github.com/Arthur-Luciani/financas/issues/262) | 2 | `/longa 262 10 docs/plan/revisao.md` |

```mermaid
flowchart LR
    E1[1 · #261] --> E4
    E3[3 · #257] --> E4[4 · nome e Lembrar]
    E2[2 · escolha] --> E10[10 · palpite]
    E4 --> E7[7 · Ao escolher]
    E4 --> E8[8 · marca e lista]
    E5[5 · #259 modelo] --> E6[6 · #259 sidebar]
    E5 --> E9[9 · mudar revisada]
    E8 --> E9
```

As etapas 1, 2, 3 e 5 não dependem de nada e podem andar em qualquer ordem (a 1 serve à madrugada).

## O que muda, por área

Levantamento no código de 2026-10-23 (v1.8.0). Cada linha diz o que muda e em que etapa. A sessão da
etapa confere se o arquivo ainda existe e se a lista está completa.

### Banco (migrações em `back/src/main/resources/db/cofre/`, depois da `V6__leituras.sql`)

| Migração | O que grava | Etapa |
|---|---|---|
| Datas da regra e do favorecido | quando cada regra e cada favorecido foram criados e mudados (`rule`, `payee`) | 5 |
| Marca de revisão | o lote da revisão que tirou cada transação da fila (onde mora: decisão da etapa 8, abaixo) | 8 |

O favorecido genérico não está gravado (é derivado da lista fixa), então a etapa 3 não tem migração.

### Domínio

| O quê | Onde | O que muda | Etapa |
|---|---|---|---|
| Favorecido genérico | `classification.domain.payee.Payee` (`isGeneric`, a recusa da categoria padrão), `CounterpartyNames` (`GENERIC`, `isGeneric`), `classifier.Classifier.onlyIdentifiesGeneric` | sai | 3 |
| Recorrentes e sugestões | `insights.domain.recurring.RecurringCandidate` (o parâmetro `generic`), `classification.domain.suggestion.RuleSuggestions` (os filtros de genérico) | deixam de olhar o genérico; o filtro de pessoa fica (#258) | 3 |
| Reaplicação | `ledger.domain.transaction.Transaction` (`unclassify`, `release`), `Classifier` | a regra apagada ou mudada não devolve à fila nem reclassifica o que já está classificado | 5 |
| Regra e favorecido com datas | `classification.domain.rule.Rule`, `Payee` | criados e mudados em | 5 |
| Palpite | novo, em `classification.domain` (ao lado de `suggestion`) | o ranking de até 3 palpites com o motivo, Java puro, em TDD | 10 |

### Aplicação e API (back)

| O quê | Onde | O que muda | Etapa |
|---|---|---|---|
| A correção | `classification.application.correction.CorrectTransactionUseCase` | escopo de favorecido aceita fora da rotina só para esta (1); deixa de gravar o apelido e de apagar o título (4); "aplicar também" às já classificadas (5) | 1, 4, 5 |
| A fila | `classification.application.review.ReviewUseCase` | `remembersByDefault` sai (o Lembrar começa sempre em "Sempre para") (4); pendentes iguais de todos os meses no item (7); as revisadas do mês e a marca na decisão (8); a edição de uma decisão (9); os palpites no item (10) | 4, 7, 8, 9, 10 |
| A reaplicação | `classification.application.Reclassifier` (`reapply`), `ClassifyOnBatchClose` | reaplica só nas pendentes; ver a pegadinha do desfazer na etapa 5 | 5 |
| A prévia | `classification.domain.preview.RulePreview`, `application.rule.PreviewReport`, `EditRulesUseCase` | separa pendentes de já classificadas | 5 |
| Leituras do genérico | `GetResolutionUseCase`, `ListPayeesUseCase`, `GetRecurringUseCase`, `PayeeController`, `EditRulesUseCase`, `boot.application.migration.MigrateFromV0UseCase` | deixam de usar ou expor o genérico | 3 |
| Endpoints da revisão | `classification.web.correction.CorrectionController`: `GET /api/review` (`ReviewItem`), `POST /api/review/{id}` (`ReviewResponse`) | `ReviewItem` ganha as pendentes iguais (7), a lista passa a trazer as revisadas com o como (8), os palpites (10); nasce o pedido de edição de uma decisão, com prévia (9) | 7, 8, 9, 10 |
| Demonstração | `boot.application.demo.SeedDemoUseCase` | usa a revisão; conferir a cada etapa que muda a API | 4, 8 |

### Front (`front/src/app/`)

| O quê | Onde | O que muda | Etapa |
|---|---|---|---|
| A tela da revisão | `review/review-page.ts`, `.html`, `.css` | a grade, o 2º passo e os atalhos fixos saem e entra o seletor com busca (2); nome da transação, Lembrar "Só esta / Sempre para", favorecido embaixo, "Definir uma regra…" (4); "Ao escolher" e "sai junto" (7); a lista em dois blocos e a navegação livre (8); o cartão de edição (9); o palpite (10) | 2, 4, 7, 8, 9, 10 |
| O seletor de categoria | `transaction/category-picker.ts`, `.html` | **já tem** busca pelo caminho ("Hobbies › "), criar categoria e subcategoria e foi feito para a sidebar e a revisão; a etapa 2 o usa na revisão aberto no cartão, sem os atalhos `1`–`9`. Na sidebar ele continua igual | 2 |
| Atalhos pela ordem de Categorias | `ledger/accounts.ts` (`CATEGORY_KEYS`, `pickerGroups`), `category/categories-page.html` ("A ordem das despesas define os atalhos 1–9 da revisão") | a revisão deixa de usar; a dica de Categorias passa a falar só da sidebar | 2 |
| O aviso depois de decidir | `transaction/learned.ts` (`reviewNotice`) | o texto do Lembrar só da categoria, sem "o favorecido passa a ter este nome" | 4 |
| Sugestão de junção | `review/join.ts` | continua; conferir o lugar no cartão novo | 2 |
| O genérico na tela | `transaction/correction.ts` (`savesOnlyThis`), `transaction-drawer.ts`/`.html`, `learned/learned-page.ts`, `learned/learned.ts`, `rule/rule-editor.ts`, `shared/ui/tag.ts` (comentário), `shared/ui/components-page.ts` | a etiqueta "Nome genérico" e o caso especial saem | 3 |
| A prévia na sidebar | `transaction/transaction-drawer.ts`/`.html` (`adopt`, aba de prévia), `transaction/correction.ts` (`effectText`) | as já classificadas que mudariam, à parte, com "Aplicar também" | 6 |
| Desde quando a regra vale | `rule/rule-list.html`, `rules-page`, `learned/learned-page.html` | mostra as datas | 6 |
| API do front | `api/classification-api.ts`, `api/types.ts`, `api/schema.d.ts` (gerado) | acompanha cada mudança de endpoint | 3, 5, 7, 8, 9, 10 |

### Contrato

`contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados (veja os Comandos no `CLAUDE.md`)
em toda etapa que muda uma view: 3 (campos do genérico), 5 (prévia), 7, 8, 9 e 10 (revisão). Record de
entrada novo (a edição da etapa 9) leva `@Nullable` em todo componente não primitivo.

### Testes

| Tipo | Onde | Etapa |
|---|---|---|
| Fluxo da revisão | `classification/web/ClassificationFlowTest` (e um teste de fluxo novo da revisão, se ficar grande) | 1, 4, 7, 8, 9, 10 |
| Fluxo das regras e recorrentes | `RuleFlowTest`, `RecurringFlowTest`, `MigrateFromV0FlowTest` | 3, 5 |
| Domínio | `PayeeTest`, `CounterpartyNamesTest`, `ClassifierTest`, `RuleSuggestionsTest`, `RecurringCandidateTest`; o teste novo do palpite | 3, 10 |
| Propriedades (jqwik) | `UndoPropertyTest`, `ClassificationPropertyTest` (desfazer, idempotência, reaplicação) | 3, 5 |
| Front (Vitest) | `review-page.spec.ts` (não existe: nasce na etapa 2), `correction.spec.ts`, `transaction-drawer.spec.ts`, `learned-page.spec.ts`, `learned.spec.ts` | 2, 3, 4, 6 a 10 |
| Ponta a ponta | `tools/e2e/revisar.e2e.mjs`, `regra.e2e.mjs`, `acessibilidade.e2e.mjs` | 2, 4, 6, 8, 9, 10 |
| API | `NullableDaApiTest`, `OpenApiContratoTest` | 3, 5, 7 a 10 |

### Docs e ADRs

| O quê | Etapa |
|---|---|
| ADR-0002 e ADR-0008 → "substituido-em-parte" pelo ADR-0033 (genérico) | 3 |
| ADR-0008, item 5 (nome que vira apelido) cita o ADR-0033 | 4 |
| ADR-0012 e ADR-0017 → "substituido-em-parte" pelo ADR-0033 (reaplicação) | 5 |
| ADR-0033 → "aceito" | 10 |
| `docs/dominio.md`: seção 4 (Classificação: genérico, Lembrar, reaplicação, marca), seção 8 (a vida de uma transação), seção 9 (as tabelas novas) | 3, 4, 5, 8 |
| Cofre — Fundamentos: Vocabulário (sem "Nome genérico", "Lembrar a categoria") e Comportamentos › Revisar (a lista do mês, sem os atalhos `1`–`9`) | 3, 4, 8 |

## 1. Fora da rotina com Lembrar

Issue [#261](https://github.com/Arthur-Luciani/financas/issues/261) (`bug`).

- **Escopo:** na revisão, Fora da rotina com "Lembrar para o favorecido" grava a categoria padrão e marca
  só esta transação como fora da rotina, no mesmo lote, em vez de dar erro. Back (`CorrectTransactionUseCase`,
  escopo de favorecido) e o aviso.
- **Fora:** o resto do Lembrar (etapa 4).
- **Pronto quando:** o da #261.

### Handoff

- **Feito:** `CorrectTransactionUseCase`, caso `PAYEE`, aceita `extraordinary: true`: grava a conta padrão
  do favorecido e marca esta como `MANUAL` na conta padrão, fora da rotina; as pendentes iguais saem da
  fila pelo favorecido, sem a marca. O resumo do lote termina em "· esta fora da rotina". O aviso da
  revisão (`reviewNotice`) ganhou `extraordinary` e diz "Fora da rotina só esta." no `PAYEE`. Teste de
  fluxo em `ReviewFlowTest`; a recusa saiu do `CorrectionFlowTest`.
- **Decisões:** a sidebar não manda `PAYEE` com `extraordinary` (o "Sempre para" sem condição recusa o
  fora da rotina na própria tela), então a mudança só alcança a revisão. Sem conta pedida nem padrão, a
  recusa é a do `ONLY_THIS` ("Escolha a categoria para marcar como fora da rotina").
- **Pegadinha:** a etapa 4 muda o Lembrar para "Só esta / Sempre para"; o fora da rotina com "Sempre
  para" continua só desta (manual), e o aviso precisa continuar dizendo isso.
- **Pendências:** o aviso de "lembrar pelo valor" não dizia "ficam fora da rotina" → resolvida aqui
  (#264, `reviewNotice`); o aviso da revisão colava o detalhe no título, sem espaço → resolvida aqui (#266,
  `review-page.css`).

## 2. A escolha num passo só

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 2 da proposta. Só front.

- **Escopo:** na revisão, a grade de categorias, o 2º passo e os atalhos fixos `1`–`9` dão lugar a um campo
  de busca que acha categoria e subcategoria pelo caminho inteiro ("farm" → Saúde › Farmácia), com as
  recentes quando vazio, setas e `↵`, e "Criar …" quando não acha. Receitas e Suas contas entram na busca.
  O ponto de partida é o `transaction/category-picker`, que já tem a busca pelo caminho e a criação: a
  revisão o usa aberto no cartão, sem os atalhos fixos. A sidebar continua com ele como está (com os
  atalhos). A dica de Categorias ("A ordem das despesas define os atalhos 1–9 da revisão") muda.
- **Fora:** o palpite (etapa 10); o Lembrar e o efeito (etapas 4 e 7).
- **Pronto quando:** escolher uma subcategoria é um gesto só (teste do front); criar categoria e
  subcategoria pela busca continua funcionando; a jornada da revisão em `tools/e2e/` atualizada, com axe sem
  violações; prints no PR.

### Handoff

- **Feito:** a revisão usa o `category-picker` aberto no cartão (`inline`): a busca acha pelo caminho
  inteiro ("farm" e "sau farm" → Saúde › Farmácia; `transaction/category-search.ts`, puro, com teste), as setas
  marcam a linha e o `↵` a escolhe; vazia, a lista mostra as categorias na ordem de Categorias, com as
  subcategorias do grupo principal já abertas (um clique escolhe). Saíram a grade, o 2º passo, os atalhos
  `1`–`9` e o `N` da revisão; `/` põe o foco na busca, e `E`, `L`, `T`, `Z` e `Esc` continuam fora dela.
  Criar pela busca: "Criar categoria “X”" e, quando o texto começa por uma mãe ("Lazer Natação", "Lazer ›
  Natação"), "Criar “Natação” em Lazer" vem antes dele. A dica de Categorias fala só da sidebar. Testes:
  `category-search.spec.ts` e `review-page.spec.ts` (novo); jornada `revisar.e2e.mjs` pela busca.
- **Decisões:** sem recentes na busca vazia (decidido na sessão: a árvore na ordem de Categorias basta). A
  busca não fica sempre focada, senão as letras dos atalhos virariam texto; o fluxo rápido é `/ farm ↵`. A
  sidebar ganhou junto a busca pelo caminho, as setas e o criar na mãe digitada (o mesmo componente); os
  atalhos dela continuam. O `AccountStore.create` põe a conta criada na lista na hora, para quem cria já
  escolher com ela (antes esperava a recarga).
- **Pegadinhas:** o seletor recebe `disabled` (a revisão gravando): sem ele, criar durante uma gravação
  criava a categoria e a escolha se perdia no `busy`. No `inline`, a linha marcada só aparece com o foco
  no seletor. A etapa 10 põe o palpite (`↵`, `1`, `2`) acima da busca: o `↵` da busca continua valendo só
  com o foco nela.
- **Pendências:** o teste de Categorias respondia a criação sem a conta → resolvida aqui
  (`categories-page.spec.ts`); a corrida entre recargas do `AccountStore` (uma recarga antiga pode
  sobrescrever a lista) → descartada (já existia, e a inserção imediata só melhora o caso).

## 3. Sem favorecido genérico

Issue [#257](https://github.com/Arthur-Luciani/financas/issues/257). ADR-0033, item 1.

- **Escopo:** o da #257: o conceito sai do domínio, da aplicação, das views, do front e das docs vivas.
- **Fora:** a heurística de pessoa e as outras (#258).
- **Pronto quando:** o da #257. No mesmo PR, o ADR-0002 e o ADR-0008 ganham "substituido-em-parte" pelo
  ADR-0033 (a parte do genérico), com a nota no Status e o índice atualizado.

### Handoff

- **Feito:** saíram `Payee.isGeneric` e a recusa da conta padrão (absorver um nome de intermediário não
  derruba mais a conta), `CounterpartyNames.GENERIC`/`isGeneric`, `Classifier.onlyIdentifiesGeneric` e
  `Rule.Conditions.onlyIdentifiesPayee` (só ele usava), a recusa em `EditRulesUseCase.check`, os filtros de
  `RuleSuggestions` (o de "sou eu" fica), o parâmetro `generic`/`namedByRule` de `RecurringCandidate.of`, o
  genérico de `ReviewUseCase.remembersByDefault` (só a pessoa decide), `genericPayee` da resolução e `generic`
  de `PayeeView`/`PayeeEntry` (contrato e `schema.d.ts` regenerados). Front: a etiqueta "Nome genérico", o
  select desabilitado e "Cada transação decide" em O que o Cofre aprendeu, o " (nome genérico)" do editor de
  regra e o `savesOnlyThis` da sidebar; o aviso "só desta vez" da revisão fala só da pessoa
  (`PERSON_ONLY_THIS`). Testes: `PayeeTest`, `ClassifierTest`, `RuleSuggestionsTest`,
  `RecurringCandidateTest` (o intermediário como qualquer favorecido), `RuleFlowTest` (regra só pelo nome
  aceita), `ReviewFlowTest` (Lembrar grava a padrão e leva as pendentes). ADR-0002, ADR-0008 e ADR-0012 →
  substituídos em parte pelo ADR-0033.
- **Decisões:** sem migração: o genérico era derivado dos identificadores, nada gravado. O ADR-0012 entrou junto
  (o item "regra só por favorecido genérico é recusada"); a etapa 5 só acrescenta a reaplicação à nota dele.
  A migração do app antigo passa a aprender também os nomes dos intermediários e a migrar a regra só por
  "PIX MARKETPLACE" (a fixture tinha uma: "Regras: 9").
- **Pegadinhas:** os recorrentes passam a mostrar um intermediário que se repete (antes saía da lista); o demo
  não usa nenhum dos quatro nomes, então não muda. O `RecurringFlowTest` perdeu o "PIX MARKETPLACE" do cenário.
- **Pendências:** o caminho "o Cofre recusa" da migração do app antigo ficou sem caso na fixture →
  descartada (a migração já rodou na máquina; a guarda continua no código). Sem o genérico, a migração
  do app antigo daria o nome "PIX MARKETPLACE" ao primeiro favorecido do PDF que casasse com ele (os outros
  viram nota) → descartada (o cadastro já foi migrado, ADR-0022; só valeria numa migração nova, depois de
  desfazer a de antes). Os textos e comentários que ainda falavam do genérico (revisão, sidebar, `Payee`,
  `docs/dominio.md`, a vitrine de componentes) → resolvida aqui.

## 4. O nome é da transação e o Lembrar só lembra a categoria

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), itens 3, 4 e 6 da proposta. ADR-0033,
item 2.

- **Escopo:** na revisão, o nome digitado é o título da transação com o Lembrar ligado ou não; o escopo de
  favorecido deixa de gravar o apelido e de apagar o título. O Lembrar vira "Só esta | Sempre para …",
  começa em "Sempre para" para qualquer favorecido, e "quando for R$ X" sai. O favorecido aparece embaixo do
  título. Fora da rotina e o nome dizem "só esta". "Definir uma regra…" (`R`) abre a sidebar. O padrão do
  Lembrar deixa de usar a heurística de pessoa (`ReviewUseCase.remembersByDefault`).
- **Fora:** a sidebar continua como está (o "Sempre para" dela segue gravando o apelido até a melhoria do
  componente de regras); o efeito antes do clique (etapa 7).
- **Pronto quando:** teste de fluxo: com o Lembrar ligado e um nome digitado, o apelido do favorecido não
  muda e o título da transação é o digitado; o aviso diz o que mudou. No mesmo PR, o ADR-0008 cita o
  ADR-0033 no item 5, e o vocabulário do Cofre — Fundamentos (Comportamentos › Revisar) é atualizado.

### Handoff

- **Feito:** a revisão chama `CorrectTransactionUseCase.review` (lote `REVIEW`, só `ONLY_THIS` e `PAYEE`;
  `RULE` é recusado): no `PAYEE`, o favorecido ganha só a conta padrão, a transação segue o cadastro sem
  perder o título e o nome digitado vira o título dela (igual ao nome sem título → sem título, como no
  `ONLY_THIS`). A sidebar (`correct`) segue gravando o apelido. `ReviewUseCase.remembersByDefault` sem a
  heurística de pessoa: `remember` = dá para lembrar (um fato, com contraparte). O escopo `AMOUNT` saiu do
  back, do contrato e do front. Na tela: "Nome desta transação" com "Favorecido **X**" embaixo; "Lembrar a
  categoria `L`" em Segmented "Só esta | Sempre para X", começando em Sempre para; "Fora da rotina, só esta";
  "Dar um nome, só esta"; "Definir uma regra… `R`" abre a sidebar já em "Sempre para" (o modo `rule`, com as
  condições; `asRule` no `TransactionDrawerStore` e no `Subject`, sem contar como mudança). O aviso: "Nome → Categoria. Daqui para frente, X também. Levou junto N
  pendentes." / "Só esta.". Testes: `ReviewFlowTest` (o apelido não muda, com e sem apelido; o título fica;
  nome igual ao do favorecido; pessoa começa em Sempre para; `RULE` recusado), `RuleFlowTest` (a regra de
  valor pela sidebar), `review-page.spec.ts`, `learned.spec.ts`, `transaction-drawer.spec.ts`; jornada
  `revisar.e2e.mjs` com o nome digitado e o apelido conferido. ADR-0008 (item 5) e ADR-0033 (Status),
  `docs/dominio.md` e o Cofre — Fundamentos (Vocabulário e Comportamentos › Revisar) atualizados.
- **Decisões:** o `AMOUNT` saiu de vez (só a revisão o mandava; as sugestões de valor já usam `RULE`). O
  `ReviewItem.remember` ficou, com o sentido novo, sem mudar o contrato. O favorecido mostrado vem do back
  (`ReviewItem.payeeName`): o cadastrado ou, sem cadastro, o nome informado como o Cofre o mostra. O aviso segue o texto da prancheta.
- **Pegadinhas:** as pendentes que saem junto ficam com o nome delas (sem apelido, o nome como veio), não com
  o digitado. "+N iguais na fila · saem juntas" continua até a etapa 7 trocar pelo "Ao escolher". Com o
  Lembrar sempre em Sempre para, a primeira decisão da jornada pode levar outras: ela conta pelo `leftTheQueue`.
- **Pendências:** a prévia do `PAYEE` (`preview`) simula o apelido, como a sidebar faz → descartada (só a
  sidebar pede prévia; o efeito da revisão é da etapa 7). O `README.md` ainda citava os atalhos `1`–`9` e o
  `N` da revisão (etapa 2) → resolvida aqui. `Rule.exactly` ficou só para os testes de domínio (`RuleTest`, `ClassifierTest`) → descartada (é uma
  fábrica de domínio coerente; tirar mexeria nos testes sem ganho).

## 5. O cadastro não reclassifica o já classificado: o modelo

Issue [#259](https://github.com/Arthur-Luciani/financas/issues/259), 1ª etapa dela. ADR-0033, item 3.

- **Escopo:** a reaplicação no fechamento do lote passa a mexer só nas pendentes; as já classificadas
  (`RULE`, `AUTO`) ficam, inclusive quando a regra é desligada ou apagada. A correção ganha "aplicar
  também" para as já classificadas (como o `adopt` das manuais). A prévia (`RulePreview`, `PreviewReport`)
  separa pendentes de já classificadas. Migração nova: as datas de criação e mudança da regra e do
  favorecido.
- **Fora:** a tela (etapa 6).
- **Pegadinha:** hoje o `ClassifyOnBatchClose` reaplica tudo também no desfazer ("a regra que o desfazer
  apaga leva junto o que ela classificou"). Com o modelo novo, o desfazer já restaura a fotografia das
  transações que o lote mudou; conferir se a reaplicação no desfazer ainda é necessária e o que ela faria
  com as já classificadas.
- **Pronto quando:** os testes de fluxo e de propriedade da #259 (pendente muda, classificada não; editar e
  apagar a regra não mexem no que ela classificou; desfazer e idempotência com o enunciado novo). No mesmo
  PR, o ADR-0012 e o ADR-0017 ganham "substituido-em-parte" pelo ADR-0033 (a reaplicação).

### Handoff

- **Feito:** `ClassifyOnBatchClose` reaplica só nas pendentes (`Classifier.reapply`, que devolve a
  classificada como está; `Reclassifier.reapply`); o lote `UNDO` não reaplica nada, só refaz a resolução. O
  favorecido que muda de identidade (`Payee.identityChange`: "sou eu" que vira, nome que sai ao separar ou
  entra ao juntar) leva o cadastro às transações cuja contraparte passou a ser outro favorecido ou outro
  "sou eu" (`Payee.sameIdentity`, comparando com os favorecidos de antes do lote), inclusive as já
  classificadas (`Reclassifier.reapplyTo`). A demonstração (`DemoCadastro`) e a migração do app antigo chamam
  `Reclassifier.reapplyAll()` no próprio lote. "Aplicar também" é o `adopt` da correção: em `RULE`, as
  manuais e as `RULE`/`AUTO` que a regra casa; em `PAYEE` (sidebar), as do favorecido classificadas pelo
  app; elas (e a transação da correção) são soltas e classificadas na hora pelo cadastro já mudado, sem
  esperar o fim do lote, que nem reaplica quando o cadastro ficou igual (só o "aplicar também"). A prévia (`RulePreview`,
  `PreviewReport`) ganhou `classified`: as já classificadas cuja conta, extraordinário ou pendência mudaria
  por causa desta mudança (não as que o cadastro de agora já classificaria diferente); `changes` ficou com
  as pendentes, a origem e o nome das já classificadas. `Resolution.accountRuleId` de uma `RULE`/`AUTO` é a
  1ª regra que casa e dá a conta em que ela está, e a correção edita essa (`Classifier.followedRule`). Datas: `Stamp` (criada, mudada) em `Rule` e `Payee`,
  carimbado pelos `Recording*Repository` com o `Clock` (reordenar não conta), nas fotografias do histórico,
  migração `V7__datas_do_cadastro.sql` e `createdAt`/`updatedAt` em `RuleView` e `PayeeView`. Contrato e
  `schema.d.ts` regenerados. Testes: `ClassifierTest`, `RulePreviewTest`, `PayeeTest`, `RuleTest`,
  `StampTest`; `ClassificationPropertyTest` (reaplicar alcança só as pendentes, é idempotente);
  `UndoPropertyTest` com criar, editar e excluir regra e categoria padrão pela correção;
  `ClassifiedStaysFlowTest` (os fluxos da #259) e `CadastroDatesFlowTest`; `CorrectionFlowTest`,
  `RuleFlowTest` e `PreviewFlowTest` com o enunciado novo. ADR-0012 e ADR-0017 substituídos em parte;
  ADR-0033 com o item 3 aplicado no modelo.
- **Decisões (na sessão):** "sou eu" e separar ou juntar um nome alcançam as já classificadas daqueles nomes
  (são fatos sobre quem é o favorecido, não escolha de categoria). O nome dado por regra continua derivado
  (só a conta e o fora da rotina ficam). O desfazer só restaura, então a regra que ele apaga deixa onde está
  o que ela classificou depois. As datas ficam dentro dos agregados, para o desfazer voltar a elas; as de
  antes ficam nulas (`createdAt` nulo e `updatedAt` na primeira mudança).
- **Pegadinhas:** a prévia tem de comparar a já classificada com o cadastro de agora, não só com ela mesma:
  depois de uma mudança, várias ficam "atrasadas" em relação ao cadastro, e sem isso toda prévia as
  listaria. O `adopt` em `PAYEE` só vale na sidebar (`correct`); a revisão não manda. Os `Rule`/`Payee`
  com carimbo não são mais `equals` depois de gravados: comparar o que decidem é `decidesTheSameAs`.
- **Pendências:** a sidebar e Regras ainda mostram só `changes` (o texto "Nada muda: as N que ela pega já
  estão assim" conta as já classificadas que ficam) → etapa 6. "Aplicar também" na tela de Regras (criar
  ou editar sem a correção) → etapa 6 decide. A sidebar mostra "categoria padrão" numa `RULE` que ficou
  na padrão antiga → etapa 6 (tela). As datas na lista de O que o Cofre aprendeu (`PayeeEntry`) → etapa 6,
  junto com mostrá-las. Do `/code-review`: o "aplicar também" sem mudar a regra deixava as escolhidas
  pendentes, juntar um nome não alcançava as já classificadas dele, o alcance da identidade pegava
  transações de outro favorecido pelo nome e a regra que a correção edita não era a da conta → resolvidas
  aqui. O desfazer de uma exclusão não classifica a pendente que chegou depois e que a regra restaurada
  pegaria → descartada (decisão da sessão: o desfazer só restaura; a próxima mudança no cadastro a pega).
  Várias varreduras de todas as transações num mesmo fechamento de lote → descartada (um usuário, poucas
  mil transações).

## 6. O cadastro não reclassifica o já classificado: a prévia na sidebar

Issue [#259](https://github.com/Arthur-Luciani/financas/issues/259), 2ª etapa dela (a fecha).

- **Escopo:** a sidebar mostra, na prévia, as pendentes que mudam e, à parte, as já classificadas que
  mudariam, com "Aplicar também a estas N" e a escolha uma a uma. A tela de regras mostra desde quando a
  regra vale.
- **Fora:** o resto do componente de regras.
- **Pronto quando:** o da #259; prints no PR.

### Handoff

- **Feito:** a aba de prévia da sidebar tem, depois das pendentes, "Já classificadas que mudariam", com uma
  caixa por transação (o que mudaria embaixo do nome) e "Aplicar também a estas N" / "Desmarcar todas"; as
  marcadas vão no `adopt` junto com as manuais, e o `adopt` só guarda as que a prévia nova ainda traz
  (`p.manual` e `p.classified`). A linha de efeito (`effectText`) diz "· N já classificadas ficam como estão"
  e, com elas, "Nada muda agora" em vez de "as N que ela pega já estão assim"; "· confira a prévia" vale
  também para elas. A transação `RULE` de um favorecido cadastrado que ficou numa categoria que o cadastro não dá mais (`staleDefault`) mostra, no
  padrão do favorecido, "Esta ficou em X, de antes de uma mudança no cadastro; hoje o padrão de Fulano é Y"
  (o rascunho continua na dela); a resolução ganhou `payeeDefaultAccountId`. Regras: o editor conta à parte
  "N já classificadas mudariam e ficam como estão (para aplicar também, use a sidebar da transação)", corrige
  o "Nada muda" e a confirmação de excluir diz "as N já classificadas que mudariam ficam onde estão" (saiu o
  "voltam para a revisão"). Datas: a lista de regras mostra a mais recente ("mudou em 05/10/26", senão "desde …"), o
  editor e o favorecido aberto em O que o Cofre aprendeu mostram as duas (`stampText`, `stampShort`,
  `formatDate`); `PayeeEntry` ganhou `createdAt`/`updatedAt`. Contrato e `schema.d.ts` regenerados. Testes:
  `ClassifiedStaysFlowTest` (a resolução diz o padrão de hoje), `CadastroDatesFlowTest` (as datas na lista
  de favorecidos), `correction.spec.ts`, `transaction-drawer.spec.ts`, `rules-page.spec.ts`,
  `rule-form.spec.ts`, `learned-page.spec.ts`; jornada `regra.e2e.mjs` (a sidebar lista as já classificadas
  da API, só a marcada muda junto, o desfazer devolve tudo).
- **Decisões (na sessão):** Regras só mostra as já classificadas que mudariam, sem "aplicar também" lá (fica
  para o componente de regras). A `RULE` na padrão antiga ganha um aviso, sem trocar o rascunho. Na lista de
  regras cabe só uma data (a mais recente); a mudança no mesmo dia da criação não conta.
- **Pegadinhas:** `classified` não é um pedaço do `matchCount` (entra a já classificada que a regra deixa de
  casar, e o `matchCount` conta as manuais): não dá para subtrair um do outro, por isso o "Nada muda agora".
  Na exclusão, `changes` só traz o nome que a regra dava (as já classificadas ficam com a conta, e o nome é
  derivado).
- **Pendências:** o `README.md` ainda citava o escopo "valor" da correção (saiu na etapa 4) → resolvida aqui.
  Do `/code-review`: a conta `matchCount − classified`, o aviso da padrão antiga sem favorecido cadastrado e a
  exclusão chamando de "as que ela classificou" as já classificadas que mudariam → resolvidas aqui. O aviso
  não confere se a padrão de hoje serve para esta transação (conta arquivada, direção) → descartada (O que o
  Cofre aprendeu mostra a mesma padrão crua; caso raro). A extração do carimbo repetida nas views →
  descartada (três linhas iguais, sem regra a centralizar).

## 7. "Ao escolher": o efeito antes do clique

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 5 da proposta. ADR-0033, item 6.

- **Escopo:** o item da fila passa a trazer as pendentes iguais de todos os meses (quantas e em que meses),
  pelo mesmo critério que a decisão usa para levá-las junto. A revisão mostra "Ao escolher …" com esta, as
  pendentes, as próximas e "Nada já classificado muda", acompanhando o palpite ou a categoria sob o mouse;
  a lista marca "sai junto" e diz as de outros meses.
- **Fora:** as revisadas na lista (etapa 8).
- **Pronto quando:** teste de fluxo: o número de pendentes iguais do item bate com o `leftTheQueue` da
  decisão, com pendentes em outro mês. Contrato e `schema.d.ts` regenerados.

### Handoff

- **Feito:** `ReviewItem` ganha `alike` (`{id, date}`): as outras pendentes, de qualquer mês, que o
  "Sempre para" leva junto. Sai do mesmo caminho da decisão: `Classifier.reachedByDefault` (as pendentes do
  favorecido que chegam ao padrão dele no `decide`: um fato só, sem regra que dê conta utilizável, "sou eu" só
  na saída; `decide` passou a usar o mesmo `byRule`), com o favorecido cadastrado ou o rascunho
  (`Payees.resolveOrDraft`, que a prévia da correção também usa no lugar do `draftPayee`). O `ReviewUseCase`
  varre as pendentes de todos os meses uma vez por favorecido. Na tela: o quadro "Ao escolher X:" (`role="status"`)
  com as linhas do desenho (esta; as pendentes daqui e de outros meses; as próximas; "Nada já classificado
  muda"; em Só esta, "eu pergunto de novo"; o nome e o fora da rotina "só para esta"), a lógica em
  `review/effect.ts` (puro). O alvo é a categoria sob o mouse ou a marcada pelas setas e pela busca (com o foco
  nela): o `category-picker` ganhou o `output` `targetChange` (a sidebar não o usa). A lista "Na fila" marca
  "sai junto" e diz embaixo as de outros meses. Saíram a etiqueta "+N iguais na fila", o `isSameAsCurrent`
  (que adivinhava pelo nome do banco) e a dica de rodapé. Testes: `ClassifierTest` (`ReachedByDefault`),
  `PayeesTest`, `ReviewFlowTest` (o `alike` do item, com pendentes em julho e setembro, é exatamente o
  `leftTheQueue` da decisão; a já classificada fica; sem contraparte, vazio), `effect.spec.ts`,
  `review-page.spec.ts`; jornada `revisar.e2e.mjs` (o quadro acompanha a marcada, conta as que saem e são elas
  que saem). Contrato e `schema.d.ts` regenerados; `docs/dominio.md`, README e Cofre — Fundamentos
  (Comportamentos › Revisar) atualizados.
- **Decisões:** o `alike` não depende da categoria: o back o calcula uma vez, e a tela só troca o nome da
  categoria nas linhas. Sem alvo, o quadro diz "a categoria escolhida". "Pular" (o desenho) fica para a etapa 8,
  com a navegação livre.
- **Pegadinhas:** a exceção ao "não depende da categoria" é a conta que não serviria para a outra pendente (a
  conta do próprio fato dela, ou uma encerrada antes da data dela, o `usable`): aí o quadro conta uma que a
  decisão deixa. O seletor exclui as contas da transação atual e as arquivadas, então o caso é raro. O
  `targetChange` só fala da linha marcada com o foco na busca (no `inline`, sem o foco a marcada nem aparece).
- **Pendências:** o "vêm em a categoria escolhida" do desenho → resolvida aqui ("vêm na categoria escolhida").
  Do `/code-review`: o `alike` das outras ficava velho depois de uma decisão (a tela só tirava as que saíram)
  → resolvida aqui (a fila volta do back depois de decidir); o mousedown num item tirava o foco da busca e
  apagava o alvo → resolvida aqui (o seletor lembra a linha sob o mouse); o `ensureFor` repetia o rascunho do
  favorecido e o `resolveOrDraft` tinha um filtro sem efeito → resolvidas aqui (o `ensureFor` usa o
  `resolveOrDraft`); um classificador novo por favorecido na fila → resolvida aqui (só para o rascunho). A
  conta escolhida que não serviria para a outra pendente → descartada (a pegadinha acima; caso raro).

## 8. Marca de revisão e a lista do mês em dois blocos

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 8 da proposta. ADR-0033, item 4.

- **Escopo:** migração nova com a marca (o lote da revisão) na transação; a decisão da revisão grava a marca
  na escolhida e nas que saem junto. `GET /api/review?month=` devolve as pendentes e as revisadas do mês,
  cada revisada com a categoria e o como. A tela mostra "A revisar" e "Revisadas", na ordem da data; clicar
  leva à transação; escolher leva à próxima pendente depois da atual; "Pular" faz o mesmo sem decidir.
- **Decisão da etapa: onde mora a marca.** O histórico só fotografa os agregados rastreados (contas,
  transações, favorecidos e regras: os `Recording*Repository`). (a) Um campo na `Transaction` do Livro: o
  desfazer sai de graça, mas o Livro passa a guardar um dado da revisão. (b) Uma tabela da
  Classificação com um agregado rastreado próprio (como `RecordingRuleRepository`): mantém o Livro sem
  saber de revisão, ao custo de um repositório a mais. Recomendado: (b). A sessão apresenta a escolha no
  plano da etapa.
- **Fora:** mudar uma revisada (etapa 9): clicar numa revisada só a mostra.
- **Pronto quando:** teste de fluxo: a fila do mês traz as revisadas com o como certo (só esta, sempre
  para, saiu junto); desfazer tira a transação de "Revisadas". Contrato regenerado; prints no PR.

### Handoff

- **Feito:** a marca mora numa tabela da Classificação (`review_mark`, `V8__marca_de_revisao.sql`), um
  agregado rastreado (`ReviewMark` no domínio, `RecordingReviewMarkRepository`, `TrackedReviewMarks`,
  `ClassificationAggregates.REVIEW_MARK`). `ReviewUseCase.decide` abre o lote `REVIEW` por fora, chama a
  correção, reaplica o cadastro nas pendentes ali dentro quando é "Sempre para" (o fim do lote não muda mais
  nada) e marca a escolhida (`chosen`, com `remembered`) e as que saíram (`along`); a escolhida que continua
  pendente não ganha marca. `ForgetReviewOnBatchClose` apaga a marca da transação que volta para a fila.
  `GET /api/review?month=` devolve `ReviewMonth { pending, reviewed }` (`ReviewUseCase.month`, uma leitura só
  do Livro); a revisada traz `how` (`ONLY_THIS`, `PAYEE`, `ALONG`) e `along` (a escolhida: id, nome, data).
  Na tela: "A revisar · N" e "Revisadas · N" embaixo do cartão, cada linha um botão (a aberta com
  `aria-current`); escolher leva à próxima pendente depois da atual, dando a volta, e "Pular" faz o mesmo
  (`review/month-list.ts`: `nextPending`, `howText`); a revisada aberta mostra "Revisada: → Categoria · como"
  com "Corrigir na transação…" (a sidebar) e "Ir para a próxima pendente" (`Esc`); o progresso sai das
  revisadas do back (fica salvo ao sair); o `Z` reabre a escolhida quando a fila volta. Testes:
  `ReviewMarkTest`; `ReviewMarkFlowTest` (o como de cada uma, a de outro mês no mês dela, o desfazer devolve à
  fila, fora da revisão não marca, "Sempre para" com fora da rotina, a que volta à fila perde a marca e a
  nova decisão marca as que saem agora); `UndoPropertyTest` com a decisão da revisão e as marcas comparadas;
  `HealthFlowTest` (V8); `month-list.spec.ts`, `review-page.spec.ts`; jornada `revisar.e2e.mjs` (as revisadas
  da API com o como, a linha na tela, o desfazer as tira). Contrato e `schema.d.ts` regenerados;
  `docs/dominio.md`, README, ADR-0033 (Status e item 4) e Cofre — Fundamentos (Comportamentos › Revisar)
  atualizados.
- **Depois (#280):** a lista do mês fica **ao lado** do cartão, como na prancheta (embaixo dele só em tela
  estreita); a busca virou um campo com a lista suspensa, o aviso virou um toast embaixo, o `S` pula, e
  saíram o "Dar um nome" (o `T` põe o foco no título) e o "Corrigir na transação…" da revisada.
- **Decisões:** (b), a tabela da Classificação. A chave do grupo é a **transação escolhida**, não o id do
  lote: o lote só ganha id depois de gravado, e a marca tem de entrar nele para o desfazer levá-la. A marca
  guarda se foi "Sempre para" (o fora da rotina deixa a escolhida `MANUAL`, então a origem não dizia o como).
  Sem chave estrangeira: juntar apaga a segunda transação por fora da Classificação, e o desfazer da junção a
  recria com o mesmo id (`AUTOINCREMENT`), com a marca de volta (achado pelo `UndoPropertyTest`). O progresso
  conta as revisadas e as pendentes do mês: o que sai por junção ou por regra da sidebar sai da conta, em vez
  de contar como revisado (antes era um contador da sessão). A revisada aberta só mostra a decisão: mudar é a
  etapa 9.
- **Pegadinhas:** o `decide` reaplica o cadastro dentro do lote só no "Sempre para"; no "Só esta" nada mais sai,
  e reaplicar ali poderia levar uma pendente sem relação. Depois de decidir, a lista espera a fila voltar do
  back (filtrar na hora fazia o progresso recuar até a recarga). A revisada sem a escolhida (juntada a outra)
  vem com `along` nulo e diz "saiu junto com outra".
- **Pendências:** do `/code-review`: decidir de novo uma que já tinha a marca não marcava as que saíam, a
  marca não saía quando a transação voltava à fila, a escolhida que continuava pendente ganhava marca, o
  "Sempre para" com fora da rotina aparecia como "só esta", o `along` nulo virava "sempre para", o mês lia o
  Livro duas vezes, o progresso recuava até a recarga, o `Z` mostrava por um instante o cartão da revisada e
  a jornada contava as de outros meses → resolvidas aqui. O que sai da fila pelo "Definir uma regra…" da
  própria revisão não entra em "Revisadas" → descartada (a marca é da decisão da revisão, ADR-0033, item 4; a
  regra é da sidebar).

## 9. Mudar uma revisada na própria revisão

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 9 da proposta. ADR-0033, item 5.

- **Escopo:** um pedido de edição de uma decisão da revisão, com prévia: esta; as do mesmo lote de revisão,
  quando continua "Sempre para"; a categoria padrão (troca ou deixa de existir). Na tela, clicar numa
  revisada abre o mesmo cartão com a categoria atual, a busca, o Lembrar como estava e "Ao salvar"; "Salvar
  alteração" grava num lote novo; Esc volta às pendentes.
- **Fora:** mudar o nome do favorecido.
- **Pronto quando:** teste de fluxo: mudar uma revisada muda esta, as do mesmo lote (com "Sempre para") e a
  categoria padrão, e nenhuma outra já classificada; trocar para "Só esta" tira a categoria padrão e deixa
  as que saíram junto onde estão.

### Handoff

- **Feito:** `POST /api/review/{id}/edit` e `/edit/preview` (`ReviewEditRequest {accountId, remember}`;
  `ReviewEditPreview {along, staying, pending, payeeName, defaultBefore, defaultAfter}`; `ReviewEditResponse`
  com `along` e `leftTheQueue`). `ReviewUseCase.edit` abre um lote `REVIEW` novo; a prévia (`previewEdit`) e a
  mudança saem do mesmo `EditPlan`. "O mesmo lote de revisão" é o grupo da marca (`ReviewMark.sameDecision`, a
  mesma escolhida). Com "Sempre para": a correção em `PAYEE` com o grupo no `adopt` (vão as que seguem o
  cadastro e que a conta padrão decide, `Classifier.reachesDefault`, agora público para qualquer transação),
  o cadastro reaplicado nas pendentes, e `ReviewMark.edited` faz desta a escolhida, com o grupo inteiro (as que
  foram e as que ficaram) e as pendentes que saíram apontando para ela; a revisada que uma regra pega só muda
  com "Só esta". Com "Só esta": `ONLY_THIS` e, se a decisão era "Sempre para" e a conta padrão do favorecido
  ainda é a desta, ele a perde; as do grupo ficam com a marca que tinham. O
  fora da rotina desta é mantido. `ReviewedItem` ganhou `remember`, e o `payeeName` dele passou a ser o do
  `ReviewItem` (cadastrado ou como o banco informa). Na tela, o cartão da revisada tem "Para onde foi?" (a
  atual ou a nova, com "era …"), o seletor `inline` (escolher não grava), o Lembrar como estava (`L`), o
  quadro "Ao salvar:" pela prévia (`review/edit.ts`: `editLines`, `editNotice`) e "Salvar alteração" (`↵`),
  que segue para a próxima pendente; "Corrigir na transação…" continua, e `Esc` volta às pendentes. Testes:
  `ReviewMarkTest`, `ReviewEditFlowTest` (os fluxos do "Pronto quando", a prévia igual à resposta, a "saiu
  junto" vira a escolhida, o fora da rotina fica, a recusa da pendente e da não revisada, o desfazer),
  `UndoPropertyTest` com a mudança entre os passos, `edit.spec.ts`, `review-page.spec.ts`; jornadas
  `revisar.e2e.mjs` (a mudança faz o que a prévia dizia e o desfazer volta) e `acessibilidade.e2e.mjs` (o
  cartão de mudar sem violação grave). Contrato e `schema.d.ts` regenerados; `docs/dominio.md`, README,
  ADR-0033 (Status, item 5) e Cofre — Fundamentos (Comportamentos › Revisar) atualizados.
- **Decisões (na sessão):** o cartão de mudar tem só a categoria e o Lembrar, como no desenho (o nome e o
  resto ficam na sidebar), e mantém o fora da rotina desta. A revisada mudada vira a escolhida (também a que
  "saiu junto"): o como dela passa a ser o da mudança. Com "Só esta", as do grupo continuam "saiu junto com a
  de …" (é verdade sobre como saíram) e, se a revisada volta a "Sempre para", o grupo vai junto de novo. O
  "sou eu" não perde a conta com "Só esta" (ela não é uma categoria padrão). O grupo sai do `findAll` das
  marcas, sem um método novo no repositório (poucas linhas, um usuário).
- **Pegadinhas:** a prévia e a mudança têm de usar o mesmo critério das que vão junto (o do `adopt` em
  `PAYEE`: seguem o cadastro e são do favorecido); a manual do grupo (o "Sempre para" com fora da rotina)
  fica e aparece em `staying`. As do grupo voltam ordenadas pelo id, como o `leftTheQueue`. O banco-modelo dos
  testes de fluxo é por classe: categorias e favorecidos com nomes únicos por teste.
- **Pendências:** o bundle inicial passava do aviso de 550 kB com o cartão novo (553,8 kB; a `main` estava
  em 544,7 kB) → resolvida aqui (a Revisar passou a ser carregada sob demanda, como Tendências e Regras:
  517,5 kB). Do `/code-review`: o `↵` do cartão salvava em vez de acionar o botão com foco, as do grupo que uma
  regra pega entravam como "vão junto" sem ir, mudar uma "saiu junto" partia o grupo (as que ficavam apontavam
  para a escolhida antiga), "Só esta" tirava uma conta padrão dada depois por outra decisão, a mudança lia o
  Livro mais vezes que o preciso, a prévia era pedida de novo a cada recarga da lista e um ramo morto no
  `edit.ts` → resolvidas aqui. As marcas do grupo pelo `findAll` em vez de uma consulta pela escolhida →
  descartada (a tabela tem uma linha por revisada; um usuário).

## 10. Palpite

Issue [#262](https://github.com/Arthur-Luciani/financas/issues/262), item 2 da proposta (a parte do
palpite). Última etapa da #262 (`Closes #262`).

- **Escopo:** até 3 palpites para o item da fila, cada um com o motivo, só com dados que o Cofre já tem
  (as decisões anteriores do favorecido, favorecidos com nome parecido); nenhum quando não houver base. Na
  tela: o palpite em destaque (`↵`), duas alternativas (`1`, `2`) e a busca embaixo.
- **Fora:** guardar a categoria que o banco manda (seria trabalho em `sources`, em issue própria se valer).
- **Pronto quando:** teste de domínio do ranking (com e sem base); teste de fluxo do item com palpites;
  jornada em `tools/e2e/` e prints no PR. No mesmo PR, o ADR-0033 passa a aceito se todas as etapas
  estiverem feitas.

### Handoff

- **Feito:** `CategoryGuesses` (`classification.domain.guess`, Java puro, TDD) dá até 3 palpites para uma
  pendente: para onde foram as já classificadas do favorecido (`PAYEE`, a conta mais usada primeiro; no empate, a
  da mais recente) e, depois, a conta mais usada de cada favorecido de nome parecido (`SIMILAR`, começo comum de 5
  letras, sem pessoa nem "sou eu"), na mesma direção, sem repetir conta e só com contas que ainda servem
  (`Classifier.canCounter`, o `usable` exposto). O índice se monta uma vez por leitura da fila. O `ReviewItem` ganhou
  `guesses` (`Guess {accountId, basis, count, total, examples}`: o motivo em números; a tela escreve a frase em
  `review/guess.ts`). Na tela, "Para onde foi?" tem o palpite em destaque (`↵`) com o motivo, duas alternativas
  (`1`, `2`, com o motivo no `title`) e a busca embaixo; sem base, "Ainda não tenho palpite para X". O "Ao
  escolher" fala do palpite até haver outra apontada, e o `↵` fora da busca grava a que ele diz. O `commonStart`
  passou para o `CounterpartyNames`. Testes: `CategoryGuessesTest`, `ReviewFlowTest` (o item com e sem palpite),
  `guess.spec.ts`, `review-page.spec.ts`; jornadas `revisar.e2e.mjs` (o palpite vem da decisão anterior do
  favorecido e o `↵` o grava) e `acessibilidade.e2e.mjs` (o cartão com palpite). Contrato e `schema.d.ts`
  regenerados; `docs/dominio.md`, README, ADR-0033 (aceito, com o índice) e Cofre — Fundamentos
  (Comportamentos › Revisar) atualizados.
- **Decisões (na sessão):** o motivo vai em números e a frase é do front, como o "Ao escolher". Contam as já
  classificadas de qualquer origem (à mão, conta padrão, regra), porque dizem para onde o dinheiro foi. Uma pessoa
  tem palpite pelo próprio histórico, mas não por nome parecido (como nas sugestões). Para o favorecido, basta
  uma transação dizer que é pessoa. As alternativas não mostram o motivo na tela, só no `title`, como no desenho.
- **Pegadinhas:** a demonstração começa sem histórico para as pendentes (o palpite aparece depois da primeira
  decisão de um favorecido), então as jornadas e os prints decidem uma "Só esta" antes; as duas pendentes do
  mesmo favorecido podem estar em meses diferentes (`doMesmoFavorecido`, no suporte). No seletor `inline`, a
  marcada só vira alvo com o foco na busca: o palpite tem um alvo próprio (`guessTarget`), para o mouse que passa
  por ele não apagar a marcada.
- **Pendências:** do `/code-review`: o `↵` gravava o palpite enquanto o "Ao escolher" falava de outra, segurar
  `↵` decidia as próximas, sair do palpite apagava a marcada no seletor, o "é pessoa" dependia da ordem das
  transações, o ranking de cada favorecido era refeito a cada pendente, o índice se montava com a fila vazia e as
  jornadas não olhavam a direção → resolvidas aqui. O `basis` como texto e não enum na view → descartada (as views
  da revisão expõem o como em texto, `how`). A categoria que o banco manda como base do palpite → descartada
  (fora do escopo; seria trabalho em `sources`, numa issue própria se o uso pedir).
