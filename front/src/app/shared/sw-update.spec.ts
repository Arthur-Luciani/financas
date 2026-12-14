import { TestBed } from '@angular/core/testing';
import { SwUpdate, VersionEvent } from '@angular/service-worker';
import { Subject } from 'rxjs';

import { BROKEN_RELOAD_MS, CHECK_EVERY_MS, RELOAD_PAGE, ShellUpdateNotice, ShellUpdateStore } from './sw-update';
import { ToastStore } from './toast';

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

  it('depois da atualização pelo instalador, recarrega já na casca nova', async () => {
    const { store } = setup();
    await store.reloadLatest();
    expect(sw.checkForUpdate).toHaveBeenCalledBefore(sw.activateUpdate);
    expect(sw.activateUpdate).toHaveBeenCalledBefore(reload);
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
});
