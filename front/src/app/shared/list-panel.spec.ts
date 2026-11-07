import { arrowKey, neighbor, panelKey, positionOf } from './list-panel';

/** Dispara a tecla num alvo e devolve o evento (o `target` só existe depois do dispatch). */
function press(target: EventTarget, key: string, init: KeyboardEventInit = {}): KeyboardEvent {
  let seen: KeyboardEvent | null = null;
  const listen = (e: Event): void => {
    seen = e as KeyboardEvent;
  };
  document.addEventListener('keydown', listen);
  target.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init }));
  document.removeEventListener('keydown', listen);
  return seen!;
}

describe('o teclado da lista com painel', () => {
  let panel: HTMLElement;
  let list: HTMLElement;

  beforeEach(() => {
    panel = document.createElement('aside');
    panel.innerHTML =
      '<button class="in-panel">Salvar</button><input class="field" /><select class="choice"></select><textarea></textarea>';
    list = document.createElement('div');
    list.innerHTML = '<button class="row">Linha</button>';
    document.body.append(panel, list);
  });

  afterEach(() => {
    panel.remove();
    list.remove();
    document.querySelectorAll('[aria-modal]').forEach((d) => d.remove());
  });

  it('↑ e ↓ com o foco solto na página ou no painel trocam de item', () => {
    expect(panelKey(press(document, 'ArrowDown'), panel)).toBe('next');
    expect(panelKey(press(document.body, 'ArrowUp'), panel)).toBe('previous');
    expect(panelKey(press(panel.querySelector('.in-panel')!, 'ArrowDown'), panel)).toBe('next');
  });

  it('digitando num campo, as setas são do campo', () => {
    for (const field of ['.field', '.choice', 'textarea']) {
      expect(panelKey(press(panel.querySelector(field)!, 'ArrowDown'), panel)).toBeNull();
    }
  });

  it('com modificador (Ctrl, Alt, Meta, Shift), as setas são do navegador', () => {
    for (const mod of ['ctrlKey', 'altKey', 'metaKey', 'shiftKey']) {
      expect(panelKey(press(document, 'ArrowDown', { [mod]: true }), panel)).toBeNull();
    }
  });

  it('com o foco num controle fora do painel (a lista, um filtro), as setas seguem com ele', () => {
    expect(panelKey(press(list.querySelector('.row')!, 'ArrowDown'), panel)).toBeNull();
  });

  it('com uma lista suspensa ou um menu aberto no painel, as setas são dela', () => {
    const pop = document.createElement('div');
    pop.className = 'popover';
    panel.append(pop);
    expect(panelKey(press(document, 'ArrowDown'), panel)).toBeNull();
    expect(panelKey(press(panel.querySelector('.in-panel')!, 'ArrowUp'), panel)).toBeNull();
  });

  it('com um diálogo aberto, nenhuma tecla é do painel', () => {
    const dialog = document.createElement('div');
    dialog.setAttribute('aria-modal', 'true');
    document.body.append(dialog);
    expect(panelKey(press(document, 'ArrowDown'), panel)).toBeNull();
    expect(panelKey(press(document, 'Escape'), panel)).toBeNull();
  });

  it('Esc fecha, inclusive de dentro de um campo do painel', () => {
    expect(panelKey(press(document, 'Escape'), panel)).toBe('close');
    expect(panelKey(press(panel.querySelector('.field')!, 'Escape'), panel)).toBe('close');
  });

  it('a tecla que alguém já tratou (preventDefault) não vale de novo', () => {
    const handled = new KeyboardEvent('keydown', { key: 'Escape', cancelable: true });
    handled.preventDefault();
    expect(panelKey(handled, panel)).toBeNull();
  });

  it('as outras teclas não são do painel', () => {
    expect(panelKey(press(document, 'Enter'), panel)).toBeNull();
    expect(panelKey(press(document, 'a'), panel)).toBeNull();
  });
});

describe('as setas de uma lista', () => {
  it('lê a seta sem modificador', () => {
    expect(arrowKey(new KeyboardEvent('keydown', { key: 'ArrowUp' }))).toBe('up');
    expect(arrowKey(new KeyboardEvent('keydown', { key: 'ArrowDown' }))).toBe('down');
    expect(arrowKey(new KeyboardEvent('keydown', { key: 'ArrowLeft' }))).toBe('left');
    expect(arrowKey(new KeyboardEvent('keydown', { key: 'ArrowRight' }))).toBe('right');
    expect(arrowKey(new KeyboardEvent('keydown', { key: 'ArrowRight', shiftKey: true }))).toBeNull();
    expect(arrowKey(new KeyboardEvent('keydown', { key: 'Enter' }))).toBeNull();
  });
});

describe('andar pela lista', () => {
  it('a posição do aberto, "n de m"; fora da lista, nenhuma', () => {
    expect(positionOf(['a', 'b', 'c'], 'b')).toEqual({ index: 1, total: 3 });
    expect(positionOf(['a', 'b'], 'x')).toBeNull();
    expect(positionOf([], null)).toBeNull();
  });

  it('o vizinho de cima ou de baixo; nas pontas, nenhum', () => {
    expect(neighbor(['a', 'b', 'c'], 'b', 1)).toBe('c');
    expect(neighbor(['a', 'b', 'c'], 'b', -1)).toBe('a');
    expect(neighbor(['a', 'b', 'c'], 'c', 1)).toBeUndefined();
    expect(neighbor(['a', 'b', 'c'], 'a', -1)).toBeUndefined();
    expect(neighbor(['a', 'b'], 'x', 1)).toBeUndefined();
  });
});
