import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

export type ImportStatus = 'IMPORTED' | 'ALREADY_IMPORTED' | 'BALANCE_MISMATCH';

export interface ImportResult {
  status: ImportStatus;
  account: string;
  /** "2026-08" */
  period: string;
  openingBalance: number;
  closingBalance: number;
  transactionCount: number;
  /** quantas ficaram para a revisao */
  pendingCount: number;
  /** o PDF foi guardado agora (import novo, ou reenvio de um mes importado antes de guardar) */
  archived: boolean;
  balanceCheck: {
    ok: boolean;
    expectedClosing: number;
    computedClosing: number;
    difference: number;
    /** "2026-08-05" ou null */
    firstMismatchDate: string | null;
  };
  warnings: { type: 'MISSING_MONTHS' | 'BALANCE_GAP'; from: string; to: string }[];
}

/** Cliente HTTP de `/api/statements`. */
@Injectable({ providedIn: 'root' })
export class StatementApi {
  private readonly http = inject(HttpClient);

  importStatement(file: File): Observable<ImportResult> {
    const body = new FormData();
    body.append('file', file);
    return this.http.post<ImportResult>('/api/statements', body);
  }
}
