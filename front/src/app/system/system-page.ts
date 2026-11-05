import { Component, Injector, afterNextRender, inject } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';

import { ConnectionsSection } from '../connection/connections-section';
import { HistorySection } from '../history/history-section';
import { PageHeader } from '../shared/ui/page-header';
import { AboutSection } from './about-section';
import { BackgroundSection } from './background-section';
import { PhoneSection } from './phone-section';
import { SettingsSection } from './settings-section';

/** As seções do Sistema, na ordem da página: a âncora, o atalho do topo e o título. */
export const SYSTEM_SECTIONS = [
  { id: 'conexao', shortcut: 'Conexão', title: 'Conexão com o banco' },
  { id: 'configuracao', shortcut: 'Configuração', title: 'Configuração' },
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
  imports: [RouterLink, PageHeader, ConnectionsSection, SettingsSection, PhoneSection, AboutSection, HistorySection, BackgroundSection],
  templateUrl: './system-page.html',
  styleUrl: './system-page.css',
})
export class SystemPage {
  protected readonly sections = SYSTEM_SECTIONS;

  private readonly injector = inject(Injector);

  constructor() {
    let previous: string | null = null;
    inject(ActivatedRoute)
      .fragment.pipe(takeUntilDestroyed())
      .subscribe((fragment) => {
        if (fragment) {
          afterNextRender(() => this.scrollTo(fragment), { injector: this.injector });
        } else if (previous) {
          // a engrenagem, de dentro de uma seção: volta ao começo da página
          window.scrollTo({ top: 0 });
        }
        previous = fragment;
      });
  }

  /** Rola até a seção; o atalho chama também quando a URL já tem o fragmento (o roteador não navega de novo). */
  protected scrollTo(section: string): void {
    document.getElementById(section)?.scrollIntoView({ block: 'start' });
  }
}
