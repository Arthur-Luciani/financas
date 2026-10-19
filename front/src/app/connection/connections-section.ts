import { Component, computed, inject, signal } from '@angular/core';
import { RouterLink } from '@angular/router';

import { AccountStore } from '../account/account-store';
import { apiMessage } from '../api/errors';
import { SourcesApi } from '../api/sources-api';
import { Connection } from '../api/types';
import { OverviewStore } from '../overview/overview-store';
import { formatDateTime } from '../shared/format';
import { EmptyState } from '../shared/ui/empty-state';
import { Tag } from '../shared/ui/tag';
import { UpdateStore } from '../system/update-store';
import { pluggyPropertiesPath, statusTone } from './connections';
import { SyncService } from './sync';

const KIND_LABELS: Record<Connection['accounts'][number]['kind'], string> = {
  CHECKING: 'conta corrente',
  SAVINGS: 'poupança',
  CREDIT_CARD: 'cartão de crédito',
  OTHER: 'outra',
};

/**
 * A seção Conexão com o banco, no Sistema (ADR-0018, ADR-0027): o estado de cada conexão com o Pluggy, a última
 * sincronização, as contas do banco e para qual conta do Livro cada uma vai (ou se é ignorada),
 * "Sincronizar agora" e conectar um item novo pelo id. Sem credencial, diz onde configurar.
 */
@Component({
  selector: 'app-connections-section',
  imports: [RouterLink, EmptyState, Tag],
  templateUrl: './connections-section.html',
  styleUrl: './connections-section.css',
})
export class ConnectionsSection {
  private readonly api = inject(SourcesApi);
  protected readonly overview = inject(OverviewStore);
  protected readonly accounts = inject(AccountStore);
  protected readonly syncService = inject(SyncService);
  private readonly update = inject(UpdateStore);

  /** o `pluggy.properties` do Cofre que está rodando (a pasta dos dados vem do back) */
  protected readonly pluggyFile = computed(() => pluggyPropertiesPath(this.update.status()?.dataDir));

  protected readonly itemId = signal('');
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly statusTone = statusTone;
  protected readonly when = formatDateTime;
  protected readonly kindLabel = (kind: Connection['accounts'][number]['kind']) => KIND_LABELS[kind];

  constructor() {
    this.accounts.ensureLoaded();
    this.overview.refresh();
  }

  protected connect(): void {
    const id = this.itemId().trim();
    if (!id || this.busy()) {
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    this.api.connect(id).subscribe({
      next: () => {
        this.busy.set(false);
        this.itemId.set('');
        this.overview.refresh();
      },
      error: (e) => {
        this.busy.set(false);
        this.error.set(apiMessage(e));
      },
    });
  }
}
