# Um card de regra só, em todas as telas

Issue: [#295](https://github.com/Arthur-Luciani/financas/issues/295). Decisões:
[ADR-0038](../adr/0038-card-de-regra.md). Processo: [`processo.md`](processo.md), itens 4 (contrato e entrega) e 7
(o Piloto).

A regra tem dois desenhos e dois formatos: o `app-rule-editor` sobre o `RuleForm` (`rule-form.ts`), que fala a
regra de `/api/rules`, e o bloco QUANDO … ENTÃO … da sidebar da transação sobre o `Draft` (`correction.ts`), que fala
a regra relativa à transação da correção (`byPayee`, `sameAccount`, sentido fixo). Este plano deixa **um formato** (a
correção passa a receber a regra de `/api/rules`) e **um componente** (o `app-rule-editor`, com os modos autônomo e
embutido), em dois contêineres: a linha da lista (Regras, O que o Cofre aprendeu) e o **diálogo de regra**, aberto
pela revisão e pela sidebar da transação. A sidebar perde o "Sempre para" e passa a decidir só a transação. As etapas
andam na branch `entrega/295-card-de-regra`, todas com `Revisar: não`.

**O desenho** está no artifact [Cofre — App](https://claude.ai/artifact/A1odyeBjAopdfj54MLrqWz), seção "Card de
regra (#295)", e cada etapa de tela cita no "Decidido" os artboards que segue. Como o `conferir-desenho` ainda não
existe (etapa 8 da #299), as etapas não têm `### Desenho`: o texto do "Decidido" é o contrato, o artboard é a
referência visual, e o usuário compara os prints de cada PR com o canvas no PR final. Sem acesso ao artifact na
sessão, vale o texto.

**Fora do escopo:** a sidebar como painel não modal (#327, que vem antes da etapa 5); a #291 (favorecidos que pedem
regra; usa o card depois); o `conferir-desenho`; mudar o que o `/api/rules` aceita; o contraste do `--ink-muted` (#328);
`deploy/` e `installer/`.

| # | Etapa | Revisar |
|---|---|---|
| 1 | ADR (no PR deste plano) | feita |
| 2 | [A correção recebe a regra de `/api/rules`](#2-a-correção-recebe-a-regra-de-apirules) | não |
| 3 | [Componente único em Regras e O que o Cofre aprendeu](#3-componente-único-em-regras-e-o-que-o-cofre-aprendeu) | não |
| 4 | [Diálogo de regra e a revisão](#4-diálogo-de-regra-e-a-revisão) | não |
| 5 | [A sidebar da transação sem "Sempre para"](#5-a-sidebar-da-transação-sem-sempre-para) | não |
| 6 | [Artifact "Cofre — Fundamentos"](#6-artifact-cofre--fundamentos) | não |

## 2. A correção recebe a regra de `/api/rules`

**Revisar:** não — o que a pessoa vê não muda; os fluxos via HTTP e as specs dizem se algo quebrou.

### Objetivo
A correção de uma transação (`/api/transactions/{id}/correction`, a prévia dela e o `command` das sugestões) passa
a descrever a regra no mesmo formato de `/api/rules` (ADR-0038, item 1). O front se adapta só no que monta o pedido,
sem mudar tela.

### Onde mexe
Back (`back/src/main/java/dev/financas/classification/`):

- `web/correction/CorrectionRequest.java`: o `rule` passa a ser o `web.rule.RuleRequest`; sai o `RuleRequest`
  aninhado (`byPayee`, `sameAccount`); entra `@Nullable Boolean payeeOfTransaction` no record de fora. `toCommand`
  recusa (`IllegalArgumentException`, 400) uma regra com `id`, `enabled`, `title`, `counterAccountId` ou
  `extraordinary`, e `payeeOfTransaction` junto com `payeeId`. `of(Command)` devolve o formato novo.
- `application/correction/CorrectTransactionUseCase.java`: o `RuleDraft` passa a ter as condições absolutas (as de
  `Rule.Conditions`, com `payeeId`, `direction` e `accountId`) e `payeeOfTransaction` no lugar de `byPayee` e
  `sameAccount`. `ruleFrom` usa o `payeeId` do `ensureFor` só com `payeeOfTransaction`; o sentido e a conta vêm do
  rascunho (sem forçar o da transação). `needsPayee` olha `payeeOfTransaction`. `requireMatches` continua.
- `application/suggestion/SuggestionsUseCase.java` (`commandFor`) e `domain/suggestion/RuleSuggestions.java`
  (`Proposal.byPayee`): a sugestão monta o rascunho novo com o mesmo efeito de hoje: `payeeOfTransaction` onde era
  `byPayee`, e o sentido da transação, que hoje o `ruleFrom` forçava.
- Os testes que montam a correção com `byPayee`/`sameAccount` (`RuleFlowTest`, `ReviewFlowTest`, `CorrectionFlowTest`,
  `SuggestionFlowTest`, `SempreParaRegraFlowTest`, `PreviewFlowTest`, `RuleSuggestionsTest`, `NatureTest` e os
  outros que o `grep` achar) passam para o formato novo, afirmando o mesmo.

Contrato e front:

- `contrato/openapi.json` e `front/src/app/api/schema.d.ts`, regenerados (`CorrectionRequest.RuleRequest` sai).
- `front/src/app/api/types.ts`: `CorrectionRule` passa a ser o `RuleDraft` (ou sai, se ninguém mais o usar).
- `front/src/app/transaction/correction.ts`: `conditionOf`, `conditionOfRule`, `hasCondition`, `planSave`,
  `previewRequest`, `draftFromSuggestion` e `conditionParts` montam e leem o formato novo. O `Draft` e a tela da
  sidebar não mudam: o "favorecido é este" vira `payeeOfTransaction: true`, o "só nesta conta" vira `accountId` da
  conta do fato, e o sentido vai explícito, o da transação.
- `front/src/app/transaction/learned.ts` (`c.rule!.byPayee`) e as specs (`correction.spec.ts`,
  `transaction-drawer.spec.ts`, `learned.spec.ts`, `review-page.spec.ts`): o formato novo, com as mesmas afirmações
  de comportamento.

Não mexe: `/api/rules` (`RuleController`, `RuleRequest`), o domínio da regra (`Rule`, `Classifier`), migrações, as
telas.

### Comportamentos
- Fluxos via HTTP (`FlowTest`): uma correção com escopo de regra no formato novo grava a mesma regra que gravava
  com `byPayee`/`sameAccount` (favorecido desta, cadastrado na hora se não era; só nesta conta; sentido da transação).
- Com `payeeOfTransaction` e uma transação sem favorecido cadastrado: o favorecido é cadastrado e a regra aponta para
  ele, no mesmo lote (um desfazer volta os dois).
- Uma regra sem sentido (`direction` nulo) pela correção é aceita e vale para entrada e saída.
- Uma regra que não casa com a transação (outra conta, outro sentido, outro favorecido) é recusada, na prévia e na
  gravação, como hoje.
- Uma regra com campo de ação, `id` ou `enabled`, ou com `payeeOfTransaction` e `payeeId`, é recusada com 400 e
  mensagem em português.
- `adopt` e `aboveRuleId` seguem funcionando (os testes de hoje, no formato novo).
- O `command` das sugestões (`GET /api/rules/suggestions`) sai no formato novo, e aceitá-lo grava o mesmo de hoje.
- Front: as specs da sidebar e da revisão afirmam o corpo novo do `POST …/correction` e da prévia.

### Decidido
- Reaproveitar o `web.rule.RuleRequest`, não um record novo: é o "um formato só" da decisão.
- Na correção, o ENTÃO vem de `accountId`, `title` e `extraordinary` da correção, e os campos de ação da regra são
  recusados, não ignorados: ignorar esconderia um erro do front.
- `payeeOfTransaction` fica fora da regra: sem cadastro não há `payeeId`, e a regra de `/api/rules` não tem esse
  sentido relativo.
- O sentido deixa de ser forçado; quem quer o da transação o manda (o front de hoje manda).
- `NullableDaApiTest`: todo componente novo de record de entrada leva `@Nullable`.

### Parar se
- Alguma tela precisar mudar de comportamento para o formato novo caber (então a etapa não é só de formato).
- Um teste de comportamento de hoje só passar mudando o que ele afirma (não o formato do pedido).
- O lote de desfazer de uma correção com `payeeOfTransaction` deixar de ser um só.

### Pronto quando
- `cd back && mvn install` verde (back, front e o `OpenApiContratoTest` com o contrato regenerado).
- `grep -rn "byPayee\|sameAccount" back/src/main front/src/app contrato/` não acha nada fora do `RuleSuggestions`
  (onde o `Proposal` pode manter o nome interno, se mudar não ajudar).
- `cd front && npm test`, `npm run lint`, `npm run format:check`; `node tools/e2e/rodar.mjs` verde.
- `node tools/verificar.mjs`.

### Handoff

**Etapa 2 feita (PR de etapa, `Refs #295`).**

- **Feito:** `CorrectionRequest.rule` é o `web.rule.RuleRequest`; `payeeOfTransaction` entrou no record de fora; `toCommand` recusa `id`, `enabled`, `title`, `counterAccountId`, `extraordinary` e `payeeOfTransaction` junto com `payeeId` (400 em português). `RuleDraft` tem as condições de `/api/rules` (`payeeId`, `direction`, `accountId`) e `payeeOfTransaction`; o sentido deixou de ser forçado. A sugestão manda o sentido da transação. Contrato e `schema.d.ts` regenerados; `CorrectionRule` é o `RuleRequest`.
- **Front:** `correction.ts` ganhou `Condition` (a regra mais `payeeOfTransaction`) e `ruleOfCondition` (separa o campo para o pedido); o `Draft` e a tela não mudaram. O `Draft.sameAccount` virou `accountOnly`, para o `grep` do "Pronto quando" não achar o nome antigo.
- **Decisões:** na comparação "mudou desde que abriu?", o sentido fica de fora (`sameCondition`): o da transação pode diferir do da regra seguida, que vale para os dois, e isso não é mudança da pessoa. `extraordinary` na regra é recusado se vier preenchido (o `null` passa).
- **Pegadinhas:** os testes de fluxo com `"byPayee"` no corpo passavam em silêncio (o Jackson ignora o campo desconhecido), então foram reescritos com `payeeOfTransaction` e `direction`; os demais mandam a regra sem sentido, que agora é aceita e vale para entrada e saída. Testes novos no `RuleFlowTest`: regra sem sentido, regra que não casa (sentido, outra conta, outro favorecido; na prévia e na gravação), campos de ação e `payeeId` junto com `payeeOfTransaction`, e `payeeOfTransaction` cadastrando o favorecido no mesmo lote (um desfazer volta os dois). O `review-page.spec.ts` não monta corpo de regra, então não mudou. O `command` de uma sugestão de regra no formato novo (e aceitá-lo) é afirmado no `SuggestionFlowTest`, e o "só nesta conta" (`accountId` na regra) no `RuleFlowTest`.
- **Pendências:**
  - o `grep "byPayee|sameAccount"` do "Pronto quando" ainda acha `RuleSuggestions.Proposal.byPayee` (previsto no contrato) e o `byPayee` do agrupamento de `learned.ts`/`learned-page.ts` (outro assunto: regras por favorecido) → descartada (nomes internos que não são da API).
  - cinco arquivos vazios (`back/Chromium`, `Conferindo`, `Dependências`, `JDK`, `Node`), commitados por engano no #289, quebravam o `javac` em ambiente sem UTF-8 → resolvida aqui (removidos).
- **Achados do `/code-review`:** corrigidos aqui o `fact(s)` indefinido em `conditionOf`, a conta de `sameCondition` (comparada como "restrita ou não", com teste), o import e o Javadoc. Ficaram, sem mudança: o sentido da transação que estreita uma regra seguida que valia para os dois (era assim, forçado pelo back) → descartada (comportamento de hoje); texto do nome junto com `payeeOfTransaction` e `accountId` sem conferir a conta → descartada (a regra de `/api/rules` aceita o mesmo; só o front manda esse pedido); `extraordinary: false` recusado → descartada (o contrato manda recusar o campo preenchido; o front manda `null`); `accountOnly` não zerado em `draftFromSuggestion` → descartada (já era assim).
- **Verificado:** `mvn install` (1146 testes), `npm test`, `lint`, `format:check`, `node tools/e2e/rodar.mjs` (26 jornadas) e `node tools/verificar.mjs` verdes.

## 3. Componente único em Regras e O que o Cofre aprendeu

**Revisar:** não — o usuário revisa a entrega inteira no PR final, pelos prints de cada etapa (decidido no preparar).

### Objetivo
O `app-rule-editor` vira o card único (ADR-0038, item 2): edita QUANDO e ENTÃO, valida, mostra a prévia, diz em uma
frase o que a regra faz e desde quando vale, e tem os modos autônomo (grava) e embutido (devolve o rascunho). Regras
e O que o Cofre aprendeu continuam com ele no modo autônomo, expandindo a linha.

### Onde mexe
- `front/src/app/rule/rule-form.ts`: passa a ser o **único** modelo da regra no front. Recebe de `correction.ts` o
  que é de regra: `AmountOp`, `AMOUNT_OPS`, `PAYEE_OPS`, `DESCRIPTION_OPS`, `MIN_PARTIAL_LENGTH`, `normalize`,
  `conditionParts`/`describeCondition` (a frase) e o que valida a condição. `RuleForm` ganha `payeeOp: 'this'`
  ("é o desta transação", para o favorecido sem cadastro, só oferecido quando a semente o traz) e `ruleOf` devolve,
  nesse caso, `payeeId: null` e `payeeOfTransaction: true` ao lado da regra.
- `front/src/app/transaction/correction.ts`: perde o que foi para o `rule-form.ts` e importa de lá (ainda é usado
  pela sidebar até a etapa 5).
- `front/src/app/rule/rule-editor.ts`, `.html`, `.css`: os modos, a frase, as condições em uso com "+ Condição ▾" e o
  teclado (abaixo).
- `front/src/app/rule/rule-list.*`, `front/src/app/rule/rules-page.*`, `front/src/app/learned/learned-page.*`: só o
  que a API do componente pedir (`mode` padrão autônomo).
- Specs: `rule-form.spec.ts` recebe os testes de comportamento de regra de `correction.spec.ts` (validação, rótulos,
  frase); `rule-editor.spec.ts` (novo); `rules-page.spec.ts` e `learned-page.spec.ts` seguem verdes.
- `tools/e2e/regra.e2e.mjs`, se um seletor mudar.

### Comportamentos
Specs (Vitest), em `rule-editor.spec.ts` e `rule-form.spec.ts`:

- **Validação**: as mensagens de hoje de `ruleOf` e as de `conditionError` que não existiam nele (o maior conjunto
  das duas, sem perder nenhuma afirmação).
- **Frase**: o topo do card diz em uma frase o que a regra faz ("Quando favorecido é Pessoa A, meio Pix e valor R$
  55,00 → nome Futebol, Hobbies › Futebol.") e acompanha cada mudança; numa regra existente, desde quando vale (o
  `stampText` de hoje) e que editar muda as outras que a seguem.
- **Condições em uso**: aparecem só as condições que a regra tem (de qualquer uma das oito: favorecido, descrição,
  meio, conta, documento, sentido, valor, dia), cada uma com × para tirar; "+ Condição ▾" abre um menu com as que
  faltam, e escolher uma a acrescenta com o valor padrão. Uma regra que vem com conta, documento ou sentido mostra
  essas condições.
- **Prévia**: uma só, recalculada com pausa enquanto se digita; por padrão pelo `/api/rules/preview`; com a entrada
  `preview` (uma função `(rule) => Observable<Preview>`), por ela. As já classificadas que mudariam ficam e são
  contadas à parte (ADR-0033).
- **Modo autônomo** (`mode="standalone"`, padrão): Criar/Salvar/Excluir gravam pelo `/api/rules` e emitem `saved`
  com o `batchId`, como hoje.
- **Modo embutido** (`mode="embedded"`): sem Salvar e sem Excluir; emite `draftChange` com
  `{ rule, payeeOfTransaction, adopt, aboveRuleId }` a cada mudança válida e `null` enquanto inválido; na prévia,
  oferece "Pôr acima" nas regras que continuam pegando e a escolha das escolhidas à mão que passam a seguir.
- **Toque**: com `touch`, os controles (seletores, campos, ×, meios, itens do menu) têm alvo de 44px.
- **Teclado**: Esc emite `cancel`; Ctrl+Enter (⌘+Enter no Mac) salva (autônomo) ou emite `submit` (embutido); com
  `autofocus`, o foco vai à primeira condição ao abrir.

Jornada: `tools/e2e/regra.e2e.mjs` verde.

### Decidido
- O componente continua `app-rule-editor` (`RuleEditor`), e o modelo continua `rule-form.ts`: menos troca de nome,
  e é o que Regras e Aprendeu já usam.
- Só condições em uso, com "+ Condição ▾" (não as oito sempre à vista, nem uma fileira de "+ X"): escolhido pelo
  usuário no canvas, depois da crítica de design.
- O "Pôr acima" e o `adopt` só no modo embutido: o `/api/rules` não os aceita (fora do escopo mudá-lo).
- Regras e Aprendeu não mudam de contêiner (a linha expandida).
- Desenho: artboards "Peça · Card de regra" e "Regras · a linha expande o card" do Cofre — App.

### Parar se
- Um teste de comportamento de `correction.spec.ts` ou `rule-form.spec.ts` não couber no modelo único sem mudar o que
  afirma.
- O card precisar saber de transação (carregar, ou decidir nome, anotação ou categoria dela) para algum dos modos.
- A frase do que a regra faz precisar de dado que o front não tem.

### Pronto quando
- `cd front && npm test`, `npm run lint`, `npm run format:check`.
- `cd back && mvn install` e `node tools/e2e/rodar.mjs` verdes.
- `node tools/verificar.mjs`.
- Prints da demonstração no PR (skill `comprovar-pr`): Regras com uma regra aberta e uma nova, o menu "+ Condição"
  aberto, e o Aprendeu com uma regra aberta, no desktop (1440×900) e no celular (`--celular`).

### Handoff

**Etapa 3 feita (PR de etapa, `Refs #295`).**

- **Feito:** `rule-form.ts` é o modelo único: recebeu de `correction.ts` `AmountOp`, `PayeeOp`, `DescriptionOp`, `AMOUNT_OPS`, `PAYEE_OPS`, `DESCRIPTION_OPS`, `MIN_PARTIAL_LENGTH`, `MAX_TITLE_LENGTH`, `normalize`, `RuleConditions`, `conditionParts` e `describeCondition` (as telas que só usavam `normalize`/`MAX_TITLE_LENGTH` passaram a importar de lá). `payeeOp: 'this'` entrou no `RuleForm`; `ruleOf` devolve `{ rule, payeeOfTransaction }`. Novos: `CONDITION_KINDS`, `isUsed`, `withCondition`, `withoutCondition` e `ruleDescription` (a frase). O `app-rule-editor` ganhou `mode` (`standalone`/`embedded`), `preview` (função de prévia do hospedeiro, com `payeeOfTransaction` e `aboveRuleId`), `touch`, `autofocus`, as saídas `draftChange` e `submit`, a frase no topo, só as condições em uso com "+ Condição ▾" e o ×, "Pôr acima" e a escolha das já classificadas/manuais no modo embutido, Esc e Ctrl+Enter. Regras e Aprendeu seguem no modo autônomo sem mudar de contêiner.
- **Decisões:** a condição que está na tela fica depois de esvaziada pela edição (só o × a tira); sem isso a linha sumia no meio da digitação. O Esc com o menu aberto só fecha o menu. O ENTÃO continua no card nos dois modos (o diálogo da etapa 4 decide se o esconde). `conditionParts` passou a dizer "descrição começa com" (dizia "contém").
- **Pegadinhas:** a entrada se chama `preview` (sem alias, o lint recusa), então o sinal da prévia virou `result`. Os testes de `correction.spec.ts` que dependem da transação (`conditionError`, `planSave`) ficaram lá: não cabem no modelo sem transação e saem com a etapa 5; no `rule-form.spec.ts` entraram os de `payeeOp: 'this'`, condições em uso e frase, e o `rule-editor.spec.ts` é novo. A jornada de acessibilidade do editor passou a acrescentar o Valor pelo "+ Condição".
- **Pendências:**
  - `Draft`/`PAYEE_OPS` da sidebar continuam na `correction.ts` até a etapa 5 → #295 etapa 5.
  - `normalize` e `MAX_TITLE_LENGTH` em `rule/` acoplam telas de outras áreas ao formulário de regra; um `shared/text.ts` seria mais limpo, mas o contrato manda `rule-form.ts` → descartada (o contrato fixa o lugar).
  - Prévia ao vivo do "Pôr acima" some por um instante (a prévia recalcula) → descartada (igual ao da sidebar de hoje).
- **Achados do `/code-review`:** corrigidos aqui a linha que sumia ao esvaziar a condição, "começa com" dito como "contém", Ctrl+Enter com regra inválida/exclusão pendente, estado preso quando `initial` muda, a poda do `adopt` que reemitia, o Esc/foco do menu e o `computed` de "todas adotadas".
- **Verificado:** `npm test` (433), `lint`, `format:check`, `mvn install` (back), `node tools/e2e/rodar.mjs` (27 jornadas) e `node tools/verificar.mjs` verdes. Prints no PR.

## 4. Diálogo de regra e a revisão

**Revisar:** não — o usuário revisa a entrega inteira no PR final, pelos prints de cada etapa (decidido no preparar).

### Objetivo
Um **diálogo de regra** hospeda o card no modo embutido e grava a correção da transação de onde a regra parte, com
escopo de regra. Na revisão, "Criar regra" (a sugestão) e "Definir uma regra… R" passam a abri-lo, no lugar da
sidebar da transação.

### Onde mexe
- `front/src/app/rule/rule-dialog.ts`, `.html`, `.css` (novo, `app-rule-dialog`): título, a linha da transação de
  origem (data, meio, favorecido, valor), a linha "Do banco" (descrição do banco e conta, dos fatos da transação), o
  card com `mode="embedded"` e `autofocus`, a prévia pelo `previewCorrection` da transação, Salvar (`correct` com
  `scope: 'RULE'`, `accountId`/`title`/`extraordinary` do ENTÃO do card, a regra, `payeeOfTransaction`, `adopt`,
  `aboveRuleId`) e Cancelar. Um serviço (`RuleDialogStore`, no molde do `TransactionDrawerStore`) abre e fecha o
  diálogo com a transação e a semente, e conta as gravações (`saved`).
- `front/src/app/app.html`: o `<app-rule-dialog />` ao lado do `<app-transaction-drawer />`.
- `front/src/app/review/review-page.ts`, `.html`: `openSuggestion` e `defineRule` abrem o diálogo; o `onKey` ignora os
  atalhos com ele aberto; depois de salvar, o mesmo caminho de hoje depois da sidebar (recarregar a fila e oferecer o
  desfazer), agora pelo `saved` do diálogo; ao fechar, o foco volta ao botão que o abriu.
- `front/src/app/transaction/transaction-drawer.ts` (`TransactionDrawerStore.open`): saem os parâmetros `suggestion`
  e `asRule`, que só a revisão usava, e o que os lia na sidebar.
- Specs: `rule-dialog.spec.ts` (novo) e `review-page.spec.ts`; `transaction-drawer.spec.ts` sem os casos de
  `asRule`/sugestão vinda da revisão (os de comportamento passam para o `rule-dialog.spec.ts`).
- `tools/e2e/revisar.e2e.mjs`: um passo novo que abre a regra com R, muda uma condição e salva.

### Comportamentos
- "Criar regra" abre o diálogo com a semente da sugestão (condições, categoria e nome dela); "Definir uma regra… R"
  abre com a semente da transação da vez (favorecido desta, valor e meio dela; a categoria do primeiro palpite, se
  houver).
- O diálogo mostra a transação de origem e o que veio do banco (descrição e conta).
- Salvar manda uma correção só; a transação da vez sai da fila se a regra a classifica; Z desfaz.
- Teclado: R abre com o foco na primeira condição; com ele aberto, nenhum atalho da fila responde; o foco fica no
  diálogo; Esc fecha sem salvar e o foco volta ao botão de origem; Ctrl+Enter salva.
- Celular (390×844): o diálogo ocupa a tela, com Salvar e Cancelar fixos embaixo, o card com `touch` e o ‹ voltando
  para a origem.
- Jornadas `revisar` (com o passo novo) e `acessibilidade` verdes.

### Decidido
- Diálogo (modal, centralizado, até 600px, com véu) e não sidebar: escolhido pelo usuário no canvas.
- Sempre escopo `RULE`, também para a sugestão de favorecido (que hoje vem como `PAYEE`): a semente é "favorecido
  desta → conta", e a correção de regra edita a regra seguida quando há uma.
- O diálogo é um componente só, aberto de qualquer tela por serviço; a etapa 5 o reaproveita na sidebar.
- Desenho: artboards "Peça · Diálogo de regra", "Revisar · Definir uma regra (R) e Criar regra" e "Celular · Diálogo
  de regra (tela cheia)" do Cofre — App.

### Parar se
- Gravar com escopo `RULE` a sugestão de favorecido gravar outra coisa que o `PAYEE` gravaria (por exemplo, uma regra
  a mais em vez de editar a do favorecido).
- O desfazer da revisão não alcançar o lote do diálogo sem mudar o back.
- Os fatos da transação ("Do banco") não estarem no que o front já carrega para a revisão.

### Pronto quando
- `cd front && npm test`, `npm run lint`, `npm run format:check`; `cd back && mvn install`; `node tools/e2e/rodar.mjs`.
- `grep -rn "asRule" front/src/app` não acha nada.
- `node tools/verificar.mjs`.
- Prints no PR: a revisão com o diálogo aberto pela sugestão e pelo R, no desktop e no celular; GIF do R → "+ Condição"
  → Ctrl+Enter → a fila andar.

### Handoff

**Etapa 4 feita (PR de etapa, `Refs #295`).**

- **Feito:** `rule/rule-dialog.ts` (`app-rule-dialog`, `RuleDialogStore`, `seedOf`, `correctionOf`): o card no modo embutido dentro de um diálogo modal (véu, até 600px, Tab preso, Esc fecha e devolve o foco, Ctrl+Enter salva), com a transação de origem, "Do banco" (descrição e conta do fato), a prévia pelo `previewCorrection` da transação e Salvar com `correct` de escopo `RULE` (a regra só com as condições; nome, categoria e fora da rotina à parte; `payeeOfTransaction`, `adopt`, `aboveRuleId`). No celular (≤760px) ocupa a tela, com ‹, Salvar e Cancelar fixos embaixo e o card com `touch`. A revisão abre o diálogo em "Criar regra" (semente da sugestão) e em R / "Definir uma regra…" (semente da transação: favorecido, valor e meio dela, no sentido dela, e a categoria do primeiro palpite); com ele aberto, os atalhos da fila não respondem; salvar recarrega a fila e o aviso oferece o desfazer. Saíram `suggestion`/`asRule` do `TransactionDrawerStore` e do `Subject`. No card embutido, saíram o rodapé (Cancelar) e o "Ligada" (o diálogo tem os botões, e a correção não leva `enabled`).
- **Decisões:** a semente da transação parte do favorecido cadastrado (`payee`) ou do "desta transação" (`this`); sem nome de contraparte, `any`. O sentido vem da transação (o seletor de categoria precisa dele). Se a transação já segue uma regra, o diálogo abre nela (a correção a edita), com o título "Regra que esta transação segue". A sugestão de favorecido (`PAYEE`) vira regra `RULE` com o favorecido e a categoria dela: não grava outra coisa que o `PAYEE` gravaria (o "Parar se" não disparou). O desfazer é o do `UndoService` (o aviso), o mesmo que a sidebar usava; o Z da revisão também o desfaz (o lote entra no histórico dela), e o aviso oferece o mesmo desfazer.
- **Pegadinhas:** o `onKey` da revisão consulta o `RuleDialogStore`, não mais o da sidebar. O Ctrl+Enter do card só trata o que é dele (`preventDefault`); o diálogo ignora o evento já tratado, para não salvar duas vezes.
- **Pendências:**
  - a sidebar ainda tem o "Sempre para" e o bloco de regra, e as sugestões dela aplicam no rascunho → #295 etapa 5.
  - o diálogo não foca o botão de origem se ele saiu da tela (a sugestão some ao salvar) → descartada (o foco cai no corpo, como na sidebar de hoje).
- **Achados do `/code-review`:** corrigidos aqui o fechar durante a gravação (a resposta fecharia o diálogo de outra transação), o listener do `matchMedia` sem remover e o cabeçalho de origem sem nome. Ficaram: o Z e o "Desfazer" do aviso apontam para o mesmo lote, e o segundo mostra a mensagem do back de lote já desfeito → descartada (sem perda de dado; o Z da revisão é pedido pelo contrato e o aviso é o desfazer de toda tela); o card não tenta de novo se uma leitura falha → descartada (fechar e abrir de novo basta; igual à sidebar); o valor exato como semente do R → descartada (é o contrato e o ADR-0038, e a pessoa vê e muda a condição antes de salvar); as sugestões da sidebar com caminho próprio → #295 etapa 5.
- **Verificado:** `npm test` (449), `lint`, `format:check`, `node tools/e2e/rodar.mjs` (28 jornadas, a nova de R incluída) e `node tools/verificar.mjs` verdes; o back não mudou nesta etapa.

## 5. A sidebar da transação sem "Sempre para"

**Revisar:** não — o usuário revisa a entrega inteira no PR final, pelos prints de cada etapa (decidido no preparar).

### Objetivo
A sidebar da transação (Transações, Mês, Recorrentes) passa a decidir só a transação: saem o "Lembrar: Só esta |
Sempre para" e o bloco QUANDO … ENTÃO …. No lugar, uma linha "Regra" diz qual regra a transação segue, com "Editar a
regra… R" ou "Criar regra…", que abre o diálogo de regra por cima da sidebar.

### Onde mexe
- `front/src/app/transaction/transaction-drawer.ts`, `.html`, `.css`: saem o segmentado "Lembrar", o bloco `.rule`
  (QUANDO/ENTÃO), a vista `tab === 'preview'` ("Ver o que muda ›") e o que só eles usavam; entra a linha "Regra" (a
  frase da regra seguida, pelo `describeCondition` do `rule-form.ts`, ou "Nenhuma regra decide esta transação") com o
  botão que abre o `RuleDialogStore`. As sugestões da sidebar ("Criar regra") também abrem o diálogo. R abre o
  diálogo quando o foco não está num campo.
- `front/src/app/transaction/correction.ts`: sai o que é de regra (`Draft` fica só com a decisão da transação: nome,
  anotação, categoria, fora da rotina); `planSave` grava sempre "só esta"; a semente da regra seguida passa a produzir
  um `RuleForm` para o diálogo. Se o arquivo ficar só com a decisão da transação, ele fica com esse nome.
- Specs: `transaction-drawer.spec.ts` e `correction.spec.ts` (o que sobra), com as afirmações de comportamento de
  hoje que continuam valendo; as de regra já foram para o `rule-form.spec.ts`/`rule-editor.spec.ts`/`rule-dialog.spec.ts`.
- `tools/e2e/transacoes.e2e.mjs` e `tools/e2e/mes.e2e.mjs`, se um seletor mudar.

### Comportamentos
- Mudar categoria, nome ou anotação na sidebar e salvar vale só para esta transação; se ela seguia uma regra, deixa de
  segui-la (o "Só esta" de hoje), e a dica diz isso.
- A linha "Regra" mostra a frase da regra seguida; "Editar a regra…" abre o diálogo com ela (todas as condições, conta,
  documento e sentido inclusive); sem regra, "Criar regra…" abre o diálogo com a semente da transação.
- O diálogo abre por cima da sidebar, que continua aberta; fechar ou salvar volta o foco para a sidebar, que recarrega
  a transação depois de salvar.
- Com alteração não salva na sidebar, abrir o diálogo pede para salvar ou descartar antes.
- Jornadas `transacoes` e `mes` verdes.

### Decidido
- Sem "Sempre para" na sidebar: a regra nasce da sugestão, do "Sempre para" da revisão, da tela de Regras e do
  diálogo; na sidebar, ela inflava a tela (usuário).
- O diálogo abre **por cima** da sidebar, que a #327 torna um painel não modal: um modal sobre um painel, não dois
  modais empilhados.
- Desenho: artboards "Transação aberta (painel, #295 e issue da sidebar)" e "Celular · Transação aberta" do Cofre —
  App.

### Parar se
- A #327 não estiver na `main` (a sidebar ainda é modal: o diálogo por cima empilharia dois modais).
- Algum fluxo de hoje só existir pelo "Sempre para" da sidebar (por exemplo, editar a regra do favorecido de uma
  transação que não está na revisão) e não couber no diálogo.

### Pronto quando
- `cd front && npm test`, `npm run lint`, `npm run format:check`; `cd back && mvn install`; `node tools/e2e/rodar.mjs`.
- `grep -n 'kw">QUANDO\|Sempre para' front/src/app/transaction/transaction-drawer.html` não acha nada.
- `node tools/verificar.mjs`.
- Prints no PR: a sidebar com a linha "Regra" numa transação que segue uma regra e numa sem regra, e o diálogo aberto
  por cima dela, no desktop e no celular.

### Handoff

**Etapa 5 feita (PR de etapa, `Refs #295`).**

- **Feito:** a sidebar (`transaction-drawer`) decide só a transação: saíram o segmentado "Lembrar", o bloco QUANDO … ENTÃO …, a vista "Ver o que muda" e o que só eles usavam (`adopt`, `above`, prévia, `mode`). No lugar entrou a linha **Regra**: a frase da regra seguida (`describeCondition`), "Segue o cadastro de X" quando não há regra com condição, ou "Nenhuma regra decide esta transação", com "Editar a regra…" / "Criar regra…" (e a tecla **R** fora de um campo) que abrem o `RuleDialogStore` por cima do painel; as sugestões da sidebar ("Criar regra") abrem o diálogo com a sugestão. O diálogo fechado ou salvo devolve o foco ao painel; salvar recarrega a transação e conta em `drawer.saved` (as listas recarregam). Com alteração não salva, abrir a regra pergunta "Salvar e abrir a regra / Descartar / Continuar editando". Com o diálogo aberto, o Esc, as setas e os atalhos do painel não respondem (são do diálogo). `correction.ts` ficou com a decisão da transação (`Draft` = nome, anotação, categoria, fora da rotina; `planSave` só monta `ONLY_THIS`); `SavePlan` foi para o `learned.ts`, onde o aviso o usa. A anotação agora vai na própria correção.
- **Decisões:** a dica "deixa de seguir a regra de X" aparece quando a transação seguia uma regra e há alteração; o aviso de categoria de antes de uma mudança no cadastro (`stale`) ficou sob a linha da regra. Os textos "para aplicar também, use a sidebar da transação" do card autônomo passaram a "edite a regra pela transação".
- **Pegadinhas:** o diálogo ficava sob a sidebar (o `--z-panel` vale mais que o `--z-dialog`): token `--z-dialog-over-panel` em `tokens.css` e `rule-dialog.css` → resolvida aqui; a regra só do favorecido (sem outra condição) aparece como "Todas de X" na linha Regra, não como texto vazio → resolvida aqui. O E2E `regra` (sidebar com as já classificadas) passou a abrir o diálogo pela linha "Regra"; o Ctrl+Enter logo depois de marcar uma já classificada corre contra o efeito do card (o rascunho sai num efeito), então a jornada espera dois quadros antes.
- **Pendências:**
  - o Esc com o menu de categorias do diálogo aberto e o foco ao fechar já eram da etapa 4 → descartada (nada mudou aqui).
  - o `PAYEE` continua no back e na revisão ("Sempre para" da fila), só a sidebar deixou de usá-lo → descartada (o contrato manda a sidebar, não o endpoint).
- **Achados do `/code-review`:** corrigidos aqui o Esc que o diálogo já tratou fechando também o painel, o "Salvar e abrir a regra" deixando a troca de transação armada, a dica "deixa de seguir a regra" aparecendo só com anotação e o R repetido com a pergunta aberta. Ficaram: o recarregar após o diálogo refaz o esqueleto do painel → descartada (o painel é pequeno e o estado volta do back); `planSave` mandar o título de quem tem nome vindo de regra → descartada (é o "Só esta" de antes, movido sem mudar); o aviso `stale` dentro de `ruleable` → descartada (sem contraparte não há favorecido cadastrado, igual a antes); a espera de dois quadros no E2E → descartada (o efeito do card roda no quadro seguinte; sem estado observável para esperar).
- **Verificado:** `npm test` (429), `lint`, `format:check`, `mvn install` (back, sem mudança), `node tools/e2e/rodar.mjs` (28 jornadas) e `node tools/verificar.mjs` verdes.

## 6. Artifact "Cofre — Fundamentos"

**Revisar:** não — o Cofre — App já foi atualizado no preparar; o Fundamentos registra as peças, e o PR final traz o
link.

### Objetivo
O Fundamentos (o design system) passa a ter o card de regra e o diálogo de regra como componentes, com os modos, o
teclado e o celular, a partir do Cofre — App e do que as etapas 3 a 5 fizeram.

### Onde mexe
- Artifact "Cofre — Fundamentos" (`https://claude.ai/artifact/EEiGTdQvBY7BVtUiPzq3x6`): os componentes "Card de regra"
  (modos, condições em uso com "+ Condição", frase, prévia, toque) e "Diálogo de regra" (quando usar: tarefa curta e
  focada sobre uma tela ou painel; teclado; tela cheia no celular).
- Artifact "Cofre — App": só se uma etapa tiver mudado algo do desenho (o Handoff diz o quê).
- Este plano: o Handoff com o que mudou em cada artifact.

### Comportamentos
- Cada artifact é lido (`Artifact`, `action: read`) antes de publicar, e publicado no mesmo URL.
- O texto do Fundamentos usa o vocabulário do ADR-0027 e cita o ADR-0038.

### Decidido
- O princípio dos painéis entra no Fundamentos: painel para olhar e corrigir itens de uma lista; diálogo para tarefa
  curta que cria ou edita algo derivado; página para destino próprio.

### Parar se
- A sessão não conseguir ler ou publicar os artifacts (sem a ferramenta, ou sem permissão): registrar no Handoff e
  parar; o usuário atualiza à mão.

### Pronto quando
- O Fundamentos publicado no mesmo URL, com os dois componentes; o link e um resumo no Handoff.
- `node tools/verificar.mjs`.

### Handoff

**Etapa 6 feita (PR de etapa, `Refs #295`).**

- **Feito:** o Fundamentos (https://claude.ai/artifact/EEiGTdQvBY7BVtUiPzq3x6, versão 33) ganhou os componentes **RuleCard** (condições em uso, "+ Condição", frase, prévia, modos, teclado, toque) e **RuleDialog** (quando usar, conteúdo, teclado, celular em tela cheia), cada um com README e preview; em *Comportamentos* entrou a seção "Regra: o card e o diálogo" (com o princípio painel/diálogo/página), a sidebar da transação trocou o "Lembrar" pela linha **Regra**, e a revisão passou a dizer que "Criar regra" e `R` abrem o diálogo. Cita o ADR-0038.
- **Decisões:** o "Lembrar" da *revisão* (categoria padrão, Só esta / Sempre para) continua no texto: a etapa só tirou o da sidebar. O Cofre — App não mudou nas etapas 3 a 5.
- **Pegadinhas:** o preview dos componentes usa só tokens e CSS inline (o bundle do sistema não tem as classes do card).
- **Pendências:** os previews são aproximações estáticas do card, não o componente real → descartada (o sistema documenta, o código é a fonte); o link do Fundamentos vai no PR final → resolvida (PR final, que traz o link, como manda o contrato).
- **Verificado:** `node tools/verificar.mjs` verde ("nada a apontar"); o artifact foi lido antes de publicar e usa o vocabulário do ADR-0027.
