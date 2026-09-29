import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Transaction } from '../transaction/transaction-api';

export interface RecurringItem {
  /** o que se repete: a regra que da nome, o favorecido ou a chave do extrato */
  groupKey: string;
  /** o nome do grupo: o da regra, o apelido ou o do extrato */
  name: string;
  /** ocorrencia mais recente (nome, categoria atual, anotacao) */
  latest: Transaction;
  /** valor tipico por mes (positivo) */
  typicalAmount: number;
  /** meses em que apareceu ("2026-08") */
  months: string[];
  /** quanto saiu no mes de referencia; null se nao apareceu */
  paidAmount: number | null;
  paidOn: string | null;
  /** false com so 2 meses de historico: "provavel" */
  confident: boolean;
}

export interface RecurringOverview {
  period: string;
  /** meses considerados na deteccao, em ordem */
  months: string[];
  items: RecurringItem[];
  ignored: RecurringItem[];
  /** soma dos valores tipicos: quanto de todo mes ja esta comprometido */
  committed: number;
  /** gasto do dia a dia no mes de referencia */
  dailySpent: number;
}

/** Cliente HTTP de `/api/recurring`. */
@Injectable({ providedIn: 'root' })
export class RecurringApi {
  private readonly http = inject(HttpClient);

  get(period: string | null): Observable<RecurringOverview> {
    const params = period ? new HttpParams().set('period', period) : undefined;
    return this.http.get<RecurringOverview>('/api/recurring', { params });
  }

  ignore(groupKey: string): Observable<void> {
    return this.http.post<void>('/api/recurring/ignore', { groupKey });
  }

  restore(groupKey: string): Observable<void> {
    return this.http.post<void>('/api/recurring/restore', { groupKey });
  }
}
