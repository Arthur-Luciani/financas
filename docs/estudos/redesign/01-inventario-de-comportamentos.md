# 1. Inventário de comportamentos

Tudo o que o Cofre faz hoje (`bf30ad0`), separado pelo que é **domínio financeiro** e pelo que
é **particularidade da fonte** (o PDF do Santander). É a lista do que precisa sobreviver a
qualquer redesenho.

**Legenda da natureza:**

- **D (domínio):** vale para qualquer fonte; é sobre dinheiro, não sobre PDF.
- **M (misto):** a ideia é de domínio, mas está **expressa nos termos da fonte**. São os
  pontos que mais pedem redesenho: o comportamento fica e a forma muda.
- **F (fonte):** existe por causa do PDF mensal do Santander. Vai para o contexto de
  ingestão (documento 4, D1) ou deixa de existir com o Open Finance.

---

## 1.1 Entrada de dados

| # | Comportamento | Onde | Nat. | O que é, de verdade |
|---|---|---|---|---|
| E1 | Importar o PDF mensal | `ImportStatementUseCase` | F | Uma fonte entregando fatos de uma conta num intervalo |
| E2 | Formato pelo conteúdo (bytes, marcas do layout), OFX recusado | `ContentStatementReader`, `StatementFormat` (ADR-0005) | F | Escolher o tradutor certo para a fonte |
| E3 | Conferência de saldos: inicial + linhas = final, e o saldo de cada dia | `ParsedStatement.checkBalances` | M | **Asserção de saldo**: o saldo que a instituição informa precisa bater com a soma dos lançamentos. Vale para qualquer fonte que informe saldo (o Pluggy informa) |
| E4 | Extrato que não confere não é gravado | `ImportStatementUseCase` | M | Política de ingestão: fato incoerente não entra |
| E5 | Idempotência por (conta, mês) | UK `statement(account, period)` | M | **Deduplicação**. A chave (conta, mês) é do PDF; com o Pluggy a chave é o id do lançamento na instituição |
| E6 | Aviso de mês faltando e de saldo que não encadeia | `Statement.continuesFrom` | M | **Cobertura** da conta: não há buraco entre duas âncoras de saldo |
| E7 | Guardar o PDF e o texto de cada linha | `statement_file`, `raw_text` (ADR-0010) | F→D | **Proveniência**: o dado bruto guardado para sempre. A ideia é de domínio; o formato é da fonte |
| E8 | Reenviar o mesmo PDF completa o arquivo e o texto | `ImportStatementUseCase` | F | Caso particular de conciliação |
| E9 | Reler o extrato com o leitor atual, mantendo decisões, desfazível | `ReprocessStatementUseCase`, `StatementMatcher` | M | **Revisão de fatos vinda da fonte**, separada das decisões. O casamento por posição é do PDF |
| E10 | Anotações rápidas coladas no import, associadas por valor/data | `AttachNotesUseCase`, `QuickNote` (ADR-0006) | M | Enriquecer um lançamento com contexto que a fonte não trouxe (a mensagem do Pix). O Open Finance às vezes traz (`paymentData.reason`) |

## 1.2 O que é uma transação

| # | Comportamento | Onde | Nat. | O que é, de verdade |
|---|---|---|---|---|
| T1 | Valor com sinal, do ponto de vista da conta (negativo = saída) | ADR-0009 | D | Convenção por conta. Só funciona enquanto há **uma** conta, e uma conta de ativo |
| T2 | Tipo (`TransactionKind`) coerente com o sinal | `TransactionKind.accepts` | M | Mistura três coisas: **meio** (Pix, TED, boleto, débito), **direção** (enviado/recebido) e **natureza** (rendimento, devolução) |
| T3 | Data de lançamento e data da compra (débito) | `date`, `purchaseDate` | M | Duas datas de um fato: quando aconteceu e quando foi lançado. No cartão de crédito aparecem mais (fatura, vencimento) |
| T4 | Descrição, favorecido, nº do documento | `description`, `counterparty`, `documentNumber` | M | A **contraparte** e o texto da fonte. No PDF só há o nome, cortado; no Open Finance há CPF/CNPJ, banco, agência e conta |
| T5 | "Nome original": favorecido, senão descrição, e "Rendimento da aplicação" | `Transaction.originalName` | M | Apresentação dependente do tipo da fonte |
| T6 | A transação é imutável; mudanças devolvem outra instância | `Transaction` | D | Bom princípio, independe da fonte |
| T7 | Fatos × decisões | ADR-0010 | D | Distinção central, e já é a semente da separação **lançamento × operação** |

## 1.3 Classificação

| # | Comportamento | Onde | Nat. | O que é, de verdade |
|---|---|---|---|---|
| C1 | Três origens de categoria: `AUTO`, `RULE`, `MANUAL`; `MANUAL` nunca é sobrescrita | `CategorySource` (ADR-0002) | D | Proveniência da decisão |
| C2 | Entradas (TED/Pix recebido, rendimento) → "Não é gasto" | `AutoCategorizer.INCOME` | M | Classificar a **natureza** (receita), não a categoria. Hoje decide pelo tipo do Santander |
| C3 | Estorno: Pix devolvido + Pix enviado de mesmo valor e favorecido → os dois em "Não é gasto" | `AutoCategorizer.pairRefunds` | M | **Operação de estorno** que liga dois lançamentos. Hoje só vale para Pix |
| C4 | Saída para favorecido "sou eu" → "Não é gasto" | `Payee.self`, `Classifier` | M | **Transferência entre contas próprias** expressa como categoria |
| C5 | Favorecido: nomes do extrato (aliases), apelido, categoria padrão | `Payee` (ADR-0008) | D | Cadastro de contrapartes. A identidade **por nome** é limitação da fonte |
| C6 | Juntar nomes cortados em 25 caracteres | tela Favorecidos | F | Contorno de um defeito da fonte; com CPF/CNPJ some |
| C7 | Favorecido genérico (PIX Marketplace, Mercado Pago…) não aprende categoria | `Counterparty.GENERIC` | M | Intermediário de pagamento: a contraparte real está escondida. Com o Open Finance pode vir o `merchant` |
| C8 | "Parece pessoa" decide o padrão do "lembrar" | `Counterparty.looksLikePerson` | M | Heurística sobre o nome. O Open Finance informa o tipo de pessoa (`partiePersonType`) |
| C9 | Regras: lista global, prioridade, condições (favorecido, nome, descrição, tipo, direção, valor, dia) e ações (nome, categoria, extraordinário) | `Rule`, `Classifier` (ADR-0012) | D | Motor de políticas. Algumas condições são vocabulário da fonte (descrição, tipo) |
| C10 | Resolução por campo, em cascata | `Classifier` | D | Domínio puro |
| C11 | Resolução gravada na transação | `Resolution` (V16) | D | Projeção materializada |
| C12 | Prévia, conflitos, sugestões de regra | `RulePreviewer`, `SuggestRulesUseCase` | D | Domínio puro |
| C13 | Reaplicação a cada mudança do cadastro (pendentes e `RULE`) | `Reclassifier` | D | Domínio puro |
| C14 | Categorias em dois níveis, "conta como gasto", arquivar | `Category` (ADR-0003) | D | Domínio puro, **menos** "Não é gasto", que absorve natureza |
| C15 | Extraordinário é marcador, não categoria | ADR-0002 | D | Domínio puro |
| C16 | Nome manual, anotação | `title`, `note` | D | Decisões do usuário sobre a operação |

## 1.4 Decisões e histórico

| # | Comportamento | Onde | Nat. | O que é, de verdade |
|---|---|---|---|---|
| H1 | Toda decisão num lote com antes/depois | `ChangeRecorder` (ADR-0010) | D | Auditoria |
| H2 | Desfazer qualquer lote sem conflito | `UndoBatchUseCase` | D | |
| H3 | Mudança de fato (releitura) também é lote, com fotografia completa | `transaction_fact_change` | M | Revisão de fatos vinda da fonte. Com o Pluggy, ela vira rotina (pendente → efetivado, valor corrigido, lançamento removido) |
| H4 | Transação nova do import não é mudança a desfazer | `ChangeRecorder` | M | Política de ingestão |
| H5 | Revisão: fila de pendentes por mês, atalhos | `ListPendingUseCase`, `CategorizeInReviewUseCase` | D | |
| H6 | Correção na sidebar: "Só esta" × "Regra" | `CorrectTransactionUseCase` | D | |

## 1.5 Leituras

| # | Comportamento | Onde | Nat. | O que é, de verdade |
|---|---|---|---|---|
| L1 | Mês: gasto do dia a dia por categoria, extraordinários, entradas, "sobrou" | `GetMonthSummaryUseCase` | M | Demonstração de resultado do mês. Usa "Não é gasto" e um caso especial de `PIX_RETURNED` |
| L2 | Entrada numa categoria de gasto subtrai do gasto (reembolso) | `GetMonthSummaryUseCase` | D | |
| L3 | Transações: lista do mês com filtros; rendimentos somados numa linha | `ListTransactionsUseCase`, `transactions-page.ts` | M | Agrupamento por `INVESTMENT_YIELD` no front |
| L4 | Conta: saldo do último extrato, livro mês a mês, curva diária, destaques | `GetAccountUseCase` (ADR-0011) | M | **Balanço** de uma conta. Todo derivado do `Statement`; `parse()` tira banco, agência e número do texto |
| L5 | Tendências: meses lado a lado, média, variação | `GetTrendsUseCase` (ADR-0013) | M | A janela começa no primeiro extrato; mês sem extrato é nulo |
| L6 | Recorrentes: detectados nos últimos 6 meses importados | `RecurringDetector` (ADR-0007) | M | Algoritmo de domínio; os "meses" vêm dos extratos e o dia usa `purchaseDate` |
| L7 | Visão geral: meses, "a importar", "a revisar" | `GetOverviewUseCase` | M→F | "A importar" é do PDF mensal (só sai com o mês fechado). "A revisar" é domínio |

---

## Resumo do inventário

| Natureza | Quantos | Exemplos |
|---|---|---|
| **D** domínio | 18 | regras, resolução, histórico, categorias, extraordinário, revisão |
| **M** misto | 23 | conferência de saldos, tipo, contraparte, "Não é gasto", Conta, meses, "a importar" |
| **F** fonte | 5 | importar PDF, formato pelo conteúdo, guardar o PDF, nomes cortados, reenviar PDF |

O que salta aos olhos: **o motor de classificação é quase todo D**, e **quase tudo o que é M
está em três lugares**: o que é uma transação (T2–T5), o que é uma conta e o seu saldo
(E3, E6, L4) e a natureza da operação (C2–C4, L1). São exatamente as três perguntas do
redesenho: **transação, conta e operação financeira.**
