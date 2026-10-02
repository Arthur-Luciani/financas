import { Injectable, inject } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';

import { OverviewStore } from '../overview/overview-store';
import { ToastStore } from '../shared/toast';
import { HistoryApi } from './history-api';

/**
 * Desfazer pelo historico (ADR-0010), igual em toda tela: o aviso de uma acao oferece
 * "Desfazer"; desfeito, o aviso oferece "Refazer" (desfazer o desfazer). Conflito (algo
 * mudou depois) aparece no aviso com os lotes a desfazer antes.
 */
@Injectable({ providedIn: 'root' })
export class UndoService {
  private readonly api = inject(HistoryApi);
  private readonly toast = inject(ToastStore);
  private readonly overview = inject(OverviewStore);

  /** Aviso de uma acao com "Desfazer" (sem lote, so o aviso). */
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
        afterUndo?.();
        const detail = r.changed === 1 ? '1 transação voltou.' : r.changed > 1 ? `${r.changed} transações voltaram.` : '';
        this.offerRedo('Desfeito', detail, r.batchId, afterUndo);
      },
      error: (e: HttpErrorResponse) => {
        this.toast.show(e.status === 409 ? 'Não deu para desfazer' : 'Erro ao desfazer', e.error?.message ?? '');
      },
    });
  }

  private offerRedo(text: string, detail: string, batchId: number | null, afterUndo?: () => void): void {
    if (batchId === null) {
      this.toast.show(text, detail);
      return;
    }
    this.toast.show(text, detail, { label: 'Refazer', run: () => this.undo(batchId, afterUndo) });
  }
}
