import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** Um mes em livro-caixa: saldo inicial + entradas - saidas = saldo final. */
export interface AccountMonth {
  period: string;
  /** ha extrato deste mes (senao os valores sao null) */
  imported: boolean;
  opening: number | null;
  income: number | null;
  outflow: number | null;
  closing: number | null;
  /** abre com o saldo final do mes anterior */
  continues: boolean;
}

export interface AccountDay {
  /** "2026-08-03" */
  date: string;
  /** saldo no fim do dia */
  balance: number;
}

/** Entrada (menos rendimentos) ou extraordinario, marcado na curva. */
export interface AccountHighlight {
  transactionId: number;
  date: string;
  name: string;
  amount: number;
  extraordinary: boolean;
}

export interface Account {
  /** "santander:0938/01.027295-4" */
  account: string;
  bank: string;
  branch: string | null;
  number: string | null;
  /** ultimo dia do ultimo extrato */
  balanceDate: string;
  balance: number;
  months: AccountMonth[];
  days: AccountDay[];
  highlights: AccountHighlight[];
}

/** Cliente HTTP de `/api/account`. */
@Injectable({ providedIn: 'root' })
export class AccountApi {
  private readonly http = inject(HttpClient);

  /** Uma entrada por conta (hoje so uma). */
  list(): Observable<Account[]> {
    return this.http.get<Account[]>('/api/account');
  }
}
