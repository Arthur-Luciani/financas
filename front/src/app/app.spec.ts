import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { Component } from '@angular/core';

import { App } from './app';
import { TransactionDrawerStore } from './shared/transaction-drawer-store';
import { UpdateStore } from './shared/update-store';

@Component({ template: '' })
class Blank {}

/** A casca: o menu com as Visões e os Cadastros, e a engrenagem do Sistema no rodapé (ADR-0027, item 2). */
describe('casca do app', () => {
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<App>>;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: '**', component: Blank }])],
    });
    fixture = TestBed.createComponent(App);
    el = fixture.nativeElement;
  });

  afterEach(() => TestBed.inject(HttpTestingController).match(() => true));

  function links(selector: string): string[] {
    return [...el.querySelectorAll(selector)].map((a) => a.textContent!.trim());
  }

  it('o menu tem as cinco Visões e o grupo Cadastros; "Ajustes" não existe mais', async () => {
    await TestBed.inject(Router).navigateByUrl('/mes');
    fixture.detectChanges();

    expect(links('nav.nav a.nav-item')).toEqual([
      'Início',
      'Mês',
      'Transações',
      'Recorrentes',
      'Tendências',
      'Categorias',
      'O que o Cofre aprendeu',
    ]);
    expect(links('nav.nav .nav-title')).toEqual(['Cadastros']);
    expect(el.textContent).not.toContain('Ajustes');
    expect(el.querySelector('nav.nav a[href="/conexoes"], nav.nav a[href="/sobre"]')).toBeNull();
  });

  it('mudar de tela fecha o painel da transação; só a query (paginar) não fecha', async () => {
    const router = TestBed.inject(Router);
    const drawer = TestBed.inject(TransactionDrawerStore);
    await router.navigateByUrl('/mes');
    fixture.detectChanges();
    drawer.open(7, [7, 8]);
    expect(drawer.transactionId()).toBe(7);

    await router.navigateByUrl('/mes?pagina=2');
    expect(drawer.transactionId()).toBe(7);

    await router.navigateByUrl('/categorias');
    expect(drawer.transactionId()).toBeNull();
  });

  it('mudar de tela fecha também o painel da atualização (#476)', async () => {
    const router = TestBed.inject(Router);
    const update = TestBed.inject(UpdateStore);
    await router.navigateByUrl('/mes');
    fixture.detectChanges();
    update.open();
    expect(update.panelOpen()).toBe(true);

    await router.navigateByUrl('/mes?pagina=2');
    expect(update.panelOpen()).toBe(true);

    await router.navigateByUrl('/categorias');
    expect(update.panelOpen()).toBe(false);
  });

  it('um painel por vez: abrir a atualização fecha o da transação (#476)', async () => {
    const router = TestBed.inject(Router);
    const drawer = TestBed.inject(TransactionDrawerStore);
    const update = TestBed.inject(UpdateStore);
    await router.navigateByUrl('/mes');
    fixture.detectChanges();
    drawer.open(7, [7, 8]);
    update.open();
    expect(drawer.transactionId()).toBeNull();
    expect(update.panelOpen()).toBe(true);
  });

  it('a engrenagem do Sistema fica no rodapé, fora do menu, e acende em qualquer seção', async () => {
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/mes');
    fixture.detectChanges();

    const gear = el.querySelector('.foot a.system') as HTMLAnchorElement;
    expect(gear).not.toBeNull();
    expect(gear.getAttribute('href')).toBe('/sistema');
    expect(gear.getAttribute('aria-label')).toBe('Sistema');
    expect(gear.querySelector('svg')).not.toBeNull();
    expect(gear.classList).not.toContain('active');

    await router.navigateByUrl('/sistema#versao');
    fixture.detectChanges();
    expect(gear.classList).toContain('active');
  });

  it('a faixa "Demonstração" e o título só aparecem com demo: true', async () => {
    document.title = 'Cofre';
    const http = TestBed.inject(HttpTestingController);
    await TestBed.inject(Router).navigateByUrl('/mes');
    fixture.detectChanges();
    http.match('/api/health').forEach((r) => r.flush({ status: 'ok', demo: true }));
    fixture.detectChanges();

    expect(el.querySelector('.demo-banner')?.textContent).toContain('Demonstração: dados fictícios');
    expect(el.querySelector('.lock-demo')).not.toBeNull();
    expect(document.title).toBe('Cofre · Demonstração');
  });

  it('no Cofre real não há faixa nem título diferente', async () => {
    document.title = 'Cofre';
    const http = TestBed.inject(HttpTestingController);
    await TestBed.inject(Router).navigateByUrl('/mes');
    fixture.detectChanges();
    http.match('/api/health').forEach((r) => r.flush({ status: 'ok', demo: false }));
    fixture.detectChanges();

    expect(el.querySelector('.demo-banner')).toBeNull();
    expect(el.querySelector('.lock-demo')).toBeNull();
    expect(document.title).toBe('Cofre');
  });

  describe('sem resposta do Cofre na primeira carga', () => {
    function failOverview(): void {
      const http = TestBed.inject(HttpTestingController);
      http.match((r) => r.url.startsWith('/api/overview')).forEach((r) => r.flush(null, { status: 0, statusText: 'Unknown Error' }));
    }

    it('mostra "Não consegui falar com o Cofre", e "Tentar de novo" recarrega a primeira carga', async () => {
      await TestBed.inject(Router).navigateByUrl('/mes');
      failOverview();
      fixture.detectChanges();

      expect(el.querySelector('.unreachable')!.textContent).toContain('Não consegui falar com o Cofre');
      expect(el.querySelector('aside.sidebar')).toBeNull();

      const http = TestBed.inject(HttpTestingController);
      const retry = [...el.querySelectorAll('.unreachable button')].find((b) =>
        b.textContent!.includes('Tentar de novo'),
      ) as HTMLButtonElement;
      retry.click();
      const again = http.match((r) => r.url.startsWith('/api/overview'));
      expect(again.length).toBe(1);
    });

    it('um 502 do tailscale serve (o jar parado) também', async () => {
      await TestBed.inject(Router).navigateByUrl('/mes');
      const http = TestBed.inject(HttpTestingController);
      http
        .match((r) => r.url.startsWith('/api/overview'))
        .forEach((r) => r.flush('Bad Gateway', { status: 502, statusText: 'Bad Gateway' }));
      fixture.detectChanges();

      expect(el.querySelector('.unreachable')).not.toBeNull();
    });
  });
});
