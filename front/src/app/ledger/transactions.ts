import { Channel, Entry, Nature, Transaction } from '../api/types';
import type { TagTone } from '../shared/ui/tag';

/**
 * A transação em partida dobrada como a tela a lê (ADR-0014): o fato é o lançamento numa conta
 * acompanhada, vindo da fonte; a contrapartida é a decisão (categoria, conta sua, "A
 * classificar"). A natureza vem pronta do back; aqui só vira rótulo.
 */

/** Os lançamentos de fato (a API os manda primeiro). */
export function facts(t: Transaction): Entry[] {
  return t.entries.filter((e) => e.role === 'FACT');
}

/** As contrapartidas (a decisão). */
export function counters(t: Transaction): Entry[] {
  return t.entries.filter((e) => e.role === 'COUNTER');
}

/**
 * A conta escolhida para onde o dinheiro foi (ou de onde veio): a contrapartida única fora de "A
 * classificar". Nula na pendente, na juntada (sem contrapartida) e na dividida.
 */
export function counterAccountId(t: Transaction): number | null {
  const decided = counters(t);
  if (decided.length !== 1 || decided[0].accountSystem === 'SUSPENSE') {
    return null;
  }
  return decided[0].accountId;
}

/** Duas transações juntadas numa só (transferência entre contas suas, estorno). */
export function isJoined(t: Transaction): boolean {
  return facts(t).length > 1;
}

/** O saldo de abertura: calculado pela âncora, não se corrige à mão. */
export function isOpening(t: Transaction): boolean {
  return counters(t).some((e) => e.accountSystem === 'OPENING_BALANCE');
}

/** Algum fato ainda pendente na fonte (o valor ou a data podem mudar). */
export function statusPending(t: Transaction): boolean {
  return facts(t).some((e) => e.status === 'PENDING');
}

/** O valor que a lista mostra: o do primeiro fato, no sinal da conta (saída negativa). */
export function amountOf(t: Transaction): number {
  return facts(t)[0]?.amount ?? 0;
}

/** Soma valores em reais pelos centavos, sem o erro do ponto flutuante. */
export function centsSum(values: number[]): number {
  return values.reduce((sum, v) => sum + Math.round(v * 100), 0) / 100;
}

/** A natureza que dá o rótulo: a de maior valor (numa transação dividida, pode haver mais de uma). */
export function mainNature(t: Transaction): Nature {
  let main: { nature: Nature; amount: number } | null = null;
  for (const n of t.natures) {
    if (!main || Math.abs(n.amount) > Math.abs(main.amount)) {
      main = n;
    }
  }
  return main?.nature ?? 'PENDING';
}

/** O meio do primeiro fato. */
export function channelOf(t: Transaction): Channel | null {
  return facts(t)[0]?.channel ?? null;
}

const NATURE_LABELS: Record<Nature, string> = {
  EXPENSE: 'Gasto',
  INCOME: 'Receita',
  TRANSFER: 'Transferência',
  DEBT_PAYMENT: 'Pagamento de fatura',
  REFUND: 'Reembolso',
  REVERSAL: 'Estorno',
  ADJUSTMENT: 'Ajuste',
  PENDING: 'Sem categoria',
};

export function natureLabel(n: Nature): string {
  return NATURE_LABELS[n];
}

/** Os filtros de natureza da tela Transações, na ordem em que aparecem. */
export const NATURES: Nature[] = ['EXPENSE', 'INCOME', 'REFUND', 'TRANSFER', 'REVERSAL', 'DEBT_PAYMENT', 'ADJUSTMENT', 'PENDING'];

/** O tom da etiqueta: gasto como categoria, receita em verde, pendente em destaque, o resto neutro. */
export function natureTone(n: Nature): TagTone {
  switch (n) {
    case 'PENDING':
      return 'pending';
    case 'EXPENSE':
    case 'REFUND':
      return 'category';
    case 'INCOME':
      return 'ok';
    default:
      return 'neutral';
  }
}

export const CHANNEL_LABELS: Record<Channel, string> = {
  PIX: 'Pix',
  TED: 'TED',
  BOLETO: 'Boleto',
  DEBIT: 'Débito',
  CREDIT: 'Crédito',
  FEE: 'Tarifa',
  YIELD: 'Rendimento',
  WITHDRAWAL: 'Saque',
  DEPOSIT: 'Depósito',
  REVERSAL: 'Estorno',
  OTHER: 'Outro',
};

export function channelLabel(c: Channel | null): string {
  return c ? CHANNEL_LABELS[c] : '';
}
