# A regra nasce no diálogo

Issue: [#376](https://github.com/Arthur-Luciani/financas/issues/376). Decisões:
[ADR-0033](../adr/0033-classificacao-previsivel.md) (itens 2, 5 e 6, mudados pela #376) e
[ADR-0039](../adr/0039-favorecidos-que-pedem-regra.md) (item 4). Processo: [`processo.md`](processo.md), itens 4
(contrato e entrega) e 7 (o Piloto). Desenho: o artifact [Cofre — App](https://claude.ai/artifact/A1odyeBjAopdfj54MLrqWz),
quadros "Revisar (#262, #373)" e "Revisar · Criar regra (a sugestão e o link) (#373)", com a nota "Proposta (#373)".

Na revisão, escolher a categoria grava **só esta**; a regra nasce no diálogo de regra (ADR-0038), onde a pessoa
confere a prévia e confirma. Saem o "Lembrar a categoria" (L) e a caixa "Ao escolher" da pendente; fica uma sugestão
por vez com **Criar regra (R)** e, sem sugestão, o link **"Criar regra…" (R)**; o diálogo passa a se chamar "Criar
regra" e a semente sem sugestão é o favorecido e o sentido, sem valor e sem meio. A revisada perde o Lembrar: mudar a
categoria muda só ela. O back perde o que o modelo deixa sem uso. As etapas 1 e 2 (#374, #375) já entraram na `main`;
as três que faltam andam na branch `entrega/376-regra-no-dialogo`.

**Fora do escopo:** o celular; o formato do `SuggestionView` além de tirar o `reach` (`signature`, `kind`, `text` e
`command` ficam congelados, #372); o motor das sugestões (ADR-0040); o escopo `PAYEE` da correção, que a sugestão de
correção repetida ainda usa no `command` e a API continua aceitando; a marca de revisão (`ReviewMark`, o `how` das
decisões antigas "Sempre para" continua aparecendo); a sidebar da transação além da semente do diálogo; `deploy/` e
`installer/`. Os artifacts "Cofre — App" e "Cofre — Fundamentos" (o Segmented sai da revisão, o vocabulário "Criar
regra") não são mexidos pelas sessões: o usuário os atualiza na revisão da entrega.

| # | Etapa | Revisar |
|---|---|---|
| 1 | #374 (feita) | — |
| 2 | #375 (feita) | — |
| 3 | [Cartão novo no front](#3-cartão-novo-no-front) | sim |
| 4 | [Limpar o back sem uso](#4-limpar-o-back-sem-uso) | não |
| 5 | [A revisada sem o Lembrar](#5-a-revisada-sem-o-lembrar) | sim |

## 3. Cartão novo no front

**Revisar:** sim — é a mudança que o usuário precisa sentir na tela antes de a limpeza do back começar.

### Objetivo
Na pendente da revisão, escolher a categoria grava só esta; a regra se cria pelo diálogo, a partir da sugestão
(Criar regra, R) ou, sem sugestão, do link "Criar regra…" (R). O diálogo se chama "Criar regra" e abre, sem sugestão,
com o favorecido e o sentido da transação.

### Onde mexe
Front (`front/src/app/`):

- `review/review-page.html`, `review-page.ts`, `review-page.css`, o cartão da **pendente**:
  - saem o bloco `.remember` (o Segmented "Lembrar a categoria", L), a caixa `.effect` ("Ao escolher"), a etiqueta
    "sai junto" da lista "A revisar" e a nota `elsewhereNote` ("Saem junto também …"), com os sinais que só eles
    usam (`rememberOverride`, `rememberMode`, `remember`, `rememberOptions`, `canRemember`, `goingAlong`,
    `alikeElsewhere`, `effectTitle`, `effects`, `elsewhereNote`, `goesAlong`) e o CSS que ficar sem uso;
  - `choose` manda sempre `scope: 'ONLY_THIS'`;
  - a linha "Favorecido **X**" aparece quando o item tem `payeeName` (não nulo), em vez de `canRemember()`;
  - o cartão de sugestão: `Criar regra <kbd>R</kbd>` e "Não sugerir", como hoje;
  - o link `Definir uma regra… <kbd>R</kbd>` vira `Criar regra… <kbd>R</kbd>` e só aparece **sem sugestão**;
  - `openSuggestion` e `defineRule` viram um método só (`createRule`), que o R, o botão da sugestão e o link
    chamam: com sugestão, abre o diálogo com ela; sem, a partir da transação, com a categoria do primeiro palpite;
    o foco volta ao controle que abriu;
  - o Javadoc do `ReviewPage` (o Lembrar, o "Ao escolher", os atalhos: sai o L da pendente, R = criar regra).
- O cartão da **revisada** não muda nesta etapa (o Lembrar dela, o "Ao salvar" e o L nela ficam para a etapa 5).
- `review/effect.ts` e `effect.spec.ts`: saem `effectLines`, `effectTitle`, `elsewhere` e `elsewhereText`; o tipo
  `EffectLine`, que o `edit.ts` usa, vai para o `edit.ts`, e o `effect.ts` sai se ficar vazio.
- `transaction/learned.ts`: `reviewNotice` perde o `scope` e o ramo "Sempre para"; o aviso é "{nome} → {categoria}."
  com "Só esta." (e "Fora da rotina." quando marcado). `learned.spec.ts` acompanha.
- `transaction/category-picker.ts`: só o comentário do `targetChange` (não fala mais do "Ao escolher").
- `rule/rule-dialog.html`: o título sem regra seguida passa de "Definir uma regra" a "Criar regra" (editar continua
  "Regra de {nome}" ou "Regra desta transação").
- `rule/rule-dialog.ts`, `seedOf`: sem sugestão e sem regra seguida, a semente é o favorecido e o sentido da
  transação, com a categoria (`accountId` ou a da transação) e o fora da rotina dela, **sem** `channels` e **sem**
  `amountOp`/`amountA`/`amountB`; o ramo da sugestão do favorecido (sem regra) fica como está. O Javadoc acompanha.
- Specs: `review/review-page.spec.ts`, `rule/rule-dialog.spec.ts` (o `seedOf` e o título),
  `transaction/learned.spec.ts`, `review/effect.spec.ts`, e o `transaction/transaction-drawer.spec.ts` se algum caso
  afirmar a semente com valor ou meio.
- Jornadas (`tools/e2e/revisar.e2e.mjs`): a primeira ("classificar uma transação em Revisar e desfazer") deixa de
  ler o Lembrar, o "Ao escolher", o `alike` e o "sai junto", e afirma que escolher grava só esta (só ela sai da
  fila) e o desfazer volta; a do R ("definir uma regra com R na revisão…") passa a se chamar "criar uma regra com R
  na revisão…" e espera o título "Criar regra". O comentário do topo do arquivo acompanha.

Não mexe: o back (o `alike`, o `remember` e o `reach` continuam vindo e o front deixa de lê-los: são da etapa 4),
o `rule-editor` (a prévia já lista as pendentes que mudam e as escolhidas à mão que a regra casa), a sidebar da
transação além da semente, as jornadas da revisada (`tools/e2e/revisar.e2e.mjs`, "mudar uma revisada…") e
`acessibilidade.e2e.mjs`.

### Comportamentos
Specs do front (Vitest):

- `review-page.spec`: a pendente não tem "Lembrar a categoria" nem a caixa "Ao escolher" nem "sai junto"; escolher
  pelo palpite (↵), pelas alternativas (1, 2) e pela busca chama `classify` com `scope: 'ONLY_THIS'`; o aviso diz
  "Só esta." e o Z desfaz; o L na pendente não faz nada.
- `review-page.spec`: com sugestão, o cartão mostra "Criar regra" com R e não mostra o link; o R e o botão abrem o
  diálogo com a sugestão e `review: true`; sem sugestão, o link "Criar regra…" aparece, e o R e o link abrem o
  diálogo sem sugestão, com a categoria do primeiro palpite e `review: true`.
- `review-page.spec`: a linha "Favorecido" aparece com `payeeName` e some sem ele.
- `rule-dialog.spec`: `seedOf` sem sugestão e sem regra devolve o favorecido (cadastrado, "esta" ou qualquer) e o
  sentido, sem meio (`channels` vazio) e sem valor (`amountOp: 'none'`), com a categoria pedida ou a da transação;
  com sugestão e com regra seguida, como hoje. O título é "Criar regra" sem regra seguida e "Regra de …" com ela.
- `learned.spec`: o `reviewNotice` diz "{nome} → {categoria}." e "Só esta.", com "Fora da rotina." quando marcado.

Jornadas (`node tools/e2e/rodar.mjs`, sobre a demonstração): escolher grava só esta e o desfazer volta; o R abre o
diálogo "Criar regra", que decide pela revisão num lote só, marca a revisada e o desfazer volta.

### Decidido
- Tudo da proposta da #376 (modelo D da #373), decidido com o usuário.
- O desenho é o dos quadros "Revisar (#262, #373)" (a pendente com a sugestão e com o link) e "Revisar · Criar regra
  (a sugestão e o link) (#373)" (o diálogo aberto por cima, o aviso depois de salvar). Os valores dos quadros são do
  caso antigo da cafeteria: nos prints, compara-se o modelo da tela, não os valores (a demonstração agora sugere
  "R$ 8,50 a R$ 9,00 → Café").
- A semente favorecido + sentido vale também no "Criar regra…" da sidebar da transação: o `seedOf` é um só
  (decidido com o usuário no preparar).
- O ↵ fora da busca continua gravando a categoria apontada (o palpite sob o mouse ou com o foco, ou a marcada no
  seletor; sem nenhuma, o palpite): só a caixa que falava dela sai.
- O link "Criar regra…" não aparece junto da sugestão: com sugestão, o R e o botão dela abrem o diálogo; não há dois
  caminhos para o mesmo diálogo no cartão.
- A semente sem sugestão continua com a categoria do primeiro palpite: é o que a pessoa provavelmente quer, e o
  diálogo mostra a prévia antes de gravar.
- O front para de ler `alike`, `remember` (da pendente) e `reach` já nesta etapa; o `schema.d.ts` só muda na 4.
- Prints do `comprovar-pr` (desktop, 1366×768, demonstração): a pendente do café da cafeteria com a sugestão; uma
  pendente sem sugestão, com o link; o diálogo aberto pela sugestão; o diálogo aberto pelo link (título "Criar regra"
  e a semente sem valor nem meio); o aviso "Só esta" depois de escolher.

### Parar se
- A prévia do diálogo, aberta pela sugestão ou pelo link na demonstração, não mostrar as pendentes que saem ou as
  escolhidas à mão que a regra casa sem mudar o `rule-editor` ou o back.
- Algum teste da sidebar (`transaction-drawer.spec`, `regra.e2e.mjs`) só passar mudando o que afirma além da semente
  (o valor e o meio que deixam de vir).
- Tirar o Lembrar da pendente exigir mexer no cartão da revisada ou no back.

### Pronto quando
- `cd back && mvn install` verde (com `npm test`, `npm run lint` e `npm run format:check` do front).
- `node tools/e2e/rodar.mjs` verde.
- Os comportamentos acima nas specs e jornadas; `grep -rn "Definir uma regra\|Ao escolher\|rememberOverride"
  front/src/app` sem resultado fora das specs que afirmam a ausência.
- Prints do `comprovar-pr` no PR, com os estados do "Decidido".
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.** A pendente da revisão sem o Lembrar (L), sem a caixa "Ao escolher", sem "sai junto" e sem a nota
"Saem junto também"; `choose` manda sempre `ONLY_THIS`. A linha "Favorecido" vem de `payeeName`. Um só método,
`createRule` (R, botão da sugestão e link "Criar regra…", este só sem sugestão). O título do diálogo é "Criar regra".
`seedOf` sem sugestão e sem regra: favorecido + sentido, sem valor e sem meio. `reviewNotice` sem o ramo "Sempre
para". `effect.ts` e a spec saíram; `EffectLine` foi para o `edit.ts`. Specs e a jornada de `revisar.e2e.mjs`
acompanham (a do R se chama "criar uma regra com R…").

**Pendente / pegadinhas.**
- O L continua valendo só na revisada aberta (etapa 5); o front ainda recebe `alike`, `remember` e `reach`, sem ler
  os da pendente (etapa 4 os tira do back). → #376 etapa 4 (checklist da issue)
- A jornada "mudar uma revisada…" e o `doMesmoFavorecido` ainda leem `remember` da fila. → #376 etapas 4 e 5
- Os prints do `comprovar-pr` ficam num comentário do PR da etapa. → resolvida (PR da etapa)

## 4. Limpar o back sem uso

**Revisar:** não — limpeza coberta pelos testes de fluxo e pelo contrato; a tela não muda.

### Objetivo
O back deixa de calcular o que o modelo novo não usa: as pendentes que o "Sempre para" levaria (`alike`), o
`remember` das pendentes e o alcance da sugestão (`reach`), que rodava uma prévia da correção por sugestão.

### Onde mexe
Back (`back/src/main/java/dev/financas/classification/`):

- `application/review/ReviewUseCase.java`: `Item` perde `remember` e `alike`; `queue` perde a varredura (o
  `record Reach`, o mapa `reached` e a chamada a `classifier.reachedBy`); o `payee` continua o mesmo (o
  `remembersByDefault` e o `payeeName` privados ficam, porque a revisada e o `plan` ainda os usam). O Javadoc do `Item`
  acompanha.
- `web/correction/CorrectionController.java`: o `ReviewItem` perde `remember` e `alike` (o record `Alike` fica: a
  prévia da revisada ainda o usa até a etapa 5); `review(...)` acompanha.
- `application/suggestion/SuggestionsUseCase.java`: `RuleSuggestion` perde `reach`, e sai a chamada a
  `correct.preview` (e a dependência do caso de uso de correção, se ficar sem uso).
- `web/rule/RuleController.java`: `SuggestionView` perde `reach`.
- Contrato: `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados; as specs do front que montam
  `ReviewItem` ou `RuleSuggestion` com esses campos perdem-nos (o TypeScript recusa campo a mais).
- Testes: `ReviewFlowTest`, `SuggestionFlowTest` e os outros de `back/src/test` que afirmam `alike`, `remember` da
  fila ou `reach`.
- `tools/e2e`: o que ainda ler `remember` ou `alike` da fila (o `doMesmoFavorecido` do `suporte.mjs`, o preparo da
  jornada "mudar uma revisada…" em `revisar.e2e.mjs`) passa a usar o `payeeName` e o escopo `ONLY_THIS`, sem mudar o
  que a jornada afirma.
- `docs/dominio.md`: a frase "Cada item da fila já traz as pendentes, de qualquer mês, que o 'Sempre para' levaria
  junto…" e o que falar do Lembrar na revisão passam a descrever a fila de agora.

Não mexe: `Classifier.reachedBy` e `Classifier.reaches` (o `plan` da revisada ainda os usa até a etapa 5); a edição
da revisada (`EditCommand`, `ReviewedItem.remember`, `ReviewEditPreview`); o `Scope.PAYEE`; o `kind`, o `text`, a
`signature` e o `command` da sugestão.

### Comportamentos
Fluxos via HTTP (`FlowTest`):

- `GET /api/review?month=` devolve as pendentes sem `alike` e sem `remember`, com `payeeName`, `guesses` e o resto
  como hoje.
- `GET /api/rules/suggestions?transactionId=` devolve as sugestões sem `reach`, com `signature`, `kind`, `text` e
  `command` como hoje (os casos do `SuggestionFlowTest` continuam afirmando o mesmo).
- `ReviewMarkFlowTest` (a regra criada pelo diálogo da revisão marca a escolhida e as que saem junto, e o desfazer
  as devolve) continua verde sem mudar.
- `OpenApiContratoTest` e `NullableDaApiTest` verdes.

### Decidido
- O `payee` da pendente continua calculado como hoje (cadastrado ou o nome informado como o Cofre o mostra): a
  linha "Favorecido" e o texto do palpite dependem dele.
- O record `Alike` e o `Classifier.reachedBy` ficam até a etapa 5, que tira o último uso.
- A jornada que preparava uma decisão "Sempre para" pela API para depois mudá-la passa a preparar uma "só esta":
  ela é reescrita na etapa 5.

### Parar se
- Algum teste de fluxo só passar mudando o que ele afirma além de tirar `alike`, `remember` da fila ou `reach`.
- O ArchUnit ou o `NullableDaApiTest` reprovarem e a saída não for dentro dos arquivos acima.
- Alguma tela do front, além da revisão, ler `alike`, `remember` da fila ou `reach`.

### Pronto quando
- `cd back && mvn install` verde, com o contrato regenerado (`mvn test -Dtest=OpenApiContratoTest
  -Dcontrato.atualizar=true` em `back/`, `npm run api:gerar` em `front/`).
- `grep -n "alike\|reach" contrato/openapi.json` sem o `alike` do `ReviewItem` nem o `reach` do `SuggestionView`.
- `node tools/e2e/rodar.mjs` e `node tools/verificar.mjs` verdes.

### Handoff

**Feito.** `ReviewUseCase.Item` sem `remember` e `alike`, e a fila sem a varredura (`Reach`, `reached`, `reachedBy`);
`ReviewItem` (API) acompanha. `RuleSuggestion` e `SuggestionView` sem `reach`, e o `SuggestionsUseCase` sem a
dependência da correção (e sem a prévia por sugestão). Contrato e `schema.d.ts` regenerados. `ReviewFlowTest` e
`SuggestionFlowTest` afirmam a ausência de `alike`, `remember` e `reach`; `tools/e2e` (`doMesmoFavorecido`, o preparo da
jornada "mudar uma revisada…") usa `payeeName` e `ONLY_THIS`; a spec do front monta o `ReviewItem` sem os campos;
`docs/dominio.md` descreve a fila de agora.

**Pendente / pegadinhas.**
- Os testes de `ReviewFlowTest` compartilham o banco da classe e dependem da ordem (a do JUnit sai do nome do método):
  renomear o teste do "alike" fez o primeiro ver a tarifa dele. Mantive o nome antigo. → descartada (fora do escopo;
  trocar o nome é arriscado até alguém isolar o banco por teste)
- `reach` saiu também das fixtures de `transaction-drawer.spec.ts`. → resolvida aqui
- `Alike`, `Classifier.reachedBy` e o `remember` da revisada ficam para a etapa 5. → #376 etapa 5

## 5. A revisada sem o Lembrar

**Revisar:** sim — muda o que a pessoa vê ao mudar uma decisão, e a etapa tira do back o "Sempre para" da edição.

### Objetivo
O cartão da revisada fica sem o Lembrar: mudar a categoria muda só ela, com "Ao salvar" dizendo o que acontece. O
back da edição da revisada perde o "Sempre para" e o que só ele usava.

### Onde mexe
Front (`front/src/app/`):

- `review/review-page.html`, `.ts`, `.css`: no cartão da revisada saem o bloco `.remember` e o L; saem
  `editRememberOverride`, `editRememberMode`, `editRememberOptions`, `canRememberReviewed`, `wasRemembered`, o
  `Segmented` dos `imports` e o atalho `l` do `onKey`; `editChanged` passa a ser só "a categoria mudou";
  `previewReviewEdit` e `editReview` mandam só `{ accountId }`.
- `review/edit.ts` e `edit.spec.ts`: `editChanged` só compara a categoria; `editTitle` sem o Lembrar ("Mude a
  categoria para ver o que muda."); `editLines` com as linhas de "só esta": "Esta: A → B"; com regra do favorecido,
  "A regra de X continua levando para R"; sem regra e com favorecido, "Na próxima de X, eu pergunto de novo."; as do
  mesmo lote que ficam ("A que saiu junto (dd/mm) continua onde está"); "Nada mais já classificado muda."; o
  `editNotice` sem o ramo "Sempre para", terminando em "Só esta.".
- `api/types.ts`: o comentário do `ReviewEdit` (a mudança de uma revisada é só a categoria nova); o tipo vem do
  `schema.d.ts` regenerado.
- Specs: `review/review-page.spec.ts`, `review/edit.spec.ts`, `review/month-list.spec.ts` se mudar.

Back (`back/src/main/java/dev/financas/classification/`):

- `application/review/ReviewUseCase.java`: `EditCommand` perde `remember`; `EditPreview` fica com `staying`,
  `payee` e `ruleBefore` (saem `along`, `pending` e `ruleAfter`); `Edit` perde `along` e `leftTheQueue`; `Reviewed`
  perde `remember`; `plan` e `edit` só com o caminho "só esta" (escopo `ONLY_THIS`, sem `reapply`, `ReviewMark.edited`
  com `remember` falso e sem reagrupar); sai o que ficar sem uso (`decidingFor` se for o caso). Javadocs acompanham.
- `web/correction/CorrectionController.java`: `ReviewedItem` perde `remember`; `ReviewEditPreview` e
  `ReviewEditResponse` acompanham o caso de uso; o record `Alike` sai se ficar sem uso.
- `web/correction/ReviewEditRequest.java`: perde `remember`; o controller deixa de recusar o pedido sem ele.
- `domain/classifier/Classifier.java`: `reachedBy` e `reaches` saem se nada mais em `back/src/main` os usar, com os
  casos deles no `ClassifierTest`.
- Contrato: `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados.
- Testes: `ReviewEditFlowTest` (os casos de "Sempre para" saem; os de "só esta" ficam e ganham os abaixo),
  `ReviewFlowTest` e `ClassifierTest` no que afirmar o que saiu.

Jornadas e docs:

- `tools/e2e/revisar.e2e.mjs`, a jornada "mudar uma revisada…": muda a categoria de uma revisada, confere o "Ao
  salvar", salva, só ela muda, e o desfazer volta. `tools/e2e/acessibilidade.e2e.mjs`: o passo que liga "Sempre para"
  para o "Ao salvar" aparecer passa a só trocar a categoria.
- `docs/dominio.md`: o parágrafo da mudança de uma revisada (`ReviewUseCase.edit`) descreve só o "só esta".

Não mexe: a marca de revisão (`ReviewMark`, o `how` `PAYEE` das decisões antigas continua aparecendo como "sempre
para …" na lista), o `Scope.PAYEE` da correção, a pendente.

### Comportamentos
Fluxos via HTTP (`ReviewEditFlowTest`):

- `POST /api/review/{id}/edit/preview` com `{ accountId }` devolve as do mesmo lote que ficam (`staying`), o
  favorecido e a conta da regra do favorecido que decide a transação (`ruleBefore`, nula sem regra).
- `POST /api/review/{id}/edit` com `{ accountId }` muda só esta (passa a manual), as do mesmo lote ficam onde estão
  com a marca que tinham, a regra do favorecido fica como está, nenhuma pendente sai da fila, e o desfazer volta.
- Uma revisada que saiu junto (de "Sempre para" antigo ou de uma regra criada no diálogo) muda sozinha: a escolhida
  e as outras do grupo ficam.
- Uma revisada que uma regra classifica muda para manual, e a regra fica.
- `GET /api/review?month=` devolve as revisadas sem `remember`.

Specs do front:

- `edit.spec`: as linhas do "Ao salvar" com e sem regra do favorecido, com e sem as do lote que ficam, sem
  favorecido; o aviso termina em "Só esta.".
- `review-page.spec`: a revisada não tem Lembrar; trocar a categoria pede a prévia com `{ accountId }`, o Salvar
  liga, e salvar chama `editReview` com `{ accountId }`; voltar à categoria atual desliga o Salvar.

Jornadas: a jornada da revisada e a de acessibilidade verdes.

### Decidido
- Tudo da #376 ("A revisada: o mesmo cartão, sem o Lembrar. Mudar a categoria muda só ela"), decidido com o usuário.
- O back da edição perde o `remember` e o que só ele usava, com o contrato regenerado (decidido com o usuário no
  preparar): sem tela que o mande, ele seria código sem uso.
- O "Ao salvar" fica, só com as linhas de "só esta", como no quadro "Revisar (#262, #373)".
- A revisada que saiu junto de uma regra (o "em aberto" da nota do protótipo) muda sozinha, como qualquer
  revisada: a #376 diz que mudar a categoria muda só ela, e a regra se muda pelo diálogo.
- Prints do `comprovar-pr` (desktop, 1366×768, demonstração): uma revisada aberta sem mudança; a mesma com outra
  categoria e o "Ao salvar"; o aviso depois de salvar.

### Parar se
- Alguma tela além da revisão usar o `remember` da revisada ou o "Sempre para" da edição.
- Tirar o `remember` da edição exigir mudar a `ReviewMark` (o domínio ou a migração).
- `Classifier.reachedBy` ou `reaches` ainda tiverem uso fora do caminho que sai, e a saída não for deixá-los.

### Pronto quando
- `cd back && mvn install` verde, com o contrato regenerado (`mvn test -Dtest=OpenApiContratoTest
  -Dcontrato.atualizar=true` em `back/`, `npm run api:gerar` em `front/`).
- `node tools/e2e/rodar.mjs` verde.
- `grep -n "remember" contrato/openapi.json front/src/app/api/schema.d.ts` sem resultado, e `grep -rn "remember"
  front/src/app --include=*.ts` só nas specs que afirmam a ausência.
- Prints do `comprovar-pr` no PR, com os estados do "Decidido".
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.** A revisada sem o Lembrar: o cartão perde o bloco `.remember`, o L e o `Segmented`; `editChanged` compara só a
categoria; o "Ao salvar" fica com as linhas de "só esta" e o aviso termina em "Só esta.". O back da edição perde o
`remember` (`EditCommand`, `ReviewEditRequest`, `ReviewedItem`), o `along`, o `pending` e o `ruleAfter` da prévia e o
`along` e o `leftTheQueue` da resposta; `plan` e `edit` só têm o caminho `ONLY_THIS` (`ReviewMark.edited(id, false,
List.of())`). `Classifier.reachedBy` e `reaches` saíram com os casos do `ClassifierTest`; o record `Alike` fica (a
prévia ainda o usa para as do lote que ficam). Contrato e `schema.d.ts` regenerados (sem `remember` em nenhum dos
dois). `ReviewEditFlowTest` reescrito (só esta, a que saiu junto vira a escolhida, o fora da rotina fica, a que uma
regra classifica vira manual, a regra do favorecido de outra decisão fica, só a revisada muda), specs do front
(`edit.spec`, `review-page.spec`, `month-list.spec`), jornadas de `revisar` e `acessibilidade` e `docs/dominio.md`.

**Pendente / pegadinhas.**
- O `how` `PAYEE` das decisões antigas continua aparecendo como "sempre para …" na lista (a `ReviewMark` não mudou). →
  descartada (fora do escopo, decidido no preparar)
- O `Scope.PAYEE` da correção segue usado pela sugestão de correção repetida. → descartada (fora do escopo)
- O L na revisada agora não faz nada (a tecla só vale na pendente, e lá também não: tirada na etapa 3). → resolvida aqui
- Os prints do `comprovar-pr` ficam num comentário do PR da etapa. → resolvida (PR da etapa)
