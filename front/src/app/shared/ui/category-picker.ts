import { NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, booleanAttribute, computed, effect, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { catchError, debounceTime, distinctUntilChanged, map, of, switchMap } from 'rxjs';

import { AccountOptions } from '../../ledger/account-options';
import { AccountStore } from '../../ledger/account-store';
import { AccountSearch, LedgerApi } from '../../api/ledger-api';
import { apiMessage } from '../../api/errors';
import { CATEGORY_KEYS, PickerGroup, pickerGroups } from '../../ledger/accounts';
import { ComboList, comboKey } from '../combobox';
import { normalize } from '../rule-text';
import { Popover } from './popover';
import { subcategoryOf } from '../category-search';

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
  /** o id da mãe, se a linha é uma mãe com subcategorias (aberta ou fechada) */
  mother: number | null;
  /** o id da mãe, se a linha é uma subcategoria ("Geral" inclusive) dela */
  childOf: number | null;
  selected: boolean;
  /** título de grupo recolhível do modo compacto: abre e fecha o grupo */
  group: boolean;
  /** linha de "criar ..." */
  create: boolean;
  /** título de grupo ("Receitas", "Suas contas"): não se escolhe */
  heading: boolean;
  separator: boolean;
  /** a linha que as setas marcam e o ↵ escolhe */
  active: boolean;
  /** a conta que a linha escolhe; nula se ela abre, cria ou é título */
  accountId: number | null;
  run: () => void;
}

/**
 * Seletor da contrapartida (protótipo-3, v2). Na sidebar, um campo de uma linha ("Hobbies › Futebol")
 * que abre uma lista com busca, com os atalhos 1–9, 0, - nas de topo do grupo principal; a lista rola
 * por dentro e cobre o corpo da sidebar. Na revisão (`inline`), a busca é um campo no cartão e a lista
 * fica suspensa embaixo dele, aberta só com o foco na busca (ou ao digitar), sem atalhos, com o ↵ na
 * linha marcada e as subcategorias do grupo principal já abertas (#280).
 *
 * Na saída, as despesas vêm primeiro; na entrada, as receitas; depois as suas contas
 * (transferência). As subcategorias ficam recuadas embaixo da mãe (com "Geral" explícito). A busca
 * acha pelo caminho inteiro ("sau farm" → Saúde › Farmácia), as setas andam pela lista e o ↵
 * escolhe; dá para criar categoria ou subcategoria ali mesmo ("Lazer Natação" → criar em Lazer). A busca, as teclas e
 * a linha marcada são a base comum das listas suspensas (`ComboList` e `comboKey`, `shared/combobox.ts`, #476); por
 * cima ficam a árvore (← e →), os atalhos e o criar.
 */
@Component({
  selector: 'app-category-picker',
  host: { '[class.compact]': 'compact()', '[class.sheet]': 'sheet()' },
  imports: [NgTemplateOutlet, Popover],
  templateUrl: './category-picker.html',
  styleUrl: './category-picker.css',
})
export class CategoryPicker {
  protected readonly accounts = inject(AccountStore);
  private readonly suggestions = inject(AccountOptions);
  private readonly api = inject(LedgerApi);

  /** A conta escolhida (topo = "Geral", subcategoria ou conta sua); null = sem categoria. */
  readonly value = input<number | null>(null);
  /** Para onde vai o dinheiro: decide o grupo principal. */
  readonly direction = input<'IN' | 'OUT'>('OUT');
  /** As contas da própria transação, que não são contrapartida. */
  readonly exclude = input<number[]>([]);
  /** No lugar (a revisão): a busca no cartão e a lista suspensa, sem atalhos, com as subcategorias do grupo principal abertas. */
  readonly inline = input(false, { transform: booleanAttribute });
  /**
   * No card de regra: a lista abre ancorada ao campo, do tamanho dele, com rolagem por dentro, sem atalhos e com
   * os grupos fora do principal recolhidos (#345).
   */
  readonly compact = input(false, { transform: booleanAttribute });
  /**
   * Numa folha própria (a "Outra categoria…" do celular, #627): a busca e a lista em dois níveis sempre à vista, sem
   * campo nem lista suspensa, com as linhas de 44px; quem usa põe o seletor num diálogo de tela cheia.
   */
  readonly sheet = input(false, { transform: booleanAttribute });
  /** No celular: linhas de 44px e a lista na largura do campo. */
  readonly touch = input(false, { transform: booleanAttribute });
  /** O texto da busca no `inline` ("Outra categoria… digite qualquer letra"). */
  readonly placeholder = input('Buscar ou criar categoria');
  /** Ocupado (a revisão gravando): não escolhe nem cria. */
  readonly disabled = input(false);
  readonly valueChange = output<number>();
  /**
   * A conta que a escolha daria agora: a da linha sob o mouse ou a marcada pelas setas e pela busca (com o
   * foco nela); nula fora da lista. A revisão grava a apontada com o ↵.
   */
  readonly targetChange = output<number | null>();

  protected readonly isOpen = signal(false);
  /** mães que o usuário abriu ou fechou (no `inline`, as do grupo principal começam abertas) */
  private readonly expanded = signal<Set<number>>(new Set());
  /** grupos (por posição) que o usuário abriu ou fechou no modo compacto */
  private readonly toggledGroups = signal<Set<number>>(new Set());
  /** criando: categoria nova, subcategoria nova (na mãe atual) ou nada */
  protected readonly creating = signal<'cat' | 'sub' | null>(null);
  protected readonly newName = signal('');
  protected readonly error = signal<string | null>(null);
  /** a linha sob o mouse (o alvo do `targetChange`) */
  private pointed: Row | null = null;
  /** uma criação em andamento: o segundo ↵ ou clique não cria de novo */
  private saving = false;

  private readonly search = viewChild<ElementRef<HTMLInputElement>>('search');
  private readonly newInput = viewChild<ElementRef<HTMLInputElement>>('newInput');
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');
  private readonly field = viewChild<ElementRef<HTMLElement>>('field');
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** No `inline`: o foco está no seletor (na busca ou no rodapé de criar), e a lista suspensa aparece. */
  protected readonly focused = signal(false);
  /** a busca, a linha marcada e as setas: a base comum das listas suspensas */
  private readonly combo = new ComboList('category-list', () => this.list()?.nativeElement);
  protected readonly query = this.combo.query;
  /** o id da lista, para o `aria-controls` da busca */
  protected readonly listId = this.combo.id;

  /** O que a busca achou no servidor, com o texto a que responde (a busca espera o digitar parar). */
  private readonly found = signal<{ q: string; direction: 'IN' | 'OUT'; result: AccountSearch } | null>(null);
  private readonly searchKey = computed(() => ({ q: this.combo.query().trim(), direction: this.direction() }));

  constructor() {
    this.suggestions.ensureTops();
    // a lista aberta precisa das filhas das mães abertas (e, no `inline`, das do grupo principal)
    effect(() => {
      const ids = new Set(this.expanded());
      const selectedTop = this.selectedTop();
      if (selectedTop) {
        ids.add(selectedTop.id);
      }
      if (this.inline()) {
        this.groups()[0].nodes.forEach((n) => ids.add(n.account.id));
      }
      const withKids = this.groups()
        .flatMap((g) => g.nodes)
        .filter((n) => n.count > 0 && ids.has(n.account.id))
        .map((n) => n.account.id);
      this.suggestions.ensureChildren(withKids);
    });
    // a busca é do servidor: espera o digitar parar e descarta a resposta de um texto que já passou
    toObservable(this.searchKey)
      .pipe(
        debounceTime(120),
        distinctUntilChanged((a, b) => a.q === b.q && a.direction === b.direction),
        switchMap(({ q, direction }) =>
          q
            ? this.api.searchOptions(q, direction).pipe(
                map((result) => ({ q, direction, result })),
                // falhou: sem achados (o criar fica oferecido), em vez de "Buscando…" para sempre
                catchError(() => of({ q, direction, result: { hits: [], exact: false } })),
              )
            : of(null),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((r) => {
        this.found.set(r);
        this.accounts.put(r?.result.hits.flatMap((h) => (h.parent ? [h.account, h.parent] : [h.account])) ?? []);
        // as linhas mudaram: o alvo (a linha marcada) é outro
        this.emitActive();
      });
  }

  protected readonly groups = computed(() => pickerGroups(this.suggestions.options(), this.direction(), this.exclude()));

  /** As de topo do grupo principal, com os atalhos (só a sidebar). */
  readonly shortcuts = computed(() =>
    this.inline() || this.compact() || this.sheet()
      ? []
      : this.groups()[0]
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
      mother: null,
      childOf: null,
      selected: false,
      create: false,
      group: false,
      heading: false,
      separator: false,
      active: false,
      accountId: null,
      ...r,
    });
    const keyOf = new Map(this.shortcuts().map((s) => [s.node.account.id, s.key]));

    if (q) {
      const name = this.query().trim();
      const answer = this.found();
      if (answer?.q !== name || answer.direction !== this.direction()) {
        // a resposta ainda não chegou: nada para escolher nem criar com o texto de antes
        rows.push(row({ key: 'searching', label: 'Buscando…', heading: true, run: () => undefined }));
        return this.markActive(rows);
      }
      for (const h of answer.result.hits) {
        rows.push(
          row({
            key: `${h.parent ? 's' : 'c'}${h.account.id}`,
            label: h.account.name,
            prefix: h.parent ? `${h.parent.name} › ` : '',
            selected: value === h.account.id,
            accountId: h.account.id,
            run: () => this.pick(h.account.id),
          }),
        );
      }
      if (!answer.result.exact) {
        // "Lazer Natação": criar na mãe digitada vem antes de criar uma categoria com o texto todo
        const under = subcategoryOf(this.groups(), name);
        if (under) {
          rows.push(
            row({
              key: 'new-under',
              label: `Criar “${under.name}” em ${under.parent.name}`,
              create: true,
              separator: rows.length > 0,
              run: () => this.create(under.name, under.parent.id),
            }),
          );
        }
        const what = this.newClass() === 'INCOME' ? 'categoria de receita' : 'categoria';
        rows.push(
          row({
            key: 'new-cat',
            label: `Criar ${what} “${name}”`,
            create: true,
            separator: rows.length > 0 && !under,
            run: () => this.create(name),
          }),
        );
        const parent = this.subParent();
        if (parent && parent.id !== under?.parent.id) {
          rows.push(
            row({ key: 'new-sub', label: `Criar “${name}” em ${parent.name}`, create: true, run: () => this.create(name, parent.id) }),
          );
        }
      }
      return this.markActive(rows);
    }

    const toggled = this.expanded();
    this.groups().forEach((g: PickerGroup, i) => {
      if (g.nodes.length === 0) {
        return;
      }
      const folded = this.compact() && i > 0 && !this.groupOpen(i, g);
      if (this.compact() && i > 0) {
        rows.push(
          row({
            key: `h${i}`,
            label: g.title,
            group: true,
            separator: true,
            chevron: folded ? '▸' : '▾',
            hint: String(g.nodes.length),
            run: () => this.toggleGroup(i),
          }),
        );
      } else if (i > 0) {
        rows.push(row({ key: `h${i}`, label: g.title, heading: true, separator: true, run: () => undefined }));
      }
      if (folded) {
        return;
      }
      for (const n of g.nodes) {
        const c = n.account;
        const hasSubs = n.count > 0;
        // no inline, as do grupo principal começam abertas e o clique as fecha
        const isOpen = hasSubs && toggled.has(c.id) !== (this.inline() && i === 0);
        const chosen = this.selected();
        const sub = chosen && chosen.parentId === c.id ? chosen : undefined;
        const inThis = value === c.id || sub !== undefined;
        rows.push(
          row({
            key: `c${c.id}`,
            label: c.name,
            kbd: keyOf.get(c.id) ?? '',
            chevron: hasSubs ? (isOpen ? '▾' : '▸') : '',
            mother: hasSubs ? c.id : null,
            hint: hasSubs && !isOpen ? (sub ? `› ${sub.name}` : `${n.count} sub`) : '',
            selected: inThis && !isOpen,
            accountId: hasSubs ? null : c.id,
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
              childOf: c.id,
              selected: value === c.id,
              accountId: c.id,
              run: () => this.pick(c.id),
            }),
          );
          for (const s of n.children) {
            rows.push(
              row({
                key: `s${s.id}`,
                label: s.name,
                sub: true,
                childOf: c.id,
                selected: value === s.id,
                accountId: s.id,
                run: () => this.pick(s.id),
              }),
            );
          }
        }
      }
    });
    return this.markActive(rows);
  });

  /** No compacto, um grupo fora do principal está aberto se o usuário o abriu (ou fechou o que tinha a escolha). */
  private groupOpen(i: number, g: PickerGroup): boolean {
    const chosen = this.selected();
    const hasValue = g.nodes.some((n) => n.account.id === this.value() || n.account.id === chosen?.parentId);
    return this.toggledGroups().has(i) !== hasValue;
  }

  private toggleGroup(i: number): void {
    this.toggledGroups.update((s) => {
      const next = new Set(s);
      if (next.has(i)) next.delete(i);
      else next.add(i);
      return next;
    });
  }

  /** Marca a linha ativa: a n-ésima escolhível (títulos de grupo não contam), presa ao fim da lista; no `inline`, com o ↵. */
  private markActive(rows: Row[]): Row[] {
    const target = this.combo.mark(rows);
    if (target && this.inline()) {
      target.kbd = '↵';
    }
    return rows;
  }

  /** O título da lista suspensa: "Nada encontrado" quando a busca só oferece criar. */
  protected readonly listTitle = computed(() => (this.rows().some((r) => !r.create && !r.heading) ? 'Categorias' : 'Nada encontrado'));

  /** Abre a lista (opcionalmente já com uma mãe aberta) e põe o foco na busca. */
  open(topId?: number): void {
    const top = topId ?? this.selectedTop()?.id;
    if (top !== undefined) {
      this.expanded.update((s) => new Set(s).add(top));
    }
    this.setQuery('');
    this.toggledGroups.set(new Set());
    this.creating.set(null);
    this.error.set(null);
    this.isOpen.set(true);
    setTimeout(() => {
      this.search()?.nativeElement.focus();
      const sel = this.list()?.nativeElement.querySelector<HTMLElement>('[data-selected="true"]');
      sel?.scrollIntoView({ block: 'center' });
    });
  }

  /** Põe o foco na busca (no `inline`; a revisão usa no `/`). */
  focus(): void {
    this.search()?.nativeElement.focus();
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
    if (hit.node.count > 0) {
      this.open(hit.node.account.id);
    } else {
      this.valueChange.emit(hit.node.account.id);
    }
    return true;
  }

  protected toggle(id: number): void {
    this.combo.active.set(0);
    this.flip(id);
  }

  private flip(id: number): void {
    this.expanded.update((s) => {
      const next = new Set(s);
      if (next.has(id)) next.delete(id);
      else next.add(id);
      return next;
    });
  }

  protected pick(id: number): void {
    if (this.disabled()) return;
    this.valueChange.emit(id);
    this.close();
    this.refocusField();
    if (this.inline()) {
      // escolhida, a lista suspensa fecha e a busca volta vazia
      this.setQuery('');
      this.search()?.nativeElement.blur();
      this.focused.set(false);
      this.hover(null);
    }
  }

  protected focusIn(): void {
    if (!this.focused()) {
      // o erro de uma criação que falhou não fica no lugar dos links de criar
      this.error.set(null);
    }
    this.focused.set(true);
  }

  /** O id da linha no `inline`, para o `aria-activedescendant` da busca. */
  protected rowId(r: Row): string {
    return this.combo.rowId(r);
  }

  /** A linha marcada, que o leitor de tela anuncia enquanto o foco fica na busca. */
  protected readonly activeRowId = computed(() => {
    const r = this.rows().find((x) => x.active);
    return this.inline() && this.focused() && r ? this.rowId(r) : null;
  });

  /** O foco saiu do seletor (não só da busca para o rodapé): a lista fecha e o alvo dela sai. */
  protected focusOut(e: FocusEvent): void {
    const next = e.relatedTarget as Node | null;
    if (next && this.host.nativeElement.contains(next)) return;
    this.focused.set(false);
    this.creating.set(null);
    this.hover(null);
  }

  /** O mousedown na lista suspensa não tira o foco da busca: o clique escolhe a linha com a lista aberta. */
  protected keepFocus(e: MouseEvent): void {
    if (!(e.target instanceof HTMLInputElement)) e.preventDefault();
  }

  protected setQuery(text: string): void {
    this.combo.setQuery(text);
    // a lista muda embaixo do mouse: a linha que ele apontava sai
    this.pointed = null;
    this.emitActive();
  }

  /**
   * A linha sob o mouse fica marcada e vira o alvo (o ↵ escolhe a que está sob ele); fora da lista, o alvo volta a ser a
   * marcada (com o foco na busca) ou nada. Pelo `mousemove`: a linha que passa sob o mouse parado enquanto as setas
   * rolam a lista não toma a marca.
   */
  protected hover(row: Row | null): void {
    // o mousemove repete a mesma linha: só a troca de linha conta
    if ((row?.key ?? null) === (this.pointed?.key ?? null)) {
      return;
    }
    this.pointed = row;
    if (row) {
      this.combo.point(this.rows(), row);
    }
    this.emitActive();
  }

  /**
   * O alvo: a linha sob o mouse; senão a marcada, se a busca tem o foco; senão nenhum. O mousedown que
   * começa um clique tira o foco da busca, mas a linha sob o mouse continua o alvo.
   */
  protected emitActive(): void {
    if (this.pointed) {
      this.targetChange.emit(this.pointed.accountId);
      return;
    }
    const focused = this.search()?.nativeElement === document.activeElement;
    this.targetChange.emit(focused ? (this.rows().find((r) => r.active)?.accountId ?? null) : null);
  }

  protected onSearchKey(e: KeyboardEvent): void {
    const key = comboKey(e);
    if (key === 'choose') {
      e.preventDefault();
      this.rows()
        .find((r) => r.active)
        ?.run();
    } else if (key === 'down' || key === 'up') {
      e.preventDefault();
      this.pointed = null;
      this.combo.move(this.rows(), key === 'down' ? 1 : -1);
      this.emitActive();
    } else if ((key === 'right' || key === 'left') && !this.query()) {
      this.walkTree(e, key === 'right');
    } else if (key === 'cancel') {
      // na folha própria, o Esc com a busca vazia é do diálogo em volta (fecha a folha)
      if (this.sheet() && !this.query()) return;
      e.preventDefault();
      e.stopPropagation();
      if (this.query()) this.setQuery('');
      else if (this.inline()) this.search()?.nativeElement.blur();
      else {
        this.close();
        this.refocusField();
      }
    }
  }

  /** No compacto o foco volta ao campo (o diálogo continua aberto por baixo). */
  private refocusField(): void {
    if (this.compact()) setTimeout(() => this.field()?.nativeElement.focus());
  }

  /**
   * → abre a mãe marcada (já aberta, marca a linha de dentro: "Geral", a primeira); ← fecha a mãe aberta ou, numa
   * subcategoria, volta a marcar a mãe e a fecha. Nas demais linhas a tecla segue o campo de texto.
   */
  private walkTree(e: KeyboardEvent, right: boolean): void {
    const rows = this.rows();
    const current = rows.find((r) => r.active);
    const mother = current ? (current.mother ?? current.childOf) : null;
    if (!current || mother === null) return;
    const choosable = rows.filter((r) => !r.heading);
    const motherRow = choosable.find((r) => r.mother === mother)!;
    const isOpen = motherRow.chevron === '▾';
    if (right) {
      if (current.childOf !== null) return;
      if (isOpen) this.combo.active.update((i) => i + 1);
      else this.flip(mother);
    } else {
      if (!isOpen) return;
      this.combo.active.set(choosable.indexOf(motherRow));
      this.flip(mother);
    }
    e.preventDefault();
    this.pointed = null;
    this.emitActive();
    this.combo.reveal();
  }

  protected startCreate(kind: 'cat' | 'sub'): void {
    this.creating.set(kind);
    this.newName.set(this.query().trim());
    setTimeout(() => this.newInput()?.nativeElement.focus());
  }

  protected onNewKey(e: KeyboardEvent): void {
    const key = comboKey(e);
    if (key === 'choose') {
      e.preventDefault();
      this.createFromFoot();
    } else if (key === 'cancel') {
      e.preventDefault();
      e.stopPropagation();
      this.creating.set(null);
    }
  }

  /** O "Criar" do rodapé: categoria nova ou subcategoria na mãe atual. */
  protected createFromFoot(): void {
    const parent = this.creating() === 'sub' ? this.subParent() : undefined;
    if (this.creating() === 'sub' && !parent) return;
    this.create(this.newName(), parent?.id);
  }

  /** Cria e já escolhe ("Natação" em Hobbies vira Hobbies › Natação); sem mãe, categoria de topo. */
  protected create(name: string, parentId?: number): void {
    const trimmed = name.trim();
    if (!trimmed || this.saving || this.disabled()) return;
    const request =
      parentId !== undefined
        ? { name: trimmed, type: 'CATEGORY' as const, parentId }
        : { name: trimmed, type: 'CATEGORY' as const, klass: this.newClass() };
    this.saving = true;
    this.accounts.create(request).subscribe({
      next: (r) => {
        this.saving = false;
        this.pick(r.account.id);
      },
      error: (e) => {
        this.saving = false;
        this.error.set(apiMessage(e));
      },
    });
  }
}
