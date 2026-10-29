# Favorecidos que pedem uma regra

Issue: [#291](https://github.com/Arthur-Luciani/financas/issues/291). Decisões:
[ADR-0039](../adr/0039-favorecidos-que-pedem-regra.md). Processo: [`processo.md`](processo.md), itens 4 (contrato e
entrega) e 7 (o Piloto).

O Cofre passa a apontar o favorecido que talvez precise de regra, só com dados que já existem: nos últimos 90 dias,
3 ou mais transações classificadas à mão e um de três sinais (categorias diferentes, mesmo valor repetido, muitas
trocas à mão), o primeiro que valer sendo o motivo. Aparece no cartão de sugestão da revisão, com a regra proposta
no diálogo de regra (ADR-0038), e como etiqueta em O que o Cofre aprendeu. As etapas andam na branch
`entrega/291-pede-regra`, as duas com `Revisar: não`; o PR final na `main` leva os prints da tela (desktop e
celular), que o usuário pediu para ver ali.

**Fora do escopo:** "volta para a revisão todo mês"; a descrição do banco na proposta; "A fazer"; a sidebar da
transação; mudar as sugestões de hoje (correção repetida e nome parecido, com os limiares delas); `deploy/` e
`installer/`.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [Back: os três sinais, a proposta e o motivo](#1-back-os-três-sinais-a-proposta-e-o-motivo) | não |
| 2 | [Front: a etiqueta e a proposta na revisão](#2-front-a-etiqueta-e-a-proposta-na-revisão) | não |

## 1. Back: os três sinais, a proposta e o motivo

**Revisar:** não — os testes de domínio e de fluxo dizem se a detecção e a proposta estão certas; a tela é da etapa 2.

### Objetivo
O back detecta o favorecido que pede regra (ADR-0039, itens 1 e 2), devolve a sugestão com a regra proposta em
`GET /api/rules/suggestions` (item 3) e o motivo na lista de `GET /api/payees`, com o contrato regenerado.

### Onde mexe
Back (`back/src/main/java/dev/financas/classification/`):

- `domain/suggestion/RuleHints.java` (novo, Java puro): `WINDOW_DAYS = 90` e `MIN_MANUAL = 3`; `enum Signal
  { MIXED_CATEGORIES, REPEATED_AMOUNT, OVERRIDDEN }`; `record Hint(Signal signal, String identity, int count,
  int categories, BigDecimal amount, String signature)` (o que o motivo precisa: quantas, quantas categorias, o valor
  repetido); `forIdentity(...)`/`all(...)` que recebem as transações, o `Classifier`, o `LocalDate today` e as
  dispensadas e devolvem o `Hint` do favorecido (ou de todos, para a lista). Javadoc com
  `Heurística: … (docs/heuristicas.md)`.
- `domain/suggestion/RuleSuggestions.java`: `Kind` ganha `NEEDS_RULE`; `forTransaction` recebe o `LocalDate today` e,
  quando correção repetida e nome parecido não dão nada (ou foram dispensadas), procura o `Hint` do favorecido da
  transação e monta a `Proposal` do ADR-0039, item 3 (grupos por conta, faixa de valor, nome mais usado; senão o valor
  desta, sem conta nem nome). `Proposal.accountId` pode ser nulo nesse caso. O Javadoc da classe cita o novo tipo.
- `application/suggestion/SuggestionsUseCase.java`: recebe o `Clock`; `text` ganha o caso `NEEDS_RULE`;
  com `accountId` nulo o `reach` é 0, sem chamar a prévia; método para a lista de favorecidos (o `Hint` por
  identidade), usado pelo `ListPayeesUseCase`, ou o `ListPayeesUseCase` chama o `RuleHints` direto com o `Clock` e o
  `DismissalRepository` (a sessão escolhe o que deixa menos acoplamento; os dois estão em `classification`).
- `application/payee/ListPayeesUseCase.java`: o `Entry` ganha o `Hint` (nulo se não pede regra).
- `web/payee/PayeeController.java`: `PayeeEntry` ganha `@Nullable RuleHintView ruleHint` (`signal`, `text` com o
  motivo inteiro, `signature`).
- `web/rule/RuleController.java`: `SuggestionView` não muda de forma (o `kind` ganha o valor `NEEDS_RULE`; o
  `command.accountId` já é nulável — conferir no contrato).
- Os testes: `RuleHintsTest` (novo) e `RuleSuggestionsTest` em `back/src/test/.../classification/domain/suggestion/`;
  `SuggestionFlowTest` e `PayeesFlowTest` em `classification/web/`.

Docs: `docs/heuristicas.md` (linha nova no mapa, com as constantes), `docs/dominio.md` (as sugestões de regra e a
lista de favorecidos, se descrevem os campos).

Contrato: `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados (o front só recompila; a tela é da
etapa 2).

Não mexe: as sugestões de hoje (`repeated`, `similar`, `MIN_REPEATED`, `MIN_SIMILAR`), o `Classifier`, a correção,
migrações (a tabela `rule_suggestion_dismissed` já serve), "A fazer".

### Comportamentos
Domínio (TDD, sem mocks, `RuleHintsTest` e `RuleSuggestionsTest`), com `today` fixo:

- Cada sinal dispara com 3 ocorrências na janela e não dispara com 2, nem quando a 3ª está fora da janela (a data
  `today − 91` fica fora; `today − 90` fica dentro).
- Sinal 1: 3 à mão em 2 contas diferentes dispara; 3 à mão na mesma conta não.
- Sinal 2: 3 à mão com o mesmo valor e outra do favorecido na janela com valor diferente dispara; sem a de valor
  diferente, não.
- Sinal 3: favorecido com regra de categoria C e 3 à mão em outra conta dispara; sem a regra, não (e, se forem para 2
  contas, vale o sinal 1).
- Sinais combinados dão um motivo só, o primeiro da lista.
- Não aparecem: o "sou eu", o caso já coberto (as transações contadas já recebem das regras a conta escolhida à mão)
  e o dispensado pela assinatura `NEEDS_RULE:<identidade>:<sinal>`.
- A proposta: o valor da transação aberta numa faixa de um grupo só dá favorecido desta + valor entre mín e máx (igual
  se mín = máx) + sentido dela → a conta do grupo, com o nome mais usado; em nenhum ou em mais de um grupo, favorecido
  desta + valor igual ao dela, sem conta nem nome.
- Correção repetida e nome parecido continuam na frente: com uma delas valendo, a sugestão é ela; dispensada, vem a
  `NEEDS_RULE`.

Fluxos via HTTP (`FlowTest`, relógio do teste):

- `GET /api/rules/suggestions?transactionId=` de uma pendente de um favorecido que pede regra devolve
  `kind: NEEDS_RULE`, o texto e o `command` com a regra proposta; aceitá-lo pela correção (com a categoria escolhida,
  quando vier vazia) grava a regra.
- `POST /api/rules/suggestions/dismiss` com a assinatura tira a sugestão da revisão e o `ruleHint` da lista.
- `GET /api/payees` devolve o `ruleHint` com o motivo no favorecido que pede regra e nulo nos outros.

### Decidido
- Tudo do ADR-0039 (sinais, ordem, exclusões, assinatura, proposta, onde aparece): decidido com o usuário.
- A janela é do relógio (`Clock` injetado, `LocalDate` do dia), não da data da transação aberta: é "nos últimos 90
  dias" da issue.
- "Classificada à mão" é `ClassificationSource.MANUAL`; a conta é a contrapartida única (dividida ou pendente não
  conta), como o `accountOf` de hoje.
- Os grupos da proposta usam as classificadas do favorecido em qualquer origem (as que a regra de categoria dá também
  formam grupo), só na janela.
- O `reach` da sugestão sem conta é 0: a prévia da correção pede uma conta, e o diálogo mostra a prévia de novo quando
  a pessoa escolhe.
- Os textos (português, com acentos; o nome é o do favorecido, `Labels.payee` ou o nome informado):
  - revisão: "{nome}: {motivo}. Definir uma regra?";
  - motivo do sinal 1: "{n} à mão em {k} categorias diferentes nos últimos 90 dias";
  - sinal 2: "{n} de {valor} à mão nos últimos 90 dias, entre valores diferentes";
  - sinal 3: "{n} trocadas à mão da categoria da regra nos últimos 90 dias".
  Ajuste de palavra que mantém o sentido é da sessão.
- O `ruleHint` sai também para nome sem cadastro (a identidade `key:`), porque ele está na lista.

### Parar se
- O caso "já coberto" (ADR-0039, item 2) não puder ser decidido com o `Classifier` de hoje sem mudar o `Classifier`.
- A correção recusar a proposta sem conta (`accountId` nulo no `command`) de um jeito que o diálogo de hoje não
  consiga completar sem mudar a correção.
- Algum teste das sugestões de hoje (`RuleSuggestionsTest`, `SuggestionFlowTest`) só passar mudando o que afirma.
- O `ArchUnit` reprovar a dependência entre `payee` e `suggestion` e a saída não for mover código dentro de
  `classification`.

### Pronto quando
- `cd back && mvn install` verde (com o `OpenApiContratoTest` e o contrato regenerado por
  `mvn test -Dtest=OpenApiContratoTest -Dcontrato.atualizar=true`; `npm run api:gerar` em `front/`).
- `RuleHintsTest`, `RuleSuggestionsTest`, `SuggestionFlowTest` e `PayeesFlowTest` com os comportamentos acima.
- `docs/heuristicas.md` com a linha nova e `RuleHints` com o `Heurística:` no Javadoc; `node tools/verificar.mjs`
  verde.

### Handoff

**Feito:** `RuleHints` (os três sinais, o motivo, a assinatura `NEEDS_RULE:<identidade>:<sinal>`), `Kind.NEEDS_RULE`
em `RuleSuggestions` com a proposta do ADR-0039, item 3, o `Clock` no `SuggestionsUseCase` e no `ListPayeesUseCase`,
`ruleHint` (`signal`, `text`, `signature`) em `GET /api/payees`, contrato e `schema.d.ts` regenerados, linha em
`heuristicas.md`, `dominio.md`.

**Decisões da sessão:**
- `RuleSuggestions.forTransaction` ganhou uma sobrecarga com `LocalDate today`; a de 4 argumentos fica sem o "pede
  regra" e os testes de hoje não mudaram.
- Sinal coberto pelas regras de hoje (todas as contadas já recebem a conta escolhida) é pulado, e vale o próximo
  sinal; o primeiro sinal que vale e não está coberto é o motivo, e se a assinatura dele foi dispensada o favorecido
  some (não reaparece por outro sinal).
- O motivo em texto sai de `SuggestionsUseCase.reason`, usado também pela lista de favorecidos.
- Os testes de fluxo da lista de favorecidos estão no `PayeesFlowTest` e também no `SuggestionFlowTest`, junto com os da revisão; o aceite da proposta sem conta (categoria escolhida na hora) também tem fluxo.

**Pegadinhas para a etapa 2:** a sugestão `NEEDS_RULE` pode vir com `command.accountId` nulo (e `reach` 0); o
`command.rule` traz sempre `amountMin`/`amountMax`. A assinatura de "Não sugerir" na lista é `ruleHint.signature`.

**Pendências:** nenhuma → resolvida aqui.

## 2. Front: a etiqueta e a proposta na revisão

**Revisar:** não — o usuário vê a tela pelos prints no PR final; o PR da etapa leva os prints também.

### Objetivo
Em O que o Cofre aprendeu, a linha do favorecido que pede regra mostra a etiqueta "Regra sugerida", e a linha aberta,
o motivo com "Não sugerir". Na revisão, o cartão de sugestão mostra o "pede regra", e "Criar regra" e
"Definir uma regra… R" abrem o diálogo com a regra proposta.

### Onde mexe
`front/src/app/`:

- `learned/learned.ts` (`payeeTags`): a etiqueta `{ label: 'Regra sugerida', tone: 'warn', title: <motivo> }` quando
  `e.ruleHint` não é nulo; `learned.spec.ts`.
- `learned/learned-page.html` e `learned-page.ts`: na linha aberta, perto de "Como aparece no banco", um aviso com o
  motivo (`alert alert-warn`, como o de juntar) e "Não sugerir" (`api.dismissRuleSuggestion(signature)`, e a lista
  recarrega); `learned-page.spec.ts`.
- `review/review-page.ts`: `defineRule()` abre o diálogo com a sugestão do cartão quando há uma
  (`{ suggestion, accountId: s.command.accountId ?? null }`), e com a semente da transação como hoje quando não há;
  `review-page.spec.ts`.
- `transaction/transaction-drawer.ts`: as sugestões `NEEDS_RULE` ficam de fora da sidebar
  (`transaction-drawer.spec.ts`).
- Se o diálogo (`rule/rule-dialog.ts`, `seedOf`) não abrir certo com `command.accountId` nulo, o ajuste dele e o
  `rule-dialog.spec.ts`.
- Se nenhum favorecido da demonstração pede regra, os dados dela (`back/src/main/java/dev/financas/boot/infra/demo/`)
  ganham um (3 classificadas à mão em categorias diferentes, nos últimos 90 dias da data da demonstração), para os
  prints.

Não mexe: o back fora da demonstração, o contrato, o cartão de sugestão (o texto vem do back), "A fazer".

### Comportamentos
- `learned.spec.ts`: com `ruleHint`, a etiqueta "Regra sugerida" com o motivo no `title`; sem, nenhuma.
- `learned-page.spec.ts`: a linha aberta mostra o motivo; "Não sugerir" manda a assinatura e a etiqueta some.
- `review-page.spec.ts`: com uma sugestão `NEEDS_RULE`, o cartão mostra o texto; "Criar regra" e R abrem o diálogo
  com a proposta (favorecido desta, valor, conta quando há); sem sugestão, R abre como hoje.
- `transaction-drawer.spec.ts`: uma `NEEDS_RULE` não aparece na sidebar.
- As jornadas de `tools/e2e/` seguem verdes.

### Decidido
- Etiqueta curta e o motivo inteiro na linha aberta (ADR-0039, item 4): decidido com o usuário, para a linha não
  quebrar no celular.
- R abre a proposta do cartão que estiver na tela, qualquer que seja o tipo: o cartão é a regra proposta para esta
  transação, e o "Definir uma regra… preenchido pela proposta" da issue.
- A sidebar da transação não mostra "pede regra" (a issue diz onde aparece: revisão e O que o Cofre aprendeu).
- Prints pela skill `comprovar-pr` na demonstração (processo, item 8), desktop e celular: a etiqueta e a linha aberta
  em O que o Cofre aprendeu; o cartão e o diálogo aberto com a proposta na revisão. O PR final da entrega repete os
  links dos prints.

### Parar se
- A demonstração não tiver favorecido que pede regra e montá-lo pedir mexer nos dados dela fora de `boot/infra/demo`
  de um jeito que mude outras telas da demonstração.
- A etiqueta quebrar a linha no celular (360px) e a saída for mudar o layout da linha para todos os favorecidos.
- O diálogo de regra precisar de mudança além do `seedOf` para abrir com a proposta sem conta.

### Pronto quando
- `cd front && npm test`, `npm run lint`, `npm run format:check` verdes; `cd back && mvn install` verde.
- `node tools/e2e/rodar.mjs` verde.
- Prints da demonstração no PR (desktop e celular), pelo `node tools/comprovar-pr.mjs`.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito:** `payeeTags` com a etiqueta "Regra sugerida" (motivo no `title`); aviso com o motivo e "Não sugerir" na linha
aberta de O que o Cofre aprendeu (`dismissHint`, a lista recarrega); R na revisão abre o diálogo com a proposta do
cartão (conta nula quando não há); a sidebar da transação filtra `NEEDS_RULE`. O `seedOf` e o diálogo já abriam certo
sem conta: nada mudou neles. A demonstração (carga evolutiva, liberada pelo usuário na issue): o `SeedDemoUseCase`
cria as categorias "Lanches" e "Café" fora do lote `DEMO` e troca à mão 3 idas à padaria (últimas 60 dias) para elas,
então a Padaria Trigo Bom pede regra (sinal de categorias diferentes); `DemoFlowTest` confere o `ruleHint`.
Como a padaria não tem visita na fila (o favorecido cadastrado classifica todas), a revisão não a mostrava, e os
prints da primeira rodada só tinham O que o Cofre aprendeu. A demonstração ganhou a "Cafeteria Grão Dourado", sem
cadastro: 3 idas à mão em 3 categorias ("Lanches", "Café", "Doces") e a 4ª, de 18,50 como a de "Doces", na fila. A
revisão mostra o cartão "pede regra" e R abre o diálogo com favorecido desta, saída, valor 18,50 → Doces. Jornada nova
em `tools/e2e/revisar.e2e.mjs`; `DemoFlowTest` confere a sugestão `NEEDS_RULE` e a proposta.
Em O que o Cofre aprendeu, o aviso da linha aberta ganhou "Criar regra", que abre o editor da página com a mesma
proposta (o usuário pediu ao ver os prints): o `ruleHint` de `GET /api/payees` carrega `direction`, `amountMin`,
`amountMax`, `accountId` e `title`, calculados por `RuleSuggestions.proposalFor` com a transação aberta mais recente
do favorecido (ou, sem aberta, a mais recente da janela); contrato e `schema.d.ts` regenerados, ADR-0039 item 4.

**Pegadinhas:** reclassificar à mão o que o lote `DEMO` classificou faz o desfazer do lote recusar (`UNDO_CONFLICT`);
o `DemoUndoFlowTest` desfaz antes as 3 correções da padaria. A demonstração não pode usar repositório (ArchUnit): a
busca dessas idas passa por `SearchTransactionsUseCase`. Se duas das escolhas à mão vão para a mesma categoria, a
correção repetida (`REPEATED`) passa na frente do "pede regra" no cartão (ADR-0039, ordem do item 3): por isso as 3 da
cafeteria vão para 3 categorias (a ordem pode esconder o sinal justo no caso mais comum) → #368.

**Pendências:** os prints no PR (desktop e celular) → resolvida aqui; a correção repetida esconde o "pede regra" no cartão → #368; o texto do cartão usa o nome do banco em maiúsculas → #369.
