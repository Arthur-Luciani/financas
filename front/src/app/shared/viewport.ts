import { DestroyRef, Injectable, Signal, inject, signal } from '@angular/core';

/** O corte do celular: abaixo de 760 px, o Cofre é o app de celular (ADR-0023, item 5). */
export const PHONE_QUERY = '(max-width: 760px)';

/**
 * A largura da janela, lida num lugar só (#627): `phone` diz se o Cofre está no celular. A casca, o seletor de meses,
 * o painel da transação e os diálogos leem este sinal, não a consulta. Sem `matchMedia` (testes), é o computador.
 */
@Injectable({ providedIn: 'root' })
export class Viewport {
  private readonly matches = signal(false);
  readonly phone: Signal<boolean> = this.matches.asReadonly();

  constructor() {
    if (typeof window === 'undefined' || typeof window.matchMedia !== 'function') {
      return;
    }
    const query = window.matchMedia(PHONE_QUERY);
    this.matches.set(query.matches);
    const onChange = (e: MediaQueryListEvent): void => this.matches.set(e.matches);
    // um `matchMedia` de teste pode não ter os ouvintes
    query.addEventListener?.('change', onChange);
    inject(DestroyRef).onDestroy(() => query.removeEventListener?.('change', onChange));
  }
}
