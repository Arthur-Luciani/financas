import { Component, ElementRef, computed, effect, inject, input, linkedSignal, signal } from '@angular/core';
import { Router } from '@angular/router';

import { AccountOptions } from '../ledger/account-options';
import { AccountStore } from '../ledger/account-store';
import { endOfMonth } from '../shared/format';
import { InsightsApi } from '../api/insights-api';
import { Nature, SearchFilter, SearchRow } from '../api/types';
import {
  amountOf,
  centsSum,
  channelLabel,
  channelOf,
  counterAccountId,
  counters,
  mainNature,
  natureLabel,
  natureTone,
  statusPending,
} from '../ledger/transactions';
import { OverviewStore } from '../shared/overview-store';
import { formatBrl, formatDayMonth, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { PAGE_SIZE, clampPage, pageCount, pageSlice, resetPageOnChange, urlPage } from '../shared/pagination';
import { ChipOption, Chips } from '../shared/ui/chips';
import { Column, ColumnHead } from '../shared/ui/column-head';
import { EmptyState } from '../shared/ui/empty-state';
import { FilterChip } from '../shared/ui/filter-chip';
import { NoBankData } from '../shared/ui/no-bank-data';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { Pagination } from '../shared/ui/pagination';
import { hasOwnName } from '../ledger/names';
import { SearchField } from '../shared/ui/search-field';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag, TagTone } from '../shared/ui/tag';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { afterEachStep, revealActive } from '../shared/list-panel';
import { Viewport } from '../shared/viewport';

type Filter = 'all' | 'pending' | 'extraordinary' | Exclude<Nature, 'PENDING'>;

interface Row {
  key: string;
  date: string;
  kind: string;
  name: string;
  /** o favorecido, quando a transação tem nome próprio */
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
  imports: [
    MonthSwitcher,
    ColumnHead,
    PageHeader,
    Pagination,
    SearchField,
    Chips,
    EmptyState,
    FilterChip,
    NoBankData,
    Tag,
    Money,
    Skeleton,
  ],
  templateUrl: './transactions-page.html',
  styleUrl: './transactions-page.css',
})
export class TransactionsPage {
  private readonly api = inject(InsightsApi);
  /** no celular, o que a lista estreita esconde volta na linha de baixo (.phone-line) */
  protected readonly phone = inject(Viewport).phone;
  protected readonly overview = inject(OverviewStore);
  protected readonly accounts = inject(AccountStore);
  private readonly accountOptions = inject(AccountOptions);
  /** As categorias do filtro, com as filhas (as de topo e as filhas de cada uma, carregadas sob demanda). */
  protected readonly categoryOptions = this.accountOptions.options;
  protected readonly drawer = inject(TransactionDrawerStore);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly columns: Column[] = [
    { label: 'Data' },
    { label: 'Descrição' },
    { label: 'Categoria', hide: 'narrow' },
    { label: 'Valor', end: true },
  ];
  private readonly router = inject(Router);

  /** Parâmetro de rota `:period`; sem ele, o último mês com dado. */
  readonly period = input<string>();

  /** Parâmetro de consulta `?favorecido=<id>`: só as transações desse favorecido, de qualquer data. */
  readonly favorecido = input<string>();

  /** Parâmetro de consulta `?conta=<id>`: as transações com essa contrapartida (a conta a receber de um devedor), de qualquer data. */
  readonly conta = input<string>();

  /** Parâmetro de consulta `?categoria=<id>`: o filtro de categoria já escolhido, no mês (o atalho do Mês). */
  readonly categoria = input<string>();

  /** Parâmetro de consulta `?provisorios=1`: só as ainda pendentes no banco, no mês (o aviso do Mês). */
  readonly provisorios = input<string>();

  /** Parâmetro de consulta `?busca=<termo>`: a busca já preenchida (o "Ver todas" do Explorar). */
  readonly busca = input<string>();

  protected readonly month = computed(() => this.period() ?? this.overview.lastMonth());
  protected readonly found = signal<SearchRow[]>([]);
  protected readonly spent = signal(0);
  /** Quantas a busca achou: sem período, além da página que veio (a página é do servidor). */
  protected readonly total = signal(0);
  protected readonly loading = signal(true);
  /** O texto da busca; começa pelo `?busca=`. */
  protected readonly query = linkedSignal(() => this.busca() ?? '');
  protected readonly filter = signal<Filter>('all');
  /** '' = todas; senão o id da categoria (a de topo inclui as subcategorias). Começa pelo `?categoria=`. */
  protected readonly categoryFilter = linkedSignal(() => {
    const id = Number(this.categoria());
    return Number.isInteger(id) && id > 0 ? String(id) : '';
  });
  protected readonly yieldsOpen = signal(false);

  protected readonly filters = FILTERS;
  protected readonly payeeId = computed(() => {
    const id = Number(this.favorecido());
    return Number.isInteger(id) && id > 0 ? id : null;
  });
  protected readonly contaId = computed(() => {
    const id = Number(this.conta());
    return Number.isInteger(id) && id > 0 ? id : null;
  });
  /** Só as pendentes no banco (`?provisorios=1`). */
  protected readonly provisionalOnly = computed(() => this.provisorios() === '1');
  /** O filtro vale sem período: o de favorecido ou o de conta. */
  protected readonly allDates = computed(() => this.payeeId() !== null || this.contaId() !== null);
  /** O nome do favorecido filtrado, pelo que veio nas linhas (a última vez que veio). */
  protected readonly payeeLabel = signal('favorecido');
  /** Nada chegou do banco ainda (o estado vazio da conexão, igual ao das outras telas). */
  protected readonly noData = computed(() => this.overview.loaded() && this.overview.lastMonth() === null && !this.allDates());
  protected readonly noCoverage = computed(() => {
    const m = this.month();
    return !this.allDates() && !!m && this.overview.coverage(m) === 'NONE' && this.found().length === 0;
  });

  /** Linhas da lista; sem busca nem filtro, os rendimentos viram uma linha só (que abre). */
  protected readonly rows = computed<Row[]>(() => {
    const list = this.found();
    const collapse =
      !this.allDates() &&
      !this.provisionalOnly() &&
      !this.query().trim() &&
      this.filter() === 'all' &&
      !this.categoryFilter() &&
      !this.yieldsOpen();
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
        // o nome próprio (título, email ou regra) e, junto, o favorecido; sem nome próprio, só o favorecido (ADR-0046)
        name: (hasOwnName(r) ? r.name : (r.payeeName ?? r.name)) ?? '',
        original: hasOwnName(r) && r.payeeName ? r.payeeName : null,
        extraordinary: t.extraordinary,
        provisional: statusPending(t),
        pending: t.pending,
        note: t.note,
        pill: t.pending
          ? 'Sem categoria'
          : counter !== null
            ? this.accounts.label(counter)
            : counters(t).length > 1
              ? 'Dividida'
              : natureLabel(nature),
        pillTone: natureTone(nature),
        muted: MUTED.includes(nature),
        amount: amountOf(t),
        transactionId: t.id,
      });
    }
    return rows;
  });

  private readonly url = urlPage();
  /** Quantas linhas a paginação conta: sem período, o total do servidor; no mês, as linhas da lista. */
  protected readonly pagedTotal = computed(() => (this.allDates() ? this.total() : this.rows().length));
  /** A página aberta (`?pagina=`), limitada ao que existe. */
  protected readonly page = computed(() => clampPage(this.url.page(), pageCount(this.pagedTotal())));
  /** Sem período, o servidor já mandou só a página; no mês, a lista é cortada aqui. */
  protected readonly pageRows = computed(() => (this.allDates() ? this.rows() : pageSlice(this.rows(), this.page())));

  protected readonly brl = formatBrl;
  protected readonly monthName = monthName;

  constructor() {
    this.accountOptions.ensureAllChildren();
    // ↑/↓ no painel: a lista segue a transação aberta, rolando com folga (a navegação fica na página; a
    // paginação é do clique); passando da última linha, mostra os controles de página
    afterEachStep(this.drawer.reveal, () =>
      revealActive(this.host.nativeElement, '.list-row', this.drawer.revealDirection, 'app-pagination'),
    );
    resetPageOnChange(this.url, () =>
      [this.month(), this.payeeId(), this.contaId(), this.provisionalOnly(), this.query(), this.filter(), this.categoryFilter()].join('|'),
    );
    // busca quando o mês, a busca ou os filtros mudam, e quando a visão geral muda (correção na
    // sidebar, sincronização, desfazer)
    effect((onCleanup) => {
      const month = this.month();
      this.overview.overview();
      const payeeId = this.payeeId();
      if (!month && !this.allDates()) {
        this.loading.set(!this.overview.loaded());
        return;
      }
      // sem período, a página vem do servidor (ADR-0052, item 6): mudar de página é outra busca
      const page = this.allDates() ? this.url.page() : 1;
      const filter = this.searchFilter(month, payeeId, page);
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
            this.total.set(result.total);
            // a página da URL passou do fim (a lista encolheu): vai para a última
            if (this.allDates() && result.transactions.length === 0 && result.total > 0 && page > 1) {
              this.url.go(pageCount(result.total));
            }
            this.loading.set(false);
          });
          onCleanup(() => sub.unsubscribe());
        },
        filter.q ? SEARCH_DELAY_MS : 0,
      );
      onCleanup(() => clearTimeout(timer));
    });
  }

  private searchFilter(month: string | null | undefined, payeeId: number | null, page: number): SearchFilter {
    const f = this.filter();
    const contaId = this.contaId();
    const category = contaId !== null ? String(contaId) : this.categoryFilter();
    const allDates = payeeId !== null || contaId !== null;
    return {
      // com o favorecido ou a conta, sem período: o link de O que o Cofre aprendeu e o do A receber contam tudo
      from: !allDates && month ? `${month}-01` : undefined,
      to: !allDates && month ? endOfMonth(month) : undefined,
      payeeId: payeeId ?? undefined,
      q: this.query().trim() || undefined,
      categoryId: category ? Number(category) : undefined,
      nature: f === 'all' || f === 'pending' || f === 'extraordinary' ? undefined : f,
      pending: f === 'pending' ? true : undefined,
      extraordinary: f === 'extraordinary' ? true : undefined,
      provisional: this.provisionalOnly() ? true : undefined,
      offset: allDates ? (page - 1) * PAGE_SIZE : undefined,
      limit: allDates ? PAGE_SIZE : undefined,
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
        this.pageRows().flatMap((r) => (r.transactionId === null ? [] : [r.transactionId])),
      );
    } else {
      this.yieldsOpen.set(true);
    }
  }

  /** O nome da conta filtrada ("Ana e Bruno"), das contas carregadas. */
  protected readonly contaLabel = computed(() => this.accounts.label(this.contaId()) || 'conta');

  /** Tira o filtro de favorecido ou de conta e volta à lista do mês. */
  protected clearPayee(): void {
    void this.router.navigate(['/transacoes']);
  }

  /** Tira o "Pendentes no banco" e fica no mês, com o resto da URL. */
  protected clearProvisional(): void {
    void this.router.navigate([], { queryParams: { provisorios: null }, queryParamsHandling: 'merge' });
  }

  /** A categoria escolhida: marca a opção quando as opções chegam depois do `?categoria=`. */
  protected isCategory(id: number): boolean {
    return this.categoryFilter() === String(id);
  }

  protected onCategory(event: Event): void {
    this.categoryFilter.set((event.target as HTMLSelectElement).value);
  }
}
