import { Injectable, computed, inject, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Observable, tap } from 'rxjs';

export interface Category {
  id: number;
  /** null = categoria de topo */
  parentId: number | null;
  name: string;
  /** ordem entre irmas; no topo, define o atalho */
  position: number;
  countsAsSpending: boolean;
  code: string | null;
  archived: boolean;
}

export interface CategoryNode {
  category: Category;
  /** atalho da revisao (so topo ativo); null se passou de 11 */
  key: string | null;
  children: Category[];
}

/** Atalhos de teclado das categorias de topo, na ordem de `position`. */
export const CATEGORY_KEYS = ['1', '2', '3', '4', '5', '6', '7', '8', '9', '0', '-'];

/**
 * Categorias compartilhadas entre as telas (revisao, mes, gerenciar). Toda alteracao
 * recarrega a lista, e quem le `tree()`/`all()` se atualiza sozinho.
 */
@Injectable({ providedIn: 'root' })
export class CategoryStore {
  private readonly http = inject(HttpClient);
  private loaded = false;

  /** Todas, inclusive arquivadas: topo primeiro, cada nivel na ordem de `position`. */
  readonly all = signal<Category[]>([]);

  /** Arvore so com as ativas - o que aparece como opcao para categorizar. */
  readonly tree = computed<CategoryNode[]>(() => {
    const active = this.all().filter((c) => !c.archived);
    return active
      .filter((c) => c.parentId === null)
      .map((category, i) => ({
        category,
        key: CATEGORY_KEYS[i] ?? null,
        children: active.filter((c) => c.parentId === category.id),
      }));
  });

  private readonly byId = computed(() => new Map(this.all().map((c) => [c.id, c])));

  /** Carrega uma vez; as telas chamam no construtor. */
  ensureLoaded(): void {
    if (!this.loaded) {
      this.loaded = true;
      this.reload().subscribe();
    }
  }

  reload(): Observable<Category[]> {
    return this.http.get<Category[]>('/api/categories').pipe(tap((c) => this.all.set(c)));
  }

  get(id: number | null): Category | undefined {
    return id === null ? undefined : this.byId().get(id);
  }

  /** "Lazer › Futebol" (ou so "Lazer"). */
  label(id: number | null): string {
    const c = this.get(id);
    if (!c) {
      return 'Sem categoria';
    }
    const parent = this.get(c.parentId);
    return parent ? `${parent.name} › ${c.name}` : c.name;
  }

  create(name: string, parentId: number | null): Observable<Category> {
    return this.http
      .post<Category>('/api/categories', { name, parentId })
      .pipe(tap(() => this.reload().subscribe()));
  }

  update(id: number, change: { name?: string; archived?: boolean }): Observable<Category> {
    return this.http.patch<Category>(`/api/categories/${id}`, change).pipe(tap(() => this.reload().subscribe()));
  }

  move(id: number, direction: 'UP' | 'DOWN'): Observable<void> {
    return this.http
      .post<void>(`/api/categories/${id}/move`, { direction })
      .pipe(tap(() => this.reload().subscribe()));
  }
}
