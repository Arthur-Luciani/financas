import { ActivatedRouteSnapshot, Route, ViewTransitionInfo } from '@angular/router';

import { skipOnSameScreen } from './app.config';

/** Uma árvore raiz → tela, como o roteador entrega para a transição. */
function at(routeConfig: Route): ActivatedRouteSnapshot {
  return { firstChild: { firstChild: null, routeConfig } } as unknown as ActivatedRouteSnapshot;
}

describe('transição entre telas', () => {
  const month: Route = { path: 'mes' };
  const trends: Route = { path: 'tendencias' };

  function run(from: Route, to: Route): boolean {
    const skipTransition = vi.fn();
    skipOnSameScreen({ transition: { skipTransition }, from: at(from), to: at(to) } as unknown as ViewTransitionInfo);
    return skipTransition.mock.calls.length > 0;
  }

  it('na mesma tela (outro mês), não cruza: o conteúdo troca no lugar e o seletor desliza (#144)', () => {
    expect(run(month, month)).toBe(true);
  });

  it('de uma tela para outra, cruza', () => {
    expect(run(month, trends)).toBe(false);
  });
});
