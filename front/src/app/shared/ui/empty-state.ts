import { Component, input } from '@angular/core';

/**
 * Quando nao ha o que mostrar. `large` e um cartao com titulo serif, texto e acao
 * ("Ainda cedo para saber", "Tudo revisado."); `small` e uma linha dentro de uma lista
 * ("Nada encontrado com esses filtros."). O texto e a acao vem projetados
 * ([emptyActions] para os botoes).
 */
@Component({
  selector: 'app-empty-state',
  host: { '[class]': '"empty-" + size()' },
  template: `
    @if (title()) {
      <div class="title">{{ title() }}</div>
    }
    <div class="text"><ng-content /></div>
    <div class="actions"><ng-content select="[emptyActions]" /></div>
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      align-items: center;
      text-align: center;
    }
    :host(.empty-large) {
      background: var(--surface);
      border: 1px solid var(--line);
      border-radius: var(--radius);
      padding: 56px 32px;
      gap: 10px;
    }
    :host(.empty-small) {
      padding: 36px 20px;
      gap: 6px;
    }
    .title {
      font-family: var(--serif);
      font-size: var(--text-7xl);
      line-height: 1.15;
    }
    .text {
      font-size: var(--text-lg);
      color: var(--ink-soft);
      max-width: 460px;
      line-height: 1.55;
    }
    :host(.empty-small) .text {
      font-size: var(--text-md);
      color: var(--ink-muted);
    }
    .text:empty,
    .actions:empty {
      display: none;
    }
    .actions {
      margin-top: 10px;
      display: flex;
      gap: 10px;
      flex-wrap: wrap;
      justify-content: center;
    }
  `,
})
export class EmptyState {
  readonly title = input<string>('');
  readonly size = input<'large' | 'small'>('large');
}
