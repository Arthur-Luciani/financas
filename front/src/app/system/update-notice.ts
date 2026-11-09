import { Component, inject } from '@angular/core';

import { UpdateStore } from '../shared/update-store';

/**
 * A linha da atualização no pé da barra lateral (I3): "v1.3.0 disponível · Ver", "Atualizando…"
 * ou a falha. Sem versão nova, nada (o token ausente ou recusado só aparece na seção Versão do Sistema).
 */
@Component({
  selector: 'app-update-notice',
  template: `
    @if (store.running()) {
      <button class="notice running" (click)="store.open()">Atualizando o Cofre…</button>
    } @else if (store.available(); as version) {
      <button class="notice" (click)="store.open()">
        <span>v{{ version }} disponível</span><span class="see">· Ver</span>
      </button>
    } @else if (store.failed()) {
      <button class="notice failed" (click)="store.open()">A atualização falhou · Ver</button>
    }
  `,
  styles: `
    .notice {
      width: 100%;
      display: flex;
      gap: 6px;
      align-items: baseline;
      padding: 8px 10px;
      border: 1px solid var(--accent-line);
      border-radius: var(--radius);
      background: var(--surface);
      color: var(--ink);
      font-size: var(--text-sm);
      text-align: left;
      cursor: pointer;
      transition: border-color var(--dur-fast) var(--ease);
    }

    .notice:hover {
      border-color: var(--accent);
    }

    .see {
      color: var(--accent);
      font-weight: 600;
    }

    .running {
      color: var(--ink-muted);
    }

    .failed {
      border-color: var(--line-control);
    }
  `,
})
export class UpdateNotice {
  protected readonly store = inject(UpdateStore);
}
