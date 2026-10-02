import { Component, Injectable, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';

import { OverviewStore } from '../overview/overview-store';
import { formatDayMonth, formatMoney, formatPeriod, monthName } from '../shared/format';
import { KIND_LABELS, NotesResult, Transaction, TransactionApi, payee } from '../transaction/transaction-api';
import { ImportResult, StatementApi } from './statement-api';
import { Tag } from '../shared/ui/tag';

/** Abre/fecha o modal de importacao de qualquer lugar do app (barra lateral, cards, rota /importar). */
@Injectable({ providedIn: 'root' })
export class ImportDialogStore {
  readonly isOpen = signal(false);

  open(): void {
    this.isOpen.set(true);
  }

  close(): void {
    this.isOpen.set(false);
  }
}

/**
 * Importar o extrato: soltar o PDF, colar as anotacoes do mes (opcional), conferir os
 * saldos e ver o resultado (lidas, categorizadas, para revisar, anotacoes associadas).
 * Montado uma vez na casca do app.
 */
@Component({
  selector: 'app-import-dialog',
  imports: [Tag],
  templateUrl: './import-dialog.html',
  styleUrl: './import-dialog.css',
  host: { '(document:keydown.escape)': 'close()' },
})
export class ImportDialog {
  private readonly api = inject(StatementApi);
  private readonly router = inject(Router);
  private readonly overview = inject(OverviewStore);
  private readonly transactions = inject(TransactionApi);
  protected readonly store = inject(ImportDialogStore);

  protected readonly file = signal<File | null>(null);
  protected readonly dragging = signal(false);
  protected readonly processing = signal(false);
  protected readonly result = signal<ImportResult | null>(null);
  protected readonly error = signal<string | null>(null);
  /** anotacoes coladas ("390 aula de bateria"), associadas depois do import */
  protected readonly notes = signal('');
  protected readonly notesResult = signal<NotesResult | null>(null);
  /** anotacoes ambiguas ja resolvidas pelo usuario: indice -> id da transacao escolhida */
  protected readonly chosen = signal<Record<number, number>>({});

  protected readonly periodLabel = computed(() => {
    const r = this.result();
    return r ? formatPeriod(r.period) : '';
  });

  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;
  protected readonly period = formatPeriod;
  protected readonly monthName = monthName;

  protected close(): void {
    if (!this.store.isOpen()) {
      return;
    }
    this.store.close();
    this.reset();
  }

  protected onPick(event: Event): void {
    const input = event.target as HTMLInputElement;
    this.pickFile(input.files?.item(0) ?? null);
    input.value = '';
  }

  protected onDragOver(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(true);
  }

  protected onDrop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    this.pickFile(event.dataTransfer?.files.item(0) ?? null);
  }

  protected importFile(): void {
    const file = this.file();
    if (!file || this.processing()) {
      return;
    }
    this.processing.set(true);
    this.error.set(null);
    this.api.importStatement(file).subscribe({
      next: (r) => {
        this.result.set(r);
        this.overview.refresh();
        // com o mes gravado (novo ou ja existente), associa as anotacoes coladas
        if (this.notes().trim() && r.status !== 'BALANCE_MISMATCH') {
          this.transactions.attachNotes(r.period, this.notes()).subscribe({
            next: (n) => {
              this.notesResult.set(n);
              this.processing.set(false);
            },
            error: () => this.processing.set(false),
          });
        } else {
          this.processing.set(false);
        }
      },
      error: (e: HttpErrorResponse) => {
        this.error.set(e.error?.message ?? 'Não foi possível importar o arquivo.');
        this.processing.set(false);
      },
    });
  }

  protected onNotes(event: Event): void {
    this.notes.set((event.target as HTMLTextAreaElement).value);
  }

  /** Anotacao que batia com mais de uma transacao: o usuario escolhe a certa. */
  protected choose(index: number, text: string, transaction: Transaction): void {
    this.transactions.setNote(transaction.id, text).subscribe(() => {
      this.chosen.update((c) => ({ ...c, [index]: transaction.id }));
    });
  }

  protected describe(t: Transaction): string {
    return `${formatDayMonth(t.date)} · ${KIND_LABELS[t.kind]} · ${payee(t)} · ${formatMoney(t.amount)}`;
  }

  /** Outro PDF: mantem as anotacoes ja coladas. */
  protected retry(): void {
    const notes = this.notes();
    this.reset();
    this.notes.set(notes);
  }

  protected go(path: string[]): void {
    this.close();
    void this.router.navigate(path);
  }

  private pickFile(file: File | null): void {
    if (!file) {
      return;
    }
    this.file.set(file);
    this.result.set(null);
    this.error.set(null);
  }

  private reset(): void {
    this.file.set(null);
    this.result.set(null);
    this.error.set(null);
    this.processing.set(false);
    this.dragging.set(false);
    this.notes.set('');
    this.notesResult.set(null);
    this.chosen.set({});
  }
}
