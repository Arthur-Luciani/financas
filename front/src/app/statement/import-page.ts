import { Component, computed, inject, signal } from '@angular/core';
import { HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';

import { formatDayMonth, formatMoney, formatPeriod } from '../shared/format';
import { ImportResult, StatementApi } from './statement-api';

/** Passo 1: soltar o PDF do extrato, importar e mostrar a conferencia de saldos. */
@Component({
  selector: 'app-import-page',
  imports: [RouterLink],
  templateUrl: './import-page.html',
  styleUrl: './import-page.css',
})
export class ImportPage {
  private readonly api = inject(StatementApi);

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
    this.result.set(null);
    this.error.set(null);
    this.api.importStatement(file).subscribe({
      next: (r) => {
        this.result.set(r);
        this.processing.set(false);
      },
      error: (e: HttpErrorResponse) => {
        this.error.set(e.error?.message ?? 'Não foi possível importar o arquivo.');
        this.processing.set(false);
      },
    });
  }

  private choose(file: File | null): void {
    if (!file) {
      return;
    }
    this.file.set(file);
    this.result.set(null);
    this.error.set(null);
  }
}
