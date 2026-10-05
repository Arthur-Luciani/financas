import { Amount, TrendCategory, Trends } from './trend-api';

/** "Dia a dia | Com extraordinarios", como no Mes. */
export type SpendView = 'daily' | 'all';

/** A variacao vira etiqueta a partir desta fracao da media... */
export const RELEVANT_SHARE = 0.2;
/** ...e desta diferenca em reais (as duas juntas). */
export const RELEVANT_AMOUNT = 50;

/** O gasto na visao escolhida; null no mes sem extrato. */
export function pick(amount: Amount | null, view: SpendView): number | null {
  return amount === null ? null : view === 'daily' ? amount.daily : amount.total;
}

/** O ultimo mes da janela contra a media dos anteriores (ADR-0013, item 4). */
export interface Comparison {
  /** null se o ultimo mes nao tem extrato */
  last: number | null;
  /** media dos meses anteriores com extrato (sem gasto conta zero); null sem nenhum */
  average: number | null;
  /** quantos meses entraram na media */
  baseMonths: number;
  /** last - average; null sem um dos dois */
  diff: number | null;
  /** diff / average; null sem media positiva */
  change: number | null;
  /** so aparece no ultimo mes (antes, zero em todos os meses com extrato) */
  isNew: boolean;
  /** diferenca grande o bastante para virar etiqueta e destaque */
  relevant: boolean;
}

export function compare(values: (Amount | null)[], view: SpendView): Comparison {
  const last = values.length === 0 ? null : pick(values[values.length - 1], view);
  const base = values
    .slice(0, -1)
    .map((v) => pick(v, view))
    .filter((v): v is number => v !== null);
  const average = base.length === 0 ? null : base.reduce((a, b) => a + b, 0) / base.length;
  const diff = last === null || average === null ? null : last - average;
  const change = diff === null || average === null || average <= 0 ? null : diff / average;
  const isNew = last !== null && last > 0 && average === 0;
  const relevant =
    diff !== null && Math.abs(diff) >= RELEVANT_AMOUNT && (isNew || (change !== null && Math.abs(change) >= RELEVANT_SHARE));
  return { last, average, baseMonths: base.length, diff, change, isNew, relevant };
}

/** "↑ 40%", "↓ 25%", "nova", "=" ou "—" (sem como comparar). */
export function changeLabel(c: Comparison): string {
  if (c.isNew) {
    return 'nova';
  }
  if (c.change === null) {
    return '—';
  }
  const pct = Math.round(Math.abs(c.change) * 100);
  if (pct === 0) {
    return '=';
  }
  return (c.change > 0 ? '↑ ' : '↓ ') + pct + '%';
}

/** "média de 5 meses", "julho" (com um mes so, o nome dele), "" sem base. */
export function baseLabel(c: Comparison, previousMonthName: string | null): string {
  if (c.baseMonths === 0) {
    return '';
  }
  if (c.baseMonths === 1 && previousMonthName) {
    return previousMonthName;
  }
  return `média de ${c.baseMonths} meses`;
}

/** O gasto na janela, na visao escolhida (para ordenar). */
export function windowTotal(values: (Amount | null)[], view: SpendView): number {
  return values.reduce((sum, v) => sum + (pick(v, view) ?? 0), 0);
}

/**
 * As categorias do maior gasto na janela para o menor, na visao escolhida; as sem gasto
 * nenhum nessa visao saem, e "Sem categoria" fica por ultimo.
 */
export function sortedCategories(trends: Trends, view: SpendView): TrendCategory[] {
  return trends.categories
    .filter((c) => windowTotal(c.values, view) > 0)
    .sort(
      (a, b) =>
        Number(a.categoryId === null) - Number(b.categoryId === null) ||
        windowTotal(b.values, view) - windowTotal(a.values, view),
    );
}

export interface Highlight {
  categoryId: number;
  name: string;
  comparison: Comparison;
}

/**
 * O que fugiu do normal no ultimo mes: as categorias com variacao relevante, da maior
 * diferenca para a menor ("Sem categoria" nao entra: e falta de revisao, nao gasto).
 */
export function highlights(trends: Trends, view: SpendView, max = 3): Highlight[] {
  return trends.categories
    .filter((c) => c.categoryId !== null)
    .map((c) => ({ categoryId: c.categoryId!, name: c.name, comparison: compare(c.values, view) }))
    .filter((h) => h.comparison.relevant)
    .sort((a, b) => Math.abs(b.comparison.diff!) - Math.abs(a.comparison.diff!))
    .slice(0, max);
}

/** O nome do ultimo mes com extrato antes do fim da janela ("julho"); null sem nenhum. */
export function previousImported(trends: Trends, name: (period: string) => string): string | null {
  const before = trends.months.slice(0, -1).filter((m) => m.imported);
  return before.length > 0 ? name(before[before.length - 1].period) : null;
}

/** "40% acima da média de 5 meses", "25% abaixo de julho", "não aparecia antes". */
export function highlightText(c: Comparison, previousMonthName: string | null): string {
  if (c.isNew) {
    return 'não aparecia antes';
  }
  const pct = Math.round(Math.abs(c.change ?? 0) * 100);
  const base = baseLabel(c, previousMonthName);
  const against = c.baseMonths === 1 && previousMonthName ? `de ${base}` : `da ${base}`;
  return `${pct}% ${(c.diff ?? 0) > 0 ? 'acima' : 'abaixo'} ${against}`;
}
