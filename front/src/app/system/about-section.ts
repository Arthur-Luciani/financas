import { Component, inject } from '@angular/core';

import { Skeleton } from '../shared/ui/skeleton';
import { formatAgo, formatDateTime } from '../shared/format';
import { UpdateStore } from '../shared/update-store';

/**
 * A seção Versão do Sistema (o antigo "Sobre"): a versão no ar e a atualização pelo app (I3). É o único lugar que fala do
 * token do GitHub (ausente ou recusado): sem token, o Cofre funciona igual, só não avisa das
 * versões novas.
 */
@Component({
  selector: 'app-about-section',
  imports: [Skeleton],
  templateUrl: './about-section.html',
  styleUrl: './about-section.css',
})
export class AboutSection {
  protected readonly store = inject(UpdateStore);
  protected readonly when = formatDateTime;
  protected readonly ago = formatAgo;
  protected readonly guide = 'https://github.com/Arthur-Luciani/financas/blob/main/docs/operacao.md#atualizar-pelo-app';

  constructor() {
    this.store.refresh();
  }
}
