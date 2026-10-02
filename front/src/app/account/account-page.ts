import { Component, computed, effect, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { OverviewStore } from '../overview/overview-store';
import { capitalize, formatPeriod, monthName } from '../shared/format';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { ImportDialogStore } from '../statement/import-dialog';
import { Account, AccountApi } from './account-api';
import { BalanceChart } from './balance-chart';

/**
 * Tela Conta: quanto ha na conta corrente segundo o ultimo extrato importado (com a data,
 * porque o app nao fala com o banco), a curva do saldo dia a dia e o livro mes a mes
 * (saldo inicial, entradas, saidas, saldo final; buracos marcados). E o estoque; o Mes e
 * o fluxo ("sobrou no mes").
 */
@Component({
  selector: 'app-account-page',
  imports: [RouterLink, PageHeader, EmptyState, Money, Skeleton, Tag, BalanceChart],
  templateUrl: './account-page.html',
  styleUrl: './account-page.css',
})
export class AccountPage {
  private readonly api = inject(AccountApi);
  private readonly overview = inject(OverviewStore);
  protected readonly importDialog = inject(ImportDialogStore);

  protected readonly accounts = signal<Account[] | null>(null);
  protected readonly account = computed(() => this.accounts()?.[0] ?? null);

  /** "Agência 0938 · Conta 01.027295-4" */
  protected readonly accountLine = computed(() => {
    const a = this.account();
    if (!a) {
      return '';
    }
    return a.branch && a.number ? `${a.bank} · agência ${a.branch} · conta ${a.number}` : a.bank;
  });

  /** O ultimo mes importado: quanto o saldo variou nele. */
  protected readonly lastMonth = computed(() => {
    const months = this.account()?.months.filter((m) => m.imported) ?? [];
    return months.at(-1) ?? null;
  });

  /** O proximo extrato a importar (o saldo so muda com ele). */
  protected readonly nextImport = computed(() => {
    const o = this.overview.overview();
    const latest = this.lastMonth()?.period;
    return o?.toImport.find((p) => !latest || p > latest) ?? null;
  });

  /** O livro, do mes mais recente para o mais antigo. */
  protected readonly ledger = computed(() => [...(this.account()?.months ?? [])].reverse());

  protected readonly period = formatPeriod;
  protected readonly monthName = monthName;
  protected readonly capitalize = capitalize;

  constructor() {
    // recarrega quando a visao geral muda (import, releitura)
    effect((onCleanup) => {
      this.overview.overview();
      const sub = this.api.list().subscribe((list) => this.accounts.set(list));
      onCleanup(() => sub.unsubscribe());
    });
  }

  /** "31/08/2026" */
  protected fullDate(iso: string): string {
    const [y, m, d] = iso.split('-');
    return `${d}/${m}/${y}`;
  }
}
