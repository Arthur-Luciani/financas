import { NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, computed, effect, inject, input, signal, untracked } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AccountStore } from '../ledger/account-store';
import { InsightsApi } from '../api/insights-api';
import { Month, MonthGroup, MonthLine, Trends } from '../api/types';
import { centsSum, channelLabel } from '../ledger/transactions';
import { OverviewStore } from '../shared/overview-store';
import { capitalize, formatBrl, formatDayMonth, formatMoney, formatPeriod, monthName } from '../shared/format';
import { MonthSwitcher } from '../shared/month-switcher';
import { EmptyState } from '../shared/ui/empty-state';
import { NoBankData } from '../shared/ui/no-bank-data';
import { Money } from '../shared/ui/money';
import { PageHeader } from '../shared/ui/page-header';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { highlightText, highlights, previousCovered } from '../shared/trends';
import { Viewport } from '../shared/viewport';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { afterEachStep, arrowKey, revealActive } from '../shared/list-panel';

/** Tons das categorias na barra empilhada, do maior gasto para o menor. */
const SHADES = [1, 2, 3, 4, 5, 6, 7].map((i) => `var(--chart-${i})`);
const UNCATEGORIZED = 'var(--chart-uncategorized)';

/**
 * Para onde foi o dinheiro no mês (pela data da operação): o gasto do dia a dia com a barra por
 * categoria, os extraordinários, as entradas por categoria, o "Sobrou" e o detalhe por
 * categoria e subcategoria. Transferências e estornos ficam fora; o reembolso abate o gasto da
 * categoria. Clicar numa transação abre a sidebar de correção.
 */
@Component({
  selector: 'app-month-page',
  imports: [NgTemplateOutlet, RouterLink, MonthSwitcher, PageHeader, EmptyState, NoBankData, Money, Segmented, Tag, Skeleton],
  templateUrl: './month-page.html',
  styleUrl: './month-page.css',
})
export class MonthPage {
  /** "Dia a dia | Com fora da rotina" (visão das categorias) */
  protected readonly spendViews: SegmentOption<'daily' | 'all'>[] = [
    { id: 'daily', label: 'Dia a dia' },
    { id: 'all', label: 'Com fora da rotina' },
  ];

  private readonly api = inject(InsightsApi);
  /** No celular, a ordem do protótipo (#627): dia a dia e sobrou em cima. */
  protected readonly phone = inject(Viewport).phone;
  protected readonly overview = inject(OverviewStore);
  protected readonly accounts = inject(AccountStore);
  protected readonly drawer = inject(TransactionDrawerStore);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** Parâmetro de rota `:period` ("2026-08"); sem ele, o último mês com dado. */
  readonly period = input<string>();

  protected readonly month = computed(() => this.period() ?? this.overview.lastMonth());
  protected readonly summary = signal<Month | null>(null);
  /** Os 6 meses até este, para os destaques (ADR-0013, item 7). */
  private readonly trends = signal<Trends | null>(null);
  protected readonly loading = signal(true);
  protected readonly withExtraordinary = signal(false);
  protected readonly openGroup = signal<number | null | undefined>(undefined);
  protected readonly openPart = signal<string | null>(null);
  /**
   * As transações recorrentes do mês (as `occurrences` de `GET /api/recurring?period=`), para a etiqueta "recorrente"
   * na categoria aberta. Só se pede quando uma categoria abre, uma vez por mês.
   */
  private readonly recurring = signal<{ month: string; source: unknown; categories: ReadonlyMap<number, number | null> } | null>(null);

  protected readonly title = computed(() => {
    const m = this.month();
    return m ? formatPeriod(m) : 'Cofre';
  });
  /** Nada chegou do banco ainda. */
  protected readonly noData = computed(() => this.overview.loaded() && this.overview.lastMonth() === null);
  protected readonly isEmpty = computed(() => {
    const s = this.summary();
    return !!s && s.spending.length === 0 && s.incomes.length === 0 && s.pendingCount === 0;
  });

  protected readonly pending = computed(() => {
    const m = this.month();
    return m ? this.overview.pendingIn(m) : null;
  });

  /** Quanto foi extraordinário no mês (0 se nada). */
  protected readonly extraordinaryTotal = computed(() => {
    const s = this.summary();
    return s ? centsSum([s.spent.total, -s.spent.dayToDay]) : 0;
  });

  protected readonly hasExtraordinary = computed(() => this.extraordinaryTotal() !== 0);

  /** O que sobrou no dia a dia: entradas − gasto sem os extraordinários. */
  protected readonly leftDayToDay = computed(() => {
    const s = this.summary();
    return s ? centsSum([s.income, -s.spent.dayToDay]) : 0;
  });

  /**
   * A cor de cada categoria, fixa no mês: pela ordem do gasto do dia a dia (a maior leva a
   * primeira cor), e as que só têm extraordinário vêm depois. A faixa do gasto e as barras "Por
   * categoria" usam a mesma, com ou sem extraordinários.
   */
  private readonly colors = computed(() => {
    const map = new Map<number | null, string>();
    const s = this.summary();
    if (!s) {
      return map;
    }
    let shade = 0;
    [...s.spending]
      .sort((a, b) => b.totals.dayToDay - a.totals.dayToDay || b.totals.total - a.totals.total)
      .forEach((g) => map.set(g.accountId, g.accountId === null ? UNCATEGORIZED : SHADES[Math.min(shade++, SHADES.length - 1)]));
    return map;
  });

  /** Faixa do gasto do dia a dia por categoria (acompanha o número grande, que é o dia a dia). */
  protected readonly segments = computed(() => {
    const s = this.summary();
    const base = s?.spent.dayToDay ?? 0;
    if (!s || base <= 0) {
      return [];
    }
    const colors = this.colors();
    return s.spending
      .map((g) => ({ g, value: g.totals.dayToDay }))
      .filter((x) => x.value > 0)
      .sort((a, b) => b.value - a.value)
      .map(({ g, value }) => {
        const color = colors.get(g.accountId) ?? UNCATEGORIZED;
        return {
          key: String(g.accountId),
          name: this.groupName(g),
          value,
          share: Math.round((value / base) * 100),
          color,
          swatch: g.accountId === null ? 'var(--ink-faint)' : color,
        };
      });
  });

  /** Entradas por categoria (Receitas, Rendimentos, Salário…), da maior para a menor. */
  protected readonly incomeRows = computed(() =>
    [...(this.summary()?.incomes ?? [])]
      .sort((a, b) => b.totals.total - a.totals.total)
      .map((g) => {
        const count = g.parts.reduce((n, p) => n + p.lines.length, 0);
        return {
          key: String(g.accountId),
          label: `${this.groupName(g)} · ${count} ${count === 1 ? 'lançamento' : 'lançamentos'}`,
          value: g.totals.total,
        };
      }),
  );

  protected readonly bars = computed(() => {
    const s = this.summary();
    if (!s) {
      return [];
    }
    const all = this.withExtraordinary();
    const base = all ? s.spent.total : s.spent.dayToDay;
    const rows = s.spending
      .map((g) => ({ group: g, name: this.groupName(g), value: all ? g.totals.total : g.totals.dayToDay }))
      .filter((r) => r.value !== 0)
      .sort((a, b) => b.value - a.value);
    const max = rows.length ? Math.max(...rows.map((r) => r.value)) : 1;
    const colors = this.colors();
    return rows.map((r) => {
      const parts = r.group.parts
        .map((p) => ({
          name: p.accountId === null ? 'Geral' : (this.accounts.get(p.accountId)?.name ?? ''),
          key: `${r.group.accountId}|${p.accountId}`,
          accountId: p.accountId,
          value: all ? p.totals.total : p.totals.dayToDay,
          lines: all ? p.lines : p.lines.filter((l) => !l.extraordinary),
        }))
        .filter((p) => p.lines.length > 0)
        .sort((a, b) => b.value - a.value)
        .map((p) => ({ ...p, ids: p.lines.map((l) => l.transactionId) }));
      const partMax = parts.length ? Math.max(...parts.map((p) => p.value)) : 1;
      return {
        ...r,
        color: colors.get(r.group.accountId) ?? UNCATEGORIZED,
        width: Math.max(0, (r.value / max) * 100),
        share: base > 0 ? Math.round((r.value / base) * 100) : 0,
        parts: parts.map((p) => ({ ...p, width: partMax > 0 ? Math.max(0, (p.value / partMax) * 100) : 0 })),
        count: parts.reduce((n, p) => n + p.lines.length, 0),
        /** as transações do grupo na ordem da tela, para o ↑ e o ↓ do painel */
        ids: parts.flatMap((p) => p.ids),
        /** só mostra o nível de subcategoria quando há alguma subcategoria usada */
        showParts: parts.some((p) => p.accountId !== null),
      };
    });
  });

  /**
   * O que fugiu do normal neste mês, no dia a dia: até 3 categorias com variação relevante contra
   * a média dos meses anteriores cobertos.
   */
  protected readonly highlights = computed(() => {
    const t = this.trends();
    if (!t || t.to !== this.month()) {
      return [];
    }
    const previous = previousCovered(t, monthName);
    return highlights(t, 'daily').map((h) => ({
      ...h,
      name: this.accounts.label(h.accountId),
      text: highlightText(h.comparison, previous),
      up: h.comparison.isNew || (h.comparison.diff ?? 0) > 0,
    }));
  });

  /** O mês cujos recorrentes a tela quer: o aberto, quando alguma categoria está aberta. */
  private readonly recurringFor = computed(() => (this.openGroup() === undefined ? null : this.month()));

  /**
   * As transações recorrentes do mês aberto, cada uma com a categoria do recorrente dela (vazio enquanto não chegaram,
   * ou se são de outro mês).
   */
  private readonly recurringCategories = computed<ReadonlyMap<number, number | null>>(() => {
    const r = this.recurring();
    return r && r.month === this.month() ? r.categories : new Map();
  });

  protected readonly brl = formatBrl;
  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly monthName = monthName;
  protected readonly capitalize = capitalize;

  constructor() {
    // ↑/↓ no painel: a lista rola o mínimo para a transação aberta continuar à vista
    afterEachStep(this.drawer.reveal, () => revealActive(this.host.nativeElement, '.tx', this.drawer.revealDirection));
    // recarrega o resumo quando o mês muda e sempre que a visão geral muda (revisão, correção,
    // sincronização e desfazer chamam overview.refresh())
    effect((onCleanup) => {
      const month = this.month();
      this.overview.overview();
      if (!month) {
        this.loading.set(!this.overview.loaded());
        return;
      }
      const s = this.api.month(month).subscribe((summary) => {
        this.summary.set(summary);
        this.loading.set(false);
      });
      const t = this.api.trends(6, month).subscribe((trends) => this.trends.set(trends));
      onCleanup(() => {
        s.unsubscribe();
        t.unsubscribe();
      });
    });
    // a etiqueta "recorrente": a consulta sai só quando uma categoria abre, e uma vez por mês (trocar de categoria
    // não muda o `recurringFor`, e o mês que já veio não se pede de novo)
    effect((onCleanup) => {
      const month = this.recurringFor();
      // uma correção, um desfazer ou uma sincronização mudam a visão geral: aí os recorrentes se pedem de novo
      const source = this.overview.overview();
      const current = untracked(this.recurring);
      if (!month || (current?.month === month && current.source === source)) {
        return;
      }
      const sub = this.api.recurring(month).subscribe({
        next: (r) =>
          this.recurring.set({
            month,
            source,
            categories: new Map(r.items.flatMap((i) => i.occurrences.map((o) => [o.transactionId, i.categoryId] as const))),
          }),
        // sem a etiqueta, o Mês continua inteiro
        error: () => undefined,
      });
      onCleanup(() => sub.unsubscribe());
    });
  }

  /** A linha é a ocorrência de um recorrente: a etiqueta "recorrente". */
  protected isRecurring(transactionId: number): boolean {
    return this.recurringCategories().has(transactionId);
  }

  /**
   * O atalho "Recorrentes" da categoria: alguma linha dela é de um recorrente que a tela Recorrentes mostra com o
   * `?categoria=` desta categoria (a do recorrente é ela ou uma filha dela, a mesma regra do filtro de lá).
   */
  protected hasRecurring(groupId: number, ids: number[]): boolean {
    const categories = this.recurringCategories();
    return ids.some((id) => {
      const category = categories.get(id);
      return category !== undefined && category !== null && (category === groupId || this.accounts.get(category)?.parentId === groupId);
    });
  }

  protected groupName(g: MonthGroup): string {
    return this.accounts.categoryLabel(g.accountId);
  }

  /** Tipado para o `ng-template` da linha (onde o contexto é `any`). */
  protected line(l: MonthLine): MonthLine {
    return l;
  }

  /** "Pix", "Débito"…; vazio se a linha não tem meio */
  protected channel(l: MonthLine): string {
    return channelLabel(l.channel);
  }

  /**
   * ↑/↓ andam pelas linhas visíveis da lista "Por categoria" (categoria, subcategoria, transação); → expande
   * e ← fecha, e numa linha que não está aberta ← leva ao pai. O foco fica sempre na lista: ao chegar numa
   * transação, o painel passa para ela; numa categoria, o painel fica como estava.
   */
  protected onTreeKey(e: KeyboardEvent): void {
    const row = (e.target as HTMLElement | null)?.closest<HTMLElement>('.bar-btn, .part-btn, .tx');
    const arrow = arrowKey(e);
    if (!row || !arrow) {
      return;
    }
    const rows = [...(row.closest('.bars') ?? row).querySelectorAll<HTMLElement>('.bar-btn, .part-btn, .tx')];
    const at = rows.indexOf(row);
    const expanded = row.getAttribute('aria-expanded');
    let target: HTMLElement | undefined;
    if (arrow === 'down' || arrow === 'up') {
      target = rows[at + (arrow === 'down' ? 1 : -1)];
    } else if (arrow === 'right') {
      if (expanded !== 'false') {
        return;
      }
      row.click();
    } else if (expanded === 'true') {
      row.click();
    } else {
      const bar = row.closest('.bar-row')?.querySelector<HTMLElement>('.bar-btn');
      const part = row.closest('.part-txs')?.previousElementSibling;
      target = part instanceof HTMLElement ? part : bar === row ? undefined : (bar ?? undefined);
    }
    e.preventDefault();
    target?.focus();
    if (target?.classList.contains('tx')) {
      target.click();
    }
  }

  protected toggleGroup(accountId: number | null): void {
    this.openGroup.set(this.openGroup() === accountId ? undefined : accountId);
    this.openPart.set(null);
  }

  protected togglePart(key: string): void {
    this.openPart.set(this.openPart() === key ? null : key);
  }
}
