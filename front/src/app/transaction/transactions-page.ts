import { Component, computed, effect, inject, input, signal } from '@angular/core';

import { AccountStore } from '../account/account-store';
import { endOfMonth } from '../account/balance-chart';
import { InsightsApi } from '../api/insights-api';
import { Nature, SearchFilter, SearchRow } from '../api/types';
import { amountOf, centsSum, channelLabel, channelOf, counterAccountId, mainNature, natureLabel, natureTone, statusPending } from '../ledger/transactions';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { ChipOption, Chips } from '../shared/ui/chips';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SearchField } from '../shared/ui/search-field';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag, TagTone } from '../shared/ui/tag';
import { TransactionDrawerStore } from './transaction-drawer';

type Filter = 'all' | 'pending' | 'extraordinary' | Exclude<Nature, 'PENDING'>;

interface Row {
  key: string;
  date: string;
  kind: string;
  name: string;
  /** o favorecido, quando a transação tem outro nome */
  original: string | null;
  extraordinary: boolean;
  /** algum fato ainda pendente no banco */
  provisional: boolean;
  pending: boolean;
  note: string | null;
  pill: string;
  pillTone: TagTone;
  /** fora do gasto e das entradas (transferência, estorno, ajuste): valor apagado */
  muted: boolean;
  amount: number;
  transactionId: number | null;
}

const FILTERS: ChipOption<Filter>[] = [
  { id: 'all', label: 'Todas' },
  { id: 'EXPENSE', label: 'Gastos' },
  { id: 'pending', label: 'Sem categoria' },
  { id: 'extraordinary', label: 'Extraordinários' },
  { id: 'INCOME', label: 'Receitas' },
  { id: 'REFUND', label: 'Reembolsos' },
  { id: 'TRANSFER', label: 'Transferências' },
  { id: 'REVERSAL', label: 'Estornos' },
];

const MUTED: Nature[] = ['TRANSFER', 'REVERSAL', 'ADJUSTMENT', 'DEBT_PAYMENT'];

/** Espera o usuário parar de digitar antes de buscar. */
const SEARCH_DELAY_MS = 250;

/**
 * As transações do mês (pela data da operação), com busca (nome, favorecido, descrição, anotação
 * ou valor), filtro por natureza e por categoria. A busca roda no back (R5). Rendimentos aparecem
 * somados numa linha (que abre). Clicar numa transação abre a sidebar de correção.
 */
@Component({
  selector: 'app-transactions-page',
  imports: [MonthSwitcher, PageHeader, SearchField, Chips, EmptyState, Tag, Money, Skeleton],
  templateUrl: './transactions-page.html',
  styleUrl: './transactions-page.css',
})
export class TransactionsPage {
  private readonly api = inject(InsightsApi);
  protected readonly overview = inject(OverviewStore);
  protected readonly accounts = inject(AccountStore);
  protected readonly drawer = inject(TransactionDrawerStore);

  /** Parâmetro de rota `:period`; sem ele, o último mês com dado. */
  readonly period = input<string>();

  protected readonly month = computed(() => this.period() ?? this.overview.lastMonth());
  protected readonly found = signal<SearchRow[]>([]);
  protected readonly spent = signal(0);
  protected readonly loading = signal(true);
  protected readonly query = signal('');
  protected readonly filter = signal<Filter>('all');
  /** '' = todas; senão o id da categoria (a de topo inclui as subcategorias) */
  protected readonly categoryFilter = signal('');
  protected readonly yieldsOpen = signal(false);

  protected readonly filters = FILTERS;
  protected readonly noCoverage = computed(() => {
    const m = this.month();
    return !!m && this.overview.coverage(m) === 'NONE' && this.found().length === 0;
  });

  /** Linhas da lista; sem busca nem filtro, os rendimentos viram uma linha só (que abre). */
  protected readonly rows = computed<Row[]>(() => {
    const list = this.found();
    const collapse = !this.query().trim() && this.filter() === 'all' && !this.categoryFilter() && !this.yieldsOpen();
    const yields = list.filter((r) => channelOf(r.transaction) === 'YIELD');
    const rows: Row[] = [];
    let yieldsAdded = false;
    for (const r of list) {
      const t = r.transaction;
      if (collapse && yields.length > 1 && channelOf(t) === 'YIELD') {
        if (!yieldsAdded) {
          yieldsAdded = true;
          rows.push({
            key: 'yields',
            date: 'mês',
            kind: `${yields.length} lançamentos`,
            name: 'Rendimentos ▸',
            original: null,
            extraordinary: false,
            provisional: false,
            pending: false,
            note: null,
            pill: this.accounts.label(counterAccountId(t)) || 'Rendimentos',
            pillTone: 'ok',
            muted: false,
            amount: centsSum(yields.map((y) => amountOf(y.transaction))),
            transactionId: null,
          });
        }
        continue;
      }
      const nature = mainNature(t);
      const counter = counterAccountId(t);
      rows.push({
        key: String(t.id),
        date: formatDayMonth(t.date),
        kind: channelLabel(channelOf(t)),
        name: r.name,
        original: r.payeeName && r.payeeName !== r.name ? r.payeeName : null,
        extraordinary: t.extraordinary,
        provisional: statusPending(t),
        pending: t.pending,
        note: t.note,
        pill: t.pending ? 'Sem categoria' : counter !== null ? this.accounts.label(counter) : natureLabel(nature),
        pillTone: natureTone(nature),
        muted: MUTED.includes(nature),
        amount: amountOf(t),
        transactionId: t.id,
      });
    }
    return rows;
  });

  protected readonly brl = formatBrl;
  protected readonly monthName = monthName;

  constructor() {
    this.accounts.ensureLoaded();
    // busca quando o mês, a busca ou os filtros mudam, e quando a visão geral muda (correção na
    // sidebar, sincronização, desfazer)
    effect((onCleanup) => {
      const month = this.month();
      this.overview.overview();
      if (!month) {
        this.loading.set(!this.overview.loaded());
        return;
      }
      const filter = this.searchFilter(month);
      const timer = setTimeout(() => {
        const sub = this.api.search(filter).subscribe((result) => {
          this.found.set(result.transactions);
          this.spent.set(result.spent);
          this.loading.set(false);
        });
        onCleanup(() => sub.unsubscribe());
      }, filter.q ? SEARCH_DELAY_MS : 0);
      onCleanup(() => clearTimeout(timer));
    });
  }

  private searchFilter(month: string): SearchFilter {
    const f = this.filter();
    const category = this.categoryFilter();
    return {
      from: `${month}-01`,
      to: endOfMonth(month),
      q: this.query().trim() || undefined,
      categoryId: category ? Number(category) : undefined,
      nature: f === 'all' || f === 'pending' || f === 'extraordinary' ? undefined : f,
      pending: f === 'pending' ? true : undefined,
      extraordinary: f === 'extraordinary' ? true : undefined,
    };
  }

  protected open(row: Row): void {
    if (row.transactionId !== null) {
      this.drawer.open(row.transactionId);
    } else {
      this.yieldsOpen.set(true);
    }
  }

  protected onCategory(event: Event): void {
    this.categoryFilter.set((event.target as HTMLSelectElement).value);
  }
}
