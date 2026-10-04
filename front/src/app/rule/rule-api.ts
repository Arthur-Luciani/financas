import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Rule, RulePreview, TextOp } from '../transaction/transaction-api';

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

/**
 * A regra que uma sugestao propoe, no formato da sidebar: sem condicao alem do favorecido
 * (`byPayee`, sem valor), e o padrao dele; senao, uma regra.
 */
export interface SuggestionProposal {
  byPayee: boolean;
  counterpartyOp: TextOp | null;
  counterpartyText: string | null;
  amountMin: number | null;
  amountMax: number | null;
  title: string | null;
  categoryId: number | null;
}

/** Uma sugestao de regra (ADR-0012, item 7). */
export interface RuleSuggestion {
  /** identifica a sugestao para "nao sugerir de novo" */
  signature: string;
  /** correcao repetida ou nome parecido */
  kind: 'REPEATED' | 'SIMILAR';
  /** a frase para a tela */
  text: string;
  proposal: SuggestionProposal;
  /** escolhidas a mao que passam a seguir a regra, se aceita */
  adopt: number[];
  /** quantas transacoes mudam ao aceitar (sem contar as adotadas) */
  reach: number;
}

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

  /** Regras que valeria criar a partir desta transacao. */
  suggestions(transactionId: number): Observable<RuleSuggestion[]> {
    return this.http.get<RuleSuggestion[]>('/api/rules/suggestions', { params: { transactionId } });
  }

  /** "Nao sugerir de novo". */
  dismiss(signature: string): Observable<void> {
    return this.http.post<void>('/api/rules/suggestions/dismiss', { signature });
  }

  /** O que criar (sem id), editar ou excluir (`remove`) mudaria, sem gravar. */
  preview(rule: Rule, remove = false): Observable<RulePreview> {
    return this.http.post<RulePreview>('/api/rules/preview', { rule, delete: remove });
  }
}
