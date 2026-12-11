import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { OrderSettings, PluggySettings } from '../api/types';
import { AppMode } from './app-mode';
import { DEMO_NOTICE, SettingsSection } from './settings-section';

const PLUGGY: PluggySettings = {
  clientId: 'id-1',
  secretConfigured: true,
  itemId: 'item-1',
  since: '2025-01-01',
  file: '/d/pluggy.properties',
  fromEnvironment: false,
};
const ORDERS: OrderSettings = {
  user: 'ana@gmail.com',
  passwordConfigured: false,
  since: '',
  ignore: '',
  ollama: 'http://localhost:11434',
  model: 'hf.co/x/NuExtract3-GGUF:Q4_K_M',
  file: '/d/email.properties',
};

/** A seção Configuração do Sistema (#422): o estado vem do GET, o segredo só vai, e testar pede gravar antes. */
describe('seção Configuração', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<SettingsSection>>;

  async function render(pluggy: PluggySettings = PLUGGY, orders: OrderSettings = ORDERS, demo = false): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.inject(AppMode).demo.set(demo);
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(SettingsSection);
    el = fixture.nativeElement;
    fixture.detectChanges();
    http.expectOne('/api/connections/settings').flush(pluggy);
    http.expectOne('/api/orders/settings').flush(orders);
    http.expectOne('/api/orders/ollama').flush({ status: 'RUNNING', startOnLogin: false });
    await fixture.whenStable();
    fixture.detectChanges();
  }

  const cards = () => [...el.querySelectorAll<HTMLElement>('section.setting')];
  const input = (id: string) => el.querySelector<HTMLInputElement>('#' + id)!;
  const button = (card: HTMLElement, label: string) =>
    [...card.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent!.trim() === label)!;

  async function type(id: string, value: string): Promise<void> {
    const field = input(id);
    field.value = value;
    field.dispatchEvent(new Event('input'));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  afterEach(() => http.verify());

  it('três cartões pelo GET: configurado ou não, o segredo vazio com a ajuda e o caminho do arquivo', async () => {
    await render();

    expect(cards()).toHaveLength(3);
    expect(cards()[0].textContent).toContain('configurado');
    expect(cards()[1].textContent).toContain('não configurado');
    expect(cards()[2].querySelector('app-tag')!.textContent).toContain('configurado');
    expect(input('p-secret').value).toBe('');
    expect(cards()[0].textContent).toContain('Configurado. Deixe vazio para manter.');
    expect(cards()[1].textContent).not.toContain('Deixe vazio para manter');
    expect(input('g-user').value).toBe('ana@gmail.com');
    expect(cards()[0].querySelector('code.path')!.textContent).toBe('/d/pluggy.properties');
    expect(cards()[1].querySelector('code.path')!.textContent).toBe('/d/email.properties');
  });

  it('o Pluggy com credencial do ambiente diz "pelas variáveis de ambiente"', async () => {
    await render({ ...PLUGGY, fromEnvironment: true });

    expect(cards()[0].textContent).toContain('pelas variáveis de ambiente');
  });

  it('Gravar manda o segredo só quando digitado; vazio vai como null (mantém)', async () => {
    await render();
    await type('p-item', 'item-2');

    button(cards()[0], 'Gravar').click();
    let req = http.expectOne({ method: 'PUT', url: '/api/connections/settings' });
    expect(req.request.body).toEqual({ clientId: null, clientSecret: null, itemId: 'item-2', since: null });
    req.flush({ ...PLUGGY, itemId: 'item-2' });
    await fixture.whenStable();
    fixture.detectChanges();

    await type('p-secret', 's3gredo');
    button(cards()[0], 'Gravar').click();
    req = http.expectOne({ method: 'PUT', url: '/api/connections/settings' });
    expect(req.request.body.clientSecret).toBe('s3gredo');
    req.flush(PLUGGY);
    await fixture.whenStable();
    fixture.detectChanges();
    expect(input('p-secret').value).toBe('');
  });

  it('o erro 400 aparece no cartão', async () => {
    await render();
    await type('g-since', 'ontem');

    button(cards()[1], 'Gravar').click();
    http
      .expectOne({ method: 'PUT', url: '/api/orders/settings' })
      .flush({ code: 'BAD_REQUEST', message: 'A data deve ser aaaa-mm-dd.' }, { status: 400, statusText: 'Bad Request' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(cards()[1].querySelector('.alert-error')!.textContent).toContain('A data deve ser aaaa-mm-dd.');
  });

  it('Testar fica desligado com mudança não gravada, com a dica; depois de gravar, testa e mostra a mensagem', async () => {
    await render();
    expect(button(cards()[2], 'Testar Ollama').disabled).toBe(false);

    await type('m-model', 'outro');
    expect(button(cards()[2], 'Testar Ollama').disabled).toBe(true);
    expect(button(cards()[2], 'Testar modelo').disabled).toBe(true);
    expect(cards()[2].textContent).toContain('Grave antes de testar');

    button(cards()[2], 'Gravar').click();
    http.expectOne({ method: 'PUT', url: '/api/orders/settings' }).flush({ ...ORDERS, model: 'outro' });
    await fixture.whenStable();
    fixture.detectChanges();

    button(cards()[2], 'Testar modelo').click();
    http
      .expectOne({ method: 'POST', url: '/api/orders/settings/test/modelo' })
      .flush({ ok: false, message: 'O modelo não foi baixado: ollama pull outro' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(cards()[2].querySelector('.test-result')!.textContent).toContain('ollama pull outro');
    expect(cards()[2].querySelector('.test-result')!.textContent).toContain('Modelo:');
    expect(cards()[2].querySelector('.alert-error')).not.toBeNull();
  });

  it('o teste do Pluggy chama o back e mostra o sucesso', async () => {
    await render();

    button(cards()[0], 'Testar').click();
    http
      .expectOne({ method: 'POST', url: '/api/connections/settings/test' })
      .flush({ ok: true, message: 'O Pluggy aceitou as credenciais.' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(cards()[0].querySelector('.alert-ok')!.textContent).toContain('aceitou');
  });

  it('Enter num campo sem mudança não grava, e com mudança grava uma vez', async () => {
    await render();
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectNone({ method: 'PUT', url: '/api/connections/settings' });

    await type('p-item', 'item-9');
    el.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne({ method: 'PUT', url: '/api/connections/settings' }).flush({ ...PLUGGY, itemId: 'item-9' });
  });

  it('gravar o Gmail não descarta o que foi digitado e não gravado no modelo', async () => {
    await render();
    await type('m-model', 'outro');
    await type('g-since', '2026-01-01');

    button(cards()[1], 'Gravar').click();
    http.expectOne({ method: 'PUT', url: '/api/orders/settings' }).flush({ ...ORDERS, since: '2026-01-01' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(input('m-model').value).toBe('outro');
    expect(button(cards()[2], 'Testar Ollama').disabled).toBe(true);
  });

  it('na demonstração: o aviso aparece e Gravar e Testar ficam desligados', async () => {
    await render(PLUGGY, ORDERS, true);
    await type('p-item', 'item-2');

    expect(el.querySelector('.demo-notice')!.textContent).toContain(DEMO_NOTICE);
    for (const b of el.querySelectorAll<HTMLButtonElement>('button')) {
      expect(b.disabled).toBe(true);
    }
  });
});
