import { CategoryTrend, Comparison, Totals, TrendMonth, Trends } from '../api/types';
import { baseLabel, changeLabel, comparisonOf, highlightText, highlights, pick, previousCovered, sortedCategories } from './trends';

const t = (total: number, dayToDay = total): Totals => ({ total, dayToDay });

function comparison(over: Partial<Comparison> = {}): Comparison {
  return { last: 150, average: 100, baseMonths: 3, diff: 50, change: 0.5, isNew: false, relevant: true, ...over };
}

const FLAT = comparison({ last: 100, diff: 0, change: 0, relevant: false });

function category(accountId: number | null, values: (Totals | null)[], over: Partial<CategoryTrend> = {}): CategoryTrend {
  return { accountId, values, total: FLAT, dayToDay: FLAT, parts: [], payees: [], ...over };
}

function month(period: string, coverage: TrendMonth['coverage'] = 'COVERED'): TrendMonth {
  return { period, coverage, inProgress: false, spent: t(0), income: 0, left: 0, pendingCount: 0, provisionalCount: 0 };
}

function trends(categories: CategoryTrend[], months: TrendMonth[] = []): Trends {
  return { to: '2026-08', months, categories };
}

describe('tendências', () => {
  it('o valor e a comparação da visão escolhida (dia a dia sem os extraordinários)', () => {
    const c = category(1, [t(9859, 400)], { total: comparison(), dayToDay: FLAT });

    expect(pick(t(9859, 400), 'all')).toBe(9859);
    expect(pick(t(9859, 400), 'daily')).toBe(400);
    expect(pick(null, 'daily')).toBeNull();
    expect(comparisonOf(c, 'all').relevant).toBe(true);
    expect(comparisonOf(c, 'daily').relevant).toBe(false);
  });

  it('rótulo da variação', () => {
    expect(changeLabel(comparison())).toBe('↑ 50%');
    expect(changeLabel(comparison({ change: -0.4, diff: -200 }))).toBe('↓ 40%');
    expect(changeLabel(comparison({ isNew: true, change: null }))).toBe('nova');
    expect(changeLabel(comparison({ change: null, average: null }))).toBe('—');
    expect(changeLabel(comparison({ change: 0.001 }))).toBe('=');
  });

  it('a base diz quantos meses entraram, ou o nome do mês quando é um só', () => {
    expect(baseLabel(comparison({ baseMonths: 2 }), 'julho')).toBe('média de 2 meses');
    expect(baseLabel(comparison({ baseMonths: 1 }), 'julho')).toBe('julho');
    expect(baseLabel(comparison({ baseMonths: 0 }), null)).toBe('');
  });

  it('ordena pelo gasto na janela, na visão escolhida, com "Sem categoria" por último', () => {
    const list = trends([
      category(null, [t(900), t(900)]),
      category(1, [t(300), t(300)]),
      category(2, [t(100), t(9000, 100)]),
      category(3, [t(0), t(500, 0)]),
    ]);

    expect(sortedCategories(list, 'all').map((c) => c.accountId)).toEqual([2, 1, 3, null]);
    expect(sortedCategories(list, 'daily').map((c) => c.accountId)).toEqual([1, 2, null]);
  });

  it('o mês sem cobertura (nulo) não soma na janela', () => {
    const list = trends([category(1, [null, t(10)]), category(2, [t(5), t(4)])]);

    expect(sortedCategories(list, 'all').map((c) => c.accountId)).toEqual([1, 2]);
  });

  it('destaques: as relevantes, da maior diferença para a menor, sem "Sem categoria"', () => {
    const list = trends([
      category(null, [], { total: comparison({ diff: 900 }) }),
      category(1, [], { total: comparison({ diff: 400 }) }),
      category(2, [], { total: comparison({ diff: -200, change: -0.4 }) }),
      category(3, [], { total: comparison({ diff: 10, relevant: false }) }),
    ]);

    expect(highlights(list, 'all').map((h) => h.accountId)).toEqual([1, 2]);
    expect(highlights(list, 'all', 1).map((h) => h.accountId)).toEqual([1]);
    expect(highlights(list, 'daily')).toEqual([]);
  });

  it('o mês anterior coberto, para "abaixo de julho"', () => {
    const list = trends([], [month('2026-06'), month('2026-07', 'PARTIAL'), month('2026-08')]);

    expect(previousCovered(list, (p) => p)).toBe('2026-06');
    expect(previousCovered(trends([], [month('2026-08')]), (p) => p)).toBeNull();
  });

  it('o texto do destaque diz quanto e contra o quê', () => {
    expect(highlightText(comparison({ change: 0.4, diff: 400, baseMonths: 2 }), 'julho')).toBe('40% acima da média de 2 meses');
    expect(highlightText(comparison({ change: -0.25, diff: -100, baseMonths: 1 }), 'julho')).toBe('25% abaixo de julho');
    expect(highlightText(comparison({ isNew: true }), 'julho')).toBe('não aparecia antes');
  });
});
