# Referência: lógica do app atual (v0) que vale portar

App antigo (v0): pacotes `dev.financas.{domain,application,infra,presentation}` em
`back/src/main/java/dev/financas/`, commit de referência `dbd70bd`. Ele saiu do repositório na R7
(ADR-0022): os caminhos abaixo valem nesse commit.

**Porte a lógica, não a estrutura.** O v0 foi desenhado em torno do extrato em PDF
(`docs/estudos/redesign/02-mapa-do-acoplamento.md`): a transação pertence ao extrato, a conta é texto, o
tipo é o vocabulário do Santander, "Não é gasto" é categoria. Leia o trecho, entenda o
comportamento e reescreva nas regras do `CLAUDE.md`. **Nunca importe** uma classe do v0 no código
novo (o ArchUnit recusa).

Os **testes do v0** são a melhor descrição do comportamento esperado: use-os como lista de casos
ao escrever os testes novos em TDD.

## Por fase

| Fase | Assunto | Onde no v0 | O que aproveitar | O que muda |
|---|---|---|---|---|
| R0 | SQLite, conversões | `infra/config/DataSourceConfig`, `JdbcConfig`, `SqliteJdbcDialect` | WAL, `busy_timeout`, `BigDecimal` ↔ `TEXT`, datas ISO, enums por nome, boolean 0/1 | propriedade e banco próprios (`cofre.db`) |
| R0 | Backup antes de migrar | `infra/config/BackupBeforeMigrateConfig`, `DatabaseBackup` (ADR-0009) | `VACUUM INTO`, 5 cópias, só quando há migração pendente num banco com dados | pasta e nome do banco novo |
| R0 | SPA no jar | `presentation/web/SpaForwardController`, `SpaNoCacheFilter` | rotas do Angular caem no `index.html`; sem cache no HTML | |
| R0/R2 | Erros da API | `presentation/web/GlobalExceptionHandler` | um formato só, mensagens em PT-BR | |
| R2 | Histórico | `application/history/ChangeRecorder`, `RecordingTransactionRepository`, `RecordingPayeeRepository`, `RecordingRuleRepository`, `UndoBatchUseCase`, `DerivedState`; `infra/history/ChangeHistoryImpl`; migrações `V11`, `V12`, `V13` | lote aberto no ponto de entrada (lote dentro de lote entra no de fora), várias gravações = uma mudança, lote vazio não entra, conflito pelo estado, desfazer como lote novo, gatilhos só de inclusão, fotografias JSON | genérico por tipo de agregado; juntar/separar como decisões |
| R2 | Categorias | `domain/category/Category`, `application/category/*` (ADR-0003) | dois níveis, total = soma das partes, arquivar mãe arquiva filhas, nomes únicos sem caixa, posição = atalho | viram contas de despesa/receita; sem `counts_as_spending` nem `NOT_SPENDING` |
| R3 | Normalização e heurísticas | `domain/transaction/Counterparty` | `key()` (maiúsculas, sem acento, pontuação colapsada), `GENERIC`, `looksLikePerson` (marcadores de empresa) | tipo de pessoa da fonte primeiro; heurística só como plano B |
| R3 | Favorecido | `domain/payee/Payee`, `PayeeBook`; `application/payee/ListPayeesUseCase` (sugestão de junção por prefixo ≥ 20), `EditPayeeUseCase` | aliases, apelido, padrão, "sou eu", junção e separação, criado sob demanda | identificadores (documento, conta) e **conta padrão** |
| R3 | Regras | `domain/rule/Rule`, `TextMatch`; `application/rule/AddRuleUseCase`, `EditRuleUseCase`, `RuleOrder`, `RuleView` (prosa) | condições, validações (genérico sozinho, `contém` < 3), prioridade global, editar no lugar, nova no topo | tipo → **meio**; condições novas (conta, documento); ação de **contrapartida** |
| R3 | Classifier | `domain/rule/Classifier` | resolução por campo em cascata, `groupKeyOf`, `followedRule` | categoria → conta de contrapartida |
| R3 | Reaplicação e resolução gravada | `application/rule/Reclassifier` (ADR-0012, item 9) | reaplicar pendentes e `RULE`, `RULE` que perde o motivo volta a pendente, refazer a resolução ao fim do lote | `AUTO` também reaplicado |
| R3 | Automático | `application/transaction/AutoCategorizer` | entradas → não é gasto, `pairRefunds` (devolução + envio mesmo valor/favorecido, o mais recente até a data) | entrada → Receitas/Rendimentos; estorno → **juntar** |
| R3 | Revisão e correção | `application/review/CategorizeInReviewUseCase`, `ListPendingUseCase`; `application/transaction/CorrectTransactionUseCase`, `RecategorizeUseCase`, `RenameUseCase`; `Transaction.remembersByDefault` | escopos "só esta" / favorecido / valor, "lembrar" padrão por heurística, as iguais saem juntas | |
| R3 | Prévia | `application/rule/RulePreviewer` | simular o cadastro com a mudança: muda, tira de, escondida por, manuais que casa | |
| R3 | Sugestões | `application/rule/SuggestRulesUseCase`, `DismissedSuggestionRepository` | correção repetida (2+ `MANUAL` mesma categoria/favorecido; pessoa só com valor igual), nome parecido (≥ 5), assinatura para "não sugerir" | + sugestão de junção |
| R4 | Casamento de fatos | `application/statement/StatementMatcher`, `ReprocessStatementUseCase` | casar por posição, senão data + valor + favorecido, senão data + valor; fatos mudam, decisões ficam | casamento por id externo e pendente → efetivado |
| R4 | Mensagem do Pix | `domain/transaction/QuickNote`, `application/transaction/AttachNotesUseCase` (ADR-0006) | associação por valor/data, ambiguidade resolvida pelo usuário | a mensagem pode vir da fonte (`paymentData.reason`) |
| R5 | Mês | `application/transaction/GetMonthSummaryUseCase`, `MonthSummary` | dia a dia × com extraordinários, soma das partes, reembolso abate, pendentes em "Sem categoria" | por classe de conta; sem o caso especial `PIX_RETURNED` |
| R5 | Conta | `application/account/GetAccountUseCase` (ADR-0011) | curva por dia, fim do mês, livro mês a mês, destaques | saldo calculado + âncoras; várias contas |
| R5 | Tendências | `application/trend/GetTrendsUseCase` (ADR-0013) e `front/src/app/trend/trends.ts` | mesmos números do Mês, mês sem dados fora das médias, variação relevante (20% e R$ 50) | cobertura no lugar de meses importados |
| R5 | Recorrentes | `domain/recurring/RecurringDetector`, `application/recurring/GetRecurringUseCase` (ADR-0007) | ≥ 2 meses e ≥ 60%, ≤ 2 por mês, ±20% da mediana, ±7 dias, "provável" com 2 meses, identidade do grupo | dia pela data da operação |
| R5 | A fazer | `application/overview/GetOverviewUseCase` | a revisar por mês | "a importar" vira cobertura/conexão |
| R6 | Sidebar | `front/src/app/transaction/correction.ts` (+ `correction.spec.ts`) | regras puras do que salvar em cada caso | categoria → contrapartida; junção |
| R6 | Esconder valores | `front/src/app/shared/privacy.ts`, `format.ts` | um lugar só formata dinheiro | |

## Não portar

- Leitura do PDF e formatos: `infra/statement/*` (`SantanderStatementParser`,
  `ContentStatementReader`, `StatementFormat`), `domain/statement/*` (`Statement`,
  `ParsedStatement`, `StatementLine`, `BalanceCheck`), import e releitura de extrato,
  `statement_file`.
- `TransactionKind` e tudo que decide por ele (substituído por meio + natureza derivada).
- A categoria `NOT_SPENDING` e o `counts_as_spending`.
- `payee_rule` e migrações antigas de transição (V8, V9, V14 na parte de cópia).
- O modal de importar, a tela Extratos e as anotações coladas no import (front).
