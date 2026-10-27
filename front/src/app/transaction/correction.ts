import { Correction, CorrectionRule, Entry, Resolution, Rule, TextOp, Transaction } from '../api/types';
import { CHANNEL_LABELS, counterAccountId, facts, isJoined, isOpening } from '../ledger/transactions';
import { formatBrl, formatMoneyRaw, parseMoney } from '../shared/format';

/**
 * As regras da sidebar de correção, sem Angular: o rascunho inicial, a condição digitada, o que
 * está errado nela, se algo mudou, o rótulo do botão e — o principal — qual `Correction` salvar
 * manda (ADR-0012, ADR-0017). A sidebar só liga isso à tela; os testes ficam aqui
 * (correction.spec.ts).
 */

/** O que a sidebar corrige: a transação, a resolução gravada e a regra que ela segue (se segue). */
export interface Subject {
  transaction: Transaction;
  resolution: Resolution;
  rule: Rule | null;
  /** abrir já em "Sempre para" ("Definir uma regra…" da revisão), se a transação aceita regra */
  asRule?: boolean;
}

/** A condição de valor da regra: nenhuma, igual, entre, até ou a partir de. */
export type AmountOp = 'none' | 'eq' | 'between' | 'max' | 'min';

/**
 * A condição de favorecido: "é" o favorecido desta transação (todos os nomes e documentos dele),
 * o nome informado "contém"/"começa com" um texto, ou qualquer favorecido.
 */
export type PayeeOp = 'payee' | 'CONTAINS' | 'STARTS_WITH' | 'any';

/** A condição de descrição: nenhuma, "é" ou "contém". */
export type DescriptionOp = 'none' | 'IS' | 'CONTAINS';

export interface Draft {
  /** o que está no campo Nome (começa com o nome atual) */
  name: string;
  /** a anotação (começa com a atual) */
  note: string;
  /** a contrapartida: categoria (de topo = "Geral", ou subcategoria) ou conta sua */
  accountId: number | null;
  extraordinary: boolean;
  /** só esta transação, ou regra (com ou sem condição) */
  mode: 'only' | 'rule';
  payeeOp: PayeeOp;
  /** o texto do "contém"/"começa com" do favorecido, como digitado */
  payeeText: string;
  amountOp: AmountOp;
  /** valores como digitados ("55,00"); `amountB` só no "entre" */
  amountA: string;
  amountB: string;
  descriptionOp: DescriptionOp;
  /** a descrição do banco, como digitada ("PIX ENVIADO") */
  descriptionText: string;
  /** a regra só vale para o meio desta transação (Pix, Débito…) */
  withChannel: boolean;
  /** a regra só vale entre estes dias do mês (do lançamento) */
  withDay: boolean;
  dayA: string;
  dayB: string;
  /** condições da regra seguida que a sidebar não mostra: ficam ao editar */
  accountOnly: boolean;
  document: string | null;
}

/** A condição da sidebar: a regra da correção e se o favorecido é "o desta transação" (vai à parte no pedido). */
export type Condition = CorrectionRule & { payeeOfTransaction: boolean };

export const AMOUNT_OPS: { op: AmountOp; label: string }[] = [
  { op: 'eq', label: 'é igual a' },
  { op: 'between', label: 'entre' },
  { op: 'max', label: 'até' },
  { op: 'min', label: 'a partir de' },
];

export const PAYEE_OPS: { op: PayeeOp; label: string }[] = [
  { op: 'payee', label: 'é' },
  { op: 'CONTAINS', label: 'contém' },
  { op: 'STARTS_WITH', label: 'começa com' },
  { op: 'any', label: 'qualquer um' },
];

export const DESCRIPTION_OPS: { op: DescriptionOp; label: string }[] = [
  { op: 'IS', label: 'é' },
  { op: 'CONTAINS', label: 'contém' },
];

/** "contém" com menos letras pegaria quase tudo (o mesmo limite do back). */
export const MIN_PARTIAL_LENGTH = 3;

/** Tamanho máximo do nome (igual ao back). */
export const MAX_TITLE_LENGTH = 60;

/** A forma com que as regras comparam texto: maiúsculas, sem acento, sem pontuação. */
export function normalize(text: string | null | undefined): string {
  return (text ?? '')
    .normalize('NFD')
    .replace(/\p{M}+/gu, '')
    .toUpperCase()
    .replace(/[^A-Z0-9]+/g, ' ')
    .trim();
}

function textMatches(op: TextOp, text: string, value: string | null): boolean {
  const key = normalize(value);
  const wanted = normalize(text);
  if (!key || !wanted) {
    return false;
  }
  return op === 'IS' ? key === wanted : op === 'CONTAINS' ? key.includes(wanted) : key.startsWith(wanted);
}

/** O lançamento de fato (a sidebar corrige transações de um fato só). */
function fact(s: Subject): Entry {
  return facts(s.transaction)[0];
}

/** O nome da contraparte como o banco informou. */
export function reportedName(s: Subject): string | null {
  return fact(s)?.counterparty?.name ?? null;
}

/** O nome do favorecido: o apelido, ou o informado (sem o nome dado à transação). */
export function payeeName(s: Subject): string {
  return s.resolution.payeeName ?? reportedName(s) ?? s.resolution.name;
}

function hasCounterparty(s: Subject): boolean {
  return normalize(reportedName(s)) !== '';
}

/**
 * Por que a transação não se corrige pela sidebar (só o nome, a anotação e o extraordinário); null
 * se ela se corrige.
 */
export function fixedReason(s: Subject): string | null {
  if (isOpening(s.transaction)) {
    return 'Saldo de abertura: vem da conferência com o banco e não se classifica à mão.';
  }
  if (isJoined(s.transaction)) {
    return 'Duas transações juntadas (transferência ou estorno): ficam fora do gasto. Separe para classificar cada uma.';
  }
  return null;
}

/** A transação segue o cadastro (uma regra). */
export function followsRule(s: Subject): boolean {
  return s.resolution.followedRuleId !== null || s.transaction.source === 'RULE' || s.resolution.nameSource === 'RULE';
}

/**
 * A transação seguiu o cadastro e ficou numa categoria que ele não dá mais (a regra mudou depois;
 * ADR-0033, item 3): a conta dela e a que as regras dão hoje (null se nenhuma dá).
 * Null se ela está na conta de hoje, se segue uma regra ou se não tem favorecido cadastrado.
 */
export function staleRule(s: Subject): { account: number; today: number | null } | null {
  const account = counterAccountId(s.transaction);
  const today = s.resolution.ruleAccountId;
  if (
    s.transaction.source !== 'RULE' ||
    s.rule ||
    s.resolution.followedRuleId !== null ||
    s.resolution.payeeId === null ||
    account === null ||
    account === today
  ) {
    return null;
  }
  return { account, today };
}

/**
 * O modo com que a sidebar abre: regra se pedida ou se a transação já segue o cadastro (ou tem
 * apelido); "Só esta" se a conta foi escolhida à mão para ela.
 */
export function initialMode(s: Subject): 'only' | 'rule' {
  if (!hasCounterparty(s) || fixedReason(s)) {
    return 'only';
  }
  if (s.asRule) {
    return 'rule';
  }
  if (s.transaction.source === 'MANUAL') {
    return 'only';
  }
  return followsRule(s) || s.resolution.nameSource === 'NICKNAME' ? 'rule' : 'only';
}

/** O rascunho de quando a sidebar abre. */
export function startDraft(s: Subject): Draft {
  return {
    name: s.resolution.name,
    note: s.transaction.note ?? '',
    accountId: counterAccountId(s.transaction),
    extraordinary: s.transaction.extraordinary,
    mode: initialMode(s),
    ...initialCondition(s),
  };
}

type ConditionFields = Omit<Draft, 'name' | 'note' | 'accountId' | 'extraordinary' | 'mode'>;

/** A condição da regra que a transação segue (ou só o favorecido, com os valores dela sugeridos). */
function initialCondition(s: Subject): ConditionFields {
  const r = s.rule;
  const value = formatMoneyRaw(fact(s)?.amount ?? 0);
  const day = String(dayOf(s));
  const base: ConditionFields = {
    payeeOp: 'payee',
    payeeText: normalize(reportedName(s)),
    amountOp: 'none',
    amountA: value,
    amountB: value,
    descriptionOp: 'none',
    descriptionText: fact(s)?.description ?? '',
    withChannel: false,
    withDay: false,
    dayA: day,
    dayB: day,
    accountOnly: false,
    document: null,
  };
  if (!r) {
    return base;
  }
  const min = r.amountMin;
  const max = r.amountMax;
  const op: AmountOp =
    min !== null && max !== null ? (min === max ? 'eq' : 'between') : min !== null ? 'min' : max !== null ? 'max' : 'none';
  const a = op === 'max' ? max : min;
  return {
    ...base,
    payeeOp: payeeOpOf(r),
    payeeText: r.counterpartyText ?? base.payeeText,
    amountOp: op,
    amountA: a === null ? value : formatMoneyRaw(a),
    amountB: max === null ? value : formatMoneyRaw(max),
    descriptionOp: r.descriptionOp === 'IS' || r.descriptionOp === 'CONTAINS' ? r.descriptionOp : 'none',
    descriptionText: r.descriptionText ?? base.descriptionText,
    withChannel: !!r.channels && r.channels.length > 0,
    withDay: r.dayMin !== null || r.dayMax !== null,
    dayA: r.dayMin === null ? '1' : String(r.dayMin),
    dayB: r.dayMax === null ? '31' : String(r.dayMax),
    accountOnly: r.accountId !== null,
    document: r.document,
  };
}

/** A condição de favorecido de uma regra: o cadastro (ou o nome exato), um trecho do nome, ou nenhuma. */
function payeeOpOf(r: Rule): PayeeOp {
  if (r.payeeId !== null || r.counterpartyOp === 'IS') {
    return 'payee';
  }
  return r.counterpartyOp ?? 'any';
}

/** O dia do mês do lançamento (o das regras). */
function dayOf(s: Subject): number {
  return Number((fact(s)?.postedOn ?? s.transaction.date).slice(8, 10));
}

function parseDay(text: string): number {
  const trimmed = text.trim();
  return /^\d{1,2}$/.test(trimmed) ? Number(trimmed) : NaN;
}

/** A condição da regra, já entendida (NaN onde o número não foi entendido); null fora do modo regra. */
export function conditionOf(s: Subject, d: Draft): Condition | null {
  if (d.mode !== 'rule') {
    return null;
  }
  const a = d.amountOp === 'none' ? null : parseMoney(d.amountA);
  const b = d.amountOp === 'between' ? parseMoney(d.amountB) : null;
  const [amountMin, amountMax] =
    d.amountOp === 'eq' ? [a, a] : d.amountOp === 'between' ? [a, b] : d.amountOp === 'max' ? [null, a] : [a, null];
  const partial = d.payeeOp === 'CONTAINS' || d.payeeOp === 'STARTS_WITH';
  const followed = s.rule?.channels;
  const channel = fact(s)?.channel ?? null;
  return {
    ...NO_ACTIONS,
    payeeOfTransaction: d.payeeOp === 'payee',
    payeeId: null,
    counterpartyOp: partial ? (d.payeeOp as TextOp) : null,
    counterpartyText: partial ? normalize(d.payeeText) : null,
    descriptionOp: d.descriptionOp === 'none' ? null : d.descriptionOp,
    descriptionText: d.descriptionOp === 'none' ? null : normalize(d.descriptionText),
    channels: d.withChannel ? (followed && followed.length > 0 ? [...followed] : channel ? [channel] : null) : null,
    amountMin,
    amountMax,
    dayMin: d.withDay ? parseDay(d.dayA) : null,
    dayMax: d.withDay ? parseDay(d.dayB) : null,
    direction: (fact(s)?.amount ?? 0) < 0 ? 'OUT' : 'IN',
    accountId: d.accountOnly ? (fact(s)?.accountId ?? null) : null,
    document: d.document,
  };
}

/** Os campos de ação de `/api/rules`: a correção os traz fora da regra, e o back recusa a regra que os preenche. */
const NO_ACTIONS = { id: null, enabled: null, title: null, counterAccountId: null, extraordinary: null } as const;

/** O que o pedido leva: a regra sem o campo só da sidebar, e o campo à parte. */
export function ruleOfCondition(c: Condition): Pick<Correction, 'rule' | 'payeeOfTransaction'> {
  const { payeeOfTransaction, ...rule } = c;
  return { rule, payeeOfTransaction };
}

/**
 * A condição vai além de "é o favorecido"? Sem nada além dele, a regra vale para todas as transações
 * dele (e ensina o apelido); com algo, é uma regra com condição.
 */
export function hasCondition(c: Condition | null): boolean {
  return (
    !!c &&
    (!c.payeeOfTransaction ||
      c.descriptionOp !== null ||
      (c.channels !== null && c.channels.length > 0) ||
      c.amountMin !== null ||
      c.amountMax !== null ||
      c.dayMin !== null ||
      c.dayMax !== null ||
      c.accountId !== null ||
      c.document !== null)
  );
}

/** Quantas condições além do favorecido (para não deixar a regra seguida sem nenhuma). */
export function extraConditions(d: Draft): number {
  return (
    (d.payeeOp === 'payee' ? 0 : 1) +
    (d.amountOp === 'none' ? 0 : 1) +
    (d.descriptionOp === 'none' ? 0 : 1) +
    (d.withChannel ? 1 : 0) +
    (d.withDay ? 1 : 0)
  );
}

/** O que há de errado na condição digitada; null se está boa. */
export function conditionError(s: Subject, d: Draft): string | null {
  const c = conditionOf(s, d);
  if (!c) {
    return null;
  }
  if (Number.isNaN(c.amountMin) || Number.isNaN(c.amountMax)) {
    return 'Não entendi o valor. Use algo como 55 ou 1.234,50.';
  }
  if (d.amountOp !== 'none' && c.amountMin === null && c.amountMax === null) {
    return 'Falta o valor.';
  }
  if (d.amountOp === 'between' && (c.amountMin === null || c.amountMax === null)) {
    return 'Falta um dos valores.';
  }
  if (c.amountMin !== null && c.amountMax !== null && c.amountMin > c.amountMax) {
    return 'O primeiro valor é maior que o segundo.';
  }
  const value = Math.abs(fact(s)?.amount ?? 0);
  if ((c.amountMin !== null && value < c.amountMin) || (c.amountMax !== null && value > c.amountMax)) {
    return `A condição não inclui esta transação (${formatBrl(value)}).`;
  }
  if (c.counterpartyOp) {
    if ((c.counterpartyText ?? '').length < MIN_PARTIAL_LENGTH) {
      return `Escreva pelo menos ${MIN_PARTIAL_LENGTH} letras do favorecido.`;
    }
    if (!textMatches(c.counterpartyOp, c.counterpartyText!, reportedName(s))) {
      return `O favorecido desta transação (${reportedName(s) ?? ''}) não ${c.counterpartyOp === 'CONTAINS' ? 'contém' : 'começa com'} “${c.counterpartyText}”.`;
    }
  }
  if (c.descriptionOp) {
    if (!c.descriptionText) {
      return 'Falta a descrição.';
    }
    if (c.descriptionOp === 'CONTAINS' && c.descriptionText.length < MIN_PARTIAL_LENGTH) {
      return `Escreva pelo menos ${MIN_PARTIAL_LENGTH} letras da descrição.`;
    }
    const description = fact(s)?.description ?? null;
    if (!textMatches(c.descriptionOp, c.descriptionText, description)) {
      return `A descrição desta transação (${description ?? ''}) não ${c.descriptionOp === 'IS' ? 'é' : 'contém'} “${c.descriptionText}”.`;
    }
  }
  if (d.withDay) {
    const [a, b] = [c.dayMin!, c.dayMax!];
    if (Number.isNaN(a) || Number.isNaN(b) || a < 1 || b < 1 || a > 31 || b > 31) {
      return 'Dia do mês entre 1 e 31.';
    }
    if (a > b) {
      return 'O primeiro dia é maior que o segundo.';
    }
    const day = dayOf(s);
    if (day < a || day > b) {
      return `A condição não inclui esta transação (dia ${day}).`;
    }
  }
  if (d.payeeOp === 'any' && d.amountOp === 'none' && d.descriptionOp === 'none' && !d.withChannel && !d.withDay) {
    return 'Para qualquer favorecido, escolha outra condição (valor, descrição, meio ou dia).';
  }
  return null;
}

/** O nome que a regra dá: o do campo, se não for o do favorecido nem o informado pelo banco. */
export function ruleTitle(s: Subject, d: Draft): string | null {
  const name = d.name.trim();
  return name && name !== payeeName(s) && name !== reportedName(s) ? name : null;
}

/** Por que não dá para salvar assim; null se dá. */
export function ruleProblem(s: Subject, d: Draft): string | null {
  if (d.mode !== 'rule') {
    if (s.transaction.pending && d.accountId === null && d.extraordinary && !s.transaction.extraordinary) {
      return 'Escolha a categoria para marcar como fora da rotina.';
    }
    return null;
  }
  const error = conditionError(s, d);
  if (error) {
    return error;
  }
  if (!hasCondition(conditionOf(s, d))) {
    return d.extraordinary ? 'Para marcar fora da rotina sempre, acrescente uma condição (valor, descrição…).' : null;
  }
  if (ruleTitle(s, d) === null && d.accountId === null && !d.extraordinary) {
    return 'Escolha uma categoria ou dê um nome.';
  }
  return null;
}

function nameChanged(s: Subject, d: Draft): boolean {
  return d.name.trim() !== s.resolution.name;
}

function noteChanged(s: Subject, d: Draft): boolean {
  return d.note.trim() !== (s.transaction.note ?? '');
}

/** A condição da regra seguida, no formato da sidebar (para saber se mudou). */
export function conditionOfRule(r: Rule): Condition {
  const partial = r.payeeId === null && (r.counterpartyOp === 'CONTAINS' || r.counterpartyOp === 'STARTS_WITH');
  return {
    ...NO_ACTIONS,
    payeeOfTransaction: r.payeeId !== null || r.counterpartyOp === 'IS',
    payeeId: null,
    counterpartyOp: partial ? r.counterpartyOp : null,
    counterpartyText: partial ? r.counterpartyText : null,
    descriptionOp: r.descriptionOp,
    descriptionText: r.descriptionOp ? r.descriptionText : null,
    channels: r.channels && r.channels.length > 0 ? [...r.channels] : null,
    amountMin: r.amountMin,
    amountMax: r.amountMax,
    dayMin: r.dayMin,
    dayMax: r.dayMax,
    direction: r.direction,
    accountId: r.accountId,
    document: r.document,
  };
}

/**
 * Igual, sem o sentido (o da transação pode diferir do da regra seguida, que vale para os dois) e com a
 * conta só como "restrita ou não" (a da regra seguida pode ser outra que a da transação aberta).
 */
function sameCondition(a: Condition, b: Condition): boolean {
  const keys = (Object.keys(a) as (keyof Condition)[]).filter((k) => k !== 'direction' && k !== 'accountId');
  return (
    (a.accountId === null) === (b.accountId === null) && keys.every((k) => JSON.stringify(a[k] ?? null) === JSON.stringify(b[k] ?? null))
  );
}

/** Algo mudou desde que abriu? Sem mudança, o botão diz "Nada mudou". */
export function isDirty(s: Subject, d: Draft): boolean {
  if (
    nameChanged(s, d) ||
    noteChanged(s, d) ||
    d.accountId !== counterAccountId(s.transaction) ||
    d.extraordinary !== s.transaction.extraordinary ||
    d.mode !== initialMode(s)
  ) {
    return true;
  }
  // a condição, pelos valores ("55" e "55,00" são o mesmo), contra a da regra seguida
  const c = conditionOf(s, d);
  if (c) {
    return s.rule ? !sameCondition(c, conditionOfRule(s.rule)) : hasCondition(c);
  }
  return false;
}

/** O rótulo do botão principal. */
export function saveLabel(s: Subject, d: Draft): string {
  if (!isDirty(s, d)) {
    return 'Nada mudou';
  }
  if (d.mode === 'only') {
    return 'Salvar';
  }
  const existing = hasCondition(conditionOf(s, d)) ? !!s.rule : s.transaction.source === 'RULE' && !s.rule;
  return existing ? 'Salvar regra' : 'Criar regra';
}

/**
 * O que salvar faz: a correção (um lote só) e, fora de "Só esta", a anotação que mudou (ela é
 * só desta transação e vai à parte).
 */
export interface SavePlan {
  kind: 'only' | 'payee' | 'rule';
  correction: Correction;
  note: string | null;
}

/**
 * Qual correção salvar manda:
 * - "Só esta": o nome (se mudou, ou se vinha de regra) e a conta (se mudou, ou se vinha do
 *   cadastro) viram escolha manual desta transação, com a anotação e o extraordinário;
 * - "Regra" sem condição além do favorecido: apelido e a regra do favorecido, sem condição extra (`PAYEE`);
 * - "Regra" com condição: cria a regra, ou edita a que a transação segue (`RULE`), com nome, conta
 *   e extraordinário explícitos.
 */
export function planSave(s: Subject, d: Draft): SavePlan {
  if (d.mode === 'only' || !hasCounterparty(s)) {
    return onlyThis(s, d);
  }
  const name = d.name.trim();
  const note = noteChanged(s, d) ? d.note.trim() : null;
  const condition = conditionOf(s, d);
  if (condition && hasCondition(condition)) {
    return {
      kind: 'rule',
      correction: {
        scope: 'RULE',
        ...ruleOfCondition(condition),
        accountId: d.accountId,
        title: ruleTitle(s, d) ?? '',
        extraordinary: d.extraordinary,
      },
      note,
    };
  }
  const correction: Correction = { scope: 'PAYEE' };
  if (d.accountId !== null) {
    correction.accountId = d.accountId;
  }
  if (name !== payeeName(s)) {
    correction.title = name;
  }
  return { kind: 'payee', correction, note };
}

/** A correção que vale só para a transação. */
function onlyThis(s: Subject, d: Draft): SavePlan {
  const name = d.name.trim();
  const t = s.transaction;
  const correction: Correction = { scope: 'ONLY_THIS' };
  const current = counterAccountId(t);
  // o extraordinário de quem segue o cadastro o back decide sozinho (vira escolha desta)
  if (!fixedReason(s) && d.accountId !== null && (d.accountId !== current || t.source === 'RULE')) {
    correction.accountId = d.accountId;
  }
  if (nameChanged(s, d) || s.resolution.nameSource === 'RULE') {
    correction.title = name;
  }
  if (noteChanged(s, d)) {
    correction.note = d.note.trim();
  }
  if (d.extraordinary !== t.extraordinary) {
    correction.extraordinary = d.extraordinary;
  }
  return { kind: 'only', correction, note: null };
}

/**
 * O rascunho com a correção de uma sugestão (ADR-0012, item 7): modo regra, a condição dela
 * (favorecido, trecho do nome, valor) e o resultado (nome, conta). O resto fica como estava.
 */
export function draftFromSuggestion(s: Subject, d: Draft, command: Correction): Draft {
  const r = command.rule;
  const partial = !!r && !command.payeeOfTransaction && (r.counterpartyOp === 'CONTAINS' || r.counterpartyOp === 'STARTS_WITH');
  const [min, max] = [r?.amountMin ?? null, r?.amountMax ?? null];
  const exact = min !== null && min === max;
  return {
    ...d,
    mode: 'rule',
    payeeOp: partial ? (r!.counterpartyOp as PayeeOp) : 'payee',
    payeeText: partial ? (r!.counterpartyText ?? '') : d.payeeText,
    amountOp: exact ? 'eq' : 'none',
    amountA: exact ? formatMoneyRaw(min!) : d.amountA,
    name: command.title ?? d.name,
    accountId: command.accountId ?? d.accountId,
    extraordinary: false,
  };
}

/**
 * O que pedir à prévia (ADR-0012, item 5): a correção que salvar mandaria, quando ela mexe no
 * cadastro. Null em "Só esta" ou com a regra inválida.
 */
export function previewRequest(s: Subject, d: Draft): Correction | null {
  if (d.mode !== 'rule' || !hasCounterparty(s) || fixedReason(s) || ruleProblem(s, d)) {
    return null;
  }
  const plan = planSave(s, d);
  return plan.kind === 'only' ? null : plan.correction;
}

/**
 * A linha de efeito embaixo da regra (ADR-0027, item 5): o que muda além da transação aberta,
 * contando as adotadas (manuais e já classificadas). "Muda também 3 já importadas" (esta muda também),
 * "Muda 2 já importadas" (esta já está assim), "Muda só esta", "Nada muda…"; as já classificadas que
 * mudariam e não foram marcadas ficam (ADR-0033, item 3): "· 2 já classificadas ficam como estão".
 */
export function effectText(
  preview: { changes: readonly { transactionId: number }[]; classified: readonly { transactionId: number }[]; matchCount: number } | null,
  transactionId: number,
  adopted: Iterable<number>,
): string {
  if (!preview) {
    return 'Calculando…';
  }
  const chosen = new Set(adopted);
  const ids = new Set([...preview.changes.map((c) => c.transactionId), ...chosen]);
  const self = ids.delete(transactionId);
  const others = ids.size;
  const stay = preview.classified.filter((c) => !chosen.has(c.transactionId)).length;
  const stays = stay === 0 ? '' : stay === 1 ? ' · 1 já classificada fica como está' : ` · ${stay} já classificadas ficam como estão`;
  if (others > 0) {
    const imported = others === 1 ? '1 já importada' : `${others} já importadas`;
    return (self ? `Muda também ${imported}` : `Muda ${imported}`) + stays;
  }
  if (self) {
    return 'Muda só esta' + stays;
  }
  // com já classificadas que mudariam, "as que ela pega já estão assim" não vale (nem toda a prévia casa a regra)
  if (stay > 0) {
    return 'Nada muda agora' + stays;
  }
  if (preview.matchCount === 0) {
    return 'Não muda nenhuma transação';
  }
  return preview.matchCount === 1
    ? 'Nada muda: a transação que ela pega já está assim'
    : `Nada muda: as ${preview.matchCount} que ela pega já estão assim`;
}

/** As condições de uma regra (a da sidebar ou uma gravada), sem o favorecido. */
export type RuleConditions = Pick<
  CorrectionRule,
  'counterpartyOp' | 'counterpartyText' | 'descriptionOp' | 'descriptionText' | 'channels' | 'amountMin' | 'amountMax' | 'dayMin' | 'dayMax'
>;

/** A condição em prosa, uma parte por condição: "de R$ 55,00", "nome contém AURORA", "Pix", "dia 1 a 10". */
export function conditionParts(c: RuleConditions): string[] {
  const parts: string[] = [];
  if (c.counterpartyOp) {
    const op = c.counterpartyOp === 'IS' ? 'é' : c.counterpartyOp === 'CONTAINS' ? 'contém' : 'começa com';
    parts.push(`nome ${op} ${c.counterpartyText}`);
  }
  if (c.amountMin !== null && c.amountMax !== null) {
    parts.push(c.amountMin === c.amountMax ? `de ${formatBrl(c.amountMin)}` : `de ${formatBrl(c.amountMin)} a ${formatBrl(c.amountMax)}`);
  } else if (c.amountMin !== null) {
    parts.push(`a partir de ${formatBrl(c.amountMin)}`);
  } else if (c.amountMax !== null) {
    parts.push(`até ${formatBrl(c.amountMax)}`);
  }
  if (c.descriptionOp) {
    parts.push(c.descriptionOp === 'IS' ? `com ${c.descriptionText}` : `descrição contém ${c.descriptionText}`);
  }
  if (c.channels && c.channels.length > 0) {
    parts.push(c.channels.map((k) => CHANNEL_LABELS[k]).join('/'));
  }
  if (c.dayMin !== null && c.dayMax !== null) {
    parts.push(c.dayMin === c.dayMax ? `dia ${c.dayMin}` : `dia ${c.dayMin} a ${c.dayMax}`);
  }
  return parts;
}

/**
 * A condição em prosa, numa linha: "de R$ 55,00", "nome contém AURORA · de R$ 3.500,00 a
 * R$ 4.500,00", "com PIX ENVIADO · Pix · dia 1 a 10".
 */
export function describeCondition(c: RuleConditions): string {
  return conditionParts(c).join(' · ');
}
