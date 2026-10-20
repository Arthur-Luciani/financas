import { Component, input } from '@angular/core';

export interface Column {
  /** Texto do cabecalho; vazio deixa a coluna sem titulo (chevron, acoes). */
  label: string;
  /** Alinha o texto a direita, como os numeros da coluna. */
  end?: boolean;
}

/**
 * Cabecalho de colunas de uma lista em grade. Nao define as colunas: a tela aplica a ele o mesmo
 * `grid-template-columns`, `gap` e `padding` da linha (`.row, app-column-head { ... }`), para alinhar.
 * No celular, onde a linha vira bloco, a tela o esconde (`app-column-head { display: none }`).
 * Fica escondido do leitor de tela: as linhas ja se leem inteiras.
 */
@Component({
  selector: 'app-column-head',
  host: { 'aria-hidden': 'true' },
  template: `
    @for (c of columns(); track $index) {
      <span [class.end]="c.end">{{ c.label }}</span>
    }
  `,
  styles: `
    :host {
      display: grid;
      align-items: center;
      gap: 14px;
      padding: 8px 10px;
      font-size: var(--text-xs);
      color: var(--ink-muted);
    }
    span {
      min-width: 0;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .end {
      text-align: right;
    }
  `,
})
export class ColumnHead {
  readonly columns = input.required<Column[]>();
}
