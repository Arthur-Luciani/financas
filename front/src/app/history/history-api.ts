import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

/** O que originou um lote do historico (ADR-0010). */
export type ChangeCause = 'IMPORT' | 'STARTUP' | 'REVIEW' | 'DRAWER' | 'NOTES' | 'PAYEE' | 'RULES' | 'UNDO' | 'REPROCESS';

export const CAUSE_LABELS: Record<ChangeCause, string> = {
  IMPORT: 'Import',
  STARTUP: 'Automático',
  REVIEW: 'Revisão',
  DRAWER: 'Correção',
  NOTES: 'Anotação',
  PAYEE: 'Favorecidos',
  RULES: 'Regras',
  UNDO: 'Desfazer',
  REPROCESS: 'Releitura',
};

/** Um lote: uma acao do usuario ou do app e quanto ela mudou. */
export interface BatchSummary {
  id: number;
  /** ISO, "2026-10-02T17:46:21Z" */
  at: string;
  cause: ChangeCause;
  summary: string;
  transactionCount: number;
  payeeCount: number;
  ruleCount: number;
  /** o lote que este desfaz; null se nao e um desfazer */
  undoes: number | null;
  /** o lote que desfez este; null se nao foi desfeito */
  undoneBy: number | null;
}

/** Resposta de uma acao que muda decisoes: o lote dela no historico (null = nada mudou). */
export interface ChangeResult {
  changed: number;
  batchId: number | null;
}

/** As decisoes sobre uma transacao num momento. */
export interface Decision {
  categoryId: number | null;
  source: 'AUTO' | 'RULE' | 'MANUAL' | null;
  extraordinary: boolean;
  title: string | null;
  note: string | null;
}

/** Uma linha da linha do tempo de uma transacao. */
export interface TransactionEntry {
  batchId: number;
  at: string;
  cause: ChangeCause;
  summary: string;
  before: Decision;
  after: Decision;
}

/** Cliente HTTP do historico de decisoes. */
@Injectable({ providedIn: 'root' })
export class HistoryApi {
  private readonly http = inject(HttpClient);

  recent(limit = 100): Observable<BatchSummary[]> {
    return this.http.get<BatchSummary[]>('/api/history', { params: new HttpParams().set('limit', limit) });
  }

  /** Desfaz um lote (409 se algo mudou depois); responde o lote do desfazer. */
  undo(batchId: number): Observable<ChangeResult> {
    return this.http.post<ChangeResult>(`/api/history/${batchId}/undo`, {});
  }

  ofTransaction(id: number): Observable<TransactionEntry[]> {
    return this.http.get<TransactionEntry[]>(`/api/transactions/${id}/history`);
  }
}

const dateTime = new Intl.DateTimeFormat('pt-BR', {
  day: '2-digit',
  month: '2-digit',
  hour: '2-digit',
  minute: '2-digit',
});

/** "02/10, 17:46" no fuso do navegador. */
export function formatDateTime(iso: string): string {
  return dateTime.format(new Date(iso));
}
