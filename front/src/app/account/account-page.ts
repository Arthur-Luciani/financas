import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { InsightsApi } from '../api/insights-api';
import { AccountActivity, NetWorth } from '../api/types';
import { statusTone } from '../connection/connections';
import { accountTypeLabel, inClassSign } from '../ledger/accounts';
import { OverviewStore } from '../overview/overview-store';
import { capitalize, formatDateTime, formatDayMonth, formatPeriod, monthName } from '../shared/format';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { BalanceChart } from './balance-chart';

/**
 * Tela Conta (ADR-0011, item 4, sobre o Livro): o patrimônio (ativos − passivos) e, para a conta
 * escolhida, o saldo calculado pelos lançamentos (efetivado e com pendentes), a conferência com o
 * banco (a última âncora), o estado da conexão, a curva dia a dia e o livro mês a mês. É o
 * estoque; o Mês é o fluxo ("sobrou no mês").
 */
@Component({
  selector: 'app-account-page',
  imports: [RouterLink, PageHeader, EmptyState, Money, Skeleton, Tag, BalanceChart],
  templateUrl: './account-page.html',
  styleUrl: './account-page.css',
})
export class AccountPage {
  private readonly api = inject(InsightsApi);
  private readonly overview = inject(OverviewStore);

  /** da rota `/conta/:accountId`; sem ela, a primeira conta */
  readonly accountId = input<string>();

  protected readonly netWorth = signal<NetWorth | null>(null);
  protected readonly activity = signal<AccountActivity | null>(null);

  /** As contas do patrimônio, abertas primeiro. */
  protected readonly accounts = computed(() => {
    const list = this.netWorth()?.accounts ?? [];
    return [...list.filter((a) => !a.closedOn), ...list.filter((a) => a.closedOn)];
  });

  protected readonly selected = computed(() => {
    const id = Number(this.accountId());
    const list = this.accounts();
    return list.find((a) => a.accountId === id) ?? list[0] ?? null;
  });

  /** A conexão que traz a conta escolhida, se há. */
  protected readonly connection = computed(() => {
    const id = this.selected()?.accountId;
    return this.overview.connections().find((c) => c.accounts.some((a) => a.accountId === id)) ?? null;
  });

  /** A conta está sem dados novos há mais que a folga (ou nunca foi conferida). */
  protected readonly stale = computed(() => {
    const id = this.selected()?.accountId;
    return this.overview.overview()?.stale.find((s) => s.accountId === id) ?? null;
  });

  /** O último mês com dado: quanto o saldo variou nele. */
  protected readonly lastMonth = computed(() => {
    const months = this.activity()?.months.filter((m) => m.coverage !== 'NONE') ?? [];
    return months.at(-1) ?? null;
  });

  /** O livro, do mês mais recente para o mais antigo. */
  protected readonly ledger = computed(() => [...(this.activity()?.months ?? [])].reverse());

  protected readonly period = formatPeriod;
  protected readonly monthName = monthName;
  protected readonly capitalize = capitalize;
  protected readonly typeLabel = accountTypeLabel;
  protected readonly dayMonth = formatDayMonth;
  protected readonly when = formatDateTime;
  protected readonly statusTone = statusTone;

  /** A âncora vem no sinal do livro; a tela mostra no da classe da conta. */
  protected inClass(value: number): number {
    const a = this.selected();
    return a ? inClassSign(value, a.klass) : value;
  }

  constructor() {
    // recarrega quando a visão geral muda (sincronização, revisão, desfazer)
    effect((onCleanup) => {
      this.overview.overview();
      const sub = this.api.netWorth().subscribe((n) => this.netWorth.set(n));
      onCleanup(() => sub.unsubscribe());
    });
    effect((onCleanup) => {
      const id = this.selected()?.accountId;
      this.overview.overview();
      if (id === undefined) {
        this.activity.set(null);
        return;
      }
      const sub = this.api.activity(id).subscribe((a) => this.activity.set(a));
      onCleanup(() => sub.unsubscribe());
    });
  }
}
