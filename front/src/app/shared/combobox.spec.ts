import { ComboList, comboKey } from './combobox';

interface Row {
  key: string;
  heading: boolean;
  active: boolean;
}

const row = (key: string, heading = false): Row => ({ key, heading, active: false });

describe('as teclas da busca de uma lista suspensa', () => {
  const ev = (key: string, init: KeyboardEventInit = {}) => new KeyboardEvent('keydown', { key, ...init });

  it('lê ↑, ↓, ↵ e Esc', () => {
    expect(comboKey(ev('ArrowDown'))).toBe('down');
    expect(comboKey(ev('ArrowUp'))).toBe('up');
    expect(comboKey(ev('Enter'))).toBe('choose');
    expect(comboKey(ev('Escape'))).toBe('cancel');
    expect(comboKey(ev('a'))).toBeNull();
  });

  it('→ e ← só sem modificador: com eles, são do navegador (#451)', () => {
    expect(comboKey(ev('ArrowRight'))).toBe('right');
    expect(comboKey(ev('ArrowLeft'))).toBe('left');
    for (const mod of ['altKey', 'ctrlKey', 'metaKey', 'shiftKey']) {
      expect(comboKey(ev('ArrowLeft', { [mod]: true }))).toBeNull();
    }
  });

  it('compondo um acento (IME), nenhuma tecla é da lista', () => {
    expect(comboKey(ev('Enter', { isComposing: true }))).toBeNull();
    expect(comboKey(ev('ArrowDown', { isComposing: true }))).toBeNull();
  });
});

describe('a lista de uma busca', () => {
  const rows = (): Row[] => [row('h', true), row('a'), row('b'), row('h2', true), row('c')];

  it('marca a n-ésima escolhível (os títulos não contam), presa ao fim', () => {
    const list = new ComboList('x', () => undefined);
    expect(list.mark(rows())?.key).toBe('a');
    list.active.set(9);
    const marked = rows();
    expect(list.mark(marked)?.key).toBe('c');
    expect(marked.filter((r) => r.active).map((r) => r.key)).toEqual(['c']);
    expect(list.mark([])).toBeUndefined();
  });

  it('↑ e ↓ andam e param nas pontas', () => {
    const list = new ComboList('x', () => undefined);
    list.move(rows(), 1);
    list.move(rows(), 1);
    expect(list.mark(rows())?.key).toBe('c');
    list.move(rows(), 1);
    expect(list.mark(rows())?.key).toBe('c');
    list.move(rows(), -1);
    list.move(rows(), -1);
    list.move(rows(), -1);
    expect(list.mark(rows())?.key).toBe('a');
  });

  it('mudar a busca volta a marcar a primeira', () => {
    const list = new ComboList('x', () => undefined);
    list.move(rows(), 1);
    list.setQuery('mer');
    expect(list.query()).toBe('mer');
    expect(list.mark(rows())?.key).toBe('a');
  });

  it('o mouse marca a linha; um título não', () => {
    const list = new ComboList('x', () => undefined);
    const all = rows();
    list.point(all, all[4]);
    expect(list.mark(rows())?.key).toBe('c');
    list.point(all, all[0]);
    expect(list.mark(rows())?.key).toBe('c');
  });

  it('cada lista tem o seu id, e cada linha um id dentro dele', () => {
    const one = new ComboList('pick', () => undefined);
    const two = new ComboList('pick', () => undefined);
    expect(one.id).not.toBe(two.id);
    expect(one.rowId(row('a'))).toBe(`${one.id}-a`);
  });
});
