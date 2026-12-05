import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { account } from '../api/testing';
import { CategoriesPage } from './categories-page';

const MERCADO = account({ id: 10, name: 'Mercado' });
const LAZER = account({ id: 12, name: 'Lazer', position: 2 });
const FUTEBOL = account({ id: 13, name: 'Futebol', parentId: 12 });
const VELHA = account({ id: 14, name: 'Velha', archived: true });
const TREE = {
  rows: [
    { account: MERCADO, rank: 0, siblings: 2 },
    { account: LAZER, rank: 1, siblings: 2 },
    { account: FUTEBOL, rank: 0, siblings: 1 },
    { account: VELHA, rank: -1, siblings: 0 },
  ],
  total: 4,
};

describe('CategoriesPage: nova categoria', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  async function settle(): Promise<void> {
    for (let i = 0; i < 3; i++) {
      for (const req of http.match((r) => r.method === 'GET')) {
        req.flush(req.request.url === '/api/accounts/tree' ? TREE : []);
      }
      await harness.fixture.whenStable();
      harness.detectChanges();
    }
  }

  async function open(): Promise<HTMLElement> {
    await harness.navigateByUrl('/categorias', CategoriesPage);
    await settle();
    return harness.routeNativeElement!;
  }

  const newButton = (el: HTMLElement) => el.querySelector<HTMLButtonElement>('.header-actions .btn')!;
  const dialog = (el: HTMLElement) => el.querySelector<HTMLElement>('[role="dialog"]');

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'categorias', component: CategoriesPage }])],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  it('o botão fica no cabeçalho, nas duas abas, e o do fim da lista não existe mais', async () => {
    const el = await open();
    expect(newButton(el).textContent).toContain('+ Nova categoria');
    expect(newButton(el).textContent).not.toContain('de receita');
    expect(el.querySelector('.card.list .add')).toBeNull();

    [...el.querySelectorAll<HTMLButtonElement>('app-segmented button')].find((b) => b.textContent!.includes('Receitas'))!.click();
    harness.detectChanges();
    expect(newButton(el).textContent).toContain('+ Nova categoria de receita');
  });

  it('abre o pop-up com o foco no nome', async () => {
    const el = await open();
    expect(dialog(el)).toBeNull();
    newButton(el).click();
    harness.detectChanges();
    await harness.fixture.whenStable();
    harness.detectChanges();
    expect(dialog(el)).not.toBeNull();
    expect(document.activeElement).toBe(dialog(el)!.querySelector('input'));
  });

  it('Esc e Cancelar fecham o pop-up', async () => {
    const el = await open();
    newButton(el).click();
    harness.detectChanges();
    dialog(el)!.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
    harness.detectChanges();
    expect(el.querySelector('app-dialog')).toBeNull();

    newButton(el).click();
    harness.detectChanges();
    dialog(el)!.querySelector<HTMLButtonElement>('.dialog-foot .link-btn')!.click();
    harness.detectChanges();
    expect(el.querySelector('app-dialog')).toBeNull();
  });

  it('cria a categoria e fecha o pop-up', async () => {
    const el = await open();
    newButton(el).click();
    harness.detectChanges();
    const input = dialog(el)!.querySelector('input')!;
    input.value = '  Pets ';
    dialog(el)!.querySelector('form')!.dispatchEvent(new Event('submit'));
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/accounts');
    expect(req.request.body).toEqual({ name: 'Pets', type: 'CATEGORY', klass: 'EXPENSE' });
    req.flush({ account: account({ id: 50, name: 'Pets' }), changeSetId: 1 });
    await settle();
    expect(el.querySelector('app-dialog')).toBeNull();
  });

  it('nome repetido: o erro aparece dentro do pop-up, que continua aberto', async () => {
    const el = await open();
    newButton(el).click();
    harness.detectChanges();
    dialog(el)!.querySelector('input')!.value = 'Mercado';
    dialog(el)!.querySelector('form')!.dispatchEvent(new Event('submit'));
    http
      .expectOne((r) => r.method === 'POST')
      .flush({ code: 'DUPLICATE', message: 'Já existe uma categoria com esse nome.' }, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();
    expect(dialog(el)!.querySelector('.alert-error')!.textContent).toContain('Já existe uma categoria');
    expect(el.querySelectorAll('.alert-error').length).toBe(1);
  });
});

describe('CategoriesPage: a página da árvore', () => {
  it('mostra as mães com as filhas, os atalhos e as arquivadas à parte; subir e descer pelo lugar entre as irmãs', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'categorias', component: CategoriesPage }])],
    });
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/categorias', CategoriesPage);
    for (let i = 0; i < 3; i++) {
      for (const req of http.match((r) => r.method === 'GET')) {
        req.flush(req.request.url === '/api/accounts/tree' ? TREE : []);
      }
      await harness.fixture.whenStable();
      harness.detectChanges();
    }
    const el = harness.routeNativeElement!;
    const names = [...el.querySelectorAll('.card.list .name')].map((n) => n.textContent!.trim());
    expect(names).toEqual(['Mercado', 'Lazer', 'Futebol', 'Velha']);
    expect([...el.querySelectorAll('.card.list .key')].map((k) => k.textContent!.trim())).toEqual(['1', '2']);
    const ups = [...el.querySelectorAll<HTMLButtonElement>('.item .icon-btn[title="Subir"]')].map((b) => b.disabled);
    const downs = [...el.querySelectorAll<HTMLButtonElement>('.item .icon-btn[title="Descer"]')].map((b) => b.disabled);
    expect(ups).toEqual([true, false, true]);
    expect(downs).toEqual([false, true, true]);
    expect(el.querySelector('.archived-name')!.textContent).toContain('Velha');
  });

  it('trocar de página pede a página nova ao servidor, com o deslocamento, e leva a página à URL', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'categorias', component: CategoriesPage }])],
    });
    const http = TestBed.inject(HttpTestingController);
    const harness = await RouterTestingHarness.create();
    await harness.navigateByUrl('/categorias', CategoriesPage);
    const muitas = { ...TREE, total: 120 };
    const responder = async () => {
      for (let i = 0; i < 3; i++) {
        for (const req of http.match((r) => r.method === 'GET')) {
          req.flush(req.request.url === '/api/accounts/tree' ? muitas : []);
        }
        await harness.fixture.whenStable();
        harness.detectChanges();
      }
    };
    await responder();
    const el = harness.routeNativeElement!;
    const dois = [...el.querySelectorAll<HTMLButtonElement>('app-pagination button')].find((b) => b.textContent!.trim() === '2')!;
    dois.click();
    await harness.fixture.whenStable();
    harness.detectChanges();
    await harness.fixture.whenStable();
    const pedido = http.expectOne((r) => r.url === '/api/accounts/tree');
    expect(pedido.request.params.get('offset')).toBe('50');
    expect(pedido.request.params.get('limit')).toBe('50');
    expect(TestBed.inject(Router).url).toContain('pagina=2');
    pedido.flush(muitas);
  });
});
