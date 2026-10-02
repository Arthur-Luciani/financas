import { Component, ElementRef, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';

import { Category, CategoryStore } from '../category/category-store';

/** Uma linha da lista suspensa. */
interface Row {
  key: string;
  label: string;
  /** "Hobbies › " antes do nome, nas buscas */
  prefix: string;
  /** dica a direita ("3 sub", "› Futebol", "sem subcategoria") */
  hint: string;
  /** atalho de teclado (so categorias de topo) */
  kbd: string;
  /** recuo de subcategoria */
  sub: boolean;
  chevron: '' | '▸' | '▾';
  selected: boolean;
  /** linha de "criar ..." */
  create: boolean;
  muted: boolean;
  separator: boolean;
  run: () => void;
}

/**
 * Seletor de categoria da sidebar (prototipo-3, v2): um campo de uma linha ("Hobbies ›
 * Futebol") que abre uma lista com busca, subcategorias recuadas embaixo da mae (com
 * "Geral" explicito), atalhos 1–9, 0, - e criar categoria ou subcategoria ali mesmo.
 * Clicar na mae ja escolhida so abre/fecha, sem apagar a subcategoria. A lista rola por
 * dentro e cobre o corpo da sidebar (o rodape continua visivel).
 */
@Component({
  selector: 'app-category-picker',
  templateUrl: './category-picker.html',
  styleUrl: './category-picker.css',
})
export class CategoryPicker {
  protected readonly categories = inject(CategoryStore);

  /** A categoria escolhida (topo = "Geral" ou subcategoria); null = sem categoria. */
  readonly value = input<number | null>(null);
  readonly valueChange = output<number>();

  protected readonly isOpen = signal(false);
  protected readonly query = signal('');
  /** maes abertas na lista */
  private readonly expanded = signal<Set<number>>(new Set());
  /** criando: categoria nova, subcategoria nova (na mae atual) ou nada */
  protected readonly creating = signal<'cat' | 'sub' | null>(null);
  protected readonly newName = signal('');
  protected readonly error = signal<string | null>(null);

  private readonly search = viewChild<ElementRef<HTMLInputElement>>('search');
  private readonly newInput = viewChild<ElementRef<HTMLInputElement>>('newInput');
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');

  protected readonly selected = computed(() => this.categories.get(this.value()));
  protected readonly selectedTop = computed(() => {
    const c = this.selected();
    return c ? (this.categories.get(c.parentId) ?? c) : undefined;
  });
  /** Onde nasce uma subcategoria nova: a mae da categoria atual. */
  protected readonly subParent = computed(() => {
    const top = this.selectedTop();
    return top && !top.code ? top : undefined;
  });

  protected readonly rows = computed<Row[]>(() => {
    const value = this.value();
    const q = normalize(this.query().trim());
    const tree = this.categories.tree();
    const rows: Row[] = [];
    const row = (r: Partial<Row> & Pick<Row, 'key' | 'label' | 'run'>): Row => ({
      prefix: '',
      hint: '',
      kbd: '',
      sub: false,
      chevron: '',
      selected: false,
      create: false,
      muted: false,
      separator: false,
      ...r,
    });

    if (q) {
      let exact = false;
      for (const n of tree) {
        const c = n.category;
        if (normalize(c.name) === q) exact = true;
        if (normalize(c.name).includes(q)) {
          rows.push(row({ key: `c${c.id}`, label: c.name, hint: n.children.length ? 'geral' : '', selected: value === c.id, run: () => this.pick(c.id) }));
        }
        for (const s of n.children) {
          if (normalize(s.name) === q) exact = true;
          if (normalize(s.name).includes(q)) {
            rows.push(row({ key: `s${s.id}`, label: s.name, prefix: `${c.name} › `, selected: value === s.id, run: () => this.pick(s.id) }));
          }
        }
      }
      if (rows.length) rows[0].hint = '↵';
      if (!exact) {
        const name = this.query().trim();
        rows.push(row({ key: 'new-cat', label: `Criar categoria “${name}”`, create: true, separator: rows.length > 0, run: () => this.create('cat', name) }));
        const parent = this.subParent();
        if (parent) {
          rows.push(row({ key: 'new-sub', label: `Criar “${name}” em ${parent.name}`, create: true, run: () => this.create('sub', name) }));
        }
      }
      return rows;
    }

    const open = this.expanded();
    for (const n of tree) {
      const c = n.category;
      const hasSubs = n.children.length > 0;
      const isOpen = hasSubs && open.has(c.id);
      const inThis = value === c.id || n.children.some((s) => s.id === value);
      const sub = n.children.find((s) => s.id === value);
      rows.push(
        row({
          key: `c${c.id}`,
          label: c.name,
          kbd: n.key ?? '',
          chevron: hasSubs ? (isOpen ? '▾' : '▸') : '',
          hint: hasSubs && !isOpen ? (sub ? `› ${sub.name}` : `${n.children.length} sub`) : '',
          selected: inThis && !isOpen,
          muted: !!c.code,
          separator: !!c.code,
          run: () => (hasSubs ? this.toggle(c.id) : this.pick(c.id)),
        }),
      );
      if (isOpen) {
        rows.push(row({ key: `g${c.id}`, label: 'Geral', hint: 'sem subcategoria', sub: true, selected: value === c.id, run: () => this.pick(c.id) }));
        for (const s of n.children) {
          rows.push(row({ key: `s${s.id}`, label: s.name, sub: true, selected: value === s.id, run: () => this.pick(s.id) }));
        }
      }
    }
    return rows;
  });

  /** Abre a lista (opcionalmente ja com uma mae aberta) e poe o foco na busca. */
  open(topId?: number): void {
    const top = topId ?? this.selectedTop()?.id;
    if (top !== undefined) {
      this.expanded.update((s) => new Set(s).add(top));
    }
    this.query.set('');
    this.creating.set(null);
    this.error.set(null);
    this.isOpen.set(true);
    setTimeout(() => {
      this.search()?.nativeElement.focus();
      const sel = this.list()?.nativeElement.querySelector<HTMLElement>('[data-selected="true"], [data-top="' + top + '"]');
      sel?.scrollIntoView({ block: 'center' });
    });
  }

  close(): void {
    this.isOpen.set(false);
    this.creating.set(null);
  }

  /** A lista esta aberta? (a sidebar usa para o Esc fechar a lista antes de si) */
  opened(): boolean {
    return this.isOpen();
  }

  protected toggle(id: number): void {
    this.expanded.update((s) => {
      const next = new Set(s);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  protected pick(id: number): void {
    this.valueChange.emit(id);
    this.close();
  }

  protected onSearchKey(e: KeyboardEvent): void {
    if (e.key === 'Enter') {
      e.preventDefault();
      this.rows()[0]?.run();
    } else if (e.key === 'Escape') {
      e.preventDefault();
      e.stopPropagation();
      if (this.query()) this.query.set('');
      else this.close();
    }
  }

  protected startCreate(kind: 'cat' | 'sub'): void {
    this.creating.set(kind);
    this.newName.set(this.query().trim());
    setTimeout(() => this.newInput()?.nativeElement.focus());
  }

  protected onNewKey(e: KeyboardEvent): void {
    if (e.key === 'Enter') {
      e.preventDefault();
      this.create(this.creating() ?? 'cat', this.newName());
    } else if (e.key === 'Escape') {
      e.preventDefault();
      e.stopPropagation();
      this.creating.set(null);
    }
  }

  /** Cria e ja escolhe ("Natacao" em Hobbies vira Hobbies › Natacao). */
  protected create(kind: 'cat' | 'sub', name: string): void {
    const trimmed = name.trim();
    if (!trimmed) return;
    const parent = kind === 'sub' ? this.subParent() : undefined;
    if (kind === 'sub' && !parent) return;
    this.categories.create(trimmed, parent?.id ?? null).subscribe({
      next: (c: Category) => this.pick(c.id),
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Não foi possível criar a categoria.'),
    });
  }
}

function normalize(s: string): string {
  return s.normalize('NFD').replace(/\p{Diacritic}/gu, '').toLowerCase();
}
