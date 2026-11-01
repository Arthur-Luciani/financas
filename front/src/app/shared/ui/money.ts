import { Component, booleanAttribute, computed, input } from '@angular/core';

import { formatMoney } from '../format';

/**
 * Um valor em reais, igual em toda tela: sem sinal por padrao ("9,90", o contexto diz se
 * e gasto), `signed` mostra "+" nas entradas e "−" nas saidas, `inflowSign` so o "+" das
 * entradas (listas de transacoes), `currency` poe o "R$". `tone="inflow"` pinta as
 * entradas de verde. `size` escolhe o tamanho: `big` e `mid` em serif para os totais.
 * Esconder valores (etapa 2) passa por aqui e por format.ts.
 */
@Component({
  selector: 'app-money',
  host: {
    '[class]': '"money-" + size()',
    '[class.money-inflow]': 'tone() === "inflow" && value() > 0',
    '[class.money-muted]': 'tone() === "muted"',
  },
  template: `{{ text() }}`,
  styles: `
    :host {
      white-space: nowrap;
      font-variant-numeric: tabular-nums;
    }
    :host(.money-inflow) {
      color: var(--ok);
    }
    :host(.money-muted) {
      color: var(--ink-muted);
    }
    :host(.money-big) {
      font-family: var(--serif);
      font-size: var(--text-9xl);
      line-height: 1;
      letter-spacing: -0.01em;
    }
    :host(.money-mid) {
      font-family: var(--serif);
      font-size: var(--text-8xl);
      line-height: 1;
    }
    :host(.money-value) {
      font-family: var(--serif);
      font-size: var(--text-6xl);
      line-height: 1;
    }
  `,
})
export class Money {
  readonly value = input.required<number>();
  readonly currency = input(false, { transform: booleanAttribute });
  readonly signed = input(false, { transform: booleanAttribute });
  readonly inflowSign = input(false, { transform: booleanAttribute });
  readonly tone = input<'plain' | 'inflow' | 'muted'>('plain');
  readonly size = input<'text' | 'value' | 'mid' | 'big'>('text');

  protected readonly text = computed(() => {
    const v = this.value();
    const sign = this.signed() ? (v < 0 ? '−' : v > 0 ? '+' : '') : this.inflowSign() && v > 0 ? '+' : '';
    return sign + (this.currency() ? 'R$ ' : '') + formatMoney(v);
  });
}
