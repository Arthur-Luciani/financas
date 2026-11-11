import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Account, Anchor, DateRange, NewAccount, Transaction, TransactionChange } from './types';

/** O Livro: contas (inclusive categorias), transações e âncoras (R2). */
@Injectable({ providedIn: 'root' })
export class LedgerApi {
  private readonly http = inject(HttpClient);

  /** Todas as contas, inclusive as arquivadas, numa lista plana por posição. */
  accounts(): Observable<Account[]> {
    return this.http.get<Account[]>('/api/accounts', { params: { includeArchived: true } });
  }

  createAccount(account: NewAccount): Observable<AccountChange> {
    return this.http.post<AccountChange>('/api/accounts', account);
  }

  /** Renomear, arquivar ou restaurar (ausente não muda). */
  updateAccount(id: number, change: { name?: string; archived?: boolean }): Observable<AccountChange> {
    return this.http.patch<AccountChange>(`/api/accounts/${id}`, change);
  }

  moveAccount(id: number, direction: 'UP' | 'DOWN'): Observable<AccountChange> {
    return this.http.post<AccountChange>(`/api/accounts/${id}/move`, { direction });
  }

  anchors(accountId: number): Observable<{ anchors: Anchor[]; coverage: DateRange[] }> {
    return this.http.get<{ anchors: Anchor[]; coverage: DateRange[] }>(`/api/accounts/${accountId}/anchors`);
  }

  transaction(id: number): Observable<Transaction> {
    return this.http.get<Transaction>(`/api/transactions/${id}`);
  }

  /** Nome, anotação e extraordinário (ausente não muda; "" limpa). */
  edit(id: number, change: { title?: string; note?: string; extraordinary?: boolean }): Observable<TransactionChange> {
    return this.http.patch<TransactionChange>(`/api/transactions/${id}`, change);
  }

  /** Junta `otherId` nesta (fica o `id`). */
  join(id: number, otherId: number): Observable<TransactionChange> {
    return this.http.post<TransactionChange>(`/api/transactions/${id}/join`, { otherId });
  }

  /** Separa uma transação juntada (a primeira mantém o id). */
  separate(id: number): Observable<{ transactions: Transaction[]; changeSetId: number | null }> {
    return this.http.post<{ transactions: Transaction[]; changeSetId: number | null }>(`/api/transactions/${id}/separate`, {});
  }
}

export interface AccountChange {
  account: Account;
  changeSetId: number | null;
}
