import { TestBed } from '@angular/core/testing';
import { SwUpdate, VersionEvent } from '@angular/service-worker';
import { Subject } from 'rxjs';

import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { BROKEN_RELOAD_MS, CHECK_EVERY_MS, RELOAD_PAGE, SHELL_WAIT_MS, ShellUpdateNotice, ShellUpdateStore } from './sw-update';
import { ToastStore } from './toast';
import { UpdateStore } from './update-store';

/** Um service worker falso: o teste manda os eventos. */
function fakeSw() {
  return {
    isEnabled: true,
    versionUpdates: new Subject<VersionEvent>(),
    unrecoverable: new Subject<{ type: 'UNRECOVERABLE_STATE'; reason: string }>(),
    checkForUpdate: vi.fn(async () => true),
    activateUpdate: vi.fn(async () => true),
  };
}

const READY = {
  type: 'VERSION_READY',
  currentVersion: { hash: 'a' },
  latestVersion: { hash: 'b' },
} as VersionEvent;

describe('a casca nova (service worker)', () => {
  let sw: ReturnType<typeof fakeSw>;
  let reload: ReturnType<typeof vi.fn>;

  function setup() {
    sw = fakeSw();
    reload = vi.fn();
    TestBed.configureTestingModule({
      providers: [
        { provide: SwUpdate, useValue: sw },
        { provide: RELOAD_PAGE, useValue: reload },
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
      ],
    });
    const fixture = TestBed.createComponent(ShellUpdateNotice);
    const store = TestBed.inject(ShellUpdateStore);
    store.start();
    fixture.detectChanges();
    return { fixture, el: fixture.nativeElement as HTMLElement, store };
  }

  afterEach(() => vi.useRealTimers());

  it('sem versão nova, nada aparece', () => {
    const { el } = setup();
    expect(el.textContent!.trim()).toBe('');
  });

  it('no VERSION_READY, o aviso aparece e não some com outro aviso', async () => {
    const { el, fixture } = setup();
    sw.versionUpdates.next({ type: 'VERSION_DETECTED', version: { hash: 'b' } } as VersionEvent);
    fixture.detectChanges();
    expect(el.textContent).not.toContain('Nova versão');

    sw.versionUpdates.next(READY);
    fixture.detectChanges();
    expect(el.querySelector('[role=status]')!.textContent).toContain('Nova versão disponível');

    TestBed.inject(ToastStore).show('Categoria corrigida');
    fixture.detectChanges();
    await fixture.whenStable();
    expect(el.textContent).toContain('Nova versão disponível');
    expect(el.querySelector('button')!.textContent!.trim()).toBe('Recarregar');
  });

  it('"Recarregar" ativa a casca nova e recarrega a página', async () => {
    const { el, fixture } = setup();
    sw.versionUpdates.next(READY);
    fixture.detectChanges();

    el.querySelector('button')!.click();
    await vi.waitFor(() => expect(reload).toHaveBeenCalled());
    expect(sw.activateUpdate).toHaveBeenCalledBefore(reload);
  });

  it('o recarregar do UpdateStore (depois do instalador) pergunta pela casca nova, ativa e só então recarrega (#629)', async () => {
    setup();
    TestBed.inject(UpdateStore).reload();

    await vi.waitFor(() => expect(reload).toHaveBeenCalledOnce());
    expect(sw.checkForUpdate).toHaveBeenCalledBefore(sw.activateUpdate);
    expect(sw.activateUpdate).toHaveBeenCalledBefore(reload);
  });

  it('se a pergunta pela casca falha, ainda ativa e recarrega', async () => {
    const { store } = setup();
    sw.checkForUpdate.mockRejectedValue(new Error('sem rede'));
    await store.reloadOnNewShell();
    expect(sw.activateUpdate).toHaveBeenCalled();
    expect(reload).toHaveBeenCalledOnce();
  });

  it('se a casca demora demais, recarrega assim mesmo', async () => {
    vi.useFakeTimers();
    const { store } = setup();
    sw.checkForUpdate.mockReturnValue(new Promise<boolean>(() => undefined));
    const done = store.reloadOnNewShell();
    await vi.advanceTimersByTimeAsync(SHELL_WAIT_MS);
    await done;
    expect(reload).toHaveBeenCalledOnce();
  });

  it('pergunta de hora em hora e ao voltar para o app', () => {
    vi.useFakeTimers();
    setup();
    expect(sw.checkForUpdate).not.toHaveBeenCalled();

    vi.advanceTimersByTime(CHECK_EVERY_MS);
    expect(sw.checkForUpdate).toHaveBeenCalledTimes(1);

    document.dispatchEvent(new Event('visibilitychange'));
    expect(sw.checkForUpdate).toHaveBeenCalledTimes(2);
  });

  it('a casca guardada sem conserto: avisa e recarrega', () => {
    vi.useFakeTimers();
    const { el, fixture } = setup();
    sw.unrecoverable.next({ type: 'UNRECOVERABLE_STATE', reason: 'teste' });
    fixture.detectChanges();
    expect(el.querySelector('[role=alert]')!.textContent).toContain('Recarregando');
    expect(reload).not.toHaveBeenCalled();

    vi.advanceTimersByTime(BROKEN_RELOAD_MS);
    expect(reload).toHaveBeenCalled();
  });

  it('sem service worker (desenvolvimento, testes), não faz nada', () => {
    TestBed.configureTestingModule({ providers: [{ provide: RELOAD_PAGE, useValue: vi.fn() }] });
    const store = TestBed.inject(ShellUpdateStore);
    expect(() => store.start()).not.toThrow();
    expect(store.ready()).toBe(false);
  });

  it('sem service worker, o recarregar é simples', async () => {
    const reload = vi.fn();
    TestBed.configureTestingModule({ providers: [{ provide: RELOAD_PAGE, useValue: reload }] });
    await TestBed.inject(ShellUpdateStore).reloadOnNewShell();
    expect(reload).toHaveBeenCalledOnce();
  });
});
