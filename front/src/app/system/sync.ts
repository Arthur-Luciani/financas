import { Injectable, inject, signal } from '@angular/core';
import { catchError, concatMap, from, map, of, toArray } from 'rxjs';

import { AccountStore } from '../ledger/account-store';
import { apiMessage } from '../api/errors';
import { SourcesApi } from '../api/sources-api';
import { SyncResult } from '../api/types';
import { OverviewStore } from '../shared/overview-store';
import { UndoService } from '../shared/undo';
import { syncSummary } from '../shared/connections';

/**
 * "Sincronizar agora", da casca e da tela Conexões: sincroniza as conexões uma depois da outra,
 * avisa o que chegou e recarrega a visão geral (as telas abertas recarregam junto).
 */
@Injectable({ providedIn: 'root' })
export class SyncService {
  private readonly api = inject(SourcesApi);
  private readonly overview = inject(OverviewStore);
  private readonly accounts = inject(AccountStore);
  /** o aviso, pelo caminho de toda tela (#476) */
  private readonly notices = inject(UndoService);

  readonly running = signal(false);

  /** Sincroniza todas as conexões, ou só a indicada. */
  sync(connectionId?: number): void {
    const ids = connectionId === undefined ? this.overview.connections().map((c) => c.id) : [connectionId];
    if (this.running() || ids.length === 0) {
      return;
    }
    this.running.set(true);
    // uma conexão com erro não impede as outras: cada uma vira um resultado ou uma falha
    from(ids)
      .pipe(
        concatMap((id) =>
          this.api.sync(id).pipe(
            map((result): SyncResult | string => result),
            catchError((e) => of(apiMessage(e))),
          ),
        ),
        toArray(),
      )
      .subscribe((outcomes) => {
        this.running.set(false);
        this.after();
        const results = outcomes.filter((o): o is SyncResult => typeof o !== 'string');
        const failures = outcomes.filter((o): o is string => typeof o === 'string');
        if (results.length === 0) {
          this.notices.offer('Não deu para sincronizar', failures.join(' '), null);
          return;
        }
        const [text, detail] = this.summary(results);
        this.notices.offer(text, [detail, ...failures.map((f) => 'Uma conexão falhou: ' + f)].filter((x) => x).join(' '), null);
      });
  }

  private after(): void {
    this.overview.refresh();
    this.accounts.reload().subscribe();
  }

  private summary(results: SyncResult[]): [string, string] {
    if (results.length === 1) {
      const s = syncSummary(results[0]);
      return [s.text, s.detail];
    }
    const read = results.filter((r) => r.read).map(syncSummary);
    return read.length ? ['Sincronizado', read.map((s) => s.detail).join(' ')] : ['Nada novo no banco', ''];
  }
}
