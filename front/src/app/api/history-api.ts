import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { ChangeSet, ChangeSetPage } from './types';

/** O histórico: alterações, antes e depois, desfazer (R2, ADR-0016). */
@Injectable({ providedIn: 'root' })
export class HistoryApi {
  private readonly http = inject(HttpClient);

  /**
   * Uma página das alterações, do mais novo para o mais velho. Com `upTo` (o `newest` da primeira resposta),
   * as alterações feitas depois não empurram as páginas.
   */
  changeSets(page: { limit: number; offset: number; upTo?: number | null }): Observable<ChangeSetPage> {
    const params: Record<string, number> = { limit: page.limit, offset: page.offset };
    if (page.upTo != null) params['upTo'] = page.upTo;
    return this.http.get<ChangeSetPage>('/api/history', { params });
  }

  transactionHistory(transactionId: number): Observable<ChangeSet[]> {
    return this.http.get<ChangeSet[]>(`/api/transactions/${transactionId}/history`);
  }

  /** Desfaz uma alteração; a alteração devolvida desfaz o desfazer (refazer). Nulo se nada mudou. */
  undo(changeSetId: number): Observable<{ changeSetId: number | null }> {
    return this.http.post<{ changeSetId: number | null }>(`/api/history/${changeSetId}/undo`, {});
  }
}
