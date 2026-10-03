import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Rule, RulePreview } from '../transaction/transaction-api';

/** Uma regra na tela Regras. */
export interface RuleEntry {
  /** a regra, com `matchCount`: quantas transacoes a seguem hoje */
  rule: Rule;
  /** a regra em prosa ("Beltrano · saída · R$ 55 → Futebol") */
  label: string;
  /** o favorecido da condicao; null sem ele */
  payeeName: string | null;
  /** "2026-08": o ultimo mes com transacao que segue a regra; null se nenhuma */
  lastMonth: string | null;
}

/** Um favorecido cadastrado, para a condicao "favorecido é". */
export interface PayeeOption {
  id: number;
  name: string;
  /** agrega compras diferentes: precisa de outra condicao */
  generic: boolean;
}

export type ChangeResult = { changed: number; batchId: number | null };

/** Cliente HTTP de `/api/rules` (ADR-0012). As mudancas respondem quantas transacoes mudaram. */
@Injectable({ providedIn: 'root' })
export class RuleApi {
  private readonly http = inject(HttpClient);

  list(): Observable<RuleEntry[]> {
    return this.http.get<RuleEntry[]>('/api/rules');
  }

  payees(): Observable<PayeeOption[]> {
    return this.http.get<PayeeOption[]>('/api/rules/payees');
  }

  /** Cria no topo da prioridade. */
  create(rule: Rule): Observable<ChangeResult> {
    return this.http.post<ChangeResult>('/api/rules', rule);
  }

  /** Edita no lugar; `enabled` liga e desliga. */
  update(id: number, rule: Rule): Observable<ChangeResult> {
    return this.http.put<ChangeResult>(`/api/rules/${id}`, rule);
  }

  delete(id: number): Observable<ChangeResult> {
    return this.http.delete<ChangeResult>(`/api/rules/${id}`);
  }

  /** A nova ordem: os ids de todas as regras, a primeira vale antes. */
  reorder(ids: number[]): Observable<ChangeResult> {
    return this.http.put<ChangeResult>('/api/rules/order', ids);
  }

  /** O que criar (sem id), editar ou excluir (`remove`) mudaria, sem gravar. */
  preview(rule: Rule, remove = false): Observable<RulePreview> {
    return this.http.post<RulePreview>('/api/rules/preview', { rule, delete: remove });
  }
}
