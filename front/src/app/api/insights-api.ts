import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

import { AccountActivity, Month, NetWorth, Overview, Receivables, Recurring, SearchFilter, SearchResult, Trends } from './types';

/** As leituras sobre o Livro (R5). */
@Injectable({ providedIn: 'root' })
export class InsightsApi {
  private readonly http = inject(HttpClient);

  month(period: string): Observable<Month> {
    return this.http.get<Month>(`/api/month/${period}`);
  }

  /** Busca no período (data da operação, até 400 dias). */
  search(filter: SearchFilter): Observable<SearchResult> {
    let params = new HttpParams();
    for (const [key, value] of Object.entries(filter)) {
      if (value !== undefined && value !== null && value !== '') {
        params = params.set(key, String(value));
      }
    }
    return this.http.get<SearchResult>('/api/transactions/search', { params });
  }

  /** O patrimônio e as contas (as Contas). */
  netWorth(): Observable<NetWorth> {
    return this.http.get<NetWorth>('/api/net-worth');
  }

  /** Quem deve quanto: o saldo de cada conta a receber (o bloco "A receber" das Contas). */
  receivables(): Observable<Receivables> {
    return this.http.get<Receivables>('/api/receivables');
  }

  activity(accountId: number): Observable<AccountActivity> {
    return this.http.get<AccountActivity>(`/api/accounts/${accountId}/activity`);
  }

  /** Sem `to`, a janela termina no último mês fechado com dado. */
  trends(months: number, to?: string): Observable<Trends> {
    const params: Record<string, string | number> = { months };
    if (to) {
      params['to'] = to;
    }
    return this.http.get<Trends>('/api/trends', { params });
  }

  /** Sem período, o último mês com dado. */
  recurring(period?: string): Observable<Recurring> {
    return this.http.get<Recurring>('/api/recurring', period ? { params: { period } } : {});
  }

  /** "Não é recorrente" (idempotente). */
  dismissRecurring(groupKey: string): Observable<void> {
    return this.http.post<void>('/api/recurring/dismiss', { groupKey });
  }

  restoreRecurring(groupKey: string): Observable<void> {
    return this.http.post<void>('/api/recurring/restore', { groupKey });
  }

  overview(): Observable<Overview> {
    return this.http.get<Overview>('/api/overview');
  }
}
