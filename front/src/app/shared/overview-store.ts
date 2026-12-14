import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { forkJoin } from 'rxjs';

import { InsightsApi } from '../api/insights-api';
import { SourcesApi } from '../api/sources-api';
import { cofreUnreachable } from '../api/errors';
import { Connection, CoverageLevel, Overview } from '../api/types';
import { UndoService } from './undo';
import { todoItems, withRecentReviews } from './todo';

/**
 * A visão geral usada pela casca ("A fazer", seletor de meses) e pelas telas que abrem no último
 * mês com dado: o `/api/overview` e as conexões. Quem muda algo que afeta a visão geral (revisão,
 * correção, sincronização, desfazer) chama `refresh()`; as telas que leem `overview()` num
 * `effect` recarregam junto.
 */
@Injectable({ providedIn: 'root' })
export class OverviewStore {
  private readonly insights = inject(InsightsApi);
  private readonly sources = inject(SourcesApi);

  readonly overview = signal<Overview | null>(null);
  readonly connections = signal<Connection[]>([]);
  readonly loaded = computed(() => this.overview() !== null);

  /**
   * A primeira carga falhou porque o Cofre não respondeu (o PC desligado, o Tailscale do celular
   * desconectado): a casca mostra "Não consegui falar com o Cofre" no lugar das telas. Depois de
   * carregada uma vez, uma falha não tira a tela (cada tela trata a dela).
   */
  readonly unreachable = signal(false);

  /** O último mês com dado (onde o Mês, as Transações e os Recorrentes abrem). */
  readonly lastMonth = computed(() => this.overview()?.lastMonth ?? null);

  /** o "A fazer" com todos os meses a revisar, não só os recentes */
  readonly allReviews = signal(false);

  readonly todo = computed(() => {
    const o = this.overview();
    return o ? withRecentReviews(todoItems(o, this.connections(), new Date().getFullYear()), this.allReviews()) : [];
  });

  readonly allClear = computed(() => this.loaded() && this.todo().length === 0);

  constructor() {
    // desfazer muda o que a visão geral mostra: recarrega a cada alteração desfeita ou refeita
    const undo = inject(UndoService);
    let seen = untracked(undo.undone);
    effect(() => {
      const n = undo.undone();
      if (n !== seen) {
        seen = n;
        untracked(() => this.refresh());
      }
    });
  }

  /** A última sincronização entre as conexões (instante ISO), ou null. */
  readonly lastSync = computed(() => {
    const times = this.connections()
      .map((c) => c.lastSyncAt)
      .filter((t): t is string => !!t)
      .sort();
    return times.at(-1) ?? null;
  });

  refresh(): void {
    forkJoin({ overview: this.insights.overview(), connections: this.sources.connections() }).subscribe({
      next: ({ overview, connections }) => {
        this.connections.set(connections);
        this.overview.set(overview);
        this.unreachable.set(false);
      },
      error: (e: unknown) => {
        if (!cofreUnreachable(e)) {
          // o Cofre respondeu (com erro): a tela "sem conexão" não vale mais
          this.unreachable.set(false);
          throw e;
        }
        if (!this.loaded()) {
          this.unreachable.set(true);
        }
      },
    });
  }

  pendingIn(period: string): { count: number; outflow: number } | null {
    return this.overview()?.toReview.find((r) => r.period === period) ?? null;
  }

  /** A cobertura de um mês; fora da faixa de meses com dado, `NONE`. */
  coverage(period: string): CoverageLevel {
    return this.overview()?.months.find((m) => m.period === period)?.coverage ?? 'NONE';
  }
}
