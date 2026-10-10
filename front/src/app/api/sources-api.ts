import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Connection, SourceRecord, SyncResult } from './types';

/** As Fontes: conexões com o Pluggy e o dado bruto de cada lançamento (R4). */
@Injectable({ providedIn: 'root' })
export class SourcesApi {
  private readonly http = inject(HttpClient);

  connections(): Observable<Connection[]> {
    return this.http.get<Connection[]>('/api/connections');
  }

  /** Conecta um item do Pluggy (idempotente). */
  connect(itemId: string): Observable<{ connection: Connection }> {
    return this.http.post<{ connection: Connection }>('/api/connections', { itemId });
  }

  /** "Sincronizar agora": lê as transações mesmo sem novidade. */
  sync(connectionId: number): Observable<SyncResult> {
    return this.http.post<SyncResult>(`/api/connections/${connectionId}/sync`, {});
  }

  /** Como o lançamento veio do banco: os registros de origem dele. */
  sourceRecords(entryId: number): Observable<SourceRecord[]> {
    return this.http.get<SourceRecord[]>(`/api/entries/${entryId}/source-records`);
  }
}
