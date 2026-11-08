import { shares } from './split';

describe('shares', () => {
  it('divide 90 em 3 partes: 30 para o usuário e 60 para o devedor de 2 partes', () => {
    expect(shares(90, 1, [{ parts: 2, fixed: null }])).toEqual({ lines: [60], mine: 30 });
  });

  it('o centavo que sobra fica na parte do usuário', () => {
    const r = shares(100, 1, [
      { parts: 1, fixed: null },
      { parts: 1, fixed: null },
    ]);
    expect(r).toEqual({ lines: [33.33, 33.33], mine: 33.34 });
  });

  it('o valor à mão sai da conta e as partes repartem o resto', () => {
    const r = shares(100, 1, [
      { parts: 1, fixed: 50 },
      { parts: 1, fixed: null },
    ]);
    expect(r).toEqual({ lines: [50, 25], mine: 25 });
  });

  it('valor à mão maior que o total deixa a parte do usuário negativa', () => {
    const r = shares(100, 1, [
      { parts: 1, fixed: 130 },
      { parts: 1, fixed: null },
    ]);
    expect(r.lines).toEqual([130, 0]);
    expect(r.mine).toBe(-30);
  });

  it('sem partes nenhuma, o usuário fica com tudo', () => {
    expect(shares(50, 0, [{ parts: 0, fixed: null }])).toEqual({ lines: [0], mine: 50 });
  });
});
