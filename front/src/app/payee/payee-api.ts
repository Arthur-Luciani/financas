import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable } from 'rxjs';

/** Um nome do extrato de um favorecido. */
export interface PayeeAlias {
  /** chave normalizada ("MATHEUS HENRIQUE RAYMUNDO") */
  key: string;
  /** como aparece no extrato (o mais frequente) */
  originalName: string;
  transactionCount: number;
}

/** Regra com condicao: a primeira da lista que casar vale. */
export interface PayeeRule {
  direction: 'IN' | 'OUT' | null;
  /** faixa do valor, sem sinal; null = sem limite */
  amountMin: number | null;
  amountMax: number | null;
  /** so com esta descricao do extrato; null = qualquer uma */
  description: string | null;
  title: string | null;
  categoryId: number | null;
  /** quantas transacoes ela da nome/categoria hoje (so na leitura) */
  matchCount?: number;
}

/** Uma linha da tela Favorecidos: cadastrado (`id`) ou chave do extrato sem cadastro. */
export interface PayeeEntry {
  id: number | null;
  /** apelido ou, sem ele, o nome do extrato mais frequente */
  name: string;
  nickname: string | null;
  defaultCategoryId: number | null;
  self: boolean;
  aliases: PayeeAlias[];
  transactionCount: number;
  /** soma dos valores (negativo = saiu mais do que entrou) */
  total: number;
  lastDate: string | null;
  /** agrega compras diferentes: sem categoria padrao */
  generic: boolean;
  /** outros com um nome que parece o mesmo cortado pelo banco */
  mergeSuggestions: { key: string; name: string }[];
  /** regras com condicao, em ordem de prioridade */
  rules: PayeeRule[];
  /** descricoes do extrato vistas neste favorecido ("PIX ENVIADO") */
  descriptions: string[];
}

export interface PayeeChanges {
  nickname: string | null;
  defaultCategoryId: number | null;
  self: boolean;
}

/** Cliente HTTP de `/api/payees`. As mudancas respondem quantas transacoes mudaram. */
@Injectable({ providedIn: 'root' })
export class PayeeApi {
  private readonly http = inject(HttpClient);

  list(): Observable<PayeeEntry[]> {
    return this.http.get<PayeeEntry[]>('/api/payees');
  }

  /** Cadastra uma chave do extrato (idempotente). */
  create(key: string): Observable<{ id: number }> {
    return this.http.post<{ id: number }>('/api/payees', { key });
  }

  update(id: number, changes: PayeeChanges): Observable<{ changed: number; batchId: number | null }> {
    return this.http.put<{ changed: number; batchId: number | null }>(`/api/payees/${id}`, changes);
  }

  /** Junta neste o dono de `key` (outro favorecido ou chave sem cadastro). */
  merge(id: number, key: string): Observable<{ changed: number; batchId: number | null }> {
    return this.http.post<{ changed: number; batchId: number | null }>(`/api/payees/${id}/merge`, { key });
  }

  /** Troca as regras; a ordem e a prioridade. */
  setRules(id: number, rules: PayeeRule[]): Observable<{ changed: number; batchId: number | null }> {
    return this.http.put<{ changed: number; batchId: number | null }>(`/api/payees/${id}/rules`, rules);
  }

  /** Separa um nome do extrato. */
  split(id: number, key: string): Observable<{ changed: number; batchId: number | null }> {
    return this.http.delete<{ changed: number; batchId: number | null }>(`/api/payees/${id}/aliases/${encodeURIComponent(key)}`);
  }
}
