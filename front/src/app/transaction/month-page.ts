import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { CategoryStore } from '../category/category-store';
import { formatBrl, formatDayMonth, formatMoney, formatPeriod, lastClosedPeriod, shiftPeriod } from '../shared/format';
import { CategoryGroup, KIND_LABELS, MonthSummary, Transaction, TransactionApi, payee } from './transaction-api';

interface Editing {
  transaction: Transaction;
  /** categoria de topo escolhida no editor */
  topId: number | null;
  /** categoria final (topo ou subcategoria) */
  categoryId: number | null;
  extraordinary: boolean;
  updateRule: boolean;
}

/**
 * Passo 3: para onde foi o dinheiro no mes - gasto por categoria (com as subcategorias
 * dentro), com e sem extraordinarios, e correcao clicando na transacao.
 */
@Component({
  selector: 'app-month-page',
  imports: [RouterLink],
  templateUrl: './month-page.html',
  styleUrl: './month-page.css',
})
export class MonthPage {
  private readonly api = inject(TransactionApi);
  protected readonly store = inject(CategoryStore);

  /** Parametro de rota `:period` ("2026-08"); sem ele, o ultimo mes fechado. */
  readonly period = input<string>();

  protected readonly current = computed(() => this.period() ?? lastClosedPeriod());
  protected readonly summary = signal<MonthSummary | null>(null);
  protected readonly loading = signal(true);
  protected readonly withExtraordinary = signal(false);
  protected readonly openGroup = signal<number | null | undefined>(undefined);
  protected readonly editing = signal<Editing | null>(null);
  protected readonly saving = signal(false);
  private readonly reloadTick = signal(0);

  protected readonly isEmpty = computed(() => {
    const s = this.summary();
    return !!s && s.categories.length === 0 && s.incomes.length === 0 && s.pendingCount === 0;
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
          value: all ? p.total : p.totalWithoutExtraordinary,
          transactions: all ? p.transactions : p.transactions.filter((t) => !t.extraordinary),
        }))
        .filter((p) => p.transactions.length > 0)
        .sort((a, b) => b.value - a.value);
      return {
        ...r,
        width: Math.max(0, (r.value / max) * 100),
        share: base > 0 ? Math.round((r.value / base) * 100) : 0,
        parts,
        /** so mostra o nivel de subcategoria quando ha alguma subcategoria usada */
        showParts: parts.some((p) => p.part.subcategoryId !== null),
      };
    });
  });

  protected readonly extraordinaryCount = computed(
    () =>
      this.summary()
        ?.categories.flatMap((g) => g.parts.flatMap((p) => p.transactions))
        .filter((t) => t.extraordinary).length ?? 0,
  );

  /** Subcategorias ativas da categoria de topo escolhida no editor. */
  protected readonly editingChildren = computed(() => {
    const topId = this.editing()?.topId;
    return this.store.tree().find((n) => n.category.id === topId)?.children ?? [];
  });

  protected readonly label = computed(() => formatPeriod(this.current()));
  protected readonly previous = computed(() => shiftPeriod(this.current(), -1));
  protected readonly next = computed(() => shiftPeriod(this.current(), 1));

  protected readonly kindLabels = KIND_LABELS;
  protected readonly payee = payee;
  protected readonly brl = formatBrl;
  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly periodLabel = formatPeriod;

  constructor() {
    this.store.ensureLoaded();
    effect((onCleanup) => {
      const period = this.current();
      this.reloadTick();
      const s = this.api.summary(period).subscribe((summary) => {
        this.summary.set(summary);
        this.loading.set(false);
      });
      onCleanup(() => s.unsubscribe());
    });
  }

  protected toggleGroup(group: CategoryGroup): void {
    this.openGroup.set(this.openGroup() === group.categoryId ? undefined : group.categoryId);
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
          this.reloadTick.update((n) => n + 1);
        },
        error: () => this.saving.set(false),
      });
  }
}
