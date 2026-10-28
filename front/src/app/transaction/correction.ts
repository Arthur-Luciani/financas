import { Correction, Entry, Resolution, Rule, Transaction } from '../api/types';
import { counterAccountId, facts, isJoined, isOpening } from '../ledger/transactions';
import { normalize } from '../rule/rule-form';
import { SavePlan } from './learned';

/**
 * As regras da sidebar de correção, sem Angular: o rascunho inicial, o que está errado nele, se algo
 * mudou, o rótulo do botão e a `Correction` que salvar manda. A sidebar decide só a transação (nome,
 * categoria, anotação, fora da rotina); a regra vive no card de regra (ADR-0038). A sidebar só liga isso
 * à tela; os testes ficam aqui (correction.spec.ts).
 */

/** O que a sidebar corrige: a transação, a resolução gravada e a regra que ela segue (se segue). */
export interface Subject {
  transaction: Transaction;
  resolution: Resolution;
  rule: Rule | null;
}

export interface Draft {
  /** o que está no campo Nome (começa com o nome atual) */
  name: string;
  /** a anotação (começa com a atual) */
  note: string;
  /** a contrapartida: categoria (de topo = "Geral", ou subcategoria) ou conta sua */
  accountId: number | null;
  extraordinary: boolean;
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

export function hasCounterparty(s: Subject): boolean {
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

/** O rascunho de quando a sidebar abre. */
export function startDraft(s: Subject): Draft {
  return {
    name: s.resolution.name,
    note: s.transaction.note ?? '',
    accountId: counterAccountId(s.transaction),
    extraordinary: s.transaction.extraordinary,
  };
}

/** Por que não dá para salvar assim; null se dá. */
export function problem(s: Subject, d: Draft): string | null {
  if (s.transaction.pending && d.accountId === null && d.extraordinary && !s.transaction.extraordinary) {
    return 'Escolha a categoria para marcar como fora da rotina.';
  }
  return null;
}

function nameChanged(s: Subject, d: Draft): boolean {
  return d.name.trim() !== s.resolution.name;
}

function noteChanged(s: Subject, d: Draft): boolean {
  return d.note.trim() !== (s.transaction.note ?? '');
}

/** Algo mudou desde que abriu? Sem mudança, o botão diz "Nada mudou". */
export function isDirty(s: Subject, d: Draft): boolean {
  return (
    nameChanged(s, d) ||
    noteChanged(s, d) ||
    d.accountId !== counterAccountId(s.transaction) ||
    d.extraordinary !== s.transaction.extraordinary
  );
}

/** O rótulo do botão principal. */
export function saveLabel(s: Subject, d: Draft): string {
  return isDirty(s, d) ? 'Salvar' : 'Nada mudou';
}

/**
 * O que salvar faz: o nome (se mudou, ou se vinha de regra) e a conta (se mudou, ou se vinha do
 * cadastro) viram escolha manual desta transação, com a anotação e o extraordinário. A regra não passa
 * por aqui: nasce e se edita no diálogo de regra (ADR-0038).
 */
export function planSave(s: Subject, d: Draft): SavePlan {
  const t = s.transaction;
  const correction: Correction = { scope: 'ONLY_THIS' };
  const current = counterAccountId(t);
  // o extraordinário de quem segue o cadastro o back decide sozinho (vira escolha desta)
  if (!fixedReason(s) && d.accountId !== null && (d.accountId !== current || t.source === 'RULE')) {
    correction.accountId = d.accountId;
  }
  if (nameChanged(s, d) || s.resolution.nameSource === 'RULE') {
    correction.title = d.name.trim();
  }
  if (noteChanged(s, d)) {
    correction.note = d.note.trim();
  }
  if (d.extraordinary !== t.extraordinary) {
    correction.extraordinary = d.extraordinary;
  }
  return { kind: 'only', correction, note: null };
}
