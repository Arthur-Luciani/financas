import { Injectable, inject, signal } from '@angular/core';
import { EMPTY, Observable, catchError, forkJoin, map, of, tap } from 'rxjs';

import { AccountChange, LedgerApi } from '../api/ledger-api';
import { Account, NewAccount } from '../api/types';

/** Quantos ids por pedido (o teto do servidor). */
const CHUNK = 100;

/**
 * Os nomes das contas do Livro, compartilhados entre as telas (#558, etapa 8): as leituras só trazem ids, e o nome sai
 * daqui. É um cache por id: `get` e `label` de uma conta que ainda não veio juntam os ids que faltam e os buscam em
 * lote (`GET /api/accounts?ids=…`, com as mães). Toda alteração de conta renova o que está no cache e sobe a
 * `version`, para as listas que vêm do servidor (o seletor, a tela Categorias) recarregarem.
 */
@Injectable({ providedIn: 'root' })
export class AccountStore {
  private readonly api = inject(LedgerApi);

  private readonly byId = signal<ReadonlyMap<number, Account>>(new Map());
  /** os ids já pedidos (veio ou não: o que não existe não é pedido de novo até a próxima alteração) */
  private readonly asked = new Set<number>();
  private waiting = new Set<number>();
  private scheduled = false;

  /** Sobe a cada alteração de conta: quem lista do servidor recarrega. */
  readonly version = signal(0);

  /** A conta no cache; se ainda não veio, pede (junto com as outras que faltam) e devolve nada por ora. */
  get(id: number | null | undefined): Account | undefined {
    if (id === null || id === undefined) {
      return undefined;
    }
    const found = this.byId().get(id);
    if (!found) {
      this.want([id]);
    }
    return found;
  }

  /** "Lazer › Futebol"; vazio para desconhecida (ou ainda a caminho). */
  label(id: number | null | undefined): string {
    const account = this.get(id);
    if (!account) {
      return '';
    }
    const parent = this.get(account.parentId);
    return parent ? `${parent.name} › ${account.name}` : account.name;
  }

  /** O rótulo de uma categoria na lista: "Sem categoria" quando não há. */
  categoryLabel(id: number | null | undefined): string {
    return this.label(id) || 'Sem categoria';
  }

  /** Garante estas contas no cache e avisa quando chegaram (as que não existem não vêm). */
  load(ids: number[]): Observable<void> {
    const missing = [...new Set(ids)].filter((id) => !this.byId().has(id));
    if (missing.length === 0) {
      return of(undefined);
    }
    return this.fetch(missing).pipe(map(() => undefined));
  }

  /** Põe contas que a tela já tem no cache (as de uma página, as de uma busca). */
  put(accounts: Account[]): void {
    if (accounts.length === 0) {
      return;
    }
    this.byId.update((current) => {
      const next = new Map(current);
      for (const a of accounts) {
        next.set(a.id, a);
        this.asked.add(a.id);
      }
      return next;
    });
  }

  /** Alguma conta mudou (criada, renomeada, arquivada, movida, desfeita): renova o cache e avisa as listas. */
  invalidate(): void {
    const cached = [...this.byId().keys()];
    this.asked.clear();
    cached.forEach((id) => this.asked.add(id));
    this.version.update((v) => v + 1);
    if (cached.length === 0) {
      return;
    }
    const chunks: number[][] = [];
    for (let i = 0; i < cached.length; i += CHUNK) {
      chunks.push(cached.slice(i, i + CHUNK));
    }
    forkJoin(chunks.map((c) => this.api.accountsByIds(c)))
      .pipe(catchError(() => EMPTY))
      .subscribe((lists) => {
        const fresh = new Map<number, Account>();
        lists.flat().forEach((a) => fresh.set(a.id, a));
        // o que foi pedido e não voltou não existe mais (o desfazer de uma criação); o resto vem renovado, e o que
        // entrou no cache depois do pedido fica
        this.byId.update((current) => {
          const next = new Map(current);
          for (const id of cached) {
            const a = fresh.get(id);
            if (a) next.set(id, a);
            else next.delete(id);
          }
          for (const [id, a] of fresh) next.set(id, a);
          return next;
        });
      });
  }

  /** A criada entra no cache na hora (quem cria já escolhe com ela), antes da renovação. */
  create(account: NewAccount): Observable<AccountChange> {
    return this.api.createAccount(account).pipe(
      tap((r) => {
        this.put([r.account]);
        this.invalidate();
      }),
    );
  }

  update(id: number, change: { name?: string; archived?: boolean }): Observable<AccountChange> {
    return this.api.updateAccount(id, change).pipe(tap(() => this.invalidate()));
  }

  move(id: number, direction: 'UP' | 'DOWN'): Observable<AccountChange> {
    return this.api.moveAccount(id, direction).pipe(tap(() => this.invalidate()));
  }

  /** Junta os ids que faltam e os pede num lote, depois do que está sendo renderizado agora. */
  private want(ids: number[]): void {
    for (const id of ids) {
      if (!this.asked.has(id)) {
        this.asked.add(id);
        this.waiting.add(id);
      }
    }
    if (this.waiting.size > 0 && !this.scheduled) {
      this.scheduled = true;
      queueMicrotask(() => {
        this.scheduled = false;
        const batch = [...this.waiting];
        this.waiting = new Set();
        this.fetch(batch).subscribe();
      });
    }
  }

  private fetch(ids: number[]): Observable<Account[]> {
    const chunks: number[][] = [];
    for (let i = 0; i < ids.length; i += CHUNK) {
      chunks.push(ids.slice(i, i + CHUNK));
    }
    return forkJoin(chunks.map((c) => this.api.accountsByIds(c))).pipe(
      map((lists) => lists.flat()),
      tap((accounts) => this.put(accounts)),
      catchError(() => {
        // falhou: a próxima leitura tenta de novo
        ids.forEach((id) => this.asked.delete(id));
        return of([] as Account[]);
      }),
    );
  }
}
