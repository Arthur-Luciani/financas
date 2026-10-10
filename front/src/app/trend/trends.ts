import { CategoryTrend, Comparison, PartTrend, Totals, Trends } from '../api/types';
import { centsSum } from '../ledger/transactions';

/**
 * As Tendências como a tela as mostra (ADR-0013). A média e a variação vêm prontas do back
 * (`Comparison`, R5); aqui só a escolha da visão, a ordem e os rótulos.
 */

/** "Dia a dia | Com extraordinários", como no Mês. */
export type SpendView = 'daily' | 'all';

/** O gasto na visão escolhida; null no mês sem cobertura. */
export function pick(totals: Totals | null, view: SpendView): number | null {
  return totals === null ? null : view === 'daily' ? totals.dayToDay : totals.total;
}

/** O último mês da janela contra a média dos anteriores cobertos, na visão escolhida. */
export function comparisonOf(trend: PartTrend, view: SpendView): Comparison {
  return view === 'daily' ? trend.dayToDay : trend.total;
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

/** "média de 5 meses", "julho" (com um mês só, o nome dele), "" sem base. */
export function baseLabel(c: Comparison, previousMonthName: string | null): string {
  if (c.baseMonths === 0) {
    return '';
  }
  if (c.baseMonths === 1 && previousMonthName) {
    return previousMonthName;
  }
  return `média de ${c.baseMonths} meses`;
}

/** O gasto na janela, na visão escolhida (para ordenar). */
export function windowTotal(values: (Totals | null)[], view: SpendView): number {
  return centsSum(values.map((v) => pick(v, view) ?? 0));
}

/**
 * As categorias do maior gasto na janela para o menor, na visão escolhida; as sem gasto nenhum
 * nessa visão saem, e "Sem categoria" fica por último.
 */
export function sortedCategories(trends: Trends, view: SpendView): CategoryTrend[] {
  return trends.categories
    .filter((c) => windowTotal(c.values, view) > 0)
    .sort(
      (a, b) =>
        Number(a.accountId === null) - Number(b.accountId === null) || windowTotal(b.values, view) - windowTotal(a.values, view),
    );
}

export interface Highlight {
  accountId: number;
  comparison: Comparison;
}

/**
 * O que fugiu do normal no último mês: as categorias com variação relevante, da maior diferença
 * para a menor ("Sem categoria" não entra: é falta de revisão, não gasto).
 */
export function highlights(trends: Trends, view: SpendView, max = 3): Highlight[] {
  return trends.categories
    .filter((c) => c.accountId !== null)
    .map((c) => ({ accountId: c.accountId!, comparison: comparisonOf(c, view) }))
    .filter((h) => h.comparison.relevant)
    .sort((a, b) => Math.abs(b.comparison.diff ?? 0) - Math.abs(a.comparison.diff ?? 0))
    .slice(0, max);
}

/** O nome do último mês coberto antes do fim da janela ("julho"); null sem nenhum. */
export function previousCovered(trends: Trends, name: (period: string) => string): string | null {
  const before = trends.months.slice(0, -1).filter((m) => m.coverage === 'COVERED');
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
