import { endOfMonth, hasGapBetween } from './balance-chart';

describe('curva do saldo', () => {
  it('sabe o último dia de cada mês', () => {
    expect(endOfMonth('2026-02')).toBe('2026-02-28');
    expect(endOfMonth('2028-02')).toBe('2028-02-29');
    expect(endOfMonth('2026-08')).toBe('2026-08-31');
  });

  it('a linha quebra só quando há mês sem cobertura no meio', () => {
    const missing = new Set(['2026-07']);
    expect(hasGapBetween('2026-06-30', '2026-08-03', missing)).toBe(true);
    expect(hasGapBetween('2026-08-31', '2026-09-02', missing)).toBe(false);
    expect(hasGapBetween('2026-06-10', '2026-06-20', missing)).toBe(false);
    expect(hasGapBetween('2025-12-31', '2026-01-05', new Set(['2025-12']))).toBe(false);
    expect(hasGapBetween('2025-11-30', '2026-01-05', new Set(['2025-12']))).toBe(true);
  });
});
