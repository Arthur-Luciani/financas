import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';

import { UpdateStatus } from '../api/types';
import { ToastStore } from '../shared/toast';
import { AboutSection } from './about-section';
import { UpdateNotice } from './update-notice';
import { UpdatePanel } from './update-panel';
import { UpdateStore } from '../shared/update-store';

const URL = '/api/sistema/atualizacao';

function status(over: Partial<UpdateStatus> = {}): UpdateStatus {
  return {
    current: '1.1.0',
    available: null,
    notes: [],
    check: 'OK',
    state: 'IDLE',
    reason: null,
    last: null,
    tokenFile: 'C:\\ProgramData\\Domus\\Cofre\\dados\\atualizacao.properties',
    checkedAt: null,
    dataDir: 'C:\\ProgramData\\Domus\\Cofre\\dados',
    ...over,
  };
}

const NEW: Partial<UpdateStatus> = {
  available: '1.3.0',
  notes: [
    { version: '1.3.0', sections: [{ title: 'Novidades', items: ['tela nova'] }] },
    { version: '1.2.0', sections: [{ title: 'Correções', items: ['corrige o saldo'] }] },
  ],
};

/** A barra lateral e o painel juntos, como na casca do app. */
@Component({
  imports: [UpdateNotice, UpdatePanel],
  template: `<app-update-notice /><app-update-panel />`,
})
class Host {}

/** Atualizar pelo app (I3): a linha na barra lateral, o painel e a seção Versão do Sistema. */
describe('atualizar pelo app', () => {
  let http: HttpTestingController;
  let store: UpdateStore;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<Host>>;

  function render(): void {
    fixture.detectChanges();
  }

  function answer(body: UpdateStatus): void {
    http.expectOne({ method: 'GET', url: URL }).flush(body);
    render();
  }

  function click(selector: string): void {
    (el.querySelector(selector) as HTMLElement).click();
    render();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(UpdateStore);
    fixture = TestBed.createComponent(Host);
    el = fixture.nativeElement;
    sessionStorage.clear();
  });

  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  it('sem versão nova, a barra lateral não mostra nada', () => {
    store.refresh();
    answer(status());

    expect(el.querySelector('.notice')).toBeNull();
  });

  it('sem token, também nada na barra lateral (só na seção Versão)', () => {
    store.refresh();
    answer(status({ check: 'NO_TOKEN' }));

    expect(el.querySelector('.notice')).toBeNull();
  });

  it('com versão nova: a linha, e Ver abre o painel com atual → nova e as notas', () => {
    store.refresh();
    answer(status(NEW));

    expect(el.querySelector('.notice')!.textContent).toContain('v1.3.0 disponível');
    click('.notice');
    answer(status(NEW));

    const panel = el.querySelector('.panel')!;
    expect(panel.querySelector('.versions')!.textContent).toContain('v1.1.0');
    expect(panel.querySelector('.versions')!.textContent).toContain('v1.3.0');
    expect([...panel.querySelectorAll('.note h3')].map((h) => h.textContent)).toEqual(['v1.3.0', 'v1.2.0']);
    expect(panel.textContent).toContain('tela nova');
    expect(panel.textContent).toContain('Correções');
    expect(panel.querySelector('button.update')).not.toBeNull();
  });

  it('é um painel lateral como o da transação: sem véu nem modal; Esc fecha e o foco volta a quem abriu (#476)', () => {
    store.refresh();
    answer(status(NEW));
    const see = el.querySelector('.notice') as HTMLElement;
    see.focus();
    click('.notice');
    answer(status(NEW));

    const panel = el.querySelector('app-side-panel')!;
    expect(panel.getAttribute('aria-modal')).toBeNull();
    expect(panel.getAttribute('role')).toBe('complementary');
    expect(panel.classList).not.toContain('modal');
    expect(el.querySelector('.veil')).toBeNull();

    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    render();
    expect(store.panelOpen()).toBe(false);
    expect(document.activeElement).toBe(see);
  });

  it('versão nova sem notas: o painel diz isso e ainda atualiza', () => {
    store.open();
    answer(status({ available: '1.3.0' }));

    expect(el.querySelector('.panel')!.textContent).toContain('não traz notas');
    expect(el.querySelector('button.update')).not.toBeNull();
  });

  it('atualizar pede a versão mostrada e espera; volta com outra versão → recarrega', () => {
    vi.useFakeTimers();
    const reload = vi.spyOn(store, 'reload').mockImplementation(() => undefined);
    store.open();
    answer(status(NEW));

    click('button.update');
    const post = http.expectOne({ method: 'POST', url: URL });
    expect(post.request.body).toEqual({ version: '1.3.0' });
    post.flush(status({ ...NEW, state: 'RUNNING' }));
    render();

    expect(el.querySelector('.panel')!.textContent).toContain('Atualizando o Cofre… volta em instantes');
    expect(el.querySelector('button.update')).toBeNull();
    expect(el.querySelector('.notice')!.textContent).toContain('Atualizando');

    // fora do ar: a consulta falha e a espera continua
    vi.advanceTimersByTime(UpdateStore.WATCH_MS);
    http.expectOne(URL).flush(null, { status: 0, statusText: 'Unknown Error' });
    expect(reload).not.toHaveBeenCalled();

    vi.advanceTimersByTime(UpdateStore.WATCH_MS);
    http.expectOne(URL).flush(status({ current: '1.3.0' }));
    expect(reload).toHaveBeenCalledOnce();
    expect(sessionStorage.getItem('cofre.atualizacao')).toBe('1.3.0');
  });

  it('a atualização falhou: o motivo e que a anterior continua no ar', () => {
    vi.useFakeTimers();
    store.open();
    answer(status(NEW));
    click('button.update');
    http.expectOne({ method: 'POST', url: URL }).flush(status({ ...NEW, state: 'RUNNING' }));
    render();

    vi.advanceTimersByTime(UpdateStore.WATCH_MS);
    http.expectOne(URL).flush(status({ ...NEW, state: 'FAILED', reason: 'A versão 1.3.0 não subiu; voltou para a 1.1.0.' }));
    render();

    const panel = el.querySelector('.panel')!;
    expect(panel.textContent).toContain('A atualização não deu certo.');
    expect(panel.textContent).toContain('não subiu; voltou para a 1.1.0');
    expect(panel.textContent).toContain('A versão anterior continua no ar.');
    // pode tentar de novo
    expect(panel.querySelector('button.update')).not.toBeNull();
    // e a espera parou
    vi.advanceTimersByTime(UpdateStore.WATCH_MS * 3);
    http.expectNone(URL);
  });

  it('pedido recusado: a mensagem do Cofre no painel', () => {
    store.open();
    answer(status(NEW));
    click('button.update');
    http
      .expectOne({ method: 'POST', url: URL })
      .flush({ code: 'CONFLICT', message: 'Já há uma atualização em andamento.' }, { status: 409, statusText: 'Conflict' });
    render();

    expect(el.querySelector('.panel')!.textContent).toContain('Já há uma atualização em andamento.');
  });

  it('aberto no meio de uma atualização (outra aba, o celular): espera também', () => {
    vi.useFakeTimers();
    store.refresh();
    answer(status({ state: 'RUNNING' }));

    expect(el.querySelector('.notice')!.textContent).toContain('Atualizando');
    vi.advanceTimersByTime(UpdateStore.WATCH_MS);
    http.expectOne(URL).flush(status());
    render();
    expect(el.querySelector('.notice')).toBeNull();
  });

  it('depois de recarregar na versão pedida: o aviso, uma vez', () => {
    const toast = TestBed.inject(ToastStore);
    sessionStorage.setItem('cofre.atualizacao', '1.3.0');
    store.refresh();
    // o back já conta o pedido da versão no ar como resolvido, mesmo antes de a tarefa gravar o resultado
    answer(status({ current: '1.3.0' }));

    expect(toast.message()?.text).toBe('Cofre atualizado para a v1.3.0');
    expect(sessionStorage.getItem('cofre.atualizacao')).toBeNull();
  });
});

describe('seção Versão (o antigo Sobre)', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<AboutSection>>;

  function render(body: UpdateStatus): void {
    fixture = TestBed.createComponent(AboutSection);
    el = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne(URL).flush(body);
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('verificar: "Verificando…" enquanto espera e, com versão nova, mostra ela', () => {
    render(status({ checkedAt: new Date(Date.now() - 3 * 60_000).toISOString() }));
    expect(el.querySelector('.checked')!.textContent).toContain('Verificado há 3 min');

    const button = el.querySelector<HTMLButtonElement>('.verify button')!;
    button.click();
    fixture.detectChanges();
    expect(button.textContent!.trim()).toBe('Verificando…');
    expect(button.disabled).toBe(true);

    http.expectOne({ method: 'POST', url: URL + '/verificar' }).flush(status({ ...NEW, checkedAt: new Date().toISOString() }));
    fixture.detectChanges();
    expect(button.textContent!.trim()).toBe('Verificar atualizações');
    expect(el.textContent).toContain('A v1.3.0 está disponível');
    expect(el.querySelector('.checked')!.textContent).toContain('agora há pouco');
    expect(TestBed.inject(UpdateStore).available()).toBe('1.3.0');
  });

  it('verificar sem novidade: avisa que está na mais nova', () => {
    render(status());
    const show = vi.spyOn(TestBed.inject(ToastStore), 'show');

    el.querySelector<HTMLButtonElement>('.verify button')!.click();
    http.expectOne({ method: 'POST', url: URL + '/verificar' }).flush(status({ checkedAt: new Date().toISOString() }));
    fixture.detectChanges();

    expect(show).toHaveBeenCalledWith('O Cofre já está na versão mais nova', '');
    expect(el.textContent).toContain('na versão mais nova');
  });

  it('desligado (desenvolvimento): sem o botão', () => {
    render(status({ check: 'DISABLED' }));

    expect(el.querySelector('.verify')).toBeNull();
  });

  it('mostra a pasta dos dados do Cofre que está rodando', () => {
    render(status());
    expect(el.querySelector('.data')!.textContent).toContain('C:\\ProgramData\\Domus\\Cofre\\dados');
  });

  it('mostra a versão no ar e que está na mais nova', () => {
    render(status());

    expect(el.querySelector('.version')!.textContent).toContain('v1.1.0');
    expect(el.textContent).toContain('na versão mais nova');
  });

  it('sem token: como configurar, com o caminho do arquivo e o link', () => {
    render(status({ check: 'NO_TOKEN' }));

    expect(el.textContent).toContain('precisa de um token do GitHub');
    expect(el.querySelector('.path')!.textContent).toContain('atualizacao.properties');
    expect(el.querySelector('a')!.getAttribute('href')).toContain('docs/operacao.md');
  });

  it('token recusado: pede outro', () => {
    render(status({ check: 'TOKEN_REJECTED' }));

    expect(el.textContent).toContain('recusou o token');
    expect(el.querySelector('.path')).not.toBeNull();
  });

  it('o último resultado', () => {
    render(
      status({
        state: 'FAILED',
        last: { succeeded: false, version: '1.2.0', reason: 'SHA256 não confere.', finishedAt: '2026-10-15T12:00:00Z' },
      }),
    );

    expect(el.querySelector('.last')!.textContent).toContain('SHA256 não confere.');
  });
});
