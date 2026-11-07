import { Injectable, inject, signal } from '@angular/core';

import { PanelOwner, SidePanels } from './side-panels';

/**
 * Abre o painel de correção de qualquer tela (Mês, Transações, Revisão, Recorrentes). É um dono do painel lateral
 * comum (`SidePanels`): um painel por vez, a troca que espera salvar, o foco de volta e o fechar ao mudar de tela
 * moram lá.
 */
@Injectable({ providedIn: 'root' })
export class TransactionDrawerStore implements PanelOwner {
  private readonly panels = inject(SidePanels);

  readonly transactionId = signal<number | null>(null);
  /** as transações da lista de onde o painel foi aberto, na ordem dela (para o ↑ e o ↓); vazio = sem navegação */
  readonly ids = signal<readonly number[]>([]);
  /** conta os salvamentos, para quem abriu o painel recarregar (a revisão) */
  readonly saved = signal(0);
  /** conta as trocas feitas com ↑/↓ (não o clique nem o Esc): a lista ao lado rola para manter a linha aberta à vista */
  readonly reveal = signal(0);
  /** o sentido da última troca com ↑/↓ (1 = para baixo), para a lista deixar a folga do lado certo */
  revealDirection: 1 | -1 = 1;
  /** o painel tem alteração não salva? (quem responde é o painel aberto) */
  hasUnsaved: () => boolean = () => false;
  /** ao abrir, o foco vai para o painel? (a lista que navega com as setas, como o Mês, fica com ele) */
  focusPanel = true;

  open(transactionId: number, ids: readonly number[] = [], byKey = false, focusPanel = true): void {
    this.panels.settle();
    this.focusPanel = focusPanel;
    const sameItem = this.transactionId() === transactionId;
    this.panels.open(this, () => this.show(transactionId, ids, byKey), { sameItem });
  }

  close(): void {
    this.panels.close(this);
  }

  /** PanelOwner: a alteração não salva no painel aberto. */
  unsaved(): boolean {
    return this.transactionId() !== null && this.hasUnsaved();
  }

  /** PanelOwner: some com o painel (fechou, ou outro painel abriu). */
  hide(): void {
    this.transactionId.set(null);
    this.ids.set([]);
  }

  private show(transactionId: number, ids: readonly number[], byKey: boolean): void {
    if (byKey) {
      const from = this.ids().indexOf(this.transactionId() ?? -1);
      this.revealDirection = ids.indexOf(transactionId) < from ? -1 : 1;
    }
    this.ids.set(ids);
    this.transactionId.set(transactionId);
    if (byKey) {
      this.reveal.update((n) => n + 1);
    }
  }
}
