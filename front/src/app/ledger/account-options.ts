import { Injectable, computed, effect, inject, signal, untracked } from '@angular/core';
import { forkJoin } from 'rxjs';

import { AccountOption, LedgerApi } from '../api/ledger-api';
import { Account } from '../api/types';
import { AccountStore } from './account-store';
import { AccountNode, CategoryOptions } from './accounts';

/** Quantas mães por pedido de filhas (o teto do servidor). */
const CHUNK = 100;

/**
 * O que dá para escolher como contrapartida, sob demanda (#558, etapa 8): as categorias de topo de cada classe e as
 * suas contas vêm de uma vez; as filhas de uma mãe, só quando ela abre (ou quando a tela precisa de todas). Quando uma
 * conta muda, o que já foi carregado se renova.
 */
@Injectable({ providedIn: 'root' })
export class AccountOptions {
  private readonly api = inject(LedgerApi);
  private readonly store = inject(AccountStore);

  private readonly expenses = signal<AccountOption[] | null>(null);
  private readonly incomes = signal<AccountOption[] | null>(null);
  private readonly own = signal<Account[] | null>(null);
  private readonly kids = signal<ReadonlyMap<number, Account[]>>(new Map());
  private started = false;
  private wantAll = false;
  private readonly asking = new Set<number>();

  /** O que dá para escolher, com as filhas das mães já carregadas. */
  readonly options = computed<CategoryOptions>(() => {
    const kids = this.kids();
    const node = (o: AccountOption): AccountNode => ({ account: o.account, children: kids.get(o.account.id) ?? [], count: o.children });
    return {
      expenses: (this.expenses() ?? []).map(node),
      incomes: (this.incomes() ?? []).map(node),
      own: this.own() ?? [],
    };
  });

  /** Já chegaram as categorias de topo e as suas contas? */
  readonly ready = computed(() => this.expenses() !== null && this.incomes() !== null && this.own() !== null);

  constructor() {
    // uma alteração de conta renova o que já está carregado
    let seen = this.store.version();
    effect(() => {
      const version = this.store.version();
      if (version !== seen) {
        seen = version;
        untracked(() => this.refresh());
      }
    });
  }

  /** Carrega as de topo e as suas contas, uma vez (as telas chamam ao precisar). */
  ensureTops(): void {
    if (!this.started) {
      this.started = true;
      this.loadTops();
    }
  }

  /** Carrega as filhas destas mães, as que ainda não vieram. */
  ensureChildren(parentIds: number[]): void {
    const missing = parentIds.filter((id) => !this.kids().has(id) && !this.asking.has(id));
    if (missing.length > 0) {
      this.loadChildren(missing);
    }
  }

  /** As filhas de todas as mães de topo (o filtro de categoria da tela Transações). */
  ensureAllChildren(): void {
    this.wantAll = true;
    this.ensureTops();
    this.loadAllChildren();
  }

  private loadAllChildren(): void {
    if (this.wantAll) {
      const withKids = [...(this.expenses() ?? []), ...(this.incomes() ?? [])].filter((o) => o.children > 0).map((o) => o.account.id);
      this.ensureChildren(withKids);
    }
  }

  private refresh(): void {
    if (!this.started) {
      return;
    }
    const loaded = [...this.kids().keys()];
    this.loadTops();
    if (loaded.length > 0) {
      this.loadChildren(loaded);
    }
  }

  private loadTops(): void {
    forkJoin([this.api.optionTops('EXPENSE'), this.api.optionTops('INCOME'), this.api.optionOwn()]).subscribe({
      next: ([expenses, incomes, own]) => {
        this.expenses.set(expenses);
        this.incomes.set(incomes);
        this.own.set(own);
        this.store.put([...expenses.map((o) => o.account), ...incomes.map((o) => o.account), ...own]);
        this.loadAllChildren();
      },
      error: () => (this.started = false),
    });
  }

  private loadChildren(parentIds: number[]): void {
    parentIds.forEach((id) => this.asking.add(id));
    const chunks: number[][] = [];
    for (let i = 0; i < parentIds.length; i += CHUNK) {
      chunks.push(parentIds.slice(i, i + CHUNK));
    }
    forkJoin(chunks.map((c) => this.api.optionChildren(c))).subscribe({
      next: (lists) => {
        const found = lists.flat();
        this.store.put(found);
        this.kids.update((current) => {
          // só as mães pedidas mudam: o que outro pedido trouxe ao mesmo tempo fica
          const next = new Map(current);
          for (const id of parentIds) next.set(id, []);
          for (const child of found) next.get(child.parentId!)?.push(child);
          return next;
        });
        parentIds.forEach((id) => this.asking.delete(id));
      },
      error: () => parentIds.forEach((id) => this.asking.delete(id)),
    });
  }
}
