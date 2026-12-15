import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { InsightsApi } from '../api/insights-api';
import { AccountActivity, NetWorth, Receivables } from '../api/types';
import { statusTone } from '../shared/connections';
import { accountTypeLabel, inClassSign } from '../ledger/accounts';
import { OverviewStore } from '../shared/overview-store';
import { capitalize, formatDateTime, formatDayMonth, formatPeriod, monthName } from '../shared/format';
import { NoBankData } from '../shared/ui/no-bank-data';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { BalanceChart } from './balance-chart';
import { Viewport } from '../shared/viewport';

/** A história do Cofre em cinco capítulos (ADR-0027, item 1), contada uma vez, no primeiro uso. */
export const STORY: readonly { title: string; text: string }[] = [
  { title: 'Chega do banco.', text: 'Eu leio a sua conta pela conexão com o banco.' },
  { title: 'Eu classifico.', text: 'O que eu já sei, eu organizo sozinho.' },
  { title: 'Você confere.', text: 'O que eu não sei, eu pergunto: leva pouco tempo.' },
  { title: 'Eu aprendo.', text: 'Cada resposta vale para as próximas.' },
  { title: 'Para onde foi.', text: 'O mês, completo, para você ler.' },
];

/**
 * As Contas (#646; eram o Início, ADR-0029, e antes a tela Conta, ADR-0011, item 4): só a conta. O patrimônio (ativos − passivos) e,
 * para a conta escolhida, o saldo calculado pelos lançamentos (efetivado e com pendentes), a conferência com o
 * banco (a última âncora), o estado da conexão, a curva dia a dia e o livro mês a mês. Sem conta, conta a
 * história uma vez e leva à conexão com o banco.
 */
@Component({
  selector: 'app-account-page',
  imports: [RouterLink, PageHeader, NoBankData, Money, Skeleton, Tag, BalanceChart],
  templateUrl: './account-page.html',
  styleUrl: './account-page.css',
})
export class AccountPage {
  private readonly api = inject(InsightsApi);
  /** no celular, o que a lista estreita esconde volta na linha de baixo (.phone-line) */
  protected readonly phone = inject(Viewport).phone;
  private readonly overview = inject(OverviewStore);

  /** da rota `/contas/:accountId`; sem ela, a primeira conta */
  readonly accountId = input<string>();

  protected readonly story = STORY;
  protected readonly netWorth = signal<NetWorth | null>(null);
  protected readonly activity = signal<AccountActivity | null>(null);
  /** O que os devedores devem; o bloco só aparece com algum. */
  protected readonly receivables = signal<Receivables | null>(null);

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
  protected readonly abs = Math.abs;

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
      this.overview.overview();
      const sub = this.api.receivables().subscribe((r) => this.receivables.set(r));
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
