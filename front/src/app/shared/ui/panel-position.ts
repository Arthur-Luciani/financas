import { Component, input, output } from '@angular/core';

/**
 * A posição no topo do painel lateral, "2 de 5", com os botões ↑ e ↓ (#476): o painel da transação e o de O que o
 * Cofre aprendeu mostram onde o item aberto está na lista de onde veio. As teclas (↑, ↓) ficam com a tela, pela regra
 * de `shared/list-panel.ts`; aqui são os botões, que fazem o mesmo. `index` começa em 0.
 */
@Component({
  selector: 'app-panel-position',
  host: { class: 'panel-position' },
  template: `
    <span class="position" aria-live="polite">{{ index() + 1 }} de {{ total() }}</span>
    <button
      type="button"
      class="step"
      (click)="step.emit(-1)"
      [disabled]="index() === 0"
      [attr.aria-label]="previousLabel()"
      [title]="previousLabel() + ' (↑)'"
    >
      ↑
    </button>
    <button
      type="button"
      class="step"
      (click)="step.emit(1)"
      [disabled]="index() === total() - 1"
      [attr.aria-label]="nextLabel()"
      [title]="nextLabel() + ' (↓)'"
    >
      ↓
    </button>
  `,
  styles: `
    :host {
      display: inline-flex;
      align-items: flex-start;
      gap: 10px;
      flex: none;
    }
    .position {
      font-size: var(--text-sm);
      color: var(--ink-muted);
      white-space: nowrap;
    }
    .step {
      border: 1px solid var(--line-strong);
      background: transparent;
      border-radius: var(--radius);
      font-size: var(--text-md);
      line-height: 1;
      color: var(--ink-muted);
      cursor: pointer;
      padding: 3px 7px;
      margin-top: -3px;
    }
    .step:hover:not(:disabled) {
      color: var(--ink);
      background: var(--bg);
    }
    .step:disabled {
      opacity: 0.4;
      cursor: default;
    }
  `,
})
export class PanelPosition {
  /** a posição do item aberto, a partir de 0 */
  readonly index = input.required<number>();
  /** quantos itens a lista tem */
  readonly total = input.required<number>();
  /** o nome do botão ↑ para leitor de tela ("Transação anterior") */
  readonly previousLabel = input('Anterior');
  /** o nome do botão ↓ ("Próxima transação") */
  readonly nextLabel = input('Próximo');
  /** -1 para o de cima, 1 para o de baixo */
  readonly step = output<-1 | 1>();
}
