# Um card de regra só, em todas as telas

Issue: [#295](https://github.com/Arthur-Luciani/financas/issues/295). Decisões:
[ADR-0038](../adr/0038-card-de-regra.md). Processo: [`processo.md`](processo.md), itens 4 (contrato e entrega) e 7
(o Piloto).

A regra tem dois desenhos e dois formatos: o `app-rule-editor` sobre o `RuleForm` (`rule-form.ts`), que fala a
regra de `/api/rules`, e o bloco QUANDO … ENTÃO … da sidebar da transação sobre o `Draft` (`correction.ts`), que fala
a regra relativa à transação da correção (`byPayee`, `sameAccount`, sentido fixo). Este plano deixa **um formato** (a
correção passa a receber a regra de `/api/rules`) e **um componente** (o `app-rule-editor`, com os modos autônomo e
embutido), usado em três contêineres: a linha da lista (Regras, O que o Cofre aprendeu), a sidebar da transação e
uma sidebar só de regra na revisão. As etapas andam na branch `entrega/295-card-de-regra`, todas com `Revisar:
não`: as de tela não têm `### Desenho` (não há prancheta do card novo nem `conferir-desenho`) e comprovam com prints
e GIF da demonstração no PR da etapa, que o usuário vê no PR final.

**Fora do escopo:** a #291 (favorecidos que pedem regra; usa o card depois); o `conferir-desenho` (etapa 8 da #299,
espera outra issue de tela); mudar o que o `/api/rules` aceita; regra que vale para várias transações escolhidas à
mão fora do `adopt` de hoje; `deploy/` e `installer/`.

| # | Etapa | Revisar |
|---|---|---|
| 1 | ADR (no PR deste plano) | feita |
| 2 | [A correção recebe a regra de `/api/rules`](#2-a-correção-recebe-a-regra-de-apirules) | não |
| 3 | [Componente único, os dois modos, em Regras e O que o Cofre aprendeu](#3-componente-único-os-dois-modos-em-regras-e-o-que-o-cofre-aprendeu) | não |
| 4 | [A sidebar da transação embute o card](#4-a-sidebar-da-transação-embute-o-card) | não |
| 5 | [Revisão: sidebar só de regra](#5-revisão-sidebar-só-de-regra) | não |
| 6 | [Artifacts "Cofre — App" e "Cofre — Fundamentos"](#6-artifacts-cofre--app-e-cofre--fundamentos) | não |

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

## 3. Componente único, os dois modos, em Regras e O que o Cofre aprendeu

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
  pela sidebar até a etapa 4).
- `front/src/app/rule/rule-editor.ts`, `.html`, `.css`: os modos e o resto abaixo.
- `front/src/app/rule/rule-list.*`, `front/src/app/rule/rules-page.*`, `front/src/app/learned/learned-page.*`: só o
  que a API do componente pedir (`mode` padrão autônomo).
- Specs: `rule-form.spec.ts` recebe os testes de comportamento de regra de `correction.spec.ts` (validação, rótulos,
  frase); `rule-editor.spec.ts` (novo); `rules-page.spec.ts` e `learned-page.spec.ts` seguem verdes.
- `tools/e2e/regra.e2e.mjs`, se um seletor mudar.

### Comportamentos
Specs (Vitest), em `rule-editor.spec.ts` e `rule-form.spec.ts`:

- **Validação**: as mensagens de hoje de `ruleOf` e as de `conditionError` que não existiam nele (o maior conjunto
  das duas, sem perder nenhuma afirmação).
- **Prévia**: uma só, recalculada com pausa enquanto se digita; por padrão pelo `/api/rules/preview`; com a entrada
  `preview` (uma função `(rule) => Observable<Preview>`), por ela.
- **Frase**: o card mostra em uma frase o que a regra faz ("Quando favorecido é Aurora e valor até R$ 50,00, vai para
  Mercado") e, numa regra existente, desde quando vale (o `stampText` de hoje).
- **Condições**: toda condição que a regra tem aparece (favorecido, descrição, meio, conta, documento, sentido,
  valor, dia), inclusive na semente vinda de uma regra.
- **Modo autônomo** (`mode="standalone"`, padrão): Criar/Salvar/Excluir gravam pelo `/api/rules` e emitem `saved`
  com o `batchId`, como hoje.
- **Modo embutido** (`mode="embedded"`): sem Salvar e sem Excluir; emite `draftChange` com
  `{ rule, payeeOfTransaction, adopt, aboveRuleId }` a cada mudança válida e `null` enquanto inválido; na prévia,
  oferece "Pôr acima" nas regras que continuam pegando e a escolha das escolhidas à mão que passam a seguir (o que a
  sidebar faz hoje). Com `then="host"`, o ENTÃO não aparece (é de quem hospeda).
- **Teclado**: Esc emite `cancel`; Ctrl+Enter salva (autônomo) ou emite `submit` (embutido); com `autofocus`, o
  foco vai à primeira condição ao abrir.

Jornada: `tools/e2e/regra.e2e.mjs` verde.

### Decidido
- O componente continua `app-rule-editor` (`RuleEditor`), e o modelo continua `rule-form.ts`: menos troca de nome,
  e é o que Regras e Aprendeu já usam.
- Rótulos das condições: os do `app-rule-editor` de hoje; o que só a sidebar tinha entra com o rótulo dela.
- O "Pôr acima" e o `adopt` só no modo embutido: o `/api/rules` não os aceita (fora do escopo mudá-lo).
- Regras e Aprendeu não mudam de contêiner (a linha expandida).

### Parar se
- Um teste de comportamento de `correction.spec.ts` ou `rule-form.spec.ts` não couber no modelo único sem mudar o que
  afirma.
- O card precisar saber de transação (carregar, ou decidir nome, anotação ou categoria dela) para algum dos modos.
- A frase do que a regra faz precisar de dado que o front não tem.

### Pronto quando
- `cd front && npm test`, `npm run lint`, `npm run format:check`.
- `cd back && mvn install` e `node tools/e2e/rodar.mjs` verdes.
- `node tools/verificar.mjs`.
- Prints da demonstração no PR (skill `comprovar-pr`): Regras com uma regra aberta e uma nova, e o Aprendeu com uma
  regra aberta, no desktop (1440×900) e no celular (`--celular`).

### Handoff

## 4. A sidebar da transação embute o card

**Revisar:** não — o usuário revisa a entrega inteira no PR final, pelos prints de cada etapa (decidido no preparar).

### Objetivo
Na sidebar da transação (aberta de Transações, Mês e Recorrentes), o "Lembrar: Sempre para" passa a mostrar o card no
modo embutido no lugar do bloco QUANDO … ENTÃO … de hoje. A sidebar continua gravando a regra junto com a decisão da
transação, num lote só.

### Onde mexe
- `front/src/app/transaction/transaction-drawer.ts`, `.html`, `.css`: o bloco `.rule` (QUANDO/ENTÃO) e a vista
  `tab === 'preview'` ("Ver o que muda ›") saem; entra `<app-rule-editor mode="embedded" then="host">`, com a
  semente da transação (abaixo), a prévia pelo `previewCorrection` e o rascunho que ele emite indo para a correção.
  As sugestões da sidebar ("Criar regra") semeiam o card.
- `front/src/app/transaction/correction.ts`: sai o que é de regra (`Draft` fica só com a decisão da transação:
  nome, anotação, categoria, fora da rotina, modo); a semente (`startDraft`, `draftFromSuggestion`, a regra seguida)
  passa a produzir um `RuleForm`.
- `front/src/app/transaction/transaction-drawer.css`: no celular (`max-width: 760px`), a sidebar em tela cheia com
  Salvar e Cancelar fixos embaixo (ADR-0038, item 4).
- Specs: `transaction-drawer.spec.ts` e `correction.spec.ts` (o que sobra), com as afirmações de comportamento de
  hoje; as de regra já foram para o `rule-form.spec.ts`/`rule-editor.spec.ts` na etapa 3.
- `tools/e2e/transacoes.e2e.mjs` e `tools/e2e/mes.e2e.mjs`, se um seletor mudar.

### Comportamentos
- Semente: a transação que segue uma regra abre o card com a regra seguida, **todas** as condições dela à vista
  (conta, documento e sentido inclusive); sem regra, as condições de hoje (favorecido desta, o valor e o dia
  oferecidos, a descrição do banco), com `payeeOp: 'this'` quando o favorecido não é cadastrado.
- O ENTÃO do card é o da sidebar: mudar a categoria ou o nome na sidebar muda a prévia.
- Salvar com "Sempre para" manda uma correção só, com a regra do card, o `adopt` e o "pôr acima" pedidos na prévia;
  o desfazer volta tudo.
- "Só esta" não mostra o card.
- Esc fecha a sidebar (com o seletor de categoria fechado), como hoje.
- Jornadas `transacoes` e `mes` verdes; spec do celular (tela cheia) por classe ou media query no CSS conferida no
  print.

### Decidido
- O card fica no lugar do bloco de hoje, dentro da aba "Transação": sem aba "Regra" nova.
- A prévia é a do card (pelo `previewCorrection`), e a vista separada "Ver o que muda" sai.
- O ENTÃO é da sidebar (`then="host"`): a categoria e o nome da transação são os da regra, como hoje.
- O `TransactionDrawerStore.open` não muda nesta etapa (a revisão ainda o usa com sugestão até a etapa 5).

### Parar se
- O fluxo de "Sempre para" com só o favorecido (escopo `PAYEE`, que cria ou edita a regra do favorecido) não couber
  no card sem mudar o que ele grava.
- A tela cheia no celular pedir mexer no layout do app fora da sidebar.
- Uma afirmação de comportamento da sidebar de hoje só passar mudando o que ela afirma.

### Pronto quando
- `cd front && npm test`, `npm run lint`, `npm run format:check`; `cd back && mvn install`; `node tools/e2e/rodar.mjs`.
- `grep -n "kw\">QUANDO" front/src/app/transaction/transaction-drawer.html` não acha nada (o bloco duplicado saiu).
- `node tools/verificar.mjs`.
- Prints no PR: a sidebar com "Sempre para" numa transação que segue uma regra com conta ou sentido (as condições
  aparecem) e numa sem regra, no desktop e no celular; GIF curto de mudar uma condição e ver a prévia mudar.

### Handoff

## 5. Revisão: sidebar só de regra

**Revisar:** não — o usuário revisa a entrega inteira no PR final, pelos prints de cada etapa (decidido no preparar).

### Objetivo
Na revisão, "Criar regra" (a sugestão) e "Definir uma regra… R" abrem uma sidebar só de regra, à direita, por cima
da coluna "O mês", com o card no modo embutido e o ENTÃO no card. Salvar grava a correção da transação da vez com
escopo de regra (ADR-0038, itens 2 a 4).

### Onde mexe
- `front/src/app/review/rule-sidebar.ts`, `.html`, `.css` (novo, `app-rule-sidebar`): a casca da sidebar (a mesma
  largura e animação da sidebar da transação, tela cheia no celular), o card com `mode="embedded"`, a prévia pelo
  `previewCorrection` da transação da vez, Salvar (`correct` com `scope: 'RULE'`, `accountId`/`title`/`extraordinary`
  do ENTÃO do card, a regra, `payeeOfTransaction`, `adopt`, `aboveRuleId`) e Cancelar.
- `front/src/app/review/review-page.ts`, `.html`: `openSuggestion` e `defineRule` abrem a sidebar de regra; o `onKey`
  ignora os atalhos com ela aberta; depois de salvar, o mesmo caminho de hoje depois da sidebar (recarregar a fila e
  oferecer o desfazer); o foco volta ao "Definir uma regra…" ao fechar.
- `front/src/app/transaction/transaction-drawer.ts` (`TransactionDrawerStore.open`): saem os parâmetros
  `suggestion` e `asRule`, que só a revisão usava, e o que os lia na sidebar.
- Specs: `review-page.spec.ts` e `rule-sidebar.spec.ts` (novo); `transaction-drawer.spec.ts` sem os casos de
  `asRule`/sugestão vinda da revisão (os de comportamento passam para o `rule-sidebar.spec.ts`).
- `tools/e2e/revisar.e2e.mjs`: um passo novo que abre a regra com R, muda uma condição e salva.

### Comportamentos
- "Criar regra" abre a sidebar de regra com a semente da sugestão (condições, categoria e nome dela); "Definir uma
  regra… R" abre com a semente da transação da vez (a da sidebar da transação na etapa 4) e a categoria do primeiro
  palpite, se houver.
- A sidebar não mostra nome, anotação nem a categoria da transação fora do ENTÃO do card.
- Salvar manda uma correção só; a transação da vez sai da fila se a regra a classifica; Z desfaz.
- Teclado: R abre com o foco na primeira condição; com ela aberta, nenhum atalho da fila responde; Esc fecha sem
  salvar e o foco volta ao "Definir uma regra…"; Ctrl+Enter salva.
- Celular (390×844): a sidebar ocupa a tela, com Salvar e Cancelar fixos embaixo.
- Jornadas `revisar` (com o passo novo) e `acessibilidade` verdes.

### Decidido
- Sempre escopo `RULE` na sidebar de regra, também para a sugestão de favorecido (que hoje vem como `PAYEE`): a
  semente é "favorecido desta → conta", e a correção de regra edita a regra seguida quando há uma.
- Sidebar própria (`app-rule-sidebar`) e não a sidebar da transação num modo "só regra": a da transação carrega e
  decide a transação, e esta só hospeda o card.
- O "Criar regra" da sugestão deixa de abrir a sidebar da transação.

### Parar se
- Gravar com escopo `RULE` a sugestão de favorecido gravar outra coisa que o `PAYEE` gravaria (por exemplo, uma regra
  a mais em vez de editar a do favorecido).
- O desfazer da revisão não alcançar o lote da sidebar de regra sem mudar o back.
- A sidebar de regra cobrir o card da vez em alguma largura de desktop (≥ 1024px).

### Pronto quando
- `cd front && npm test`, `npm run lint`, `npm run format:check`; `cd back && mvn install`; `node tools/e2e/rodar.mjs`.
- `grep -rn "asRule" front/src/app` não acha nada.
- `node tools/verificar.mjs`.
- Prints no PR: a revisão com a sidebar de regra aberta pela sugestão e pelo R, no desktop e no celular; GIF do R →
  mudar uma condição → Ctrl+Enter → a fila andar.

### Handoff

## 6. Artifacts "Cofre — App" e "Cofre — Fundamentos"

**Revisar:** não — os artifacts registram o que as etapas 3 a 5 fizeram; o PR final traz os links.

### Objetivo
O protótipo e as diretrizes passam a mostrar o card de regra como ficou: os três contêineres, a sidebar de regra da
revisão, o teclado e o celular.

### Onde mexe
- Artifact "Cofre — App" (`https://claude.ai/artifact/A1odyeBjAopdfj54MLrqWz`): as telas Revisar (sidebar de regra),
  a sidebar da transação ("Sempre para" com o card) e Regras, pelo que está na entrega (os prints das etapas 3 a 5
  são a referência).
- Artifact "Cofre — Fundamentos" (`https://claude.ai/artifact/EEiGTdQvBY7BVtUiPzq3x6`): o componente de regra (os
  modos, onde abre, o teclado R/Esc/Ctrl+Enter, o celular).
- `docs/adr/0027-navegacao-historia-e-vocabulario.md`: uma linha no item 6 (o protótipo como referência) apontando
  para o ADR-0038, se o vocabulário mudou.
- Este plano: o Handoff com o que mudou em cada artifact.

### Comportamentos
- Cada artifact é lido (`Artifact`, `action: read`) antes de publicar, e publicado no mesmo URL (sem artifact novo).
- O texto do Fundamentos usa o vocabulário do ADR-0027.

### Decidido
- O artifact segue o código, não o contrário: diferença entre o protótipo e o que ficou muda o protótipo.

### Parar se
- A sessão não conseguir ler ou publicar os artifacts (sem a ferramenta, ou sem permissão): registrar no Handoff e
  parar; o usuário atualiza à mão.
- O protótipo tiver telas que contradizem o ADR-0038 fora do que este plano mudou.

### Pronto quando
- Os dois artifacts publicados nos mesmos URLs, com o card de regra; os links e um resumo do que mudou no Handoff.
- `node tools/verificar.mjs`.

### Handoff
