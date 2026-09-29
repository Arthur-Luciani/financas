import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { formatBrl, formatDayMonth, formatMoney, formatPeriod, lastClosedPeriod, shiftPeriod } from '../shared/format';
import { KIND_LABELS, Transaction, TransactionApi } from './transaction-api';

/**
 * Passo 3: o mes. Nesta fatia ainda nao ha categorias, entao mostra os totais e a lista
 * de transacoes; a visao por categoria entra junto com a fila de revisao.
 */
@Component({
  selector: 'app-month-page',
  imports: [RouterLink],
  templateUrl: './month-page.html',
  styleUrl: './month-page.css',
})
export class MonthPage {
  private readonly api = inject(TransactionApi);

  /** Parametro de rota `:period` ("2026-08"); sem ele, o ultimo mes fechado. */
  readonly period = input<string>();

  protected readonly current = computed(() => this.period() ?? lastClosedPeriod());
  protected readonly transactions = signal<Transaction[]>([]);
  protected readonly loading = signal(true);

  /**
   * Gasto = saidas menos estornos (Pix devolvido). Entradas = o resto do que entrou
   * (salario, rendimento, Pix recebido).
   */
  protected readonly spent = computed(() => {
    const txs = this.transactions();
    const out = txs.filter((t) => t.amount < 0).reduce((sum, t) => sum - t.amount, 0);
    const refunds = txs.filter((t) => t.kind === 'PIX_RETURNED').reduce((sum, t) => sum + t.amount, 0);
    return out - refunds;
  });
  protected readonly income = computed(() =>
    this.transactions()
      .filter((t) => t.amount > 0 && t.kind !== 'PIX_RETURNED')
      .reduce((sum, t) => sum + t.amount, 0),
  );

  protected readonly label = computed(() => formatPeriod(this.current()));
  protected readonly previous = computed(() => shiftPeriod(this.current(), -1));
  protected readonly next = computed(() => shiftPeriod(this.current(), 1));

  protected readonly kindLabels = KIND_LABELS;
  protected readonly brl = formatBrl;
  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly periodLabel = formatPeriod;

  constructor() {
    effect((onCleanup) => {
      const period = this.current();
      this.loading.set(true);
      const sub = this.api.listByPeriod(period).subscribe((txs) => {
        this.transactions.set(txs);
        this.loading.set(false);
      });
      onCleanup(() => sub.unsubscribe());
    });
  }
}
