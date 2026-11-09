import { Component, ElementRef, inject, viewChild } from '@angular/core';

import { panelKey } from '../shared/list-panel';
import { SidePanel } from '../shared/ui/side-panel';
import { UpdateStore } from '../shared/update-store';

/**
 * O painel da atualização (I3), aberto pela linha da barra lateral, pela seção Versão do Sistema e
 * pela bandeja (`?atualizacao=1`): a versão no ar → a nova, as notas e **Atualizar**; durante a
 * atualização, a espera; na falha, o motivo. É um painel lateral como o da transação (#476): o conteúdo
 * recua e continua clicável, Esc fecha, o foco volta a quem abriu e mudar de tela fecha (`SidePanels`).
 */
@Component({
  selector: 'app-update-panel',
  imports: [SidePanel],
  templateUrl: './update-panel.html',
  styleUrl: './update-panel.css',
  host: { '(document:keydown)': 'onKey($event)' },
})
export class UpdatePanel {
  protected readonly store = inject(UpdateStore);
  private readonly panel = viewChild(SidePanel, { read: ElementRef<HTMLElement> });

  /** Esc fecha, pela regra comum dos painéis (`shared/list-panel.ts`); aqui não há lista para ↑ e ↓. */
  protected onKey(e: KeyboardEvent): void {
    if (this.store.panelOpen() && panelKey(e, this.panel()?.nativeElement) === 'close') {
      this.store.close();
    }
  }
}
