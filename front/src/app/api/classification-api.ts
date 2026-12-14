import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, catchError, of, throwError } from 'rxjs';
import { HttpErrorResponse } from '@angular/common/http';

import {
  ChangeSet,
  Correction,
  CorrectionResult,
  JoinSuggestion,
  OrderResult,
  Payee,
  PayeeOptions,
  PayeePage,
  RulePage,
  StandardizeProposal,
  PayeeIdentifierKind,
  Preview,
  Resolution,
  ReviewEdit,
  ReviewGuess,
  ReviewEditPreview,
  ReviewEditResult,
  ReviewMonth,
  ReviewResult,
  RuleDraft,
  RuleChange,
  RuleEntry,
  RuleSuggestion,
  SplitBillRequest,
  SplitBillResult,
} from './types';

export type { RuleChange } from './types';

/** A Classificação: revisão, correção, favorecidos, regras e sugestões (R3). */
/** O que as listas paginadas pedem: a página (`limit` e `offset`), a busca e o filtro. */
export interface ListParams {
  limit?: number;
  offset?: number;
  q?: string;
  filter?: string;
}

function listParams(params: ListParams & { focus?: number | null }): Record<string, string> {
  const out: Record<string, string> = {};
  for (const [key, value] of Object.entries(params)) {
    if (value !== undefined && value !== null && value !== '') out[key] = String(value);
  }
  return out;
}

@Injectable({ providedIn: 'root' })
export class ClassificationApi {
  private readonly http = inject(HttpClient);

  resolution(transactionId: number): Observable<Resolution> {
    return this.http.get<Resolution>(`/api/transactions/${transactionId}/resolution`);
  }

  correct(transactionId: number, correction: Correction): Observable<CorrectionResult> {
    return this.http.post<CorrectionResult>(`/api/transactions/${transactionId}/correction`, correction);
  }

  /** Divide uma saída: a parte do usuário numa categoria e uma linha a receber por devedor (ADR-0048). */
  splitBill(transactionId: number, request: SplitBillRequest): Observable<SplitBillResult> {
    return this.http.post<SplitBillResult>(`/api/transactions/${transactionId}/split-bill`, request);
  }

  /** O que a correção faria no cadastro (escopo `PAYEE` ou `RULE`), sem gravar. */
  previewCorrection(transactionId: number, correction: Correction): Observable<Preview> {
    return this.http.post<Preview>(`/api/transactions/${transactionId}/correction/preview`, correction);
  }

  /** O mês na revisão: as pendentes (a fila) e as revisadas. */
  review(month: string): Observable<ReviewMonth> {
    return this.http.get<ReviewMonth>('/api/review', { params: { month } });
  }

  /** Classifica na revisão (a correção leva a conta). */
  classify(transactionId: number, correction: Correction): Observable<ReviewResult> {
    return this.http.post<ReviewResult>(`/api/review/${transactionId}`, correction);
  }

  /** O que mudar uma revisada faria (ADR-0033, item 5), sem gravar. */
  previewReviewEdit(transactionId: number, edit: ReviewEdit): Observable<ReviewEditPreview> {
    return this.http.post<ReviewEditPreview>(`/api/review/${transactionId}/edit/preview`, edit);
  }

  /** Muda uma revisada na própria revisão, numa alteração nova. */
  editReview(transactionId: number, edit: ReviewEdit): Observable<ReviewEditResult> {
    return this.http.post<ReviewEditResult>(`/api/review/${transactionId}/edit`, edit);
  }

  /** Uma página de Favorecidos, com a busca e o filtro no servidor (#558, etapa 7). */
  payeesPage(params: ListParams & { focus?: number | null }): Observable<PayeePage> {
    return this.http.get<PayeePage>('/api/payees', { params: listParams(params) });
  }

  /**
   * O seletor de favorecido (#573): com `ids`, esses favorecidos; com `q`, os que casam por parte do nome; sem nenhum
   * dos dois, os mais usados. Com o total do cadastro.
   */
  payeeOptions(params: { q?: string; ids?: number[]; limit?: number }): Observable<PayeeOptions> {
    const query: Record<string, string> = {};
    if (params.q) query['q'] = params.q;
    if (params.ids?.length) query['ids'] = params.ids.join(',');
    if (params.limit) query['limit'] = String(params.limit);
    return this.http.get<PayeeOptions>('/api/payees/options', { params: query });
  }

  /** A prévia do "Padronizar nomes": os apelidos que seriam gravados, sem gravar. */
  standardizePreview(): Observable<StandardizeProposal[]> {
    return this.http.get<StandardizeProposal[]>('/api/payees/standardize');
  }

  /** Grava os apelidos da prévia numa alteração só (changeSetId nulo se não havia nada). */
  standardizeApply(): Observable<{ count: number; changeSetId: number | null }> {
    return this.http.post<{ count: number; changeSetId: number | null }>('/api/payees/standardize', {});
  }

  /** Cadastra o favorecido de uma transação ou um nome (idempotente). */
  createPayee(from: { transactionId: number } | { name: string }): Observable<PayeeChange> {
    return this.http.post<PayeeChange>('/api/payees', from);
  }

  /** Troca o apelido; a conta do favorecido é a regra dele (ADR-0036). */
  updatePayee(id: number, change: { nickname: string | null }): Observable<PayeeChange> {
    return this.http.put<PayeeChange>(`/api/payees/${id}`, change);
  }

  mergePayee(id: number, other: { otherId: number } | { name: string }): Observable<PayeeChange> {
    return this.http.post<PayeeChange>(`/api/payees/${id}/merge`, other);
  }

  /** "São diferentes": o par deixa de ser sugerido para juntar. */
  dismissMergeSuggestion(signature: string): Observable<void> {
    return this.http.post<void>('/api/payees/merge-suggestions/dismissed', { signature });
  }

  separatePayee(id: number, identifier: { kind: PayeeIdentifierKind; value: string }): Observable<PayeeChange> {
    return this.http.post<PayeeChange>(`/api/payees/${id}/separate`, identifier);
  }

  payeeHistory(id: number): Observable<ChangeSet[]> {
    return this.http.get<ChangeSet[]>(`/api/payees/${id}/history`);
  }

  /** Uma página das regras na ordem em que valem, com a busca e o filtro no servidor (#558, etapa 7). */
  rulesPage(params: ListParams & { filter?: 'ALL' | 'ON' | 'OFF' | 'IDLE' }): Observable<RulePage> {
    return this.http.get<RulePage>('/api/rules', { params: listParams(params) });
  }

  /** Uma regra, com o uso e o lugar dela na ordem. */
  rule(id: number): Observable<RuleEntry> {
    return this.http.get<RuleEntry>(`/api/rules/${id}`);
  }

  /** Sobe (-1) ou desce (1) a regra uma posição entre as do escopo. */
  moveRule(id: number, delta: -1 | 1, scope: 'ALL' | 'PAYEE' | 'GENERAL'): Observable<{ changeSetId: number | null }> {
    return this.http.put<{ changeSetId: number | null }>(`/api/rules/${id}/move`, { delta, scope });
  }

  /** Nova regra, no topo. */
  createRule(rule: RuleDraft): Observable<RuleChange> {
    return this.http.post<RuleChange>('/api/rules', rule);
  }

  /** Edita no lugar (inclusive ligar e desligar). */
  updateRule(id: number, rule: RuleDraft): Observable<RuleChange> {
    return this.http.put<RuleChange>(`/api/rules/${id}`, rule);
  }

  deleteRule(id: number): Observable<{ changeSetId: number | null }> {
    return this.http.delete<{ changeSetId: number | null }>(`/api/rules/${id}`);
  }

  /** A prévia de criar (sem id), editar (com id) ou apagar uma regra. */
  previewRule(rule: RuleDraft, remove = false): Observable<Preview> {
    return this.http.post<Preview>('/api/rules/preview', { rule, delete: remove });
  }

  ruleHistory(id: number): Observable<ChangeSet[]> {
    return this.http.get<ChangeSet[]>(`/api/rules/${id}/history`);
  }

  /** Os palpites de categoria de uma transação qualquer (até 3, só com base; a mesma heurística da revisão). */
  guesses(transactionId: number): Observable<ReviewGuess[]> {
    return this.http.get<ReviewGuess[]>(`/api/transactions/${transactionId}/guesses`);
  }

  ruleSuggestions(transactionId: number): Observable<RuleSuggestion[]> {
    return this.http.get<RuleSuggestion[]>('/api/rules/suggestions', { params: { transactionId } });
  }

  dismissRuleSuggestion(signature: string): Observable<void> {
    return this.http.post<void>('/api/rules/suggestions/dismiss', { signature });
  }

  joinSuggestions(): Observable<JoinSuggestion[]> {
    return this.http.get<JoinSuggestion[]>('/api/join-suggestions');
  }

  dismissJoinSuggestion(signature: string): Observable<void> {
    return this.http.post<void>('/api/join-suggestions/dismiss', { signature });
  }

  /**
   * O resultado da busca do pedido no email; o gasto sem resultado diz "ainda não buscado" ou "esperando". `null` (404)
   * quando a transação não tem busca: não é gasto, ou é anterior ao "desde".
   */
  orderResult(transactionId: number): Observable<OrderResult | null> {
    return this.http
      .get<OrderResult>(`/api/orders/${transactionId}`)
      .pipe(catchError((e) => (e instanceof HttpErrorResponse && e.status === 404 ? of(null) : throwError(() => e))));
  }

  /** O "buscar de novo" (ou "agora"): síncrono; 409 se já achou, 422 se não é gasto, 503 com o Gmail ou o modelo fora. */
  searchOrderAgain(transactionId: number): Observable<OrderResult> {
    return this.http.post<OrderResult>(`/api/orders/${transactionId}/search`, {});
  }
}

export interface PayeeChange {
  payee: Payee;
  changeSetId: number | null;
}
