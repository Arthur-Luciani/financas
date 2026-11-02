import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { vi } from 'vitest';

import { SystemPage } from './system-page';

/** A página Sistema (ADR-0027, item 2): Conexão com o banco, Configuração, Abrir no celular, Versão e Histórico, numa página só. */
describe('página Sistema', () => {
  let harness: RouterTestingHarness;
  let scrolled: Element[];

  beforeEach(async () => {
    scrolled = [];
    // o jsdom não rola: basta saber qual seção pediu para aparecer
    Element.prototype.scrollIntoView = vi.fn(function (this: Element) {
      scrolled.push(this);
    });
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'sistema', component: SystemPage }])],
    });
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => TestBed.inject(HttpTestingController).match(() => true));

  it('mostra as cinco seções, cada uma com a sua âncora e o seu título', async () => {
    const el = (await harness.navigateByUrl('/sistema'), harness.routeNativeElement!);

    expect(el.querySelector('h1')!.textContent).toContain('Sistema');
    const sections = [...el.querySelectorAll('section.system-section')];
    expect(sections.map((s) => s.id)).toEqual(['conexao', 'configuracao', 'celular', 'versao', 'historico']);
    expect(sections.map((s) => s.querySelector('h2')!.textContent!.trim())).toEqual([
      'Conexão com o banco',
      'Configuração',
      'Abrir no celular',
      'Versão',
      'Histórico',
    ]);
    expect(el.querySelector('#conexao app-connections-section')).not.toBeNull();
    expect(el.querySelector('#configuracao app-settings-section')).not.toBeNull();
    expect(el.querySelector('#celular app-phone-section')).not.toBeNull();
    expect(el.querySelector('#versao app-about-section')).not.toBeNull();
    expect(el.querySelector('#historico app-history-section')).not.toBeNull();
  });

  it('os atalhos do topo levam a cada seção', async () => {
    await harness.navigateByUrl('/sistema');
    const shortcuts = [...harness.routeNativeElement!.querySelectorAll('nav.shortcuts a')];

    expect(shortcuts.map((a) => a.textContent!.trim())).toEqual(['Conexão', 'Configuração', 'Celular', 'Versão', 'Histórico']);
    expect(shortcuts.map((a) => a.getAttribute('href'))).toEqual([
      '/sistema#conexao',
      '/sistema#configuracao',
      '/sistema#celular',
      '/sistema#versao',
      '/sistema#historico',
    ]);
  });

  it('chegando com o fragmento, rola até a seção', async () => {
    await harness.navigateByUrl('/sistema#versao');
    await harness.fixture.whenStable();

    expect(scrolled.map((s) => s.id)).toEqual(['versao']);
  });

  it('o atalho da seção em que já se está rola de novo até ela', async () => {
    await harness.navigateByUrl('/sistema#conexao');
    await harness.fixture.whenStable();
    scrolled = [];

    (harness.routeNativeElement!.querySelector('nav.shortcuts a[href="/sistema#conexao"]') as HTMLAnchorElement).click();
    await harness.fixture.whenStable();

    expect(scrolled.map((s) => s.id)).toEqual(['conexao']);
  });

  it('saindo de uma seção para /sistema, volta ao topo', async () => {
    const scrollTo = vi.spyOn(window, 'scrollTo').mockImplementation(() => undefined);
    await harness.navigateByUrl('/sistema#versao');
    await harness.fixture.whenStable();

    await harness.navigateByUrl('/sistema');
    await harness.fixture.whenStable();

    expect(scrollTo).toHaveBeenCalledWith({ top: 0 });
  });

  it('sem fragmento, fica no topo', async () => {
    await harness.navigateByUrl('/sistema');
    await harness.fixture.whenStable();

    expect(scrolled).toEqual([]);
  });
});
