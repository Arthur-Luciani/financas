import { Component, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { Observable } from 'rxjs';

import { AccountStore } from '../ledger/account-store';
import { AccountChange } from '../api/ledger-api';
import { apiMessage } from '../api/errors';
import { Account } from '../api/types';
import { UndoService } from '../shared/undo';
import { CATEGORY_KEYS, accountTree } from '../ledger/accounts';
import { Dialog } from '../shared/ui/dialog';
import { PageHeader } from '../shared/ui/page-header';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Tag } from '../shared/ui/tag';
import { Tip } from '../shared/ui/tip';

type Kind = 'EXPENSE' | 'INCOME';

/**
 * Gerenciar categorias (contas de despesa e de receita, ADR-0014, item 2), em duas abas: criar (de
 * topo ou subcategoria), renomear, reordenar (a ordem das despesas de topo define os atalhos da
 * revisão) e arquivar/restaurar. Nada é apagado: categoria arquivada some das opções, mas o que já
 * está nela fica. Receitas e Rendimentos são automáticas: não se renomeiam nem têm subcategorias.
 */
@Component({
  selector: 'app-categories-page',
  imports: [Dialog, PageHeader, Segmented, Tag, Tip],
  templateUrl: './categories-page.html',
  styleUrl: './categories-page.css',
})
export class CategoriesPage {
  protected readonly store = inject(AccountStore);
  private readonly undo = inject(UndoService);

  protected readonly kinds: SegmentOption<Kind>[] = [
    { id: 'EXPENSE', label: 'Despesas' },
    { id: 'INCOME', label: 'Receitas' },
  ];
  protected readonly kind = signal<Kind>('EXPENSE');

  /** id em edição de nome; 'new' = nova de topo; 'sub-<id>' = nova subcategoria de <id> */
  protected readonly editing = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);
  private readonly newTop = viewChild<ElementRef<HTMLInputElement>>('newTop');

  private readonly ofKind = computed(() => this.store.all().filter((a) => a.category && a.klass === this.kind()));

  /** A árvore das ativas, com o atalho da revisão nas despesas de topo. */
  protected readonly tree = computed(() =>
    accountTree(this.ofKind().filter((a) => !a.archived)).map((node, i) => ({
      ...node,
      key: this.kind() === 'EXPENSE' ? (CATEGORY_KEYS[i] ?? null) : null,
    })),
  );

  protected readonly archived = computed(() => this.ofKind().filter((a) => a.archived));

  constructor() {
    this.store.ensureLoaded();
    // o pop-up abre com o cursor no campo do nome
    effect(() => this.newTop()?.nativeElement.focus());
  }

  protected setKind(kind: Kind): void {
    this.kind.set(kind);
    this.cancel();
  }

  protected parentName(a: Account): string | null {
    return this.store.get(a.parentId)?.name ?? null;
  }

  protected startEdit(key: string): void {
    this.editing.set(key);
    this.error.set(null);
  }

  protected cancel(): void {
    this.editing.set(null);
    this.error.set(null);
  }

  protected createTop(name: string): void {
    this.run(this.store.create({ name: name.trim(), type: 'CATEGORY', klass: this.kind() }), `Categoria criada: ${name.trim()}`);
  }

  protected createSub(parent: Account, name: string): void {
    this.run(
      this.store.create({ name: name.trim(), type: 'CATEGORY', parentId: parent.id }),
      `Subcategoria criada: ${parent.name} › ${name.trim()}`,
    );
  }

  protected rename(a: Account, name: string): void {
    if (name.trim() === a.name) {
      this.cancel();
      return;
    }
    this.run(this.store.update(a.id, { name: name.trim() }), `Renomeada: ${name.trim()}`);
  }

  protected archive(a: Account): void {
    this.run(this.store.update(a.id, { archived: true }), `Arquivada: ${a.name}`);
  }

  protected restore(a: Account): void {
    this.run(this.store.update(a.id, { archived: false }), `Restaurada: ${a.name}`);
  }

  protected move(a: Account, direction: 'UP' | 'DOWN'): void {
    this.run(this.store.move(a.id, direction), '');
  }

  private run(action: Observable<AccountChange>, done: string): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: (r) => {
        this.busy.set(false);
        this.editing.set(null);
        if (done) {
          this.undo.offer(done, '', r.changeSetId);
        }
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(apiMessage(e));
      },
    });
  }
}
