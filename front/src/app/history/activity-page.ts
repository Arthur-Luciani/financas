import { Component, computed, inject, signal } from '@angular/core';

import { HistoryApi } from '../api/history-api';
import { Batch } from '../api/types';
import { formatDateTime, maskAmounts } from '../shared/format';
import { EmptyState } from '../shared/ui/empty-state';
import { PageHeader } from '../shared/ui/page-header';
import { Skeleton } from '../shared/ui/skeleton';
import { Tag } from '../shared/ui/tag';
import { canUndo, causeLabel, causeTone } from './history';
import { UndoService } from './undo';

/**
 * Tela Atividade (ADR-0016): o que o app, o banco e você mudaram, lote a lote, do mais novo para
 * o mais velho. Cada lote é uma ação (uma revisão, uma correção, juntar ou separar, uma
 * sincronização) com quantas coisas ela mudou. Dá para desfazer qualquer decisão que não tenha
 * sido mexida depois (desfazer um desfazer é refazer); o que veio do banco não se desfaz.
 */
@Component({
  selector: 'app-activity-page',
  imports: [PageHeader, EmptyState, Tag, Skeleton],
  templateUrl: './activity-page.html',
  styleUrl: './activity-page.css',
})
export class ActivityPage {
  private readonly api = inject(HistoryApi);
  private readonly undoService = inject(UndoService);

  protected readonly batches = signal<Batch[]>([]);
  protected readonly loading = signal(true);
  /** Os lotes agrupados por dia ("sex., 02/10"), na ordem. */
  protected readonly days = computed(() => {
    const groups: { day: string; items: Batch[] }[] = [];
    for (const b of this.batches()) {
      const day = new Date(b.at).toLocaleDateString('pt-BR', { weekday: 'short', day: '2-digit', month: '2-digit' });
      const last = groups.at(-1);
      if (last && last.day === day) {
        last.items.push(b);
      } else {
        groups.push({ day, items: [b] });
      }
    }
    return groups;
  });

  protected readonly causeLabel = causeLabel;
  protected readonly causeTone = causeTone;
  protected readonly canUndo = canUndo;
  protected readonly mask = maskAmounts;

  constructor() {
    this.load();
  }

  /** O botão: desfazer um desfazer é refazer. */
  protected undoLabel(b: Batch): string {
    return b.cause === 'UNDO' ? 'Refazer' : 'Desfazer';
  }

  /** Desfaz o lote (ou refaz, se ele é um desfazer); conflito aparece no aviso. */
  protected undo(b: Batch): void {
    this.undoService.undo(b.id, () => this.load());
  }

  private load(): void {
    this.api.batches(200).subscribe((list) => {
      this.batches.set(list);
      this.loading.set(false);
    });
  }

  protected time(iso: string): string {
    return formatDateTime(iso).split(' às ')[1] ?? '';
  }

  protected counts(b: Batch): string {
    return b.changeCount === 1 ? '1 mudança' : `${b.changeCount} mudanças`;
  }
}
