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
  categoryId: number | null;
  categorySource: 'AUTO' | 'RULE' | 'MANUAL' | null;
  extraordinary: boolean;
  /** favorecido normalizado (chave das regras); null sem favorecido */
  counterpartyKey: string | null;
  /** falso para favorecido generico/pessoa: melhor corrigir item a item */
  rememberByDefault: boolean;
  /** anotacao do usuario ("aula de bateria") */
  note: string | null;
}

/** Uma linha de anotacao ja entendida ("390 aula de bateria"). */
export interface NoteLine {
  line: string;
  amount: number;
  date: string | null;
  text: string;
}

/** Resultado de colar as anotacoes do mes. */
export interface NotesResult {
  attached: { note: NoteLine; transaction: Transaction }[];
  /** bate com mais de uma transacao: o usuario escolhe */
  ambiguous: { note: NoteLine; candidates: Transaction[] }[];
  unmatched: NoteLine[];
  invalidLines: string[];
}

/** Categoria de topo; o total e a soma das `parts`. */
export interface CategoryGroup {
  /** null = "Sem categoria" */
  categoryId: number | null;
  name: string;
  total: number;
  totalWithoutExtraordinary: number;
  parts: CategoryPart[];
}

/** Subcategoria dentro do grupo. */
export interface CategoryPart {
  /** null = "Geral" (categorizado so na categoria de topo) */
  subcategoryId: number | null;
  name: string;
  total: number;
  totalWithoutExtraordinary: number;
  transactions: Transaction[];
}

export interface MonthSummary {
  period: string;
  spent: number;
  spentWithoutExtraordinary: number;
  income: number;
  /** entradas - gasto total (com extraordinarios) */
  balance: number;
  pendingCount: number;
  categories: CategoryGroup[];
  incomes: Transaction[];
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

/** Texto do favorecido para a tela (rendimento nao tem favorecido). */
export function payee(t: Transaction): string {
  if (t.kind === 'INVESTMENT_YIELD') {
    return 'Rendimento da aplicação';
  }
  return t.counterparty ?? t.description;
}

/** Cliente HTTP de `/api/transactions`. */
@Injectable({ providedIn: 'root' })
export class TransactionApi {
  private readonly http = inject(HttpClient);

  /** Todas as transacoes do mes, em ordem de data. */
  list(period: string): Observable<Transaction[]> {
    return this.http.get<Transaction[]>('/api/transactions', { params: new HttpParams().set('period', period) });
  }

  /** Quantas transacoes o "sempre para este favorecido" alcanca. */
  ruleScope(id: number): Observable<{ count: number }> {
    return this.http.get<{ count: number }>(`/api/transactions/${id}/rule-scope`);
  }

  /** Associa as anotacoes coladas as transacoes do mes, pelo valor (e data). */
  attachNotes(period: string, text: string): Observable<NotesResult> {
    return this.http.post<NotesResult>(`/api/notes/${period}`, { text });
  }

  /** Define a anotacao de uma transacao (vazia remove). */
  setNote(id: number, note: string): Observable<Transaction> {
    return this.http.put<Transaction>(`/api/transactions/${id}/note`, { note });
  }

  summary(period: string): Observable<MonthSummary> {
    return this.http.get<MonthSummary>('/api/transactions/summary', {
      params: new HttpParams().set('period', period),
    });
  }

  /** Corrige a categoria; `updateRule` tambem corrige a regra do favorecido. */
  recategorize(
    id: number,
    change: { categoryId: number; extraordinary: boolean; updateRule: boolean },
  ): Observable<{ changed: number }> {
    return this.http.patch<{ changed: number }>(`/api/transactions/${id}`, change);
  }
}
