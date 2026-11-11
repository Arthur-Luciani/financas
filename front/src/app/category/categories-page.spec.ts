import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { account } from '../api/testing';
import { CategoriesPage } from './categories-page';

const ACCOUNTS = [account({ id: 10, name: 'Mercado' }), account({ id: 11, name: 'Salário', klass: 'INCOME' })];

describe('CategoriesPage: nova categoria', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  async function settle(): Promise<void> {
    for (let i = 0; i < 3; i++) {
      for (const req of http.match((r) => r.method === 'GET')) {
        req.flush(req.request.url === '/api/accounts' ? ACCOUNTS : []);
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
