import { Component, computed, effect, inject, input, signal } from '@angular/core';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { ToastStore } from '../shared/toast';
import { ImportDialogStore } from '../statement/import-dialog';
import { TransactionDrawerStore } from '../transaction/transaction-drawer';
import { RecurringApi, RecurringItem, RecurringOverview } from './recurring-api';
import { PageHeader } from '../shared/ui/page-header';
import { EmptyState } from '../shared/ui/empty-state';
import { Tag } from '../shared/ui/tag';
import { Money } from '../shared/ui/money';
import { Skeleton } from '../shared/ui/skeleton';

/**
 * O que se repete todo mes (mensalidade, assinatura, aluguel), detectado sozinho, e
 * quanto do mes ja esta comprometido com isso. E uma visao a parte: nao soma de novo no
 * total do mes. Da para marcar "nao e recorrente" (e restaurar).
 */
@Component({
  selector: 'app-recurring-page',
  imports: [MonthSwitcher, PageHeader, EmptyState, Tag, Money, Skeleton],
  templateUrl: './recurring-page.html',
  styleUrl: './recurring-page.css',
})
export class RecurringPage {
  private readonly api = inject(RecurringApi);
  private readonly toast = inject(ToastStore);
  protected readonly overview = inject(OverviewStore);
  protected readonly categories = inject(CategoryStore);
  protected readonly drawer = inject(TransactionDrawerStore);
  protected readonly importDialog = inject(ImportDialogStore);

  /** Parametro de rota `:period`; sem ele, o ultimo mes importado. */
  readonly period = input<string>();

  protected readonly data = signal<RecurringOverview | null>(null);
  protected readonly showIgnored = signal(false);
  private readonly reloadTick = signal(0);

  protected readonly month = computed(() => this.period() ?? this.overview.overview()?.latest ?? null);
  /** Quanto dos recorrentes saiu no mes de referencia. */
  protected readonly paidInMonth = computed(() =>
    (this.data()?.items ?? []).reduce((sum, i) => sum + (i.paidAmount ?? 0), 0),
  );
  protected readonly share = computed(() => {
    const d = this.data();
    return d && d.dailySpent > 0 ? Math.round((this.paidInMonth() / d.dailySpent) * 100) : 0;
  });

  protected readonly brl = formatBrl;
  protected readonly dayMonth = formatDayMonth;
  protected readonly monthName = monthName;
  /** o nome do grupo (regra, apelido ou extrato), nao o nome dado a uma ocorrencia */
  protected readonly payee = (i: RecurringItem) => i.name;

  constructor() {
    this.categories.ensureLoaded();
    effect((onCleanup) => {
      const month = this.month();
      this.reloadTick();
      this.overview.overview();
      if (!this.overview.loaded()) {
        return;
      }
      const sub = this.api.get(month).subscribe((d) => this.data.set(d));
      onCleanup(() => sub.unsubscribe());
    });
  }

  /** Letra do mes para os pontinhos de presenca ("a", "s"...). */
  protected initial(period: string): string {
    return monthName(period).charAt(0);
  }

  protected present(item: RecurringItem, period: string): boolean {
    return item.months.includes(period);
  }

  protected categoryLabel(item: RecurringItem): string {
    return item.latest.categoryId === null ? 'Sem categoria' : this.categories.label(item.latest.categoryId);
  }

  protected ignore(item: RecurringItem): void {
    this.api.ignore(item.groupKey).subscribe(() => {
      this.toast.show(`${item.name} não é recorrente`, 'Não aparece mais aqui. Dá para restaurar abaixo.');
      this.reloadTick.update((n) => n + 1);
    });
  }

  protected restore(item: RecurringItem): void {
    this.api.restore(item.groupKey).subscribe(() => this.reloadTick.update((n) => n + 1));
  }
}
