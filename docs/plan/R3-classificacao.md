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
- [ ] favorecido com identificadores, conta padrão, "sou eu", genérico, junção
- [ ] regras com as condições novas (meio, conta, documento) e ação de contrapartida
- [ ] `Classifier`, automático (receita, rendimento, estorno, "sou eu"), resolução gravada
- [ ] reaplicação, revisão, correção, prévia, sugestões de regra, sugestão de junção
- [ ] API + histórico de favorecidos e regras
- [ ] testes de domínio (TDD), propriedades e fluxos listados

## Critério de pronto
Os fluxos de revisão, regra, "sou eu", estorno e prévia passam via HTTP; propriedades verdes;
nenhuma transação desequilibrada; CI verde.

## Handoff

**Parcial (sessão 1: parei no fim da etapa 2 do plano, com o domínio pronto).** Branch
`feat/r3-classificacao`, sem PR.

**Feito**
- Mudanças fora da Classificação (em TDD): `Transaction.unclassify` (feito pelo app) e `release` (o
  usuário devolve a classificação ao app, inclusive a manual); `join` em que o fato substitui a
  contrapartida provisória de mesma conta e valor (só quando a junção simples não fecha);
  `SystemAccount.INCOME`/`YIELD`; `Channel.REVERSAL`; `TransactionRepository.findAll`; contraparte em
  `POST /api/transactions`; `ChangeCause` `REVIEW`/`RULES`/`PAYEES`; port `BatchClosing` no
  `ChangeRecorder`.
- `V4__classificacao.sql`, por enquanto só com as duas contas de sistema (as tabelas entram no mesmo
  arquivo, antes de publicar).
- Domínio da Classificação: `CounterpartyNames`, `PayeeIdentifier`, `Payee`, `Payees`, `TextMatch`,
  `Direction`, `Rule`, `RuleOrder`, `Classifier` (com `Decision`, `Resolution`, `NameSource`),
  `RefundPairs`, `RulePreview`, `RuleSuggestions`, `JoinSuggestions`; `ClassificationPropertyTest`
  (conferida no vermelho).

**Falta:** tabelas da V4, repositórios JDBC, `TrackedPayees`/`TrackedRules` + teste de ida e volta
das fotografias, aplicação (`Reclassifier`, `ClassifyOnBatchClose`, casos de uso), API, fluxos via
HTTP, `mvn install`, `/code-review`, ADR-0017, handoff final, PR e CI.

**Decisões do usuário:** Receitas e Rendimentos como contas de sistema; estorno automático só com
`REVERSAL`; "sou eu" com conta acompanhada → sugestão de junção (`ARRIVED`); entrada de "sou eu" sem
regra fica pendente.

**Pegadinhas:** o saldo de abertura é `AUTO` (o `follows` o exclui pela contrapartida em "Saldo
inicial"); o shell desta máquina come barras invertidas em heredoc (escreva Java pelo Write).
