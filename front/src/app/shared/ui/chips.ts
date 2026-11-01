import { Component, input, model } from '@angular/core';

/** Uma opcao do filtro, com contagem opcional ("Juntar? 2"). */
export interface ChipOption<T extends string = string> {
  id: T;
  label: string;
  count?: number;
}

/**
 * Filtro em botoes ("Todas · Gastos · Sem categoria"): um ligado por vez. Mesmo tamanho e
 * cor em Transacoes, O que o Cofre aprendeu e onde mais houver filtro.
 */
@Component({
  selector: 'app-chips',
  template: `
    @for (o of options(); track o.id) {
      <button type="button" [class.on]="value() === o.id" [attr.aria-pressed]="value() === o.id" (click)="value.set(o.id)">
        {{ o.label }}
        @if (o.count) {
          <span class="count">{{ o.count }}</span>
        }
      </button>
    }
  `,
  styles: `
    :host {
      display: flex;
      gap: 6px;
      flex-wrap: wrap;
    }
    button {
      display: flex;
      align-items: center;
      gap: 6px;
      border: 1px solid var(--line-control);
      border-radius: var(--radius);
      padding: 6px 12px;
      font: inherit;
      font-size: var(--text-sm);
      font-weight: 500;
      white-space: nowrap;
      cursor: pointer;
      background: var(--surface);
      color: var(--ink-body);
      transition:
        background-color var(--dur-fast) var(--ease),
        border-color var(--dur-fast) var(--ease),
        color var(--dur-fast) var(--ease);
    }
    button:hover:not(.on) {
      border-color: var(--line-input);
      color: var(--ink);
    }
    button.on {
      background: var(--ink);
      border-color: var(--ink);
      color: #fff;
    }
    .count {
      font-size: var(--text-2xs);
      background: var(--warn-bg);
      color: var(--warn-ink);
      border-radius: var(--radius-lg);
      padding: 0 6px;
    }
  `,
})
export class Chips<T extends string = string> {
  readonly options = input.required<readonly ChipOption<T>[]>();
  readonly value = model.required<T>();
}
