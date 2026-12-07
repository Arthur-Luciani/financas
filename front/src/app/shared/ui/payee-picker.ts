import { Component, DestroyRef, ElementRef, booleanAttribute, computed, inject, input, output, signal, viewChild } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import { Subscription, catchError, debounceTime, map, of, switchMap } from 'rxjs';

import { PayeeOption, PayeeOptions } from '../../api/types';
import { ComboList, comboKey } from '../combobox';
import { PayeeOptionsStore } from '../payee-options';
import { Popover } from './popover';
import { normalize } from '../rule-text';

/** Uma linha da lista: um favorecido, o título de uma seção ou um aviso (nenhum dos dois se escolhe). */
interface Row {
  key: string;
  id: number | null;
  label: string;
  hint: string;
  heading: boolean;
  /** o aviso no lugar das linhas ("Buscando…", "Digite para buscar…") */
  note: boolean;
  selected: boolean;
  active: boolean;
}

/**
 * Campo do favorecido cadastrado (o card de regra, #345, e o diálogo Dividir): um botão que abre uma lista ancorada.
 * Sob demanda (#573): sem busca, os mais usados e a dica de buscar entre todos; com busca, os que o servidor acha por
 * parte do nome ou do apelido (espera o digitar parar; "Buscando…" até a resposta, para o ↵ não escolher um achado
 * velho). O nome do escolhido vem do cache por id (`PayeeOptionsStore`). A busca, as teclas e a linha marcada são as
 * do seletor de categoria (`ComboList` e `comboKey`, `shared/combobox.ts`, #476).
 */
@Component({
  selector: 'app-payee-picker',
  imports: [Popover],
  host: { '[class.touch]': 'touch()' },
  templateUrl: './payee-picker.html',
  styleUrl: './payee-picker.css',
})
export class PayeePicker {
  readonly value = input<number | null>(null);
  /** No celular: linhas de 44px. */
  readonly touch = input(false, { transform: booleanAttribute });
  readonly valueChange = output<number>();

  private readonly store = inject(PayeeOptionsStore);

  protected readonly isOpen = signal(false);

  private readonly search = viewChild<ElementRef<HTMLInputElement>>('search');
  private readonly field = viewChild<ElementRef<HTMLElement>>('field');
  private readonly pop = viewChild('pop', { read: ElementRef<HTMLElement> });
  private readonly list = viewChild<ElementRef<HTMLElement>>('list');

  /** a busca, a linha marcada e as setas: a base comum das listas suspensas */
  private readonly combo = new ComboList('payee-list', () => this.list()?.nativeElement);
  protected readonly query = this.combo.query;
  protected readonly listId = this.combo.id;

  /** os mais usados, pedidos ao abrir; `failed` quando o pedido falhou */
  private readonly top = signal<PayeeOptions | 'failed' | null>(null);
  /** o pedido dos mais usados em curso: fechar (ou reabrir) o descarta */
  private topRequest: Subscription | null = null;
  /** o que a busca achou no servidor (ou `failed`), com o texto a que responde */
  private readonly found = signal<{ q: string; result: PayeeOptions | 'failed' } | null>(null);

  protected readonly selected = computed(() => this.store.get(this.value()));

  constructor() {
    inject(DestroyRef).onDestroy(() => this.topRequest?.unsubscribe());
    // a busca é do servidor: espera o digitar parar e descarta a resposta de um texto que já passou. Sem
    // `distinctUntilChanged`: o mesmo texto digitado de novo (ao reabrir a lista) busca de novo, em vez de ficar com
    // o achado da vez anterior
    toObservable(computed(() => this.combo.query().trim()))
      .pipe(
        debounceTime(120),
        switchMap((q) =>
          q
            ? this.store.search(q).pipe(
                map((result): { q: string; result: PayeeOptions | 'failed' } => ({ q, result })),
                catchError(() => of({ q, result: 'failed' as const })),
              )
            : of(null),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((r) => this.found.set(r));
  }

  protected readonly rows = computed<Row[]>(() => {
    const value = this.value();
    const raw = this.query().trim();
    const q = normalize(raw);
    const row = (p: PayeeOption, section: string): Row => ({
      key: `${section}${p.id}`,
      id: p.id,
      label: p.name,
      hint: p.alias && q && !normalize(p.name).includes(q) ? p.alias : countText(p.count),
      heading: false,
      note: false,
      selected: p.id === value,
      active: false,
    });
    const heading = (key: string, label: string, note = false): Row => ({
      key,
      id: null,
      label,
      hint: '',
      heading: true,
      note,
      selected: false,
      active: false,
    });
    const rows: Row[] = [];
    if (raw) {
      const found = this.found();
      if (found?.q !== raw) {
        rows.push(heading('searching', 'Buscando…', true));
      } else if (found.result === 'failed') {
        rows.push(heading('failed', 'Não deu para buscar os favorecidos. Tente de novo.', true));
      } else {
        rows.push(...found.result.items.map((p) => row(p, 'f')));
      }
    } else {
      const top = this.top();
      // o escolhido fica à vista mesmo fora dos mais usados
      const chosen = this.selected();
      const showChosen = chosen !== undefined && (top === null || top === 'failed' || !top.items.some((p) => p.id === chosen.id));
      if (showChosen) {
        rows.push(heading('h-chosen', 'Escolhido'), row(chosen, 'c'));
      }
      if (top === null) {
        rows.push(heading('loading', 'Carregando…', true));
      } else if (top === 'failed') {
        rows.push(heading('failed', 'Não deu para carregar os favorecidos. Digite para buscar.', true));
      } else if (top.total > 0) {
        if (top.items.length > 0) {
          rows.push(heading('h-top', 'Mais usados'), ...top.items.map((p) => row(p, 't')));
        }
        if (top.total > top.items.length) {
          rows.push(heading('h-more', `Digite para buscar entre os ${top.total} favorecidos cadastrados`, true));
        }
      }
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
    this.found.set(null);
    this.top.set(null);
    this.topRequest?.unsubscribe();
    this.topRequest = this.store
      .mostUsed()
      .pipe(catchError(() => of('failed' as const)))
      .subscribe((r) => this.top.set(r));
    this.isOpen.set(true);
    setTimeout(() => this.search()?.nativeElement.focus());
  }

  protected close(): void {
    this.topRequest?.unsubscribe();
    this.topRequest = null;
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

function countText(n: number): string {
  return n === 1 ? '1 transação' : `${n} transações`;
}
