import {
  Component,
  DestroyRef,
  ElementRef,
  Injector,
  afterNextRender,
  booleanAttribute,
  inject,
  input,
  numberAttribute,
  output,
  viewChild,
} from '@angular/core';

import { BackCloses } from '../back-closes';

let nextId = 0;

/**
 * O diálogo (ADR-0027, item 2): o véu, a caixa com o cabeçalho (título e ×; no celular, "‹" e tela cheia), o corpo
 * que rola e os botões marcados com `dialogFoot`, parados no pé. Tudo o que é igual em todo diálogo mora aqui: a animação (o véu
 * esmaece, a caixa surge), a camada (acima do painel lateral), o `aria-modal` (a página de baixo para de rolar,
 * #393), o foco ao abrir, o Tab preso dentro e o Esc e o clique no véu, que avisam quem abriu (`closed`).
 *
 * Quem usa decide o conteúdo, o que salvar (Ctrl+Enter, se houver) e se o foco volta sozinho ao fechar
 * (`restoreFocus`; o diálogo de regra devolve ao painel, pelo store). No celular, o voltar do Android também avisa
 * (`closed`), como o ‹ (`BackCloses`).
 */
@Component({
  selector: 'app-dialog',
  host: {
    class: 'dialog-veil',
    role: 'presentation',
    '[class.full]': 'phone()',
    'animate.enter': 'anim-fade-in',
    'animate.leave': 'anim-fade-out',
    '(click)': 'onVeil($event)',
    '(document:keydown)': 'onKeydown($event)',
  },
  template: `
    <div
      #box
      class="dialog"
      [class.phone]="phone()"
      [style.width.px]="phone() ? null : width()"
      role="dialog"
      aria-modal="true"
      [attr.aria-labelledby]="titleId()"
      tabindex="-1"
      animate.enter="anim-pop-in"
    >
      <header class="dialog-head">
        @if (phone()) {
          <button class="back" type="button" aria-label="Voltar" (click)="closed.emit()">‹</button>
        }
        <h2 [id]="titleId()">{{ heading() }}</h2>
        @if (!phone()) {
          <button class="close" type="button" aria-label="Fechar" (click)="closed.emit()">×</button>
        }
      </header>
      <div class="dialog-body"><ng-content /></div>
      <footer class="dialog-foot"><ng-content select="[dialogFoot]" /></footer>
    </div>
  `,
  styles: `
    :host {
      position: fixed;
      inset: 0;
      z-index: var(--z-dialog);
      display: flex;
      align-items: center;
      justify-content: center;
      padding: 16px;
      background: var(--veil-strong);
    }
    :host(.full) {
      padding: 0;
    }
    .dialog {
      max-width: 100%;
      max-height: 100%;
      display: flex;
      flex-direction: column;
      background: var(--surface);
      border-radius: var(--radius-dialog);
      box-shadow: var(--shadow-dialog);
      overflow: hidden;
      outline: none;
    }
    .dialog.phone {
      width: 100%;
      height: 100%;
      border-radius: 0;
    }
    .dialog-head {
      flex: none;
      display: flex;
      align-items: center;
      gap: 8px;
      padding: 16px 20px 12px;
      border-bottom: 1px solid var(--line-strong);
    }
    .dialog-head h2 {
      flex: 1;
      margin: 0;
      font-family: var(--serif);
      font-size: var(--text-3xl);
      font-weight: 400;
    }
    .close,
    .back {
      border: 0;
      background: transparent;
      font-size: var(--text-4xl);
      line-height: 1;
      color: var(--ink-muted);
      cursor: pointer;
    }
    .close:hover,
    .back:hover {
      color: var(--ink);
    }
    .phone .back {
      min-width: 44px;
      min-height: 44px;
      font-size: var(--text-6xl);
    }
    .dialog-body {
      flex: 1;
      min-height: 0;
      overflow-y: auto;
      padding: 12px 20px 8px;
      display: flex;
      flex-direction: column;
      gap: 12px;
    }
    /* o pé: os botões (cada um com dialogFoot) à direita, parados enquanto o corpo rola; no celular, nas pontas e com 44px */
    .dialog-foot {
      flex: none;
      display: flex;
      align-items: center;
      justify-content: flex-end;
      gap: 12px;
      padding: 12px 20px;
      border-top: 1px solid var(--line-strong);
      background: var(--surface);
    }
    .dialog-foot:empty {
      display: none;
    }
    .phone .dialog-foot {
      justify-content: space-between;
      padding-bottom: max(12px, env(safe-area-inset-bottom));
    }
    .phone .dialog-foot ::ng-deep [dialogFoot] {
      min-height: 44px;
      padding-inline: 16px;
    }
  `,
})
export class Dialog {
  /** o título do cabeçalho */
  readonly heading = input.required<string>();
  /** a largura no computador, em px */
  readonly width = input(480, { transform: numberAttribute });
  /** no celular: tela cheia, "‹" no lugar do × */
  readonly phone = input(false, { transform: booleanAttribute });
  /** devolve o foco ao que o tinha quando abriu? */
  readonly restoreFocus = input(true, { transform: booleanAttribute });
  /** o id do título (aria-labelledby) */
  readonly titleId = input(`dialog-title-${nextId++}`);
  /** Esc, clique no véu, × ou ‹: quem abriu decide fechar */
  readonly closed = output<void>();

  private readonly box = viewChild.required<ElementRef<HTMLElement>>('box');

  constructor() {
    const before = typeof document !== 'undefined' && document.activeElement instanceof HTMLElement ? document.activeElement : null;
    afterNextRender(() => {
      // o conteúdo que já pôs o foco num campo fica com ele
      if (!this.box().nativeElement.contains(document.activeElement)) this.box().nativeElement.focus();
    });
    // no celular, o voltar do Android é o ‹: quem abriu decide fechar; fechado por outro caminho, a entrada sai.
    // Se quem abriu não fechou (o diálogo de regra salvando), o diálogo continua e o voltar seguinte vale de novo.
    const back = inject(BackCloses);
    const injector = inject(Injector);
    let release: () => void = () => undefined;
    const arm = (): void => {
      release = back.push(() => {
        this.closed.emit();
        // fechado, o diálogo some antes de renderizar de novo, e isto não roda
        afterNextRender(arm, { injector });
      });
    };
    arm();
    inject(DestroyRef).onDestroy(() => {
      release();
      if (this.restoreFocus() && before?.isConnected) before.focus();
    });
  }

  /** Só o clique no véu fecha, não o que começa no diálogo. */
  protected onVeil(event: MouseEvent): void {
    if (event.target === event.currentTarget) this.closed.emit();
  }

  /** Esc fecha (quando o conteúdo não tratou antes); Tab fica dentro do diálogo. */
  protected onKeydown(event: KeyboardEvent): void {
    if (event.defaultPrevented) return;
    if (event.key === 'Escape') {
      event.preventDefault();
      this.closed.emit();
    } else if (event.key === 'Tab') {
      this.keepFocus(event);
    }
  }

  private keepFocus(event: KeyboardEvent): void {
    const root = this.box().nativeElement;
    const items = [...root.querySelectorAll<HTMLElement>('button, input, select, textarea, [tabindex]:not([tabindex="-1"])')].filter(
      (el) => !(el as HTMLButtonElement).disabled && el.offsetParent !== null,
    );
    if (items.length === 0) return;
    const first = items[0];
    const last = items[items.length - 1];
    const active = document.activeElement;
    if (!root.contains(active)) {
      event.preventDefault();
      (event.shiftKey ? last : first).focus();
    } else if (event.shiftKey && (active === first || active === root)) {
      event.preventDefault();
      last.focus();
    } else if (!event.shiftKey && active === last) {
      event.preventDefault();
      first.focus();
    }
  }
}
