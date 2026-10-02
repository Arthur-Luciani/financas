import { Component, computed, effect, inject, input, signal } from '@angular/core';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { formatBrl, formatDayMonth, formatMoneyRaw, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { ChipOption, Chips } from '../shared/ui/chips';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SearchField } from '../shared/ui/search-field';
import { Tag, TagTone } from '../shared/ui/tag';
import { KIND_LABELS, Transaction, TransactionApi, payee, renamedFrom } from './transaction-api';
import { TransactionDrawerStore } from './transaction-drawer';
import { TransactionClass, categoryPill, classify } from './transaction-view';
import { Skeleton } from '../shared/ui/skeleton';

type Filter = 'all' | 'spending' | 'pending' | 'extraordinary' | 'income' | 'not-spending';

interface Row {
  key: string;
  date: string;
  kind: string;
  payee: string;
  /** favorecido do extrato, quando a transacao tem outro nome */
  original: string | null;
  extraordinary: boolean;
  note: string | null;
  pill: string;
  pillTone: TagTone;
  cls: TransactionClass;
  amount: number;
  transaction: Transaction | null;
}

/** A cor da etiqueta da categoria pelo que a transacao e no mes. */
const PILL_TONES: Record<TransactionClass, TagTone> = {
  expense: 'category',
  pending: 'pending',
  income: 'ok',
  refund: 'neutral',
  'not-spending': 'neutral',
};

const FILTERS: ChipOption<Filter>[] = [
  { id: 'all', label: 'Todas' },
  { id: 'spending', label: 'Gastos' },
  { id: 'pending', label: 'Sem categoria' },
  { id: 'extraordinary', label: 'Extraordinários' },
  { id: 'income', label: 'Entradas' },
  { id: 'not-spending', label: 'Não é gasto' },
];

/**
 * Todas as transacoes do mes, com busca (favorecido ou valor), filtro por categoria e por
 * tipo. Rendimentos aparecem somados numa linha (que abre). Clicar numa transacao abre a
 * sidebar de correcao.
 */
@Component({
  selector: 'app-transactions-page',
  imports: [MonthSwitcher, PageHeader, SearchField, Chips, EmptyState, Tag, Money, Skeleton],
  templateUrl: './transactions-page.html',
  styleUrl: './transactions-page.css',
})
export class TransactionsPage {
  private readonly api = inject(TransactionApi);
  protected readonly overview = inject(OverviewStore);
  protected readonly categories = inject(CategoryStore);
  protected readonly drawer = inject(TransactionDrawerStore);

  /** Parametro de rota `:period`; sem ele, o ultimo mes importado. */
  readonly period = input<string>();

  protected readonly month = computed(() => this.period() ?? this.overview.overview()?.latest ?? null);
  protected readonly transactions = signal<Transaction[]>([]);
  protected readonly loading = signal(true);
  protected readonly query = signal('');
  protected readonly filter = signal<Filter>('all');
  /** '' = todas; 'pending' = sem categoria; senao o id da categoria (topo inclui as subcategorias) */
  protected readonly categoryFilter = signal('');
  protected readonly yieldsOpen = signal(false);

  protected readonly filters = FILTERS;
  protected readonly missing = computed(() => {
    const m = this.month();
    return !!m && this.overview.isMissing(m);
  });

  protected readonly filtered = computed(() => {
    const q = this.query().trim().toLowerCase();
    const f = this.filter();
    const cat = this.categoryFilter();
    return this.transactions().filter((t) => {
      const cls = this.classOf(t);
      if (f === 'spending' && !((cls === 'expense' || cls === 'pending') && t.amount < 0)) return false;
      if (f === 'pending' && cls !== 'pending') return false;
      if (f === 'extraordinary' && !t.extraordinary) return false;
      if (f === 'income' && cls !== 'income') return false;
      if (f === 'not-spending' && !(cls === 'income' || cls === 'refund' || cls === 'not-spending')) return false;
      if (cat === 'pending' && cls !== 'pending') return false;
      if (cat && cat !== 'pending') {
        const c = this.categories.get(t.categoryId);
        const id = Number(cat);
        if (!c || (c.id !== id && c.parentId !== id)) return false;
      }
      if (q && !(payee(t).toLowerCase().includes(q) || t.originalName.toLowerCase().includes(q) || (t.note ?? '').toLowerCase().includes(q) || formatMoneyRaw(t.amount).includes(q))) return false;
      return true;
    });
  });

  protected readonly spentInView = computed(() =>
    this.filtered()
      .filter((t) => {
        const cls = this.classOf(t);
        return (cls === 'expense' || cls === 'pending') && t.amount < 0;
      })
      .reduce((sum, t) => sum - t.amount, 0),
  );

  /** Linhas da lista; sem busca, os rendimentos viram uma linha so (que abre). */
  protected readonly rows = computed<Row[]>(() => {
    const list = this.filtered();
    const collapse = !this.query().trim() && !this.yieldsOpen();
    const yields = list.filter((t) => t.kind === 'INVESTMENT_YIELD');
    const rows: Row[] = [];
    let yieldsAdded = false;
    for (const t of list) {
      if (collapse && t.kind === 'INVESTMENT_YIELD' && yields.length > 1) {
        if (!yieldsAdded) {
          yieldsAdded = true;
          const total = yields.reduce((sum, y) => sum + y.amount, 0);
          rows.push({
            key: 'yields',
            date: 'mês',
            kind: `${yields.length} lançamentos`,
            payee: 'Rendimento da aplicação ▸',
            original: null,
            extraordinary: false,
            note: null,
            pill: 'Entrada',
            pillTone: 'ok',
            cls: 'income',
            amount: total,
            transaction: null,
          });
        }
        continue;
      }
      const cls = this.classOf(t);
      rows.push({
        key: String(t.id),
        date: formatDayMonth(t.date),
        kind: KIND_LABELS[t.kind],
        payee: payee(t),
        original: renamedFrom(t),
        extraordinary: t.extraordinary,
        note: t.note,
        pill: categoryPill(cls, this.categories.label(t.categoryId)),
        pillTone: PILL_TONES[cls],
        cls,
        amount: t.amount,
        transaction: t,
      });
    }
    return rows;
  });

  protected readonly brl = formatBrl;
  protected readonly monthName = monthName;

  constructor() {
    this.categories.ensureLoaded();
    // recarrega quando o mes muda e quando a visao geral muda (correcao na sidebar, import)
    effect((onCleanup) => {
      const month = this.month();
      this.overview.overview();
      if (!month) {
        this.loading.set(!this.overview.loaded());
        return;
      }
      const sub = this.api.list(month).subscribe((txs) => {
        this.transactions.set(txs);
        this.loading.set(false);
      });
      onCleanup(() => sub.unsubscribe());
    });
  }

  protected open(row: Row): void {
    if (row.transaction) {
      this.drawer.open(row.transaction);
    } else {
      this.yieldsOpen.set(true);
    }
  }

  protected onCategory(event: Event): void {
    this.categoryFilter.set((event.target as HTMLSelectElement).value);
  }

  private classOf(t: Transaction): TransactionClass {
    return classify(t, this.categories.get(t.categoryId));
  }
}
