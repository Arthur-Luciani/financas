import { Component, computed, inject, signal } from '@angular/core';
import { encode } from 'uqr';

import { apiMessage } from '../api/errors';
import { SystemApi } from '../api/system-api';
import { ToastStore } from '../shared/toast';
import { PageHeader } from '../shared/ui/page-header';
import { Skeleton } from '../shared/ui/skeleton';

/** O QR como um caminho SVG: um quadrado de 1×1 por módulo escuro, numa grade do tamanho do código. */
function qrPath(text: string): { size: number; d: string } {
  const qr = encode(text, { ecc: 'M', border: 2 });
  let d = '';
  qr.data.forEach((row, y) =>
    row.forEach((dark, x) => {
      if (dark) d += `M${x} ${y}h1v1h-1z`;
    }),
  );
  return { size: qr.size, d };
}

/**
 * "Abrir no celular" (I2): o QR do endereço do Cofre no Tailscale, para o celular abrir e instalar
 * como app. Aberta pela bandeja e pelos Ajustes; fora da navegação principal. O QR é gerado aqui,
 * sem chamada externa, e o navegador cuida da escala em qualquer tela.
 */
@Component({
  selector: 'app-phone-page',
  imports: [PageHeader, Skeleton],
  templateUrl: './phone-page.html',
  styleUrl: './phone-page.css',
})
export class PhonePage {
  private readonly api = inject(SystemApi);
  private readonly toast = inject(ToastStore);

  protected readonly loaded = signal(false);
  protected readonly url = signal<string | null>(null);
  /** a consulta falhou: não dá para dizer se há Tailscale */
  protected readonly error = signal<string | null>(null);
  /** por onde este Cofre está aberto (a porta muda no desenvolvimento e no ensaio) */
  protected readonly here = location.origin;
  protected readonly qr = computed(() => {
    const url = this.url();
    return url ? qrPath(url) : null;
  });

  constructor() {
    this.api.access().subscribe({
      next: (access) => {
        this.url.set(access.tailnetUrl);
        this.loaded.set(true);
      },
      error: (e) => {
        this.error.set(apiMessage(e));
        this.loaded.set(true);
      },
    });
  }

  protected async copy(): Promise<void> {
    const url = this.url();
    if (!url) return;
    try {
      await navigator.clipboard.writeText(url);
      this.toast.show('Endereço copiado');
    } catch {
      this.toast.show('Não foi possível copiar', 'Selecione o endereço e copie à mão.');
    }
  }
}
