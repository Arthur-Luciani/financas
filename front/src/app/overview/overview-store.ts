import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';

export interface Overview {
  /** do primeiro ao ultimo mes importado; buracos com `imported: false` */
  months: { period: string; imported: boolean }[];
  /** ultimo mes importado ("2026-08"); null se nada foi importado */
  latest: string | null;
  /** meses ja fechados sem extrato, em ordem */
  toImport: string[];
  /** um item por mes com transacoes pendentes, em ordem */
  toReview: { period: string; count: number; amount: number }[];
  ruleCount: number;
}

/**
 * Visao geral usada pela casca (bloco "A fazer", seletor de meses). Quem muda algo que
 * afeta a visao geral (import, revisao, correcao) chama `refresh()`.
 */
@Injectable({ providedIn: 'root' })
export class OverviewStore {
  private readonly http = inject(HttpClient);

  readonly overview = signal<Overview | null>(null);
  readonly loaded = computed(() => this.overview() !== null);
  readonly allClear = computed(() => {
    const o = this.overview();
    return !!o && o.toImport.length === 0 && o.toReview.length === 0;
  });

  refresh(): void {
    this.http.get<Overview>('/api/overview').subscribe((o) => this.overview.set(o));
  }

  pendingIn(period: string): { count: number; amount: number } | null {
    return this.overview()?.toReview.find((r) => r.period === period) ?? null;
  }

  isMissing(period: string): boolean {
    return !!this.overview()?.months.some((m) => m.period === period && !m.imported);
  }
}
