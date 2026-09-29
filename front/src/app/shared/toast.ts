import { Component, Injectable, inject, signal } from '@angular/core';

export interface ToastMessage {
  text: string;
  detail: string;
}

/** Aviso curto no rodape ("Regra corrigida · 4 transações atualizadas"), que some sozinho. */
@Injectable({ providedIn: 'root' })
export class ToastStore {
  readonly message = signal<ToastMessage | null>(null);
  private timer: ReturnType<typeof setTimeout> | undefined;

  show(text: string, detail = ''): void {
    clearTimeout(this.timer);
    this.message.set({ text, detail });
    this.timer = setTimeout(() => this.message.set(null), 3600);
  }
}

@Component({
  selector: 'app-toast',
  template: `
    @if (store.message(); as m) {
      <div class="toast" role="status">
        <strong>{{ m.text }}</strong>
        @if (m.detail) {
          <span>{{ m.detail }}</span>
        }
      </div>
    }
  `,
  styles: `
    .toast {
      position: fixed;
      left: 50%;
      bottom: 28px;
      transform: translateX(-50%);
      z-index: 60;
      background: var(--ink);
      color: var(--surface);
      border-radius: var(--radius);
      padding: 12px 18px;
      font-size: 14px;
      box-shadow: 0 10px 30px rgba(0, 0, 0, 0.2);
      display: flex;
      gap: 10px;
      align-items: baseline;
      max-width: 90vw;
    }
    strong {
      font-weight: 600;
    }
    span {
      color: #c9c6bd;
    }
  `,
})
export class ToastHost {
  protected readonly store = inject(ToastStore);
}
