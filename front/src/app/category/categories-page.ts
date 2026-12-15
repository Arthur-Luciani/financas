import { Component, ElementRef, computed, effect, inject, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { Observable, combineLatest, switchMap } from 'rxjs';

import { AccountStore } from '../ledger/account-store';
import { AccountChange, AccountTreePage, AccountTreeRow, LedgerApi } from '../api/ledger-api';
import { apiMessage } from '../api/errors';
import { Account } from '../api/types';
import { UndoService } from '../shared/undo';
import { CATEGORY_KEYS } from '../ledger/accounts';
import { PAGE_SIZE, clampPage, pageCount, resetPageOnChange, urlPage } from '../shared/pagination';
import { Dialog } from '../shared/ui/dialog';
import { Pagination } from '../shared/ui/pagination';
import { PageHeader } from '../shared/ui/page-header';
import { SegmentOption, Segmented } from '../shared/ui/segmented';
import { Tag } from '../shared/ui/tag';
import { Tip } from '../shared/ui/tip';
import { Viewport } from '../shared/viewport';

type Kind = 'EXPENSE' | 'INCOME';

/** Uma mãe da página (nula se ela ficou na página anterior) com as filhas que estão nesta. */
interface TreeItem {
  top: AccountTreeRow | null;
  children: AccountTreeRow[];
  key: string | null;
}

/**
 * Gerenciar categorias (contas de despesa e de receita, ADR-0014, item 2), em duas abas: criar (de
 * topo ou subcategoria), renomear, reordenar (a ordem das despesas de topo define os atalhos da
 * revisão) e arquivar/restaurar. Nada é apagado: categoria arquivada some das opções, mas o que já
 * está nela fica. Receitas e Rendimentos são automáticas: não se renomeiam nem têm subcategorias.
 */
@Component({
  selector: 'app-categories-page',
  imports: [Dialog, PageHeader, Pagination, Segmented, Tag, Tip],
  templateUrl: './categories-page.html',
  styleUrl: './categories-page.css',
})
export class CategoriesPage {
  protected readonly store = inject(AccountStore);
  protected readonly phone = inject(Viewport).phone;
  private readonly api = inject(LedgerApi);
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

  /** A página aberta: a árvore das ativas e, nas últimas páginas, as arquivadas (#558, etapa 8). */
  private readonly data = signal<AccountTreePage | null>(null);
  protected readonly loading = signal(true);
  private readonly url = urlPage();
  protected readonly total = computed(() => this.data()?.total ?? 0);
  protected readonly page = computed(() => clampPage(this.url.page(), pageCount(this.total())));

  /**
   * As mães da página com as filhas dela, na ordem; se a página começa numa filha (a mãe ficou na anterior), o primeiro
   * item não tem a linha da mãe. O atalho da revisão é o lugar da despesa de topo.
   */
  protected readonly tree = computed<TreeItem[]>(() => {
    const items: TreeItem[] = [];
    for (const row of this.data()?.rows ?? []) {
      if (row.rank < 0) {
        continue;
      }
      if (row.account.parentId === null) {
        items.push({ top: row, children: [], key: this.kind() === 'EXPENSE' ? (CATEGORY_KEYS[row.rank] ?? null) : null });
      } else if (items.length === 0) {
        items.push({ top: null, children: [row], key: null });
      } else {
        items[items.length - 1].children.push(row);
      }
    }
    return items;
  });

  protected readonly archived = computed(() => (this.data()?.rows ?? []).filter((r) => r.rank < 0).map((r) => r.account));

  constructor() {
    // o pop-up abre com o cursor no campo do nome
    effect(() => this.newTop()?.nativeElement.focus());
    resetPageOnChange(this.url, () => this.kind());
    // a página, a aba e qualquer alteração de conta (a `version` do cadastro) pedem a página ao servidor
    combineLatest([toObservable(this.kind), toObservable(this.url.page), toObservable(this.store.version)])
      .pipe(
        switchMap(([kind, page]) => this.api.categoryTree(kind, (page - 1) * PAGE_SIZE, PAGE_SIZE)),
        takeUntilDestroyed(),
      )
      .subscribe({
        next: (page) => {
          this.store.put(page.rows.map((r) => r.account));
          this.data.set(page);
          this.loading.set(false);
          // a página passou do fim (arquivou ou desfez): vai para a última
          const last = pageCount(page.total);
          if (this.url.page() > last) this.url.go(last);
        },
        error: () => this.loading.set(false),
      });
  }

  protected goTo(page: number): void {
    this.url.go(page);
    window.scrollTo?.({ top: 0 });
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
