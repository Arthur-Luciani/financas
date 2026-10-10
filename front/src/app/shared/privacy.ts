import { Component, Injectable, booleanAttribute, computed, inject, input, signal } from '@angular/core';

const STORAGE_KEY = 'cofre.valores-escondidos';

function readStored(): boolean {
  try {
    return localStorage.getItem(STORAGE_KEY) === '1';
  } catch {
    return false;
  }
}

/** Os valores estao escondidos? Lido por format.ts: toda formatacao de dinheiro passa por aqui. */
export const valuesHidden = signal(readStored());

/** A classe no <html> deixa o CSS desfocar o que nao passa pela formatacao (campos de valor). */
function applyClass(hidden: boolean): void {
  document.documentElement.classList.toggle('values-hidden', hidden);
}
applyClass(valuesHidden());

/**
 * Esconder valores: troca todo valor em reais por "••••" (telas, sidebar, avisos, textos
 * do historico e o registro de origem). Percentuais e barras continuam: mostram proporcao,
 * nao quanto. A escolha fica guardada neste navegador.
 */
@Injectable({ providedIn: 'root' })
export class PrivacyStore {
  readonly hidden = valuesHidden.asReadonly();

  toggle(): void {
    const next = !valuesHidden();
    valuesHidden.set(next);
    applyClass(next);
    try {
      localStorage.setItem(STORAGE_KEY, next ? '1' : '0');
    } catch {
      // sem armazenamento (janela privada): vale so ate recarregar
    }
  }
}

/** O botao de olho que esconde e mostra os valores (menu lateral e Revisar). */
@Component({
  selector: 'app-privacy-toggle',
  host: { '[class.with-label]': 'withLabel()' },
  template: `
    <button type="button" [attr.aria-pressed]="store.hidden()" [title]="label()" [attr.aria-label]="label()" (click)="store.toggle()">
      <svg viewBox="0 0 20 20" aria-hidden="true">
        <path d="M1.5 10S4.5 4 10 4s8.5 6 8.5 6-3 6-8.5 6S1.5 10 1.5 10Z" />
        <circle cx="10" cy="10" r="2.6" />
        @if (store.hidden()) {
          <path class="slash" d="M3 17 17 3" />
        }
      </svg>
      @if (withLabel()) {
        <span>{{ label() }}</span>
      }
    </button>
  `,
  styles: `
    :host {
      display: inline-flex;
    }
    button {
      display: flex;
      align-items: center;
      gap: 8px;
      border: 0;
      background: transparent;
      color: var(--ink-muted);
      font: inherit;
      font-size: var(--text-sm);
      cursor: pointer;
      padding: 5px;
      border-radius: var(--radius);
      transition:
        background-color var(--dur-fast) var(--ease),
        color var(--dur-fast) var(--ease);
    }
    button:hover {
      background: var(--track);
      color: var(--ink);
    }
    button[aria-pressed='true'] {
      color: var(--accent);
    }
    svg {
      width: 18px;
      height: 18px;
      fill: none;
      stroke: currentColor;
      stroke-width: 1.5;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
  `,
})
export class PrivacyToggle {
  protected readonly store = inject(PrivacyStore);
  readonly withLabel = input(false, { transform: booleanAttribute });
  protected readonly label = computed(() => (this.store.hidden() ? 'Mostrar valores' : 'Esconder valores'));
}
