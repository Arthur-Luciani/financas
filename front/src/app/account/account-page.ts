import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { InsightsApi } from '../api/insights-api';
import { AccountActivity, Cycle, NetWorth } from '../api/types';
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
import { CycleBlock } from './cycle-block';

/** A história do Cofre em cinco capítulos (ADR-0027, item 1), contada uma vez, no primeiro uso. */
export const STORY: readonly { title: string; text: string }[] = [
  { title: 'Chega do banco.', text: 'Eu leio a sua conta pela conexão com o banco.' },
  { title: 'Eu classifico.', text: 'O que eu já sei, eu organizo sozinho.' },
  { title: 'Você confere.', text: 'O que eu não sei, eu pergunto: leva pouco tempo.' },
  { title: 'Eu aprendo.', text: 'Cada resposta vale para as próximas.' },
  { title: 'Para onde foi.', text: 'O mês, completo, para você ler.' },
];

/**
 * O Início (ADR-0027, item 3; era a tela Conta, ADR-0011, item 4): abre com o ciclo da última
 * sincronização (capítulos 1 a 4) e depois "Para onde foi": o patrimônio (ativos − passivos) e, para a
 * conta escolhida, o saldo calculado pelos lançamentos (efetivado e com pendentes), a conferência com o
 * banco (a última âncora), o estado da conexão, a curva dia a dia e o livro mês a mês. Sem conta, conta a
 * história uma vez e leva à conexão com o banco.
 */
@Component({
  selector: 'app-account-page',
  imports: [RouterLink, PageHeader, EmptyState, Money, Skeleton, Tag, BalanceChart, CycleBlock],
  templateUrl: './account-page.html',
  styleUrl: './account-page.css',
})
export class AccountPage {
  private readonly api = inject(InsightsApi);
  private readonly overview = inject(OverviewStore);

  /** da rota `/inicio/:accountId`; sem ela, a primeira conta */
  readonly accountId = input<string>();

  protected readonly story = STORY;
  protected readonly netWorth = signal<NetWorth | null>(null);
  protected readonly cycle = signal<Cycle | null>(null);

  /** O último mês, quando não falta nada para revisar: "Agosto está completo." */
  protected readonly completeMonth = computed(() => {
    const o = this.overview.overview();
    return o && o.toReview.length === 0 && o.lastMonth ? monthName(o.lastMonth) : null;
  });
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
      const cycle = this.api.cycle().subscribe((c) => this.cycle.set(c));
      onCleanup(() => {
        sub.unsubscribe();
        cycle.unsubscribe();
      });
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
