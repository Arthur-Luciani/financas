import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

/** Um gasto (positivo), com e sem extraordinarios. */
export interface Amount {
  total: number;
  /** do dia a dia, sem extraordinarios */
  daily: number;
}

export interface TrendMonth {
  period: string;
  /** tem extrato; sem ele, fica fora das medias */
  imported: boolean;
  /** transacoes sem categoria: o mes esta incompleto */
  pendingCount: number;
  spent: Amount;
  income: number;
}

export interface TrendPart {
  /** null = "Geral" (so na categoria de topo) */
  subcategoryId: number | null;
  name: string;
  /** um por mes da janela; null no mes sem extrato */
  values: (Amount | null)[];
}

export interface TrendPayee {
  /** null sem cadastro (agrupado pelo nome do extrato) */
  payeeId: number | null;
  name: string;
  /** o gasto na janela */
  total: Amount;
  /** em quantos meses da janela apareceu */
  months: number;
}

export interface TrendCategory {
  /** null = "Sem categoria" */
  categoryId: number | null;
  name: string;
  /** um por mes da janela; null no mes sem extrato */
  values: (Amount | null)[];
  parts: TrendPart[];
  /** do maior gasto na janela (com extraordinarios) para o menor */
  payees: TrendPayee[];
}

export interface Trends {
  /** o ultimo mes da janela */
  to: string;
  /** do mais antigo ao mais novo */
  months: TrendMonth[];
  categories: TrendCategory[];
}

/** Cliente HTTP de `/api/trends` (ADR-0013). */
@Injectable({ providedIn: 'root' })
export class TrendApi {
  private readonly http = inject(HttpClient);

  /** Sem `to`, a janela termina no ultimo mes importado. */
  get(to: string | null, months: number): Observable<Trends> {
    let params = new HttpParams().set('months', months);
    if (to) {
      params = params.set('to', to);
    }
    return this.http.get<Trends>('/api/trends', { params });
  }
}
