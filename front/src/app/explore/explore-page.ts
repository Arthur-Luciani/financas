import { Component, DestroyRef, WritableSignal, computed, effect, inject, signal, untracked } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { Observable, Subscription, catchError, combineLatest, forkJoin, map, of, switchMap } from 'rxjs';

import { ClassificationApi } from '../api/classification-api';
import { InsightsApi } from '../api/insights-api';
import { LedgerApi } from '../api/ledger-api';
import { SearchRow } from '../api/types';
import { amountOf, centsSum } from '../ledger/transactions';
import { hasOwnName } from '../ledger/names';
import { formatBrl, formatSignedBrl, formatDateTime, formatDayMonth, formatMoney, endOfMonth, monthName } from '../shared/format';
import { OverviewStore } from '../shared/overview-store';
import { debouncedSearch } from '../shared/search-debounce';
import { ShellUpdateStore } from '../shared/sw-update';
import { SyncService } from '../shared/sync';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { UpdateStore } from '../shared/update-store';
import { CardState, ExploreCard } from '../shared/ui/explore-card';
import { PageHeader } from '../shared/ui/page-header';
import { SearchField } from '../shared/ui/search-field';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';

/** A informação viva de um cartão: chegando, pronta (com o valor) ou falhou. */
type Live<T> = { state: 'loading' } | { state: 'ready'; value: T } | { state: 'failed' };

const LOADING = { state: 'loading' } as const;

/** Quantas categorias e quantas transações a busca mostra. */
export const SEARCH_LIMIT = 5;

/** Os meses da mini linha das Tendências. */
export const TREND_MONTHS = 6;

/** O que a mini linha desenha: os pontos de um `polyline` numa caixa de 120 × 28. */
export function sparkline(values: readonly number[]): string {
  if (values.length < 2) {
    return '';
  }
  const max = Math.max(...values);
  const min = Math.min(...values);
  const span = max - min || 1;
  const step = 116 / (values.length - 1);
  return values.map((v, i) => `${Math.round(2 + i * step)},${Math.round(26 - ((v - min) / span) * 24)}`).join(' ');
}

/** "Faltam R$ X de R$ Y": o comprometido menos o já pago, nunca abaixo de zero. */
export function remaining(committed: number, paid: readonly (number | null)[]): number {
  return Math.max(0, centsSum([committed, ...paid.map((p) => -(p ?? 0))]));
}

interface CategoryHit {
  id: number;
  label: string;
}

interface Found {
  categories: CategoryHit[];
  transactions: SearchRow[];
  total: number;
  /** a busca não voltou (sem conexão, erro) */
  failed: boolean;
}

/**
 * O Explorar (#627, etapa 7): no celular, o caminho para as telas que não são aba. Em cima, a busca (o termo cai em
 * categorias ou em transações do mês); sem termo, o aviso de versão nova, um cartão por tela com a informação viva
 * dela (cada um carrega sozinho, em paralelo, com o próprio esqueleto; o que falha mostra só o nome) e o bloco do
 * Sistema, com "Sincronizar agora". Os valores respeitam o olho. No computador, a rota existe só para um link do
 * celular não cair nas Contas.
 */
@Component({
  selector: 'app-explore-page',
  imports: [ExploreCard, PageHeader, RouterLink, SearchField, Skeleton, Tag],
  templateUrl: './explore-page.html',
  styleUrl: './explore-page.css',
})
export class ExplorePage {
  private readonly insights = inject(InsightsApi);
  private readonly ledger = inject(LedgerApi);
  private readonly classification = inject(ClassificationApi);
  private readonly drawer = inject(TransactionDrawerStore);
  protected readonly overview = inject(OverviewStore);
  protected readonly syncService = inject(SyncService);
  protected readonly update = inject(UpdateStore);
  protected readonly shellUpdate = inject(ShellUpdateStore);

  /** O mês dos cartões e da busca: o último com dado. */
  protected readonly month = computed(() => this.overview.lastMonth());
  protected readonly monthLabel = computed(() => {
    const m = this.month();
    return m ? monthName(m) : '';
  });

  /** As Transações e os Recorrentes do mês (a categoria achada e o "Ver todas" vão para as Transações, com a consulta). */
  protected readonly transactionsLink = computed(() => (this.month() ? `/transacoes/${this.month()}` : '/transacoes'));
  protected readonly recurringLink = computed(() => (this.month() ? `/recorrentes/${this.month()}` : '/recorrentes'));

  protected readonly query = signal('');
  protected readonly term = computed(() => this.query().trim());
  /** O resultado do termo que está no campo (null enquanto a busca dele não volta). */
  protected readonly found = signal<(Found & { term: string }) | null>(null);
  protected readonly searching = computed(() => this.term() !== '' && this.found()?.term !== this.term());

  private readonly spent = signal<Live<number>>(LOADING);
  private readonly recurring = signal<Live<{ left: number; committed: number }>>(LOADING);
  private readonly trend = signal<Live<number[]>>(LOADING);
  private readonly netWorth = signal<Live<number>>(LOADING);
  private readonly categories = signal<Live<{ count: number; groups: number }>>(LOADING);
  private readonly learned = signal<Live<{ all: number; recent: number; merge: number }>>(LOADING);

  // Os textos leem o formatMoney, que lê o olho: fechar o olho troca os valores sem pedir nada de novo.
  protected readonly transactionsCard = computed(() =>
    card(this.spent(), (v) => ({ value: formatBrl(v), detail: `gasto em ${this.monthLabel()}` })),
  );
  protected readonly recurringCard = computed(() =>
    card(this.recurring(), (r) => ({ value: `Faltam R$ ${formatMoney(r.left)}`, detail: `de R$ ${formatMoney(r.committed)} este mês` })),
  );
  protected readonly trendCard = computed(() =>
    card(this.trend(), (values) => ({
      value: '',
      detail: values.length >= 2 ? `Gasto dos últimos ${values.length} meses` : 'Ainda cedo para a linha do gasto',
      points: sparkline(values),
    })),
  );
  protected readonly netWorthCard = computed(() => card(this.netWorth(), (v) => ({ value: formatSignedBrl(v), detail: 'Você tem hoje' })));
  protected readonly categoriesCard = computed(() =>
    card(this.categories(), (c) => ({
      value: `${c.count} ${c.count === 1 ? 'categoria' : 'categorias'}`,
      detail: `em ${c.groups} ${c.groups === 1 ? 'grupo' : 'grupos'}`,
    })),
  );
  protected readonly learnedCard = computed(() =>
    card(this.learned(), (l) => ({
      value:
        l.recent > 0 ? `+${l.recent} ${l.recent === 1 ? 'regra' : 'regras'} esta semana` : `${l.all} ${l.all === 1 ? 'regra' : 'regras'}`,
      detail: l.recent > 0 ? `${l.all} ${l.all === 1 ? 'regra' : 'regras'} ao todo` : '',
      merge: l.merge,
    })),
  );

  protected readonly when = formatDateTime;
  protected readonly day = formatDayMonth;
  protected readonly nameOf = (r: SearchRow): string => (hasOwnName(r) ? r.name : (r.payeeName ?? r.name)) ?? '';
  protected readonly amountOf = (r: SearchRow): string => formatMoney(Math.abs(amountOf(r.transaction)));

  constructor() {
    // aberto direto (a casca já pede a visão geral, mas a tela não depende dela ter pedido)
    if (!this.overview.loaded()) {
      this.overview.refresh();
    }
    // Cada cartão pede a dele, em paralelo. A visão geral nova (uma sincronização, uma correção, um desfazer) pede
    // de novo: o cartão pronto fica com o valor até a resposta nova; o do mês, se o mês mudou, volta ao esqueleto.
    let subs: Subscription[] = [];
    let shownMonth: string | null = null;
    effect(() => {
      this.overview.overview();
      const month = this.month();
      const loaded = this.overview.loaded();
      untracked(() => {
        subs.forEach((s) => s.unsubscribe());
        subs = [
          load(this.insights.trends(TREND_MONTHS), this.trend, (t) => t.months.flatMap((m) => (m.spent === null ? [] : [m.spent.total]))),
          load(this.insights.netWorth(), this.netWorth, (n) => n.total),
          load(this.ledger.optionTops('EXPENSE'), this.categories, (tops) => ({
            count: tops.length + tops.reduce((sum, t) => sum + t.children, 0),
            groups: tops.length,
          })),
          load(
            forkJoin({ rules: this.classification.rulesPage({ limit: 1 }), payees: this.classification.payeesPage({ limit: 1 }) }),
            this.learned,
            ({ rules, payees }) => ({ all: rules.counts.all, recent: rules.counts.recent, merge: payees.mergeCount }),
          ),
        ];
        // os do mês esperam a visão geral dizer qual é ele
        if (!loaded) {
          return;
        }
        if (!month) {
          this.spent.set({ state: 'failed' });
          this.recurring.set({ state: 'failed' });
          return;
        }
        if (month !== shownMonth) {
          shownMonth = month;
          this.spent.set(LOADING);
          this.recurring.set(LOADING);
        }
        subs.push(
          load(this.insights.month(month), this.spent, (m) => m.spent.total),
          load(this.insights.recurring(month), this.recurring, (r) => ({
            committed: r.committed,
            left: remaining(
              r.committed,
              r.items.map((i) => i.paidAmount),
            ),
          })),
        );
      });
    });
    inject(DestroyRef).onDestroy(() => subs.forEach((s) => s.unsubscribe()));

    // a busca refaz quando o mês chega ou muda; a que falha diz isso e não para as próximas
    combineLatest([debouncedSearch(this.term), toObservable(this.month)])
      .pipe(
        switchMap(([term, month]) =>
          !term
            ? of(null)
            : this.search(term, month).pipe(catchError(() => of({ term, categories: [], transactions: [], total: 0, failed: true }))),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((found) => this.found.set(found));
  }

  /** As categorias e as transações do mês que casam com o termo. */
  private search(term: string, month: string | null): Observable<Found & { term: string }> {
    const transactions = month
      ? this.insights.search({ from: `${month}-01`, to: endOfMonth(month), q: term, limit: SEARCH_LIMIT })
      : of({ transactions: [], total: 0, spent: 0 });
    return forkJoin({ accounts: this.ledger.searchOptions(term, 'OUT'), transactions }).pipe(
      map(({ accounts, transactions }) => ({
        term,
        categories: accounts.hits
          .filter((h) => h.account.category)
          .slice(0, SEARCH_LIMIT)
          .map((h) => ({ id: h.account.id, label: h.parent ? `${h.parent.name} › ${h.account.name}` : h.account.name })),
        transactions: transactions.transactions.slice(0, SEARCH_LIMIT),
        total: transactions.total,
        failed: false,
      })),
    );
  }

  protected open(row: SearchRow): void {
    const ids = this.found()?.transactions.map((r) => r.transaction.id) ?? [];
    this.drawer.open(row.transaction.id, ids);
  }
}

/** O estado e os textos de um cartão a partir da informação viva dele. */
function card<T, R extends { value: string; detail: string }>(live: Live<T>, text: (value: T) => R): { state: CardState } & Partial<R> {
  if (live.state !== 'ready') {
    return { state: live.state } as { state: CardState } & Partial<R>;
  }
  return { ...text(live.value), state: 'ready' };
}

/** Pede a informação de um cartão e guarda o que chegar (ou a falha, que não derruba os outros). */
function load<T, V>(source: Observable<T>, target: WritableSignal<Live<V>>, pick: (value: T) => V): Subscription {
  if (target().state !== 'ready') {
    target.set(LOADING);
  }
  return source.subscribe({
    next: (value) => target.set({ state: 'ready', value: pick(value) }),
    error: () => target.set({ state: 'failed' }),
  });
}
