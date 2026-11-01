import { Component, DestroyRef, ElementRef, inject, input, output } from '@angular/core';

/** O que um clique fora da lista faz: fecha e some com o clique (`swallow`), fecha e deixa o clique seguir (`pass`), nada (`none`). */
export type PopoverOutside = 'swallow' | 'pass' | 'none';

/**
 * A lista suspensa (#398): a caixa que abre junto de um campo ou botão (seletor de categoria, de favorecido, o menu
 * "+ Condição", a grade de meses). Tudo o que é igual em toda lista suspensa mora aqui: o fundo, a borda, o canto, a
 * sombra, a camada, a animação de abrir e fechar, o clique fora e o Esc com o foco dentro, que avisam quem abriu
 * (`closed`).
 *
 * A posição (embaixo do campo, à direita, cobrindo o corpo do painel) e o que vai dentro (a busca, as setas) ficam
 * com quem usa, por uma classe no `app-popover`. O `anchor` é o campo ou botão que abre a lista: o clique nele não
 * conta como fora (é ele quem fecha, se quiser).
 *
 * Com `swallow` (o padrão), o clique fora só fecha a lista: não aperta o que está embaixo, como um véu invisível.
 */
@Component({
  selector: 'app-popover',
  host: {
    class: 'popover',
    'animate.enter': 'anim-drop-in',
    'animate.leave': 'anim-drop-out',
    '(keydown.escape)': 'onEscape($event)',
  },
  template: `<ng-content />`,
  styles: `
    :host {
      position: absolute;
      z-index: var(--z-popover);
      display: flex;
      flex-direction: column;
      background: var(--field);
      border: 1px solid var(--line-control);
      border-radius: var(--radius);
      box-shadow: var(--shadow-pop);
    }
  `,
})
export class Popover {
  /** o campo ou botão que abre a lista */
  readonly anchor = input<HTMLElement | null>(null);
  /** o que o clique fora faz */
  readonly outside = input<PopoverOutside>('swallow');
  /** clique fora ou Esc com o foco dentro (o motivo vai junto): quem abriu decide fechar */
  readonly closed = output<'outside' | 'escape'>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  constructor() {
    if (typeof document === 'undefined') return;
    let swallow: ((e: Event) => void) | null = null;
    const forget = (): void => {
      if (swallow) document.removeEventListener('click', swallow, true);
      swallow = null;
    };
    const onPointerDown = (e: PointerEvent): void => {
      const mode = this.outside();
      const target = e.target as Node | null;
      if (mode === 'none' || !target || this.host.nativeElement.contains(target) || this.anchor()?.contains(target)) return;
      if (mode === 'swallow') {
        forget();
        swallow = (click: Event) => {
          click.preventDefault();
          click.stopPropagation();
          forget();
        };
        document.addEventListener('click', swallow, true);
        // o clique que não vier (arrastou para fora, o toque virou rolagem) não pode engolir o próximo
        const later = (): void => void setTimeout(forget);
        document.addEventListener('pointerup', later, { once: true, capture: true });
        document.addEventListener('pointercancel', later, { once: true, capture: true });
      }
      this.closed.emit('outside');
    };
    document.addEventListener('pointerdown', onPointerDown, true);
    inject(DestroyRef).onDestroy(() => {
      document.removeEventListener('pointerdown', onPointerDown, true);
      // o clique que fechou a lista ainda vai chegar: o engolir continua até ele (ou até o pointerup)
    });
  }

  /** Esc com o foco dentro da lista fecha só ela (não o painel nem o editor em volta). */
  protected onEscape(e: Event): void {
    if (e.defaultPrevented) return;
    e.preventDefault();
    e.stopPropagation();
    this.closed.emit('escape');
  }
}
