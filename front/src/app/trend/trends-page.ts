import { NgTemplateOutlet } from '@angular/common';
import { Component, computed, effect, inject, input, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AccountStore } from '../ledger/account-store';
import { InsightsApi } from '../api/insights-api';
import { CategoryTrend, Comparison, PartTrend, Trends } from '../api/types';
import { centsSum } from '../ledger/transactions';
import { OverviewStore } from '../shared/overview-store';
import { Viewport } from '../shared/viewport';
import { capitalize, formatBrl, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { NoBankData } from '../shared/ui/no-bank-data';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { SpendView, baseLabel, changeLabel, comparisonOf, pick, previousCovered, sortedCategories } from '../shared/trends';

/** Uma barra da linha: altura na escala da própria linha; null = mês sem cobertura. */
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
 * Tendências (ADR-0013, sobre o Livro): o gasto entre meses. No topo, os meses lado a lado (gasto,
 * entradas, sobrou); embaixo, cada categoria com uma barra por mês, o último mês, a média dos
 * anteriores cobertos e a variação (prontas do back). Mês sem cobertura fica nulo e fora das
 * médias; o mês em andamento aparece marcado. Abrir uma categoria mostra as subcategorias e quem
 * mais pesa.
 */
@Component({
  selector: 'app-trends-page',
  imports: [NgTemplateOutlet, RouterLink, MonthSwitcher, PageHeader, NoBankData, Money, Segmented, Skeleton, Tag],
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
    { id: 'all', label: 'Com fora da rotina' },
  ];

  private readonly api = inject(InsightsApi);
  protected readonly overview = inject(OverviewStore);
  protected readonly accounts = inject(AccountStore);
  /** no celular, os meses em lista (sem as colunas lado a lado) */
  protected readonly phone = inject(Viewport).phone;

  /** Parâmetro de rota `:period`: o último mês da janela; sem ele, o último mês fechado com dado. */
  readonly period = input<string>();

  protected readonly size = signal<'6' | '12'>('6');
  protected readonly view = signal<SpendView>('daily');
  protected readonly data = signal<Trends | null>(null);
  protected readonly open = signal<number | null | undefined>(undefined);

  protected readonly noData = computed(() => this.overview.loaded() && this.overview.lastMonth() === null);

  protected readonly months = computed(() => this.data()?.months ?? []);
  protected readonly coveredCount = computed(() => this.months().filter((m) => m.coverage === 'COVERED' && !m.inProgress).length);
  /** O mês coberto antes do último (para "contra julho" quando a base é um mês só). */
  private readonly previousName = computed(() => {
    const t = this.data();
    return t ? previousCovered(t, monthName) : null;
  });

  /** As colunas do topo: a barra do gasto na escala do maior mês. */
  protected readonly columns = computed(() => {
    const view = this.view();
    const months = this.months();
    const max = Math.max(0, ...months.map((m) => (m.coverage !== 'NONE' ? (pick(m.spent, view) ?? 0) : 0)));
    return months.map((m, i) => {
      const spent = pick(m.spent, view) ?? 0;
      return {
        month: m,
        hasData: m.coverage !== 'NONE',
        spent,
        income: m.income ?? 0,
        left: centsSum([m.income ?? 0, -spent]),
        height: max > 0 ? Math.max(2, (spent / max) * 100) : 0,
        label: capitalize(monthName(m.period)).slice(0, 3),
        last: i === months.length - 1,
      };
    });
  });

  protected readonly rows = computed(() => {
    const t = this.data();
    return t
      ? sortedCategories(t, this.view()).map((c) => ({
          category: c,
          row: this.row(String(c.accountId), this.accounts.categoryLabel(c.accountId), c),
        }))
      : [];
  });

  /** "média de 5 meses", "julho": contra o que o último mês é comparado. */
  protected readonly baseText = computed(() => {
    const before = this.months()
      .slice(0, -1)
      .filter((m) => m.coverage === 'COVERED' && !m.inProgress).length;
    return before === 0 ? '' : baseLabel({ baseMonths: before } as Comparison, this.previousName());
  });

  protected readonly brl = formatBrl;
  protected readonly monthName = monthName;

  /** O último mês dos dados por extenso; vazio quando ainda não há mês nenhum (o back manda `to` nulo). */
  protected readonly toName = computed(() => {
    const to = this.data()?.to;
    return to ? monthName(to) : '';
  });

  constructor() {
    effect((onCleanup) => {
      const end = this.period();
      const size = Number(this.size());
      this.overview.overview();
      if (!this.overview.loaded()) {
        return;
      }
      const sub = this.api.trends(size, end).subscribe((d) => this.data.set(d));
      onCleanup(() => sub.unsubscribe());
    });
  }

  protected toggle(accountId: number | null): void {
    this.open.set(this.open() === accountId ? undefined : accountId);
  }

  /** As subcategorias de uma categoria, no mesmo formato (só quando há mais de uma parte). */
  protected parts(c: CategoryTrend): Row[] {
    const view = this.view();
    return c.parts.length < 2
      ? []
      : c.parts
          .filter((p) => p.values.some((v) => (pick(v, view) ?? 0) > 0))
          .map((p) => this.row(String(p.accountId), p.accountId === null ? 'Geral' : (this.accounts.get(p.accountId)?.name ?? ''), p));
  }

  /** Quem mais pesa na categoria, na visão escolhida. */
  protected payees(c: CategoryTrend) {
    const view = this.view();
    return c.payees
      .map((payee) => ({ payee, total: pick(payee.total, view) ?? 0, perMonth: pick(payee.average, view) ?? 0 }))
      .filter((p) => p.total > 0)
      .sort((a, b) => b.total - a.total)
      .slice(0, TOP_PAYEES);
  }

  /** "aparece em 4 de 6 meses" (os meses cobertos da janela). */
  protected presence(months: number): string {
    const total = this.coveredCount();
    return months === total ? (total === 1 ? 'no mês' : `todos os ${total} meses`) : `${months} de ${total} meses`;
  }

  /** Relevante: vinho quando sobe (ou é nova), verde quando cai; senão, discreta. */
  protected changeClass(c: Comparison): string {
    if (!c.relevant) {
      return 'change muted';
    }
    return c.isNew || (c.diff ?? 0) > 0 ? 'change up' : 'change down';
  }

  /** "R$ 400,00 acima da média" (no balão da etiqueta). */
  protected diffTitle(c: Comparison): string {
    const diff = c.diff ?? 0;
    return formatBrl(Math.abs(diff)) + (diff >= 0 ? ' acima' : ' abaixo') + ' da média';
  }

  protected title(name: string, s: Spark): string {
    return `${name} · ${capitalize(monthName(s.period))}: ` + (s.value === null ? 'sem dados' : formatBrl(s.value));
  }

  private row(key: string, name: string, trend: PartTrend): Row {
    const view = this.view();
    const months = this.months();
    const picked = trend.values.map((v) => pick(v, view));
    const max = Math.max(0, ...picked.map((v) => v ?? 0));
    const comparison = comparisonOf(trend, view);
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
