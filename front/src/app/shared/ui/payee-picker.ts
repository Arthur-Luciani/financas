import { Component, ElementRef, booleanAttribute, computed, input, output, signal, viewChild } from '@angular/core';

import { PayeeEntry } from '../../api/types';
import { ComboList, comboKey } from '../combobox';
import { Popover } from './popover';
import { normalize } from '../rule-text';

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

/**
 * Campo do favorecido cadastrado no card de regra (#345): um botão que abre uma lista ancorada, com busca pelo nome e
 * pelo apelido, os mais usados (pela contagem de transações) em cima e todos de A a Z embaixo. A busca, as teclas e a
 * linha marcada são as do seletor de categoria (`ComboList` e `comboKey`, `shared/combobox.ts`, #476).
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

  private readonly search = viewChild<ElementRef<HTMLInputElement>>('search');
  private readonly field = viewChild<ElementRef<HTMLElement>>('field');
  private readonly pop = viewChild('pop', { read: ElementRef<HTMLElement> });
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');

  /** a busca, a linha marcada e as setas: a base comum das listas suspensas */
  private readonly combo = new ComboList('payee-list', () => this.list()?.nativeElement);
  protected readonly query = this.combo.query;
  protected readonly listId = this.combo.id;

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
    this.combo.mark(rows);
    return rows;
  });

  protected readonly activeRowId = computed(() => {
    const r = this.rows().find((x) => x.active);
    return r ? this.rowId(r) : null;
  });

  protected rowId(r: Row): string {
    return this.combo.rowId(r);
  }

  protected open(): void {
    this.combo.setQuery('');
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
    this.combo.setQuery(text);
  }

  /** O mouse marca a linha: o ↵ escolhe a que está sob ele. */
  protected hover(r: Row): void {
    this.combo.point(this.rows(), r);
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

  /** ↑/↓ marcam, ↵ escolhe a marcada; Esc limpa a busca e, vazia, fecha a lista sem subir ao diálogo. */
  protected onKey(e: KeyboardEvent): void {
    const key = comboKey(e);
    if (key === 'choose') {
      e.preventDefault();
      this.pick(this.rows().find((r) => r.active)?.id ?? null);
    } else if (key === 'down' || key === 'up') {
      e.preventDefault();
      this.combo.move(this.rows(), key === 'down' ? 1 : -1);
    } else if (key === 'cancel') {
      e.preventDefault();
      e.stopPropagation();
      if (this.query()) {
        this.setQuery('');
      } else {
        this.close();
        this.refocusField();
      }
    }
  }
}

function byName(a: PayeeOption, b: PayeeOption): number {
  return a.name.localeCompare(b.name, 'pt-BR');
}

function countText(n: number): string {
  return n === 1 ? '1 transação' : `${n} transações`;
}

/** Os favorecidos cadastrados, com o nome que a tela mostra, para a condição "é o cadastrado". */
export function payeeOptionsOf(list: PayeeEntry[]): PayeeOption[] {
  return list
    .filter((p) => p.id !== null)
    .map((p) => ({ id: p.id!, name: p.nickname ?? p.name, count: p.transactionCount, alias: p.nickname ? p.name : null }));
}
