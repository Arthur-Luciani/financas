import { Component, ElementRef, computed, inject, input, output, signal, viewChild } from '@angular/core';

import { AccountStore } from '../account/account-store';
import { apiMessage } from '../api/errors';
import { CATEGORY_KEYS, PickerGroup, pickerGroups } from '../ledger/accounts';
import { normalize } from './correction';

/** Uma linha da lista suspensa. */
interface Row {
  key: string;
  label: string;
  /** "Hobbies › " antes do nome, nas buscas */
  prefix: string;
  /** dica à direita ("3 sub", "› Futebol", "sem subcategoria") */
  hint: string;
  /** atalho de teclado (só as de topo do grupo principal) */
  kbd: string;
  /** recuo de subcategoria */
  sub: boolean;
  chevron: '' | '▸' | '▾';
  selected: boolean;
  /** linha de "criar ..." */
  create: boolean;
  /** título de grupo ("Receitas", "Suas contas"): não se escolhe */
  heading: boolean;
  separator: boolean;
  run: () => void;
}

/**
 * Seletor da contrapartida na sidebar e na revisão (protótipo-3, v2): um campo de uma linha
 * ("Hobbies › Futebol") que abre uma lista com busca. Na saída, as despesas vêm primeiro (com os
 * atalhos 1–9, 0, -); na entrada, as receitas; depois as suas contas (transferência). As
 * subcategorias ficam recuadas embaixo da mãe (com "Geral" explícito), e dá para criar categoria
 * ou subcategoria ali mesmo. A lista rola por dentro e cobre o corpo da sidebar.
 */
@Component({
  selector: 'app-category-picker',
  templateUrl: './category-picker.html',
  styleUrl: './category-picker.css',
})
export class CategoryPicker {
  protected readonly accounts = inject(AccountStore);

  /** A conta escolhida (topo = "Geral", subcategoria ou conta sua); null = sem categoria. */
  readonly value = input<number | null>(null);
  /** Para onde vai o dinheiro: decide o grupo principal. */
  readonly direction = input<'IN' | 'OUT'>('OUT');
  /** As contas da própria transação, que não são contrapartida. */
  readonly exclude = input<number[]>([]);
  readonly valueChange = output<number>();

  protected readonly isOpen = signal(false);
  protected readonly query = signal('');
  /** mães abertas na lista */
  private readonly expanded = signal<Set<number>>(new Set());
  /** criando: categoria nova, subcategoria nova (na mãe atual) ou nada */
  protected readonly creating = signal<'cat' | 'sub' | null>(null);
  protected readonly newName = signal('');
  protected readonly error = signal<string | null>(null);

  private readonly search = viewChild<ElementRef<HTMLInputElement>>('search');
  private readonly newInput = viewChild<ElementRef<HTMLInputElement>>('newInput');
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');

  protected readonly groups = computed(() => pickerGroups(this.accounts.options(), this.direction(), this.exclude()));

  /** As de topo do grupo principal, com os atalhos (a sidebar e a revisão usam). */
  readonly shortcuts = computed(() =>
    this.groups()[0]
      .nodes.slice(0, CATEGORY_KEYS.length)
      .map((node, i) => ({ key: CATEGORY_KEYS[i], node })),
  );

  protected readonly selected = computed(() => this.accounts.get(this.value()));
  protected readonly selectedTop = computed(() => {
    const c = this.selected();
    return c ? (this.accounts.get(c.parentId) ?? c) : undefined;
  });
  /** Onde nasce uma subcategoria nova: a mãe da categoria atual (as de sistema não têm). */
  protected readonly subParent = computed(() => {
    const top = this.selectedTop();
    return top && top.category && top.system === null ? top : undefined;
  });
  /** A classe da categoria nova: a do grupo principal. */
  private readonly newClass = computed(() => this.groups()[0].klass ?? 'EXPENSE');

  protected readonly rows = computed<Row[]>(() => {
    const value = this.value();
    const q = normalize(this.query().trim());
    const rows: Row[] = [];
    const row = (r: Partial<Row> & Pick<Row, 'key' | 'label' | 'run'>): Row => ({
      prefix: '',
      hint: '',
      kbd: '',
      sub: false,
      chevron: '',
      selected: false,
      create: false,
      heading: false,
      separator: false,
      ...r,
    });
    const keyOf = new Map(this.shortcuts().map((s) => [s.node.account.id, s.key]));

    if (q) {
      let exact = false;
      for (const g of this.groups()) {
        for (const n of g.nodes) {
          const c = n.account;
          if (normalize(c.name) === q) exact = true;
          if (normalize(c.name).includes(q)) {
            rows.push(
              row({
                key: `c${c.id}`,
                label: c.name,
                hint: n.children.length ? 'geral' : '',
                selected: value === c.id,
                run: () => this.pick(c.id),
              }),
            );
          }
          for (const s of n.children) {
            if (normalize(s.name) === q) exact = true;
            if (normalize(s.name).includes(q)) {
              rows.push(
                row({ key: `s${s.id}`, label: s.name, prefix: `${c.name} › `, selected: value === s.id, run: () => this.pick(s.id) }),
              );
            }
          }
        }
      }
      if (rows.length) rows[0].hint = '↵';
      if (!exact) {
        const name = this.query().trim();
        const what = this.newClass() === 'INCOME' ? 'categoria de receita' : 'categoria';
        rows.push(
          row({
            key: 'new-cat',
            label: `Criar ${what} “${name}”`,
            create: true,
            separator: rows.length > 0,
            run: () => this.create('cat', name),
          }),
        );
        const parent = this.subParent();
        if (parent) {
          rows.push(row({ key: 'new-sub', label: `Criar “${name}” em ${parent.name}`, create: true, run: () => this.create('sub', name) }));
        }
      }
      return rows;
    }

    const open = this.expanded();
    this.groups().forEach((g: PickerGroup, i) => {
      if (g.nodes.length === 0) {
        return;
      }
      if (i > 0) {
        rows.push(row({ key: `h${i}`, label: g.title, heading: true, separator: true, run: () => undefined }));
      }
      for (const n of g.nodes) {
        const c = n.account;
        const hasSubs = n.children.length > 0;
        const isOpen = hasSubs && open.has(c.id);
        const inThis = value === c.id || n.children.some((s) => s.id === value);
        const sub = n.children.find((s) => s.id === value);
        rows.push(
          row({
            key: `c${c.id}`,
            label: c.name,
            kbd: keyOf.get(c.id) ?? '',
            chevron: hasSubs ? (isOpen ? '▾' : '▸') : '',
            hint: hasSubs && !isOpen ? (sub ? `› ${sub.name}` : `${n.children.length} sub`) : '',
            selected: inThis && !isOpen,
            run: () => (hasSubs ? this.toggle(c.id) : this.pick(c.id)),
          }),
        );
        if (isOpen) {
          rows.push(
            row({
              key: `g${c.id}`,
              label: 'Geral',
              hint: 'sem subcategoria',
              sub: true,
              selected: value === c.id,
              run: () => this.pick(c.id),
            }),
          );
          for (const s of n.children) {
            rows.push(row({ key: `s${s.id}`, label: s.name, sub: true, selected: value === s.id, run: () => this.pick(s.id) }));
          }
        }
      }
    });
    return rows;
  });

  /** Abre a lista (opcionalmente já com uma mãe aberta) e põe o foco na busca. */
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
      const sel = this.list()?.nativeElement.querySelector<HTMLElement>('[data-selected="true"]');
      sel?.scrollIntoView({ block: 'center' });
    });
  }

  close(): void {
    this.isOpen.set(false);
    this.creating.set(null);
  }

  /** A lista está aberta? (a sidebar usa para o Esc fechar a lista antes de si) */
  opened(): boolean {
    return this.isOpen();
  }

  /** O atalho de teclado: escolhe a de topo sem filhas, ou abre a lista nela. */
  shortcut(key: string): boolean {
    const hit = this.shortcuts().find((s) => s.key === key);
    if (!hit) {
      return false;
    }
    if (hit.node.children.length > 0) {
      this.open(hit.node.account.id);
    } else {
      this.valueChange.emit(hit.node.account.id);
    }
    return true;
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
      this.rows()
        .find((r) => !r.heading)
        ?.run();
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

  /** Cria e já escolhe ("Natação" em Hobbies vira Hobbies › Natação). */
  protected create(kind: 'cat' | 'sub', name: string): void {
    const trimmed = name.trim();
    if (!trimmed) return;
    const parent = kind === 'sub' ? this.subParent() : undefined;
    if (kind === 'sub' && !parent) return;
    const request = parent
      ? { name: trimmed, type: 'CATEGORY' as const, parentId: parent.id }
      : { name: trimmed, type: 'CATEGORY' as const, klass: this.newClass() };
    this.accounts.create(request).subscribe({
      next: (r) => this.pick(r.account.id),
      error: (e) => this.error.set(apiMessage(e)),
    });
  }
}
