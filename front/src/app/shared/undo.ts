import { Injectable, inject, signal } from '@angular/core';

import { AccountStore } from '../ledger/account-store';
import { apiError, apiMessage } from '../api/errors';
import { HistoryApi } from '../api/history-api';
import { ToastStore } from './toast';

/**
 * O aviso de uma ação, igual em toda tela (#476), e o desfazer pelo histórico (ADR-0016): com o lote, o aviso oferece
 * "Desfazer"; desfeito, oferece "Refazer" (desfazer o desfazer). Conflito (algo mudou depois) aparece no aviso com os
 * lotes a desfazer antes. Sem lote, é o aviso simples. O texto vem de `shared/` (o de uma decisão, `outcomeNotice`).
 * Quem depende do que o desfazer muda (a visão geral) ouve `undone`.
 */
@Injectable({ providedIn: 'root' })
export class UndoService {
  private readonly api = inject(HistoryApi);
  private readonly toast = inject(ToastStore);
  private readonly accounts = inject(AccountStore);

  /** conta os lotes desfeitos ou refeitos: a visão geral recarrega a cada um */
  readonly undone = signal(0);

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
        this.undone.update((n) => n + 1);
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
        const detail = conflicts.length ? 'Desfaça antes: ' + conflicts.map((b) => b.summary).join('; ') + '.' : apiMessage(e);
        this.toast.show('Não deu para desfazer', detail);
      },
    });
  }
}
