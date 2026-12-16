import type { components } from './schema';

/**
 * O contrato da API do Cofre (ADR-0032): os tipos vêm do `schema.d.ts`, que o `openapi-typescript` gera do
 * `contrato/openapi.json`, que por sua vez o back gera dos controllers e records de `web/`. Este arquivo só
 * dá nome curto a eles (e aos enums) para o resto do front; o que mudar na API muda aqui sozinho. Não se
 * escreve campo à mão. Valores em reais chegam como número JSON com duas casas, **no sinal do livro** (ativo e
 * despesa crescem no positivo; passivo, receita e patrimônio, no negativo), salvo onde o comentário diz outra
 * coisa. Datas "yyyy-MM-dd", meses "yyyy-MM", instantes ISO-8601.
 *
 * Ficam escritos à mão só os tipos que o esquema não tem: o erro da API, o filtro (parâmetros de consulta), o
 * corpo de criar conta, o enum que o back manda como texto e o que o front monta (`Learned`).
 */
type S = components['schemas'];

// ---------------------------------------------------------------- Livro: contas

export type AccountClass = NonNullable<Account['klass']>;

export type AccountType = NonNullable<Account['type']>;

/** As contas de sistema: "A classificar", "Saldo inicial", "Contas próprias…", "Receitas", "Rendimentos". */
export type SystemAccount = NonNullable<Account['system']>;

export type Account = S['dev.financas.ledger.web.account.AccountView'];

/** Só no front: o corpo de `POST /api/accounts` (o record do back tem todos os campos obrigatórios no esquema). */
export interface NewAccount {
  name: string;
  type: AccountType;
  klass?: AccountClass;
  parentId?: number | null;
}

export type DateRange = S['dev.financas.ledger.domain.balance.DateRange'];

/** Uma âncora conferida: o saldo que a fonte disse e o que o Livro calcula, no sinal do livro. */
export type Anchor = S['dev.financas.ledger.web.balance.BalanceController.AnchorView'];

// ---------------------------------------------------------------- Livro: transações

export type Nature = NonNullable<S['dev.financas.ledger.web.transaction.TransactionView.NatureView']['nature']>;

export type Channel = NonNullable<Entry['channel']>;

export type EntryStatus = NonNullable<Entry['status']>;

/** Fato (numa conta acompanhada, vindo da fonte) ou contrapartida (decisão). */
export type EntryRole = NonNullable<Entry['role']>;

export type ClassificationSource = NonNullable<Transaction['source']>;

export type PersonType = NonNullable<Counterparty['personType']>;

/** A contraparte como a fonte informou. */
export type Counterparty = S['dev.financas.ledger.web.transaction.TransactionView.CounterpartyView'];

export type Entry = S['dev.financas.ledger.web.transaction.TransactionView.EntryView'];

export type Transaction = S['dev.financas.ledger.web.transaction.TransactionView'];

export type TransactionChange = S['dev.financas.ledger.web.transaction.TransactionController.TransactionChange'];

// ---------------------------------------------------------------- Histórico

export type ChangeCause = NonNullable<ChangeSet['cause']>;

export type ChangeSet = S['dev.financas.history.web.ChangeSetView'];

/** Uma página do histórico (`GET /api/history`). */
export type ChangeSetPage = S['dev.financas.history.web.HistoryController.HistoryResponse'];

/** Só no front: o erro da API: `{code, message}`; no conflito de desfazer, as alterações que ainda têm efeito. */
export interface ApiError {
  code: 'INVALID' | 'NOT_FOUND' | 'CONFLICT' | 'UNDO_CONFLICT' | 'SOURCE' | 'INTERNAL' | 'HOST_NOT_ALLOWED';
  message: string;
  conflicts?: ChangeSet[];
}

// ---------------------------------------------------------------- Classificação

export type TextOp = NonNullable<CorrectionRule['counterpartyOp']>;

/** Só no front: o back manda o `nameSource` da resolução como texto. */
export type NameSource = 'MANUAL' | 'RULE' | 'NICKNAME' | 'REPORTED';

export type Resolution = S['dev.financas.classification.web.correction.CorrectionController.ResolutionView'];

export type CorrectionScope = NonNullable<Correction['scope']>;

/** A regra da correção: o mesmo formato de `/api/rules` (ADR-0038), só com as condições. Valores sem sinal. */
export type CorrectionRule = S['dev.financas.classification.web.rule.RuleRequest'];

/**
 * A correção (sidebar, revisão, sugestão aceita). Campo ausente não muda; título vazio tira;
 * título igual ao nome informado tira o apelido ou o nome.
 */
export type Correction = S['dev.financas.classification.web.correction.CorrectionRequest'];

export type CorrectionResult = S['dev.financas.classification.web.correction.CorrectionController.CorrectionResponse'];
/** O que uma decisão gravou (a correção, a revisão e a regra devolvem): o aviso sai só disto (#476). */
export type Outcome = S['dev.financas.classification.web.correction.OutcomeView'];
/** A regra gravada pelo editor, com a alteração e o que ela ensinou. */
export type RuleChange = S['dev.financas.classification.web.rule.RuleController.RuleChange'];

export type PreviewChange = S['dev.financas.classification.application.rule.PreviewReport.Change'];

export type PreviewRuleCount = S['dev.financas.classification.application.rule.PreviewReport.RuleCount'];

export type PreviewManual = S['dev.financas.classification.application.rule.PreviewReport.Manual'];

/** A prévia de uma mudança no cadastro (ADR-0012, item 5). */
export type Preview = S['dev.financas.classification.application.rule.PreviewReport'];

export type ReviewItem = S['dev.financas.classification.web.correction.CorrectionController.ReviewItem'];
export type ReviewGuess = S['dev.financas.classification.web.correction.Guess'];

export type ReviewedItem = S['dev.financas.classification.web.correction.CorrectionController.ReviewedItem'];
export type ReviewMonth = S['dev.financas.classification.web.correction.CorrectionController.ReviewMonth'];
export type ReviewResult = S['dev.financas.classification.web.correction.CorrectionController.ReviewResponse'];
/** A mudança de uma revisada (ADR-0033, item 5): a categoria nova (só ela muda). */
export type ReviewEdit = S['dev.financas.classification.web.correction.ReviewEditRequest'];
/** O que a mudança de uma revisada faz, antes de salvar. */
export type ReviewEditPreview = S['dev.financas.classification.web.correction.CorrectionController.ReviewEditPreview'];
export type ReviewEditResult = S['dev.financas.classification.web.correction.CorrectionController.ReviewEditResponse'];

export type Direction = NonNullable<Rule['direction']>;

/** Uma regra (ADR-0012). `accountId` é a conta do fato (condição); `counterAccountId`, a contrapartida (ação). */
export type Rule = S['dev.financas.classification.web.rule.RuleView'];

/** O corpo de criar, editar e pré-visualizar uma regra: sem `priority`, e com `id` só na prévia de edição. */
export type RuleDraft = S['dev.financas.classification.web.rule.RuleRequest'];

export type RuleEntry = S['dev.financas.classification.web.rule.RuleEntry'];

/** Uma página das regras, com as contagens dos filtros. */
export type RulePage = S['dev.financas.classification.web.rule.RuleController.RulePage'];

export type RuleSuggestion = S['dev.financas.classification.web.rule.RuleController.SuggestionView'];

export type PayeeIdentifierKind = NonNullable<PayeeIdentifier['kind']>;

export type PayeeIdentifier = S['dev.financas.classification.domain.payee.PayeeIdentifier'];

export type Payee = S['dev.financas.classification.web.payee.PayeeController.PayeeView'];

/** Um apelido que o "Padronizar nomes" gravaria: o nome como o banco manda e como ficaria. */
export type StandardizeProposal = S['dev.financas.classification.application.payee.StandardizePayeeNamesUseCase.Proposal'];

export type PayeeEntry = S['dev.financas.classification.web.payee.PayeeController.PayeeEntry'];

/** Uma página de Favorecidos, com as regras de cada um e as regras gerais. */
export type PayeePage = S['dev.financas.classification.web.payee.PayeeController.PayeePage'];

/** Uma opção do seletor de favorecido (#573): o nome mostrado, o outro nome (com apelido) e quantas transações tem. */
export type PayeeOption = S['dev.financas.classification.web.payee.PayeeController.PayeeOption'];

/** As opções do seletor de favorecido e quantos favorecidos o cadastro tem. */
export type PayeeOptions = S['dev.financas.classification.web.payee.PayeeController.PayeeOptions'];

/** Um identificador do favorecido com quantas transações chegaram por ele. */
export type PayeeIdentifierCount = PayeeEntry['identifiers'][number];

/** A sugestão de juntar, com o que se compara com o outro. */
export type MergeSuggestion = PayeeEntry['mergeSuggestions'][number];

export type JoinKind = NonNullable<JoinSuggestion['kind']>;

export type JoinSuggestion = S['dev.financas.classification.web.suggestion.JoinSuggestionController.JoinSuggestionView'];

// ---------------------------------------------------------------- Fontes

export type ConnectionStatus = NonNullable<Connection['status']>;

export type Connection = S['dev.financas.sources.web.connection.ConnectionView'];

export type SyncResult = S['dev.financas.sources.web.connection.ConnectionController.SyncView'];

export type SourceRecord = S['dev.financas.sources.web.record.SourceRecordController.SourceRecordView'];

// ---------------------------------------------------------------- Leituras

export type CoverageLevel = NonNullable<Month['coverage']>;

/** Com e sem os extraordinários. Gasto e entradas positivos. */
export type Totals = S['dev.financas.insights.domain.month.Totals'];

export type MonthLine = S['dev.financas.insights.domain.month.MonthLine'];

export type MonthPart = S['dev.financas.insights.domain.month.Part'];

export type MonthGroup = S['dev.financas.insights.domain.month.CategoryGroup'];

export type Month = S['dev.financas.insights.web.month.MonthController.MonthResponse'];

/**
 * Só no front: os parâmetros de consulta. Sem `from` e `to`, só com `payeeId` ou `categoryId`: o do favorecido ou da
 * conta, de qualquer data, uma página por vez (`offset`, `limit`), com o `total` e o gasto de todas.
 */
export interface SearchFilter {
  from?: string;
  to?: string;
  q?: string;
  categoryId?: number;
  nature?: Nature;
  extraordinary?: boolean;
  pending?: boolean;
  /** só as ainda pendentes no banco (as que o Mês conta em `provisionalCount`) */
  provisional?: boolean;
  /** o favorecido cadastrado, com todos os nomes juntados nele */
  payeeId?: number;
  /** sem período, a página: a partir desta (de 0) */
  offset?: number;
  /** sem período, quantas por página (o back devolve 50 sem ela) */
  limit?: number;
}

export type SearchRow = S['dev.financas.insights.web.search.SearchController.Row'];

export type SearchResult = S['dev.financas.insights.web.search.SearchController.SearchResponse'];

export type NetWorthAccount = S['dev.financas.insights.web.account.AccountActivityController.AccountResponse'];

/** O que cada devedor deve (o bloco "A receber" das Contas); saldo negativo: o usuário deve a ele. */
export type Receivables = S['dev.financas.insights.application.receivable.GetReceivablesUseCase.Receivables'];

export type Receivable = S['dev.financas.insights.application.receivable.GetReceivablesUseCase.Receivable'];

export type NetWorth = S['dev.financas.insights.web.account.AccountActivityController.NetWorthResponse'];

export type AccountActivity = S['dev.financas.insights.web.account.AccountActivityController.ActivityResponse'];

/** Média e variação prontas (ADR-0013, mudado na R5): o front só formata. */
export type Comparison = S['dev.financas.insights.domain.trend.Comparison'];

export type TrendMonth = S['dev.financas.insights.domain.trend.TrendMonth'];

export type PartTrend = S['dev.financas.insights.domain.trend.PartTrend'];

export type CategoryTrend = S['dev.financas.insights.domain.trend.CategoryTrend'];

export type Trends = S['dev.financas.insights.web.trend.TrendController.TrendsResponse'];

export type RecurringItem = S['dev.financas.insights.web.recurring.RecurringController.Item'];

export type Recurring = S['dev.financas.insights.web.recurring.RecurringController.RecurringResponse'];

export type Overview = S['dev.financas.insights.domain.overview.Overview'];

// --- o que o Cofre aprendeu (ADR-0027) ---

export type LearnedKind = 'RULE_NEW' | 'RULE_EDITED' | 'DEFAULT_CATEGORY' | 'JOINED';

/** Só no front: uma coisa que o Cofre aprendeu na semana, montada das leituras da API. */
export interface Learned {
  kind: LearnedKind;
  at: string;
  /** a regra de agora, em RULE_NEW e RULE_EDITED */
  rule: Rule | null;
  payeeId: number | null;
  /** o favorecido da regra ou o que ficou ao juntar */
  payeeName: string | null;
  /** a categoria da regra */
  accountId: number | null;
  /** em JOINED, o nome que foi juntado */
  joinedName: string | null;
}

// --- sistema (boot) ---

/** Por onde o Cofre abre fora deste PC (`GET /api/sistema/acesso`; I2). */
export type Access = S['dev.financas.boot.application.access.GetAccessUseCase.Access'];

// ---------------------------------------------------------------- Sistema: atualizar pelo app (I3)

/** Como foi a consulta às releases. */
export type UpdateCheck = NonNullable<UpdateStatus['check']>;

/** Em que pé está uma atualização pedida. */
export type UpdateState = NonNullable<UpdateStatus['state']>;

export type UpdateNotes = S['dev.financas.boot.web.update.UpdateController.NotesView'];

export type UpdateResult = S['dev.financas.boot.web.update.UpdateController.ResultView'];

export type UpdateStatus = S['dev.financas.boot.web.update.UpdateController.UpdateView'];

// ---------------------------------------------------------------- Sistema: configuração (#422)

export type PluggySettings = S['dev.financas.sources.web.connection.ConnectionSettingsController.PluggySettingsView'];

export type PluggySettingsInput = S['dev.financas.sources.web.connection.ConnectionSettingsController.PluggySettingsInput'];

export type OrderSettings = S['dev.financas.classification.web.order.OrderSettingsController.OrderSettingsView'];

export type OrderSettingsInput = S['dev.financas.classification.web.order.OrderSettingsController.OrderSettingsInput'];

/** O resultado de um botão Testar: falha do teste não é erro da API (200 com `ok: false`). */
export type SettingsTest = S['dev.financas.classification.web.order.OrderSettingsController.SettingsTestView'];

/** O servidor do Ollama visto pelo Cofre e a opção de ligar ao entrar no Windows (ADR-0054). */
export type OllamaServerState = S['dev.financas.classification.web.order.OllamaController.OllamaView'];

export type OllamaStatus = OllamaServerState['status'];

// ---------------------------------------------------------------- Pedidos do email e trabalho em segundo plano (ADR-0045)

/** O resultado da busca do pedido de uma transação no email. */
export type OrderResult = S['dev.financas.classification.web.order.OrderController.OrderResultView'];

export type OrderStatus = OrderResult['status'];

/** Uma publicação de evento que falhou, para a seção "Em segundo plano" do Sistema. */
export type BackgroundFailure = S['dev.financas.boot.web.background.BackgroundController.FailureView'];

export type BackgroundState = BackgroundFailure['state'];

export type SplitBillRequest = S['dev.financas.classification.web.split.SplitBillController.SplitBillRequest'];
export type SplitBillDebtor = S['dev.financas.classification.web.split.SplitBillController.DebtorRequest'];
export type SplitBillResult = S['dev.financas.classification.web.split.SplitBillController.SplitBillResponse'];
