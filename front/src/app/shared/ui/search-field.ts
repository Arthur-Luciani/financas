import { Component, input, model } from '@angular/core';

/** Campo de busca das listas, com lupa e um × para limpar. */
@Component({
  selector: 'app-search-field',
  template: `
    <svg class="glass" viewBox="0 0 16 16" aria-hidden="true">
      <circle cx="7" cy="7" r="4.5" />
      <path d="M10.4 10.4 14 14" />
    </svg>
    <input
      type="search"
      [placeholder]="placeholder()"
      [attr.aria-label]="placeholder()"
      [value]="value()"
      (input)="value.set($any($event.target).value)"
      (keydown.escape)="value() && clear($event)"
    />
    @if (value()) {
      <button type="button" class="clear" aria-label="Limpar busca" (click)="value.set('')">×</button>
    }
  `,
  styles: `
    :host {
      position: relative;
      display: flex;
      align-items: center;
      min-width: 220px;
    }
    input {
      width: 100%;
      border: 1px solid var(--line-control);
      border-radius: var(--radius);
      background: var(--surface);
      padding: 11px 34px 11px 38px;
      font: inherit;
      font-size: var(--text-md);
      color: var(--ink);
      outline: none;
      transition: border-color var(--dur-fast) var(--ease);
    }
    input:focus {
      border-color: var(--ink-muted);
    }
    input::-webkit-search-cancel-button {
      display: none;
    }
    .glass {
      position: absolute;
      left: 14px;
      width: 15px;
      height: 15px;
      fill: none;
      stroke: var(--ink-muted);
      stroke-width: 1.6;
      stroke-linecap: round;
      pointer-events: none;
    }
    .clear {
      position: absolute;
      right: 6px;
      border: 0;
      background: transparent;
      color: var(--ink-muted);
      font-size: var(--text-2xl);
      line-height: 1;
      padding: 4px 8px;
      cursor: pointer;
      border-radius: var(--radius);
    }
    .clear:hover {
      color: var(--ink);
      background: var(--track);
    }
  `,
})
export class SearchField {
  readonly placeholder = input('Buscar');
  readonly value = model('');

  protected clear(e: Event): void {
    // o primeiro Esc limpa a busca; o segundo segue para a tela (ex.: fechar algo)
    e.stopPropagation();
    this.value.set('');
  }
}
