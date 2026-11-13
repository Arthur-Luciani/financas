import { Component, inject, signal } from '@angular/core';

import { BackgroundApi } from '../api/background-api';
import { apiMessage } from '../api/errors';
import { BackgroundFailure } from '../api/types';
import { formatDateTime } from '../shared/format';

/**
 * A seção "Em segundo plano" do Sistema (ADR-0045): o que o Cofre tentou fazer sozinho (consultar um CNPJ, buscar o
 * pedido de um gasto) e não conseguiu. Só aparece quando há falha. Com a fonte fora (BrasilAPI, Gmail, Ollama) ela
 * espera a fonte voltar e tenta sozinha (o "Tentar de novo" adianta); a que parou por erro do próprio item só volta
 * pelo "Tentar de novo".
 */
@Component({
  selector: 'app-background-section',
  templateUrl: './background-section.html',
  styleUrl: './background-section.css',
})
export class BackgroundSection {
  private readonly api = inject(BackgroundApi);

  protected readonly failures = signal<BackgroundFailure[]>([]);
  protected readonly retrying = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly when = formatDateTime;

  constructor() {
    this.load();
  }

  /** O "Tentar de novo" vale para a parada e para a que espera a fonte (adianta a hora marcada, #550). */
  protected canRetry(): boolean {
    return this.failures().some((f) => f.state === 'PARKED' || f.state === 'WAITING_SOURCE');
  }

  protected status(f: BackgroundFailure): string {
    switch (f.state) {
      case 'PARKED':
        return 'Parou depois de ' + f.attempts + (f.attempts === 1 ? ' tentativa' : ' tentativas');
      case 'WAITING_SOURCE':
        return `Esperando ${f.source ? 'o ' + f.source : 'a fonte'} voltar` + this.next(f);
      default:
        return `Falhou ${f.attempts} ${f.attempts === 1 ? 'vez' : 'vezes'}` + this.next(f);
    }
  }

  private next(f: BackgroundFailure): string {
    return f.nextRetryAt ? `; tenta de novo em ${formatDateTime(f.nextRetryAt)}` : '';
  }

  protected retry(): void {
    this.retrying.set(true);
    this.error.set(null);
    this.api.retry().subscribe({
      next: () => {
        this.retrying.set(false);
        this.load();
      },
      error: (e) => {
        this.retrying.set(false);
        this.error.set(apiMessage(e));
      },
    });
  }

  private load(): void {
    this.api.failures().subscribe({
      next: (list) => this.failures.set(list),
      error: () => this.failures.set([]),
    });
  }
}
