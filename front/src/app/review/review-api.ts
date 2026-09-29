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

/** O que uma decisao mudou - e o corpo que o "desfazer" recebe de volta. */
export interface ReviewResult {
  /** as que estavam pendentes e sairam da fila (a escolhida primeiro) */
  transactionIds: number[];
  /** a decisao mudou o nome do item; o desfazer devolve `previousTitle` */
  titleChanged: boolean;
  previousTitle: string | null;
  /** o que mudou no cadastro do favorecido ("lembrar"); null se nada */
  payeeChange: {
    payeeId: number;
    created: boolean;
    previousNickname: string | null;
    previousDefaultCategoryId: number | null;
    ruleAdded: boolean;
  } | null;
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

  undo(result: ReviewResult): Observable<void> {
    return this.http.post<void>('/api/review/undo', result);
  }
}
