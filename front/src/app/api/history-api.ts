import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Batch, BatchPage } from './types';

/** O histórico: lotes, antes e depois, desfazer (R2, ADR-0016). */
@Injectable({ providedIn: 'root' })
export class HistoryApi {
  private readonly http = inject(HttpClient);

  /**
   * Uma página dos lotes, do mais novo para o mais velho. Com `upTo` (o `newest` da primeira resposta),
   * os lotes feitos depois não empurram as páginas.
   */
  batches(page: { limit: number; offset: number; upTo?: number | null }): Observable<BatchPage> {
    const params: Record<string, number> = { limit: page.limit, offset: page.offset };
    if (page.upTo != null) params['upTo'] = page.upTo;
    return this.http.get<BatchPage>('/api/history', { params });
  }

  transactionHistory(transactionId: number): Observable<Batch[]> {
    return this.http.get<Batch[]>(`/api/transactions/${transactionId}/history`);
  }

  /** Desfaz um lote; o lote devolvido desfaz o desfazer (refazer). Nulo se nada mudou. */
  undo(batchId: number): Observable<{ batchId: number | null }> {
    return this.http.post<{ batchId: number | null }>(`/api/history/${batchId}/undo`, {});
  }
}
