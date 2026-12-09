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
const MAX_NAMES = 40;

/** Quantos elementos a varredura mede antes de prever (só os que mudam ficam com nome). */
const MAX_SCANNED = 200;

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
  // a marca vem antes da medição: ela desliga a transição do padding, que senão falsearia as medidas
  root.setAttribute('data-painel-vt', move);
  const named = nameMovers(content, move);
  active = named;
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

/** Um elemento da varredura, com o que a decisão precisa: onde está agora, onde fica e quem são os filhos que andam sozinhos. */
interface Scanned {
  el: HTMLElement;
  children: Scanned[];
  before: DOMRect;
  after: DOMRect;
}

/**
 * Dá nome (`match-element`) ao que está à vista e muda de lugar ou de tamanho. Cada nome é uma camada que o navegador
 * captura duas vezes, e a captura é o que atrasa a partida do movimento, então só ficam com nome:
 * - o elemento que muda de tamanho, quando o que está dentro dele reflui (o cartão): anda como peça única, sem
 *   nome nos filhos;
 * - os filhos de quem organiza em linha ou coluna (flex, grid): cada um desliza sozinho (os botões de filtro que passam
 *   para a segunda linha). O contêiner que se desenha (fundo, borda ou sombra) só os libera quando todos só mudam de
 *   lugar, sem mudar de tamanho, e então ganha nome também; o que não se desenha só repassa a decisão aos filhos.
 * O que não muda de lugar fica de fora. Não desce em quem anda como uma peça só (a lista, a linha) nem em quem tem
 * filho sobreposto (a lupa dentro da busca): separar o que se sobrepõe esconde um pelo outro, porque os grupos
 * empilham na ordem do DOM. Primeiro lê tudo, depois escreve: escrever o estilo entre as leituras refaria o layout a
 * cada elemento. O nome só vale durante a transição, porque prende o elemento numa camada própria.
 */
function nameMovers(content: HTMLElement, move: PanelMove): HTMLElement[] {
  const roots = scan(Array.from(content.querySelectorAll<HTMLElement>('.page')).flatMap(childrenOf), 1, { count: 0 });
  predict(roots, move);
  const movers: HTMLElement[] = [];
  for (const node of roots) {
    collect(node, movers);
  }
  for (const el of movers) {
    el.style.viewTransitionName = 'match-element';
  }
  // o painel que já está aí (o que fecha) também fica na lista, para ser nomeado e limpo como os outros
  namePanel(movers);
  return movers;
}

function childrenOf(el: HTMLElement): HTMLElement[] {
  return Array.from(el.children) as HTMLElement[];
}

/** Mede o que está à vista, nível por nível; só desce em quem organiza os filhos e não é peça única nem tem filho sobreposto. */
function scan(elements: HTMLElement[], depth: number, budget: { count: number }): Scanned[] {
  const nodes: Scanned[] = [];
  for (const el of elements) {
    if (budget.count >= MAX_SCANNED) {
      break;
    }
    const box = el.getBoundingClientRect();
    const visible = box.width > 0 && box.height > 0 && box.bottom > 0 && box.top < innerHeight;
    // o painel tem o nome fixo dele: sem ele os cartões passariam por cima
    if (el.matches('app-side-panel') || !visible) {
      continue;
    }
    budget.count++;
    nodes.push({ el, children: [], before: box, after: box });
  }
  if (depth < MAX_DEPTH) {
    for (const node of nodes) {
      const { el } = node;
      const kids = childrenOf(el);
      const display = getComputedStyle(el).display;
      const organizes = display.includes('flex') || display.includes('grid');
      const overlaps = kids.some((child) => ['absolute', 'fixed'].includes(getComputedStyle(child).position));
      if (organizes && !overlaps && !el.matches(AS_A_UNIT)) {
        node.children = scan(kids, depth + 1, budget);
      }
    }
  }
  return nodes;
}

/**
 * Mede de novo com o recuo do conteúdo no valor de depois (a marca `data-painel-prever`, em `styles/content.css`, sem
 * transição: a marca `data-painel-vt` já a desligou).
 */
function predict(nodes: Scanned[], move: PanelMove): void {
  const root = document.documentElement;
  root.setAttribute('data-painel-prever', move);
  const walk = (list: Scanned[]): void => {
    for (const node of list) {
      node.after = node.el.getBoundingClientRect();
      walk(node.children);
    }
  };
  walk(nodes);
  root.removeAttribute('data-painel-prever');
}

const sameSize = (a: DOMRect, b: DOMRect): boolean => Math.abs(a.width - b.width) <= 0.5 && Math.abs(a.height - b.height) <= 0.5;
const samePlace = (a: DOMRect, b: DOMRect): boolean => sameSize(a, b) && Math.abs(a.left - b.left) <= 0.5 && Math.abs(a.top - b.top) <= 0.5;

/** O elemento se desenha (fundo, borda ou sombra)? Senão só os filhos têm o que mostrar. */
function paints(el: HTMLElement): boolean {
  const style = getComputedStyle(el);
  // `none` como palavra: o jsdom 31 computa a sombra ausente como `currentcolor none`
  const empty = (value: string): boolean => value.trim() === '' || value.trim().split(/\s+/).includes('none');
  return (
    !['', 'transparent', 'rgba(0, 0, 0, 0)'].includes(style.backgroundColor) ||
    !empty(style.backgroundImage) ||
    !empty(style.boxShadow) ||
    ['top', 'right', 'bottom', 'left'].some((side) => parseFloat(style.getPropertyValue(`border-${side}-width`)) > 0)
  );
}

function collect(node: Scanned, movers: HTMLElement[]): void {
  if (movers.length >= MAX_NAMES || samePlace(node.before, node.after)) {
    return;
  }
  if (node.children.length === 0) {
    movers.push(node.el);
    return;
  }
  const painted = paints(node.el);
  // quem não se desenha só repassa: cada filho decide por si (a linha de filtros, que muda de altura ao quebrar,
  // não vira uma peça só por isso)
  const rigid = !painted || node.children.every((child) => sameSize(child.before, child.after));
  if (!rigid) {
    movers.push(node.el);
    return;
  }
  if (painted) {
    movers.push(node.el);
  }
  for (const child of node.children) {
    collect(child, movers);
  }
}
