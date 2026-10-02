import { Component, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';

import { UndoService } from '../history/undo';
import { formatMoney, formatPeriod } from '../shared/format';
import { ImportDialogStore } from './import-dialog';
import { LineFacts, ReprocessPreview, StatementApi, StatementEntry } from './statement-api';
import { EmptyState } from '../shared/ui/empty-state';
import { PageHeader } from '../shared/ui/page-header';
import { Tag } from '../shared/ui/tag';
import { Skeleton } from '../shared/ui/skeleton';

/**
 * Tela Extratos (ADR-0010): os meses importados, se o PDF original esta guardado, e
 * "Reler" - reler o mes com o leitor atual, vendo a diferenca antes de aplicar. Aplicar e
 * um lote do historico (da para desfazer).
 */
@Component({
  selector: 'app-statements-page',
  imports: [PageHeader, EmptyState, Tag, Skeleton],
  templateUrl: './statements-page.html',
  styleUrl: './statements-page.css',
})
export class StatementsPage {
  private readonly api = inject(StatementApi);
  private readonly undoService = inject(UndoService);
  protected readonly importDialog = inject(ImportDialogStore);

  protected readonly statements = signal<StatementEntry[]>([]);
  protected readonly loading = signal(true);
  /** O mes aberto e a diferenca da releitura (null enquanto carrega). */
  protected readonly openId = signal<number | null>(null);
  protected readonly preview = signal<ReprocessPreview | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly period = formatPeriod;
  protected readonly money = formatMoney;

  constructor() {
    this.load();
  }

  protected reread(s: StatementEntry): void {
    if (this.openId() === s.id) {
      this.openId.set(null);
      return;
    }
    this.openId.set(s.id);
    this.preview.set(null);
    this.error.set(null);
    this.api.previewReprocess(s.id).subscribe({
      next: (p) => this.preview.set(p),
      error: (e: HttpErrorResponse) => this.error.set(e.error?.message ?? 'Não foi possível reler o extrato.'),
    });
  }

  protected apply(s: StatementEntry): void {
    if (this.busy()) return;
    this.busy.set(true);
    this.api.reprocess(s.id).subscribe({
      next: (r) => {
        this.busy.set(false);
        this.openId.set(null);
        this.undoService.offer(
          `Releitura de ${this.period(s.period)}`,
          r.changed === 1 ? '1 linha atualizada.' : `${r.changed} linhas atualizadas.`,
          r.batchId,
          () => this.load(),
        );
        this.load();
      },
      error: (e: HttpErrorResponse) => {
        this.busy.set(false);
        this.error.set(e.error?.message ?? 'Não foi possível aplicar a releitura.');
      },
    });
  }

  /** "05/08 · PIX ENVIADO · Pessoa · −100,00" */
  protected describe(f: LineFacts | null): string {
    if (!f) return '';
    const [, m, d] = f.date.split('-');
    return [`${d}/${m}`, f.description, f.counterparty, (f.amount < 0 ? '−' : '+') + this.money(f.amount)]
      .filter(Boolean)
      .join(' · ');
  }

  private load(): void {
    this.api.list().subscribe((list) => {
      this.statements.set(list);
      this.loading.set(false);
    });
  }
}
