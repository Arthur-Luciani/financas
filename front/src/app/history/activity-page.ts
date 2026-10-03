import { Component, computed, inject, signal } from '@angular/core';

import { BatchSummary, CAUSE_LABELS, HistoryApi, formatDateTime } from './history-api';
import { UndoService } from './undo';
import { maskAmounts } from '../shared/format';
import { EmptyState } from '../shared/ui/empty-state';
import { PageHeader } from '../shared/ui/page-header';
import { Tag, TagTone } from '../shared/ui/tag';
import { Skeleton } from '../shared/ui/skeleton';

/**
 * Tela Atividade (ADR-0010): o que o app e o usuario mudaram, lote a lote, do mais novo
 * para o mais velho. Cada lote e uma acao (uma revisao, uma correcao, um import) com
 * quantas transacoes e favorecidos ela mudou, e da para desfazer qualquer um que nao
 * tenha sido mexido depois (desfazer um desfazer e refazer).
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

  protected readonly batches = signal<BatchSummary[]>([]);
  protected readonly loading = signal(true);
  /** Os lotes agrupados por dia ("02/10"), na ordem. */
  protected readonly days = computed(() => {
    const groups: { day: string; items: BatchSummary[] }[] = [];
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

  protected readonly causeLabels = CAUSE_LABELS;
  protected readonly mask = maskAmounts;

  constructor() {
    this.load();
  }

  /** A etiqueta do lote: um desfazer de um desfazer aparece como "Refazer". */
  protected causeLabel(b: BatchSummary): string {
    return b.cause === 'UNDO' && b.summary.startsWith('Refazer:') ? 'Refazer' : this.causeLabels[b.cause];
  }

  /** A cor da etiqueta: suas correcoes em vinho, mudancas de cadastro em amarelo. */
  protected causeTone(b: BatchSummary): TagTone {
    return b.cause === 'REVIEW' || b.cause === 'DRAWER' ? 'accent' : b.cause === 'PAYEE' ? 'warn' : 'neutral';
  }

  /** O botao: desfazer um "Desfazer: ..." e refazer; o resto e desfazer. */
  protected undoLabel(b: BatchSummary): string {
    return b.summary.startsWith('Desfazer:') ? 'Refazer' : 'Desfazer';
  }

  /** Desfaz o lote (ou refaz, se ele e um desfazer); conflito aparece no aviso. */
  protected undo(b: BatchSummary): void {
    this.undoService.undo(b.id, () => this.load());
  }

  private load(): void {
    this.api.recent(200).subscribe((list) => {
      this.batches.set(list);
      this.loading.set(false);
    });
  }

  protected time(iso: string): string {
    return formatDateTime(iso).split(', ')[1] ?? '';
  }

  protected counts(b: BatchSummary): string {
    const parts: string[] = [];
    if (b.transactionCount > 0) {
      parts.push(b.transactionCount === 1 ? '1 transação' : `${b.transactionCount} transações`);
    }
    if (b.payeeCount > 0) {
      parts.push(b.payeeCount === 1 ? '1 favorecido' : `${b.payeeCount} favorecidos`);
    }
    if (b.ruleCount > 0) {
      parts.push(b.ruleCount === 1 ? '1 regra' : `${b.ruleCount} regras`);
    }
    return parts.join(' · ');
  }
}
