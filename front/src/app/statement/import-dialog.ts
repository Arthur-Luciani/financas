import { Component, Injectable, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { Router } from '@angular/router';

import { OverviewStore } from '../overview/overview-store';
import { formatDayMonth, formatMoney, formatPeriod, monthName } from '../shared/format';
import { ImportResult, StatementApi } from './statement-api';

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
 * Importar o extrato: soltar o PDF, conferir os saldos e ver o resultado (lidas,
 * categorizadas pelas regras, para revisar). Montado uma vez na casca do app.
 */
@Component({
  selector: 'app-import-dialog',
  templateUrl: './import-dialog.html',
  styleUrl: './import-dialog.css',
  host: { '(document:keydown.escape)': 'close()' },
})
export class ImportDialog {
  private readonly api = inject(StatementApi);
  private readonly router = inject(Router);
  private readonly overview = inject(OverviewStore);
  protected readonly store = inject(ImportDialogStore);

  protected readonly file = signal<File | null>(null);
  protected readonly dragging = signal(false);
  protected readonly processing = signal(false);
  protected readonly result = signal<ImportResult | null>(null);
  protected readonly error = signal<string | null>(null);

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
    this.choose(input.files?.item(0) ?? null);
    input.value = '';
  }

  protected onDragOver(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(true);
  }

  protected onDrop(event: DragEvent): void {
    event.preventDefault();
    this.dragging.set(false);
    this.choose(event.dataTransfer?.files.item(0) ?? null);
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
        this.processing.set(false);
        this.overview.refresh();
      },
      error: (e: HttpErrorResponse) => {
        this.error.set(e.error?.message ?? 'Não foi possível importar o arquivo.');
        this.processing.set(false);
      },
    });
  }

  protected retry(): void {
    this.reset();
  }

  protected go(path: string[]): void {
    this.close();
    void this.router.navigate(path);
  }

  private choose(file: File | null): void {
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
  }
}
