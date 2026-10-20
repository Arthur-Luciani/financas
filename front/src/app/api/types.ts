/**
 * O contrato da API do Cofre (handoffs da R2 à R5), num lugar só. Valores em reais chegam
 * como número JSON com duas casas, **no sinal do livro** (ativo e despesa crescem no positivo;
 * passivo, receita e patrimônio, no negativo), salvo onde o comentário diz outra coisa. Datas
 * "yyyy-MM-dd", meses "yyyy-MM", instantes ISO-8601.
 */

// ---------------------------------------------------------------- Livro: contas

export type AccountClass = 'ASSET' | 'LIABILITY' | 'EXPENSE' | 'INCOME' | 'EQUITY';

export type AccountType =
  | 'CHECKING'
  | 'SAVINGS'
  | 'PAYMENT'
  | 'INVESTMENT'
  | 'CASH'
  | 'OWN_UNTRACKED'
  | 'CREDIT_CARD'
  | 'LOAN'
  | 'CATEGORY'
  | 'SYSTEM';

/** As contas de sistema: "A classificar", "Saldo inicial", "Contas próprias…", "Receitas", "Rendimentos". */
export type SystemAccount = 'SUSPENSE' | 'OPENING_BALANCE' | 'OWN_UNTRACKED' | 'INCOME' | 'YIELD';

export interface Account {
  id: number;
  name: string;
  klass: AccountClass;
  type: AccountType;
  /** conta de despesa ou de receita: na tela, "categoria" */
  category: boolean;
  /** null = de topo */
  parentId: number | null;
  /** ordem entre as irmãs */
  position: number;
  archived: boolean;
  system: SystemAccount | null;
  openedOn: string | null;
  closedOn: string | null;
  institution: string | null;
  identification: string | null;
}

export interface NewAccount {
  name: string;
  type: AccountType;
  klass?: AccountClass;
  parentId?: number | null;
}

export interface DateRange {
  from: string;
  to: string;
}

/** Uma âncora conferida: o saldo que a fonte disse e o que o Livro calcula, no sinal do livro. */
export interface Anchor {
  date: string;
  balance: number;
  computed: number;
  difference: number;
  matches: boolean;
}

// ---------------------------------------------------------------- Livro: transações

export type Nature = 'EXPENSE' | 'INCOME' | 'TRANSFER' | 'DEBT_PAYMENT' | 'REFUND' | 'REVERSAL' | 'ADJUSTMENT' | 'PENDING';

export type Channel =
  | 'PIX'
  | 'TED'
  | 'BOLETO'
  | 'DEBIT'
  | 'CREDIT'
  | 'FEE'
  | 'YIELD'
  | 'WITHDRAWAL'
  | 'DEPOSIT'
  | 'REVERSAL'
  | 'OTHER';

export type EntryStatus = 'PENDING' | 'POSTED' | 'REMOVED';

/** Fato (numa conta acompanhada, vindo da fonte) ou contrapartida (decisão). */
export type EntryRole = 'FACT' | 'COUNTER';

export type ClassificationSource = 'AUTO' | 'RULE' | 'MANUAL';

export type PersonType = 'INDIVIDUAL' | 'COMPANY';

/** A contraparte como a fonte informou. */
export interface Counterparty {
  name: string | null;
  document: string | null;
  personType: PersonType | null;
  bank: string | null;
  branch: string | null;
  accountNumber: string | null;
}

export interface Entry {
  id: number;
  accountId: number;
  accountClass: AccountClass;
  accountType: AccountType;
  accountSystem: SystemAccount | null;
  amount: number;
  /** a data na conta */
  postedOn: string;
  status: EntryStatus;
  role: EntryRole;
  channel: Channel | null;
  description: string | null;
  counterparty: Counterparty | null;
}

export interface Transaction {
  id: number;
  /** a data da operação (a do Mês) */
  date: string;
  title: string | null;
  note: string | null;
  extraordinary: boolean;
  source: ClassificationSource | null;
  /** tem contrapartida em "A classificar" */
  pending: boolean;
  natures: { nature: Nature; amount: number }[];
  /** os de fato primeiro */
  entries: Entry[];
}

export interface TransactionChange {
  transaction: Transaction;
  batchId: number | null;
}

// ---------------------------------------------------------------- Histórico

export type ChangeCause =
  | 'TRANSACTION'
  | 'ACCOUNTS'
  | 'REVIEW'
  | 'RULES'
  | 'PAYEES'
  | 'ANCHOR'
  | 'SYNC'
  | 'MIGRATION'
  | 'DEMO'
  | 'UNDO';

export interface Batch {
  id: number;
  at: string;
  cause: ChangeCause;
  summary: string;
  changeCount: number;
  /** o lote que este desfaz */
  undoes: number | null;
  /** o lote que desfez este */
  undoneBy: number | null;
  undoable: boolean;
}

/** Uma página do histórico (`GET /api/history`). */
export interface BatchPage {
  /** quantos lotes há (até o `upTo` pedido) */
  total: number;
  /** o lote mais novo considerado; nulo sem lotes */
  newest: number | null;
  batches: Batch[];
}

/** O erro da API: `{code, message}`; no conflito de desfazer, os lotes que ainda têm efeito. */
export interface ApiError {
  code: 'INVALID' | 'NOT_FOUND' | 'CONFLICT' | 'UNDO_CONFLICT' | 'SOURCE' | 'INTERNAL' | 'HOST_NOT_ALLOWED';
  message: string;
  conflicts?: Batch[];
}

// ---------------------------------------------------------------- Classificação

export type TextOp = 'IS' | 'CONTAINS' | 'STARTS_WITH';

export type NameSource = 'MANUAL' | 'RULE' | 'NICKNAME' | 'REPORTED';

export interface Resolution {
  transactionId: number;
  payeeId: number | null;
  payeeName: string | null;
  name: string;
  nameSource: NameSource;
  nameRuleId: number | null;
  accountRuleId: number | null;
  extraordinaryRuleId: number | null;
  /** a regra que a transação segue (a da conta, senão a do nome, senão a do extraordinário) */
  followedRuleId: number | null;
  groupKey: string | null;
  /** o favorecido tem nome genérico: o padrão dele não guarda categoria */
  genericPayee: boolean;
}

export type CorrectionScope = 'ONLY_THIS' | 'PAYEE' | 'AMOUNT' | 'RULE';

/** As condições da regra da sidebar; a direção é sempre a da transação. Valores sem sinal. */
export interface CorrectionRule {
  byPayee: boolean;
  counterpartyOp: TextOp | null;
  counterpartyText: string | null;
  descriptionOp: TextOp | null;
  descriptionText: string | null;
  channels: Channel[] | null;
  amountMin: number | null;
  amountMax: number | null;
  dayMin: number | null;
  dayMax: number | null;
  sameAccount: boolean;
  document: string | null;
}

/**
 * A correção (sidebar, revisão, sugestão aceita). Campo ausente não muda; título vazio tira;
 * título igual ao nome informado tira o apelido ou o nome.
 */
export interface Correction {
  scope?: CorrectionScope;
  accountId?: number | null;
  title?: string | null;
  note?: string | null;
  extraordinary?: boolean | null;
  rule?: CorrectionRule | null;
  adopt?: number[];
  aboveRuleId?: number | null;
}

export interface CorrectionResult {
  transaction: Transaction;
  resolution: Resolution;
  batchId: number | null;
}

export interface PreviewChange {
  transactionId: number;
  date: string;
  /** a soma dos fatos, no sinal do livro */
  amount: number;
  nameBefore: string;
  nameAfter: string;
  accountBefore: number | null;
  accountAfter: number | null;
  extraordinaryBefore: boolean;
  extraordinaryAfter: boolean;
  /** volta para a revisão */
  pendingAfter: boolean;
}

export interface PreviewRuleCount {
  ruleId: number;
  label: string;
  count: number;
}

export interface PreviewManual {
  transactionId: number;
  date: string;
  amount: number;
  name: string;
  accountId: number | null;
}

/** A prévia de uma mudança no cadastro (ADR-0012, item 5). */
export interface Preview {
  /** a regra simulada (-1 = nova); null ao mexer só no favorecido */
  draftId: number | null;
  changes: PreviewChange[];
  takenFrom: PreviewRuleCount[];
  shadowedBy: PreviewRuleCount[];
  manual: PreviewManual[];
  matchCount: number;
}

export interface ReviewItem {
  transaction: Transaction;
  name: string;
  payeeName: string | null;
  /** algum fato ainda pendente na fonte */
  statusPending: boolean;
  /** "lembrar" já marcado (favorecido não genérico) */
  remember: boolean;
}

export interface ReviewResult {
  transaction: Transaction;
  resolution: Resolution;
  /** as que saíram da fila junto (as iguais) */
  leftTheQueue: number[];
  batchId: number | null;
}

export type Direction = 'IN' | 'OUT';

/** Uma regra (ADR-0012). `accountId` é a conta do fato (condição); `counterAccountId`, a contrapartida (ação). */
export interface Rule {
  id: number | null;
  priority: number | null;
  enabled: boolean | null;
  payeeId: number | null;
  counterpartyOp: TextOp | null;
  counterpartyText: string | null;
  descriptionOp: TextOp | null;
  descriptionText: string | null;
  channels: Channel[] | null;
  direction: Direction | null;
  amountMin: number | null;
  amountMax: number | null;
  dayMin: number | null;
  dayMax: number | null;
  accountId: number | null;
  document: string | null;
  title: string | null;
  counterAccountId: number | null;
  extraordinary: boolean | null;
}

export interface RuleEntry {
  rule: Rule;
  /** a regra em prosa */
  label: string;
  followCount: number;
  lastMonth: string | null;
}

export interface RuleSuggestion {
  signature: string;
  kind: 'REPEATED' | 'SIMILAR';
  text: string;
  command: Correction;
  reach: number;
}

export type PayeeIdentifierKind = 'DOCUMENT' | 'ACCOUNT' | 'NAME';

export interface PayeeIdentifier {
  kind: PayeeIdentifierKind;
  value: string;
}

export interface Payee {
  id: number;
  name: string;
  nickname: string | null;
  defaultAccountId: number | null;
  self: boolean;
  generic: boolean;
  identifiers: PayeeIdentifier[];
}

export interface PayeeEntry {
  /** null = nome sem cadastro */
  id: number | null;
  name: string;
  nickname: string | null;
  defaultAccountId: number | null;
  self: boolean;
  generic: boolean;
  identifiers: PayeeIdentifier[];
  transactionCount: number;
  /** a soma dos fatos, no sinal do livro */
  total: number;
  lastDate: string | null;
  mergeSuggestions: { payeeId: number | null; name: string }[];
  ruleIds: number[];
  /** as contas onde estão as transações dele, que não servem de conta padrão */
  factAccountIds: number[];
}

export type JoinKind = 'TRANSFER' | 'ARRIVED' | 'REVERSAL';

export interface JoinSuggestion {
  signature: string;
  kind: JoinKind;
  first: Transaction;
  second: Transaction;
}

// ---------------------------------------------------------------- Fontes

export type ConnectionStatus = 'NEW' | 'OK' | 'UPDATING' | 'LOGIN_ERROR' | 'OUTDATED';

export interface Connection {
  id: number;
  source: 'PLUGGY';
  itemId: string;
  status: ConnectionStatus;
  statusLabel: string;
  statusDetail: string | null;
  lastSyncAt: string | null;
  sourceUpdatedAt: string | null;
  credentials: 'CONFIGURED' | 'MISSING';
  /** o arquivo das credenciais que o back lê (o mesmo que a sincronização cita quando falta) */
  credentialsFile: string;
  accounts: {
    externalId: string;
    kind: 'CHECKING' | 'SAVINGS' | 'CREDIT_CARD' | 'OTHER';
    name: string;
    /** null = ignorada */
    accountId: number | null;
  }[];
}

export interface SyncResult {
  connection: Connection;
  /** leu as transações (o Pluggy tinha novidade ou foi pedido) */
  read: boolean;
  created: number;
  revised: number;
  removed: number;
  anchors: (Anchor & { accountId: number })[];
  /** lançamentos removidos pela fonte que estavam numa junção */
  removedFromJoined: number[];
  batchId: number | null;
}

export interface SourceRecord {
  id: number;
  connectionId: number;
  kind: 'ACCOUNT' | 'TRANSACTION';
  externalId: string;
  providerId: string | null;
  receivedAt: string;
  /** o JSON da fonte, como chegou (já lido) */
  payload: unknown;
}

// ---------------------------------------------------------------- Leituras

export type CoverageLevel = 'COVERED' | 'PARTIAL' | 'NONE';

/** Com e sem os extraordinários. Gasto e entradas positivos. */
export interface Totals {
  total: number;
  dayToDay: number;
}

export interface MonthLine {
  transactionId: number;
  date: string;
  name: string;
  /** no gasto, o reembolso vem negativo */
  amount: number;
  extraordinary: boolean;
  /** algum fato ainda pendente na fonte */
  provisional: boolean;
  note: string | null;
  /** o meio do lançamento de fato; null se lançado sem */
  channel: Channel | null;
}

export interface MonthPart {
  /** null = "geral" (na própria categoria de topo) */
  accountId: number | null;
  totals: Totals;
  lines: MonthLine[];
}

export interface MonthGroup {
  /** null = "Sem categoria", sempre por último */
  accountId: number | null;
  totals: Totals;
  parts: MonthPart[];
}

export interface Month {
  period: string;
  coverage: CoverageLevel;
  spent: Totals;
  income: number;
  left: number;
  pendingCount: number;
  provisionalCount: number;
  spending: MonthGroup[];
  incomes: MonthGroup[];
}

/** Sem `from` e `to`, só com `payeeId`: tudo do favorecido, de qualquer data. */
export interface SearchFilter {
  from?: string;
  to?: string;
  q?: string;
  categoryId?: number;
  nature?: Nature;
  extraordinary?: boolean;
  pending?: boolean;
  /** o favorecido cadastrado, com todos os nomes juntados nele */
  payeeId?: number;
}

export interface SearchRow {
  transaction: Transaction;
  name: string;
  payeeName: string | null;
}

export interface SearchResult {
  spent: number;
  transactions: SearchRow[];
}

export interface NetWorthAccount {
  accountId: number;
  name: string;
  klass: AccountClass;
  type: AccountType;
  closedOn: string | null;
  /** no sinal da classe */
  balance: number;
  balanceWithPending: number;
  lastAnchor: Anchor | null;
  coverage: DateRange[];
}

export interface NetWorth {
  date: string;
  assets: number;
  liabilities: number;
  total: number;
  accounts: NetWorthAccount[];
}

export interface AccountActivity {
  accountId: number;
  /** no sinal da classe */
  balance: number;
  balanceWithPending: number;
  lastAnchor: Anchor | null;
  coverage: DateRange[];
  days: { date: string; balance: number }[];
  months: { period: string; opening: number; income: number; outflow: number; closing: number; coverage: CoverageLevel }[];
  highlights: { transactionId: number; date: string; name: string; amount: number; extraordinary: boolean }[];
}

/** Média e variação prontas (ADR-0013, mudado na R5): o front só formata. */
export interface Comparison {
  last: number | null;
  average: number | null;
  baseMonths: number;
  diff: number | null;
  /** fração (0,25 = 25%) */
  change: number | null;
  isNew: boolean;
  relevant: boolean;
}

export interface TrendMonth {
  period: string;
  coverage: CoverageLevel;
  inProgress: boolean;
  spent: Totals;
  income: number;
  left: number;
  pendingCount: number;
  provisionalCount: number;
}

export interface PartTrend {
  accountId: number | null;
  /** um por mês da janela; null sem cobertura */
  values: (Totals | null)[];
  total: Comparison;
  dayToDay: Comparison;
}

export interface CategoryTrend extends PartTrend {
  parts: PartTrend[];
  payees: { payeeId: number | null; name: string; total: Totals; average: Totals; months: number }[];
}

export interface Trends {
  to: string;
  months: TrendMonth[];
  categories: CategoryTrend[];
}

export interface RecurringItem {
  groupKey: string;
  name: string;
  /** a categoria da ocorrência mais recente; null se pendente */
  categoryId: number | null;
  latestTransactionId: number | null;
  typicalAmount: number;
  months: string[];
  /** "provável" quando falso */
  confident: boolean;
  paidAmount: number | null;
  paidOn: string | null;
  occurrences: { transactionId: number; date: string; amount: number; name: string }[];
}

export interface Recurring {
  period: string;
  months: string[];
  items: RecurringItem[];
  dismissed: RecurringItem[];
  committed: number;
  dailySpent: number;
}

export interface Overview {
  months: { period: string; coverage: CoverageLevel }[];
  lastMonth: string | null;
  toReview: { period: string; count: number; outflow: number }[];
  /** `since` null = conta com lançamentos nunca conferida */
  stale: { accountId: number; name: string; since: string | null }[];
  divergences: { accountId: number; name: string; date: string; balance: number; computed: number; difference: number }[];
}

// --- o ciclo do Início (N3, ADR-0027) ---

/** NONE: nada chegou ainda; PENDING: faltam para conferir; UP_TO_DATE: tudo classificado; NOTHING_NEW: e a última sincronização não trouxe nada. */
export type CycleState = 'NONE' | 'PENDING' | 'UP_TO_DATE' | 'NOTHING_NEW';

export type LearnedKind = 'RULE_NEW' | 'RULE_EDITED' | 'DEFAULT_CATEGORY' | 'JOINED';

/** Uma coisa que o Cofre aprendeu na semana. */
export interface Learned {
  kind: LearnedKind;
  at: string;
  /** a regra de agora, em RULE_NEW e RULE_EDITED */
  rule: Rule | null;
  payeeId: number | null;
  /** o favorecido da regra, o da categoria padrão ou o que ficou ao juntar */
  payeeName: string | null;
  /** a categoria da regra ou a categoria padrão */
  accountId: number | null;
  /** em JOINED, o nome que foi juntado */
  joinedName: string | null;
}

/**
 * A última sincronização com novidade (`GET /api/cycle`): chegaram = classifiquei sozinho + ficaram para você;
 * `missing` são as que ficaram e ainda estão pendentes. Conta os lançamentos que o banco mandou.
 */
export interface Cycle {
  state: CycleState;
  batchId: number | null;
  lastNewsAt: string | null;
  lastSyncAt: string | null;
  arrived: number;
  classified: number;
  leftForYou: number;
  missing: number;
  /** os mais recentes, no máximo 3 */
  learned: Learned[];
  learnedTotal: number;
}

// --- sistema (boot) ---

/** Por onde o Cofre abre fora deste PC (`GET /api/sistema/acesso`; I2). */
export interface Access {
  /** o endereço do `tailscale serve` (`https://<pc>.<tailnet>.ts.net:7320`); null sem o Tailscale */
  tailnetUrl: string | null;
}

// ---------------------------------------------------------------- Sistema: atualizar pelo app (I3)

/** Como foi a consulta às releases. */
export type UpdateCheck = 'OK' | 'UNAVAILABLE' | 'NO_TOKEN' | 'TOKEN_REJECTED' | 'DISABLED';

/** Em que pé está uma atualização pedida. */
export type UpdateState = 'IDLE' | 'RUNNING' | 'FAILED';

export interface UpdateNotes {
  version: string;
  /** seções em português ("Novidades", "Correções"); título vazio para os itens sem seção */
  sections: { title: string; items: string[] }[];
}

export interface UpdateResult {
  succeeded: boolean;
  version: string;
  reason: string | null;
  finishedAt: string;
}

export interface UpdateStatus {
  /** a versão no ar */
  current: string;
  /** a versão nova; null sem versão nova ou sem consulta */
  available: string | null;
  /** as notas das versões acima da atual até a nova, da mais nova para a mais velha */
  notes: UpdateNotes[];
  check: UpdateCheck;
  state: UpdateState;
  /** por que a atualização falhou (FAILED) */
  reason: string | null;
  /** o último resultado gravado pela tarefa */
  last: UpdateResult | null;
  /** onde fica o token do GitHub */
  tokenFile: string;
  /** quando as releases foram consultadas; null se nunca (ou desligado) */
  checkedAt: string | null;
  /** a pasta dos dados do Cofre que está rodando (banco, token, credenciais do Pluggy) */
  dataDir: string;
}
