import { Injectable, computed, inject, signal } from '@angular/core';
import { Observable, tap } from 'rxjs';

import { AccountChange, LedgerApi } from '../api/ledger-api';
import { Account, NewAccount } from '../api/types';
import { accountLabel, categoryOptions, trackedAccounts } from '../ledger/accounts';

/**
 * As contas do Livro (inclusive categorias), compartilhadas entre as telas: as leituras só trazem
 * ids, e o nome sai daqui. Toda alteração recarrega a lista, e quem lê os sinais se atualiza.
 */
@Injectable({ providedIn: 'root' })
export class AccountStore {
  private readonly api = inject(LedgerApi);
  private loaded = false;

  /** Todas, inclusive arquivadas e de sistema, por posição. */
  readonly all = signal<Account[]>([]);

  private readonly byId = computed(() => new Map(this.all().map((a) => [a.id, a])));

  /** O que dá para escolher ao classificar: despesas, receitas e as suas contas. */
  readonly options = computed(() => categoryOptions(this.all()));

  /** As contas acompanhadas (as da tela Conta). */
  readonly tracked = computed(() => trackedAccounts(this.all()));

  /** Carrega uma vez; as telas chamam no construtor. Se a carga falha, a próxima chamada tenta de novo. */
  ensureLoaded(): void {
    if (!this.loaded) {
      this.loaded = true;
      this.reload().subscribe({ error: () => (this.loaded = false) });
    }
  }

  reload(): Observable<Account[]> {
    return this.api.accounts().pipe(tap((a) => this.all.set(a)));
  }

  get(id: number | null | undefined): Account | undefined {
    return id === null || id === undefined ? undefined : this.byId().get(id);
  }

  /** "Lazer › Futebol"; vazio para desconhecida. */
  label(id: number | null | undefined): string {
    return accountLabel(this.byId(), id ?? null);
  }

  /** O rótulo de uma categoria na lista: "Sem categoria" quando não há. */
  categoryLabel(id: number | null | undefined): string {
    return this.label(id) || 'Sem categoria';
  }

  /** A criada entra na lista na hora (quem cria já escolhe com ela), antes da recarga. */
  create(account: NewAccount): Observable<AccountChange> {
    return this.api.createAccount(account).pipe(
      tap((r) => {
        this.all.update((list) => (list.some((a) => a.id === r.account.id) ? list : [...list, r.account]));
        this.reload().subscribe();
      }),
    );
  }

  update(id: number, change: { name?: string; archived?: boolean }): Observable<AccountChange> {
    return this.api.updateAccount(id, change).pipe(tap(() => this.reload().subscribe()));
  }

  move(id: number, direction: 'UP' | 'DOWN'): Observable<AccountChange> {
    return this.api.moveAccount(id, direction).pipe(tap(() => this.reload().subscribe()));
  }
}
