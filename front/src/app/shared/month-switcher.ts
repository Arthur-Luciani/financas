import { Component, computed, inject, input } from '@angular/core';
import { RouterLink } from '@angular/router';

import { OverviewStore } from '../overview/overview-store';
import { formatPeriod } from './format';

/**
 * Seletor dos ultimos meses com dados (sem cobertura, ponto cheio; parcial, ponto vazado), para
 * as telas por mes. Cada botao leva a `<base>/<mes>` (ex.: /mes/2026-08, /transacoes/2026-08).
 */
@Component({
  selector: 'app-month-switcher',
  imports: [RouterLink],
  template: `
    @if (months().length > 1) {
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
    .missing-dot.partial {
      background: transparent;
      border: 1.5px solid var(--warn-dot);
    }
  `,
})
export class MonthSwitcher {
  private readonly overview = inject(OverviewStore);

  /** rota base ("/mes", "/transacoes") */
  readonly base = input.required<string>();
  /** mes selecionado ("2026-08") */
  readonly current = input<string | null>(null);

  /** os ultimos 6 meses (com e sem cobertura) */
  protected readonly months = computed(() => (this.overview.overview()?.months ?? []).slice(-6));
  protected readonly label = formatPeriod;
}
