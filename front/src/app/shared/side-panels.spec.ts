import { TestBed } from '@angular/core/testing';

import { PanelOwner, SidePanels } from './side-panels';

/** Um dono de painel de teste: guarda se está à vista e se tem alteração não salva. */
function owner(name: string): PanelOwner & { name: string; shown: string | null; dirty: boolean } {
  const o = {
    name,
    shown: null as string | null,
    dirty: false,
    hide: () => {
      o.shown = null;
    },
    unsaved: () => o.dirty,
  };
  return o;
}

/** O serviço comum dos painéis laterais (#476): um por vez, o foco de volta e a troca que espera salvar. */
describe('SidePanels', () => {
  let panels: SidePanels;

  beforeEach(() => {
    panels = TestBed.inject(SidePanels);
  });

  afterEach(() => document.body.replaceChildren());

  it('abre o painel de um dono', () => {
    const a = owner('a');
    panels.open(a, () => (a.shown = 'x'));
    expect(a.shown).toBe('x');
    expect(panels.current()).toBe(a);
  });

  it('abrir o de outro dono fecha o primeiro: um painel por vez', () => {
    const a = owner('a');
    const b = owner('b');
    panels.open(a, () => (a.shown = 'x'));
    panels.open(b, () => (b.shown = 'y'));
    expect(a.shown).toBeNull();
    expect(b.shown).toBe('y');
    expect(panels.current()).toBe(b);
  });

  it('com alteração não salva, a abertura espera; seguir a faz, ficar desiste', () => {
    const a = owner('a');
    const b = owner('b');
    panels.open(a, () => (a.shown = 'x'));
    a.dirty = true;

    panels.open(b, () => (b.shown = 'y'));
    expect(b.shown).toBeNull();
    expect(a.shown).toBe('x');
    expect(panels.waiting()).toBe(true);

    panels.stay();
    expect(panels.waiting()).toBe(false);
    expect(a.shown).toBe('x');

    panels.open(b, () => (b.shown = 'y'));
    panels.proceed();
    expect(panels.waiting()).toBe(false);
    expect(a.shown).toBeNull();
    expect(b.shown).toBe('y');
  });

  it('o mesmo dono trocando de item também espera; mostrar o mesmo item não', () => {
    const a = owner('a');
    panels.open(a, () => (a.shown = 'x'));
    a.dirty = true;
    panels.open(a, () => (a.shown = 'x'), { sameItem: true });
    expect(panels.waiting()).toBe(false);
    panels.open(a, () => (a.shown = 'z'));
    expect(panels.waiting()).toBe(true);
    expect(a.shown).toBe('x');
    panels.proceed();
    expect(a.shown).toBe('z');
  });

  it('fechar desiste da abertura que esperava', () => {
    const a = owner('a');
    const b = owner('b');
    panels.open(a, () => (a.shown = 'x'));
    a.dirty = true;
    panels.open(b, () => (b.shown = 'y'));
    panels.close();
    expect(panels.waiting()).toBe(false);
    expect(a.shown).toBeNull();
    expect(panels.current()).toBeNull();
    panels.proceed();
    expect(b.shown).toBeNull();
  });

  it('fechar devolve o foco a quem abriu o primeiro painel, mesmo depois de trocar de dono', () => {
    const origin = document.createElement('button');
    document.body.append(origin);
    origin.focus();
    const a = owner('a');
    const b = owner('b');
    panels.open(a, () => (a.shown = 'x'));
    const other = document.createElement('button');
    document.body.append(other);
    other.focus();
    panels.open(b, () => (b.shown = 'y'));
    panels.close(b);
    expect(document.activeElement).toBe(origin);
  });

  it('o close de um dono não fecha o painel de outro', () => {
    const a = owner('a');
    const b = owner('b');
    panels.open(a, () => (a.shown = 'x'));
    panels.close(b);
    expect(a.shown).toBe('x');
    expect(panels.current()).toBe(a);
  });

  it('esquecer o dono (a página dele saiu) libera o painel sem esconder nem mexer no foco', () => {
    const origin = document.createElement('button');
    document.body.append(origin);
    origin.focus();
    const a = owner('a');
    panels.open(a, () => (a.shown = 'x'));
    const elsewhere = document.createElement('input');
    document.body.append(elsewhere);
    elsewhere.focus();
    panels.forget(a);
    expect(panels.current()).toBeNull();
    expect(a.shown).toBe('x');
    expect(document.activeElement).toBe(elsewhere);
    // e abrir depois não pergunta nada por ele
    a.dirty = true;
    const b = owner('b');
    panels.open(b, () => (b.shown = 'y'));
    expect(b.shown).toBe('y');
    expect(a.shown).toBe('x');
  });
});

/** A abertura e o fechamento passam pela View Transition (#458): a mudança chega no quadro dela. */
describe('SidePanels com a transição do painel', () => {
  const doc = document as unknown as { startViewTransition?: unknown };
  let callbacks: (() => void)[];
  let panels: SidePanels;

  beforeEach(() => {
    window.matchMedia = ((query: string) => ({ matches: query === '(min-width: 1100px)' })) as unknown as typeof window.matchMedia;
    callbacks = [];
    doc.startViewTransition = (callback: () => void) => {
      callbacks.push(callback);
      return {
        finished: new Promise(() => undefined),
        ready: Promise.resolve(),
        updateCallbackDone: Promise.resolve(),
        skipTransition: () => undefined,
      };
    };
    const content = document.createElement('main');
    content.className = 'content';
    document.body.append(content);
    panels = TestBed.inject(SidePanels);
  });

  afterEach(() => {
    delete doc.startViewTransition;
    delete (window as { matchMedia?: unknown }).matchMedia;
    document.documentElement.removeAttribute('data-painel-vt');
    document.body.replaceChildren();
  });

  it('trocar de dono com um painel aberto é na hora, sem outra transição', () => {
    const a = owner('a');
    const b = owner('b');
    panels.open(a, () => (a.shown = 'x'));
    expect(a.shown).toBeNull();
    callbacks[0]();
    panels.open(b, () => (b.shown = 'y'));
    expect(callbacks).toHaveLength(1);
    expect(a.shown).toBeNull();
    expect(b.shown).toBe('y');
  });

  it('a abertura sem animação (a que não é de quem clicou) não passa pela transição', () => {
    const a = owner('a');
    panels.open(a, () => (a.shown = 'x'), { animate: false });
    expect(a.shown).toBe('x');
    expect(callbacks).toHaveLength(0);
  });

  it('fechar logo depois de abrir encontra o painel aberto e o fecha no quadro seguinte', () => {
    const a = owner('a');
    panels.open(a, () => (a.shown = 'x'));
    panels.close();
    expect(a.shown).toBe('x');
    callbacks[1]();
    expect(a.shown).toBeNull();
    expect(panels.current()).toBeNull();
  });
});
