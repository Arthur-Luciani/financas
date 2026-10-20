import { clampPage, pageCount, pageItems, pageSlice } from './pagination';

describe('paginação', () => {
  it('conta as páginas, com no mínimo uma', () => {
    expect(pageCount(0)).toBe(1);
    expect(pageCount(50)).toBe(1);
    expect(pageCount(51)).toBe(2);
    expect(pageCount(312)).toBe(7);
  });

  it('corta a página e limita ao que existe', () => {
    const items = Array.from({ length: 120 }, (_, i) => i + 1);
    expect(pageSlice(items, 1)).toHaveLength(50);
    expect(pageSlice(items, 3)).toEqual(items.slice(100));
    expect(clampPage(9, 3)).toBe(3);
    expect(clampPage(0, 3)).toBe(1);
  });

  it('mostra todas as páginas quando são poucas', () => {
    expect(pageItems(1, 1)).toEqual([1]);
    expect(pageItems(2, 4)).toEqual([1, 2, 3, 4]);
    expect(pageItems(3, 5)).toEqual([1, 2, 3, 4, 5]);
  });

  it('põe reticências só onde escondem mais de uma página', () => {
    expect(pageItems(1, 9)).toEqual([1, 2, null, 9]);
    expect(pageItems(5, 9)).toEqual([1, null, 4, 5, 6, null, 9]);
    expect(pageItems(9, 9)).toEqual([1, null, 8, 9]);
    expect(pageItems(4, 9)).toEqual([1, 2, 3, 4, 5, null, 9]);
    expect(pageItems(6, 9)).toEqual([1, null, 5, 6, 7, 8, 9]);
  });
});
