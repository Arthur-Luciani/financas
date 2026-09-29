import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams } from '@angular/common/http';
import { Observable } from 'rxjs';

export type TransactionKind =
  | 'DEBIT_CARD'
  | 'PIX_SENT'
  | 'PIX_RECEIVED'
  | 'PIX_RETURNED'
  | 'TRANSFER_SENT'
  | 'TRANSFER_RECEIVED'
  | 'BILL_PAYMENT'
  | 'INVESTMENT_YIELD'
  | 'OTHER';

export interface Transaction {
  id: number;
  /** data do lancamento, "2026-08-03" */
  date: string;
  purchaseDate: string | null;
  kind: TransactionKind;
  description: string;
  counterparty: string | null;
  /** negativo = saida */
  amount: number;
}

export const KIND_LABELS: Record<TransactionKind, string> = {
  DEBIT_CARD: 'Débito',
  PIX_SENT: 'Pix',
  PIX_RECEIVED: 'Pix recebido',
  PIX_RETURNED: 'Pix devolvido',
  TRANSFER_SENT: 'TED',
  TRANSFER_RECEIVED: 'TED',
  BILL_PAYMENT: 'Boleto',
  INVESTMENT_YIELD: 'Rendimento',
  OTHER: 'Outro',
};

/** Cliente HTTP de `/api/transactions`. */
@Injectable({ providedIn: 'root' })
export class TransactionApi {
  private readonly http = inject(HttpClient);

  listByPeriod(period: string): Observable<Transaction[]> {
    return this.http.get<Transaction[]>('/api/transactions', { params: new HttpParams().set('period', period) });
  }
}
