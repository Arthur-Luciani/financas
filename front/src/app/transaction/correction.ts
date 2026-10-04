import { formatBrl, formatMoneyRaw, parseMoney } from '../shared/format';
import type { SuggestionProposal } from '../rule/rule-api';
import { KIND_LABELS, NameScope, Rule, RuleCondition, RuleRequest, TextOp, Transaction } from './transaction-api';

/**
 * As regras da sidebar de correcao, sem Angular: o rascunho inicial, a condicao digitada,
 * o que esta errado nela, se algo mudou, o rotulo do botao e - o principal - qual chamada
 * salvar faz em cada caso. A sidebar so liga isso a tela; os testes ficam aqui
 * (correction.spec.ts).
 */

/** A condicao de valor da regra: nenhuma, igual, entre, ate ou a partir de. */
export type AmountOp = 'none' | 'eq' | 'between' | 'max' | 'min';

/**
 * A condicao de favorecido: "e" o favorecido desta transacao (todos os nomes do extrato
 * dele), o nome do extrato "contem"/"comeca com" um texto, ou qualquer favorecido.
 */
export type PayeeOp = 'payee' | 'CONTAINS' | 'STARTS_WITH' | 'any';

/** A condicao de descricao: nenhuma, "e" ou "contem". */
export type DescriptionOp = 'none' | 'IS' | 'CONTAINS';

export interface Draft {
  /** o que esta no campo Nome (comeca com o nome atual) */
  name: string;
  /** categoria final (topo = "Geral", ou subcategoria) */
  categoryId: number | null;
  extraordinary: boolean;
  /** so esta transacao, ou regra (com ou sem condicao) */
  mode: 'only' | 'rule';
  payeeOp: PayeeOp;
  /** o texto do "contem"/"comeca com" do favorecido, como digitado */
  payeeText: string;
  amountOp: AmountOp;
  /** valores como digitados ("55,00"); `amountB` so no "entre" */
  amountA: string;
  amountB: string;
  descriptionOp: DescriptionOp;
  /** a descricao do extrato, como digitada ("PIX ENVIADO") */
  descriptionText: string;
  /** a regra so vale para o tipo desta transacao (Pix, Debito...) */
  withKind: boolean;
  /** a regra so vale entre estes dias do mes */
  withDay: boolean;
  dayA: string;
  dayB: string;
}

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

/** "contem" com menos letras pegaria quase tudo (o mesmo limite do backend). */
export const MIN_PARTIAL_LENGTH = 3;

/** A forma com que as regras comparam texto: maiusculas, sem acento, sem pontuacao. */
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

/** O sistema decidiu sozinho (entrada, estorno): so o nome se corrige. */
export function isInfoOnly(t: Transaction): boolean {
  return t.categorySource === 'AUTO';
}

/** A transacao segue uma regra ou o padrao do favorecido. */
export function followsRule(t: Transaction): boolean {
  return !!t.matchedRule || t.categorySource === 'RULE' || t.nameSource === 'RULE';
}

/**
 * O modo com que a sidebar abre: regra se a transacao ja segue o cadastro (ou tem apelido);
 * "So esta" se a categoria foi escolhida a mao para ela.
 */
export function initialMode(t: Transaction): 'only' | 'rule' {
  if (!t.counterpartyKey || t.categorySource === 'MANUAL') {
    return 'only';
  }
  return followsRule(t) || t.nameSource === 'NICKNAME' ? 'rule' : 'only';
}

/** O rascunho de quando a sidebar abre. */
export function startDraft(t: Transaction): Draft {
  return {
    name: t.name,
    categoryId: t.categoryId,
    extraordinary: t.extraordinary,
    mode: initialMode(t),
    ...initialCondition(t),
  };
}

type ConditionFields = Omit<Draft, 'name' | 'categoryId' | 'extraordinary' | 'mode'>;

/** A condicao da regra que a transacao segue (ou so o favorecido, com os valores dela sugeridos). */
export function initialCondition(t: Transaction): ConditionFields {
  const r = t.matchedRule;
  const value = formatMoneyRaw(t.amount);
  const day = String(dayOf(t));
  const base: ConditionFields = {
    payeeOp: 'payee',
    payeeText: t.counterpartyKey ?? '',
    amountOp: 'none',
    amountA: value,
    amountB: value,
    descriptionOp: 'none',
    descriptionText: t.description,
    withKind: false,
    withDay: false,
    dayA: day,
    dayB: day,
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
    withKind: !!r.kinds && r.kinds.length > 0,
    withDay: r.dayMin !== null || r.dayMax !== null,
    dayA: r.dayMin === null ? '1' : String(r.dayMin),
    dayB: r.dayMax === null ? '31' : String(r.dayMax),
  };
}

/** A condicao de favorecido de uma regra: o cadastro (ou o nome exato), um trecho do nome, ou nenhuma. */
function payeeOpOf(r: Rule): PayeeOp {
  if (r.payeeId !== null || r.counterpartyOp === 'IS') {
    return 'payee';
  }
  return r.counterpartyOp ?? 'any';
}

function dayOf(t: Transaction): number {
  return Number(t.date.slice(8, 10));
}

function parseDay(text: string): number {
  const trimmed = text.trim();
  return /^\d{1,2}$/.test(trimmed) ? Number(trimmed) : NaN;
}

/** A condicao da regra, ja entendida (NaN onde o numero nao foi entendido); null fora do modo regra. */
export function conditionOf(t: Transaction, d: Draft): RuleCondition | null {
  if (d.mode !== 'rule') {
    return null;
  }
  const a = d.amountOp === 'none' ? null : parseMoney(d.amountA);
  const b = d.amountOp === 'between' ? parseMoney(d.amountB) : null;
  const [amountMin, amountMax] =
    d.amountOp === 'eq' ? [a, a] : d.amountOp === 'between' ? [a, b] : d.amountOp === 'max' ? [null, a] : [a, null];
  const partial = d.payeeOp === 'CONTAINS' || d.payeeOp === 'STARTS_WITH';
  const followedKinds = t.matchedRule?.kinds;
  return {
    byPayee: d.payeeOp === 'payee',
    counterpartyOp: partial ? (d.payeeOp as TextOp) : null,
    counterpartyText: partial ? normalize(d.payeeText) : null,
    descriptionOp: d.descriptionOp === 'none' ? null : d.descriptionOp,
    descriptionText: d.descriptionOp === 'none' ? null : normalize(d.descriptionText),
    kinds: d.withKind ? (followedKinds && followedKinds.length > 0 ? [...followedKinds] : [t.kind]) : null,
    amountMin,
    amountMax,
    dayMin: d.withDay ? parseDay(d.dayA) : null,
    dayMax: d.withDay ? parseDay(d.dayB) : null,
  };
}

/**
 * A condicao vai alem de "e o favorecido"? Sem nada alem dele, a regra e o padrao do
 * favorecido (apelido e categoria padrao); com algo, e uma regra.
 */
export function hasCondition(c: RuleCondition | null): boolean {
  return (
    !!c &&
    (!c.byPayee ||
      c.descriptionOp !== null ||
      (c.kinds !== null && c.kinds.length > 0) ||
      c.amountMin !== null ||
      c.amountMax !== null ||
      c.dayMin !== null ||
      c.dayMax !== null)
  );
}

/** Quantas condicoes alem do favorecido (para nao deixar a regra seguida sem nenhuma). */
export function extraConditions(d: Draft): number {
  return (
    (d.payeeOp === 'payee' ? 0 : 1) +
    (d.amountOp === 'none' ? 0 : 1) +
    (d.descriptionOp === 'none' ? 0 : 1) +
    (d.withKind ? 1 : 0) +
    (d.withDay ? 1 : 0)
  );
}

/** O que ha de errado na condicao digitada; null se esta boa. */
export function conditionError(t: Transaction, d: Draft): string | null {
  const c = conditionOf(t, d);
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
  const value = Math.abs(t.amount);
  if ((c.amountMin !== null && value < c.amountMin) || (c.amountMax !== null && value > c.amountMax)) {
    return `A condição não inclui esta transação (${formatBrl(value)}).`;
  }
  if (c.counterpartyOp) {
    if ((c.counterpartyText ?? '').length < MIN_PARTIAL_LENGTH) {
      return `Escreva pelo menos ${MIN_PARTIAL_LENGTH} letras do favorecido.`;
    }
    if (!textMatches(c.counterpartyOp, c.counterpartyText!, t.counterparty)) {
      return `O favorecido desta transação (${t.originalName}) não ${c.counterpartyOp === 'CONTAINS' ? 'contém' : 'começa com'} “${c.counterpartyText}”.`;
    }
  }
  if (c.descriptionOp) {
    if (!c.descriptionText) {
      return 'Falta a descrição.';
    }
    if (c.descriptionOp === 'CONTAINS' && c.descriptionText.length < MIN_PARTIAL_LENGTH) {
      return `Escreva pelo menos ${MIN_PARTIAL_LENGTH} letras da descrição.`;
    }
    if (!textMatches(c.descriptionOp, c.descriptionText, t.description)) {
      return `A descrição desta transação (${t.description}) não ${c.descriptionOp === 'IS' ? 'é' : 'contém'} “${c.descriptionText}”.`;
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
    const day = dayOf(t);
    if (day < a || day > b) {
      return `A condição não inclui esta transação (dia ${day}).`;
    }
  }
  if (d.payeeOp === 'any' && d.amountOp === 'none' && d.descriptionOp === 'none' && !d.withKind && !d.withDay) {
    return 'Para qualquer favorecido, escolha outra condição (valor, descrição, tipo ou dia).';
  }
  return null;
}

/** O nome que a regra da: o do campo, se nao for o do favorecido. */
export function ruleTitle(t: Transaction, d: Draft): string | null {
  const name = d.name.trim();
  return name && name !== t.payeeName && name !== t.originalName ? name : null;
}

/** A categoria que a regra da (nenhuma nas entradas automaticas). */
export function ruleCategory(t: Transaction, d: Draft): number | null {
  return isInfoOnly(t) ? null : d.categoryId;
}

/** Por que a regra nao pode ser salva assim; null se pode. */
export function ruleProblem(t: Transaction, d: Draft): string | null {
  if (d.mode !== 'rule') {
    return null;
  }
  const error = conditionError(t, d);
  if (error) {
    return error;
  }
  const c = conditionOf(t, d);
  const separates = !!c && (c.descriptionOp !== null || c.amountMin !== null || c.amountMax !== null || c.dayMin !== null);
  if (t.genericPayee && !isInfoOnly(t) && d.payeeOp === 'payee' && !separates) {
    return `${t.originalName} é genérico: acrescente uma condição (valor, descrição ou dia).`;
  }
  if (!hasCondition(c)) {
    if (d.extraordinary && !isInfoOnly(t)) {
      return 'Para marcar extraordinário por regra, acrescente uma condição (valor, descrição…).';
    }
    return null;
  }
  if (ruleTitle(t, d) === null && ruleCategory(t, d) === null && !(d.extraordinary && !isInfoOnly(t))) {
    return isInfoOnly(t) ? 'Dê um nome para a regra.' : 'Escolha uma categoria ou dê um nome.';
  }
  return null;
}

export function nameChanged(t: Transaction, d: Draft): boolean {
  return d.name.trim() !== t.name;
}

/** A condicao da regra seguida, no formato da sidebar (para saber se mudou). */
export function conditionOfRule(t: Transaction, r: Rule): RuleCondition {
  const partial = r.payeeId === null && (r.counterpartyOp === 'CONTAINS' || r.counterpartyOp === 'STARTS_WITH');
  return {
    byPayee: r.payeeId !== null || r.counterpartyOp === 'IS',
    counterpartyOp: partial ? r.counterpartyOp : null,
    counterpartyText: partial ? r.counterpartyText : null,
    descriptionOp: r.descriptionOp,
    descriptionText: r.descriptionOp ? r.descriptionText : null,
    kinds: r.kinds && r.kinds.length > 0 ? [...r.kinds] : null,
    amountMin: r.amountMin,
    amountMax: r.amountMax,
    dayMin: r.dayMin,
    dayMax: r.dayMax,
  };
}

function sameCondition(a: RuleCondition, b: RuleCondition): boolean {
  const keys = Object.keys(a) as (keyof RuleCondition)[];
  return keys.every((k) => JSON.stringify(a[k] ?? null) === JSON.stringify(b[k] ?? null));
}

/** Algo mudou desde que abriu? Sem mudanca, o botao diz "Nada mudou". */
export function isDirty(t: Transaction, d: Draft): boolean {
  if (nameChanged(t, d) || d.categoryId !== t.categoryId || d.extraordinary !== t.extraordinary) {
    return true;
  }
  if (d.mode !== initialMode(t)) {
    return true;
  }
  // a condicao, pelos valores ("55" e "55,00" sao o mesmo), contra a da regra seguida
  const c = conditionOf(t, d);
  if (c) {
    const r = t.matchedRule;
    return r ? !sameCondition(c, conditionOfRule(t, r)) : hasCondition(c);
  }
  return false;
}

/** O rotulo do botao principal. */
export function saveLabel(t: Transaction, d: Draft): string {
  if (!isDirty(t, d)) {
    return 'Nada mudou';
  }
  if (d.mode === 'only') {
    return isInfoOnly(t) ? 'Salvar nome' : 'Salvar';
  }
  const existing = hasCondition(conditionOf(t, d)) ? !!t.matchedRule : t.categorySource === 'RULE' && !t.matchedRule;
  return existing ? 'Salvar regra' : 'Criar regra';
}

/** O que a regra da, como a API recebe. */
export type RuleResult = { title: string | null; categoryId: number | null; extraordinary: boolean };

/** O que salvar faz, como dado: a chamada e o que o aviso diz. */
export type SavePlan =
  | {
      kind: 'only' | 'payee';
      /** POST /api/transactions/{id}/correction */
      correction: { name: string | null; nameScope: NameScope; categoryId: number | null; extraordinary: boolean; updateRule: boolean };
      /** o nome que a transacao (ou o favorecido) passa a mostrar */
      shownName: string;
    }
  | {
      kind: 'rule';
      /** POST /api/transactions/{id}/rule (o backend edita a regra seguida, se houver) */
      rule: RuleCondition & RuleResult;
      condition: RuleCondition;
    };

/**
 * Qual chamada salvar faz:
 * - "So esta": o nome (se mudou, ou se vinha da regra) e a categoria (se mudou, ou se
 *   vinha do cadastro) viram escolha manual desta transacao;
 * - "Regra" sem condicao alem do favorecido: apelido e categoria padrao do favorecido;
 * - "Regra" com condicao: cria a regra, ou edita a que a transacao segue.
 */
export function planSave(t: Transaction, d: Draft): SavePlan {
  const name = d.name.trim();
  if (d.mode === 'only' || !t.counterpartyKey) {
    const withName = nameChanged(t, d) || t.nameSource === 'RULE';
    const withCategory =
      !isInfoOnly(t) &&
      d.categoryId !== null &&
      (d.categoryId !== t.categoryId || d.extraordinary !== t.extraordinary || t.categorySource === 'RULE');
    return {
      kind: 'only',
      correction: {
        name: withName ? name : null,
        nameScope: 'ONLY_THIS',
        categoryId: withCategory ? d.categoryId : null,
        extraordinary: d.extraordinary,
        updateRule: false,
      },
      shownName: withName ? name || t.originalName : t.name,
    };
  }
  const condition = conditionOf(t, d);
  if (condition && hasCondition(condition)) {
    return {
      kind: 'rule',
      rule: {
        ...condition,
        title: ruleTitle(t, d),
        categoryId: ruleCategory(t, d),
        extraordinary: !isInfoOnly(t) && d.extraordinary,
      },
      condition,
    };
  }
  const withName = name !== t.payeeName;
  const categoryId = ruleCategory(t, d);
  return {
    kind: 'payee',
    correction: { name: withName ? name : null, nameScope: 'PAYEE', categoryId, extraordinary: false, updateRule: categoryId !== null },
    shownName: withName ? name || t.originalName : t.payeeName,
  };
}

/**
 * O rascunho com a regra de uma sugestao (ADR-0012, item 7): modo regra, a condicao dela
 * (favorecido, trecho do nome, valor) e o resultado (nome, categoria). O resto da condicao
 * fica como estava.
 */
export function draftFromSuggestion(t: Transaction, d: Draft, p: SuggestionProposal): Draft {
  const partial = !p.byPayee && (p.counterpartyOp === 'CONTAINS' || p.counterpartyOp === 'STARTS_WITH');
  const exact = p.amountMin !== null && p.amountMin === p.amountMax;
  return {
    ...d,
    mode: 'rule',
    payeeOp: partial ? (p.counterpartyOp as PayeeOp) : 'payee',
    payeeText: partial ? (p.counterpartyText ?? '') : d.payeeText,
    amountOp: exact ? 'eq' : 'none',
    amountA: exact ? formatMoneyRaw(p.amountMin!) : d.amountA,
    name: p.title ?? d.name,
    categoryId: p.categoryId ?? d.categoryId,
    extraordinary: false,
  };
}

/** A condicao vazia: so "e o favorecido". */
const ONLY_PAYEE: RuleCondition = {
  byPayee: true,
  counterpartyOp: null,
  counterpartyText: null,
  descriptionOp: null,
  descriptionText: null,
  kinds: null,
  amountMin: null,
  amountMax: null,
  dayMin: null,
  dayMax: null,
};

/**
 * O que pedir a previa (ADR-0012, item 5): a regra que salvar criaria ou editaria, ou -
 * sem condicao alem do favorecido - o padrao dele (o nome vira apelido; a categoria,
 * categoria padrao). Null em "So esta" ou com a regra invalida.
 */
export function previewRequest(t: Transaction, d: Draft): RuleRequest | null {
  if (d.mode !== 'rule' || !t.counterpartyKey || ruleProblem(t, d)) {
    return null;
  }
  const plan = planSave(t, d);
  if (plan.kind === 'rule') {
    return plan.rule;
  }
  if (plan.kind === 'payee') {
    return { ...ONLY_PAYEE, title: plan.correction.name, categoryId: plan.correction.categoryId, extraordinary: false };
  }
  return null;
}

/**
 * A condicao em prosa, para o aviso: "de R$ 55,00", "nome contém AURORA · de R$ 3.500,00 a
 * R$ 4.500,00", "com PIX ENVIADO · Pix · dia 1 a 10".
 */
export function describeCondition(c: RuleCondition): string {
  const parts: string[] = [];
  if (c.counterpartyOp) {
    parts.push(`nome ${c.counterpartyOp === 'CONTAINS' ? 'contém' : 'começa com'} ${c.counterpartyText}`);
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
  if (c.kinds && c.kinds.length > 0) {
    parts.push(c.kinds.map((k) => KIND_LABELS[k]).join('/'));
  }
  if (c.dayMin !== null && c.dayMax !== null) {
    parts.push(c.dayMin === c.dayMax ? `dia ${c.dayMin}` : `dia ${c.dayMin} a ${c.dayMax}`);
  }
  return parts.join(' · ');
}
