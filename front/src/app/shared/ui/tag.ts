import { Component, input } from '@angular/core';

/**
 * Etiqueta curta. Os tons dizem o que ela e, igual em toda tela:
 * - `neutral`: informacao ("sou eu", "2 regras", tipo da acao)
 * - `category`: a categoria de uma transacao
 * - `accent`: acao do usuario, conferido ("Revisão", "Tudo em dia ✓")
 * - `ok`: deu certo, entrada ("Saldos conferidos ✓", "Entrada")
 * - `warn`: pede atencao ("juntar?", "não apareceu", "Favorecidos")
 * - `pending`: sem categoria
 * - `extra`: extraordinario, provavel
 * - `note`: anotacao do usuario (📝 ...)
 * - `outline`: so contorno ("+2 iguais na fila · saem juntas")
 */
export type TagTone = 'neutral' | 'category' | 'accent' | 'ok' | 'warn' | 'pending' | 'extra' | 'note' | 'outline';

@Component({
  selector: 'app-tag',
  host: { '[class]': '"tone-" + tone()', '[class.tag-large]': 'size() === "large"' },
  template: `<ng-content />`,
  styles: `
    :host {
      display: inline-block;
      flex: none;
      max-width: 100%;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
      vertical-align: middle;
      font-size: var(--text-xs);
      font-weight: 500;
      line-height: 1.5;
      border-radius: var(--radius);
      padding: 1px 7px;
    }
    :host(.tag-large) {
      font-size: var(--text-sm);
      font-weight: 600;
      padding: 4px 10px;
    }
    :host(.tone-neutral) {
      background: var(--track);
      color: var(--ink-soft);
    }
    :host(.tone-category) {
      background: var(--bg-sidebar);
      color: var(--ink);
      padding: 2px 8px;
    }
    :host(.tone-accent) {
      background: var(--accent-soft);
      color: var(--accent);
    }
    :host(.tone-ok) {
      background: var(--accent-soft);
      color: var(--ok);
    }
    :host(.tone-warn) {
      background: var(--warn-bg);
      color: var(--warn-ink);
    }
    :host(.tone-pending) {
      background: var(--pending-bg);
      color: var(--extra-ink);
    }
    :host(.tone-extra) {
      background: var(--extra-bg);
      color: var(--extra-ink);
    }
    :host(.tone-note) {
      background: var(--note-bg);
      color: var(--ink);
      font-weight: 400;
    }
    :host(.tone-outline) {
      border: 1px solid var(--line-control);
      color: var(--ink-soft);
      font-weight: 400;
    }
  `,
})
export class Tag {
  readonly tone = input<TagTone>('neutral');
  readonly size = input<'small' | 'large'>('small');
}
