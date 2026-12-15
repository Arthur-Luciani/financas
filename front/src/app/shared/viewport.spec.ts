import { TestBed } from '@angular/core/testing';

import { PHONE_QUERY, Viewport } from './viewport';

/** O corte do celular, lido num lugar só (#627). */
describe('viewport', () => {
  afterEach(() => vi.unstubAllGlobals());

  function stub(matches: boolean): EventTarget & { matches: boolean } {
    const query = Object.assign(new EventTarget(), { matches });
    vi.stubGlobal(
      'matchMedia',
      vi.fn(() => query),
    );
    return query;
  }

  it('com o matchMedia falso, é o computador', () => {
    stub(false);

    expect(TestBed.inject(Viewport).phone()).toBe(false);
    expect(window.matchMedia).toHaveBeenCalledWith(PHONE_QUERY);
  });

  it('abaixo de 760px, é o celular; e acompanha a mudança da janela', () => {
    const query = stub(true);
    const viewport = TestBed.inject(Viewport);
    expect(viewport.phone()).toBe(true);

    query.dispatchEvent(Object.assign(new Event('change'), { matches: false }));
    expect(viewport.phone()).toBe(false);
  });

  it('sem matchMedia (o teste), é o computador', () => {
    vi.stubGlobal('matchMedia', undefined);

    expect(TestBed.inject(Viewport).phone()).toBe(false);
  });

  it('o corte é o de 760px', () => {
    expect(PHONE_QUERY).toBe('(max-width: 760px)');
  });
});
