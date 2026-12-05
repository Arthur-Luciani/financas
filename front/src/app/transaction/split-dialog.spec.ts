import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';

import { ACCOUNTS, MERCADO, account, counter, fact, transaction } from '../api/testing';
import { flushPayeeRequests } from '../shared/payee-options.testing';
import { SplitDialog } from './split-dialog';

const MAE = account({ id: 50, name: 'A receber', klass: 'ASSET', type: 'RECEIVABLE', category: false });
const ANA = account({ id: 51, name: 'Ana e Bruno', klass: 'ASSET', type: 'RECEIVABLE', category: false, parentId: 50 });

const PAYEES = [{ id: 9, name: 'Ana Souza', alias: null, count: 4 }];

/** O diálogo Dividir montado, com o HTTP simulado: o que o usuário digita e o racha que sai. */
describe('diálogo Dividir (tela)', () => {
  let http: HttpTestingController;
  let fixture: ReturnType<typeof TestBed.createComponent<SplitDialog>>;
  let el: HTMLElement;
  let saved: unknown = null;
  let closed = 0;

  async function render(): Promise<void> {
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      await new Promise((r) => setTimeout(r));
      flushPayeeRequests(http, PAYEES);
      for (const req of http.match(() => true)) {
        if (req.request.url === '/api/accounts') req.flush([...ACCOUNTS, MAE, ANA]);
      }
      await fixture.whenStable();
    }
    fixture.detectChanges();
  }

  function type(selector: string, value: string): void {
    const input = el.querySelector<HTMLInputElement>(selector)!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function save(): HTMLButtonElement {
    return [...el.querySelectorAll('button')].find((b) => b.textContent?.trim() === 'Dividir') as HTMLButtonElement;
  }

  async function mount(over = {}): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(SplitDialog);
    fixture.componentRef.setInput(
      'transaction',
      transaction({ pending: false, entries: [fact({ amount: -90 }), counter(MERCADO.id, 90)], ...over }),
    );
    fixture.componentInstance.saved.subscribe((s) => (saved = s));
    fixture.componentInstance.closed.subscribe(() => closed++);
    el = fixture.nativeElement;
    await render();
  }

  beforeEach(() => {
    saved = null;
    closed = 0;
  });

  it('abre com a categoria atual e uma linha vazia, sem poder dividir ainda', async () => {
    await mount();
    expect(el.querySelectorAll('.debtor').length).toBe(1);
    expect(el.querySelector('app-category-picker .field')!.textContent).toContain('Mercado');
    expect(save().disabled).toBe(true);
    expect(el.textContent).toContain('Diga quem deve');
  });

  it('90 em 3 partes, o casal paga junto: 30 seus e 60 a receber, com nome novo', async () => {
    await mount();
    type('input[aria-label="Quem deve"]', 'Zé e Maria');
    type('.debtor input[aria-label="Partes"]', '2');
    await render();
    expect(el.querySelector<HTMLInputElement>('input[aria-label="Valor a receber"]')!.value).toBe('60,00');
    expect(save().disabled).toBe(false);
    save().click();
    const req = http.expectOne('/api/transactions/1/split-bill');
    expect(req.request.body).toEqual({
      categoryId: MERCADO.id,
      mine: 30,
      debtors: [{ accountId: null, name: 'Zé e Maria', amount: 60, payeeIds: [] }],
    });
    req.flush({ transaction: transaction(), changeSetId: 7 });
    expect(saved).toMatchObject({ mine: 30, debt: 60 });
  });

  it('nome que bate com uma conta a receber existente manda o accountId', async () => {
    await mount();
    type('input[aria-label="Quem deve"]', 'ana e bruno');
    await render();
    save().click();
    const body = http.expectOne('/api/transactions/1/split-bill').request.body;
    expect(body.debtors[0]).toMatchObject({ accountId: 51, name: null, amount: 45 });
  });

  it('editar o valor fixa a linha e o resto fica com o usuário', async () => {
    await mount();
    type('input[aria-label="Quem deve"]', 'Zé');
    const value = el.querySelector<HTMLInputElement>('input[aria-label="Valor a receber"]')!;
    value.value = '50';
    value.dispatchEvent(new Event('change'));
    await render();
    save().click();
    const body = http.expectOne('/api/transactions/1/split-bill').request.body;
    expect(body).toMatchObject({ mine: 40, debtors: [{ amount: 50 }] });
  });

  it('valor à mão maior que o total mostra "sobra" e não deixa dividir', async () => {
    await mount();
    type('input[aria-label="Quem deve"]', 'Zé');
    const value = el.querySelector<HTMLInputElement>('input[aria-label="Valor a receber"]')!;
    value.value = '120';
    value.dispatchEvent(new Event('change'));
    await render();
    expect(el.querySelector('.gap')!.textContent).toContain('Sobra');
    expect(save().disabled).toBe(true);
  });

  it('o ponto decimal vale como decimal e o campo volta formatado', async () => {
    await mount();
    type('input[aria-label="Quem deve"]', 'Zé');
    const value = el.querySelector<HTMLInputElement>('input[aria-label="Valor a receber"]')!;
    value.value = '12.5';
    value.dispatchEvent(new Event('change'));
    await render();
    expect(value.value).toBe('12,50');
  });

  it('não deixa dividir com sua parte zero nem com dois devedores de mesmo nome', async () => {
    await mount();
    type('input[aria-label="Quem deve"]', 'Zé');
    const value = el.querySelector<HTMLInputElement>('input[aria-label="Valor a receber"]')!;
    value.value = '90';
    value.dispatchEvent(new Event('change'));
    await render();
    expect(el.textContent).toContain('maior que zero');
    expect(save().disabled).toBe(true);
    value.value = '10';
    value.dispatchEvent(new Event('change'));
    el.querySelector<HTMLButtonElement>('.add')!.click();
    await render();
    const second = el.querySelectorAll<HTMLInputElement>('input[aria-label="Quem deve"]')[1];
    second.value = 'zé';
    second.dispatchEvent(new Event('input'));
    await render();
    expect(el.textContent).toContain('mesmo nome');
    expect(save().disabled).toBe(true);
  });

  it('os favorecidos ligados à linha vão em payeeIds', async () => {
    await mount();
    type('input[aria-label="Quem deve"]', 'Ana');
    el.querySelector<HTMLButtonElement>('app-payee-picker .field')!.click();
    await render();
    [...el.querySelectorAll<HTMLButtonElement>('app-payee-picker .row')].find((r) => r.textContent!.includes('Ana Souza'))!.click();
    await render();
    expect(el.querySelector('.chip')!.textContent).toContain('Ana Souza');
    save().click();
    expect(http.expectOne('/api/transactions/1/split-bill').request.body.debtors[0].payeeIds).toEqual([9]);
  });

  it('Esc fecha sem gravar', async () => {
    await mount();
    document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape' }));
    expect(closed).toBe(1);
    http.expectNone('/api/transactions/1/split-bill');
  });
});
