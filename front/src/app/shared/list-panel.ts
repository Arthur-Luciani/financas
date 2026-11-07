import { Injector, afterNextRender, effect, inject, untracked } from '@angular/core';

/**
 * O teclado das listas com painel lateral (ADR-0027, item 2; #476): a lista à esquerda, o detalhe de um item no painel,
 * ↑ e ↓ trocam para o item de cima ou de baixo e Esc fecha. A regra de quando a tecla vale mora aqui, num lugar só
 * (ADR-0047): o painel da transação, O que o Cofre aprendeu e Recorrentes a usam; cada tela dá a lista dela.
 */

/** O que a tecla faz numa lista com painel. */
export type PanelKey = 'previous' | 'next' | 'close';

/** Uma seta sem modificador. */
export type ArrowKey = 'up' | 'down' | 'left' | 'right';

const ARROWS: Readonly<Record<string, ArrowKey>> = { ArrowUp: 'up', ArrowDown: 'down', ArrowLeft: 'left', ArrowRight: 'right' };

/** A seta apertada sem Ctrl, Alt, Meta nem Shift (com eles, a tecla é do navegador); null para as outras teclas. */
export function arrowKey(e: KeyboardEvent): ArrowKey | null {
  if (e.ctrlKey || e.altKey || e.metaKey || e.shiftKey) {
    return null;
  }
  return ARROWS[e.key] ?? null;
}

/** O alvo é um campo onde se digita (as setas e as letras são dele). */
export function typingIn(target: EventTarget | null): boolean {
  return target instanceof HTMLElement && (target.tagName === 'INPUT' || target.tagName === 'SELECT' || target.tagName === 'TEXTAREA');
}

/** Há um diálogo modal aberto: as teclas são dele. */
function dialogOpen(): boolean {
  return typeof document !== 'undefined' && document.querySelector('[aria-modal="true"]') !== null;
}

/**
 * A tecla da lista com o painel `panel` aberto, ou null quando ela não é do painel:
 *
 * - nada vale se outro já tratou a tecla (`preventDefault`) ou com um diálogo aberto;
 * - Esc fecha, inclusive de dentro de um campo do painel (a lista suspensa com o foco dentro trata o Esc antes);
 * - ↑ e ↓ trocam de item só sem modificador, fora de campo de texto, com o foco no painel ou solto na página (nos
 *   outros controles, como a própria lista ou um filtro, seguem com eles) e sem lista suspensa ou menu aberto no
 *   painel.
 */
export function panelKey(e: KeyboardEvent, panel: HTMLElement | null | undefined): PanelKey | null {
  if (e.defaultPrevented || dialogOpen()) {
    return null;
  }
  if (e.key === 'Escape') {
    return 'close';
  }
  const arrow = arrowKey(e);
  if (arrow !== 'up' && arrow !== 'down') {
    return null;
  }
  const target = e.target;
  const free = !(target instanceof HTMLElement) || target === document.body || !!panel?.contains(target);
  if (typingIn(target) || !free || panel?.querySelector('.popover')) {
    return null;
  }
  return arrow === 'up' ? 'previous' : 'next';
}

/** A posição do item aberto na lista ("2 de 5" é `{ index: 1, total: 5 }`); null fora dela. */
export function positionOf<T>(items: readonly T[], current: T | null): { index: number; total: number } | null {
  const index = current === null ? -1 : items.indexOf(current);
  return index < 0 ? null : { index, total: items.length };
}

/** O item de cima (-1) ou de baixo (1) do aberto; nas pontas (ou fora da lista), nenhum. */
export function neighbor<T>(items: readonly T[], current: T | null, delta: -1 | 1): T | undefined {
  const at = positionOf(items, current);
  return at ? items[at.index + delta] : undefined;
}

/** Quantas linhas depois (ou antes) da aberta ficam à vista ao andar com ↑/↓. */
export const REVEAL_MARGIN = 2;

/**
 * Rola, com animação, o mínimo para mostrar a linha aberta (`row` + `.active`) e a folga de
 * `REVEAL_MARGIN` linhas no sentido `direction`; passando da última linha, mostra o `end` (os controles
 * de página). Chamar depois que a lista renderizou.
 */
export function revealActive(host: HTMLElement, row: string, direction: 1 | -1 = 1, end?: string): void {
  const rows = [...host.querySelectorAll<HTMLElement>(row)];
  const at = rows.findIndex((r) => r.classList.contains('active'));
  if (at < 0) {
    return;
  }
  const wanted = at + REVEAL_MARGIN * direction;
  const target =
    (wanted >= rows.length && end ? host.querySelector<HTMLElement>(end) : null) ?? rows[Math.min(Math.max(wanted, 0), rows.length - 1)];
  const reduced = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  const options: ScrollIntoViewOptions = { block: 'nearest', behavior: reduced ? 'auto' : 'smooth' };
  target.scrollIntoView?.(options);
}

/**
 * A cada troca feita com ↑/↓ (o `tick` conta), roda `run` depois que a lista renderizou: é onde a tela chama o
 * `revealActive` para a linha aberta continuar à vista. Chamar no construtor.
 */
export function afterEachStep(tick: () => number, run: () => void): void {
  const injector = inject(Injector);
  let seen = untracked(tick);
  effect(() => {
    const n = tick();
    untracked(() => {
      if (n !== seen) {
        seen = n;
        afterNextRender(run, { injector });
      }
    });
  });
}
