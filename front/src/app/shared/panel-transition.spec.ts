import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';

import { PanelTransition, panelTransition } from './panel-transition';

interface Fake {
  callback: () => void;
  finish: () => void;
  skipped: boolean;
}

/** A passagem do conteúdo quando o painel lateral abre ou fecha (#458). */
describe('panelTransition', () => {
  const doc = document as unknown as { startViewTransition?: unknown };
  let started: Fake[];
  let calls: string[];
  let media: Record<string, boolean>;

  const box = { width: 100, height: 20, top: 10, bottom: 30 } as DOMRect;

  /** `.content > .page > [card, barra flex > [a, b], painel]`, com caixas à vista (o jsdom não mede) */
  function pageWithContent(): { card: HTMLElement; bar: HTMLElement; flex: HTMLElement[]; panel: HTMLElement } {
    const content = document.createElement('main');
    content.className = 'content';
    const page = document.createElement('div');
    page.className = 'page';
    const card = document.createElement('div');
    const bar = document.createElement('div');
    bar.style.display = 'flex';
    const a = document.createElement('button');
    const b = document.createElement('button');
    bar.append(a, b);
    const panel = document.createElement('app-side-panel');
    page.append(card, bar, panel);
    content.append(page);
    document.body.append(content);
    for (const el of [card, bar, a, b, panel]) {
      el.getBoundingClientRect = () => box;
    }
    return { card, bar, flex: [a, b], panel };
  }

  const names = (...els: HTMLElement[]): string[] => els.map((el) => el.style.viewTransitionName);
  const settled = async (): Promise<void> => {
    await Promise.resolve();
    await Promise.resolve();
  };

  beforeEach(() => {
    started = [];
    calls = [];
    media = { '(min-width: 1100px)': true, '(prefers-reduced-motion: reduce)': false };
    window.matchMedia = ((query: string) => ({ matches: media[query] ?? false })) as unknown as typeof window.matchMedia;
    doc.startViewTransition = (callback: () => void) => {
      const fake: Fake = { callback, finish: () => undefined, skipped: false };
      const finished = new Promise<void>((resolve) => (fake.finish = resolve));
      started.push(fake);
      return { finished, ready: Promise.resolve(), updateCallbackDone: Promise.resolve(), skipTransition: () => (fake.skipped = true) };
    };
  });

  afterEach(() => {
    delete doc.startViewTransition;
    delete (window as { matchMedia?: unknown }).matchMedia;
    document.documentElement.removeAttribute('data-painel-vt');
    document.body.replaceChildren();
  });

  const update = (): void => void calls.push('update');
  const flush = (): void => void calls.push('flush');

  it('sem a API do navegador só aplica a mudança', () => {
    pageWithContent();
    delete doc.startViewTransition;
    expect(panelTransition('abre', update, flush)).toBeNull();
    expect(calls).toEqual(['update']);
    expect(document.documentElement.hasAttribute('data-painel-vt')).toBe(false);
  });

  it('quem pede menos movimento, a tela estreita e a página sem conteúdo recuado só aplicam a mudança', () => {
    pageWithContent();
    media['(prefers-reduced-motion: reduce)'] = true;
    panelTransition('abre', update, flush);
    media['(prefers-reduced-motion: reduce)'] = false;
    media['(min-width: 1100px)'] = false;
    panelTransition('abre', update, flush);
    media['(min-width: 1100px)'] = true;
    document.body.replaceChildren();
    panelTransition('abre', update, flush);
    expect(calls).toEqual(['update', 'update', 'update']);
    expect(started).toHaveLength(0);
  });

  it('a mudança e o desenho do Angular rodam dentro da transição, com a marca de quem abre ou fecha', () => {
    pageWithContent();
    panelTransition('fecha', update, flush);
    expect(calls).toEqual([]);
    expect(document.documentElement.getAttribute('data-painel-vt')).toBe('fecha');
    started[0].callback();
    expect(calls).toEqual(['update', 'flush']);
  });

  it('dá nome aos blocos e aos filhos de quem organiza em linha, e tira os nomes no fim', async () => {
    const { card, bar, flex } = pageWithContent();
    panelTransition('abre', update, flush);
    expect(names(card, bar, ...flex)).toEqual(Array(4).fill('match-element'));
    started[0].finish();
    await settled();
    expect(names(card, bar, ...flex)).toEqual(Array(4).fill(''));
    expect(document.documentElement.hasAttribute('data-painel-vt')).toBe(false);
  });

  it('o painel recebe o nome fixo dele, só o último painel, e o que chega durante a transição também', () => {
    const { panel } = pageWithContent();
    const other = document.createElement('app-side-panel');
    panel.after(other);
    other.getBoundingClientRect = () => box;
    panelTransition('fecha', update, flush);
    expect(names(panel, other)).toEqual(['', 'vt-painel']);

    // abrindo: o painel só existe depois da mudança
    document.body.replaceChildren();
    const { panel: later } = pageWithContent();
    later.remove();
    const run = panelTransition('abre', () => document.querySelector('.page')!.append(later), flush);
    expect(run).not.toBeNull();
    started[1].callback();
    expect(later.style.viewTransitionName).toBe('vt-painel');
  });

  it('o painel modal não é nomeado', () => {
    const { panel } = pageWithContent();
    panel.classList.add('modal');
    panelTransition('abre', update, flush);
    expect(panel.style.viewTransitionName).toBe('');
  });

  it('a transição que pula a outra limpa os nomes da anterior, e o fim da anterior não apaga os da nova', async () => {
    const { card, flex } = pageWithContent();
    panelTransition('abre', update, flush);
    panelTransition('fecha', update, flush);
    expect(names(card, ...flex)).toEqual(Array(3).fill('match-element'));
    started[0].finish();
    await settled();
    expect(names(card, ...flex)).toEqual(Array(3).fill('match-element'));
    expect(document.documentElement.getAttribute('data-painel-vt')).toBe('fecha');
    started[1].finish();
    await settled();
    expect(names(card, ...flex)).toEqual(Array(3).fill(''));
  });

  it('a varredura vai de nível em nível: com poucas vagas os blocos entram antes dos filhos', () => {
    const { card, bar, flex } = pageWithContent();
    const many = Array.from({ length: 90 }, () => {
      const el = document.createElement('div');
      el.getBoundingClientRect = () => box;
      return el;
    });
    card.parentElement!.prepend(...many);
    panelTransition('abre', update, flush);
    const named = many.filter((el) => el.style.viewTransitionName === 'match-element').length;
    expect(named).toBe(80);
    expect(names(card, bar, ...flex)).toEqual(Array(4).fill(''));
  });

  it('se o navegador não chama o callback, a mudança é aplicada depois de um tempo, sem a transição', () => {
    vi.useFakeTimers();
    try {
      pageWithContent();
      panelTransition('abre', update, flush);
      expect(calls).toEqual([]);
      vi.advanceTimersByTime(1000);
      expect(calls).toEqual(['update']);
      expect(started[0].skipped).toBe(true);
    } finally {
      vi.useRealTimers();
    }
  });

  it('o callback que vem a tempo cancela o tempo máximo', () => {
    vi.useFakeTimers();
    try {
      pageWithContent();
      panelTransition('abre', update, flush);
      started[0].callback();
      vi.advanceTimersByTime(5000);
      expect(calls).toEqual(['update', 'flush']);
    } finally {
      vi.useRealTimers();
    }
  });

  it('o que o painel já fez antes da transição aplicar não se repete: aplicar na hora roda a mudança uma vez só', () => {
    pageWithContent();
    const apply = panelTransition('abre', update, flush)!;
    apply();
    started[0].callback();
    expect(calls).toEqual(['update']);
    expect(started[0].skipped).toBe(true);
  });
});

describe('PanelTransition', () => {
  const doc = document as unknown as { startViewTransition?: unknown };
  let service: PanelTransition;
  let callbacks: (() => void)[];
  let calls: string[];

  beforeEach(() => {
    window.matchMedia = ((query: string) => ({ matches: query === '(min-width: 1100px)' })) as unknown as typeof window.matchMedia;
    callbacks = [];
    calls = [];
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
    service = TestBed.inject(PanelTransition);
  });

  afterEach(() => {
    delete doc.startViewTransition;
    delete (window as { matchMedia?: unknown }).matchMedia;
    document.documentElement.removeAttribute('data-painel-vt');
    document.body.replaceChildren();
  });

  const update = (name: string) => () => void calls.push(name);

  it('só passa pela transição quando o painel abre ou fecha de verdade', () => {
    service.change(true, true, update('troca'));
    service.change(false, true, update('programática'), false);
    expect(calls).toEqual(['troca', 'programática']);
    expect(callbacks).toHaveLength(0);
    service.change(false, true, update('abre'));
    expect(calls).toEqual(['troca', 'programática']);
    expect(callbacks).toHaveLength(1);
  });

  it('uma abertura que não é de quem clicou é aplicada na hora, sem a transição de padding do conteúdo', () => {
    let during: string | null = null;
    service.change(false, true, () => (during = document.documentElement.getAttribute('data-painel-vt')), false);
    expect(during).toBe('seco');
    expect(callbacks).toHaveLength(0);
  });

  it('settle aplica na hora a mudança que esperava o quadro, e o callback depois não a repete', () => {
    service.change(false, true, update('abre'));
    service.settle();
    expect(calls).toEqual(['abre']);
    callbacks[0]();
    expect(calls).toEqual(['abre']);
  });

  it('uma mudança nova aplica antes a que esperava, na ordem em que foram pedidas', () => {
    service.change(false, true, update('abre'));
    service.change(true, false, update('fecha'));
    expect(calls).toEqual(['abre']);
    callbacks[1]();
    expect(calls).toEqual(['abre', 'fecha']);
  });
});
