import { panelTransition } from './panel-transition';

type Fake = { callback: () => void; finish: () => void; skipped: boolean };

/** A passagem do conteúdo quando o painel lateral abre ou fecha (#458). */
describe('panelTransition', () => {
  const doc = document as unknown as { startViewTransition?: unknown };
  let started: Fake[];
  let calls: string[];
  let media: Record<string, boolean>;

  /** `.content > .page > [bloco, bloco.flex > [a, b]]`, com caixas à vista (o jsdom não mede) */
  function pageWithContent(): { blocks: HTMLElement[]; flex: HTMLElement[] } {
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
      el.getBoundingClientRect = () => ({ width: 100, height: 20, top: 10, bottom: 30 }) as DOMRect;
    }
    return { blocks: [card, bar, panel], flex: [a, b] };
  }

  beforeEach(() => {
    started = [];
    calls = [];
    media = { '(min-width: 1100px)': true, '(prefers-reduced-motion: reduce)': false };
    window.matchMedia = ((query: string) => ({ matches: media[query] ?? false })) as unknown as typeof window.matchMedia;
    doc.startViewTransition = (callback: () => void) => {
      const fake: Fake = { callback, finish: () => undefined, skipped: false };
      const finished = new Promise<void>((resolve) => (fake.finish = resolve));
      started.push(fake);
      return { finished, ready: Promise.resolve(), updateCallbackDone: Promise.resolve() };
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
    panelTransition('abre', update, flush);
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

  it('dá nome aos blocos e aos filhos de quem organiza em linha, menos ao painel, e tira os nomes no fim', async () => {
    const { blocks, flex } = pageWithContent();
    panelTransition('abre', update, flush);
    const [card, bar, panel] = blocks;
    expect([card, bar, ...flex].map((el) => el.style.viewTransitionName)).toEqual(Array(4).fill('match-element'));
    expect(panel.style.viewTransitionName).toBe('');
    started[0].finish();
    await Promise.resolve();
    await Promise.resolve();
    expect([card, bar, ...flex].map((el) => el.style.viewTransitionName)).toEqual(Array(4).fill(''));
    expect(document.documentElement.hasAttribute('data-painel-vt')).toBe(false);
  });

  it('uma transição que pulou a outra não apaga a marca da que está viva', async () => {
    pageWithContent();
    panelTransition('abre', update, flush);
    panelTransition('fecha', update, flush);
    started[0].finish();
    await Promise.resolve();
    await Promise.resolve();
    expect(document.documentElement.getAttribute('data-painel-vt')).toBe('fecha');
  });
});
