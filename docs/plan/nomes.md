# Um nome mostrado por dado

Issue: [#408](https://github.com/Arthur-Luciani/financas/issues/408). Decisão:
[ADR-0046](../adr/0046-um-nome-mostrado-por-dado.md). Processo: [`processo.md`](processo.md), itens 4 (contrato e
entrega) e 7 (o Piloto). Desenho: o artifact [Cofre — App](https://claude.ai/artifact/A1odyeBjAopdfj54MLrqWz), seção
"Painel do favorecido (#408)", quadro **"B · Ficha da empresa (#408) · escolhida"** (os quadros A e C ficam como
registro), e as peças "Diálogo de regra" e "A · Seções (#345)" do card de regra.

O favorecido passa a ter um nome mostrado só (apelido > CNPJ > banco), calculado numa classe do domínio; a transação
mostra o nome próprio dela (título, email ou regra) quando existe. O CNPJ de quem chega sem cadastro também é
consultado, para a primeira transação de uma loja já ter o nome da empresa. As telas de processo mostram cada dado uma
vez e nunca a descrição do banco; o painel do favorecido vira a ficha B; a regra se edita no diálogo em todo lugar.

**Fora do escopo:** separar comerciante de intermediário (ADR-0046, alternativas); o celular além do que os componentes
já fazem; o motor das sugestões de regra e de juntar (só os textos e o "São diferentes" mudam); a sidebar da
transação e o diálogo de regra além do modo sem transação (etapa 4); a tela Sistema; `deploy/` e `installer/`. Os
artifacts "Cofre — App" e "Cofre — Fundamentos" não são mexidos pelas sessões: o usuário os atualiza na revisão da
entrega.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [O nome do favorecido num lugar só](#1-o-nome-do-favorecido-num-lugar-só) | não |
| 2 | [O CNPJ de quem chega sem cadastro](#2-o-cnpj-de-quem-chega-sem-cadastro) | não |
| 3 | [Telas de processo sem repetição](#3-telas-de-processo-sem-repetição) | não |
| 4 | [O diálogo de regra em todo lugar](#4-o-diálogo-de-regra-em-todo-lugar) | não |
| 5 | [O painel do favorecido: a ficha da empresa](#5-o-painel-do-favorecido-a-ficha-da-empresa) | não |

## 1. O nome do favorecido num lugar só

**Revisar:** não — o usuário decidiu que nenhuma etapa para antes do PR final; a mudança de nome que ele vai sentir
está descrita aqui e no ADR.

### Objetivo
O nome do favorecido em toda tela segue apelido > nome do CNPJ > nome do banco, calculado numa classe só, com a origem.
Quem tem CNPJ consultado e não tem apelido passa a aparecer com o nome da empresa; o "Padronizar nomes" deixa de
propor o nome do CNPJ; a Revisão perde a linha "No CNPJ".

### Onde mexe
Back (`back/src/main/java/dev/financas/`):

- `classification/domain/payee/PayeeNames.java` (novo, Java puro): o nome do favorecido e a origem, a partir do
  `Payee` (pode ser nulo), da contraparte informada (`ReportedCounterparty`, pode ser nula), da descrição do
  lançamento e de um mapa CNPJ → nome da empresa. `PayeeNameSource` (novo, mesmo pacote): `NICKNAME`, `COMPANY`,
  `REPORTED`.
- `classification/domain/classifier/Classifier.java`: `resolve` usa `PayeeNames`; o `Classifier` recebe o mapa de
  nomes de empresa (`Classifier.of(...)` ganha o parâmetro; os chamadores passam o mapa ou `Map.of()`).
  `classification/domain/classifier/Resolution.java`: componente novo `payeeNameSource` (nulo quando `payeeName` é
  nulo); Javadoc do `payeeName` acompanha.
- `classification/application/Reclassifier.java`: `classifier()` carrega os nomes pelo `CompanyNames`.
  `classification/application/company/CompanyNames.java`: o `Names` ganha a leitura por CNPJ que o `PayeeNames` usa
  (o mapa `byCnpj` já existe).
- `classification/application/company/ConsultCompanyUseCase.java`: ao gravar uma resposta `Found`, refaz as resoluções
  das transações cujo favorecido tem aquele CNPJ ou cuja contraparte informa aquele documento
  (`Reclassifier.refreshResolutions(ids)`).
- Migração `back/src/main/resources/db/cofre/V19__origem_do_nome_do_favorecido.sql`: coluna `payee_name_source` em
  `transaction_resolution` (`TEXT`, `CHECK` com os três valores ou nulo). A tabela é derivada: o
  `ResolutionsOnStartup` já refaz tudo na subida.
- `classification/infra/resolution/JdbcResolutionRepository.java`: lê e grava a coluna.
- `classification/application/payee/StandardizePayeeNamesUseCase.java`: deixa de propor o nome do CNPJ; propõe só o
  nome do banco formatado (o `DisplayNames`), como antes do ADR-0041.
- `classification/application/review/ReviewUseCase.java`: sai o `registryName` do `Item` e o `registryNameOf`.
- `classification/web/payee/PayeeController.java` e `classification/application/payee/ListPayeesUseCase.java`: o `name`
  do `PayeeView` e do `PayeeEntry` vem do `PayeeNames` (não do `Payee.label()`), e os dois ganham `nameSource`. O
  `registryName` do `PayeeEntry` **fica** nesta etapa (a etapa 5 o troca pela ficha da empresa).
- `classification/web/rule/RuleController.java` (o `label` do `RuleEntry`) e quem mais montar nome de favorecido para a
  tela com `Payee.label()` ou `Payee::nickname` + `DisplayNames` (`SuggestionsUseCase.shownName`, os exemplos do
  `CategoryGuesses`): passam pelo `PayeeNames`. `Payee.label()` fica para mensagens internas (migração, histórico).
- `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados.

Front (`front/src/app/`): `review/review-page.html` e `review-page.ts` perdem a linha `registry-name` ("No CNPJ") e o
`registryOf`; `review-page.css` e `review-page.spec.ts` acompanham.

Docs: `docs/dominio.md` (a resolução e o nome do favorecido), `docs/api.md` se alguma linha cita o `registryName`. O
ADR-0046 passa a `aceito`; o ADR-0030 e o ADR-0041 passam a `substituido-em-parte` com `substituido-por: [46]` e a nota
no Status (itens 2 e 3); o índice `docs/adr/README.md` acompanha.

### Comportamentos
- `PayeeNamesTest` (TDD, sem mocks): apelido vence o CNPJ; CNPJ vence o banco; sem CNPJ, o nome informado formatado
  ("CAFETERIA GRAO DOURADO" → "Cafeteria Grao Dourado"); sem nome, a descrição formatada; sem favorecido cadastrado, o
  documento da contraparte acha o nome da empresa; CNPJ com resposta "não existe" ou sem resposta não conta; a origem
  certa em cada caso.
- `ClassifierTest`: a `Resolution` traz o nome do CNPJ e `COMPANY` para favorecido sem apelido; o nome da transação
  segue título > regra > nome do favorecido (o do CNPJ incluso), com o `NameSource` de hoje.
- `CompanyNameFlowTest` (HTTP): com uma resposta guardada, a revisão e `/api/payees` mostram o nome da empresa; uma
  resposta que chega refaz a resolução (a transação já existente passa a mostrar o nome da empresa sem nova subida);
  o item da revisão não tem mais `registryName`.
- `PayeesFlowTest` (ou o teste do Padronizar): a prévia não propõe o nome do CNPJ.
- `review-page.spec.ts`: sem a linha "No CNPJ".

### Decidido
- O nome do CNPJ é calculado, não gravado no apelido (ADR-0046, item 3).
- A origem do nome vai na resolução gravada (coluna nova), não recalculada pela tela: a tela só lê.
- `PayeeNames` mora em `classification.domain.payee`, ao lado do `DisplayNames`, porque o domínio já conhece CNPJ
  (ADR-0041, item 1).
- O `registryName` do `PayeeEntry` fica até a etapa 5, para o painel de hoje não perder a informação no meio da entrega.

### Parar se
- O `Payee.label()` for usado em algum lugar que não dá para trocar pelo `PayeeNames` sem mudar uma regra do ArchUnit.
- Refazer as resoluções na chegada de uma resposta exigir o `ConsultCompanyUseCase` depender de algo fora de
  `classification` e `ledger`.

### Pronto quando
- `mvn install -Dskip.installnodenpm -Dskip.npm` verde, com os testes novos; `npm test`, `npm run lint` e
  `npm run format:check` verdes em `front/`.
- `contrato/openapi.json` e `schema.d.ts` regenerados no PR (`OpenApiContratoTest` verde).
- `node tools/verificar.mjs` verde (o ADR-0046 aceito e os dois substituídos em parte).
- Na demonstração, um favorecido com CNPJ e sem apelido aparece com o nome da empresa na Revisão e em O que o Cofre
  aprendeu, sem a linha "No CNPJ"; prints no PR (`comprovar-pr`).

### Handoff

**Feito.** `PayeeNames` e `PayeeNameSource` no domínio (apelido > nome do CNPJ > nome informado > descrição); o
`Classifier` recebe o mapa CNPJ → nome (`Classifier.of(…, companies)`; o `of` de três argumentos continua, com mapa
vazio) e a `Resolution` ganha `payeeNameSource` (coluna `payee_name_source`, V19). `Reclassifier.classifier()` carrega
os nomes pelo `CompanyNames.byCnpj()`. O `ConsultCompanyUseCase` refaz as resoluções gravadas ao guardar uma resposta
`Found`. `PayeeView` e `PayeeEntry` (API) têm `name` do `PayeeNames` e `nameSource`; o `registryName` do `PayeeEntry`
fica até a etapa 5. Saíram o `registryName` do item da revisão e do `ReviewItem`, o `fromRegistry` do Padronizar e a
linha "No CNPJ" do front. `SuggestionsUseCase.shownName` e os exemplos do `CategoryGuesses` usam o `PayeeNames`
(`Classifier.payeeNameOf`). ADR-0046 aceito; ADR-0030 e ADR-0041 substituídos em parte. Contrato e `schema.d.ts`
regenerados.

**Decisões.** O nome da transação vindo do nome do CNPJ tem `NameSource.NICKNAME` (o Javadoc diz "o nome do
favorecido: o apelido ou o nome do CNPJ"), sem valor novo no enum. Na resposta que chega, só as resoluções das
transações com aquele CNPJ (do favorecido ou da contraparte) são refeitas (`Reclassifier.refreshResolutionsOfCnpj`). O
`label` da regra na tela e a sugestão de juntar usam `Classifier.shownName`; o texto do histórico (`Labels.rule` sem
`forScreen`, `describe`) segue com `Payee.label()`.

**Pegadinhas.** `EditPayeesUseCase.standardized` dá apelido automático ao favorecido criado de um nome todo em
maiúsculas, e o apelido vence o CNPJ: na prática esse favorecido só mostra o nome da empresa depois de limpar o apelido
(os testes limpam). → resolvida (#464)

## 2. O CNPJ de quem chega sem cadastro

**Revisar:** não — segue o padrão de evento do ADR-0045.

### Objetivo
A primeira transação de uma loja nova já aparece com o nome da empresa: o CNPJ de toda contraparte que chega é
consultado uma vez, em segundo plano, mesmo sem favorecido cadastrado.

### Onde mexe
- `ledger/domain/transaction/CounterpartyDocumentReported.java` (novo, `DomainEvent`): o CNPJ completo (14 dígitos) da
  contraparte de um fato novo. `ledger/domain/transaction/Transaction.java` dispara o evento quando ganha um fato com
  contraparte cujo documento é CNPJ completo, como dispara o `ExpenseRecorded` (o repositório publica na transação,
  ADR-0045).
- `classification/application/company/ConsultCompanyUseCase.java`: deixa de exigir favorecido com o identificador
  (`payees.existsWithIdentifier`); continua pulando o CNPJ que já tem resposta.
- `classification/infra/company/ConsultCompanyOnDocumentReported.java` (novo): o listener fino, como o
  `ConsultCompanyOnDocumentAdded` (mesma fila e mesma condição `cofre.cnpj.enabled`).
- `classification/infra/company/PendingCompaniesRepository.java`: uma segunda tarefa única (`cnpj-contrapartes`) que
  publica o evento para cada CNPJ completo informado nos fatos do livro sem resposta guardada.
- `boot/infra/events/EventBackgroundPublications.java`: o rótulo do evento novo na lista de trabalhos.
- `docs/dominio.md` (o evento e a consulta) e `docs/operacao.md` se ele lista as tarefas únicas.

### Comportamentos
- Teste do domínio (TDD) no `ledger`: o fato novo com CNPJ completo dispara o evento uma vez; CPF, documento mascarado
  ou sem documento não disparam; o mesmo fato regravado não dispara de novo.
- `CompanyEventFlowTest`: uma transação sem favorecido cadastrado chega com CNPJ → o registro falso é consultado e a
  revisão mostra o nome da empresa; o mesmo CNPJ numa segunda transação não é consultado de novo; a tarefa única
  publica os CNPJs que já estavam no livro e roda uma vez só.
- A conexão de verdade (`BrasilApiConexaoTest`) não muda.

### Decidido
- O evento nasce no `ledger` (o fato é dele) e não fala de empresa: é "a contraparte informou este CNPJ".
  `classification` escuta, como já escuta o `ExpenseRecorded`.
- Uma consulta por CNPJ, para sempre (a resposta não expira, ADR-0041, item 1).

### Parar se
- O `ledger` precisar conhecer algo de `classification` para decidir se dispara.
- O volume de CNPJs do livro do usuário tornar a tarefa única longa a ponto de bater no limite da BrasilAPI de um jeito
  que a fila de hoje não absorve (erro 429 repetido nos testes de carga, se houver).

### Pronto quando
- `mvn install -Dskip.installnodenpm -Dskip.npm` verde; ArchUnit verde sem regra desligada.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.** `CounterpartyDocumentReported` no `ledger` (CNPJ de 14 dígitos, sem máscara): a `Transaction` o levanta em
`pending` e em `raising` (revisão, junção…) para cada CNPJ de contraparte de fato que ela ainda não tinha, sem repetir
ao regravar o mesmo fato. `ConsultCompanyOnDocumentReported` escuta na fila `eventos-cnpj`. O `ConsultCompanyUseCase`
deixou de exigir favorecido com o identificador (saiu `existsWithIdentifier` do `PayeeRepository` e das duas
implementações, que ficou sem uso). A tarefa única `cnpj-contrapartes` (`publishCounterpartiesOnce`, chamada pelo
`CompanyBootstrap`) publica o evento de cada CNPJ do livro sem resposta. `EventBackgroundPublications` traduz o evento.
`dominio.md` e `operacao.md` atualizados.

**Decisões.** O documento é normalizado (só dígitos) no domínio e na tarefa, porque a fonte pode mandar pontuado. O
evento da tarefa leva a primeira transação que trouxe o CNPJ.

**Revisão (`/code-review`).** Corrigido aqui: a regra do CNPJ completo mora só em `ReportedCounterparty.completeCnpj`
(domínio, tarefa única e guarda do caso de uso); fato `REMOVED` não levanta evento; o evento já levantado e ainda não
publicado não é repetido. Aceito: um evento por transação com CNPJ mesmo com resposta guardada (a consulta só lê
`entries.exists`; o volume é de um sync) → descartada (custo baixo, e filtrar no domínio pediria o `ledger` conhecer
`company`, que é "Parar se"); a tarefa única em uma transação só → descartada (roda uma vez e tenta de novo na subida
seguinte).

**Pegadinhas.** Agora toda transação com CNPJ gera dois eventos se o favorecido também nasce dela
(`CounterpartyDocumentReported` e `PayeeDocumentAdded`): a fila é de uma thread e o caso de uso dedupa pela resposta
guardada, mas os testes que contavam eventos por CNPJ passaram a filtrar pelo tipo. A tarefa publica também CNPJ que só
aparece em fato `PENDING`.

## 3. Telas de processo sem repetição

**Revisar:** não

### Objetivo
Revisão e Transações mostram o favorecido uma vez e o nome próprio da transação quando ela tem um; a descrição do
banco não aparece; os textos que falam do favorecido na tela dele dizem "deste favorecido".

### Onde mexe
Front (`front/src/app/`):

- `review/review-page.html`, `review-page.ts`, `review-page.css`:
  - sai o trecho `@if (shownName().trim() !== reported(item)) { · {{ reported(item) }} }` da linha de cima (fica data e
    meio) e o `reported` se ficar sem uso;
  - o campo de nome da pendente mostra o nome próprio quando a resolução tem `nameSource` `MANUAL` ou `RULE`; sem ele,
    fica vazio com o placeholder "Nome desta transação";
  - a linha "Favorecido **X**" aparece sempre que há `payeeName`;
  - a revisada (`rv`): o nome próprio quando existe e a linha "Favorecido" sempre que há `payeeName` (sai a
    comparação `rv.payeeName !== rv.name`);
  - a pergunta de juntar devolução (`joins`) mostra o nome mostrado de cada transação, não o texto do banco
    (`counterparty?.name ?? description`).
- `review/guess.ts` (`guessReason`): "A última deste favorecido foi …", "As N últimas deste favorecido foram …",
  "N das M deste favorecido foram …"; o parâmetro `payee` sai se ficar sem uso. `guess.spec.ts` acompanha.
- `transaction/transactions-page.ts`: a linha mostra o nome próprio (quando `nameSource` é `MANUAL` ou `RULE`) e o
  favorecido; sem nome próprio, só o favorecido (hoje: `original` quando o texto difere). `transactions-page.spec.ts`
  acompanha.
- Mês (`transaction/month-page.*`), A fazer e Recorrentes: conferir; mostram um nome só e não mudam, salvo se repetirem
  o favorecido.

Back:

- `classification/application/suggestion/SuggestionsUseCase.java` (`text`): "Você pôs N deste favorecido em X à mão.
  Sempre que for ele, X?", "Você pôs N de R$ … para este favorecido em X à mão. Criar a regra?" e, no
  `NEEDS_RULE`, "Este favorecido: <motivo>. Definir uma regra?". Os textos do `RuleHint` em
  `ListPayeesUseCase` seguem o mesmo jeito.
- `classification/web/suggestion/JoinSuggestionController.java`: cada lado do `JoinSuggestionView` ganha o nome mostrado
  (`name`, da resolução). Contrato e `schema.d.ts` regenerados.

Testes: `review-page.spec.ts`, `guess.spec.ts`, `transactions-page.spec.ts`, `SuggestionFlowTest`, `ReviewFlowTest` e as
jornadas `tools/e2e/revisar.e2e.mjs` e `transacoes.e2e.mjs` que leem os textos ou a linha de cima.

### Comportamentos
- Spec da revisão: a pendente sem nome próprio tem o campo vazio e a linha "Favorecido"; com regra que dá nome, o campo
  traz o nome da regra e a linha "Favorecido" também; a linha de cima não traz o texto do banco; a revisada mostra o
  favorecido mesmo quando o nome é igual.
- Spec de Transações: linha com nome próprio mostra os dois; sem, mostra um.
- `guess.spec.ts` e `SuggestionFlowTest`: os textos com "deste favorecido".
- Jornadas de Revisar e Transações verdes.

### Decidido
- "Tem nome próprio" é a origem (`MANUAL`, que inclui o email, ou `RULE`), nunca a comparação do texto (ADR-0046, item 1).
- A descrição do banco fica no diálogo de regra e na sidebar ("Do banco"), que são detalhe, não processo.

### Parar se
- Uma tela de processo além das listadas mostrar o texto do banco ou o favorecido repetido de um jeito que pede
  desenho novo.
- Um teste ou fixture congelado pela #372 depender do texto das sugestões.

### Pronto quando
- `mvn install` verde (front e back), `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde.
- Prints da Revisão (pendente sem e com nome próprio) e de Transações no PR (`comprovar-pr`).

### Handoff

**Feito.** A Revisão e Transações mostram o favorecido uma vez e o nome próprio da transação quando existe. O back
passou a dizer a origem do nome: `nameSource` no `ReviewItem`, no `ReviewedItem` e na linha da busca
(`/api/transactions/search`); "nome próprio" é `MANUAL` ou `RULE`, em `front/src/app/ledger/names.ts`. Na pendente, o
campo de nome fica vazio (placeholder "Nome desta transação") sem nome próprio, a linha de cima perde o texto do
banco e a linha "Favorecido" aparece sempre que há favorecido; na revisada, o nome próprio e o favorecido mesmo com
texto igual. A pergunta de juntar usa o nome mostrado (`firstName`/`secondName` no `JoinSuggestionView`). Os textos
dizem "deste favorecido" (`guess.ts` e `SuggestionsUseCase`). Transações: nome próprio + favorecido, ou só o
favorecido. Contrato e `schema.d.ts` regenerados.

**Decisões.** Pendente sem contraparte (sem `payeeName`) mantém o nome no campo: é a única identificação dela (o
contrato diz "fica vazio" para o caso com favorecido, que é o que vale). Os textos do `RuleHint` em
`ListPayeesUseCase` já são só o motivo (`SuggestionsUseCase.reason`), sem nome nenhum, e o painel é do próprio
favorecido: não há o que repetir. Mês, A fazer e Recorrentes conferidos: mostram um nome só.

**Pendências.** O texto do `RuleHint` → descartada (já não traz nome; a etapa 5 reorganiza o aviso no painel). Pendente
sem contraparte com o nome no campo → descartada (sem favorecido não há outra identificação). Resultados:
`mvn install` (1383 testes), `npm test` (540), lint, format, `verificar.mjs` e `rodar.mjs` (36 jornadas) verdes.

**Pegadinhas.** O jar de `mvn install -Dskip.npm` não leva o front: as jornadas pedem o build completo.

## 4. O diálogo de regra em todo lugar

**Revisar:** não

### Objetivo
Na página Regras e em O que o Cofre aprendeu, criar e editar regra abre o diálogo de regra; nada expande dentro da lista
ou do painel.

### Onde mexe
Front (`front/src/app/rule/`):

- `rule-dialog.ts` (`RuleDialogStore`, `RuleDialogRequest`) e `rule-dialog.html`: o diálogo abre também **sem
  transação**: uma regra existente (pelo `RuleEntry`) ou uma regra nova com semente (o favorecido, quando aberto do
  painel dele; vazia, da lista geral). Nesse caso o `app-rule-editor` roda em `mode="standalone"` (grava por
  `/api/rules` e devolve o lote do desfazer); o cabeçalho sem transação não tem a linha "Do banco"; título "Criar regra"
  ou "Regra de <favorecido>" (sem favorecido: "Regra").
- `rule-list.html`, `rule-list.ts`, `rule-list.css`: a linha deixa de abrir o `app-rule-editor` (saem `open`,
  `openForm`, `toggleOpen` e o `draft` com o editor no topo); clicar na frase abre o diálogo; ligar, desligar e mover
  continuam na linha.
- `rules-page.html` e `rules-page.ts` ("+ Nova regra" abre o diálogo), `learned/learned-page.html` e `learned-page.ts`
  ("+ Nova regra", "+ Nova regra para …", "Criar regra" do aviso de regra e o `ruleDraft`): abrem o diálogo; ao salvar,
  a lista recarrega e o aviso oferece desfazer como hoje.
- Specs: `rule-dialog.spec.ts`, `rules-page.spec.ts`, `learned-page.spec.ts`; jornada `tools/e2e/regra.e2e.mjs` (e
  `paineis.e2e.mjs` se ela abre regra no painel).

Docs: o ADR-0038 passa a `substituido-em-parte` com `substituido-por: [46]` e a nota no Status (item 2, a tabela de
contêineres); o índice acompanha.

### Comportamentos
- `rule-dialog.spec.ts`: aberto com uma regra existente, mostra a regra e salva por `/api/rules`; aberto com semente de
  favorecido, o QUANDO já tem o favorecido; Esc fecha, Ctrl+Enter salva, o foco volta à linha que abriu.
- `rules-page.spec.ts` e `learned-page.spec.ts`: clicar numa regra ou em "+ Nova regra" abre o diálogo, não expande a
  linha; salvar recarrega a lista e oferece desfazer.
- Jornada de regra verde.

### Decidido
- O mesmo `RuleDialogStore` e o mesmo `app-rule-dialog` do `app.html`, com o pedido ganhando a forma sem transação:
  um componente e um contêiner de regra (ADR-0046, item 6).
- Ligar, desligar e reordenar ficam na linha: são ações da lista, não edição da regra.

### Parar se
- O modo autônomo do `app-rule-editor` não cobrir algo que o editor expandido de hoje faz (pôr acima, ordem) e isso
  pedir decisão de desenho.

### Pronto quando
- `mvn install` verde, `npm run lint` e `npm run format:check` verdes, `node tools/e2e/rodar.mjs` verde.
- `node tools/verificar.mjs` verde.
- GIF da página Regras e do painel do favorecido abrindo o diálogo no PR (`comprovar-pr`).

### Handoff

**Feito.** O `RuleDialogStore` ganhou `openRule({ entry, form, reload })`: o diálogo abre sem transação
(`transactionId` nulo), com o `app-rule-editor` em `mode="standalone"` (grava por `/api/rules`, com Excluir e a prévia
do próprio card). Título "Criar regra" (regra nova) ou "Regra de <favorecido>" / "Regra" (existente); sem a linha "Do
banco" nem o rodapé do diálogo, porque o card autônomo tem os botões dele. Ao gravar, o diálogo oferece o desfazer,
fecha, atualiza o resumo e chama o `reload` de quem abriu (também depois do desfazer). A `RuleList` perdeu o editor
embaixo da linha, o `draft` e o `editing`: clicar na frase emite `edit`, e a página Regras e O que o Cofre aprendeu
(regras gerais e do favorecido, "+ Nova regra", "+ Nova regra para …" e "Criar regra" do aviso) abrem o diálogo; ligar,
desligar e mover continuam na linha. ADR-0038 passa a `substituido-em-parte` por ADR-0046.

**Decisões.** O card autônomo mantém os botões dele dentro do diálogo (em vez de repetir Salvar/Cancelar no rodapé) para
não duplicar a lógica de gravar e de excluir. O diálogo carrega os favorecidos por conta própria, então a lista deixou
de receber `payees`.

**Pegadinhas.** O `RuleDialogRequest` ganhou `entry`, `form` e `reload`; specs que comparavam o pedido inteiro com
`toEqual` passaram a `toMatchObject`. As specs de edição na linha (prévia das já classificadas, desde quando, sem uso
com "contém", excluir) foram portadas para o `rule-dialog.spec.ts`, no modo sem transação; a de "prévia na edição" do
O que o Cofre aprendeu virou a de abrir o diálogo (a prévia é do card, coberta no diálogo).

**Revisão (`/code-review`).** Corrigido aqui: o diálogo sem transação não mexe em `store.saved` (a gaveta e a revisão
ouvem); Ctrl+Enter no modo sem transação salva pelo card (`requestSave`), também com o foco solto; testes de Esc, foco, Ctrl+Enter, desfazer e recarga; comentário solto removido. Aceito → descartada: o `reload`
guarda a página que abriu e pode rodar depois dela fechada (só recarrega uma lista; mesmo padrão do desfazer de hoje);
`payees` buscado a cada abertura (uma chamada barata); rodapé em dois `@if` (a projeção de conteúdo não aceita um
bloco com dois filhos); ligar/mover com o diálogo aberto (o diálogo é modal); `RuleDialogRequest` como união
discriminada (refatoração maior, sem defeito hoje).

**Pendências.** Nenhuma. O GIF/prints do `comprovar-pr` ficam no PR. Resultados: `npm test` (541), lint, format,
`verificar.mjs` e `rodar.mjs` (36 jornadas) verdes; o back não mudou. (`npm test`: 547 depois de portar as specs.)

## 5. O painel do favorecido: a ficha da empresa

**Revisar:** não

### Objetivo
O painel do favorecido de O que o Cofre aprendeu fica como o quadro B: ficha da empresa no cabeçalho, "Nome no Cofre"
com a origem, "Como chega do banco" com as contagens e o "Não é este favorecido…" no menu ⋯, as regras como frases e
"Pode ser o mesmo" com a comparação e o "São diferentes".

### Onde mexe
Back:

- Migração `back/src/main/resources/db/cofre/V20__ficha_do_favorecido.sql`: coluna `cnae_description` em `company`;
  tabela `payee_merge_dismissed (signature TEXT PRIMARY KEY)`, como as outras dispensas.
- `classification/domain/company/Company.java` (componente `cnaeDescription`, pode ser nulo),
  `classification/infra/company/BrasilApiTranslator.java` (`cnae_fiscal_descricao`),
  `JdbcCompanyEntryRepository.java`, `boot/infra/demo/DemoCompanyRegistry.java` (descrições fictícias) e as fixtures de
  `BrasilApiTranslatorTest`.
- `ConsultCompanyUseCase`: consulta de novo o CNPJ cuja resposta achada não tem a descrição; `PendingCompaniesRepository`:
  tarefa única `cnpj-ramo`, que publica a consulta desses CNPJs uma vez.
- `classification/application/suggestion/DismissalRepository.java` (`Kind.MERGE`) e
  `classification/infra/suggestion/JdbcDismissalRepository.java`; endpoint para dispensar a sugestão de juntar
  (`POST /api/payees/merge-suggestions/dismissed`, com a assinatura) no `PayeeController`.
- `ListPayeesUseCase` e o `PayeeEntry`: sai o `registryName`; entram `company` (`cnpj`, `legalName`, `tradeName`,
  `activity`, nulo sem resposta), a contagem de transações por identificador (`identifiers` vira lista de
  `{kind, value, transactionCount}`) e a `MergeSuggestion` detalhada (`signature`, `transactionCount`, `firstDate`,
  `lastDate`, o CNPJ do outro quando o motivo é a mesma empresa), sem as dispensadas.
- `docs/api.md` (as rotas novas e mudadas), `contrato/openapi.json` e `schema.d.ts`.

Front (`front/src/app/learned/`): `learned-page.html`, `learned-page.ts`, `learned-page.css`, `learned.ts` e as specs,
pelo quadro B:

- cabeçalho: o nome mostrado, a linha de contagem e total com "Ver →", e a ficha **EMPRESA** (razão social, ramo e
  "CNPJ 12.345.678/0001-90") quando há `company`;
- **NOME NO COFRE**: o campo do apelido, com o nome mostrado como placeholder e a origem embaixo ("Hoje: o nome
  fantasia do CNPJ. Escreva para dar outro." / "Hoje: o nome que o banco manda." / sem linha quando é apelido);
- **COMO CHEGA DO BANCO**: cada nome (fonte mono) e documento (CNPJ com máscara, CPF como vem) com a contagem; o menu ⋯
  (botão com `aria-label`) com "Não é este favorecido…", que abre a confirmação no lugar ("Tirar <nome> deste
  favorecido?", "As próximas que chegarem com esse nome deixam de seguir as regras daqui. As N de hoje ficam como
  estão.", botões "Não é este favorecido" e "Cancelar") e chama o `separate` de hoje; o menu só aparece com mais de um
  identificador, como o "Separar" hoje;
- **REGRAS**: as do favorecido como frases (cards clicáveis que abrem o diálogo da etapa 4) e "+ Nova regra";
- **PODE SER O MESMO**: cada sugestão de juntar em bloco de aviso, com o motivo ("Mesma empresa pelo CNPJ (outra
  filial)" / "Nome cortado pelo banco"), a comparação "Este | O outro" (nome, CNPJ final, transações, período) e os
  botões "Juntar os dois" e "São diferentes";
- o aviso de regra (`ruleHint`) sai de "Como aparece no banco" e fica logo acima de REGRAS;
- a máscara de CNPJ numa função de `shared/format.ts`, com teste.

Jornada: `tools/e2e/paineis.e2e.mjs` (ou uma nova `favorecido.e2e.mjs`) abre o painel, confere a ficha, dispensa uma
sugestão de juntar e separa um identificador com a confirmação.

### Comportamentos
- `BrasilApiTranslatorTest`: a descrição do CNAE é lida; sem ela, nula.
- `CompanyEventFlowTest` ou `CompanyNameFlowTest`: resposta guardada sem descrição é consultada de novo uma vez pela
  tarefa `cnpj-ramo`.
- `PayeesFlowTest`: o `PayeeEntry` traz a empresa, as contagens por identificador e a sugestão detalhada; "São
  diferentes" tira a sugestão e ela não volta.
- Specs do painel: a ficha só com `company`; a origem do nome em cada caso; o CNPJ mascarado; a confirmação diz a
  contagem e só chama o `separate` depois do botão; "São diferentes" chama a dispensa; nenhuma regra expande no painel.
- `axe` sem violações no painel aberto (`acessibilidade.e2e.mjs`, se ele cobre O que o Cofre aprendeu).

### Decidido
- O desenho é o quadro B, sem os quadros A e C (ADR-0046, item 5).
- "Não é este favorecido" mantém o efeito do `separate` de hoje: as transações já classificadas ficam como estão.
- O ramo vem do cadastro (`cnae_fiscal_descricao`), sem tabela própria.

### Parar se
- O quadro B pedir uma informação que o back não tem e que este contrato não lista.
- A contagem por identificador não puder ser feita sem varrer o livro inteiro a cada abertura do painel de um jeito que
  fique lento na demonstração (mais de 1 s).

### Pronto quando
- `mvn install` verde (front e back), lint e format verdes, `node tools/e2e/rodar.mjs` verde.
- `contrato/openapi.json` e `schema.d.ts` regenerados; `node tools/verificar.mjs` verde.
- Prints do painel nos três estados do quadro B (normal, "Pode ser o mesmo" resolvido, confirmação do "Não é este
  favorecido") no PR (`comprovar-pr`), para o usuário comparar com o canvas no PR final.

### Handoff

**Feito.** O painel do favorecido virou a ficha (quadro B): a ficha **EMPRESA** (razão social, ramo e CNPJ com máscara, só com
resposta guardada), **NOME NO COFRE** com a origem ("Hoje: o nome fantasia do CNPJ…" / "o nome que o banco manda"),
**COMO CHEGA DO BANCO** com a contagem por identificador e o menu ⋯ "Não é este favorecido…" (confirmação no lugar, com a
contagem; só chama o `separate` depois do botão), o aviso de regra logo acima de **REGRAS** e **PODE SER O MESMO** com a
comparação "Este | O outro" e os botões "Juntar os dois" e "São diferentes". Back: migração V20 (`cnae_description` em
`company`, tabela `payee_merge_dismissed`); `Company.cnaeDescription` (a BrasilAPI `cnae_fiscal_descricao`; o `activity()`
escreve com `DisplayNames`); a tarefa única `cnpj-ramo`, que publica `CounterpartyDocumentReported` sem transação, e o
`ConsultCompanyUseCase.completeActivity`, que consulta de novo e só completa o ramo; `Kind.MERGE` e
`POST /api/payees/merge-suggestions/dismissed`; no `ListPayeesUseCase.Entry` saem o `registryName` e entram `company`,
`identifiers` com `transactionCount`, `firstDate` e a `MergeSuggestion` detalhada (assinatura `MERGE:<a>|<b>` simétrica,
sem as dispensadas). Front: `formatCnpj`, `ownCnpj`/`periodText`, o painel e a jornada `favorecido.e2e.mjs`.

**Decisões.** A reconsulta do ramo é só da tarefa (o evento sem transação), nunca do fluxo normal: uma resposta que a
BrasilAPI sempre devolve sem ramo não vira consulta a cada transação. O upsert só preenche o `cnae_description` ausente;
nome, CNAE e data da consulta ficam como estavam. A ficha de quem chega sem cadastro usa o CNPJ da contraparte. O menu ⋯
é o `app-popover` existente.

**Pegadinhas.** `firstDate` entrou no `PayeeEntry` (o contrato não listava) porque a comparação "Período" do quadro B mostra
os dois lados; é derivada dos dados já carregados. O front mandava o objeto inteiro do identificador ao `separate`
(agora só `kind` e `value`). `HealthFlowTest` conta tabelas e migrações: sobe com cada migração nova. O `mvn install -o`
não monta o jar (o plugin de jar não está no cache offline): `mvn package -DskipTests` com rede.

**Revisão (`/code-review`).** Corrigido aqui: reconsulta em toda transação de CNPJ sem ramo (agora só a tarefa); o
upsert reescrevia nome e data (agora só o ramo); `menuFor`/`separating` guardavam o objeto e perdiam o estado ao recarregar
(agora a chave `kind:valor`); a dispensa aceitava qualquer texto (agora só `MERGE:` e até 300 caracteres). Descartada:
assinatura com `|` sem escape (a chave do nome só tem letras e dígitos); a dispensa de nome sem cadastro se perde ao
cadastrar (a identidade muda e a sugestão é outra); `getFirst()` dos fatos (mesmo padrão do resto da classe, transação
sem fato não chega à lista); falha do `load()` depois de "São diferentes" (o `load()` não trata erro em nenhuma ação desta tela).

**Pendências.** O orçamento do bundle inicial acusa 582 kB para 550 kB de aviso no `mvn install` → descartada (é aviso, o
código novo está na página lazy do painel; não medi se já vinha acima na entrega). Os prints do `comprovar-pr` → resolvida (comentário do
PR da etapa). Resultados: `mvn install` (1387 testes do back), `npm test` (552), lint, format, `verificar.mjs` e `rodar.mjs`
(39 jornadas) verdes.
