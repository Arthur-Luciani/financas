import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { OllamaServerState, OllamaStatus } from '../api/types';
import { AppMode } from './app-mode';
import { OLLAMA_POLL_MS, OllamaServer } from './ollama-server';

const state = (status: OllamaStatus, startOnLogin = false): OllamaServerState => ({ status, startOnLogin });

/** O servidor do Ollama no cartão do modelo local (ADR-0054): o estado, o Ligar agora e a opção de ligar ao entrar no Windows. */
describe('servidor do Ollama', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<OllamaServer>>;

  async function render(initial: OllamaServerState, demo = false): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.inject(AppMode).demo.set(demo);
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(OllamaServer);
    el = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/orders/ollama').flush(initial);
    await settle();
  }

  // Com o setTimeout falso, o agendador do Angular (corrida entre setTimeout e requestAnimationFrame) só roda
  // quando o relógio anda: desde o jsdom 31.3 o requestAnimationFrame também anda pelo setTimeout (#665).
  async function settle(): Promise<void> {
    await vi.advanceTimersByTimeAsync(0);
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const tag = () => el.querySelector('app-tag')?.textContent?.trim();
  const startButton = () => [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.trim() === 'Ligar agora')!;
  const checkbox = () => el.querySelector<HTMLInputElement>('input[type=checkbox]')!;

  beforeEach(() => vi.useFakeTimers({ toFake: ['setTimeout', 'clearTimeout'] }));
  afterEach(() => {
    vi.useRealTimers();
    http.verify();
  });

  it('no ar: a etiqueta diz "no ar" e não dá para ligar de novo', async () => {
    await render(state('RUNNING'));

    expect(tag()).toBe('no ar');
    expect(startButton().disabled).toBe(true);
  });

  it('fora do ar com a bandeja: o Ligar agora vale e a explicação diz que a bandeja liga', async () => {
    await render(state('STOPPED'));

    expect(tag()).toBe('fora do ar');
    expect(startButton().disabled).toBe(false);
    expect(el.textContent).toContain('A bandeja do Cofre liga o servidor escondido');
  });

  it('sem a bandeja: diz que não dá para ligar agora e o botão fica desligado', async () => {
    await render(state('NO_TRAY'));

    expect(el.textContent).toContain('não dá para ligar agora');
    expect(startButton().disabled).toBe(true);
  });

  it('sem o Ollama instalado: diz que não está instalado e o botão fica desligado', async () => {
    await render(state('NOT_INSTALLED'));

    expect(tag()).toBe('não instalado');
    expect(el.textContent).toContain('não está instalado');
    expect(startButton().disabled).toBe(true);
  });

  it('Ligar agora faz o pedido, mostra "ligando…" e confere de 3 em 3 s até o Ollama responder', async () => {
    await render(state('STOPPED'));

    startButton().click();
    http.expectOne({ method: 'POST', url: '/api/orders/ollama/start' }).flush(state('STARTING'));
    await settle();
    expect(tag()).toBe('ligando…');
    expect(startButton().disabled).toBe(true);

    vi.advanceTimersByTime(OLLAMA_POLL_MS);
    http.expectOne({ method: 'GET', url: '/api/orders/ollama' }).flush(state('STARTING'));
    await settle();
    vi.advanceTimersByTime(OLLAMA_POLL_MS);
    http.expectOne({ method: 'GET', url: '/api/orders/ollama' }).flush(state('RUNNING'));
    await settle();

    expect(tag()).toBe('no ar');
    vi.advanceTimersByTime(OLLAMA_POLL_MS * 3);
    http.expectNone('/api/orders/ollama');
  });

  it('uma falha de rede na conferência não para de conferir enquanto está ligando', async () => {
    await render(state('STARTING'));

    vi.advanceTimersByTime(OLLAMA_POLL_MS);
    http.expectOne({ method: 'GET', url: '/api/orders/ollama' }).error(new ProgressEvent('error'));
    await settle();
    expect(el.querySelector('.alert-error')).not.toBeNull();

    vi.advanceTimersByTime(OLLAMA_POLL_MS);
    http.expectOne({ method: 'GET', url: '/api/orders/ollama' }).flush(state('RUNNING'));
    await settle();

    expect(tag()).toBe('no ar');
    expect(el.querySelector('.alert-error')).toBeNull();
  });

  it('o 409 do pedido aparece no cartão, e o estado é conferido de novo', async () => {
    await render(state('STOPPED'));

    startButton().click();
    http
      .expectOne({ method: 'POST', url: '/api/orders/ollama/start' })
      .flush(
        { code: 'CONFLICT', message: 'Não dá para ligar o Ollama agora: a bandeja do Cofre não está no ar' },
        { status: 409, statusText: 'Conflict' },
      );
    await settle();
    http.expectOne({ method: 'GET', url: '/api/orders/ollama' }).flush(state('NO_TRAY'));
    await settle();

    expect(el.querySelector('.alert-error')!.textContent).toContain('a bandeja do Cofre não está no ar');
    expect(tag()).toBe('fora do ar');
  });

  it('a opção de ligar ao entrar no Windows começa como veio do back e grava ao marcar', async () => {
    await render(state('RUNNING'));
    expect(checkbox().checked).toBe(false);

    checkbox().click();
    const req = http.expectOne({ method: 'PUT', url: '/api/orders/ollama/startup' });
    expect(req.request.body).toEqual({ onLogin: true });
    req.flush(state('RUNNING', true));
    await settle();

    expect(checkbox().checked).toBe(true);
    expect(el.querySelector('.toggle')!.classList).toContain('on');
  });

  it('a opção ligada vem marcada, e desmarcar manda onLogin falso', async () => {
    await render(state('STOPPED', true));
    expect(checkbox().checked).toBe(true);

    checkbox().click();
    const req = http.expectOne({ method: 'PUT', url: '/api/orders/ollama/startup' });
    expect(req.request.body).toEqual({ onLogin: false });
    req.flush(state('STOPPED', false));
  });

  it('na demonstração: o botão e a opção ficam desligados', async () => {
    await render(state('STOPPED'), true);

    expect(startButton().disabled).toBe(true);
    expect(checkbox().disabled).toBe(true);
  });

  it('sair da tela para a conferência', async () => {
    await render(state('STARTING'));

    fixture.destroy();
    vi.advanceTimersByTime(OLLAMA_POLL_MS * 2);

    http.expectNone('/api/orders/ollama');
  });
});
