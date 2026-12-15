import { Component, ElementRef, computed, effect, inject, input, signal } from '@angular/core';

import { Router, RouterLink } from '@angular/router';

import { AccountStore } from '../ledger/account-store';
import { InsightsApi } from '../api/insights-api';
import { Recurring, RecurringItem } from '../api/types';
import { centsSum } from '../ledger/transactions';
import { OverviewStore } from '../shared/overview-store';
import { formatBrl, formatDayMonth, monthName } from '../shared/format';
import { afterEachStep, revealActive } from '../shared/list-panel';
import { MonthSwitcher } from '../shared/month-switcher';
import { UndoService } from '../shared/undo';
import { Viewport } from '../shared/viewport';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { PageHeader } from '../shared/ui/page-header';
import { EmptyState } from '../shared/ui/empty-state';
import { FilterChip } from '../shared/ui/filter-chip';
import { NoBankData } from '../shared/ui/no-bank-data';
import { Tag } from '../shared/ui/tag';
import { Tip } from '../shared/ui/tip';
import { Money } from '../shared/ui/money';
import { Skeleton } from '../shared/ui/skeleton';

/**
 * O que se repete todo mês (mensalidade, assinatura, aluguel), detectado sozinho (ADR-0007, R5),
 * e quanto do mês já está comprometido com isso. É uma visão à parte: não soma de novo no total do
 * mês. Dá para marcar "não é recorrente" (e restaurar).
 */
@Component({
  selector: 'app-recurring-page',
  imports: [RouterLink, MonthSwitcher, PageHeader, EmptyState, FilterChip, NoBankData, Tag, Tip, Money, Skeleton],
  templateUrl: './recurring-page.html',
  styleUrl: './recurring-page.css',
})
export class RecurringPage {
  private readonly api = inject(InsightsApi);
  /** o aviso, pelo caminho de toda tela (#476) */
  private readonly notices = inject(UndoService);
  protected readonly overview = inject(OverviewStore);
  protected readonly drawer = inject(TransactionDrawerStore);
  protected readonly accounts = inject(AccountStore);
  protected readonly phone = inject(Viewport).phone;
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly router = inject(Router);

  /** Parâmetro de rota `:period`; sem ele, o último mês com dado. */
  readonly period = input<string>();

  /** Parâmetro de consulta `?categoria=<id>`: só os recorrentes dessa categoria (a de topo inclui as subcategorias). */
  readonly categoria = input<string>();

  protected readonly data = signal<Recurring | null>(null);
  protected readonly showIgnored = signal(false);
  private readonly reloadTick = signal(0);

  protected readonly month = computed(() => this.period() ?? this.data()?.period ?? null);
  /** A categoria do `?categoria=`, ou nada. */
  protected readonly categoryId = computed(() => {
    const id = Number(this.categoria());
    return Number.isInteger(id) && id > 0 ? id : null;
  });
  /** Os recorrentes da lista: todos, ou os da categoria filtrada (ela mesma ou uma filha dela). */
  protected readonly items = computed(() => {
    const items = this.data()?.items ?? [];
    const id = this.categoryId();
    return id === null
      ? items
      : items.filter((i) => i.categoryId !== null && (i.categoryId === id || this.accounts.get(i.categoryId)?.parentId === id));
  });
  /** Quanto dos recorrentes saiu no mês de referência. */
  protected readonly paidInMonth = computed(() => centsSum((this.data()?.items ?? []).map((i) => i.paidAmount ?? 0)));
  protected readonly share = computed(() => {
    const d = this.data();
    return d && d.dailySpent > 0 ? Math.round((this.paidInMonth() / d.dailySpent) * 100) : 0;
  });

  /** A última ocorrência de cada recorrente, na ordem da lista: o ↑ e o ↓ do painel andam por ela. */
  protected readonly latestIds = computed(() =>
    this.items().flatMap((i) => (i.latestTransactionId === null ? [] : [i.latestTransactionId])),
  );

  protected readonly brl = formatBrl;
  protected readonly dayMonth = formatDayMonth;
  protected readonly monthName = monthName;

  constructor() {
    // ↑/↓ no painel: a lista rola o mínimo para o recorrente aberto continuar à vista
    afterEachStep(this.drawer.reveal, () => revealActive(this.host.nativeElement, '.row', this.drawer.revealDirection));
    effect((onCleanup) => {
      const month = this.period();
      this.reloadTick();
      this.overview.overview();
      if (!this.overview.loaded()) {
        return;
      }
      const sub = this.api.recurring(month).subscribe((d) => this.data.set(d));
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

  /** Os meses em que apareceu, para o leitor de tela ("outubro, novembro"); no celular os pontinhos vão embaixo. */
  protected presenceText(item: RecurringItem, months: readonly string[]): string {
    return (
      months
        .filter((m) => this.present(item, m))
        .map(monthName)
        .join(', ') || 'nenhum'
    );
  }

  /** O nome da última ocorrência, quando ela tem outro nome que o do grupo. */
  protected latestName(item: RecurringItem): string | null {
    const last = item.occurrences.at(-1);
    return last && last.name !== item.name ? last.name : null;
  }

  /** Abre a última ocorrência no painel, com a lista: ↑ e ↓ passam para a do recorrente de cima ou de baixo. */
  protected openLatest(item: RecurringItem): void {
    if (item.latestTransactionId !== null) {
      this.drawer.open(item.latestTransactionId, this.latestIds());
    }
  }

  /** Tira o filtro de categoria e fica no mês. */
  protected clearCategory(): void {
    void this.router.navigate([], { queryParams: { categoria: null }, queryParamsHandling: 'merge' });
  }

  protected ignore(item: RecurringItem): void {
    this.api.dismissRecurring(item.groupKey).subscribe(() => {
      this.notices.offer(`${item.name} não é recorrente`, 'Não aparece mais aqui. Dá para restaurar abaixo.', null);
      this.reloadTick.update((n) => n + 1);
    });
  }

  protected restore(item: RecurringItem): void {
    this.api.restoreRecurring(item.groupKey).subscribe(() => this.reloadTick.update((n) => n + 1));
  }
}
