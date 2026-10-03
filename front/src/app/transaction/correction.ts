import { formatBrl, formatMoneyRaw, parseMoney } from '../shared/format';
import { NameScope, RuleCondition, Transaction } from './transaction-api';

/**
 * As regras da sidebar de correcao, sem Angular: o rascunho inicial, a condicao digitada,
 * o que esta errado nela, se algo mudou, o rotulo do botao e - o principal - qual chamada
 * salvar faz em cada caso. A sidebar so liga isso a tela; os testes ficam aqui
 * (correction.spec.ts).
 */

/** A condicao de valor da regra: nenhuma, igual, entre, ate ou a partir de. */
export type AmountOp = 'none' | 'eq' | 'between' | 'max' | 'min';

export interface Draft {
  /** o que esta no campo Nome (comeca com o nome atual) */
  name: string;
  /** categoria final (topo = "Geral", ou subcategoria) */
  categoryId: number | null;
  extraordinary: boolean;
  /** so esta transacao, ou regra do favorecido (com ou sem condicao) */
  mode: 'only' | 'rule';
  amountOp: AmountOp;
  /** valores como digitados ("55,00"); `amountB` so no "entre" */
  amountA: string;
  amountB: string;
  /** a regra so vale para a descricao do extrato desta transacao ("PIX ENVIADO") */
  withDescription: boolean;
}

export const AMOUNT_OPS: { op: AmountOp; label: string }[] = [
  { op: 'eq', label: 'é igual a' },
  { op: 'between', label: 'entre' },
  { op: 'max', label: 'até' },
  { op: 'min', label: 'a partir de' },
];

/** O sistema decidiu sozinho (entrada, estorno): so o nome se corrige. */
export function isInfoOnly(t: Transaction): boolean {
  return t.categorySource === 'AUTO';
}

/** A transacao segue uma regra ou o padrao do favorecido. */
export function followsRule(t: Transaction): boolean {
  return !!t.matchedRule || t.categorySource === 'RULE' || t.nameSource === 'RULE';
}

/** O modo com que a sidebar abre: regra se a transacao ja segue o cadastro (ou tem apelido). */
export function initialMode(t: Transaction): 'only' | 'rule' {
  return t.counterpartyKey && (followsRule(t) || t.nameSource === 'NICKNAME') ? 'rule' : 'only';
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

/** A condicao da regra que a transacao segue (ou nenhuma, com o valor dela sugerido). */
export function initialCondition(t: Transaction): Pick<Draft, 'amountOp' | 'amountA' | 'amountB' | 'withDescription'> {
  const r = t.matchedRule;
  const value = formatMoneyRaw(t.amount);
  if (!r) {
    return { amountOp: 'none', amountA: value, amountB: value, withDescription: false };
  }
  const min = r.amountMin;
  const max = r.amountMax;
  const op: AmountOp =
    min !== null && max !== null ? (min === max ? 'eq' : 'between') : min !== null ? 'min' : max !== null ? 'max' : 'none';
  const a = op === 'max' ? max : min;
  return {
    amountOp: op,
    amountA: a === null ? value : formatMoneyRaw(a),
    amountB: max === null ? value : formatMoneyRaw(max),
    withDescription: r.description !== null,
  };
}

/** A condicao da regra, ja entendida (NaN onde o valor nao foi entendido); null fora do modo regra. */
export function conditionOf(t: Transaction, d: Draft): RuleCondition | null {
  if (d.mode !== 'rule') {
    return null;
  }
  const a = d.amountOp === 'none' ? null : parseMoney(d.amountA);
  const b = d.amountOp === 'between' ? parseMoney(d.amountB) : null;
  const [amountMin, amountMax] =
    d.amountOp === 'eq' ? [a, a] : d.amountOp === 'between' ? [a, b] : d.amountOp === 'max' ? [null, a] : [a, null];
  return { amountMin, amountMax, description: d.withDescription ? t.description : null };
}

export function hasCondition(c: RuleCondition | null): boolean {
  return !!c && (c.amountMin !== null || c.amountMax !== null || c.description !== null);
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
  if (!hasCondition(conditionOf(t, d))) {
    return t.genericPayee && !isInfoOnly(t) ? `${t.originalName} é genérico: acrescente uma condição.` : null;
  }
  if (ruleTitle(t, d) === null && ruleCategory(t, d) === null) {
    return isInfoOnly(t) ? 'Dê um nome para a regra.' : 'Escolha uma categoria ou dê um nome.';
  }
  return null;
}

export function nameChanged(t: Transaction, d: Draft): boolean {
  return d.name.trim() !== t.name;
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
    return c.amountMin !== (r?.amountMin ?? null) || c.amountMax !== (r?.amountMax ?? null) || c.description !== (r?.description ?? null);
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
      rule: RuleCondition & { title: string | null; categoryId: number | null; extraordinary: boolean };
      condition: RuleCondition;
    };

/**
 * Qual chamada salvar faz:
 * - "So esta": o nome (se mudou, ou se vinha da regra) e a categoria (se mudou, ou se
 *   vinha do cadastro) viram escolha manual desta transacao;
 * - "Regra" sem condicao: apelido e categoria padrao do favorecido;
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
      rule: { ...condition, title: ruleTitle(t, d), categoryId: ruleCategory(t, d), extraordinary: d.extraordinary },
      condition,
    };
  }
  const withName = name !== t.payeeName;
  const categoryId = ruleCategory(t, d);
  return {
    kind: 'payee',
    correction: { name: withName ? name : null, nameScope: 'PAYEE', categoryId, extraordinary: d.extraordinary, updateRule: categoryId !== null },
    shownName: withName ? name || t.originalName : t.payeeName,
  };
}

/** "de R$ 55,00", "de R$ 3.500,00 a R$ 4.500,00", "a partir de R$ 100,00", "com PIX ENVIADO". */
export function describeCondition(c: RuleCondition): string {
  const parts: string[] = [];
  if (c.amountMin !== null && c.amountMax !== null) {
    parts.push(c.amountMin === c.amountMax ? `de ${formatBrl(c.amountMin)}` : `de ${formatBrl(c.amountMin)} a ${formatBrl(c.amountMax)}`);
  } else if (c.amountMin !== null) {
    parts.push(`a partir de ${formatBrl(c.amountMin)}`);
  } else if (c.amountMax !== null) {
    parts.push(`até ${formatBrl(c.amountMax)}`);
  }
  if (c.description) {
    parts.push(`com ${c.description}`);
  }
  return parts.join(' ');
}
