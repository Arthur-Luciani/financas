import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { Router } from '@angular/router';

import { CategoryStore } from '../category/category-store';
import { OverviewStore } from '../overview/overview-store';
import { capitalize, formatBrl, formatDayMonth, formatMoney, formatPeriod, monthName } from '../shared/format';
import { ImportDialogStore } from '../statement/import-dialog';
import { KIND_LABELS, MonthSummary, Transaction, TransactionApi, payee } from './transaction-api';

interface Editing {
  transaction: Transaction;
  /** categoria de topo escolhida no editor */
  topId: number | null;
  /** categoria final (topo ou subcategoria) */
  categoryId: number | null;
  extraordinary: boolean;
  updateRule: boolean;
}

/** Tons das categorias na barra empilhada, do maior gasto para o menor. */
const SHADES = ['#6e2a27', '#241c19', '#b8914a', '#8a5a44', '#a3978d', '#c9b89a', '#ddd2c2'];
const UNCATEGORIZED = 'repeating-linear-gradient(135deg, #a3978d 0 4px, #d9d0c5 4px 8px)';

/**
 * A tela inicial: para onde foi o dinheiro no mes. Tarefas do mes (revisar, importar),
 * gasto do dia a dia com a barra por categoria, entradas e saldo, e o detalhe por
 * categoria/subcategoria com correcao clicando na transacao.
 */
@Component({
  selector: 'app-month-page',
  imports: [NgTemplateOutlet],
  templateUrl: './month-page.html',
  styleUrl: './month-page.css',
})
export class MonthPage {
  private readonly api = inject(TransactionApi);
  private readonly router = inject(Router);
  protected readonly store = inject(CategoryStore);
  protected readonly overview = inject(OverviewStore);
  protected readonly importDialog = inject(ImportDialogStore);

  /** Parametro de rota `:period` ("2026-08"); sem ele, o ultimo mes importado. */
  readonly period = input<string>();

  protected readonly month = computed(() => this.period() ?? this.overview.overview()?.latest ?? null);
  protected readonly summary = signal<MonthSummary | null>(null);
  protected readonly loading = signal(true);
  protected readonly withExtraordinary = signal(false);
  protected readonly openGroup = signal<number | null | undefined>(undefined);
  protected readonly openPart = signal<string | null>(null);
  protected readonly editing = signal<Editing | null>(null);
  protected readonly saving = signal(false);

  protected readonly title = computed(() => {
    const m = this.month();
    return m ? formatPeriod(m) : 'Cofre';
  });
  protected readonly missing = computed(() => {
    const m = this.month();
    return !!m && this.overview.isMissing(m);
  });
  protected readonly nothingImported = computed(() => this.overview.overview()?.latest === null);
  protected readonly isEmpty = computed(() => {
    const s = this.summary();
    return !!s && s.categories.length === 0 && s.incomes.length === 0 && s.pendingCount === 0;
  });

  /** Seletor: os ultimos 6 meses (importados e buracos). */
  protected readonly months = computed(() => (this.overview.overview()?.months ?? []).slice(-6));

  protected readonly pending = computed(() => {
    const m = this.month();
    return m ? this.overview.pendingIn(m) : null;
  });
  /** Mes fechado mais recente ainda sem extrato (depois do ultimo importado). */
  protected readonly nextImport = computed(() => {
    const o = this.overview.overview();
    const next = o?.toImport.at(-1);
    return next && (!o?.latest || next > o.latest) ? next : null;
  });

  protected readonly extraordinaries = computed(() =>
    (this.summary()?.categories ?? [])
      .flatMap((g) => g.parts.flatMap((p) => p.transactions))
      .filter((t) => t.extraordinary),
  );

  /** "com 1 extraordinário (Pessoa E R$ 9.459,00)" */
  protected readonly extraordinaryLine = computed(() => {
    const xs = this.extraordinaries();
    const list = xs.map((t) => `${payee(t)} ${formatBrl(t.amount)}`).join(', ');
    return `com ${xs.length} extraordinário${xs.length > 1 ? 's' : ''} (${list})`;
  });

  /** Barra empilhada do dia a dia, por categoria. */
  protected readonly segments = computed(() => {
    const s = this.summary();
    if (!s || s.spentWithoutExtraordinary <= 0) {
      return [];
    }
    let shade = 0;
    return s.categories
      .filter((g) => g.totalWithoutExtraordinary > 0)
      .sort((a, b) => b.totalWithoutExtraordinary - a.totalWithoutExtraordinary)
      .map((g) => {
        const color = g.categoryId === null ? UNCATEGORIZED : SHADES[Math.min(shade++, SHADES.length - 1)];
        return {
          name: g.name,
          value: g.totalWithoutExtraordinary,
          share: Math.round((g.totalWithoutExtraordinary / s.spentWithoutExtraordinary) * 100),
          color,
          swatch: g.categoryId === null ? '#a3978d' : color,
        };
      });
  });

  /** Entradas: cada salario/Pix recebido numa linha, rendimentos somados numa so. */
  protected readonly incomeRows = computed(() => {
    const incomes = this.summary()?.incomes ?? [];
    const yields = incomes.filter((t) => t.kind === 'INVESTMENT_YIELD');
    const rows = incomes
      .filter((t) => t.kind !== 'INVESTMENT_YIELD')
      .map((t) => ({ label: `${formatDayMonth(t.date)} · ${payee(t)}`, value: t.amount }));
    if (yields.length > 0) {
      rows.push({
        label: `Rendimentos · ${yields.length} lançamento${yields.length > 1 ? 's' : ''}`,
        value: yields.reduce((sum, t) => sum + t.amount, 0),
      });
    }
    return rows;
  });

  protected readonly bars = computed(() => {
    const s = this.summary();
    if (!s) {
      return [];
    }
    const all = this.withExtraordinary();
    const base = all ? s.spent : s.spentWithoutExtraordinary;
    const rows = s.categories
      .map((g) => ({ group: g, value: all ? g.total : g.totalWithoutExtraordinary }))
      .filter((r) => r.value !== 0)
      .sort((a, b) => b.value - a.value);
    const max = rows.length ? Math.max(...rows.map((r) => r.value)) : 1;
    return rows.map((r) => {
      const parts = r.group.parts
        .map((p) => ({
          part: p,
          key: `${r.group.categoryId}|${p.subcategoryId}`,
          value: all ? p.total : p.totalWithoutExtraordinary,
          transactions: all ? p.transactions : p.transactions.filter((t) => !t.extraordinary),
        }))
        .filter((p) => p.transactions.length > 0)
        .sort((a, b) => b.value - a.value);
      const partMax = parts.length ? Math.max(...parts.map((p) => p.value)) : 1;
      return {
        ...r,
        width: Math.max(0, (r.value / max) * 100),
        share: base > 0 ? Math.round((r.value / base) * 100) : 0,
        parts: parts.map((p) => ({ ...p, width: partMax > 0 ? Math.max(0, (p.value / partMax) * 100) : 0 })),
        count: parts.reduce((n, p) => n + p.transactions.length, 0),
        /** so mostra o nivel de subcategoria quando ha alguma subcategoria usada */
        showParts: parts.some((p) => p.part.subcategoryId !== null),
      };
    });
  });

  /** Subcategorias ativas da categoria de topo escolhida no editor. */
  protected readonly editingChildren = computed(() => {
    const topId = this.editing()?.topId;
    return this.store.tree().find((n) => n.category.id === topId)?.children ?? [];
  });

  protected readonly payee = payee;
  protected readonly brl = formatBrl;
  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly periodLabel = formatPeriod;
  protected readonly monthName = monthName;
  protected readonly capitalize = capitalize;

  constructor() {
    this.store.ensureLoaded();
    // recarrega o resumo quando o mes muda e sempre que a visao geral muda (import,
    // revisao, correcao chamam overview.refresh())
    effect((onCleanup) => {
      const month = this.month();
      this.overview.overview();
      if (!month) {
        this.loading.set(!this.overview.loaded());
        return;
      }
      const s = this.api.summary(month).subscribe((summary) => {
        this.summary.set(summary);
        this.loading.set(false);
      });
      onCleanup(() => s.unsubscribe());
    });
  }

  /** Tipado para o `ng-template` da linha de transacao (onde o contexto e `any`). */
  protected kindLabel(t: Transaction): string {
    return KIND_LABELS[t.kind];
  }

  protected goMonth(period: string): void {
    void this.router.navigate(['/mes', period]);
  }

  protected review(): void {
    const m = this.month();
    void this.router.navigate(m ? ['/revisar', m] : ['/revisar']);
  }

  protected toggleGroup(categoryId: number | null): void {
    this.openGroup.set(this.openGroup() === categoryId ? undefined : categoryId);
    this.openPart.set(null);
    this.editing.set(null);
  }

  protected togglePart(key: string): void {
    this.openPart.set(this.openPart() === key ? null : key);
    this.editing.set(null);
  }

  protected edit(t: Transaction): void {
    if (this.editing()?.transaction.id === t.id) {
      this.editing.set(null);
      return;
    }
    const category = this.store.get(t.categoryId);
    this.editing.set({
      transaction: t,
      topId: category ? (category.parentId ?? category.id) : null,
      categoryId: t.categoryId,
      extraordinary: t.extraordinary,
      updateRule: false,
    });
  }

  /** Escolher uma categoria de topo no editor seleciona ela mesma ("geral"). */
  protected pickTop(id: number): void {
    this.patchEditing({ topId: id, categoryId: id });
  }

  protected patchEditing(change: Partial<Editing>): void {
    const e = this.editing();
    if (e) {
      this.editing.set({ ...e, ...change });
    }
  }

  protected save(): void {
    const e = this.editing();
    if (!e || e.categoryId === null || this.saving()) {
      return;
    }
    this.saving.set(true);
    this.api
      .recategorize(e.transaction.id, {
        categoryId: e.categoryId,
        extraordinary: e.extraordinary,
        updateRule: e.updateRule,
      })
      .subscribe({
        next: () => {
          this.saving.set(false);
          this.editing.set(null);
          this.overview.refresh();
        },
        error: () => this.saving.set(false),
      });
  }
}
