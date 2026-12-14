import { Component, Injectable, inject, signal } from '@angular/core';

/** Botao opcional do aviso ("Desfazer"). */
export interface ToastAction {
  label: string;
  run: () => void;
}

export interface ToastMessage {
  text: string;
  detail: string;
  action?: ToastAction;
}

/**
 * Aviso curto no rodape ("Regra corrigida · 4 transações atualizadas"), que some sozinho.
 * Com acao (ex.: "Desfazer"), fica mais tempo na tela.
 */
@Injectable({ providedIn: 'root' })
export class ToastStore {
  readonly message = signal<ToastMessage | null>(null);
  private timer: ReturnType<typeof setTimeout> | undefined;

  show(text: string, detail = '', action?: ToastAction): void {
    clearTimeout(this.timer);
    this.message.set({ text, detail, action });
    this.timer = setTimeout(() => this.message.set(null), action ? 8000 : 3600);
  }

  /** Roda a acao do aviso e o fecha. */
  act(): void {
    const action = this.message()?.action;
    clearTimeout(this.timer);
    this.message.set(null);
    action?.run();
  }
}

@Component({
  selector: 'app-toast',
  template: `
    @if (store.message(); as m) {
      <div class="toast" role="status" animate.enter="anim-rise-in" animate.leave="anim-rise-out">
        <strong>{{ m.text }}</strong>
        @if (m.detail) {
          <span>{{ m.detail }}</span>
        }
        @if (m.action; as a) {
          <button (click)="store.act()">{{ a.label }}</button>
        }
      </div>
    }
  `,
  styles: `
    .toast {
      position: fixed;
      left: 50%;
      /* no celular, acima das abas (a casca dá o --tabs-space) e da margem segura de baixo */
      bottom: calc(28px + var(--tabs-space, 0px) + env(safe-area-inset-bottom, 0px));
      translate: -50% 0;
      z-index: var(--z-toast);
      background: var(--ink);
      color: var(--on-dark);
      border-radius: var(--radius);
      padding: 12px 18px;
      font-size: var(--text-md);
      box-shadow: var(--shadow-dark);
      display: flex;
      /* estreito (o celular), o detalhe e o botão descem em vez de espremer o texto em colunas */
      flex-wrap: wrap;
      gap: 4px 10px;
      align-items: baseline;
      max-width: 90vw;
      width: max-content;
    }
    strong {
      font-weight: 600;
    }
    span {
      color: var(--on-dark-muted);
    }
    button {
      margin-left: 6px;
      border: 0;
      background: transparent;
      color: var(--on-dark-accent);
      font: inherit;
      font-weight: 600;
      cursor: pointer;
      padding: 0;
      white-space: nowrap;
    }
    button:hover {
      text-decoration: underline;
    }
  `,
})
export class ToastHost {
  protected readonly store = inject(ToastStore);
}
