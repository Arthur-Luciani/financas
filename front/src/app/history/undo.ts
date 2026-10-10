import { Injectable, inject } from '@angular/core';

import { AccountStore } from '../account/account-store';
import { apiError, apiMessage } from '../api/errors';
import { HistoryApi } from '../api/history-api';
import { OverviewStore } from '../overview/overview-store';
import { ToastStore } from '../shared/toast';

/**
 * Desfazer pelo histórico (ADR-0016), igual em toda tela: o aviso de uma ação oferece
 * "Desfazer"; desfeito, oferece "Refazer" (desfazer o desfazer). Conflito (algo mudou depois)
 * aparece no aviso com os lotes a desfazer antes.
 */
@Injectable({ providedIn: 'root' })
export class UndoService {
  private readonly api = inject(HistoryApi);
  private readonly toast = inject(ToastStore);
  private readonly overview = inject(OverviewStore);
  private readonly accounts = inject(AccountStore);

  /** Aviso de uma ação com "Desfazer" (sem lote, só o aviso). */
  offer(text: string, detail: string, batchId: number | null, afterUndo?: () => void): void {
    if (batchId === null) {
      this.toast.show(text, detail);
      return;
    }
    this.toast.show(text, detail, { label: 'Desfazer', run: () => this.undo(batchId, afterUndo) });
  }

  /** Desfaz um lote; o aviso oferece refazer. */
  undo(batchId: number, afterUndo?: () => void): void {
    this.api.undo(batchId).subscribe({
      next: (r) => {
        this.overview.refresh();
        this.accounts.reload().subscribe();
        afterUndo?.();
        if (r.batchId === null) {
          this.toast.show('Nada mudou', 'O que esse lote fez já não estava valendo.');
        } else {
          const redo = r.batchId;
          this.toast.show('Desfeito', '', { label: 'Refazer', run: () => this.undo(redo, afterUndo) });
        }
      },
      error: (e) => {
        const conflicts = apiError(e)?.conflicts ?? [];
        const detail = conflicts.length
          ? 'Desfaça antes: ' + conflicts.map((b) => b.summary).join('; ') + '.'
          : apiMessage(e);
        this.toast.show('Não deu para desfazer', detail);
      },
    });
  }
}
