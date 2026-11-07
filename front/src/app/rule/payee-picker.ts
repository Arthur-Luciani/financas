import { Component, ElementRef, booleanAttribute, computed, input, output, signal, viewChild } from '@angular/core';

import { Popover } from '../shared/ui/popover';
import { normalize } from '../shared/rule-text';

/** Um favorecido cadastrado, para a condição "favorecido é". */
export interface PayeeOption {
  id: number;
  name: string;
  /** quantas transações o favorecido tem (para os mais usados) */
  count: number;
  /** o outro nome, quando o mostrado é o apelido */
  alias: string | null;
}

/** Uma linha da lista: um favorecido ou o título de uma seção. */
interface Row {
  key: string;
  id: number | null;
  label: string;
  hint: string;
  heading: boolean;
  selected: boolean;
  active: boolean;
}

/** Quantos favorecidos a seção "Mais usados" mostra. */
const MOST_USED = 5;

/** contador das listas, para o id de cada uma */
let lists = 0;

/**
 * Campo do favorecido cadastrado no card de regra (#345): um botão que abre uma lista ancorada, com busca pelo nome e
 * pelo apelido, os mais usados (pela contagem de transações) em cima e todos de A a Z embaixo. O mesmo padrão do
 * seletor de categoria compacto.
 */
@Component({
  selector: 'app-payee-picker',
  imports: [Popover],
  host: { '[class.touch]': 'touch()' },
  templateUrl: './payee-picker.html',
  styleUrl: './payee-picker.css',
})
export class PayeePicker {
  readonly options = input<PayeeOption[]>([]);
  readonly value = input<number | null>(null);
  /** No celular: linhas de 44px. */
  readonly touch = input(false, { transform: booleanAttribute });
  readonly valueChange = output<number>();

  protected readonly isOpen = signal(false);
  protected readonly query = signal('');
  private readonly active = signal(0);
  protected readonly listId = `payee-list-${++lists}`;

  private readonly search = viewChild<ElementRef<HTMLInputElement>>('search');
  private readonly field = viewChild<ElementRef<HTMLElement>>('field');
  private readonly pop = viewChild('pop', { read: ElementRef<HTMLElement> });
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');

  protected readonly selected = computed(() => this.options().find((p) => p.id === this.value()));

  protected readonly rows = computed<Row[]>(() => {
    const value = this.value();
    const q = normalize(this.query().trim());
    const row = (p: PayeeOption, section: string): Row => ({
      key: `${section}${p.id}`,
      id: p.id,
      label: p.name,
      hint: p.alias && q && !normalize(p.name).includes(q) ? p.alias : countText(p.count),
      heading: false,
      // nos mais usados a escolha não repete: ela fica marcada só em "Todos"
      selected: p.id === value && section !== 't',
      active: false,
    });
    const heading = (key: string, label: string): Row => ({
      key,
      id: null,
      label,
      hint: '',
      heading: true,
      selected: false,
      active: false,
    });
    const byCount = (a: PayeeOption, b: PayeeOption): number => b.count - a.count || byName(a, b);
    const rows: Row[] = [];
    if (q) {
      const hits = this.options()
        .filter((p) => normalize(p.name).includes(q) || normalize(p.alias).includes(q))
        .sort(byCount);
      rows.push(...hits.map((p) => row(p, 'f')));
    } else {
      const top = this.options()
        .filter((p) => p.count > 0)
        .sort(byCount)
        .slice(0, MOST_USED);
      if (top.length > 0) {
        rows.push(heading('h-top', 'Mais usados'), ...top.map((p) => row(p, 't')));
        rows.push(heading('h-all', 'Todos, de A a Z'));
      }
      rows.push(...[...this.options()].sort(byName).map((p) => row(p, 'a')));
    }
    const choosable = rows.filter((r) => !r.heading);
    const target = choosable[Math.min(this.active(), choosable.length - 1)];
    if (target) target.active = true;
    return rows;
  });

  protected readonly activeRowId = computed(() => {
    const r = this.rows().find((x) => x.active);
    return r ? this.rowId(r) : null;
  });

  protected rowId(r: Row): string {
    return `${this.listId}-${r.key}`;
  }

  protected open(): void {
    this.query.set('');
    this.active.set(0);
    this.isOpen.set(true);
    setTimeout(() => this.search()?.nativeElement.focus());
  }

  protected close(): void {
    this.isOpen.set(false);
  }

  /** O foco saiu da busca para fora da lista (Tab): a lista fecha. */
  protected leave(e: FocusEvent): void {
    const next = e.relatedTarget as Node | null;
    if (next && (next === this.field()?.nativeElement || this.pop()?.nativeElement.contains(next))) return;
    this.close();
  }

  protected setQuery(text: string): void {
    this.query.set(text);
    this.active.set(0);
  }

  /** O mouse marca a linha: o ↵ escolhe a que está sob ele. */
  protected hover(r: Row): void {
    const i = this.rows()
      .filter((x) => !x.heading)
      .findIndex((x) => x.key === r.key);
    if (i >= 0) this.active.set(i);
  }

  protected pick(id: number | null): void {
    if (id === null) return;
    this.valueChange.emit(id);
    this.close();
    this.refocusField();
  }

  private refocusField(): void {
    setTimeout(() => this.field()?.nativeElement.focus());
  }

  protected onKey(e: KeyboardEvent): void {
    if (e.key === 'Enter') {
      if (e.isComposing) return;
      e.preventDefault();
      this.pick(this.rows().find((r) => r.active)?.id ?? null);
    } else if (e.key === 'ArrowDown' || e.key === 'ArrowUp') {
      e.preventDefault();
      const last = this.rows().filter((r) => !r.heading).length - 1;
      this.active.update((i) => Math.max(0, Math.min(last, Math.min(i, last) + (e.key === 'ArrowDown' ? 1 : -1))));
      setTimeout(() => this.list()?.nativeElement.querySelector<HTMLElement>('[data-active="true"]')?.scrollIntoView({ block: 'nearest' }));
    } else if (e.key === 'Escape') {
      e.preventDefault();
      e.stopPropagation();
      this.close();
      this.refocusField();
    }
  }
}

function byName(a: PayeeOption, b: PayeeOption): number {
  return a.name.localeCompare(b.name, 'pt-BR');
}

function countText(n: number): string {
  return n === 1 ? '1 transação' : `${n} transações`;
}
