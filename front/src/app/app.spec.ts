import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { Component } from '@angular/core';

import { App } from './app';
import { TransactionDrawerStore } from './shared/transaction-drawer-store';
import { UpdateStore } from './shared/update-store';
import { OverviewStore } from './shared/overview-store';
import { ShellUpdateStore } from './shared/sw-update';
import { UpdateStatus } from './api/types';
import { fakeViewport } from './shared/viewport.testing';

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
      'Contas',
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

/** A casca do celular (#627): sem barra lateral; o topo com o seletor de mês e o olho, e as abas embaixo. */
describe('casca do app no celular', () => {
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<App>>;
  let viewport: ReturnType<typeof fakeViewport>;

  beforeEach(() => {
    viewport = fakeViewport(true);
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: '**', component: Blank }]), viewport.provider],
    });
    fixture = TestBed.createComponent(App);
    el = fixture.nativeElement;
  });

  afterEach(() => TestBed.inject(HttpTestingController).match(() => true));

  async function open(url: string): Promise<void> {
    await TestBed.inject(Router).navigateByUrl(url);
    fixture.detectChanges();
  }

  function setOverview(counts: number[]): void {
    TestBed.inject(OverviewStore).overview.set({
      months: [
        { period: '2026-09', coverage: 'COVERED' },
        { period: '2026-10', coverage: 'COVERED' },
      ],
      lastMonth: '2026-10',
      toReview: counts.map((count, i) => ({ period: `2026-0${i + 1}`, count, outflow: 10 })),
      stale: [],
      divergences: [],
    });
    fixture.detectChanges();
  }

  const tab = (label: string): HTMLAnchorElement =>
    [...el.querySelectorAll<HTMLAnchorElement>('app-tab-bar a.tab')].find((a) => a.textContent!.includes(label))!;

  it('mostra o topo e as abas Mês, Revisar e Explorar, sem a barra lateral', async () => {
    await open('/mes');

    expect(el.querySelector('aside.sidebar')).toBeNull();
    expect(el.querySelector('app-top-bar')).not.toBeNull();
    expect(el.querySelector('app-top-bar app-privacy-toggle')).not.toBeNull();
    expect([...el.querySelectorAll('app-tab-bar a.tab .label')].map((l) => l.textContent!.trim())).toEqual(['Mês', 'Revisar', 'Explorar']);
    expect(tab('Mês').getAttribute('href')).toBe('/mes');
    expect(tab('Revisar').getAttribute('href')).toBe('/revisar');
    expect(tab('Explorar').getAttribute('href')).toBe('/explorar');
    expect(el.querySelector('main.content router-outlet')).not.toBeNull();
    expect(el.classList).toContain('with-tabs');
  });

  it('a aba do lugar atual fica marcada', async () => {
    await open('/mes/2026-10');

    expect(tab('Mês').classList).toContain('on');
    expect(tab('Mês').getAttribute('aria-current')).toBe('page');
    expect(tab('Explorar').classList).not.toContain('on');
  });

  it('nas telas por mês, o topo tem o seletor de mês daquela tela; fora delas, não', async () => {
    setOverview([]);
    await open('/transacoes/2026-09');
    expect(el.querySelector('app-top-bar app-month-switcher a.on')?.getAttribute('href')).toBe('/transacoes/2026-09');

    // sem mês na URL, o último com dado
    await open('/mes');
    expect(el.querySelector('app-top-bar app-month-switcher a.on')?.getAttribute('href')).toBe('/mes/2026-10');

    await open('/categorias');
    expect(el.querySelector('app-top-bar app-month-switcher')).toBeNull();

    // Transações de um favorecido valem sem período; um id que não vale, não
    await open('/transacoes?favorecido=3');
    expect(el.querySelector('app-top-bar app-month-switcher')).toBeNull();
    expect(el.querySelector('.phone-shell')!.classList).not.toContain('top-months');
    await open('/transacoes?conta=abc');
    expect(el.querySelector('app-top-bar app-month-switcher')).not.toBeNull();
    expect(el.querySelector('.phone-shell')!.classList).toContain('top-months');

    // sem mês na URL, Tendências e Recorrentes escolhem o mês pela resposta: o seletor fica na tela
    await open('/tendencias');
    expect(el.querySelector('app-top-bar app-month-switcher')).toBeNull();
    await open('/tendencias/2026-09');
    expect(el.querySelector('app-top-bar app-month-switcher a.on')?.getAttribute('href')).toBe('/tendencias/2026-09');
    expect(el.querySelector('app-top-bar .prefix')?.textContent?.trim()).toBe('até');
  });

  it('o número do Revisar soma as pendências de todos os meses e some com zero', async () => {
    await open('/mes');
    setOverview([3, 4]);
    expect(tab('Revisar').querySelector('.count')?.textContent?.trim()).toBe('7');

    setOverview([]);
    expect(tab('Revisar').querySelector('.count')).toBeNull();
  });

  it('o ponto do Explorar aparece com a casca nova pronta ou com o Cofre novo disponível', async () => {
    await open('/mes');
    expect(tab('Explorar').querySelector('.dot')).toBeNull();

    TestBed.inject(ShellUpdateStore).ready.set(true);
    fixture.detectChanges();
    expect(tab('Explorar').querySelector('.dot')).not.toBeNull();

    TestBed.inject(ShellUpdateStore).ready.set(false);
    TestBed.inject(UpdateStore).status.set({ available: '9.9.9' } as UpdateStatus);
    fixture.detectChanges();
    expect(tab('Explorar').querySelector('.dot')?.getAttribute('aria-label')).toBe('versão nova disponível');
  });

  it('a Revisar continua em tela cheia, sem as abas', async () => {
    await open('/revisar');

    expect(el.querySelector('app-tab-bar')).toBeNull();
    expect(el.classList).not.toContain('with-tabs');
  });

  it('no computador, a barra lateral de sempre', async () => {
    viewport.phone.set(false);
    await open('/mes');

    expect(el.querySelector('aside.sidebar')).not.toBeNull();
    expect(el.querySelector('app-tab-bar')).toBeNull();
    expect(el.querySelector('app-top-bar')).toBeNull();
  });
});
