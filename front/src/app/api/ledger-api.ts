import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Account, Anchor, DateRange, NewAccount, Transaction, TransactionChange } from './types';

/** O Livro: contas (inclusive categorias), transações e âncoras (R2). */
@Injectable({ providedIn: 'root' })
export class LedgerApi {
  private readonly http = inject(HttpClient);

  /** As contas com estes ids (até 100), arquivadas inclusive, e as mães delas: o cache de nomes (#558). */
  accountsByIds(ids: number[]): Observable<Account[]> {
    return this.http.get<Account[]>('/api/accounts', { params: { ids } });
  }

  /** As contas acompanhadas (as de um fato), até o teto da página. */
  trackedAccounts(): Observable<Account[]> {
    return this.http.get<Account[]>('/api/accounts', { params: { tracked: true } });
  }

  /** As contas a receber de cada devedor (as filhas de "A receber", ADR-0048), ativas. */
  receivableAccounts(): Observable<Account[]> {
    return this.http.get<Account[]>('/api/accounts', { params: { type: 'RECEIVABLE', children: true } });
  }

  /** As categorias de topo de uma classe, cada uma com quantas filhas ativas tem. */
  optionTops(klass: 'EXPENSE' | 'INCOME'): Observable<AccountOption[]> {
    return this.http.get<AccountOption[]>('/api/accounts/options/tops', { params: { klass } });
  }

  /** As filhas ativas destas mães (até 100 mães). */
  optionChildren(parents: number[]): Observable<Account[]> {
    return this.http.get<Account[]>('/api/accounts/options/children', { params: { parent: parents } });
  }

  /** As suas contas que se escolhem (transferência, pagamento de fatura). */
  optionOwn(): Observable<Account[]> {
    return this.http.get<Account[]>('/api/accounts/options/own');
  }

  /** A busca do seletor pelo caminho inteiro. */
  searchOptions(q: string, direction: 'IN' | 'OUT'): Observable<AccountSearch> {
    return this.http.get<AccountSearch>('/api/accounts/options/search', { params: { q, direction } });
  }

  /** Uma página da tela Categorias: a árvore das ativas e, depois, as arquivadas. */
  categoryTree(klass: 'EXPENSE' | 'INCOME', offset: number, limit: number): Observable<AccountTreePage> {
    return this.http.get<AccountTreePage>('/api/accounts/tree', { params: { klass, offset, limit } });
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

/** Uma categoria de topo e quantas filhas ativas tem. */
export interface AccountOption {
  account: Account;
  children: number;
}

/** O que a busca do seletor achou: as contas (com a mãe) e se o texto já é o nome de uma. */
export interface AccountSearch {
  hits: { account: Account; parent: Account | null }[];
  exact: boolean;
}

/** Uma linha da tela Categorias: o lugar entre as irmãs ativas (`rank` -1 nas arquivadas). */
export interface AccountTreeRow {
  account: Account;
  rank: number;
  siblings: number;
}

export interface AccountTreePage {
  rows: AccountTreeRow[];
  total: number;
}

export interface AccountChange {
  account: Account;
  changeSetId: number | null;
}
