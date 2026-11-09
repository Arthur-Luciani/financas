import { cardKey, editKey } from './keys';

function key(key: string, init: KeyboardEventInit = {}, target: EventTarget = document.body): KeyboardEvent {
  let seen: KeyboardEvent | null = null;
  const listen = (e: Event): void => {
    seen = e as KeyboardEvent;
  };
  document.addEventListener('keydown', listen);
  target.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init }));
  document.removeEventListener('keydown', listen);
  return seen!;
}

describe('editKey (diálogo e editor de regra)', () => {
  it('Esc cancela', () => {
    expect(editKey(key('Escape'))).toBe('cancel');
  });

  it('Ctrl+Enter e ⌘+Enter salvam; Enter sozinho não', () => {
    expect(editKey(key('Enter', { ctrlKey: true }))).toBe('save');
    expect(editKey(key('Enter', { metaKey: true }))).toBe('save');
    expect(editKey(key('Enter'))).toBeNull();
  });

  it('as outras teclas não são dele', () => {
    expect(editKey(key('a'))).toBeNull();
    expect(editKey(key('ArrowDown'))).toBeNull();
  });
});

describe('cardKey (o cartão da Revisar)', () => {
  let field: HTMLInputElement;

  beforeEach(() => {
    field = document.createElement('input');
    document.body.append(field);
  });

  afterEach(() => field.remove());

  it('devolve a tecla em minúscula; Esc é dismiss e Enter, accept', () => {
    expect(cardKey(key('E'))).toBe('e');
    expect(cardKey(key('/'))).toBe('/');
    expect(cardKey(key('Escape'))).toBe('dismiss');
    expect(cardKey(key('Enter'))).toBe('accept');
    // as teclas Cancel e Confirm existem e não são o Esc nem o Enter
    expect(cardKey(key('Cancel'))).toBe('cancel');
    expect(cardKey(key('Confirm'))).toBe('confirm');
  });

  it('com Ctrl, ⌘ ou Alt a tecla é do navegador', () => {
    expect(cardKey(key('r', { ctrlKey: true }))).toBeNull();
    expect(cardKey(key('r', { metaKey: true }))).toBeNull();
    expect(cardKey(key('r', { altKey: true }))).toBeNull();
  });

  it('digitando num campo, a tecla é do campo', () => {
    expect(cardKey(key('e', {}, field))).toBeNull();
    expect(cardKey(key('Escape', {}, field))).toBeNull();
  });
});
