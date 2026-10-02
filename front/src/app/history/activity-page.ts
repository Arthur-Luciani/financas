import { Component, computed, inject, signal } from '@angular/core';

import { BatchSummary, CAUSE_LABELS, HistoryApi, formatDateTime } from './history-api';

/**
 * Tela Atividade (ADR-0010): o que o app e o usuario mudaram, lote a lote, do mais novo
 * para o mais velho. Cada lote e uma acao (uma revisao, uma correcao, um import) com
 * quantas transacoes e favorecidos ela mudou.
 */
@Component({
  selector: 'app-activity-page',
  templateUrl: './activity-page.html',
  styleUrl: './activity-page.css',
})
export class ActivityPage {
  private readonly api = inject(HistoryApi);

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

  constructor() {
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
    return parts.join(' · ');
  }
}
