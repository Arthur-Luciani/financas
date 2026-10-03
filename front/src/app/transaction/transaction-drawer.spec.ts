import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { Category } from '../category/category-store';
import { TransactionDrawer, TransactionDrawerStore } from './transaction-drawer';
import { Transaction } from './transaction-api';

const CATEGORIES: Category[] = [
  { id: 6, parentId: null, name: 'Hobbies', position: 0, countsAsSpending: true, code: null, archived: false },
  { id: 7, parentId: null, name: 'Compras', position: 1, countsAsSpending: true, code: null, archived: false },
];

const TX: Transaction = {
  id: 1,
  date: '2026-08-05',
  purchaseDate: null,
  kind: 'PIX_SENT',
  description: 'PIX ENVIADO',
  counterparty: 'Pessoa Exemplo',
  amount: -60,
  categoryId: null,
  categorySource: null,
  extraordinary: false,
  counterpartyKey: 'PESSOA EXEMPLO',
  rememberByDefault: false,
  note: null,
  title: null,
  name: 'Pessoa Exemplo',
  payeeName: 'Pessoa Exemplo',
  originalName: 'Pessoa Exemplo',
  nameSource: 'ORIGINAL',
  payeeId: null,
  genericPayee: false,
  rawText: null,
  matchedRule: null,
  nameRuleId: null,
};

/**
 * A sidebar montada (componente e template), com o HTTP simulado: abre uma transacao,
 * cria uma regra pela tela e confere a chamada que sai.
 */
describe('sidebar de correção (tela)', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<TransactionDrawer>>;

  /** Responde o que a sidebar pede ao abrir (categorias, historico, alcance da regra). */
  function answerReads(): void {
    for (const req of http.match(() => true)) {
      if (req.request.method !== 'GET') continue;
      const url = req.request.url;
      if (url === '/api/categories') req.flush(CATEGORIES);
      else if (url.endsWith('/history')) req.flush([]);
      else if (url.endsWith('/rule-scope')) req.flush({ count: 2 });
    }
  }

  async function render(): Promise<void> {
    fixture.detectChanges();
    answerReads();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function button(text: string): HTMLButtonElement {
    const found = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text));
    if (!found) throw new Error(`botão "${text}" não encontrado`);
    return found as HTMLButtonElement;
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TransactionDrawer);
    el = fixture.nativeElement;
    TestBed.inject(TransactionDrawerStore).open(TX);
    await render();
  });

  it('abre em "Só esta", sem nada para salvar', () => {
    expect(el.querySelector('.name-input')).not.toBeNull();
    expect(button('Só esta').classList).toContain('on');
    expect(button('Nada mudou').disabled).toBe(true);
  });

  it('cria uma regra de valor com nome e categoria', async () => {
    button('Criar regra').click();
    await render();
    button('+ Valor').click();
    await render();

    const name = el.querySelector<HTMLInputElement>('.name-input')!;
    name.value = 'Futebol';
    name.dispatchEvent(new Event('input'));
    // categoria pela lista suspensa
    el.querySelector<HTMLButtonElement>('app-category-picker .field')!.click();
    await render();
    [...el.querySelectorAll<HTMLButtonElement>('.pop .row')].find((r) => r.textContent?.includes('Hobbies'))!.click();
    await render();

    expect(el.querySelector('.rule-foot')?.textContent).toContain('Muda 2 transações');
    const save = el.querySelector<HTMLButtonElement>('.actions .btn')!;
    expect(save.textContent?.trim()).toBe('Criar regra');
    expect(save.disabled).toBe(false);
    save.click();

    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/rule');
    expect(req.request.body).toEqual({
      byPayee: true,
      counterpartyOp: null,
      counterpartyText: null,
      descriptionOp: null,
      descriptionText: null,
      kinds: null,
      amountMin: 60,
      amountMax: 60,
      dayMin: null,
      dayMax: null,
      title: 'Futebol',
      categoryId: 6,
      extraordinary: false,
    });
    req.flush({ changed: 2, batchId: 10 });
  });
});
