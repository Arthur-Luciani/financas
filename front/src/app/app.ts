import { Component, computed, inject, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter } from 'rxjs';

import { OverviewStore } from './overview/overview-store';
import { formatBrl, monthName } from './shared/format';
import { PrivacyToggle } from './shared/privacy';
import { ToastHost } from './shared/toast';
import { ImportDialog, ImportDialogStore } from './statement/import-dialog';
import { TransactionDrawer } from './transaction/transaction-drawer';

/**
 * Casca do app: barra lateral (navegacao, "A fazer" mes a mes, importar) + conteudo.
 * A revisao (`/revisar/...`) e imersiva: ocupa a tela toda, sem a barra lateral.
 */
@Component({
  selector: 'app-root',
  imports: [RouterLink, RouterLinkActive, RouterOutlet, ImportDialog, TransactionDrawer, ToastHost, PrivacyToggle],
  templateUrl: './app.html',
  styleUrl: './app.css',
})
export class App {
  private readonly router = inject(Router);
  protected readonly overview = inject(OverviewStore);
  protected readonly importDialog = inject(ImportDialogStore);

  protected readonly immersive = signal(false);

  protected readonly nav = [
    { path: '/conta', label: 'Conta' },
    { path: '/mes', label: 'Mês' },
    { path: '/tendencias', label: 'Tendências' },
    { path: '/transacoes', label: 'Transações' },
    { path: '/recorrentes', label: 'Recorrentes' },
  ];

  /** "A fazer": um item por mes a revisar e um por mes a importar, em ordem. */
  protected readonly tasks = computed(() => {
    const o = this.overview.overview();
    if (!o) {
      return [];
    }
    const review = o.toReview.map((r) => ({
      kind: 'review' as const,
      period: r.period,
      label: `Revisar ${monthName(r.period)}`,
      count: r.count,
      title: `${r.count} transações · ${formatBrl(r.amount)} sem categoria`,
    }));
    const imports = o.toImport.map((p) => ({
      kind: 'import' as const,
      period: p,
      label: `Importar ${monthName(p)}`,
      count: 0,
      title: `O extrato de ${monthName(p)} ainda não foi importado`,
    }));
    return [...review, ...imports];
  });

  constructor() {
    this.overview.refresh();
    this.router.events
      .pipe(
        filter((e) => e instanceof NavigationEnd),
        takeUntilDestroyed(),
      )
      .subscribe(() => this.immersive.set(this.router.url.startsWith('/revisar')));
  }

  protected openTask(task: { kind: 'review' | 'import'; period: string }): void {
    if (task.kind === 'review') {
      void this.router.navigate(['/revisar', task.period]);
    } else {
      this.importDialog.open();
    }
  }
}
