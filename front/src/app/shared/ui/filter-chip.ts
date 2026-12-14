import { Component, input, output } from '@angular/core';

/**
 * O filtro que veio de um link, com o × que o tira: "Favorecido: Padaria ×", "Pendentes no banco ×". O texto é o
 * conteúdo; `hint` é a nota ao lado ("todas as datas"); o × emite `cleared` e tem o `clearLabel` para o leitor de tela.
 * O × tem 44 px de alvo no toque, sem crescer o chip.
 */
@Component({
  selector: 'app-filter-chip',
  template: `
    <span class="chip">
      <span class="chip-text"><ng-content /></span>
      <button type="button" class="chip-clear" [attr.aria-label]="clearLabel()" (click)="cleared.emit()">×</button>
    </span>
    @if (hint()) {
      <span class="muted">{{ hint() }}</span>
    }
  `,
  styles: `
    :host {
      display: flex;
      align-items: center;
      gap: 10px;
      flex-wrap: wrap;
    }
    .chip {
      display: inline-flex;
      align-items: center;
      gap: 6px;
      max-width: 100%;
      padding: 4px 6px 4px 12px;
      border: 1px solid var(--line-control);
      border-radius: var(--radius-pill);
      background: var(--surface);
    }
    .chip-text {
      min-width: 0;
      overflow-wrap: anywhere;
    }
    .chip-clear {
      position: relative;
      border: 0;
      background: none;
      color: inherit;
      font-size: var(--text-xl);
      line-height: 1;
      padding: 2px 6px;
      cursor: pointer;
    }
    /* o alvo de 44 px no toque, por cima do chip */
    .chip-clear::after {
      content: '';
      position: absolute;
      inset: 50% auto auto 50%;
      width: 44px;
      height: 44px;
      transform: translate(-50%, -50%);
    }
  `,
})
export class FilterChip {
  /** O nome do ×, para quem não vê ("Tirar o filtro de favorecido"). */
  readonly clearLabel = input.required<string>();
  /** A nota ao lado do chip ("todas as datas"); vazia, nada. */
  readonly hint = input('');
  readonly cleared = output<void>();
}
