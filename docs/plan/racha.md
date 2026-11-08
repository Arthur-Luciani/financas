# Racha: dividir uma conta e acompanhar quem te deve

Issue: [#483](https://github.com/Arthur-Luciani/financas/issues/483). Decisões: [ADR-0048](../adr/0048-contas-a-receber.md)
(da ideia [#284](https://github.com/Arthur-Luciani/financas/issues/284)). Processo: [`processo.md`](processo.md), itens
4 (contrato e entrega) e 7 (o Piloto).

O usuário divide uma saída no painel da transação: a parte dele numa categoria e uma linha por **devedor** (pessoa ou
grupo), cada devedor com uma conta "A receber: <devedor>" (tipo novo `RECEIVABLE`, ativo, não acompanhada). O Mês
passa a contar só a parte dele; o Pix do devedor abate o saldo da conta, classificado por uma regra comum que nasce no
racha (favorecido cadastrado) ou no primeiro Pix mandado à mão para a conta. O Início ganha um bloco "A receber", à
parte do "Você tem hoje". As etapas andam na branch `entrega/483-racha`, todas com `Revisar: não` (o usuário testa a
entrega inteira no PR final, com os prints).

**Fora do escopo:** perdoar o saldo (ideia [#484](https://github.com/Arthur-Luciani/financas/issues/484)); gerar Pix
ou BR Code; casar cada Pix com um racha; uma tela de contas; dividir uma entrada; regras que dividem; mudar o
`POST /api/transactions/{id}/split` de hoje; `deploy/` e `installer/`.

| # | Etapa | Revisar |
|---|---|---|
| 1 | [Back: conta a receber e o racha (API)](#1-back-conta-a-receber-e-o-racha-api) | não |
| 2 | [Back: regra no primeiro Pix e os saldos a receber](#2-back-regra-no-primeiro-pix-e-os-saldos-a-receber) | não |
| 3 | [Front: Dividir no painel da transação](#3-front-dividir-no-painel-da-transação) | não |
| 4 | [Front: bloco A receber no Início](#4-front-bloco-a-receber-no-início) | não |

## 1. Back: conta a receber e o racha (API)

**Revisar:** não — o conceito está no ADR-0048 e os testes de domínio e de fluxo dizem se o livro ficou certo; a tela é
da etapa 3.

### Objetivo
O livro ganha o tipo `RECEIVABLE` e a API ganha o racha: `POST /api/transactions/{id}/split-bill` divide uma saída
entre a categoria do usuário e as contas dos devedores (criadas na hora, se preciso) e cria a regra de entrada de cada
favorecido cadastrado escolhido, num lote só, que se desfaz inteiro.

### Onde mexe
Back, `back/src/main/java/dev/financas/`:

- `ledger/domain/account/AccountType.java`: `RECEIVABLE("valor a receber", ASSET)`, com Javadoc citando o ADR-0048;
  `isTracked()` passa a excluir `RECEIVABLE` junto com `OWN_UNTRACKED`.
- `ledger/domain/account/Account.java`: fábrica `receivable(String name, int position)` para a mãe de topo (tipo
  `RECEIVABLE`, classe `ASSET`, sem detalhes nem datas). As filhas usam o `childOf` que já existe (herdam tipo e
  classe).
- `ledger/application/account/` (novo `ReceivableAccounts.java`, `@Component`): `ensureFor(String debtorName)`:
  acha a mãe (a de topo, tipo `RECEIVABLE`, não arquivada) ou cria "A receber" no fim da ordem; acha a filha com o
  mesmo nome (sem caixa, como o `ChartOfAccounts.normalizeName`) ou cria com `childOf`; a filha arquivada é
  restaurada. Usa o `ChartOfAccounts` para o nome livre e a posição. Grava pelo `AccountRepository` (dentro do lote
  de quem chama).
- `classification/application/split/SplitBillUseCase.java` (novo): `Command(long transactionId, Long categoryId,
  BigDecimal mine, List<Debtor> debtors)` com `Debtor(Long accountId, String name, BigDecimal amount, Set<Long>
  payeeIds)` (conta de devedor existente **ou** nome novo). No lote `ChangeCause.TRANSACTION`:
  1. exige um fato só e que ele seja saída (`amount < 0` no sinal do livro, como a `Direction.of`), e que a transação
     não seja saldo de abertura (`requireNotOpeningBalance`);
  2. exige `categoryId` de categoria de despesa (`EXPENSE`), pelo menos um devedor, valores positivos, e a conta de
     devedor, quando vem por id, do tipo `RECEIVABLE` e filha (não a mãe);
  3. resolve cada devedor pelo `ReceivableAccounts.ensureFor` (ou pelo id);
  4. chama `Transaction.split` com as `Allocation` (a categoria com `mine`, cada devedor com o valor dele) como
     `MANUAL` (a soma é conferida pelo domínio, com a mensagem de hoje);
  5. para cada `payeeId`, cria `PayeeRules.rule(payeeId, Direction.IN, contaDoDevedor)` com a prioridade no fim
     (como o `EditPayeesUseCase` faz), salvo se o favorecido já tem uma regra com direção `IN` para essa conta;
  6. descreve o lote: `"Racha: <nome da transação> — <devedor> <valor>, …"`.
- `classification/web/split/SplitBillController.java` (novo): `POST /api/transactions/{id}/split-bill`, request
  com todos os componentes não primitivos `@Nullable` (regra do `NullableDaApiTest`), `require` dos obrigatórios com
  mensagens em português; devolve o `TransactionChange` (o mesmo do `TransactionController`), com o `batchId` para o
  Desfazer.
- Testes: `ledger/domain/account/AccountTest.java` (tipo e fábrica), `ledger/domain/transaction/TransactionTest.java`
  e `NatureTest.java` (split com conta a receber), `classification/web/SplitBillFlowTest.java` (novo), um caso no
  `insights/web/MonthFlowTest.java`.

Docs: `docs/dominio.md` (o tipo novo na lista de tipos de conta; o racha na classificação), `docs/api.md` (a rota),
`contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados (o front só recompila).

Não mexe: migrações (o tipo é `TEXT` sem `CHECK` em `V2__livro.sql`), `SystemAccount`, o `split` de hoje e a rota
dele, o `Classifier`, o Mês (a regra de natureza já põe ativo como transferência).

### Comportamentos
Domínio (TDD, sem mocks):

- `RECEIVABLE` é ativo e não acompanhado: `isTracked()` falso; `Entry` de fato numa conta a receber é recusado (a regra
  de hoje em `Entry`).
- `Account.receivable` cria a mãe de topo; `childOf` dela dá filha `RECEIVABLE`/`ASSET`.
- `split` de uma saída de −90 em `Comida +30 / A receber: X +60` soma zero, a natureza tem gasto 30 e transferência 60;
  com 99,99 nas partes de −100, recusa com "A divisão soma 99.99 e deveria somar 100.00".
- jqwik: para qualquer saída e qualquer divisão em partes positivas que somam o total, a transação soma zero e o saldo
  da conta a receber é a soma das partes dela.

Fluxos via HTTP (`FlowTest`):

- Racha com um devedor novo por nome: cria "A receber" e "A receber › Ana e Bruno", a transação fica `MANUAL` com as
  duas contrapartidas, e `GET` do Mês conta só a parte do usuário na categoria.
- Segundo racha para o mesmo nome (outra caixa) reusa a conta; para a conta por id também.
- Com `payeeIds`: cria uma regra `favorecido + IN → conta do devedor` por favorecido; repetir o racha não duplica.
- Desfazer o lote volta a transação ao que era, apaga as contas e as regras criadas por ele.
- Recusas (400 com a mensagem): entrada, transação juntada (dois fatos), saldo de abertura, categoria que não é
  despesa, devedor sem nome nem conta, conta de devedor que não é `RECEIVABLE` ou é a mãe, soma que não fecha.
- `GET /api/net-worth` não muda com o racha (a conta a receber fica fora).

### Decidido
- Rota nova no contexto `classification` (o racha cria regras; `ledger` não depende de `classification`), sem mexer no
  `split` de `ledger`.
- Os valores vêm calculados do front (partes e centavo são da tela); o back só confere a soma pelo domínio.
- A mãe "A receber" nasce na primeira divisão, não numa migração: sem migração de dados e sem conta vazia para quem
  nunca racha.
- O nome do devedor é o nome da filha ("Ana e Bruno"); a hierarquia mostra "A receber › Ana e Bruno". Nome que já
  existe em outra conta (o nome é único no plano) devolve a mensagem do `ChartOfAccounts`.
- A regra de entrada entra no fim da ordem manual, como a do "Sempre para Fulano"; a especificidade (favorecido +
  direção) já a põe na frente de uma regra só de favorecido.

### Parar se
- O `ArchUnit` recusar `classification` → `ledger/application/account` (hoje o `CorrectTransactionUseCase` já usa o
  `AccountRepository`; se o `ReceivableAccounts` não puder ficar em `ledger/application`, pare e pergunte).
- Algum `CHECK` ou leitura do `type` no SQLite recusar o valor novo (exigiria migração, que este plano não prevê).
- Desfazer não apagar uma conta criada dentro de um lote `TRANSACTION` (o desfazer de conta hoje vem de lotes
  `ACCOUNTS`): pare, não troque a causa do lote sem perguntar.
- O `Classifier` reclassificar a transação dividida (ela é `MANUAL` e não deve mudar).

### Pronto quando
- `cd back; mvn install -Dskip.installnodenpm -Dskip.npm` verde (ArchUnit, `NullableDaApiTest`,
  `OpenApiContratoTest` inclusive), com os testes acima.
- `contrato/openapi.json` e `front/src/app/api/schema.d.ts` regenerados no PR (`mvn test -Dtest=OpenApiContratoTest
  -Dcontrato.atualizar=true`, `npm run api:gerar`), e `cd front; npm test` verde.
- `node tools/verificar.mjs` verde; `docs/dominio.md` e `docs/api.md` atualizados.

### Handoff

**Feito.** `AccountType.RECEIVABLE` (ativo, `isTracked()` falso) e `Account.receivable`; `ReceivableAccounts.ensureFor`
(mãe "A receber" na primeira divisão, filha por nome sem caixa, arquivada é restaurada); `SplitBillUseCase` e
`POST /api/transactions/{id}/split-bill` (`SplitBillController`, devolve `{transaction, batchId}`); regra
`favorecido + IN → conta do devedor` por `payeeIds`, sem duplicar. Contrato e `schema.d.ts` regenerados; no front,
só o rótulo do tipo e `trackedAccounts` sem as contas a receber.

**Decisões.** O pedido do racha tem `categoryId`, `mine` e `debtors[{accountId|name, amount, payeeIds}]`. A resposta é
`{transaction, batchId}` (o mesmo desenho do `TransactionChange`, em record próprio no pacote `classification`).

**Verificado.** `mvn install -Dskip.installnodenpm -Dskip.npm` verde (1396+ testes, ArchUnit, `NullableDaApiTest` e
`OpenApiContratoTest` inclusive), `npm test`/`lint`/`format:check` verdes, `node tools/verificar.mjs` sem achados.

**Pegadinhas.** Os casos de split com conta a receber ficaram no `NatureTest` e no `SplitBillPropertyTest`, não no
`TransactionTest`; a recusa do `Entry` de fato está no `AccountTest`. O banco do `FlowTest` é por classe: categorias e contas criadas num teste existem nos outros (nomes
únicos por teste). O caso do Mês do racha ficou no `SplitBillFlowTest` (mês próprio), não no `MonthFlowTest`.
Nenhum "Parar se" disparou: o desfazer do lote `TRANSACTION` apaga as contas criadas dentro dele (testado).

**Pendências.**
- O seletor de categoria (`ledger/accounts.ts`, `own`) ainda mostra a mãe "A receber" → resolvida (etapa 3, `ledger/accounts.ts`, no "Onde mexe" dela).
- Regra de entrada nova do racha fica sem efeito se o favorecido já tem outra regra de entrada → #486.
- Achados do `/code-review` corrigidos aqui: mãe arquivada (restaurada), filha achada só sob a mãe, devedor arquivado por id (400), `null` em `debtors` e `payeeIds` (400) → resolvida aqui. Descartados: "fora do patrimônio" é o ADR-0048 (item 1); a reaplicação do cadastro ao fim do lote já classifica as pendentes → descartada (por design).
- `trackedAccounts` do front excluía só sistema; passou a excluir `RECEIVABLE` → resolvida aqui.

## 2. Back: regra no primeiro Pix e os saldos a receber

**Revisar:** não — é o mesmo cadastro do "Sempre para Fulano", coberto por fluxos HTTP.

### Objetivo
Mandar à mão o Pix de alguém para uma conta a receber cadastra o favorecido (pelo CPF ou pela conta) e cria a regra
de entrada dele para essa conta, no mesmo lote; e `GET /api/receivables` devolve o saldo de cada devedor para o Início.

### Onde mexe
- `classification/application/correction/CorrectTransactionUseCase.java`, escopo `ONLY_THIS` (a sidebar e a revisão,
  que usa o mesmo `apply`): quando `accountId` é uma conta `RECEIVABLE` filha, a transação tem um fato só, é entrada e
  a contraparte tem identificador (`Payees.resolveOrDraft` não vazio), também `editPayees.ensureFor(tx)` e cria
  `PayeeRules.rule(payee, Direction.IN, accountId)` se o favorecido não tem regra `IN` para essa conta. A transação
  continua `MANUAL` nessa conta. A descrição do lote ganha " e a regra de <favorecido>". Sem identificador: só
  classifica, como hoje.
- `insights/application/receivable/GetReceivablesUseCase.java` (novo): as filhas `RECEIVABLE` não arquivadas com
  saldo (`TransactionRepository.balance(id, hoje, BalanceMode.WITH_PENDING)`, `Clock` injetado) diferente de zero,
  ordenadas pelo saldo, maior primeiro; para cada uma, a data do último lançamento nela; e o total.
- `insights/web/receivable/ReceivablesController.java` (novo): `GET /api/receivables` →
  `Receivables(BigDecimal total, List<Receivable> debtors)` com `Receivable(long accountId, String name, BigDecimal
  balance, LocalDate lastMovement)`. Saldo positivo: o devedor deve; negativo: o usuário deve a ele.
- Testes: `classification/web/CorrectionFlowTest.java` (ou um `ReceivablePixFlowTest` novo) e
  `insights/web/ReceivablesFlowTest.java` (novo).

Docs: `docs/dominio.md`, `docs/api.md`, contrato e `schema.d.ts` regenerados.

Não mexe: os escopos `PAYEE` e `RULE`, a prévia, o `Classifier`, o "Você tem hoje" (`NetWorth`).

### Comportamentos
Fluxos via HTTP:

- Entrada de Pix com CPF, correção `ONLY_THIS` para "A receber › Ana e Bruno": nasce o favorecido com o CPF e a regra
  `favorecido + IN → a conta`; outra entrada do mesmo CPF que chega depois (sincronização do `FakePluggy` ou
  lançamento) é classificada pela regra; o saldo cai.
- Favorecido que já tem a regra: não duplica. Saída para a conta a receber: não cria regra. Entrada sem contraparte:
  só classifica.
- Duas pessoas (CPFs diferentes) mandadas para a mesma conta: duas regras para ela.
- Desfazer o lote remove a regra e devolve a conta à classificação anterior; o favorecido que já existia fica (o de quem tem documento nasce com o lançamento, fora do lote).
- `GET /api/receivables`: depois de um racha de 60 e um Pix de 25, o devedor aparece com 35; com o Pix de 60, some;
  com 70, aparece com −10; o total soma os saldos; a mãe e as arquivadas não aparecem; sem contas a receber, lista vazia
  e total 0.

### Decidido
- O gatilho é a conta escolhida ser `RECEIVABLE`, não um escopo novo: na tela, o usuário só escolhe a conta (ADR-0048,
  item 5, "nasce sozinha").
- Saldo com os pendentes: o Pix pendente já conta como pago para quem olha o Início.
- A data do último lançamento é o que a tela mostra ao lado do devedor; "desde quando deve" pediria casar Pix com
  racha (fora do escopo).

### Parar se
- O escopo `ONLY_THIS` da revisão não passar pelo mesmo `apply` (a regra nasceria só na sidebar).
- A regra nova reclassificar transações já `MANUAL` de outras contas (o "aplicar também" não entra aqui).

### Pronto quando
- `cd back; mvn install -Dskip.installnodenpm -Dskip.npm` verde, com os fluxos acima.
- Contrato e `schema.d.ts` regenerados no PR; `cd front; npm test` verde.
- `node tools/verificar.mjs` verde; `docs/dominio.md` e `docs/api.md` atualizados.

### Handoff

**Feito.** `CorrectTransactionUseCase` (escopo `ONLY_THIS`, o mesmo `apply` da sidebar e da revisão): ao classificar
uma entrada de um fato só, com contraparte, numa filha `RECEIVABLE`, cadastra o favorecido (`EditPayeesUseCase.ensureFor`)
e a regra `favorecido + IN → conta` (novo `EditPayeesUseCase.alwaysIn`, no fim da ordem, sem duplicar); a descrição do
lote ganha " e a regra de <favorecido>". `GET /api/receivables` (`GetReceivablesUseCase`, `ReceivablesController`):
filhas não arquivadas com saldo `WITH_PENDING` diferente de zero, maior primeiro, `lastMovement` e `total`. Contrato,
`schema.d.ts`, `docs/dominio.md` e `docs/api.md` atualizados.

**Decisões.** A regra usa `requireServes` como o "Sempre para". Os fluxos ficaram todos em
`classification/web/ReceivablePixFlowTest` (o `ClassificationFlowTest` é privado do pacote), em vez de um
`insights/web/ReceivablesFlowTest` à parte.

**Verificado.** `cd back; mvn install -Dskip.installnodenpm -Dskip.npm` verde (ArchUnit, `NullableDaApiTest` e `OpenApiContratoTest` inclusive); `cd front; npm test` verde (582); `node tools/verificar.mjs` sem achados.

**Pegadinhas.** O banco do `FlowTest` é por classe: o teste da lista filtra pelo nome do devedor e confere o total
contra a soma da própria lista. A lista vazia tem classe própria
(`NoReceivablesFlowTest`). A entrada sem contraparte só classifica (testado).

**Pendências.**
- `/code-review`: `lastMovement` sem `@Nullable` e contando lançamento futuro → resolvida aqui. Regra de entrada nova fica morta se o favorecido já tem outra de entrada → #486 (já aberta). Efeitos gravados antes de erro posterior → descartada (tudo é um lote só, na mesma transação). N+1 em `findByAccount` → descartada (volume de um usuário). Outros escopos sem regra → descartada (o contrato manda só `ONLY_THIS`). Desfazer não tira o favorecido → descartada (por quê): o favorecido de quem tem documento já nasce com o lançamento, fora do lote (o teste mostrou que ele existe antes da correção); o lote só cria a regra, e o desfazer a remove e devolve a conta (testado). O "tira o favorecido" do contrato só valeria para quem não tem cadastro, caso que o `ensureFor` cobre sem mudar o desfazer.
- "Sem contas a receber, lista vazia e total 0" → resolvida aqui (`NoReceivablesFlowTest`, banco próprio).

## 3. Front: Dividir no painel da transação

**Revisar:** não — o usuário testa no PR final, com os prints do `comprovar-pr`.

### Objetivo
No painel de uma saída, "Dividir" abre um diálogo para repartir o valor: a parte do usuário numa categoria e uma
linha por devedor, por partes ou valor à mão; gravar chama o racha, oferece Desfazer, e o painel mostra a transação
dividida.

### Onde mexe
Front, `front/src/app/`:

- `ledger/split.ts` (novo, puro): `shares(total, mine, lines)` → os valores de cada linha por partes, cada devedor com
  o valor arredondado **para baixo** no centavo e a parte do usuário com o resto (ADR-0048, item 3); a linha com valor
  à mão sai da conta das partes, e as partes repartem o que sobra. `split.spec.ts` com os casos abaixo.
- `transaction/split-dialog.ts`/`.html`/`.css` (novo, dentro de `transaction/`, só o painel usa): usa o `Dialog`
  (`shared/ui/dialog.ts`), o `CategoryPicker` (a parte do usuário, só despesas), o `PayeePicker` (`rule/payee-picker.ts`,
  para ligar favorecidos cadastrados a uma linha) e `Money`. Cada linha de devedor: nome (campo de texto com as contas
  a receber existentes numa lista suspensa feita com `ComboList`/`comboKey` de `shared/combobox.ts`, aceitando nome
  novo), partes (número, padrão 1), valor (calculado, editável: editar fixa o valor da linha), favorecidos ligados
  (chips, opcional), remover. Topo: total da transação; "Sua parte" com partes (padrão 1), categoria e valor. Rodapé:
  "falta R$ X"/"sobra R$ X" quando a soma não fecha, e "Dividir" desabilitado até fechar e ter categoria e um devedor.
- `rule/payee-picker.ts`: se o diálogo de `transaction/` não puder importá-lo pela fronteira (ADR-0047: tela não importa
  outra tela), ele vai para `shared/ui/` neste PR, com a seção no catálogo (`shared/ui/components-page.html`), e o
  `rule/` passa a importar de lá.
- `transaction/transaction-drawer.ts`/`.html`: botão "Dividir" (`link-btn`) junto da categoria, só em saída com um fato,
  fora de saldo de abertura e de juntada; transação dividida (mais de uma contrapartida) mostra as partes (conta e
  valor, como a lista `legs` das juntadas) no lugar do seletor, com "Editar divisão" (reabre o diálogo preenchido).
- `transaction/correction.ts`: `counterAccountId` e afins tratam a dividida (sem uma conta só).
- `transaction/transactions-page.ts`: a pílula da dividida é "Dividida".
- `api/classification-api.ts`: `splitBill(transactionId, request)` → `POST /api/transactions/{id}/split-bill`.
- `ledger/accounts.ts`: o grupo "Suas contas" do seletor mostra as contas a receber filhas, não a mãe "A receber"
  (para classificar o Pix à mão, etapa 2).
- Depois de gravar: `UndoService.offer` com o `batchId` e o texto "Dividida: sua parte R$ X em <categoria>, R$ Y a
  receber" (frase em `shared/learned.ts`, se é dali que vêm os avisos de gravação).
- Specs: `split.spec.ts`, `split-dialog.spec.ts`, `transaction-drawer.spec.ts`, `accounts.spec.ts`.
- Jornada: `tools/e2e/racha.e2e.mjs` (nova).

### Comportamentos
- `shares`: 90 em 3 partes (1 sua, 2 de um devedor) dá 30/60; 100 em 3 (1/1/1) dá 33,34/33,33/33,33; com um devedor
  fixado em 50 de 100 e outro de 1 parte, sua 1 parte: 25/50/25; valor fixado maior que o total deixa a sua parte
  negativa e o diálogo mostra "sobra".
- Diálogo: abre com a sua parte na categoria atual (se despesa) e uma linha vazia; mudar partes recalcula; editar o
  valor fixa a linha; nome digitado que bate com uma conta a receber existente manda o `accountId`, senão o `name`;
  favorecidos ligados vão em `payeeIds`; Esc fecha sem gravar.
- Painel: "Dividir" não aparece em entrada, juntada nem saldo de abertura; a dividida mostra as partes e "Editar
  divisão"; gravar oferece Desfazer.
- Jornada (Playwright + axe, sobre a demonstração): abre uma saída da demo, divide com um devedor novo por partes,
  confere as partes no painel, que `GET /api/receivables` traz o devedor com o valor, e que o Mês da categoria caiu
  o valor do devedor; depois classifica uma entrada com contraparte da demo para a conta do devedor e confere que o
  saldo caiu (a regra do primeiro Pix é da etapa 2).

### Decidido
- Diálogo, não um modo do painel: a divisão tem várias linhas e cabe melhor num `Dialog`, que já resolve foco, Esc e
  celular.
- Só a parte do usuário escolhe categoria (uma); dividir em várias categorias fica fora do escopo.
- O cálculo das partes é do front (`ledger/split.ts`), e o back só confere a soma.
- No celular (`touch`), as linhas empilham; os seletores usam o `touch` que já têm.

### Parar se
- A fronteira do front (ADR-0047) recusar o diálogo usando o `PayeePicker` e mover o picker para `shared/ui/` quebrar
  mais do que o `rule/` (outra tela depender dele de um jeito que não é só importar).
- A demonstração não tiver uma entrada com contraparte para a jornada (pare: mudar a demo é decisão).
- O painel não tiver como saber o fato único e o sentido da transação pela resposta de hoje (exigiria mudar a API).

### Pronto quando
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes (sem supressão nova).
- `node tools/e2e/rodar.mjs` verde, com a `racha.e2e.mjs`.
- `node tools/comprovar-pr.mjs checar` com prints do diálogo (desktop e celular) e do painel com a dividida no PR.
- `node tools/verificar.mjs` verde (catálogo, se o picker foi para `shared/ui/`).

### Handoff

**Feito.** `ledger/split.ts` (`shares`, em centavos inteiros: devedor arredondado para baixo, o usuário com o resto; valor
à mão sai da conta). `transaction/split-dialog` (Dialog, CategoryPicker, PayeePicker, Money; nome do devedor com lista das
contas a receber, partes, valor editável, favorecidos ligados em chips, "falta/sobra"). Painel: "Dividir" junto da
categoria (só saída, um fato, fora de abertura e juntada), a dividida mostra as partes e "Editar divisão"; pílula
"Dividida" na lista. `ClassificationApi.splitBill`. `categoryOptions` não oferece a mãe "A receber" (só as filhas);
`receivableAccounts` em `ledger/accounts.ts`. Jornada `tools/e2e/racha.e2e.mjs`.

**`shared/`.** Usado: `Dialog`, `CategoryPicker`, `Money`, `UndoService`, `comboKey`. Criado: o `PayeePicker` (e
`payeeOptionsOf`) saiu de `rule/` para `shared/ui/` (a fronteira, ADR-0047, não deixa o painel importar `rule/`), com
seção no catálogo; `rule/` importa de lá.

**Decisões.** Fica na sua parte o que sobra: ela é sempre o resto, então só "sobra" aparece (valor à mão acima do
total); "falta" não ocorre. Só o devedor tem valor editável. O aviso é "Dividida" com o detalhe "Sua parte R$ X em
<categoria>, R$ Y a receber" (feito no painel, não em `learned.ts`, pois o `outcomeNotice` é das correções). O
diálogo lê categoria e contas a receber pelos campos do próprio lançamento (`accountClass`/`accountType`), sem esperar o
`AccountStore`.

**Pegadinhas.** "Editar divisão" reabre o diálogo com os valores atuais fixados e chama o mesmo `split-bill`; não há
teste de fluxo do refazer sobre uma dividida (só o de tela abre o diálogo). Os favorecidos ligados não vêm
preenchidos ao reabrir. O orçamento do bundle já estava acima do aviso na `main` (588 kB).

**Pendências.**
- Achados do `/code-review` corrigidos aqui: sua parte ou devedor com valor zero e nomes repetidos barrados no diálogo; ponto decimal no valor; campo reformatado; nome do devedor ao reabrir espera as contas; "Dividir" desligado com alteração não salva; `front/CLAUDE.md` aponta o `PayeePicker` em `shared/ui/` → resolvida aqui.
- A detecção de celular (`matchMedia` 760px) agora está em três lugares (`rule-dialog`, `month-switcher`, painel) → descartada (a extração é uma refatoração à parte, sem decisão pendente; fica para quando um quarto precisar).
- Reabrir a dividida não preenche os favorecidos já ligados → descartada (o back não devolve essa ligação; as regras já existem).
- O desfazer da jornada não é exercitado: a demonstração é descartada ao fim → descartada (por quê: efêmera).

## 4. Front: bloco A receber no Início

**Revisar:** não — tela pequena; os prints vêm no PR final.

### Objetivo
O Início mostra quem deve quanto: um bloco "A receber" com cada devedor, o saldo e o último movimento, e o total, à
parte do "Você tem hoje"; clicar num devedor abre as transações da conta dele.

### Onde mexe
- `api/insights-api.ts`: `receivables()` → `GET /api/receivables`.
- `account/account-page.ts`/`.html`/`.css`: um cartão "A receber" depois do cartão do patrimônio (`.worth`) e antes do
  da conta (`.hero`), só quando a lista não está vazia. Linha: nome, `Money` do saldo (positivo: "te deve";
  negativo: "você deve", com o valor absoluto) e "último movimento em <dia/mês>" (`shared/format.ts`); rodapé com o
  total. Esconde valores com o `PrivacyToggle` como o resto (o `Money` já faz). Cada linha é link para
  `/transacoes?conta=<accountId>`.
- `transaction/transactions-page.ts`: parâmetro de consulta `?conta=<id>` (como o `?favorecido=`): filtra pela
  contrapartida (`categoryId` da busca, que já aceita qualquer conta) e sem período, com o cabeçalho dizendo o nome da
  conta.
- Specs: `account-page.spec.ts`, `transactions-page.spec.ts`. Jornada: um caso novo em `tools/e2e/inicio.e2e.mjs` (ou
  na `racha.e2e.mjs` da etapa 3) que confere o bloco contra `GET /api/receivables`.

Não mexe: o "Você tem hoje" e o `NetWorth`; as abas das contas.

### Comportamentos
- Sem devedores, o cartão não aparece.
- Com devedores, um por linha, na ordem da API; o total bate com a API; saldo negativo diz "você deve a <nome>".
- Clicar no devedor leva a `/transacoes?conta=<id>` com o racha e os Pix dele, de qualquer mês.
- Jornada: depois do racha da etapa 3, o Início mostra o devedor com o valor de `GET /api/receivables`, e o axe passa.

### Decidido
- Cartão próprio, não dentro do `.worth`: o total a receber não se mistura ao "Você tem hoje" (ADR-0048, item 6).
- O link reusa a busca de Transações em vez de uma tela de devedor.

### Parar se
- A busca por `categoryId` não trouxer as transações cuja contrapartida é a conta a receber (exigiria mudar a busca no
  back, que é de outra etapa).

### Pronto quando
- `cd front; npm test`, `npm run lint` e `npm run format:check` verdes.
- `node tools/e2e/rodar.mjs` verde.
- Prints do Início com o bloco (desktop e celular) no PR, pelo `comprovar-pr`.
- `node tools/verificar.mjs` verde.

### Handoff

**Feito.** Início: o cartão "A receber" (`account-page`), entre o "Você tem hoje" e a conta, só com devedores; uma linha por
devedor (nome, "te deve"/"você deve a <nome>" com o valor absoluto, "último movimento em dd/mm"), o total no rodapé e o
aviso de que é à parte do patrimônio; cada linha é link para `/transacoes?conta=<id>`. `InsightsApi.receivables()` e os
tipos `Receivables`/`Receivable`. Transações: `?conta=<id>` busca por `categoryId` sem período, esconde o seletor de mês e
de categoria e mostra o chip "A receber: <nome>" (o mesmo `clearPayee`). Back: `SearchTransactionsUseCase.search` aceita
`categoryId` sem período (varre tudo, como `payeeId`), com teste de fluxo. Jornada: `racha.e2e.mjs` agora confere o bloco
contra `GET /api/receivables`, o total, o link e a lista de qualquer mês, e passa o axe sobre o Início com o bloco visível.

**Decisões.** A mudança no back é a opção A que o usuário aprovou na issue depois da parada (o link "de qualquer mês" pedia
a busca sem período). O filtro de conta usa o `categoryId` da busca, que já casa qualquer conta e as filhas dela.

**`shared/`.** Nada novo; usado `Money`, `PageHeader`, `RouterLink`. O cartão e o chip não são de duas telas.

**Verificado.** `mvn install -Dskip.installnodenpm -Dskip.npm`, `npm test`/`lint`/`format:check`, `node tools/e2e/rodar.mjs`
(racha, Início, Transações, acessibilidade) e `node tools/verificar.mjs`.

**Pendências.** O `ng build` avisa que o bundle inicial passa do orçamento de 550 kB (604 kB antes desta etapa, 607 kB
depois), só um aviso → descartada (já vinha da `entrega/483-racha`; não é desta etapa).
