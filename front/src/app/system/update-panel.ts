import { Component, inject } from '@angular/core';

import { SidePanel } from '../shared/ui/side-panel';
import { UpdateStore } from './update-store';

/**
 * O painel da atualização (I3), aberto pela linha da barra lateral, pela seção Versão do Sistema e
 * pela bandeja (`?atualizacao=1`): a versão no ar → a nova, as notas e **Atualizar**; durante a
 * atualização, a espera; na falha, o motivo.
 */
@Component({
  selector: 'app-update-panel',
  imports: [SidePanel],
  templateUrl: './update-panel.html',
  styleUrl: './update-panel.css',
})
export class UpdatePanel {
  protected readonly store = inject(UpdateStore);
}
