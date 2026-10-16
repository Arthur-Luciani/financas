import { Component, computed, inject, input } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { CoverageLevel } from '../api/types';
import { OverviewStore } from '../overview/overview-store';
import { capitalize, formatPeriod, monthName } from './format';

/** Quantos meses viram botao; os anteriores ficam na lista. */
const RECENT = 6;

/** Os meses de um ano na lista dos anteriores. */
interface OlderYear {
  year: string;
  months: { period: string; coverage: CoverageLevel }[];
}

/**
 * Seletor dos meses com dados (sem cobertura, ponto cheio; parcial, ponto vazado), para as telas
 * por mes: os ultimos {@link RECENT} viram botoes, e os anteriores ficam numa lista por ano, para
 * chegar a qualquer mes. Cada mes leva a `<base>/<mes>` (ex.: /mes/2026-08, /transacoes/2026-08).
 */
@Component({
  selector: 'app-month-switcher',
  imports: [RouterLink],
  template: `
    @if (all().length > 1) {
      <nav class="months">
        @for (m of months(); track m.period) {
          <a [routerLink]="[base(), m.period]" [class.on]="m.period === current()">
            @if (m.coverage === 'NONE') {
              <span class="missing-dot" title="Sem dados do banco"></span>
            } @else if (m.coverage === 'PARTIAL') {
              <span class="missing-dot partial" title="Só parte do mês conferida com o banco"></span>
            }
            {{ label(m.period) }}
          </a>
        }
        @if (older().length > 0) {
          <select class="select small older" aria-label="Meses anteriores" (change)="go($any($event.target).value)">
            <option value="" [selected]="olderCurrent() === ''">Anteriores…</option>
            @for (g of older(); track g.year) {
              <optgroup [label]="g.year">
                @for (m of g.months; track m.period) {
                  <option [value]="m.period" [selected]="m.period === olderCurrent()">{{ olderLabel(m) }}</option>
                }
              </optgroup>
            }
          </select>
        }
      </nav>
    }
  `,
  styles: `
    .months {
      display: flex;
      gap: 4px;
      background: var(--track);
      padding: 4px;
      border-radius: var(--radius);
      flex-wrap: wrap;
    }
    a {
      display: flex;
      align-items: center;
      gap: 7px;
      border-radius: var(--radius);
      padding: 8px 14px;
      font-size: 14px;
      font-weight: 600;
      color: var(--ink-soft);
      transition: background-color var(--dur) var(--ease), color var(--dur) var(--ease);
      text-decoration: none;
    }
    a:hover {
      color: var(--ink);
    }
    a.on {
      background: var(--surface);
      color: var(--ink);
      box-shadow: 0 1px 3px rgba(36, 28, 25, 0.1);
    }
    .missing-dot {
      width: 6px;
      height: 6px;
      border-radius: 50%;
      background: var(--warn-dot);
    }
    .older {
      align-self: center;
      width: auto;
      margin-left: 4px;
    }
    .missing-dot.partial {
      background: transparent;
      border: 1.5px solid var(--warn-dot);
    }
  `,
})
export class MonthSwitcher {
  private readonly overview = inject(OverviewStore);
  private readonly router = inject(Router);

  /** rota base ("/mes", "/transacoes") */
  readonly base = input.required<string>();
  /** mes selecionado ("2026-08") */
  readonly current = input<string | null>(null);

  /** todos os meses (com e sem cobertura), em ordem */
  protected readonly all = computed(() => this.overview.overview()?.months ?? []);

  /** os ultimos meses, em botoes */
  protected readonly months = computed(() => this.all().slice(-RECENT));

  /** os anteriores, do mais novo ao mais antigo, por ano */
  protected readonly older = computed(() => {
    const years: OlderYear[] = [];
    for (const m of this.all().slice(0, -RECENT).reverse()) {
      const year = m.period.slice(0, 4);
      if (years.at(-1)?.year !== year) {
        years.push({ year, months: [] });
      }
      years.at(-1)!.months.push(m);
    }
    return years;
  });

  /** o mes aberto, se for um dos anteriores; vazio se nao */
  protected readonly olderCurrent = computed(() => {
    const current = this.current();
    return this.older().some((g) => g.months.some((m) => m.period === current)) ? current! : '';
  });

  protected readonly label = formatPeriod;

  protected olderLabel(m: { period: string; coverage: CoverageLevel }): string {
    const name = capitalize(monthName(m.period));
    return m.coverage === 'NONE' ? `${name} · sem dados` : m.coverage === 'PARTIAL' ? `${name} · parcial` : name;
  }

  protected go(period: string): void {
    if (period) {
      void this.router.navigate([this.base(), period]);
    }
  }
}
