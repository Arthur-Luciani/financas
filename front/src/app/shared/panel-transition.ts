import { ApplicationRef, Injectable, inject } from '@angular/core';

/**
 * A passagem do conteúdo quando o painel lateral abre ou fecha (#458). O conteúdo assume já o layout
 * final (a quebra dos filtros em duas linhas é calculada uma vez, `styles/content.css`) e o navegador
 * anima, pelas View Transitions, cada bloco da página e cada filho de quem organiza em linha ou coluna
 * da posição antiga para a nova (`styles/motion.css`). Vale para toda tela com painel, sem marcar nada
 * nos templates. Sem a API, com pouco movimento pedido ou numa tela sem recuo (celular), só aplica a mudança.
 */
export type PanelMove = 'abre' | 'fecha';

/** Telas largas, as mesmas de `styles/content.css`, em que o painel faz o conteúdo recuar. */
const WIDE = '(min-width: 1100px)';

/** Quantos elementos ganham nome por transição: cada nome é uma camada a mais para o navegador desenhar. */
const MAX_NAMES = 80;

/** Anda como uma peça só, sem nome nos filhos: a linha de lista (`.list-row`) e o esqueleto de carregamento. */
const AS_A_UNIT = '.list-row, app-skeleton';

@Injectable({ providedIn: 'root' })
export class PanelTransition {
  private readonly app = inject(ApplicationRef);

  /** Aplica `update` (a mudança que abre ou fecha o painel) pela transição, quando ela cabe. */
  run(move: PanelMove, update: () => void): void {
    // o Angular desenha a mudança dentro da transição: o "depois" do navegador é o layout final
    panelTransition(move, update, () => this.app.tick());
  }
}

export function panelTransition(move: PanelMove, update: () => void, flush: () => void): void {
  const root = document.documentElement;
  const content = document.querySelector<HTMLElement>('.content');
  const supported = typeof document.startViewTransition === 'function';
  const reduced = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  const wide = typeof matchMedia === 'function' && matchMedia(WIDE).matches;
  if (!supported || reduced || !wide || !content) {
    update();
    return;
  }
  const named = nameMovers(content);
  root.setAttribute('data-painel-vt', move);
  const transition = document.startViewTransition(() => {
    update();
    flush();
  });
  const done = (): void => {
    for (const el of named) {
      el.style.removeProperty('view-transition-name');
    }
    // uma transição que pulou a outra não pode apagar a marca da que está viva
    if (root.getAttribute('data-painel-vt') === move) {
      root.removeAttribute('data-painel-vt');
    }
  };
  transition.finished.then(done, done);
  transition.ready.catch(() => undefined);
  transition.updateCallbackDone.catch(() => undefined);
}

/**
 * Dá nome (`match-element`) ao que está à vista e pode mudar de lugar: os blocos da página e, dentro deles,
 * os filhos de todo elemento que organiza em linha ou coluna (flex ou grid), até quatro níveis. O nome só vale
 * durante a transição, porque prende o elemento numa camada própria.
 */
function nameMovers(content: HTMLElement): HTMLElement[] {
  const named: HTMLElement[] = [];
  const mark = (el: HTMLElement): void => {
    if (named.length < MAX_NAMES) {
      el.style.viewTransitionName = 'match-element';
      named.push(el);
    }
  };
  const visible = (el: HTMLElement): boolean => {
    const box = el.getBoundingClientRect();
    return box.width > 0 && box.height > 0 && box.bottom > 0 && box.top < innerHeight;
  };
  const walk = (parent: HTMLElement, depth: number): void => {
    for (const child of Array.from(parent.children) as HTMLElement[]) {
      if (named.length >= MAX_NAMES) {
        return;
      }
      // o painel tem o nome fixo dele (`styles/motion.css`): sem ele os cartões passariam por cima
      if (!visible(child) || child.matches('app-side-panel')) {
        continue;
      }
      mark(child);
      if (depth < 4 && !child.matches(AS_A_UNIT) && !child.classList.contains('list')) {
        const display = getComputedStyle(child).display;
        // blocos comuns só nos dois primeiros níveis (um cartão agrupa o que vem dentro); mais fundo, só quem organiza
        const organizes = display.includes('flex') || display.includes('grid');
        if (organizes || (depth <= 2 && display === 'block')) {
          walk(child, depth + 1);
        }
      }
    }
  };
  for (const page of Array.from(content.querySelectorAll<HTMLElement>('.page'))) {
    walk(page, 1);
  }
  return named;
}
