import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Transaction } from '../transaction/transaction-api';

export interface PendingItem {
  transaction: Transaction;
  /** favorecido normalizado: pendentes com a mesma chave saem juntas ao "lembrar" */
  counterpartyKey: string | null;
  /** padrao do "lembrar": falso para pessoa e favorecido generico */
  rememberByDefault: boolean;
}

/** O que uma decisao mudou na fila; desfazer e pelo historico (`batchId`). */
export interface ReviewResult {
  /** as que estavam pendentes e sairam da fila (a escolhida primeiro) */
  transactionIds: number[];
  /** a decisao mexeu no cadastro do favorecido ("lembrar") */
  remembered: boolean;
  /** o lote desta decisao no historico */
  batchId: number | null;
}

/** Cliente HTTP de `/api/review`. */
@Injectable({ providedIn: 'root' })
export class ReviewApi {
  private readonly http = inject(HttpClient);

  /** Fila de um mes ("2026-08"). */
  pending(period: string): Observable<PendingItem[]> {
    return this.http.get<PendingItem[]>('/api/review/pending', { params: { period } });
  }

  categorize(
    transactionId: number,
    decision: {
      categoryId: number;
      extraordinary: boolean;
      /** so este item; lembrar para o favorecido; lembrar quando for o mesmo valor */
      scope: 'ONLY_THIS' | 'PAYEE' | 'AMOUNT';
      title?: string;
    },
  ): Observable<ReviewResult> {
    return this.http.post<ReviewResult>(`/api/review/${transactionId}`, decision);
  }

}
