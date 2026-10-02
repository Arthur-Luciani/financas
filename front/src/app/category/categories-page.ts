import { Component, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Observable } from 'rxjs';

import { Category, CategoryStore } from './category-store';
import { PageHeader } from '../shared/ui/page-header';
import { Tag } from '../shared/ui/tag';

/**
 * Gerenciar categorias: criar (de topo ou subcategoria), renomear, reordenar (a ordem do
 * topo define os atalhos da revisao) e arquivar/restaurar. Nada e apagado: categoria
 * arquivada some das opcoes, mas o historico continua.
 */
@Component({
  selector: 'app-categories-page',
  imports: [PageHeader, Tag],
  templateUrl: './categories-page.html',
  styleUrl: './categories-page.css',
})
export class CategoriesPage {
  protected readonly store = inject(CategoryStore);

  /** id em edicao de nome; 'new' = nova de topo; 'sub-<id>' = nova subcategoria de <id> */
  protected readonly editing = signal<string | null>(null);
  protected readonly error = signal<string | null>(null);
  protected readonly busy = signal(false);

  protected readonly archived = computed(() => this.store.all().filter((c) => c.archived));

  constructor() {
    this.store.ensureLoaded();
  }

  protected parentName(c: Category): string | null {
    return this.store.get(c.parentId)?.name ?? null;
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
    this.run(this.store.create(name.trim(), null));
  }

  protected createSub(parent: Category, name: string): void {
    this.run(this.store.create(name.trim(), parent.id));
  }

  protected rename(c: Category, name: string): void {
    if (name.trim() === c.name) {
      this.cancel();
      return;
    }
    this.run(this.store.update(c.id, { name: name.trim() }));
  }

  protected archive(c: Category): void {
    this.run(this.store.update(c.id, { archived: true }));
  }

  protected restore(c: Category): void {
    this.run(this.store.update(c.id, { archived: false }));
  }

  protected move(c: Category, direction: 'UP' | 'DOWN'): void {
    this.run(this.store.move(c.id, direction));
  }

  private run(action: Observable<unknown>): void {
    if (this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    action.subscribe({
      next: () => {
        this.busy.set(false);
        this.editing.set(null);
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? 'Não foi possível salvar.');
      },
    });
  }
}
