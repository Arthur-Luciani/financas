# Regras por especificidade: a categoria padrão e o "sou eu" viram regras

Issue: [#293](https://github.com/Arthur-Luciani/financas/issues/293). Decisões:
[ADR-0036](../adr/0036-regras-por-especificidade.md), com o complemento de 2026-10-27 (o "sou eu" deixa de ser
um conceito). Processo: [`processo.md`](processo.md), itens 4 (contrato e entrega) e 7 (o Piloto).

O Cofre decidia a conta de uma transação por três mecanismos (regras, "sou eu" e categoria padrão do
favorecido). As etapas 1 a 3 já estão na `main`, pelo fluxo antigo: o ADR-0036 (#296), a ordem por
especificidade com desempate manual (#297) e a migração V9, em que a categoria padrão e o "sou eu" viraram
regras e o `Classifier` perdeu os dois degraus (#298). Este plano é o contrato das duas etapas que faltam, que
andam no Piloto, na branch `entrega/293-regras-por-especificidade`.

Até aqui ficaram **duas fontes**: o `Payee` ainda carrega `defaultAccountId` e `self`, e o `PayeeRules.sync`
deriva as regras deles. A etapa 4 deixa só as regras. Com ela, o **"sou eu" deixa de existir como conceito**:
uma regra "favorecido é X → conta sua" já é uma transferência, e nada no código reconhece o "sou eu".

**Fora do escopo:** apagar as colunas `payee.default_account_id` e `payee.self` (#294); o card único de regra e a
tela de regras (#295); a #291; apelido como ação de regra; juntar em uma só as regras de direção que a V9 criou.

| # | Etapa | Revisar |
|---|---|---|
| 1 | ADR (#296) | feita |
| 2 | Ordem por especificidade (#297) | feita |
| 3 | Migração V9 e o `Classifier` sem os dois degraus (#298) | feita |
| 4 | ["Sempre para" cria ou edita a regra; prévia e alcance unificados](#4-sempre-para-cria-ou-edita-a-regra-prévia-e-alcance-unificados) | sim |
| 5 | [Docs](#5-docs) | não |

## 4. "Sempre para" cria ou edita a regra; prévia e alcance unificados

**Revisar:** sim — muda o "Sempre para" na sidebar e na revisão, a tela "O que o Cofre aprendeu" (sai a
caixinha "Sou eu") e o desfazer de lotes antigos: o usuário precisa sentir isso antes da etapa de docs.

### Objetivo

A regra passa a ser a única fonte da conta de um favorecido. Com "Sempre para", na revisão e na sidebar, e com a
conta escolhida na tela "O que o Cofre aprendeu", o Cofre cria ou edita uma regra, com a prévia de regra de
sempre. O "sou eu" some do código, da API e da tela: quem quer transferência escolhe uma conta sua, como
escolheria uma categoria.

### Onde mexe

Back (`back/src/main/java/dev/financas/`):

- `classification/domain/payee/Payee.java`: saem `defaultAccountId`, `self`, `withDefaultAccount`, `markSelf`,
  `unmarkSelf` e a parte deles em `merge` e em `sameCadastro`/`equals`. Ficam identificadores, apelido e datas.
- `classification/domain/rule/PayeeRules.java`: sai o `Kind` (`DEFAULT`, `SELF_OUT`, `SELF_IN`), `wanted`,
  `sync`, `isSelf` e o `Plan`. Fica (ou é renomeado) o reconhecimento da **regra do favorecido**: condição só de
  favorecido, com ou sem direção, e só uma conta como ação. Também ficam a regra do favorecido que **decide uma
  transação** e a **conta mostrada** do favorecido (ver "Decidido").
- `classification/domain/classifier/Classifier.java`: saem `reachedByDefault`, `reachesDefault`,
  `reachesDefaultHere` e `withDraft`. O alcance passa a vir do `RulePreview`.
- `classification/domain/preview/RulePreview.java`: passa a ser o único caminho da prévia, também para o
  "Sempre para".
- `classification/domain/guess/CategoryGuesses.java` e `classification/domain/suggestion/RuleSuggestions.java`: os
  filtros de "sou eu" (`group.self`, `PayeeRules.isSelf`) viram filtro pela **classe da conta** da regra (conta
  sua, de ativo ou passivo, não é categoria). `RuleSuggestions` usa a conta mostrada do favorecido no lugar de
  `PayeeRules.defaultAccount`.
- `classification/application/correction/CorrectTransactionUseCase.java`: o escopo `PAYEE` grava a regra do
  favorecido (pelo `RuleRepository`/`EditRulesUseCase`) no lugar de `editPayees.save(payeeDefault(...))`. A
  prévia `PAYEE` monta o rascunho da regra e chama o mesmo `RulePreview.of` do escopo `RULE`. Saem `withPayee`,
  `payeeDefault` (o apelido continua) e `PREVIEW_PAYEE_ID` (se o rascunho de favorecido ainda for preciso, ele
  fica só para resolver a contraparte). A prévia do `aboveRuleId` passa a usar `RuleOrder.above`, como a
  gravação.
- `classification/application/review/ReviewUseCase.java`: `queue` (as `alike`) e `plan` (`along`, `staying`,
  `pending`) usam o alcance da regra do favorecido pelo `RulePreview`. `defaultBefore` e `defaultAfter` vêm da
  conta mostrada (antes) e da conta pedida (depois).
- `classification/application/payee/EditPayeesUseCase.java`: sai `syncRules`. `Changes` perde `self`; `update`
  troca o apelido no favorecido e cria, edita ou apaga a regra do favorecido. `save` deixa de conferir a conta
  padrão; a conferência "conta das transações dele" passa para a regra do favorecido e vale no `update`, no
  "Sempre para", no `merge` e no `addName`. `merge` passa as regras do absorvido para o que fica (ver
  "Decidido").
- `classification/application/payee/ListPayeesUseCase.java` (`Entry` sem `self`; `defaultAccountId` = conta
  mostrada) e `classification/application/resolution/GetResolutionUseCase.java` (a conta mostrada no lugar de
  `Payee::defaultAccountId`).
- `classification/web/payee/PayeeController.java`: `PayeeView` e `PayeeEntry` sem `self`; `UpdateRequest` sem
  `self`. O `CorrectionController` não muda de forma.
- `classification/infra/payee/JdbcPayeeRepository.java`: para de ler e gravar `default_account_id` e `self`. As
  colunas ficam com o que têm (a #294 recria a tabela).
- `classification/infra/payee/TrackedPayees.java`: `PayeeSnapshot` sem os dois campos (a fotografia antiga, que
  os tem, ainda é lida); sai a conferência de conta no `restore`.
- `boot/application/demo/DemoCadastro.java` (o `PayeeSpec` com `self` vira a regra do favorecido para "Contas
  próprias não acompanhadas", ou para a conta da spec) e `boot/application/migration/MigrateFromV0UseCase.java`
  (o "sou eu" do app antigo vira a mesma regra, para "Contas próprias não acompanhadas").

Contrato e front:

- `contrato/openapi.json` e `front/src/app/api/schema.d.ts`, regenerados (sai `self`).
- `front/src/app/learned/` (`learned-page.ts`, `.html`, `.css`, `learned.ts` e as specs): sai a caixinha "Sou
  eu", a tag "Sou eu" e o `self` do rascunho. O campo "Categoria padrão" vira **"Sempre para"** e oferece as
  categorias e as contas suas (menos as dos fatos do favorecido, `factAccountIds`). O filtro "sem categoria
  padrão" (`learned.ts`) passa a ser só `defaultAccountId === null`.
- `front/src/app/api/classification-api.ts` (`updatePayee` sem `self`) e `front/src/app/shared/ui/tag.ts` (o
  exemplo "sou eu" do comentário).
- `tools/e2e/padronizar.e2e.mjs` (o `PUT` sem `self`).

Não mexe: migrações Flyway (nenhuma nova; a V9 não é editada), a forma do `CorrectionController`, a sidebar e a
revisão no front (só o texto que vem do back), `deploy/` e `installer/`.

### Comportamentos

Domínio (TDD, sem mocks), em `back/src/test/java/dev/financas/classification/domain/`:

- A regra do favorecido é reconhecida pela forma (condição só de favorecido, com ou sem direção; ação só de
  conta, sem nome e sem fora da rotina). Uma regra com outra condição ou com nome não é regra do favorecido.
- Regra do favorecido que decide a transação: entre as do favorecido que casam com ela (a de direção só na
  direção dela), a primeira na ordem efetiva.
- Conta mostrada do favorecido: a da regra sem direção; sem ela, a conta comum das regras de saída e de entrada
  quando as duas existem e apontam para a mesma conta; senão, nenhuma.
- Palpites e sugestões: uma regra do favorecido para uma conta sua (ativo ou passivo) não vira palpite de
  categoria nem base de sugestão, pela classe da conta, sem olhar se o favorecido "é sou eu".
- `Payee.merge` só junta identificadores e apelido.
- Os testes que hoje afirmam `Kind`, `sync`, `isSelf`, `markSelf`, `reachedByDefault` (`PayeeRulesTest`,
  `PayeeTest`, `ClassifierTest`, `CadastroComRegras`) são reescritos para o enunciado acima ou saem com o código.
  O `PayeeRulesEquivalenceTest` (a V9) continua passando: ele trata da migração e não do `sync`. Se depender do
  `sync`, a parte da migração fica e a outra sai.
- jqwik (`ClassificationPropertyTest`): desfazer o lote de um "Sempre para" volta as regras e as transações ao que
  eram; repetir o mesmo "Sempre para" não muda nada (idempotência).

Fluxos via HTTP (`FlowTest`), em `back/src/test/java/dev/financas/classification/web/`:

- "Sempre para" na revisão (`ReviewFlowTest`) e na sidebar (`CorrectionFlowTest`): sem regra do favorecido,
  cria "favorecido é X → conta", abaixo das regras existentes no desempate. Com uma, edita a que decide a
  transação. Em todos os casos, a prévia (`preview`) lista exatamente as transações que a gravação muda e as
  pendentes que saem da fila.
- "Sempre para" com uma conta sua: aceito; a transação vira transferência (saída e entrada) sem marca nenhuma no
  favorecido. "Sempre para" com a conta do próprio fato: recusado, na prévia e na gravação, com a mensagem de
  hoje.
- Favorecido com as duas regras de direção (as da V9) e "Sempre para Mercado" numa saída: só a regra da saída
  muda; a da entrada fica.
- Prévia com "acima de X" igual à gravação, inclusive num empate de prioridade.
- Mudança de uma revisada (`ReviewEditFlowTest`): "Sempre para" edita a regra; "Só esta" não mexe nela;
  `defaultBefore`/`defaultAfter` batem com a regra antes e depois.
- Tela de favorecidos (`PayeesFlowTest`): o `PUT` com `defaultAccountId` cria, edita ou apaga a regra sem
  direção. Num favorecido com as duas regras de direção para a mesma conta, o `PUT` com outra conta as troca por
  uma regra sem direção. A view devolve a conta mostrada e não tem `self`.
- Juntar favorecidos: as regras do absorvido passam para o que fica; a regra do favorecido do absorvido de uma
  direção que o que fica já cobre sai.
- Desfazer um lote de antes desta etapa que mudou a categoria padrão ou o "sou eu" de um favorecido
  (`CadastroDatesFlowTest` ou novo): o desfazer funciona e restaura o favorecido (apelido, identificadores); a
  classificação não muda por ele.
- `SelfAndIncomeFlowTest` e `MigrateFromV0FlowTest`: reescritos sem "sou eu" no favorecido, afirmando as regras.

Front e jornadas:

- `learned-page.spec.ts` e `learned.spec.ts`: sem a caixinha e a tag; o select de "Sempre para" tem as contas
  suas; o rascunho manda só `nickname` e `defaultAccountId`.
- `node tools/e2e/rodar.mjs` verde (as jornadas e o axe).

### Decidido

- **O "sou eu" não é um conceito** (usuário, 2026-10-27): nada no código o reconhece. Uma regra para uma conta sua
  é uma transferência pela classe da conta (ADR-0014). Os filtros que pulavam o "sou eu" passam a olhar a classe
  da conta. Fica registrado no ADR-0036, no complemento do Status.
- **`defaultAccountId` e `self` saem do `Payee`** (usuário): as regras são a única fonte. As colunas ficam
  paradas até a #294, porque apagar coluna é recriar a tabela.
- **A caixinha "Sou eu" e o `self` da API saem nesta etapa** (usuário), em vez de esperar a #295. O
  `openapi.json` e o `schema.d.ts` mudam no mesmo PR (ADR-0032).
- **"Sempre para" aceita qualquer conta que classifica** (categoria ou conta sua). A única recusa é a geral: a
  conta de um fato do favorecido.
- **"Sempre para" edita a regra do favorecido que decide esta transação; sem ela, cria uma sem direção.** É o
  que aconteceria editando a regra à mão. Um favorecido com regras de direção pode ficar com contas diferentes
  na saída e na entrada.
- **A regra nova do favorecido entra abaixo das existentes** no desempate (`priority` = maior + 1), como no
  `sync` e na V9: repete o "sempre abaixo das regras" da categoria padrão.
- **A conta mostrada** (a view do favorecido, `defaultBefore`, a resolução da sidebar) é a da regra sem direção;
  sem ela, a das duas regras de direção quando apontam para a mesma conta. Assim os favorecidos que a V9 migrou
  continuam com a conta na tela. Na tela de favorecidos, salvar uma conta troca as regras de direção por uma sem
  direção. As regras de direção só se juntam quando a pessoa edita, e a migração não mexe nelas.
- **Juntar favorecidos**: as regras com a condição do absorvido passam para o que fica, como hoje. Uma regra do
  favorecido do absorvido sai se o que fica já tem uma que cobre a mesma direção (a sem direção cobre as duas):
  o que fica prevalece, como no `Payee.merge` de antes.
- **O desfazer só restaura fotografias** (ADR-0033, item 3, e ADR-0036, item 10). Desfazer um lote de antes
  desta etapa que só mudou a categoria padrão no favorecido não muda mais a classificação. É uma diferença
  deliberada: o PR a lista. Os lotes da etapa 3 em diante já gravaram as regras junto e voltam inteiros.
- **O rótulo "Categoria padrão" vira "Sempre para"** na tela "O que o Cofre aprendeu", o mesmo da revisão e da
  sidebar, porque agora vale também para conta sua.
- **"Só esta" não mexe na regra** (ADR-0036, item 5), como já está.
- **Desenho** (era a seção `### Desenho`, que saiu do contrato com a #517): sem prancheta nova: a tela "O que o
  Cofre aprendeu" (`/aprendido`) com o detalhe de um favorecido aberto, em 390 e 1280 px. Comparar antes e depois:
  sem a caixinha "Sou eu" e sem a tag; o campo "Sempre para" com as contas suas no select; o favorecido "Eu mesma
  (poupança)" da demonstração com a conta mostrada. Prints no PR pelo `comprovar-pr` (`processo.md`, item 8).

### Parar se

- Tirar os campos do `Payee` pedir uma migração Flyway (por exemplo, uma coluna `NOT NULL` sem padrão) ou editar a
  V9.
- O `PayeeRulesEquivalenceTest` ou outro teste da V9 deixar de passar por algo que não seja a saída do `sync`.
- Uma fotografia de favorecido antiga (com `defaultAccountId` e `self`) não puder ser lida pelo `PayeeSnapshot`
  novo sem um caminho de compatibilidade maior que um campo ignorado.
- A prévia unificada não conseguir listar as mesmas pendentes que o `reachedByDefault` listava para um favorecido
  sem outras regras: a diferença precisa ser explicada antes de seguir.
- A mudança de front passar da tela "O que o Cofre aprendeu" (outra tela usar `self` ou a caixinha).
- Uma regra de arquitetura do ArchUnit ou o `NullableDaApiTest` reprovar de um jeito que peça mudar a regra.

### Pronto quando

- `mvn install` em `back/` verde (front, back, ArchUnit, `NullableDaApiTest`, `OpenApiContratoTest`).
- `npm run lint`, `npm run format:check` e `npm test` em `front/` verdes.
- `node tools/e2e/rodar.mjs` verde.
- `node tools/verificar.mjs` e `node --test tools/*.test.mjs` verdes.
- `grep -rn "defaultAccountId\|\.self()\|isSelf\|markSelf\|reachedByDefault\|reachesDefault\|PayeeRules.sync" back/src/main`
  só acha a conta mostrada nas views e na resolução (`defaultAccountId`), e nada mais.
- `grep -rn "self" front/src/app/learned front/src/app/api/classification-api.ts` não acha o campo do favorecido.
- Prints do `comprovar-pr` no PR, e o PR lista as diferenças deliberadas (desfazer de lote antigo, regras de
  direção que só se juntam ao editar).

### Handoff

**Feito** (PR da etapa 4, `Refs #293`):

- `Payee` sem `defaultAccountId` e `self`; `PayeeRules` virou o reconhecimento da regra do favorecido (`isOf`, `of`, `deciding`, `shownAccount`, `lastChange`). Saíram `Kind`, `wanted`, `sync`, `isSelf`, `Payee.identityChange`/`sameIdentity` (já saídos na etapa 3).
- "Sempre para" (revisão e sidebar) é `EditPayeesUseCase.alwaysTo`: edita a regra do favorecido que decide a transação ou cria uma sem direção com `priority` = maior + 1. A prévia `PAYEE` monta o rascunho da regra e chama o mesmo `RulePreview.of` do escopo `RULE`; recusa a conta do próprio fato na prévia e na gravação (mesma mensagem).
- O alcance passou a `Classifier.reachedBy`/`reaches` (a regra que o "Sempre para" edita, ou nenhuma = regra nova, que vale depois de todas; bloqueia só quem vale antes). A prévia de "acima de X" usa `RuleOrder.above`, como a gravação.
- Tela de favorecidos: `PUT` com `defaultAccountId` cria, edita ou apaga a regra sem direção (as duas regras de direção da V9 com a mesma conta viram uma sem direção); a view devolve a conta mostrada e o `updatedAt` considera a regra. Juntar: a regra do favorecido do absorvido que a do que fica já cobre sai.
- Front: sem a caixinha e a tag "Sou eu"; "Categoria padrão" virou "Sempre para" (categorias e contas suas); contrato e `schema.d.ts` regenerados.
- `TrackedPayees`: a fotografia antiga (com `defaultAccountId`/`self`) ainda é lida (teste novo); sem a conferência de conta no restore.
- Demonstração e migração do app antigo: o "sou eu" vira a regra do favorecido para "Contas próprias não acompanhadas" (`PayeeSpec.ownUntracked`, `V0Payee.toOwnAccounts`; `DemoCatalog.self()` virou `holder()` para o grep de aceite).

**Diferenças deliberadas** (para o revisor): o desfazer de um lote anterior a esta etapa que só mudou a categoria padrão/"sou eu" no favorecido restaura o favorecido e não mexe mais na classificação (ADR-0033, item 3; ADR-0036, item 10); as regras de direção criadas pela V9 só se juntam quando a pessoa edita a conta na tela; a migração do app antigo grava uma regra sem direção para o "sou eu" (antes a V9 criava duas, de saída e de entrada); com a regra sem direção, a entrada dele é transferência como antes.

**Pendências:** nenhuma aberta. As colunas `payee.default_account_id` e `payee.self` continuam no banco, sem leitura nem escrita → #294. O jqwik ganhou a propriedade "repetir o mesmo Sempre para não muda nada" e o desfazer/refazer do `UndoPropertyTest` passou a comparar também as regras (→ resolvida aqui). O desfazer de lote de antes da etapa tem fluxo próprio (`OldPayeeBatchUndoFlowTest`) → resolvida aqui.

**Pegadinhas:** no ambiente da nuvem exportar `LC_ALL=C.UTF-8 LANG=C.UTF-8` antes do `mvn` (o javac quebra com acentos); as jornadas precisam do jar com o front (`mvn install -DskipTests` completo, não `-Dskip.npm`).

## 5. Docs

**Revisar:** não — só docs, a partir do que a etapa 4 deixou; o usuário revisa no PR final.

### Objetivo

As docs vivas descrevem o motor de uma regra só: a especificidade, a regra do favorecido e o fim do "sou eu", sem
falar de categoria padrão nem de "sou eu" como mecanismos.

### Onde mexe

- `docs/dominio.md`: a cascata (manual → regras por especificidade → entrada automática → pendente), a
  especificidade como contagem de condições e a `priority` como desempate, a regra do favorecido e a conta
  mostrada, transferência pela classe da conta. Saem as descrições de `payee.default_account_id` e `payee.self`
  como fonte (as colunas ficam citadas como paradas até a #294).
- `docs/heuristicas.md`: as linhas que citam categoria padrão, "sou eu", `reachedByDefault`, `CategoryGuesses`
  ou `RuleSuggestions` passam a descrever o filtro pela classe da conta. Nenhuma heurística nova.
- `docs/adr/0012-motor-de-regras.md`, `docs/adr/0014-livro-em-partida-dobrada.md`,
  `docs/adr/0033-classificacao-previsivel.md` e `docs/adr/README.md`: conferir que o status diz "substituído em
  parte por ADR-0036". A etapa 1 já fez isso; aqui só se corrige o que faltar.
- `README.md` da raiz, se ele citar "sou eu" ou categoria padrão como mecanismo.

### Comportamentos

- `node tools/verificar.mjs` verde (links, ADRs, heurísticas).
- Nenhuma menção a "sou eu" como marca do favorecido em `docs/dominio.md`. As que ficam são histórico (ADRs,
  planos antigos).

### Decidido

- Os ADRs aceitos não são reescritos. O que mudou fica no ADR-0036 (o complemento de 2026-10-27 já entrou com
  este plano).
- Planos antigos (`docs/plan/revisao.md` e as pastas) ficam como registro.

### Parar se

- O `dominio.md` precisar descrever algo que o código da etapa 4 não faz (a doc só muda quando o código muda).

### Pronto quando

- `node tools/verificar.mjs` e `node --test tools/*.test.mjs` verdes.
- `grep -n "sou eu\|categoria padrão\|default_account_id" docs/dominio.md docs/heuristicas.md README.md` só acha
  menções explicadas (as colunas paradas até a #294, o histórico).

### Handoff

**Feito** (PR da etapa 5, `Refs #293`): `docs/dominio.md` (cascata por especificidade, a regra do favorecido e a conta mostrada, transferência pela classe da conta, fim da exceção de identidade, "Sempre para" como regra, migração do app antigo), `docs/heuristicas.md` (palpites e sugestões pela classe da conta) e `README.md` (favorecido sem conta própria, `PUT` dos favorecidos). Os status dos ADR-0012, 0014 e 0033 já diziam "Substituído em parte por ADR-0036" no `docs/adr/README.md`; nada a corrigir.

**Pendências:** nenhuma. As colunas `payee.default_account_id` e `payee.self` seguem citadas como paradas → #294.
