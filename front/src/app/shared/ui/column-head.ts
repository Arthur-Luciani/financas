import { Component, input } from '@angular/core';

export interface Column {
  /** Texto do cabecalho; vazio deixa a coluna sem titulo (chevron, acoes). */
  label: string;
  /** Alinha o texto a direita, como os numeros da coluna. */
  end?: boolean;
  /** A coluna some na lista media (ate 720px) ou na estreita (ate 520px), como a celula com `.hide-medium`/`.hide-narrow`. */
  hide?: 'medium' | 'narrow';
}

/**
 * Cabecalho de colunas de uma lista em grade (`.list`, ADR-0047, item 7). As colunas sao as da linha: as variaveis
 * `--list-cols`, `--list-cols-medium` e `--list-cols-narrow` que a tela da a lista, nas mesmas larguras da lista
 * (`styles/content.css`); a coluna com `hide` some junto com a celula, e na lista estreita o cabecalho todo some. O
 * `gap` e o `padding` a tela aplica a ele como a linha (`.row, app-column-head { ... }`).
 * Fica escondido do leitor de tela: as linhas ja se leem inteiras.
 */
@Component({
  selector: 'app-column-head',
  host: { 'aria-hidden': 'true' },
  template: `
    @for (c of columns(); track $index) {
      <span [class.end]="c.end" [class.hide-medium]="c.hide === 'medium'" [class.hide-narrow]="c.hide === 'narrow'">{{ c.label }}</span>
    }
  `,
  styles: `
    :host {
      display: grid;
      grid-template-columns: var(--list-cols);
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
    @container list (max-width: 720px) {
      :host {
        grid-template-columns: var(--list-cols-medium, var(--list-cols));
      }
      .hide-medium {
        display: none;
      }
    }
    @container list (max-width: 520px) {
      :host {
        display: none;
      }
    }
  `,
})
export class ColumnHead {
  readonly columns = input.required<Column[]>();
}
