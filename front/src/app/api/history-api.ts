import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Batch } from './types';

/** O histórico: lotes, antes e depois, desfazer (R2, ADR-0016). */
@Injectable({ providedIn: 'root' })
export class HistoryApi {
  private readonly http = inject(HttpClient);

  /** Os lotes, do mais novo para o mais velho. */
  batches(limit = 100): Observable<Batch[]> {
    return this.http.get<Batch[]>('/api/history', { params: { limit } });
  }

  transactionHistory(transactionId: number): Observable<Batch[]> {
    return this.http.get<Batch[]>(`/api/transactions/${transactionId}/history`);
  }

  /** Desfaz um lote; o lote devolvido desfaz o desfazer (refazer). Nulo se nada mudou. */
  undo(batchId: number): Observable<{ batchId: number | null }> {
    return this.http.post<{ batchId: number | null }>(`/api/history/${batchId}/undo`, {});
  }
}
