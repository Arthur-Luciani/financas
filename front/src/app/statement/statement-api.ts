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
/** Um mes importado (tela Extratos). */
export interface StatementEntry {
  id: number;
  account: string;
  /** "2026-08" */
  period: string;
  importedAt: string;
  transactionCount: number;
  /** o PDF esta guardado: da para reler o mes */
  hasFile: boolean;
}

/** O que o extrato diz de uma linha. */
export interface LineFacts {
  date: string;
  description: string;
  counterparty: string | null;
  amount: number;
  rawText: string | null;
}

/** O que reler o mes mudaria (ADR-0010). */
export interface ReprocessPreview {
  statementId: number;
  period: string;
  status: 'OK' | 'NO_FILE' | 'BALANCE_MISMATCH';
  lineCount: number;
  unchanged: number;
  diffs: { change: 'CHANGED' | 'ADDED' | 'REMOVED'; transactionId: number | null; before: LineFacts | null; after: LineFacts | null }[];
}

@Injectable({ providedIn: 'root' })
export class StatementApi {
  private readonly http = inject(HttpClient);

  importStatement(file: File): Observable<ImportResult> {
    const body = new FormData();
    body.append('file', file);
    return this.http.post<ImportResult>('/api/statements', body);
  }

  list(): Observable<StatementEntry[]> {
    return this.http.get<StatementEntry[]>('/api/statements');
  }

  /** O que reler o mes mudaria (nada e gravado). */
  previewReprocess(id: number): Observable<ReprocessPreview> {
    return this.http.get<ReprocessPreview>(`/api/statements/${id}/reprocess`);
  }

  /** Rele o mes: fatos novos, decisoes de antes; um lote no historico. */
  reprocess(id: number): Observable<{ changed: number; batchId: number | null }> {
    return this.http.post<{ changed: number; batchId: number | null }>(`/api/statements/${id}/reprocess`, {});
  }
}
