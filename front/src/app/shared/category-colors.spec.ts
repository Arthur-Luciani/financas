import { Month } from '../api/types';
import { UNCATEGORIZED_COLOR, categoryColors, colorOf } from './category-colors';

function group(accountId: number | null, dayToDay: number, total = dayToDay) {
  return { accountId, totals: { dayToDay, total }, parts: [] };
}

const month = {
  spending: [group(1, 100), group(2, 300), group(null, 50), group(3, 0, 900)],
} as unknown as Month;

describe('categoryColors', () => {
  it('a maior do dia a dia leva a primeira cor; a só de fora da rotina vem depois; a sem categoria, a hachura', () => {
    const colors = categoryColors(month);

    expect(colors.get(2)).toBe('var(--chart-1)');
    expect(colors.get(1)).toBe('var(--chart-2)');
    expect(colors.get(3)).toBe('var(--chart-3)');
    expect(colors.get(null)).toBe(UNCATEGORIZED_COLOR);
  });

  it('passou da sétima, fica a última', () => {
    const many = { spending: Array.from({ length: 9 }, (_, i) => group(i + 1, 100 - i)) } as unknown as Month;

    expect(categoryColors(many).get(9)).toBe('var(--chart-7)');
  });

  it('sem mês, nada', () => {
    expect(categoryColors(null).size).toBe(0);
  });
});

describe('colorOf', () => {
  const colors = categoryColors(month);

  it('a subcategoria tem a cor da mãe', () => {
    expect(colorOf(colors, 20, 2)).toBe('var(--chart-1)');
  });

  it('a categoria sem gasto no mês fica com a última cor; a falta de categoria, com a hachura', () => {
    expect(colorOf(colors, 99, null)).toBe('var(--chart-7)');
    expect(colorOf(new Map(), null)).toBe(UNCATEGORIZED_COLOR);
  });
});
