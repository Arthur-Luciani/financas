import { Component, ElementRef, inject, input, signal } from '@angular/core';

let nextId = 0;

/** A largura do balão (o máximo; em tela estreita ele encolhe para caber) e a folga até a borda da tela. */
const BUBBLE_WIDTH = 270;
const EDGE = 12;
/** O balão sai 3px para fora do "?" (`left`/`right: -3px`). */
const OVERHANG = 3;

/** A largura do balão: a de sempre, ou a tela menos a folga dos dois lados quando ela é estreita. */
export function tipWidth(viewport: number): number {
  return Math.min(BUBBLE_WIDTH, viewport - 2 * EDGE);
}

/**
 * Quanto deslocar o balão na horizontal para ele ficar inteiro na tela: 0 quando já cabe, senão o
 * necessário para encostar na folga da borda. Recebe o "?" (`left`/`right`), o alinhamento e a
 * largura da tela.
 */
export function tipShift(mark: { left: number; right: number }, align: 'start' | 'end', viewport: number): number {
  const width = tipWidth(viewport);
  const left = align === 'end' ? mark.right + OVERHANG - width : mark.left - OVERHANG;
  const right = left + width;
  if (left < EDGE) {
    return EDGE - left;
  }
  return right > viewport - EDGE ? viewport - EDGE - right : 0;
}

/**
 * Dica "?": abre no hover e no foco (teclado), e no toque (o celular não tem hover: tocar no "?" abre e fecha, e
 * tocar fora fecha), sem mudar o cursor para "?". O balao
 * escuro sai acima, alinhado a direita do "?" (`align="end"`) ou a esquerda
 * (`align="start"`). Para ficar no canto de uma caixa, a caixa posiciona o host
 * (position: absolute) e o balao continua alinhado a ela.
 */
@Component({
  selector: 'app-tip',
  host: {
    '[class]': '"tip-" + align()',
    '[class.open]': 'open()',
    '(document:pointerdown)': 'outside($event)',
    '(mouseenter)': 'fit()',
    '(focusin)': 'fit()',
    '(window:resize)': 'fit()',
  },
  template: `
    <span
      class="mark"
      tabindex="0"
      [attr.aria-label]="label()"
      [attr.aria-describedby]="id"
      (pointerdown)="pointerType = $event.pointerType"
      (keydown)="pointerType = ''"
      (click)="toggle($event)"
      >?</span
    >
    <span class="bubble" role="tooltip" [id]="id"><ng-content /></span>
  `,
  styles: `
    :host {
      position: relative;
      display: inline-flex;
    }
    .mark {
      position: relative;
      width: 16px;
      height: 16px;
      border-radius: 50%;
      border: 1px solid var(--line-strong);
      background: var(--surface);
      color: var(--ink-muted);
      font-size: var(--text-2xs);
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
      /* a largura e o deslocamento vêm de tipWidth e tipShift (ao abrir e ao girar a tela) */
      width: var(--tip-width, min(270px, calc(100vw - 24px)));
      /* o deslocamento calculado ao abrir (tipShift), para o balão não passar da borda da tela */
      translate: var(--tip-shift, 0) 0;
      padding: 10px 12px;
      border-radius: var(--radius);
      background: var(--ink);
      color: var(--on-dark);
      font-size: var(--text-sm);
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
    /* no celular, o alvo do toque é maior que o "?" (44px), sem mudar o desenho */
    :host-context([data-phone]) .mark::before {
      content: '';
      position: absolute;
      inset: -14px;
    }
    /* o hover só vale com mouse: no toque, o "hover" grudado depois do toque não deixaria a dica fechar */
    @media (hover: hover) {
      .mark:hover + .bubble {
        display: block;
        opacity: 1;
        transform: none;
        @starting-style {
          opacity: 0;
          transform: translateY(3px);
        }
      }
    }
    .mark:focus + .bubble,
    :host(.open) .bubble {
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
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  /** aberta pelo toque (ou pelo clique), até tocar de novo ou fora */
  protected readonly open = signal(false);

  /**
   * De onde veio o último toque no "?": só o dedo e a caneta prendem a dica aberta. O clique do mouse e a tecla não (no
   * computador, ela vem do hover e do foco, como sempre).
   */
  protected pointerType = '';

  protected toggle(event: Event): void {
    if (this.pointerType !== 'touch' && this.pointerType !== 'pen') {
      return;
    }
    this.fit();
    this.open.update((on) => !on);
    if (!this.open()) {
      // o toque deixa o foco no "?", e o foco também mostra a dica: fechar tira o foco
      (event.target as HTMLElement).blur();
    }
  }

  /** O toque fora fecha a dica aberta pelo toque. */
  protected outside(event: Event): void {
    if (this.open() && !this.host.nativeElement.contains(event.target as Node)) {
      this.open.set(false);
      this.host.nativeElement.querySelector<HTMLElement>('.mark')?.blur();
    }
  }

  /** Ao abrir, afasta o balão da borda da tela (no celular ele alargava a página). */
  protected fit(): void {
    const mark = this.host.nativeElement.querySelector('.mark')?.getBoundingClientRect();
    if (mark) {
      const viewport = document.documentElement.clientWidth;
      const style = this.host.nativeElement.style;
      style.setProperty('--tip-width', `${tipWidth(viewport)}px`);
      style.setProperty('--tip-shift', `${tipShift(mark, this.align(), viewport)}px`);
    }
  }
}
