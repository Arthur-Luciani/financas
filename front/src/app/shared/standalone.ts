/**
 * Marca `data-standalone` no `<html>` quando o Cofre está aberto como app instalado (`display-mode:
 * standalone`; ADR-0023, item 1), e desmarca se o modo mudar. O CSS de `styles/standalone.css` vale
 * sob a marca. Devolve a função que para de ouvir.
 */
export function watchStandalone(doc: Document): () => void {
  const view = doc.defaultView;
  if (!view?.matchMedia) {
    return () => undefined;
  }
  const query = view.matchMedia('(display-mode: standalone)');
  const apply = (on: boolean): void => {
    if (on) {
      doc.documentElement.dataset['standalone'] = '';
    } else {
      delete doc.documentElement.dataset['standalone'];
    }
  };
  apply(query.matches);
  const listener = (e: MediaQueryListEvent): void => apply(e.matches);
  query.addEventListener('change', listener);
  return () => query.removeEventListener('change', listener);
}
