import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { OverviewStore } from '../overview/overview-store';
import { capitalize, formatBrl, formatDayMonth, formatMoney, formatPeriod, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Tag } from '../shared/ui/tag';
import { ImportDialogStore } from '../statement/import-dialog';
import { KIND_LABELS, MonthSummary, Transaction, TransactionApi, payee, renamedFrom } from './transaction-api';
import { TransactionDrawerStore } from './transaction-drawer';
import { Skeleton } from '../shared/ui/skeleton';
import { TrendApi, Trends } from '../trend/trend-api';
import { highlightText, highlights, previousImported } from '../trend/trends';

/** Tons das categorias na barra empilhada, do maior gasto para o menor. */
const SHADES = [1, 2, 3, 4, 5, 6, 7].map((i) => `var(--chart-${i})`);
const UNCATEGORIZED = 'var(--chart-uncategorized)';

/**
 * A tela inicial: para onde foi o dinheiro no mes. Tarefas do mes (revisar, importar),
 * gasto do dia a dia com a barra por categoria, entradas e saldo, e o detalhe por
 * categoria/subcategoria. Clicar numa transacao abre a sidebar de correcao.
 */
@Component({
  selector: 'app-month-page',
  imports: [NgTemplateOutlet, RouterLink, MonthSwitcher, PageHeader, EmptyState, Money, Segmented, Tag, Skeleton],
  templateUrl: './month-page.html',
  styleUrl: './month-page.css',
})
export class MonthPage {
  /** "Dia a dia | Com extraordinarios" (visao das categorias) */
  protected readonly spendViews: SegmentOption<'daily' | 'all'>[] = [
    { id: 'daily', label: 'Dia a dia' },
    { id: 'all', label: 'Com extraordinários' },
  ];

  private readonly api = inject(TransactionApi);
  private readonly trendApi = inject(TrendApi);
  private readonly router = inject(Router);
  protected readonly overview = inject(OverviewStore);
  protected readonly importDialog = inject(ImportDialogStore);
  protected readonly drawer = inject(TransactionDrawerStore);

  /** Parametro de rota `:period` ("2026-08"); sem ele, o ultimo mes importado. */
  readonly period = input<string>();

  protected readonly month = computed(() => this.period() ?? this.overview.overview()?.latest ?? null);
  protected readonly summary = signal<MonthSummary | null>(null);
  /** Os 6 meses ate este, para os destaques (ADR-0013, item 7). */
  private readonly trends = signal<Trends | null>(null);
  protected readonly loading = signal(true);
  protected readonly withExtraordinary = signal(false);
  protected readonly openGroup = signal<number | null | undefined>(undefined);
  protected readonly openPart = signal<string | null>(null);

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

  /** Quanto foi extraordinario no mes (0 se nada). */
  protected readonly extraordinaryTotal = computed(() => {
    const s = this.summary();
    return s ? s.spent - s.spentWithoutExtraordinary : 0;
  });

  /**
   * A cor de cada categoria, fixa no mes: pela ordem do gasto do dia a dia (a maior leva a
   * primeira cor), e as que so tem extraordinario vem depois. A faixa do gasto e as barras
   * "Por categoria" usam a mesma, com ou sem extraordinarios.
   */
  private readonly colors = computed(() => {
    const map = new Map<number | null, string>();
    const s = this.summary();
    if (!s) {
      return map;
    }
    let shade = 0;
    [...s.categories]
      .sort((a, b) => b.totalWithoutExtraordinary - a.totalWithoutExtraordinary || b.total - a.total)
      .forEach((g) => map.set(g.categoryId, g.categoryId === null ? UNCATEGORIZED : SHADES[Math.min(shade++, SHADES.length - 1)]));
    return map;
  });

  /** Faixa do gasto do dia a dia por categoria (acompanha o numero grande, que e o dia a dia). */
  protected readonly segments = computed(() => {
    const s = this.summary();
    const base = s?.spentWithoutExtraordinary ?? 0;
    if (!s || base <= 0) {
      return [];
    }
    const colors = this.colors();
    return s.categories
      .map((g) => ({ g, value: g.totalWithoutExtraordinary }))
      .filter((x) => x.value > 0)
      .sort((a, b) => b.value - a.value)
      .map(({ g, value }) => {
        const color = colors.get(g.categoryId) ?? UNCATEGORIZED;
        return {
          name: g.name,
          value,
          share: Math.round((value / base) * 100),
          color,
          swatch: g.categoryId === null ? 'var(--ink-faint)' : color,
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
    const colors = this.colors();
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
        color: colors.get(r.group.categoryId) ?? UNCATEGORIZED,
        width: Math.max(0, (r.value / max) * 100),
        share: base > 0 ? Math.round((r.value / base) * 100) : 0,
        parts: parts.map((p) => ({ ...p, width: partMax > 0 ? Math.max(0, (p.value / partMax) * 100) : 0 })),
        count: parts.reduce((n, p) => n + p.transactions.length, 0),
        /** so mostra o nivel de subcategoria quando ha alguma subcategoria usada */
        showParts: parts.some((p) => p.part.subcategoryId !== null),
      };
    });
  });

  /**
   * O que fugiu do normal neste mes, no dia a dia: ate 3 categorias com variacao relevante
   * contra a media dos meses anteriores.
   */
  protected readonly highlights = computed(() => {
    const t = this.trends();
    if (!t || t.to !== this.month()) {
      return [];
    }
    const previous = previousImported(t, monthName);
    return highlights(t, 'daily').map((h) => ({
      ...h,
      text: highlightText(h.comparison, previous),
      up: h.comparison.isNew || (h.comparison.diff ?? 0) > 0,
    }));
  });

  protected readonly payee = payee;
  protected readonly renamedFrom = renamedFrom;
  protected readonly brl = formatBrl;
  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly monthName = monthName;
  protected readonly capitalize = capitalize;

  constructor() {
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
      const t = this.trendApi.get(month, 6).subscribe((trends) => this.trends.set(trends));
      onCleanup(() => {
        s.unsubscribe();
        t.unsubscribe();
      });
    });
  }

  /** Tipado para o `ng-template` da linha de transacao (onde o contexto e `any`). */
  protected kindLabel(t: Transaction): string {
    return KIND_LABELS[t.kind];
  }

  protected review(): void {
    const m = this.month();
    void this.router.navigate(m ? ['/revisar', m] : ['/revisar']);
  }

  protected toggleGroup(categoryId: number | null): void {
    this.openGroup.set(this.openGroup() === categoryId ? undefined : categoryId);
    this.openPart.set(null);
  }

  protected togglePart(key: string): void {
    this.openPart.set(this.openPart() === key ? null : key);
  }
}
