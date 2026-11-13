import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { BackgroundFailure } from '../api/types';
import { BackgroundSection } from './background-section';

/** A seção "Em segundo plano" do Sistema (ADR-0045): só aparece com falha; a fonte fora espera (e o "Tentar de novo" a adianta), a parada pede "Tentar de novo". */
describe('seção Em segundo plano', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<BackgroundSection>>;

  const failure = (over: Partial<BackgroundFailure>): BackgroundFailure => ({
    id: 'a',
    work: 'Consulta de CNPJ',
    subject: 'CNPJ 12345678000195',
    error: 'deu errado',
    state: 'RETRYING',
    source: null,
    attempts: 2,
    nextRetryAt: '2026-11-05T12:00:00Z',
    ...over,
  });

  async function render(failures: BackgroundFailure[]): Promise<void> {
    fixture.detectChanges();
    http.expectOne('/api/background').flush({ failures });
    await fixture.whenStable();
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(BackgroundSection);
    el = fixture.nativeElement;
  });

  afterEach(() => http.verify());

  it('não aparece sem falhas', async () => {
    await render([]);

    expect(el.querySelector('section')).toBeNull();
    expect(el.textContent?.trim()).toBe('');
  });

  it('com uma parada: mostra a linha, o erro, as tentativas e o botão Tentar de novo', async () => {
    await render([failure({ state: 'PARKED', attempts: 5, nextRetryAt: null, error: 'resposta inválida' })]);

    expect(el.querySelector('h2')!.textContent).toContain('Em segundo plano');
    expect(el.querySelector('.work')!.textContent).toContain('Consulta de CNPJ');
    expect(el.textContent).toContain('CNPJ 12345678000195');
    expect(el.textContent).toContain('Parou depois de 5 tentativas');
    expect(el.textContent).toContain('resposta inválida');
    expect(el.querySelector<HTMLButtonElement>('button.retry')).not.toBeNull();
  });

  it('com a fonte fora: diz que espera a fonte voltar e oferece Tentar de novo, para não esperar a hora marcada', async () => {
    await render([
      failure({ state: 'WAITING_SOURCE', source: 'Gmail ou Ollama', work: 'Busca do pedido', error: 'a caixa não respondeu' }),
    ]);

    expect(el.textContent).toContain('Esperando o Gmail ou Ollama voltar');
    expect(el.textContent).toContain('tenta de novo em');
    expect(el.querySelector('button.retry')).not.toBeNull();
  });

  it('só com erro do item ainda com tentativas: não mostra o botão (o Cofre tenta sozinho)', async () => {
    await render([failure({ state: 'RETRYING' })]);

    expect(el.querySelector('button.retry')).toBeNull();
  });

  it('Tentar de novo reenvia as paradas e recarrega a lista', async () => {
    await render([failure({ state: 'PARKED', attempts: 5, nextRetryAt: null })]);

    el.querySelector<HTMLButtonElement>('button.retry')!.click();
    http.expectOne((r) => r.method === 'POST' && r.url === '/api/background/retry').flush({ resubmitted: 1 });
    http.expectOne('/api/background').flush({ failures: [] });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(el.querySelector('section')).toBeNull();
  });
});
