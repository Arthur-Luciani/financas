import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { Category } from '../category/category-store';
import { TransactionDrawer, TransactionDrawerStore } from './transaction-drawer';
import { RulePreview, Transaction } from './transaction-api';
import { RuleSuggestion } from '../rule/rule-api';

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

function change(id: number): RulePreview['changes'][number] {
  return {
    transactionId: id,
    date: '2026-08-05',
    amount: -60,
    originalName: 'Pessoa Exemplo',
    nameBefore: 'Pessoa Exemplo',
    nameAfter: 'Futebol',
    categoryBefore: null,
    categoryAfter: 6,
    extraordinaryBefore: false,
    extraordinaryAfter: false,
    pendingAfter: false,
  };
}

/** A previa: muda esta e a de setembro; casa com uma manual de julho. */
const PREVIEW: RulePreview = {
  draftId: -1,
  changes: [change(1), change(2)],
  takenFrom: [],
  shadowedBy: [],
  manual: [{ transactionId: 9, date: '2026-07-05', amount: -60, name: 'Pessoa Exemplo', categoryId: 7, extraordinary: false }],
  matchCount: 3,
};

/**
 * A sidebar montada (componente e template), com o HTTP simulado: abre uma transacao,
 * cria uma regra pela tela e confere a chamada que sai.
 */
describe('sidebar de correção (tela)', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<TransactionDrawer>>;
  /** o que o backend sugere para a transacao aberta */
  let suggestions: RuleSuggestion[] = [];

  /** Responde o que a sidebar pede (categorias, historico, previa da regra). */
  function answerReads(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (req.request.method === 'POST' && url.endsWith('/rule/preview')) req.flush(PREVIEW);
      if (req.request.method !== 'GET') continue;
      if (url === '/api/categories') req.flush(CATEGORIES);
      else if (url === '/api/rules/suggestions') req.flush(suggestions);
      else if (url.endsWith('/history')) req.flush([]);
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
    suggestions = [];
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
      adopt: [],
      aboveRuleId: null,
    });
    req.flush({ changed: 2, batchId: 10 });
  });

  it('a prévia lista o que muda e deixa a manual passar a seguir a regra', async () => {
    button('Criar regra').click();
    await render();
    button('+ Valor').click();
    await render();
    el.querySelector<HTMLButtonElement>('app-category-picker .field')!.click();
    await render();
    [...el.querySelectorAll<HTMLButtonElement>('.pop .row')].find((r) => r.textContent?.includes('Hobbies'))!.click();
    await render();

    expect(el.querySelector('.rule-foot')?.textContent).toContain('confira a prévia');
    button('Ver o que muda').click();
    await render();
    expect(el.querySelectorAll('.pv-row').length).toBe(2);
    expect(el.querySelector('.pv-manual')?.textContent).toContain('Compras');

    el.querySelector<HTMLInputElement>('.pv-manual input')!.click();
    await render();
    expect(el.querySelector('.pv-title')?.textContent).toContain('Muda 3 transações');

    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/rule');
    expect(req.request.body.adopt).toEqual([9]);
    req.flush({ changed: 3, batchId: 11 });
  });

  it('aceitar a sugestão preenche a regra e adota as manuais', async () => {
    suggestions = [
      {
        signature: 'REPEATED:PESSOA EXEMPLO:6:60',
        kind: 'REPEATED',
        text: 'Você pôs 2 de R$ 60 para Pessoa Exemplo em Hobbies à mão. Criar a regra?',
        proposal: { byPayee: true, counterpartyOp: null, counterpartyText: null, amountMin: 60, amountMax: 60, title: 'Futebol', categoryId: 6 },
        adopt: [9],
        reach: 1,
      },
    ];
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open({ ...TX, id: 2 });
    await render();
    expect(el.querySelector('.suggestion')?.textContent).toContain('Criar a regra?');

    button('Criar regra').click();
    await render();
    expect(el.querySelector('.suggestion')).toBeNull();
    expect(el.querySelector<HTMLInputElement>('.name-input')!.value).toBe('Futebol');

    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/2/rule');
    expect([req.request.body.amountMin, req.request.body.categoryId, req.request.body.adopt]).toEqual([60, 6, [9]]);
    req.flush({ changed: 2, batchId: 12 });
  });
});
