/**
 * A passagem do conteúdo quando o painel lateral abre ou fecha (#458). O conteúdo assume já o layout
 * final (a quebra dos filtros em duas linhas é calculada uma vez, `styles/content.css`) e o navegador
 * anima, pelas View Transitions, cada elemento nomeado (`styles/motion.css`) da posição antiga para a nova.
 * Sem a API, com pouco movimento pedido ou numa tela sem recuo (celular), só aplica a mudança.
 */
export type PanelMove = 'abre' | 'fecha';

/** Telas largas, as mesmas de `styles/content.css`, em que o painel faz o conteúdo recuar. */
const WIDE = '(min-width: 1100px)';

export function panelTransition(move: PanelMove, update: () => void, flush: () => void): void {
  const root = document.documentElement;
  const supported = typeof document.startViewTransition === 'function';
  const reduced = typeof matchMedia === 'function' && matchMedia('(prefers-reduced-motion: reduce)').matches;
  const wide = typeof matchMedia === 'function' && matchMedia(WIDE).matches;
  if (!supported || reduced || !wide) {
    update();
    return;
  }
  root.setAttribute('data-painel-vt', move);
  const transition = document.startViewTransition(() => {
    update();
    // o Angular desenha a mudança agora: o "depois" do navegador é o layout final
    flush();
  });
  const done = (): void => {
    // uma transição que pulou a outra não pode apagar a marca da que está viva
    if (root.getAttribute('data-painel-vt') === move) {
      root.removeAttribute('data-painel-vt');
    }
  };
  transition.finished.then(done, done);
  transition.ready.catch(() => undefined);
  transition.updateCallbackDone.catch(() => undefined);
}
