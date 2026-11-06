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
  const root = document.documentElement;
  let started: Fake[];
  let calls: string[];
  let media: Record<string, boolean>;

  const BASE = { left: 0, top: 10, width: 100, height: 20, bottom: 30 };

  /** A caixa de `el` antes da mudança e, com a marca da previsão, depois dela (o jsdom não mede nada). */
  function place(el: HTMLElement, before: Partial<typeof BASE> = {}, after: Partial<typeof BASE> = before): HTMLElement {
    el.getBoundingClientRect = () => ({ ...BASE, ...(root.hasAttribute('data-painel-prever') ? after : before) }) as DOMRect;
    return el;
  }

  const element = (tag = 'div', style = ''): HTMLElement => {
    const el = document.createElement(tag);
    el.style.cssText = style;
    return place(el);
  };

  /**
   * `.content > .page > [cartão, barra flex > [a, b], painel]`: o cartão encolhe, `b` passa para a linha de baixo, `a` fica
   * e a barra, que não se desenha, ganha altura.
   */
  function pageWithContent(): { card: HTMLElement; bar: HTMLElement; a: HTMLElement; b: HTMLElement; panel: HTMLElement } {
    const content = document.createElement('main');
    content.className = 'content';
    const page = document.createElement('div');
    page.className = 'page';
    const card = place(element('div', 'background-color: white'), {}, { width: 60 });
    const bar = place(element('div', 'display: flex'), {}, { height: 45 });
    const a = element('button');
    const b = place(element('button'), { left: 50 }, { left: 0, top: 35 });
    bar.append(a, b);
    const panel = element('app-side-panel');
    page.append(card, bar, panel);
    content.append(page);
    document.body.append(content);
    return { card, bar, a, b, panel };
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
    root.removeAttribute('data-painel-vt');
    root.removeAttribute('data-painel-prever');
    document.body.replaceChildren();
  });

  const update = (): void => void calls.push('update');
  const flush = (): void => void calls.push('flush');

  it('sem a API do navegador só aplica a mudança', () => {
    pageWithContent();
    delete doc.startViewTransition;
    expect(panelTransition('abre', update, flush)).toBeNull();
    expect(calls).toEqual(['update']);
    expect(root.hasAttribute('data-painel-vt')).toBe(false);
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
    expect(root.getAttribute('data-painel-vt')).toBe('fecha');
    started[0].callback();
    expect(calls).toEqual(['update', 'flush']);
  });

  it('só dá nome ao que muda de lugar ou de tamanho: o cartão que encolhe e o botão que muda de linha', async () => {
    const { card, bar, a, b } = pageWithContent();
    panelTransition('abre', update, flush);
    expect(names(card, b)).toEqual(['match-element', 'match-element']);
    // a barra não se desenha e `a` não se mexeu: sem nome
    expect(names(bar, a)).toEqual(['', '']);
    started[0].finish();
    await settled();
    expect(names(card, b)).toEqual(['', '']);
    expect(root.hasAttribute('data-painel-vt')).toBe(false);
  });

  it('a medição de depois usa a marca da previsão e a tira em seguida', () => {
    const { card } = pageWithContent();
    const seen: boolean[] = [];
    const measure = card.getBoundingClientRect.bind(card);
    card.getBoundingClientRect = () => {
      seen.push(root.hasAttribute('data-painel-prever'));
      return measure();
    };
    panelTransition('abre', update, flush);
    expect(seen).toEqual([false, true]);
    expect(root.hasAttribute('data-painel-prever')).toBe(false);
  });

  it('quem se desenha e tem filho que muda de tamanho anda como peça única, sem nome nos filhos', () => {
    const { card } = pageWithContent();
    card.style.display = 'flex';
    const child = place(element('span'), {}, { width: 40 });
    card.append(child);
    panelTransition('abre', update, flush);
    expect(names(card, child)).toEqual(['match-element', '']);
  });

  it('quem se desenha e tem só filhos que mudam de lugar ganha nome e os filhos também', () => {
    const { card } = pageWithContent();
    card.style.display = 'flex';
    const child = place(element('span'), { left: 30 }, { left: 0 });
    card.append(child);
    place(card, {}, { height: 40 });
    panelTransition('abre', update, flush);
    expect(names(card, child)).toEqual(['match-element', 'match-element']);
  });

  it('não desce em quem tem filho sobreposto (a lupa dentro da busca)', () => {
    const { bar, b } = pageWithContent();
    const glass = element('svg', 'position: absolute');
    bar.append(glass);
    panelTransition('abre', update, flush);
    // a barra não se desenha, mas tem filho sobreposto: nem `b` ganha nome, a barra anda como peça única
    expect(names(bar, b)).toEqual(['match-element', '']);
  });

  it('a lista e a linha dela andam como peça só: os filhos não ganham nome', () => {
    const { card } = pageWithContent();
    card.className = 'list';
    card.style.display = 'flex';
    const row = place(element('div'), {}, { width: 40 });
    card.append(row);
    panelTransition('abre', update, flush);
    expect(names(card, row)).toEqual(['match-element', '']);
  });

  it('o painel recebe o nome fixo dele, só o último painel, e o que chega durante a transição também', () => {
    const { panel } = pageWithContent();
    const other = place(element('app-side-panel'));
    panel.after(other);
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
    const { card, b } = pageWithContent();
    panelTransition('abre', update, flush);
    panelTransition('fecha', update, flush);
    expect(names(card, b)).toEqual(['match-element', 'match-element']);
    started[0].finish();
    await settled();
    expect(names(card, b)).toEqual(['match-element', 'match-element']);
    expect(root.getAttribute('data-painel-vt')).toBe('fecha');
    started[1].finish();
    await settled();
    expect(names(card, b)).toEqual(['', '']);
  });

  it('o número de nomes tem limite, e a varredura também', () => {
    const { card } = pageWithContent();
    const many = Array.from({ length: 300 }, () => place(element('div'), {}, { width: 50 }));
    card.parentElement!.prepend(...many);
    panelTransition('abre', update, flush);
    expect(many.filter((el) => el.style.viewTransitionName === 'match-element')).toHaveLength(40);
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
