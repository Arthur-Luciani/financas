---
fase: R3
status: concluida
pr: 8
depende: [R2]
---

# R3 — Classificação

## Objetivo
Trazer o que o Cofre tem de melhor (favorecidos, regras, resolução, revisão, sugestões) para o
Livro novo: classificar passa a ser escolher a **conta de contrapartida**. O comportamento visível
é o do v0 (ADR-0002, 0003, 0008, 0012), com as mudanças do ADR-0014.

## Escopo
Tudo em `dev.financas.classification`, usando o Livro (R2).

**Favorecido (`payee`)**
- Identificadores: documento (CPF/CNPJ), conta (banco/agência/número) e nomes normalizados
  (`Counterparty.key` portado); cada identificador pertence a no máximo um favorecido.
- Apelido, **conta padrão** (categoria ou conta sua; ADR-0014, item 7), "sou eu" (conta padrão =
  conta própria; sem conta, `PROPRIAS_NAO_ACOMPANHADAS`), genérico (intermediário de pagamento).
- Resolução do favorecido de um lançamento: documento → conta → nome.
- Juntar e separar identificadores, sugestão de junção por prefixo (nomes cortados), criado sob
  demanda.
- Tipo de pessoa: o informado pela fonte; `looksLikePerson` portado como plano B.

**Regras (`rule`)**
- Lista global com prioridade e ligar/desligar (ADR-0012). Condições sobre o **lançamento de
  fato**: favorecido, nome da contraparte (é/contém/começa com), descrição (é/contém), **meio**
  (no lugar do tipo), direção, valor, dia do mês, e as novas: **conta** e **documento**. Ações:
  nome, **conta de contrapartida**, extraordinário.
- Validações do v0: pelo menos uma condição; favorecido genérico sozinho é recusado; `contém` com
  menos de 3 caracteres é recusado.

**Classifier e resolução**
- Resolução por campo em cascata (ADR-0012, item 2), com contrapartida no lugar de categoria:
  `MANUAL` → `AUTO` → 1ª regra que dá a conta → conta padrão do favorecido → pendente.
- **Automático (`AUTO`)**: entrada externa sem regra → `Receitas` (ou `Rendimentos` quando o meio é
  rendimento); estorno pareado (devolução + saída de mesmo valor e favorecido) → **juntar**
  (ADR-0014, item 6); saída para "sou eu" → transferência.
- Resolução gravada na transação (ADR-0012, item 9): nome, origem do nome, favorecido, regras que
  dão cada campo. Refeita ao fim de cada lote.
- Reaplicação a cada mudança de cadastro (pendentes, `RULE` e `AUTO`); `MANUAL` fica.
- *(R1)* **Voltar a pendente** não existe no domínio: `classify` recusa "A classificar". A regra
  que perde o motivo volta a pendente (ADR-0012) → acrescentar a operação na `Transaction`
  (ex.: `unclassify(suspense)`), em TDD. O domínio já recusa `RULE`/`AUTO` sobre `MANUAL` e
  classificar uma transação cujos fatos se anulam.
- *(R1, com a R4)* "Sou eu" com **conta específica acompanhada**: a contrapartida fica nessa conta,
  e quando o outro lado chega pela fonte o `join` recusa (a contrapartida soma com o fato novo).
  Decidir a junção que troca essa contrapartida pelo fato.
- *(R2)* Histórico (ADR-0016): registrar um `TrackedAggregate` para favorecido e regra (fotografia
  JSON ida e volta igual, como o `SnapshotRoundTripTest`) e as causas novas em `ChangeCause`
  (revisão, regras, favorecidos; desfazíveis). Gravar transações pelos ports do Livro
  (`TransactionRepository`, que já anota no lote); a classificação automática sobre `MANUAL` é
  recusada pelo domínio.

**Revisão, correção, prévia e sugestões**
- Fila de pendentes por mês (inclui pendentes de status, ADR-0014, item 10).
- Correção "Só esta" × "Regra", editar a regra que a transação segue, criar regra nova no topo.
- Prévia (`RulePreviewer` portado): o que muda, de quais regras tira, quais acima escondem, quais
  manuais casa (e adotar).
- Sugestões (`SuggestRulesUseCase` portado): correção repetida, nome parecido; "Não sugerir".
- **Sugestão de junção**: pares de lançamentos que parecem transferência própria ou estorno, para
  confirmar; "não é a mesma coisa" fica lembrado.
- Anotação e nome manual (já no Livro) expostos na correção. Anotações coladas em lote (ADR-0006)
  ficam fora: com o Pluggy, a mensagem do Pix pode vir na fonte (avaliar na R4).

**API (`classification.web`)** para favorecidos, regras (lista, criar, editar, ordem, excluir,
prévia), sugestões, revisão e correção. Histórico com favorecidos e regras (fotografias).

**Testes**
- Domínio em TDD: `Classifier`, `Rule.matches`, normalização e heurísticas, resolução do favorecido
  por identificador. Os testes do v0 (`ClassifierTest`, `PayeeTest`, `CounterpartyTest`) servem de
  **referência de comportamento** para escrever os novos.
- jqwik: reaplicar regras é idempotente; reaplicar nunca toca `MANUAL`; a classificação mantém a
  soma zero.
- Fluxos via HTTP: revisar com "lembrar" (as pendentes do favorecido saem juntas) → desfazer;
  regra com valor ("Futebol") sem pegar o churrasco; "sou eu" → transferência fora do gasto;
  estorno pareado → juntado sozinho; prévia mostrando o conflito com regra acima; sugestão aceita.

## Fora do escopo
Pluggy (R4), leituras (R5), front (R6), sugestão de categoria por modelo de linguagem.

## Checklist
- [x] favorecido com identificadores, conta padrão, "sou eu", genérico, junção
- [x] regras com as condições novas (meio, conta, documento) e ação de contrapartida
- [x] `Classifier`, automático (receita, rendimento, estorno, "sou eu"), resolução gravada
- [x] reaplicação, revisão, correção, prévia, sugestões de regra, sugestão de junção
- [x] API + histórico de favorecidos e regras
- [x] testes de domínio (TDD), propriedades e fluxos listados

## Critério de pronto
Os fluxos de revisão, regra, "sou eu", estorno e prévia passam via HTTP; propriedades verdes;
nenhuma transação desequilibrada; CI verde.

## Handoff

**Feito** (as decisões de arquitetura estão no [ADR-0017](../../adr/0017-classificacao-no-livro.md))
- Livro e histórico (em TDD): `Transaction.unclassify` (o app volta a pendente; recusa manual) e
  `release` (o usuário devolve a classificação ao app); na junção, a classificação do app
  (`RULE`/`AUTO`) cede, e um fato substitui a contrapartida provisória de mesma conta e valor quando a
  junção simples não fecha; `SystemAccount.INCOME` ("Receitas") e `YIELD` ("Rendimentos");
  `Channel.REVERSAL`; `TransactionRepository.findAll`; contraparte no `POST /api/transactions`, que
  agora devolve a transação como ficou depois do lote; `ChangeCause` `REVIEW`/`RULES`/`PAYEES`; port
  `BatchClosing` chamado pelo `ChangeRecorder` antes de gravar o lote de fora.
- `db/cofre/V4__classificacao.sql`: as duas contas de sistema, `payee`, `payee_identifier`, `rule`,
  `transaction_resolution`, `rule_suggestion_dismissed`, `join_suggestion_dismissed`.
- `classification.domain` (TDD): `payee` (`CounterpartyNames`, `PayeeIdentifier`, `Payee`,
  `Payees`), `rule` (`TextMatch`, `Direction`, `Rule` com `Conditions`/`Actions`, `RuleOrder`),
  `classifier` (`Classifier`, `Decision`, `Resolution`, `NameSource`, `RefundPairs`/`RefundPair`),
  `preview` (`RulePreview`), `suggestion` (`RuleSuggestions`, `JoinSuggestions`).
- `classification.application`: ports, `RecordingPayeeRepository`/`RecordingRuleRepository`,
  `Reclassifier`, `ClassifyOnBatchClose`, `Labels`, casos de uso (`EditPayeesUseCase`,
  `ListPayeesUseCase`, `EditRulesUseCase` + `PreviewReport`, `CorrectTransactionUseCase`,
  `ReviewUseCase`, `SuggestionsUseCase`, `GetResolutionUseCase`).
- `classification.infra`: repositórios JDBC, `TrackedPayees`/`TrackedRules`, `ResolutionsOnStartup`.
- `classification.web`: `PayeeController`, `RuleController`, `CorrectionController` (correção,
  revisão, resolução), `JoinSuggestionController`.
- Testes novos: domínio (`CounterpartyNamesTest`, `PayeeIdentifierTest`, `PayeeTest`, `PayeesTest`,
  `TextMatchTest`, `RuleTest`, `RuleOrderTest`, `ClassifierTest`, `RefundPairsTest`,
  `RulePreviewTest`, `RuleSuggestionsTest`, `JoinSuggestionsTest`, casos novos em
  `TransactionOperationsTest` e `AccountTest`); propriedades (`ClassificationPropertyTest`, comando
  `Unclassify` na `LedgerPropertyTest`); persistência (`ClassificationPersistenceTest`,
  `ClassificationSnapshotTest`); fluxos (`ReviewFlowTest`, `RuleFlowTest`, `SelfAndIncomeFlowTest`,
  `RefundFlowTest`, `PreviewFlowTest`, `SuggestionFlowTest`, `PayeesFlowTest`, `CorrectionFlowTest`).

**Critério de pronto, verificado**
- Fluxos via HTTP com SQLite dedicado: revisar com "lembrar" → as pendentes do favorecido saem juntas
  → desfazer volta tudo, inclusive o cadastro (`ReviewFlowTest`); regra de R$ 55 "Futebol" sem pegar
  o churrasco, e o próximo futebol chega classificado (`RuleFlowTest`); "sou eu" → transferência
  (natureza `TRANSFER`, fora do gasto), desmarcar devolve à revisão (`SelfAndIncomeFlowTest`); estorno
  marcado juntado sozinho com a saída já classificada por regra, e desfazer (`RefundFlowTest`); prévia
  com a regra acima que esconde, a exclusão, "pôr acima" e adotar a manual (`PreviewFlowTest`);
  sugestão aceita e dispensada, sugestão de junção aceita e dispensada (`SuggestionFlowTest`); juntar
  favorecidos com regras e desfazer, separar nome (`PayeesFlowTest`).
- Propriedades verdes: `ClassificationPropertyTest` (idempotente, nunca toca `MANUAL`, o resultado só
  depende do cadastro atual, soma zero; conferida no vermelho tirando a proteção da manual). O
  `UndoPropertyTest` da R2 agora exercita também a classificação ao fim do lote e continua provando
  que desfazer volta exatamente ao estado anterior.
- Nenhuma transação desequilibrada: a varredura do `FlowTest` roda depois de cada fluxo.
- ArchUnit verde com classes reais da Classificação nas quatro camadas.
- `mvn clean install` local: 495 testes do back (81 do v0) e os do front, verdes.
- App novo pelo jar (banco temporário, porta 8093): health `"db":"4"`, lançar, fila, revisão com
  "lembrar", favorecidos, regras, junções, erro 400 e histórico respondendo.
- CI: ver o PR desta fase.

**Decisões** (do usuário nesta fase: Receitas e Rendimentos como contas de sistema; estorno
automático só com `REVERSAL`; "sou eu" com conta acompanhada → sugestão de junção; entrada de "sou
eu" sem regra fica pendente)
- A classificação é feita ao fim do lote, dentro dele; o desfazer só reaplica o cadastro (quando
  mexe nele) e não reclassifica o que chegou.
- Arquivar uma categoria a tira das opções do cadastro, mas o que já está nela fica.
- A devolução que chega fica com o id; a saída original é absorvida.
- A correção da sidebar edita no lugar a regra que a transação segue; "pôr acima" dela mesma é
  recusado. Os escopos `PAYEE`, `AMOUNT` e `RULE` devolvem a transação ao app (`release`) e o fim do
  lote a classifica.
- A causa do lote vem do escopo: só esta → `TRANSACTION`; favorecido → `PAYEES`; valor e regra →
  `RULES`; a revisão usa `REVIEW`.
- A prévia mostra também a manual cujo nome muda (a regra dá nome mesmo à manual, como no v0).

**Contrato da API** (acrescenta ao da R2; JSON; valores no sinal do livro)

| Método e caminho | Corpo / parâmetros | Resposta |
|---|---|---|
| `POST /api/transactions` | + `counterparty: {name, document, personType, bank, branch, number}` | a transação como ficou depois do lote (classificada ou juntada) |
| `GET /api/transactions/{id}/resolution` | | `{transactionId, payeeId, payeeName, name, nameSource, nameRuleId, accountRuleId, extraordinaryRuleId, followedRuleId, groupKey}` |
| `POST /api/transactions/{id}/correction` | `Correction` | `{transaction, resolution, batchId}` |
| `POST /api/transactions/{id}/correction/preview` | `Correction` (escopo `PAYEE`, `AMOUNT` ou `RULE`) | `Preview` |
| `GET /api/review` | `month?` (`yyyy-MM`) | `[{transaction, name, payeeName, statusPending, remember}]` |
| `POST /api/review/{id}` | `Correction` (com `accountId`) | `{transaction, resolution, leftTheQueue: [id], batchId}` |
| `GET /api/payees` | | `[{id (nulo = nome sem cadastro), name, nickname, defaultAccountId, self, generic, identifiers: [{kind, value}], transactionCount, total, lastDate, mergeSuggestions: [{payeeId, name}], ruleIds}]` |
| `POST /api/payees` | `{transactionId}` ou `{name}` (idempotente) | `{payee, batchId}` |
| `PUT /api/payees/{id}` | `{nickname, defaultAccountId, self}` (troca o padrão inteiro) | `{payee, batchId}` |
| `POST /api/payees/{id}/merge` | `{otherId}` ou `{name}` | `{payee, batchId}` |
| `POST /api/payees/{id}/separate` | `{kind, value}` | `{payee, batchId}` |
| `GET /api/payees/{id}/history`, `GET /api/rules/{id}/history` | | `[Batch]` |
| `GET /api/rules` | | `[{rule: Rule, label, followCount, lastMonth}]`, em ordem |
| `POST /api/rules` | `Rule` | `{rule, batchId}` (no topo) |
| `PUT /api/rules/{id}` | `Rule` | `{rule, batchId}` (no lugar; ligar e desligar) |
| `DELETE /api/rules/{id}` | | `{batchId}` |
| `PUT /api/rules/order` | `{ids}` (todas, uma vez cada) | `{batchId}` |
| `POST /api/rules/preview` | `{rule: Rule, delete?}` (sem id = nova; com id = editar; `delete` só usa o id) | `Preview` |
| `GET /api/rules/suggestions` | `transactionId` | `[{signature, kind (REPEATED/SIMILAR), text, command: Correction, reach}]` |
| `POST /api/rules/suggestions/dismiss` | `{signature}` | vazio |
| `GET /api/join-suggestions` | | `[{signature, kind (TRANSFER/ARRIVED/REVERSAL), first, second}]`; aceitar = `POST /api/transactions/{first.id}/join` com `otherId = second.id` |
| `POST /api/join-suggestions/dismiss` | `{signature}` | vazio |

- `Rule`: `{id, priority, enabled, payeeId, counterpartyOp, counterpartyText, descriptionOp,
  descriptionText, channels, direction, amountMin, amountMax, dayMin, dayMax, accountId, document,
  title, counterAccountId, extraordinary}`; operadores `IS`/`CONTAINS`/`STARTS_WITH`; `accountId` é a
  conta do fato (condição), `counterAccountId` a contrapartida (ação). Na entrada, `id` e `priority`
  são ignorados e `enabled` ausente é ligada.
- `Correction`: `{scope (ONLY_THIS padrão, PAYEE, AMOUNT, RULE), accountId, title, note,
  extraordinary, rule: {byPayee, counterpartyOp, counterpartyText, descriptionOp, descriptionText,
  channels, amountMin, amountMax, dayMin, dayMax, sameAccount, document}, adopt: [id], aboveRuleId}`.
  Ausente não muda; título vazio tira; título igual ao nome informado tira o apelido ou o nome.
- `Preview`: `{draftId, changes: [{transactionId, date, amount, nameBefore, nameAfter, accountBefore,
  accountAfter, extraordinaryBefore, extraordinaryAfter, pendingAfter}], takenFrom: [{ruleId, label,
  count}], shadowedBy: [...], manual: [{transactionId, date, amount, name, accountId}], matchCount}`.
- Contas de sistema novas na lista de contas: `system` = `INCOME` ("Receitas") e `YIELD`
  ("Rendimentos").

**Revisão (/code-review)**
- Corrigido, cada um com teste: arquivar uma categoria reclassificava o passado (agora o que já está
  nela fica; `ClassifierTest`, `CorrectionFlowTest`); a V4 quebraria a subida se já houvesse
  "Receitas"/"Rendimentos" (agora adota a categoria de receita do usuário ou renomeia a outra conta;
  conferido aplicando V2–V4 num banco com os dois conflitos); marcar extraordinário num estorno
  juntado estourava; o extraordinário marcado numa pendente se perdia ao classificar (agora pede a
  conta); desfazer o lote de uma regra deixava classificadas as transações que ela pegou depois
  (agora o desfazer reaplica quando mexe no cadastro); editar a regra seguida pela sidebar apagava o
  nome ou a conta que não vinham; a original e a devolução chegando no mesmo lote (R4) reclassificaria
  a original já absorvida; juntar dois lados classificados à mão contava a poupança em dobro (agora o
  fato sempre substitui a contrapartida do mesmo movimento, e o que não fecha é recusado); a fila e a
  tela Regras liam a resolução uma a uma; todo lote relia a tabela inteira de resoluções, e qualquer
  mudança de conta (até renomear) reaplicava o cadastro.
- Não corrigido: nada da lista ficou de fora.

**Pegadinhas**
- O saldo de abertura é `AUTO`: o `Classifier.follows` o exclui pela contrapartida em "Saldo inicial".
- Lançar à mão uma entrada positiva já a põe em Receitas (`AUTO`): teste que esperava pendente precisa
  considerar o automático (o `JoinFlowTest` da R2 mudou por isso).
- Os testes de fluxo de uma classe compartilham o banco: não conte "todas as regras ou favorecidos",
  procure pelo id.
- O Jackson 3 recusa booleano primitivo ausente no corpo: use `Boolean` nas entradas.
- O shell desta máquina come barras invertidas e tropeça em aspas no heredoc: escreva Java pelo Write.
- Um teste que não compila some do relatório do surefire: confira o `ERROR` da compilação, não só o
  "Tests run".

**Pendências descobertas**
- R4: traduzir devoluções e estornos para `Channel.REVERSAL`; a sincronização só cria pendentes (a
  classificação vem do `BatchClosing`); se a R4 mergear antes com uma `V4`, renomear a da R3 para
  `V5`. → resolvida (R4: `Channel.REVERSAL` no `PluggyTranslator`; migrações renumeradas no merge).
- R5: a resolução gravada (`transaction_resolution`) é a fonte do nome, do favorecido e do
  `groupKey`; reaplicar e reler todas as transações ao fim de cada lote de cadastro é o ponto a medir. → [#42](https://github.com/Arthur-Luciani/financas/issues/42).
- R6: o favorecido sem apelido aparece pelo nome normalizado (`GIASSI`); a tela pode mostrar o nome
  informado da transação. Receitas e Rendimentos não se renomeiam nem têm subcategorias. → descartada (triagem de 2026-10-15: só se incomodar no uso).
