import { Component, input } from '@angular/core';

let nextId = 0;

/**
 * Dica "?": abre no hover e no foco (teclado), sem mudar o cursor para "?". O balao
 * escuro sai acima, alinhado a direita do "?" (`align="end"`) ou a esquerda
 * (`align="start"`). Para ficar no canto de uma caixa, a caixa posiciona o host
 * (position: absolute) e o balao continua alinhado a ela.
 */
@Component({
  selector: 'app-tip',
  host: { '[class]': '"tip-" + align()' },
  template: `
    <span class="mark" tabindex="0" [attr.aria-label]="label()" [attr.aria-describedby]="id">?</span>
    <span class="bubble" role="tooltip" [id]="id"><ng-content /></span>
  `,
  styles: `
    :host {
      position: relative;
      display: inline-flex;
    }
    .mark {
      width: 16px;
      height: 16px;
      border-radius: 50%;
      border: 1px solid var(--line-strong);
      background: var(--surface);
      color: var(--ink-muted);
      font-size: 10.5px;
      font-weight: 700;
      display: flex;
      align-items: center;
      justify-content: center;
      cursor: pointer;
      outline: none;
      transition:
        background-color var(--dur-fast) var(--ease),
        color var(--dur-fast) var(--ease);
    }
    .mark:hover,
    .mark:focus-visible {
      color: #fff;
      background: var(--ink);
      border-color: var(--ink);
    }
    .bubble {
      position: absolute;
      bottom: calc(100% + 3px);
      width: 270px;
      padding: 10px 12px;
      border-radius: var(--radius);
      background: var(--ink);
      color: var(--on-dark);
      font-size: 12.5px;
      font-weight: 400;
      line-height: 1.45;
      text-align: left;
      white-space: normal;
      box-shadow: var(--shadow-dark);
      /* fechado, sai do layout: o balão escondido não alarga a página (perto da borda, no celular) */
      display: none;
      opacity: 0;
      transform: translateY(3px);
      transition:
        opacity var(--dur-fast) var(--ease),
        transform var(--dur-fast) var(--ease),
        display var(--dur-fast) allow-discrete;
      pointer-events: none;
      z-index: 6;
    }
    :host(.tip-end) .bubble {
      right: -3px;
    }
    :host(.tip-start) .bubble {
      left: -3px;
    }
    .mark:hover + .bubble,
    .mark:focus + .bubble {
      display: block;
      opacity: 1;
      transform: none;
      @starting-style {
        opacity: 0;
        transform: translateY(3px);
      }
    }
  `,
})
export class Tip {
  readonly label = input('O que é isto?');
  readonly align = input<'start' | 'end'>('end');
  protected readonly id = `tip-${++nextId}`;
}
