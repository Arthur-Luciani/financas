import { Category } from '../category/category-store';
import { Transaction } from './transaction-api';

/**
 * Como a transacao conta no mes:
 * - `expense`: gasto categorizado (ou reembolso dentro de uma categoria de gasto)
 * - `pending`: ainda sem categoria
 * - `income`: entrada (salario, rendimento, Pix recebido) - fora do gasto
 * - `refund`: estorno pareado (o Pix e a devolucao) - se anulam, fora do gasto
 * - `not-spending`: outra coisa marcada como "Nao e gasto" (ex.: transferencia propria)
 */
export type TransactionClass = 'expense' | 'pending' | 'income' | 'refund' | 'not-spending';

export function classify(t: Transaction, category: Category | undefined): TransactionClass {
  if (t.categoryId === null) {
    return 'pending';
  }
  if (!category || category.countsAsSpending) {
    return 'expense';
  }
  if (t.kind === 'PIX_RETURNED' || (t.categorySource === 'AUTO' && t.amount < 0)) {
    return 'refund';
  }
  return t.amount > 0 ? 'income' : 'not-spending';
}

/** Etiqueta da categoria na lista ("Transporte › Combustível", "Entrada", ...). */
export function categoryPill(cls: TransactionClass, label: string): string {
  switch (cls) {
    case 'pending':
      return 'Sem categoria';
    case 'income':
      return 'Entrada';
    case 'refund':
      return 'Não é gasto · estorno';
    default:
      return label;
  }
}

/** Explicacao para o que o sistema categorizou sozinho e nao se corrige na sidebar. */
export function autoExplanation(cls: TransactionClass): string {
  return cls === 'refund'
    ? 'Estorno pareado: o Pix e a devolução se anulam e não entram no gasto.'
    : 'Entrada. Salário, rendimentos e Pix recebidos ficam separados do gasto e não entram no total.';
}
