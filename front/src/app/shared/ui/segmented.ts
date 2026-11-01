import { Component, input, model } from '@angular/core';

export interface SegmentOption<T extends string = string> {
  id: T;
  label: string;
}

/**
 * Duas ou mais opcoes lado a lado, uma ligada. `soft` troca a visao (Mes: "Dia a dia | Com
 * extraordinarios", o seletor de mes usa o mesmo visual); `solid` e uma escolha que muda o
 * que sera salvo (sidebar: "So esta | Regra").
 */
@Component({
  selector: 'app-segmented',
  host: { '[class]': '"seg-" + variant()', role: 'group' },
  template: `
    @for (o of options(); track o.id) {
      <button type="button" [class.on]="value() === o.id" [attr.aria-pressed]="value() === o.id" (click)="value.set(o.id)">
        {{ o.label }}
      </button>
    }
  `,
  styles: `
    :host {
      display: flex;
    }
    button {
      font: inherit;
      font-weight: 600;
      cursor: pointer;
      white-space: nowrap;
      transition:
        background-color var(--dur) var(--ease),
        color var(--dur) var(--ease),
        box-shadow var(--dur) var(--ease);
    }

    :host(.seg-soft) {
      gap: 4px;
      background: var(--track);
      padding: 3px;
      border-radius: var(--radius);
    }
    :host(.seg-soft) button {
      border: 0;
      border-radius: var(--radius);
      padding: 6px 11px;
      font-size: var(--text-sm);
      background: transparent;
      color: var(--ink-soft);
    }
    :host(.seg-soft) button:hover {
      color: var(--ink);
    }
    :host(.seg-soft) button.on {
      background: var(--surface);
      color: var(--ink);
      box-shadow: 0 1px 3px rgba(36, 28, 25, 0.1);
    }

    :host(.seg-solid) {
      height: 34px;
      border: 1px solid var(--line-input);
      border-radius: var(--radius);
      overflow: hidden;
    }
    :host(.seg-solid) button {
      flex: 1;
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      padding: 0 8px;
      border: 0;
      background: var(--field);
      font-size: var(--text-md);
      color: var(--ink-soft);
    }
    :host(.seg-solid) button + button {
      border-left: 1px solid var(--line-input);
    }
    :host(.seg-solid) button:hover:not(.on) {
      background: var(--surface-sunk);
      color: var(--ink);
    }
    :host(.seg-solid) button.on {
      background: var(--ink);
      color: #fff;
    }
  `,
})
export class Segmented<T extends string = string> {
  readonly options = input.required<readonly SegmentOption<T>[]>();
  readonly value = model.required<T>();
  readonly variant = input<'soft' | 'solid'>('soft');
}
