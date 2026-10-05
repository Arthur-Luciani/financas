import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { OverviewStore } from '../overview/overview-store';
import { capitalize, formatBrl, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { EmptyState } from '../shared/ui/empty-state';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { ImportDialogStore } from '../statement/import-dialog';
import { Amount, TrendApi, TrendCategory, TrendPayee, Trends } from './trend-api';
import { Comparison, SpendView, baseLabel, changeLabel, compare, pick, previousImported, sortedCategories } from './trends';

/** Uma barra da linha: altura na escala da propria linha; null = mes sem extrato. */
interface Spark {
  period: string;
  value: number | null;
  height: number;
}

interface Row {
  key: string;
  name: string;
  sparks: Spark[];
  comparison: Comparison;
  tag: string;
}

/** Quantos favorecidos aparecem em "quem mais pesa". */
const TOP_PAYEES = 5;

/**
 * Tendencias (ADR-0013): o gasto entre meses. No topo, os meses lado a lado (gasto,
 * entradas, sobrou); embaixo, cada categoria com uma barra por mes, o ultimo mes, a media
 * dos anteriores e a variacao. Abrir uma categoria mostra as subcategorias e quem mais pesa.
 */
@Component({
  selector: 'app-trends-page',
  imports: [NgTemplateOutlet, RouterLink, MonthSwitcher, PageHeader, EmptyState, Money, Segmented, Skeleton, Tag],
  templateUrl: './trends-page.html',
  styleUrl: './trends-page.css',
})
export class TrendsPage {
  protected readonly windows: SegmentOption<'6' | '12'>[] = [
    { id: '6', label: '6 meses' },
    { id: '12', label: '12 meses' },
  ];
  protected readonly spendViews: SegmentOption<SpendView>[] = [
    { id: 'daily', label: 'Dia a dia' },
    { id: 'all', label: 'Com extraordinários' },
  ];

  private readonly api = inject(TrendApi);
  protected readonly overview = inject(OverviewStore);
  protected readonly importDialog = inject(ImportDialogStore);

  /** Parametro de rota `:period`: o ultimo mes da janela; sem ele, o ultimo importado. */
  readonly period = input<string>();

  protected readonly size = signal<'6' | '12'>('6');
  protected readonly view = signal<SpendView>('daily');
  protected readonly data = signal<Trends | null>(null);
  protected readonly open = signal<number | null | undefined>(undefined);

  protected readonly end = computed(() => this.period() ?? this.overview.overview()?.latest ?? null);
  protected readonly nothingImported = computed(() => this.overview.overview()?.latest === null);

  protected readonly months = computed(() => this.data()?.months ?? []);
  protected readonly importedCount = computed(() => this.months().filter((m) => m.imported).length);
  /** O mes antes do ultimo com extrato (para "contra julho" quando a base e um mes so). */
  private readonly previousName = computed(() => {
    const t = this.data();
    return t ? previousImported(t, monthName) : null;
  });

  /** As colunas do topo: a barra do gasto na escala do maior mes. */
  protected readonly columns = computed(() => {
    const view = this.view();
    const months = this.months();
    const max = Math.max(0, ...months.map((m) => (m.imported ? (pick(m.spent, view) ?? 0) : 0)));
    return months.map((m, i) => {
      const spent = pick(m.spent, view) ?? 0;
      return {
        month: m,
        spent,
        left: m.income - spent,
        height: max > 0 ? Math.max(2, (spent / max) * 100) : 0,
        label: capitalize(monthName(m.period)).slice(0, 3),
        last: i === months.length - 1,
      };
    });
  });

  protected readonly rows = computed(() => {
    const t = this.data();
    return t ? sortedCategories(t, this.view()).map((c) => ({ category: c, row: this.row(String(c.categoryId), c.name, c.values) })) : [];
  });

  protected readonly baseText = computed(() => {
    const months = this.months();
    const c = compare(months.map((m) => (m.imported ? m.spent : null)), this.view());
    return baseLabel(c, this.previousName());
  });

  protected readonly brl = formatBrl;
  protected readonly monthName = monthName;

  constructor() {
    effect((onCleanup) => {
      const end = this.end();
      const size = Number(this.size());
      this.overview.overview();
      if (!this.overview.loaded() || !end) {
        return;
      }
      const sub = this.api.get(end, size).subscribe((d) => this.data.set(d));
      onCleanup(() => sub.unsubscribe());
    });
  }

  protected toggle(categoryId: number | null): void {
    this.open.set(this.open() === categoryId ? undefined : categoryId);
  }

  /** As subcategorias de uma categoria, no mesmo formato (so quando ha mais de uma parte). */
  protected parts(c: TrendCategory): Row[] {
    const view = this.view();
    return c.parts.length < 2
      ? []
      : c.parts
          .filter((p) => p.values.some((v) => (pick(v, view) ?? 0) > 0))
          .map((p) => this.row(String(p.subcategoryId), p.name, p.values));
  }

  /** Quem mais pesa na categoria, na visao escolhida. */
  protected payees(c: TrendCategory): { payee: TrendPayee; total: number; perMonth: number }[] {
    const view = this.view();
    const months = Math.max(1, this.importedCount());
    return c.payees
      .map((payee) => ({ payee, total: pick(payee.total, view) ?? 0 }))
      .filter((p) => p.total > 0)
      .sort((a, b) => b.total - a.total)
      .slice(0, TOP_PAYEES)
      .map((p) => ({ ...p, perMonth: p.total / months }));
  }

  /** "aparece em 4 de 6 meses" (os meses com extrato da janela). */
  protected presence(p: TrendPayee): string {
    const total = this.importedCount();
    return p.months === total ? (total === 1 ? 'no mês' : `todos os ${total} meses`) : `${p.months} de ${total} meses`;
  }

  /** Relevante: vinho quando sobe (ou e nova), verde quando cai; senao, discreta. */
  protected changeClass(c: Comparison): string {
    if (!c.relevant) {
      return 'change muted';
    }
    return c.isNew || (c.diff ?? 0) > 0 ? 'change up' : 'change down';
  }

  /** "R$ 400,00 acima da média" (no balao da etiqueta). */
  protected diffTitle(c: Comparison): string {
    const diff = c.diff ?? 0;
    return formatBrl(Math.abs(diff)) + (diff >= 0 ? ' acima' : ' abaixo') + ' da média';
  }

  protected title(name: string, s: Spark): string {
    return `${name} · ${capitalize(monthName(s.period))}: ` + (s.value === null ? 'sem extrato' : formatBrl(s.value));
  }

  private row(key: string, name: string, values: (Amount | null)[]): Row {
    const view = this.view();
    const months = this.months();
    const picked = values.map((v) => pick(v, view));
    const max = Math.max(0, ...picked.map((v) => v ?? 0));
    const comparison = compare(values, view);
    return {
      key,
      name,
      sparks: picked.map((value, i) => ({
        period: months[i]?.period ?? '',
        value,
        height: value === null || max <= 0 ? 0 : Math.max(value > 0 ? 6 : 0, (value / max) * 100),
      })),
      comparison,
      tag: changeLabel(comparison),
    };
  }
}
