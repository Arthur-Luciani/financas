import { Component, inject } from '@angular/core';

import { PageHeader } from '../shared/ui/page-header';
import { Skeleton } from '../shared/ui/skeleton';
import { formatAgo, formatDateTime } from '../shared/format';
import { UpdateStore } from './update-store';

/**
 * "Sobre" (Ajustes): a versão no ar e a atualização pelo app (I3). É o único lugar que fala do
 * token do GitHub (ausente ou recusado): sem token, o Cofre funciona igual, só não avisa das
 * versões novas.
 */
@Component({
  selector: 'app-about-page',
  imports: [PageHeader, Skeleton],
  templateUrl: './about-page.html',
  styleUrl: './about-page.css',
})
export class AboutPage {
  protected readonly store = inject(UpdateStore);
  protected readonly when = formatDateTime;
  protected readonly ago = formatAgo;
  protected readonly guide = 'https://github.com/Arthur-Luciani/financas/blob/main/docs/operacao.md#atualizar-pelo-app';

  constructor() {
    this.store.refresh();
  }
}
