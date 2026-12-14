import { watchStandalone } from './standalone';

/** Um documento cujo `matchMedia` responde o que o teste mandar. */
function fakeDocument(matches: boolean) {
  const listeners: ((e: MediaQueryListEvent) => void)[] = [];
  const query = {
    matches,
    addEventListener: (_: string, l: (e: MediaQueryListEvent) => void) => listeners.push(l),
    removeEventListener: vi.fn(),
  };
  const html = document.implementation.createHTMLDocument('x').documentElement;
  const doc = { documentElement: html, defaultView: { matchMedia: vi.fn(() => query) } } as unknown as Document;
  return { doc, html, change: (on: boolean) => listeners.forEach((l) => l({ matches: on } as MediaQueryListEvent)), query };
}

describe('watchStandalone', () => {
  it('aberto como app instalado, marca data-standalone no <html>', () => {
    const { doc, html } = fakeDocument(true);
    watchStandalone(doc);
    expect(html.hasAttribute('data-standalone')).toBe(true);
  });

  it('no navegador, não marca; e acompanha a troca de modo', () => {
    const { doc, html, change } = fakeDocument(false);
    watchStandalone(doc);
    expect(html.hasAttribute('data-standalone')).toBe(false);

    change(true);
    expect(html.hasAttribute('data-standalone')).toBe(true);
    change(false);
    expect(html.hasAttribute('data-standalone')).toBe(false);
  });

  it('a função devolvida para de ouvir', () => {
    const { doc, query } = fakeDocument(false);
    watchStandalone(doc)();
    expect(query.removeEventListener).toHaveBeenCalled();
  });
});
