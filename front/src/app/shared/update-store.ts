import { Injectable, computed, inject, signal } from '@angular/core';

import { apiMessage } from '../api/errors';
import { SystemApi } from '../api/system-api';
import { UpdateStatus } from '../api/types';
import { PanelOwner, SidePanels } from './side-panels';
import { ShellUpdateStore } from './sw-update';
import { UndoService } from './undo';

/** a versão para a qual a tela pediu a atualização (o aviso depois de recarregar) */
const UPDATED_KEY = 'cofre.atualizacao';

/**
 * Atualizar pelo app (I3; ADR-0025, item 8). Consulta se há versão nova ao abrir e a cada 30 min
 * (o back guarda a resposta do GitHub por 6 h). Depois de pedir a atualização, ou ao abrir com uma
 * em andamento, consulta a cada 3 s: o Cofre fica fora do ar ~1 min; quando volta com outra
 * versão, a tela recarrega; quando a tarefa grava a falha, mostra o motivo. O "Verificar
 * atualizações" da seção Versão (Sistema) pede uma consulta nova sem esperar as 6 h.
 */
@Injectable({ providedIn: 'root' })
export class UpdateStore implements PanelOwner {
  static readonly REFRESH_MS = 30 * 60_000;
  static readonly WATCH_MS = 3_000;

  private readonly api = inject(SystemApi);
  /** o aviso, pelo caminho de toda tela (#476) */
  private readonly notices = inject(UndoService);
  /** o painel lateral comum: um por vez, o foco de volta, fecha ao mudar de tela (#476) */
  private readonly panels = inject(SidePanels);
  /** a casca guardada no aparelho: o recarregar passa por ela para voltar na versão nova (#629) */
  private readonly shell = inject(ShellUpdateStore);

  readonly status = signal<UpdateStatus | null>(null);
  readonly panelOpen = signal(false);
  readonly sending = signal(false);
  /** o "Verificar atualizações" esperando a resposta */
  readonly checking = signal(false);
  /** o pedido foi recusado (409) ou não chegou */
  readonly error = signal<string | null>(null);

  readonly available = computed(() => this.status()?.available ?? null);
  readonly running = computed(() => this.watching() || this.status()?.state === 'RUNNING');
  readonly failed = computed(() => !this.running() && this.status()?.state === 'FAILED');

  private readonly watching = signal(false);
  private refreshTimer: ReturnType<typeof setInterval> | undefined;
  private watchTimer: ReturnType<typeof setInterval> | undefined;
  /** a versão no ar quando a espera começou */
  private from: string | null = null;

  /** Começa a consultar (a casca do app chama uma vez). */
  start(): void {
    this.refresh();
    clearInterval(this.refreshTimer);
    this.refreshTimer = setInterval(() => this.refresh(), UpdateStore.REFRESH_MS);
  }

  refresh(): void {
    this.api.update().subscribe({
      next: (status) => this.apply(status),
      // sem resposta, o aviso só não aparece
      error: () => undefined,
    });
  }

  /** Verificar agora; com versão nova, a linha da barra lateral aparece na hora. */
  verify(): void {
    if (this.checking()) return;
    this.checking.set(true);
    this.api.verifyUpdate().subscribe({
      next: (status) => {
        this.checking.set(false);
        this.apply(status);
        if (status.check === 'OK' && !status.available) {
          this.notices.offer('O Cofre já está na versão mais nova', '', null);
        }
      },
      error: () => {
        this.checking.set(false);
        this.notices.offer('Não deu para verificar agora', '', null);
      },
    });
  }

  /** Abre o painel; `animate` falso na abertura que não é de quem clicou (a bandeja, pela URL). */
  open(animate = true): void {
    this.panels.open(
      this,
      () => {
        this.error.set(null);
        this.panelOpen.set(true);
      },
      { animate },
    );
    this.refresh();
  }

  close(): void {
    this.panels.close(this);
  }

  /** PanelOwner: some com o painel (fechou, mudou de tela ou outro painel abriu). */
  hide(): void {
    this.panelOpen.set(false);
  }

  update(): void {
    const version = this.available();
    if (!version || this.sending() || this.running()) return;
    this.sending.set(true);
    this.error.set(null);
    this.api.requestUpdate(version).subscribe({
      next: (status) => {
        this.sending.set(false);
        remember(version);
        this.status.set(status);
        this.watch(status.current);
      },
      error: (e) => {
        this.sending.set(false);
        this.error.set(apiMessage(e));
      },
    });
  }

  /** Recarrega a tela já na casca nova, se houver service worker (separado para os testes). */
  reload(): void {
    void this.shell.reloadOnNewShell();
  }

  private apply(status: UpdateStatus): void {
    this.status.set(status);
    if (this.watching()) {
      if (this.from !== null && status.current !== this.from) {
        this.stopWatching();
        this.reload();
        return;
      }
      if (status.state === 'FAILED' || status.state === 'IDLE') {
        // a tarefa terminou sem trocar a versão (a falha volta para a anterior)
        this.stopWatching();
        forget();
      }
      return;
    }
    if (status.state === 'RUNNING') {
      this.watch(status.current);
      return;
    }
    this.announceUpdated(status);
  }

  private watch(from: string): void {
    this.from = from;
    this.watching.set(true);
    clearInterval(this.watchTimer);
    this.watchTimer = setInterval(() => this.refresh(), UpdateStore.WATCH_MS);
  }

  private stopWatching(): void {
    clearInterval(this.watchTimer);
    this.watchTimer = undefined;
    this.watching.set(false);
  }

  /** Depois de recarregar na versão nova: o aviso, uma vez. */
  private announceUpdated(status: UpdateStatus): void {
    const asked = recalled();
    if (!asked) return;
    forget();
    if (asked === status.current) {
      this.notices.offer(`Cofre atualizado para a v${status.current}`, '', null);
    }
  }
}

function remember(version: string): void {
  try {
    sessionStorage.setItem(UPDATED_KEY, version);
  } catch {
    // sem armazenamento, só não há o aviso depois de recarregar
  }
}

function recalled(): string | null {
  try {
    return sessionStorage.getItem(UPDATED_KEY);
  } catch {
    return null;
  }
}

function forget(): void {
  try {
    sessionStorage.removeItem(UPDATED_KEY);
  } catch {
    // idem
  }
}
