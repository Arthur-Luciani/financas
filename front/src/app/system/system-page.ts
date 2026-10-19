import { Component, Injector, afterNextRender, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { ConnectionsSection } from '../connection/connections-section';
import { HistorySection } from '../history/history-section';
import { PageHeader } from '../shared/ui/page-header';
import { AboutSection } from './about-section';
import { PhoneSection } from './phone-section';

/** As seções do Sistema, na ordem da página: a âncora, o atalho do topo e o título. */
export const SYSTEM_SECTIONS = [
  { id: 'conexao', shortcut: 'Conexão', title: 'Conexão com o banco' },
  { id: 'celular', shortcut: 'Celular', title: 'Abrir no celular' },
  { id: 'versao', shortcut: 'Versão', title: 'Versão' },
  { id: 'historico', shortcut: 'Histórico', title: 'Histórico' },
] as const;

export type SystemSection = (typeof SYSTEM_SECTIONS)[number]['id'];

/**
 * O Sistema (ADR-0027, item 2): o Cofre como programa, numa página só, aberta pela engrenagem no pé
 * da barra lateral. Cada seção tem uma âncora (`/sistema#celular`); chegando com ela, a página rola
 * até a seção. Infraestrutura nova vira seção aqui, nunca tela.
 */
@Component({
  selector: 'app-system-page',
  imports: [RouterLink, PageHeader, ConnectionsSection, PhoneSection, AboutSection, HistorySection],
  templateUrl: './system-page.html',
  styleUrl: './system-page.css',
})
export class SystemPage {
  protected readonly sections = SYSTEM_SECTIONS;

  constructor() {
    const injector = inject(Injector);
    inject(ActivatedRoute)
      .fragment.pipe(takeUntilDestroyed())
      .subscribe((fragment) => {
        if (!fragment) return;
        afterNextRender(() => document.getElementById(fragment)?.scrollIntoView({ block: 'start' }), { injector });
      });
  }
}
