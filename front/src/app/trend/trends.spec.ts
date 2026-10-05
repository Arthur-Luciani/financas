import { Amount, TrendCategory, Trends } from './trend-api';
import { baseLabel, changeLabel, compare, highlightText, highlights, sortedCategories } from './trends';

const a = (total: number, daily = total): Amount => ({ total, daily });

function category(categoryId: number | null, name: string, values: (Amount | null)[]): TrendCategory {
  return { categoryId, name, values, parts: [], payees: [] };
}

function trends(categories: TrendCategory[]): Trends {
  return { to: '2026-08', months: [], categories };
}

describe('tendências', () => {
  it('compara o último mês com a média dos anteriores com extrato (sem gasto conta zero)', () => {
    const c = compare([a(100), null, a(0), a(200), a(150)], 'all');
    expect(c.average).toBe(100);
    expect(c.baseMonths).toBe(3);
    expect(c.last).toBe(150);
    expect(c.diff).toBe(50);
    expect(c.change).toBe(0.5);
    expect(c.relevant).toBe(true);
    expect(changeLabel(c)).toBe('↑ 50%');
  });

  it('o dia a dia deixa o extraordinário de fora', () => {
    // a bateria de R$ 9.459 em agosto: com extraordinários dispara, no dia a dia não
    const values = [a(400), a(420), a(9859, 400)];
    expect(compare(values, 'all').relevant).toBe(true);
    expect(compare(values, 'daily').relevant).toBe(false);
    expect(changeLabel(compare(values, 'daily'))).toBe('↓ 2%');
  });

  it('só é relevante com 20% e R$ 50 juntos', () => {
    // 30% mas só R$ 30
    expect(compare([a(100), a(130)], 'all').relevant).toBe(false);
    // R$ 100 mas só 5%
    expect(compare([a(2000), a(2100)], 'all').relevant).toBe(false);
    // caiu 40% e R$ 200
    const down = compare([a(500), a(300)], 'all');
    expect(down.relevant).toBe(true);
    expect(changeLabel(down)).toBe('↓ 40%');
  });

  it('sem mês anterior não compara; categoria que só aparece agora é "nova"', () => {
    const alone = compare([a(80)], 'all');
    expect(alone.average).toBeNull();
    expect(alone.relevant).toBe(false);
    expect(changeLabel(alone)).toBe('—');
    expect(baseLabel(alone, null)).toBe('');

    const fresh = compare([a(0), a(0), a(120)], 'all');
    expect(fresh.isNew).toBe(true);
    expect(fresh.relevant).toBe(true);
    expect(changeLabel(fresh)).toBe('nova');

    // último mês sem extrato: nada a comparar
    expect(compare([a(80), null], 'all').last).toBeNull();
  });

  it('a base diz quantos meses entraram, ou o nome do mês quando é um só', () => {
    expect(baseLabel(compare([a(1), a(2), a(3)], 'all'), 'julho')).toBe('média de 2 meses');
    expect(baseLabel(compare([a(1), a(2)], 'all'), 'julho')).toBe('julho');
  });

  it('ordena pelo gasto na janela, na visão escolhida, com "Sem categoria" por último', () => {
    const t = trends([
      category(null, 'Sem categoria', [a(900), a(900)]),
      category(1, 'Mercado', [a(300), a(300)]),
      category(2, 'Lazer', [a(100), a(9000, 100)]),
      category(3, 'Só extraordinário', [a(0), a(500, 0)]),
    ]);
    expect(sortedCategories(t, 'all').map((c) => c.name)).toEqual(['Lazer', 'Mercado', 'Só extraordinário', 'Sem categoria']);
    expect(sortedCategories(t, 'daily').map((c) => c.name)).toEqual(['Mercado', 'Lazer', 'Sem categoria']);
  });

  it('destaques: as relevantes, da maior diferença para a menor, sem "Sem categoria"', () => {
    const t = trends([
      category(null, 'Sem categoria', [a(0), a(900)]),
      category(1, 'Mercado', [a(1000), a(1400)]),
      category(2, 'Delivery', [a(300), a(500)]),
      category(3, 'Farmácia', [a(100), a(110)]),
    ]);
    expect(highlights(t, 'all').map((h) => h.name)).toEqual(['Mercado', 'Delivery']);
    expect(highlights(t, 'all', 1).map((h) => h.name)).toEqual(['Mercado']);
  });

  it('o texto do destaque diz quanto e contra o quê', () => {
    expect(highlightText(compare([a(1000), a(1000), a(1400)], 'all'), 'julho')).toBe('40% acima da média de 2 meses');
    expect(highlightText(compare([a(400), a(300)], 'all'), 'julho')).toBe('25% abaixo de julho');
    expect(highlightText(compare([a(0), a(120)], 'all'), 'julho')).toBe('não aparecia antes');
  });
});
