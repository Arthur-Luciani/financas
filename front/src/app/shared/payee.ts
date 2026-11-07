import { Entry, Resolution, Rule, Transaction } from '../api/types';
import { facts } from '../ledger/transactions';

/**
 * O favorecido de uma transação como a sidebar e o diálogo de regra o mostram (ADR-0047): o nome informado pelo banco
 * e o do favorecido.
 */

/** O que a sidebar corrige: a transação, a resolução gravada e a regra que ela segue (se segue). */
export interface Subject {
  transaction: Transaction;
  resolution: Resolution;
  rule: Rule | null;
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
