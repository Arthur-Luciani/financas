import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { vi } from 'vitest';

import { Access } from '../api/types';
import { PhoneSection } from './phone-section';

/** A seção "Abrir no celular" do Sistema (I2): o QR do endereço do Tailscale, ou por que não há um. */
describe('seção Abrir no celular', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<PhoneSection>>;

  async function render(access: Access): Promise<void> {
    fixture.detectChanges();
    http.expectOne('/api/sistema/acesso').flush(access);
    await fixture.whenStable();
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(PhoneSection);
    el = fixture.nativeElement;
  });

  afterEach(() => http.verify());

  it('com o Tailscale: o QR do endereço, o endereço para copiar e como instalar', async () => {
    await render({ tailnetUrl: 'https://pc.tailnet.ts.net:7320' });

    const qr = el.querySelector('svg.qr');
    expect(qr).not.toBeNull();
    expect(qr!.getAttribute('aria-label')).toContain('https://pc.tailnet.ts.net:7320');
    expect(qr!.querySelector('path')!.getAttribute('d')).toMatch(/^M\d+ \d+h1v1h-1z/);
    expect(el.querySelector('.address')!.textContent).toContain('https://pc.tailnet.ts.net:7320');
    expect(el.textContent).toContain('Instalar app');
    expect(el.textContent).not.toContain('só neste PC');
  });

  it('copiar põe o endereço na área de transferência', async () => {
    const writeText = vi.fn().mockResolvedValue(undefined);
    Object.defineProperty(navigator, 'clipboard', { value: { writeText }, configurable: true });
    await render({ tailnetUrl: 'https://pc.tailnet.ts.net:7320' });

    (el.querySelector('button.copy') as HTMLButtonElement).click();

    expect(writeText).toHaveBeenCalledWith('https://pc.tailnet.ts.net:7320');
  });

  it('sem o Tailscale: explica que o Cofre abre só neste PC (o endereço por onde ele está aberto), sem QR', async () => {
    await render({ tailnetUrl: null });

    expect(el.querySelector('svg.qr')).toBeNull();
    expect(el.textContent).toContain('só neste PC');
    expect(el.textContent).toContain(location.origin);
  });

  it('a consulta falhou: diz isso, e não que falta o Tailscale', async () => {
    fixture.detectChanges();
    http.expectOne('/api/sistema/acesso').flush({ code: 'X', message: 'falhou' }, { status: 500, statusText: 'Erro' });
    await fixture.whenStable();
    fixture.detectChanges();

    expect(el.querySelector('svg.qr')).toBeNull();
    expect(el.textContent).not.toContain('só neste PC');
    expect(el.textContent).toContain('Não foi possível');
  });
});
