import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, Route, ViewTransitionInfo } from '@angular/router';

import { skipOnSameScreen } from './app.config';
import { fakeViewport } from './shared/viewport.testing';

/** Uma árvore raiz → tela, como o roteador entrega para a transição. */
function at(routeConfig: Route, path = routeConfig.path ?? ''): ActivatedRouteSnapshot {
  const root = { url: [] } as unknown as ActivatedRouteSnapshot;
  const screen = { firstChild: null, routeConfig, url: [{ path }] } as unknown as ActivatedRouteSnapshot;
  Object.assign(root, { firstChild: screen, pathFromRoot: [root] });
  Object.assign(screen, { pathFromRoot: [root, screen] });
  return root;
}

describe('transição entre telas', () => {
  const month: Route = { path: 'mes' };
  const trends: Route = { path: 'tendencias' };
  const review: Route = { path: 'revisar' };
  const explore: Route = { path: 'explorar' };

  let finish: () => void;

  function run(from: Route, to: Route, phone = false): { skipped: boolean; mark: string | null } {
    const viewport = fakeViewport(phone);
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({ providers: [viewport.provider] });
    const skipTransition = vi.fn();
    const finished = new Promise<void>((resolve) => (finish = resolve));
    TestBed.runInInjectionContext(() =>
      skipOnSameScreen({ transition: { skipTransition, finished }, from: at(from), to: at(to) } as unknown as ViewTransitionInfo),
    );
    return { skipped: skipTransition.mock.calls.length > 0, mark: document.documentElement.getAttribute('data-aba-vt') };
  }

  afterEach(() => document.documentElement.removeAttribute('data-aba-vt'));

  it('na mesma tela (outro mês), não cruza: o conteúdo troca no lugar e o seletor desliza (#144)', () => {
    expect(run(month, month).skipped).toBe(true);
    expect(run(month, month, true)).toEqual({ skipped: true, mark: null });
  });

  it('de uma tela para outra, cruza', () => {
    expect(run(month, trends)).toEqual({ skipped: false, mark: null });
  });

  it('no computador, entre as telas das abas, cruza como sempre', () => {
    expect(run(month, review)).toEqual({ skipped: false, mark: null });
  });

  it('no celular, entre abas, marca o sentido na ordem delas (#643) e tira a marca no fim', async () => {
    expect(run(month, review, true)).toEqual({ skipped: false, mark: 'direita' });
    finish();
    await Promise.resolve();
    await Promise.resolve();
    expect(document.documentElement.hasAttribute('data-aba-vt')).toBe(false);
    expect(run(explore, month, true).mark).toBe('esquerda');
  });

  it('uma troca que começa antes do fim do deslizar das abas não herda a marca: cruza', () => {
    expect(run(month, explore, true).mark).toBe('direita');
    expect(run(explore, trends, true)).toEqual({ skipped: false, mark: null });
    expect(run(month, review, true).mark).toBe('direita');
    expect(run(month, month, true)).toEqual({ skipped: true, mark: null });
  });

  it('no celular, fora das abas, cruza', () => {
    expect(run(explore, trends, true)).toEqual({ skipped: false, mark: null });
  });
});
