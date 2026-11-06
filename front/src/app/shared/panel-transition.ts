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

/** Quanto esperar o callback da transição antes de aplicar a mudança sem ela. */
const FALLBACK_MS = 1000;

/** Níveis abaixo de `.page` que a varredura visita. */
const MAX_DEPTH = 4;

/** Anda como uma peça só, sem nome nos filhos: a lista em cartão, a linha dela e o esqueleto de carregamento. */
const AS_A_UNIT = '.list, .list-row, app-skeleton';

const SIDE_PANEL = 'app-side-panel:not(.modal)';

/**
 * Os nomes da transição em curso. Um nome pertence à transição que o pôs: a que pula a anterior limpa os
 * dela antes de nomear, e o fim da anterior não mexe nos da nova.
 */
let active: HTMLElement[] = [];

@Injectable({ providedIn: 'root' })
export class PanelTransition {
  private readonly app = inject(ApplicationRef);
  private applyNow: (() => void) | null = null;

  /**
   * Aplica já a mudança que espera o quadro da transição (e pula a animação). Quem lê o estado do painel em
   * seguida (outro clique, o Esc) chama antes: sem isso leria o estado de antes da mudança.
   */
  settle(): void {
    this.applyNow?.();
  }

  /**
   * Faz a mudança que abre (`willOpen`) ou fecha o painel. Só passa pela transição quando o estado muda de
   * verdade: trocar de item com o painel aberto, ou uma abertura que não é de quem clicou (`animate` falso),
   * é aplicada na hora.
   */
  change(wasOpen: boolean, willOpen: boolean, update: () => void, animate = true): void {
    this.settle();
    if (wasOpen === willOpen) {
      update();
      return;
    }
    if (!animate) {
      applyDry(update);
      return;
    }
    this.applyNow = panelTransition(
      willOpen ? 'abre' : 'fecha',
      () => {
        this.applyNow = null;
        update();
      },
      // o Angular desenha a mudança dentro da transição: o "depois" do navegador é o layout final
      () => this.app.tick(),
    );
  }
}

/**
 * Aplica `update` sem animar, nem a transição do `padding-right` do conteúdo (a marca `seco` a desliga em
 * `styles/content.css`): quem lê o layout em seguida (a rolagem até um item) já o acha no lugar final.
 */
function applyDry(update: () => void): void {
  const root = document.documentElement;
  root.setAttribute('data-painel-vt', 'seco');
  update();
  const release = (): void => {
    if (root.getAttribute('data-painel-vt') === 'seco') {
      root.removeAttribute('data-painel-vt');
    }
  };
  if (typeof requestAnimationFrame === 'function') {
    requestAnimationFrame(() => requestAnimationFrame(release));
  } else {
    release();
  }
}

/**
 * Aplica `update` dentro de uma View Transition, quando ela cabe, e devolve como aplicá-lo na hora (que pula a
 * animação); sem transição aplica `update` já e devolve `null`.
 */
export function panelTransition(move: PanelMove, update: () => void, flush: () => void): (() => void) | null {
  const root = document.documentElement;
  const content = document.querySelector<HTMLElement>('.content');
  const supported = typeof document.startViewTransition === 'function';
  const reduced = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  const wide = typeof matchMedia === 'function' && matchMedia(WIDE).matches;
  if (!supported || reduced || !wide || !content) {
    update();
    return null;
  }
  clearNames(active);
  const named = nameMovers(content);
  active = named;
  root.setAttribute('data-painel-vt', move);
  let applied = false;
  // o navegador chama o callback no próximo quadro; se ele não vier (aba parada), o clique não pode ficar sem efeito
  const fallback = setTimeout(() => {
    if (!applied) {
      applied = true;
      update();
      transition.skipTransition();
    }
  }, FALLBACK_MS);
  const transition = document.startViewTransition(() => {
    clearTimeout(fallback);
    if (applied) {
      return;
    }
    applied = true;
    update();
    flush();
    // o painel que abre só existe agora: ganha o nome dele para ficar na frente dos cartões
    namePanel(named);
  });
  const done = (): void => {
    if (active === named) {
      clearNames(named);
      active = [];
    }
    // uma transição que pulou a outra não pode apagar a marca da que está viva
    if (root.getAttribute('data-painel-vt') === move) {
      root.removeAttribute('data-painel-vt');
    }
  };
  transition.finished.then(done, done);
  transition.ready.catch(() => undefined);
  transition.updateCallbackDone.catch(() => undefined);
  return () => {
    clearTimeout(fallback);
    if (!applied) {
      applied = true;
      update();
    }
    transition.skipTransition();
  };
}

function clearNames(elements: HTMLElement[]): void {
  for (const el of elements) {
    el.style.removeProperty('view-transition-name');
  }
}

/** O painel tem um nome só (`vt-painel`, `styles/motion.css`): o do último, para dois painéis não repetirem. */
function namePanel(named: HTMLElement[]): void {
  if (named.some((el) => el.style.viewTransitionName === 'vt-painel')) {
    return;
  }
  const panel = Array.from(document.querySelectorAll<HTMLElement>(SIDE_PANEL)).pop();
  if (panel) {
    panel.style.viewTransitionName = 'vt-painel';
    named.push(panel);
  }
}

/**
 * Dá nome (`match-element`) ao que está à vista e pode mudar de lugar: os blocos da página e, dentro deles,
 * os filhos de todo elemento que organiza em linha ou coluna (flex ou grid), nível por nível até o limite de
 * nomes. Primeiro lê tudo, depois escreve: escrever o estilo entre as leituras refaria o layout a cada elemento.
 * O nome só vale durante a transição, porque prende o elemento numa camada própria.
 */
function nameMovers(content: HTMLElement): HTMLElement[] {
  const visible = (el: HTMLElement): boolean => {
    const box = el.getBoundingClientRect();
    return box.width > 0 && box.height > 0 && box.bottom > 0 && box.top < innerHeight;
  };
  const childrenOf = (el: HTMLElement): HTMLElement[] => Array.from(el.children) as HTMLElement[];
  const found: HTMLElement[] = [];
  let level = Array.from(content.querySelectorAll<HTMLElement>('.page')).flatMap(childrenOf);
  for (let depth = 1; depth <= MAX_DEPTH && level.length > 0; depth++) {
    const next: HTMLElement[] = [];
    for (const el of level) {
      if (found.length >= MAX_NAMES) {
        next.length = 0;
        break;
      }
      // o painel tem o nome fixo dele: sem ele os cartões passariam por cima
      if (el.matches('app-side-panel') || !visible(el)) {
        continue;
      }
      found.push(el);
      if (depth < MAX_DEPTH && !el.matches(AS_A_UNIT)) {
        const display = getComputedStyle(el).display;
        // blocos comuns só nos dois primeiros níveis (um cartão agrupa o que vem dentro); mais fundo, só quem organiza
        const organizes = display.includes('flex') || display.includes('grid');
        if (organizes || (depth <= 2 && display === 'block')) {
          next.push(...childrenOf(el));
        }
      }
    }
    level = next;
  }
  for (const el of found) {
    el.style.viewTransitionName = 'match-element';
  }
  // o painel que já está aí (o que fecha) também fica na lista, para ser nomeado e limpo como os outros
  namePanel(found);
  return found;
}
