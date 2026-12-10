import { Component, DestroyRef, computed, inject, signal } from '@angular/core';

import { apiMessage } from '../api/errors';
import { SettingsApi } from '../api/settings-api';
import { OllamaServerState, OllamaStatus } from '../api/types';
import { Tag, TagTone } from '../shared/ui/tag';
import { AppMode } from './app-mode';

/** De quanto em quanto tempo confere o estado enquanto o Ollama está ligando. */
export const OLLAMA_POLL_MS = 3000;

/** A etiqueta e a explicação de cada estado. O serviço não liga nada: quem liga é a bandeja do Cofre (ADR-0054). */
const STATES: Record<OllamaStatus, { label: string; tone: TagTone; note: string }> = {
  RUNNING: { label: 'no ar', tone: 'ok', note: '' },
  STARTING: { label: 'ligando…', tone: 'neutral', note: 'A bandeja do Cofre está subindo o servidor, sem janela.' },
  STOPPED: { label: 'fora do ar', tone: 'warn', note: 'A bandeja do Cofre liga o servidor escondido, sem a janela do Ollama.' },
  NOT_INSTALLED: {
    label: 'não instalado',
    tone: 'neutral',
    note: 'O Ollama não está instalado neste PC. Instale-o pelo site oficial; sem ele o Cofre funciona do mesmo jeito, só sem nome de pedido.',
  },
  NO_TRAY: {
    label: 'fora do ar',
    tone: 'warn',
    note: 'A bandeja do Cofre não está no ar (ninguém entrou no Windows?), então não dá para ligar agora. É ela quem liga o Ollama.',
  },
};

/**
 * O servidor do Ollama no cartão do modelo local, em Sistema (ADR-0054): o estado, o **Ligar agora** (um pedido que a
 * bandeja do Cofre pega, no celular também) e a opção **Ligar o Ollama quando o PC ligar**. Enquanto liga, confere o
 * estado de poucos em poucos segundos até ele responder.
 */
@Component({
  selector: 'app-ollama-server',
  imports: [Tag],
  templateUrl: './ollama-server.html',
  styleUrl: './ollama-server.css',
})
export class OllamaServer {
  private readonly api = inject(SettingsApi);
  protected readonly demo = inject(AppMode).demo;

  protected readonly view = signal<OllamaServerState | null>(null);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly state = computed(() => {
    const v = this.view();
    return v === null ? null : STATES[v.status];
  });
  protected readonly canStart = computed(() => this.view()?.status === 'STOPPED' && !this.busy() && !this.demo());

  private timer: ReturnType<typeof setTimeout> | undefined;

  constructor() {
    inject(DestroyRef).onDestroy(() => clearTimeout(this.timer));
    this.load();
  }

  /** `keepError`: o estado foi relido porque um pedido falhou, e o motivo dele fica na tela. */
  private load(keepError = false): void {
    this.api.ollama().subscribe({
      next: (v) => this.apply(v, keepError),
      error: (e) => {
        this.error.set(apiMessage(e));
        this.schedule();
      },
    });
  }

  private apply(v: OllamaServerState, keepError = false): void {
    this.view.set(v);
    if (!keepError) this.error.set(null);
    this.schedule();
  }

  /** Enquanto o último estado conhecido é "ligando…", confere de novo; uma falha de rede não para a conferência. */
  private schedule(): void {
    clearTimeout(this.timer);
    if (this.view()?.status === 'STARTING') {
      this.timer = setTimeout(() => this.load(), OLLAMA_POLL_MS);
    }
  }

  protected start(): void {
    if (!this.canStart()) return;
    this.run(this.api.startOllama());
  }

  protected setOnLogin(enabled: boolean): void {
    if (this.busy() || this.demo()) return;
    this.run(this.api.saveOllamaStartup(enabled));
  }

  private run(call: ReturnType<SettingsApi['ollama']>): void {
    this.busy.set(true);
    this.error.set(null);
    call.subscribe({
      next: (v) => {
        this.apply(v);
        this.busy.set(false);
      },
      error: (e) => {
        this.error.set(apiMessage(e));
        this.busy.set(false);
        this.load(true);
      },
    });
  }
}
