import { signal } from '@angular/core';

import { arrowKey } from './list-panel';

/**
 * A base das listas suspensas com busca (#476): o seletor de categoria (`CategoryPicker`) e o de favorecido
 * (`PayeePicker`) escolhem um item numa lista do mesmo jeito. O que é igual nos dois mora aqui: a leitura das teclas
 * da busca (`comboKey`) e o estado da lista (`ComboList`: a busca, a linha marcada, as setas, o mouse, a rolagem e os
 * ids do leitor de tela). Cada seletor monta as linhas dele e cuida do que é só dele (a árvore de categorias com ← e
 * →, criar categoria, os mais usados) por cima.
 */

/** O que a tecla faz na busca de uma lista suspensa. */
export type ComboKey = 'down' | 'up' | 'choose' | 'cancel' | 'left' | 'right';

/**
 * A tecla da busca, ou null quando ela não é da lista: compondo um acento (IME), nenhuma é; ↑, ↓, ↵ e Esc sempre; →
 * e ← só sem modificador (com Alt, Ctrl, Meta ou Shift são do navegador e do campo, #451).
 */
export function comboKey(e: KeyboardEvent): ComboKey | null {
  if (e.isComposing) {
    return null;
  }
  switch (e.key) {
    case 'ArrowDown':
      return 'down';
    case 'ArrowUp':
      return 'up';
    case 'Enter':
      return 'choose';
    case 'Escape':
      return 'cancel';
  }
  const arrow = arrowKey(e);
  return arrow === 'left' || arrow === 'right' ? arrow : null;
}

/** Uma linha da lista: os títulos de seção (`heading`) não se escolhem nem se marcam. */
export interface ComboRow {
  readonly key: string;
  readonly heading: boolean;
  active: boolean;
}

/** contador das listas, para o id de cada uma */
let lists = 0;

/**
 * O estado de uma lista suspensa com busca. A linha marcada é a n-ésima escolhível (os títulos não contam), presa ao
 * fim da lista; mudar a busca volta à primeira. `list` devolve o elemento da lista, para a rolagem seguir a marcada.
 */
export class ComboList {
  /** o texto da busca */
  readonly query = signal('');
  /** a posição da linha marcada entre as escolhíveis */
  readonly active = signal(0);
  /** o id da lista, para o `aria-controls` da busca; as linhas têm ids dentro dele */
  readonly id: string;

  constructor(
    prefix: string,
    private readonly list: () => HTMLElement | undefined,
  ) {
    this.id = `${prefix}-${++lists}`;
  }

  /** Marca a linha ativa nas linhas montadas e a devolve (nenhuma, com a lista vazia). */
  mark<R extends ComboRow>(rows: R[]): R | undefined {
    const choosable = rows.filter((r) => !r.heading);
    const target = choosable[Math.min(this.active(), choosable.length - 1)];
    if (target) {
      target.active = true;
    }
    return target;
  }

  /** Muda a busca e volta a marcar a primeira linha. */
  setQuery(text: string): void {
    this.query.set(text);
    this.active.set(0);
  }

  /** ↑ (-1) e ↓ (1): marca a de cima ou a de baixo, parando nas pontas, e rola para ela continuar à vista. */
  move(rows: readonly ComboRow[], delta: -1 | 1): void {
    const last = rows.filter((r) => !r.heading).length - 1;
    this.active.update((i) => Math.max(0, Math.min(last, Math.min(i, last) + delta)));
    this.reveal();
  }

  /** O mouse sobre a linha a marca (o ↵ escolhe a que está sob ele); um título não. */
  point(rows: readonly ComboRow[], row: ComboRow): void {
    const i = rows.filter((r) => !r.heading).findIndex((r) => r.key === row.key);
    if (i >= 0) {
      this.active.set(i);
    }
  }

  /** Rola a lista o mínimo para a linha marcada (`data-active="true"`) ficar à vista, depois de renderizar. */
  reveal(): void {
    setTimeout(() => this.list()?.querySelector<HTMLElement>('[data-active="true"]')?.scrollIntoView?.({ block: 'nearest' }));
  }

  /** O id da linha, para o `aria-activedescendant` da busca. */
  rowId(row: ComboRow): string {
    return `${this.id}-${row.key}`;
  }
}
