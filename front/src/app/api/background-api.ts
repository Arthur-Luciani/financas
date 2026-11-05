import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, map } from 'rxjs';

import { BackgroundFailure } from './types';

/** O trabalho em segundo plano por evento (ADR-0045): o que falhou e o "tentar de novo". */
@Injectable({ providedIn: 'root' })
export class BackgroundApi {
  private readonly http = inject(HttpClient);

  failures(): Observable<BackgroundFailure[]> {
    return this.http.get<{ failures: BackgroundFailure[] }>('/api/background').pipe(map((r) => r.failures));
  }

  /** Reenvia as publicações paradas; devolve quantas. */
  retry(): Observable<{ resubmitted: number }> {
    return this.http.post<{ resubmitted: number }>('/api/background/retry', {});
  }
}
