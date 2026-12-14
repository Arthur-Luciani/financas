import { Component, DOCUMENT, DestroyRef, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';

import { CATALOGS, VIEWS } from './navigation';
import { SyncService } from './system/sync';
import { OverviewStore } from './shared/overview-store';
import { TodoItem } from './shared/todo';
import { formatDateTime } from './shared/format';
import { PrivacyToggle } from './shared/privacy';
import { ToastHost } from './shared/toast';
import { AppMode } from './system/app-mode';
import { UpdateNotice } from './system/update-notice';
import { UpdatePanel } from './system/update-panel';
import { UpdateStore } from './shared/update-store';
import { RuleDialog } from './rule/rule-dialog';
import { SidePanels } from './shared/side-panels';
import { ShellUpdateNotice, ShellUpdateStore } from './shared/sw-update';
import { watchStandalone } from './shared/standalone';
import { EmptyState } from './shared/ui/empty-state';
import { TransactionDrawer } from './transaction/transaction-drawer';

/**
 * Casca do app: barra lateral (as Visões e os Cadastros, o "A fazer", sincronizar, versão nova e a
 * engrenagem do Sistema; ADR-0027, item 2) + conteúdo.
 * A revisão (`/revisar/...`) é imersiva: ocupa a tela toda, sem a barra lateral. `?atualizacao=1`
 * (o item da bandeja) abre o painel da atualização. Sem resposta do Cofre na primeira carga, mostra
 * "Não consegui falar com o Cofre" no lugar das telas; a casca nova do app instalável avisa no topo
 * (ADR-0023, item 1).
 */
@Component({
  selector: 'app-root',
  imports: [
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    TransactionDrawer,
    RuleDialog,
    ToastHost,
    PrivacyToggle,
    UpdateNotice,
    UpdatePanel,
    ShellUpdateNotice,
    EmptyState,
  ],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  private readonly router = inject(Router);
  protected readonly overview = inject(OverviewStore);
  protected readonly syncService = inject(SyncService);
  private readonly update = inject(UpdateStore);
  private readonly panels = inject(SidePanels);
  protected readonly mode = inject(AppMode);

  protected readonly immersive = signal(false);

  protected readonly views = VIEWS;
  protected readonly catalogs = CATALOGS;

  protected readonly when = formatDateTime;

  constructor() {
    this.overview.refresh();
    this.update.start();
    inject(ShellUpdateStore).start();
    inject(DestroyRef).onDestroy(watchStandalone(inject(DOCUMENT)));
    this.mode.load();
    let path = '';
    this.router.events
      .pipe(
        filter((e) => e instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => {
        // mudar de tela fecha o painel lateral, qualquer um (#356); paginar ou trocar o filtro (só a query) não
        const now = this.router.url.split(/[?#]/)[0];
        if (now !== path) {
          path = now;
          this.panels.close();
        }
        this.immersive.set(this.router.url.startsWith('/revisar'));
        if (this.router.parseUrl(this.router.url).queryParamMap.has('atualizacao')) {
          // a abertura pela bandeja não é de quem clicou: sem a transição, como o favorecido aberto pela URL
          this.update.open(false);
          // consumido: fechar o painel e navegar não o reabre
          void this.router.navigate([], { queryParams: { atualizacao: null }, queryParamsHandling: 'merge', replaceUrl: true });
        }
      });
  }

  protected openTask(task: TodoItem): void {
    if (task.kind === 'more') {
      this.overview.allReviews.update((all) => !all);
      return;
    }
    void this.router.navigate(task.route, { fragment: task.fragment });
  }
}
