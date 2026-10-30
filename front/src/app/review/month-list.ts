import { ReviewedItem, Transaction } from '../api/types';
import { formatDayMonth } from '../shared/format';

/**
 * A próxima pendente depois da atual, pela data (a lista vem do back na ordem da data e do id), dando a
 * volta (#262, item 8). A atual pode já ter saído da lista: vale a data dela.
 *
 * @returns o id; `null` sem pendentes
 */
export function nextPending(pending: { transaction: Transaction }[], current: Transaction | null): number | null {
  if (pending.length === 0) {
    return null;
  }
  const after = current ? pending.find((p) => isAfter(p.transaction, current)) : undefined;
  return (after ?? pending[0]).transaction.id;
}

function isAfter(t: Transaction, current: Transaction): boolean {
  return t.date > current.date || (t.date === current.date && t.id > current.id);
}

/** Como a revisada ficou (ADR-0033, item 4): "só esta", "sempre para …", "por uma regra", "saiu junto com a de …". */
export function howText(item: ReviewedItem): string {
  if (item.how === 'ONLY_THIS') {
    return 'só esta';
  }
  if (item.how === 'PAYEE') {
    return `sempre para ${item.payeeName ?? item.name}`;
  }
  if (item.how === 'RULE') {
    return 'por uma regra';
  }
  if (!item.along) {
    // a escolhida não existe mais (foi juntada a outra)
    return 'saiu junto com outra';
  }
  const otherMonth = item.along.date.slice(0, 7) !== item.transaction.date.slice(0, 7);
  return `saiu junto com a de ${item.along.name}${otherMonth ? `, de ${formatDayMonth(item.along.date)}` : ''}`;
}
