import { Component, ElementRef, Injector, afterNextRender, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { Router } from '@angular/router';

import { AccountStore } from '../account/account-store';
import { endOfMonth } from '../account/balance-chart';
import { InsightsApi } from '../api/insights-api';
import { Nature, SearchFilter, SearchRow } from '../api/types';
import {
  amountOf,
  centsSum,
  channelLabel,
  channelOf,
  counterAccountId,
  mainNature,
  natureLabel,
  natureTone,
  statusPending,
} from '../ledger/transactions';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { PAGE_SIZE, clampPage, pageCount, pageSlice, resetPageOnChange, urlPage } from '../shared/pagination';
import { ChipOption, Chips } from '../shared/ui/chips';
import { Column, ColumnHead } from '../shared/ui/column-head';
import { EmptyState } from '../shared/ui/empty-state';
import { NoBankData } from '../shared/ui/no-bank-data';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { Pagination } from '../shared/ui/pagination';
import { SearchField } from '../shared/ui/search-field';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag, TagTone } from '../shared/ui/tag';
import { TransactionDrawerStore, revealActive } from './transaction-drawer';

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
  { id: 'extraordinary', label: 'Fora da rotina' },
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
  imports: [MonthSwitcher, ColumnHead, PageHeader, Pagination, SearchField, Chips, EmptyState, NoBankData, Tag, Money, Skeleton],
  templateUrl: './transactions-page.html',
  styleUrl: './transactions-page.css',
})
export class TransactionsPage {
  private readonly api = inject(InsightsApi);
  protected readonly overview = inject(OverviewStore);
  protected readonly accounts = inject(AccountStore);
  protected readonly drawer = inject(TransactionDrawerStore);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private readonly injector = inject(Injector);
  protected readonly columns: Column[] = [{ label: 'Data' }, { label: 'Descrição' }, { label: 'Categoria' }, { label: 'Valor', end: true }];
  private readonly router = inject(Router);

  /** Parâmetro de rota `:period`; sem ele, o último mês com dado. */
  readonly period = input<string>();

  /** Parâmetro de consulta `?favorecido=<id>`: só as transações desse favorecido, de qualquer data. */
  readonly favorecido = input<string>();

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
  protected readonly payeeId = computed(() => {
    const id = Number(this.favorecido());
    return Number.isInteger(id) && id > 0 ? id : null;
  });
  /** O nome do favorecido filtrado, pelo que veio nas linhas (a última vez que veio). */
  protected readonly payeeLabel = signal('favorecido');
  /** Nada chegou do banco ainda (o estado vazio da conexão, igual ao das outras telas). */
  protected readonly noData = computed(() => this.overview.loaded() && this.overview.lastMonth() === null && this.payeeId() === null);
  protected readonly noCoverage = computed(() => {
    const m = this.month();
    return this.payeeId() === null && !!m && this.overview.coverage(m) === 'NONE' && this.found().length === 0;
  });

  /** Linhas da lista; sem busca nem filtro, os rendimentos viram uma linha só (que abre). */
  protected readonly rows = computed<Row[]>(() => {
    const list = this.found();
    const collapse =
      this.payeeId() === null && !this.query().trim() && this.filter() === 'all' && !this.categoryFilter() && !this.yieldsOpen();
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
        name: r.name ?? '',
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

  private readonly url = urlPage();
  /** A página aberta (`?pagina=`), limitada ao que existe. */
  protected readonly page = computed(() => clampPage(this.url.page(), pageCount(this.rows().length)));
  protected readonly pageRows = computed(() => pageSlice(this.rows(), this.page()));

  protected readonly brl = formatBrl;
  protected readonly monthName = monthName;

  /** uma troca com ↑/↓ espera a página certa renderizar para rolar até a linha */
  private revealPending = false;
  private revealSeen = this.drawer.reveal();

  constructor() {
    this.accounts.ensureLoaded();
    // ↑/↓ no painel: a lista segue a transação aberta, mudando de página se ela cruzou o fim e rolando o
    // mínimo para a linha ficar à vista
    effect(() => {
      const tick = this.drawer.reveal();
      const page = this.page();
      untracked(() => {
        if (tick !== this.revealSeen) {
          this.revealSeen = tick;
          this.revealPending = true;
        }
        if (!this.revealPending) {
          return;
        }
        const id = this.drawer.transactionId();
        const index = this.rows().findIndex((r) => r.transactionId === id);
        const target = index < 0 ? page : Math.floor(index / PAGE_SIZE) + 1;
        if (target !== page) {
          this.url.go(target);
          return;
        }
        this.revealPending = false;
        afterNextRender(() => revealActive(this.host.nativeElement, '.list-row'), { injector: this.injector });
      });
    });
    resetPageOnChange(this.url, () => [this.month(), this.payeeId(), this.query(), this.filter(), this.categoryFilter()].join('|'));
    // busca quando o mês, a busca ou os filtros mudam, e quando a visão geral muda (correção na
    // sidebar, sincronização, desfazer)
    effect((onCleanup) => {
      const month = this.month();
      this.overview.overview();
      const payeeId = this.payeeId();
      if (!month && payeeId === null) {
        this.loading.set(!this.overview.loaded());
        return;
      }
      const filter = this.searchFilter(month, payeeId);
      const timer = setTimeout(
        () => {
          const sub = this.api.search(filter).subscribe((result) => {
            this.found.set(result.transactions);
            // o nome fica mesmo quando uma busca ou categoria esvazia a lista
            const name = result.transactions.find((r) => r.payeeName)?.payeeName;
            if (name && payeeId !== null) {
              this.payeeLabel.set(name);
            }
            this.spent.set(result.spent);
            this.loading.set(false);
          });
          onCleanup(() => sub.unsubscribe());
        },
        filter.q ? SEARCH_DELAY_MS : 0,
      );
      onCleanup(() => clearTimeout(timer));
    });
  }

  private searchFilter(month: string | null | undefined, payeeId: number | null): SearchFilter {
    const f = this.filter();
    const category = this.categoryFilter();
    return {
      // com o favorecido, sem período: o link de O que o Cofre aprendeu conta todas as dele
      from: payeeId === null && month ? `${month}-01` : undefined,
      to: payeeId === null && month ? endOfMonth(month) : undefined,
      payeeId: payeeId ?? undefined,
      q: this.query().trim() || undefined,
      categoryId: category ? Number(category) : undefined,
      nature: f === 'all' || f === 'pending' || f === 'extraordinary' ? undefined : f,
      pending: f === 'pending' ? true : undefined,
      extraordinary: f === 'extraordinary' ? true : undefined,
    };
  }

  protected goTo(page: number): void {
    this.url.go(page);
    window.scrollTo?.({ top: 0 });
  }

  protected open(row: Row): void {
    if (row.transactionId !== null) {
      this.drawer.open(
        row.transactionId,
        this.rows().flatMap((r) => (r.transactionId === null ? [] : [r.transactionId])),
      );
    } else {
      this.yieldsOpen.set(true);
    }
  }

  /** Tira o filtro de favorecido e volta à lista do mês. */
  protected clearPayee(): void {
    void this.router.navigate(['/transacoes']);
  }

  protected onCategory(event: Event): void {
    this.categoryFilter.set((event.target as HTMLSelectElement).value);
  }
}
