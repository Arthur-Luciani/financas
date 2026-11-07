import { Injectable, computed, inject, signal } from '@angular/core';

import { PanelTransition } from './panel-transition';

/**
 * Quem tem um painel lateral: o painel da transação, o favorecido de O que o Cofre aprendeu, a atualização. O estado
 * do que está à vista é do dono; o `SidePanels` só diz quando mostrar e quando esconder.
 */
export interface PanelOwner {
  /** some com o painel deste dono (limpa o estado dele) */
  hide(): void;
  /** o painel tem alteração não salva? (abrir outro espera a pessoa salvar ou descartar) */
  unsaved?(): boolean;
}

export interface OpenOptions {
  /** passa pela transição que faz o conteúdo recuar; a abertura que não é de quem clicou (pela URL) não */
  animate?: boolean;
  /** mostra de novo o mesmo item: não há o que perder, então não pergunta pela alteração não salva */
  sameItem?: boolean;
}

/**
 * O painel lateral, um só para todas as telas (ADR-0027, item 2; #476). O componente é o `SidePanel`; aqui mora o que
 * vale para todo painel, num lugar só:
 *
 * - **um por vez**: abrir o de um dono esconde o de outro, sem nova transição (o conteúdo já está recuado);
 * - **a alteração não salva**: com ela, a abertura espera (`waiting`) a pessoa salvar (`proceed` depois de salvar),
 *   descartar (`proceed`) ou continuar editando (`stay`); quem mostra a pergunta é o painel aberto;
 * - **a transição** (#458): abrir e fechar passam pelo `PanelTransition`;
 * - **o foco**: fechar o devolve a quem abriu o primeiro painel;
 * - **mudar de tela fecha** (#356): a casca do app chama `close()` quando o caminho muda (só a query, não).
 */
@Injectable({ providedIn: 'root' })
export class SidePanels {
  private readonly transition = inject(PanelTransition);

  /** o dono do painel à vista */
  readonly current = signal<PanelOwner | null>(null);
  /** a abertura que espera a alteração não salva */
  private readonly pending = signal<(() => void) | null>(null);
  /** há uma abertura esperando a pessoa salvar ou descartar? */
  readonly waiting = computed(() => this.pending() !== null);
  /** de onde o primeiro painel foi aberto, para devolver o foco ao fechar */
  private origin: HTMLElement | null = null;

  /** Aplica já a mudança que espera o quadro da transição: quem lê o estado do painel em seguida chama antes. */
  settle(): void {
    this.transition.settle();
  }

  /** Mostra o painel de `owner` (`show` põe o estado dele); com alteração não salva no aberto, espera. */
  open(owner: PanelOwner, show: () => void, options: OpenOptions = {}): void {
    this.settle();
    const current = this.current();
    const keeps = options.sameItem && current === owner;
    if (current !== null && !keeps && current.unsaved?.()) {
      this.pending.set(() => this.apply(owner, show, options.animate ?? true));
      return;
    }
    this.apply(owner, show, options.animate ?? true);
  }

  /** Faz a abertura que esperava (depois de salvar ou de descartar). */
  proceed(): void {
    const next = this.pending();
    this.pending.set(null);
    next?.();
  }

  /** Desiste da abertura que esperava: continua editando. */
  stay(): void {
    this.pending.set(null);
  }

  /** Fecha o painel à vista (com `owner`, só se for o dele) e devolve o foco a quem o abriu. */
  close(owner?: PanelOwner): void {
    this.settle();
    const current = this.current();
    if (current === null || (owner !== undefined && owner !== current)) {
      return;
    }
    this.pending.set(null);
    this.transition.change(true, false, () => {
      current.hide();
      this.current.set(null);
    });
    const origin = this.origin;
    this.origin = null;
    if (origin?.isConnected) {
      origin.focus();
    }
  }

  /** O painel de `owner` saiu junto com a página dele: libera o lugar, sem esconder (já sumiu) nem mexer no foco. */
  forget(owner: PanelOwner): void {
    this.settle();
    if (this.current() === owner) {
      this.current.set(null);
      this.pending.set(null);
      this.origin = null;
    }
  }

  private apply(owner: PanelOwner, show: () => void, animate: boolean): void {
    this.settle();
    this.pending.set(null);
    const previous = this.current();
    if (previous === null && typeof document !== 'undefined') {
      this.origin = document.activeElement instanceof HTMLElement ? document.activeElement : null;
    }
    this.transition.change(
      previous !== null,
      true,
      () => {
        if (previous !== null && previous !== owner) {
          previous.hide();
        }
        this.current.set(owner);
        show();
      },
      animate,
    );
  }
}
