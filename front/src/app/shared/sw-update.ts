import { Component, DOCUMENT, DestroyRef, Injectable, InjectionToken, inject, signal } from '@angular/core';
import { SwUpdate } from '@angular/service-worker';
import { filter } from 'rxjs';

/** Recarregar a página (um token, para o teste trocar). */
export const RELOAD_PAGE = new InjectionToken<() => void>('recarregar a página', {
  providedIn: 'root',
  factory: () => {
    const doc = inject(DOCUMENT);
    return () => doc.location.reload();
  },
});

/** De quanto em quanto tempo a casca pergunta se há versão nova (e também ao voltar para o app). */
export const CHECK_EVERY_MS = 60 * 60 * 1000;

/** Quanto se espera a casca nova antes de recarregar assim mesmo (o PC pode ter acabado de voltar). */
export const SHELL_WAIT_MS = 10_000;

/** Quanto o aviso da casca quebrada fica na tela antes de recarregar. */
export const BROKEN_RELOAD_MS = 3000;

/**
 * A casca guardada no aparelho pelo service worker (ADR-0023, item 1). Quando o Cofre do PC tem
 * versão nova, o service worker baixa a casca nova e avisa (`VERSION_READY`): o aviso "Nova versão
 * disponível · Recarregar" fica até o usuário recarregar, porque ele pode estar no meio de uma
 * correção. Pergunta de hora em hora e ao voltar para o app. Se a casca guardada não tem mais conserto
 * (`unrecoverable`), avisa e recarrega.
 *
 * Não é o `UpdateStore`, a atualização pelo instalador (ADR-0025, item 8): aquele instala o Cofre novo
 * no PC; este troca a casca no aparelho depois disso. Fora do build de produção (e nos testes), não há
 * service worker e nada acontece.
 */
@Injectable({ providedIn: 'root' })
export class ShellUpdateStore {
  private readonly sw = inject(SwUpdate, { optional: true });
  private readonly reload = inject(RELOAD_PAGE);
  private readonly doc = inject(DOCUMENT);
  private readonly destroyRef = inject(DestroyRef);
  private started = false;

  /** Há casca nova baixada, esperando o "Recarregar". */
  readonly ready = signal(false);
  /** A casca guardada quebrou: o aviso aparece e a página recarrega sozinha. */
  readonly broken = signal(false);

  start(): void {
    const sw = this.sw;
    if (this.started || !sw?.isEnabled) {
      return;
    }
    this.started = true;
    const versions = sw.versionUpdates.pipe(filter((e) => e.type === 'VERSION_READY')).subscribe(() => this.ready.set(true));
    const broken = sw.unrecoverable.subscribe(() => {
      this.broken.set(true);
      setTimeout(this.reload, BROKEN_RELOAD_MS);
    });
    const check = (): void => {
      sw.checkForUpdate().catch(() => undefined);
    };
    const timer = setInterval(check, CHECK_EVERY_MS);
    const onVisible = (): void => {
      if (this.doc.visibilityState === 'visible') {
        check();
      }
    };
    this.doc.addEventListener('visibilitychange', onVisible);
    this.destroyRef.onDestroy(() => {
      versions.unsubscribe();
      broken.unsubscribe();
      clearInterval(timer);
      this.doc.removeEventListener('visibilitychange', onVisible);
    });
  }

  /** "Recarregar": ativa a casca nova (já baixada) e recarrega a página. */
  async apply(): Promise<void> {
    await this.reloadOnNewShell(!this.ready());
  }

  /**
   * Recarrega já na casca nova: pergunta se há casca nova (`checkForUpdate`, a menos que já se saiba que há),
   * ativa (`activateUpdate`) e só então recarrega; sem isso a página volta na casca guardada, a velha. Sem
   * service worker é um recarregar simples. Falha ou demora (`SHELL_WAIT_MS`) não impedem de recarregar: nesse
   * caso a página pode voltar na casca velha, e o aviso "Nova versão disponível" volta na próxima consulta.
   */
  async reloadOnNewShell(check = true): Promise<void> {
    const sw = this.sw;
    if (sw?.isEnabled) {
      let timer: ReturnType<typeof setTimeout> | undefined;
      const swap = (async () => {
        if (check) {
          await sw.checkForUpdate().catch(() => false);
        }
        await sw.activateUpdate();
      })().catch(() => undefined);
      const wait = new Promise((resolve) => (timer = setTimeout(resolve, SHELL_WAIT_MS)));
      try {
        await Promise.race([swap, wait]);
      } finally {
        clearTimeout(timer);
      }
    }
    this.reload();
  }
}

/**
 * O aviso da casca nova, no topo e persistente: não some sozinho nem é trocado por outro aviso
 * (o `app-toast` é outro elemento, embaixo).
 */
@Component({
  selector: 'app-shell-update-notice',
  template: `
    @if (store.broken()) {
      <div class="notice" role="alert">
        <span>A cópia do Cofre guardada no aparelho falhou. Recarregando…</span>
      </div>
    } @else if (store.ready()) {
      <div class="notice" role="status">
        <span>Nova versão disponível</span>
        <button type="button" (click)="store.apply()">Recarregar</button>
      </div>
    }
  `,
  styles: `
    .notice {
      position: fixed;
      top: calc(12px + env(safe-area-inset-top));
      left: 50%;
      translate: -50% 0;
      z-index: var(--z-toast);
      display: flex;
      gap: 12px;
      align-items: center;
      max-width: calc(100vw - 24px);
      padding: 8px 8px 8px 16px;
      border-radius: var(--radius);
      background: var(--ink);
      color: var(--on-dark);
      font-size: var(--text-md);
      box-shadow: var(--shadow-dark);
    }
    .notice[role='alert'] {
      padding-right: 16px;
    }
    button {
      min-height: 44px;
      padding: 0 14px;
      border: 0;
      border-radius: var(--radius);
      background: transparent;
      color: var(--on-dark-accent);
      font: inherit;
      font-weight: 600;
      cursor: pointer;
    }
  `,
})
export class ShellUpdateNotice {
  protected readonly store = inject(ShellUpdateStore);
}
