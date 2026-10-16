import { Component, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';

import { AccountStore } from './account/account-store';
import { SyncService } from './connection/sync';
import { OverviewStore } from './overview/overview-store';
import { TodoItem } from './overview/todo';
import { formatDateTime } from './shared/format';
import { PrivacyToggle } from './shared/privacy';
import { ToastHost } from './shared/toast';
import { UpdateNotice } from './system/update-notice';
import { UpdatePanel } from './system/update-panel';
import { UpdateStore } from './system/update-store';
import { TransactionDrawer } from './transaction/transaction-drawer';

/**
 * Casca do app: barra lateral (navegação, "A fazer", sincronizar, versão nova) + conteúdo.
 * A revisão (`/revisar/...`) é imersiva: ocupa a tela toda, sem a barra lateral. `?atualizacao=1`
 * (o item da bandeja) abre o painel da atualização.
 */
@Component({
  selector: 'app-root',
  imports: [
    RouterLink,
    RouterLinkActive,
    RouterOutlet,
    TransactionDrawer,
    ToastHost,
    PrivacyToggle,
    UpdateNotice,
    UpdatePanel,
  ],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  private readonly router = inject(Router);
  protected readonly overview = inject(OverviewStore);
  protected readonly syncService = inject(SyncService);
  private readonly update = inject(UpdateStore);

  protected readonly immersive = signal(false);

  protected readonly nav = [
    { path: '/conta', label: 'Conta' },
    { path: '/mes', label: 'Mês' },
    { path: '/tendencias', label: 'Tendências' },
    { path: '/transacoes', label: 'Transações' },
    { path: '/recorrentes', label: 'Recorrentes' },
  ];

  protected readonly when = formatDateTime;

  constructor() {
    inject(AccountStore).ensureLoaded();
    this.overview.refresh();
    this.update.start();
    this.router.events
      .pipe(
        filter((e) => e instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => {
        this.immersive.set(this.router.url.startsWith('/revisar'));
        if (this.router.parseUrl(this.router.url).queryParamMap.has('atualizacao')) {
          this.update.open();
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
    void this.router.navigate(task.route);
  }
}
