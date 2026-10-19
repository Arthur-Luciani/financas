import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { ACCOUNTS, MERCADO, transaction } from '../api/testing';
import { Preview, PreviewChange, Resolution, RuleSuggestion } from '../api/types';
import { ToastStore } from '../shared/toast';
import { TransactionDrawer, TransactionDrawerStore } from './transaction-drawer';

const RESOLUTION: Resolution = {
  transactionId: 1,
  payeeId: null,
  payeeName: 'Pessoa Exemplo',
  name: 'Pessoa Exemplo',
  nameSource: 'REPORTED',
  nameRuleId: null,
  accountRuleId: null,
  extraordinaryRuleId: null,
  followedRuleId: null,
  groupKey: null,
  genericPayee: false,
};

function change(id: number): PreviewChange {
  return {
    transactionId: id,
    date: '2026-08-05',
    amount: -60,
    nameBefore: 'Pessoa Exemplo',
    nameAfter: 'Futebol',
    accountBefore: null,
    accountAfter: MERCADO.id,
    extraordinaryBefore: false,
    extraordinaryAfter: id === 2,
    pendingAfter: false,
  };
}

/** A prévia: muda esta e a de setembro; casa com uma manual de julho. */
const PREVIEW: Preview = {
  draftId: -1,
  changes: [change(1), change(2)],
  takenFrom: [],
  shadowedBy: [],
  manual: [{ transactionId: 9, date: '2026-07-05', amount: -60, name: 'Pessoa Exemplo', accountId: 11 }],
  matchCount: 3,
};

/**
 * A sidebar montada (componente e template), com o HTTP simulado: abre uma transação, cria uma
 * regra pela tela e confere a correção que sai.
 */
describe('sidebar de correção (tela)', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<TransactionDrawer>>;
  /** o que o back sugere para a transação aberta */
  let suggestions: RuleSuggestion[] = [];
  /** como o back resolve a transação aberta */
  let resolution: Resolution = RESOLUTION;

  /** Responde o que a sidebar pede (contas, transação, resolução, regras, histórico, prévia). */
  function answerReads(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (req.request.method === 'POST' && url.endsWith('/correction/preview')) req.flush(PREVIEW);
      if (req.request.method !== 'GET') continue;
      if (url === '/api/accounts') req.flush(ACCOUNTS);
      else if (/^\/api\/transactions\/\d+$/.test(url)) req.flush(transaction({ id: Number(url.split('/').at(-1)) }));
      else if (url.endsWith('/resolution')) req.flush(resolution);
      else if (url === '/api/rules') req.flush([]);
      else if (url === '/api/rules/suggestions') req.flush(suggestions);
      else if (url.endsWith('/history')) req.flush([]);
      else if (url.endsWith('/source-records')) req.flush([]);
    }
  }

  async function render(): Promise<void> {
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      answerReads();
      await fixture.whenStable();
    }
    fixture.detectChanges();
  }

  function button(text: string): HTMLButtonElement {
    const found = [...el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text));
    if (!found) throw new Error(`botão "${text}" não encontrado`);
    return found as HTMLButtonElement;
  }

  async function pickMercado(): Promise<void> {
    el.querySelector<HTMLButtonElement>('app-category-picker .field')!.click();
    await render();
    [...el.querySelectorAll<HTMLButtonElement>('.pop .row')].find((r) => r.textContent?.includes('Mercado'))!.click();
    await render();
  }

  beforeEach(async () => {
    suggestions = [];
    resolution = RESOLUTION;
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TransactionDrawer);
    el = fixture.nativeElement;
    TestBed.inject(TransactionDrawerStore).open(1);
    await render();
  });

  it('abre em "Só esta", sem nada para salvar', () => {
    expect(el.querySelector('.name-input')).not.toBeNull();
    expect(el.querySelector('.remember .label')?.textContent?.trim()).toBe('Lembrar');
    expect(button('Só esta').classList).toContain('on');
    expect(button('Sempre para Pessoa Exemplo')).toBeTruthy();
    expect(button('Nada mudou').disabled).toBe(true);
  });

  it('"Só esta" com categoria: a correção só desta', async () => {
    await pickMercado();
    const save = el.querySelector<HTMLButtonElement>('.actions .btn')!;
    expect(save.textContent?.trim()).toBe('Salvar');
    save.click();

    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(req.request.body).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id });
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 10 });
  });

  it('cria uma regra de valor com nome e categoria', async () => {
    button('Sempre para Pessoa Exemplo').click();
    await render();
    button('+ Valor').click();
    await render();

    const name = el.querySelector<HTMLInputElement>('.name-input')!;
    name.value = 'Futebol';
    name.dispatchEvent(new Event('input'));
    await pickMercado();

    expect([...el.querySelectorAll('.rule .kw')].map((k) => k.textContent?.trim())).toEqual(['QUANDO', 'ENTÃO']);
    expect(el.querySelector('.rule-foot')?.textContent).toContain('Muda também 1 já importada');
    const save = el.querySelector<HTMLButtonElement>('.actions .btn')!;
    expect(save.textContent?.trim()).toBe('Criar regra');
    expect(save.disabled).toBe(false);
    save.click();

    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(req.request.body).toEqual({
      scope: 'RULE',
      rule: {
        byPayee: true,
        counterpartyOp: null,
        counterpartyText: null,
        descriptionOp: null,
        descriptionText: null,
        channels: null,
        amountMin: 60,
        amountMax: 60,
        dayMin: null,
        dayMax: null,
        sameAccount: false,
        document: null,
      },
      accountId: MERCADO.id,
      title: 'Futebol',
      extraordinary: false,
      adopt: [],
      aboveRuleId: null,
    });
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 10 });
  });

  it('"Sempre para" sem condição dá nome ao favorecido', async () => {
    button('Sempre para Pessoa Exemplo').click();
    await render();
    const name = el.querySelector<HTMLInputElement>('.name-input')!;
    name.value = 'Futebol';
    name.dispatchEvent(new Event('input'));
    await render();

    const then = [...el.querySelectorAll('.then')].map((t) => t.textContent?.replace(/\s+/g, ''));
    expect(then[0]).toBe('Nome→Futebol');
    expect(el.textContent).not.toContain('Apelido');
    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();

    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(req.request.body).toEqual({ scope: 'PAYEE', title: 'Futebol', adopt: [], aboveRuleId: null });
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 10 });
    expect(TestBed.inject(ToastStore).message()?.text).toBe('Aprendi: as próximas de Pessoa Exemplo se chamam Futebol.');
  });

  it('"Sempre para" com o nome apagado tira o nome do favorecido e o aviso cita o informado', async () => {
    resolution = { ...RESOLUTION, transactionId: 2, payeeId: 7, payeeName: 'Padaria do Zé', name: 'Padaria do Zé', nameSource: 'NICKNAME' };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(2);
    await render();
    button('Sempre para Padaria do Zé').click();
    await render();
    const name = el.querySelector<HTMLInputElement>('.name-input')!;
    name.value = '';
    name.dispatchEvent(new Event('input'));
    await render();

    const then = [...el.querySelectorAll('.then')].map((t) => t.textContent?.replace(/\s+/g, ''));
    expect(then[0]).toBe('Nome→PessoaExemplo');
    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();

    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/2/correction');
    expect(req.request.body).toEqual({ scope: 'PAYEE', title: '', adopt: [], aboveRuleId: null });
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 13 });
    expect(TestBed.inject(ToastStore).message()?.text).toBe('Aprendi: as próximas de Padaria do Zé se chamam Pessoa Exemplo.');
  });

  it('"Sempre para" um favorecido genérico, sem condição: avisa antes e salva só esta, com o aviso de "só desta vez"', async () => {
    resolution = { ...RESOLUTION, transactionId: 3, genericPayee: true };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(3);
    await render();
    button('Sempre para Pessoa Exemplo').click();
    await render();
    expect(el.querySelector('.rule .hint')?.textContent).toContain('só para esta transação');
    await pickMercado();
    const save = el.querySelector<HTMLButtonElement>('.actions .btn')!;
    expect(save.textContent?.trim()).toBe('Salvar');
    save.click();

    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/3/correction');
    expect(req.request.body).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id });
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 14 });
    const message = TestBed.inject(ToastStore).message();
    expect(message?.text).toBe('Feito.');
    expect(message?.detail).toBe('Só desta vez: como é uma pessoa ou um nome genérico, na próxima eu pergunto de novo.');
  });

  it('a prévia lista o que muda e deixa a manual passar a seguir a regra', async () => {
    button('Sempre para Pessoa Exemplo').click();
    await render();
    button('+ Valor').click();
    await render();
    await pickMercado();

    expect(el.querySelector('.rule-foot')?.textContent).toContain('confira a prévia');
    button('Ver o que muda').click();
    await render();
    expect(el.querySelectorAll('.pv-row').length).toBe(2);
    expect(el.querySelectorAll('.pv-row')[1].textContent).toContain('passa a ser fora da rotina');
    expect(el.querySelector('.pv-manual')?.textContent).toContain('Lazer');

    el.querySelector<HTMLInputElement>('.pv-manual input')!.click();
    await render();
    expect(el.querySelector('.pv-title')?.textContent).toContain('Muda 3 transações');

    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(req.request.body.adopt).toEqual([9]);
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 11 });
  });

  it('aceitar a sugestão preenche a regra e adota as manuais', async () => {
    suggestions = [
      {
        signature: 'REPEATED:PESSOA EXEMPLO:10:60',
        kind: 'REPEATED',
        text: 'Você pôs 2 de R$ 60 para Pessoa Exemplo em Mercado à mão. Criar a regra?',
        command: { scope: 'AMOUNT', accountId: MERCADO.id, title: 'Futebol', adopt: [9] },
        reach: 1,
      },
    ];
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(2);
    await render();
    expect(el.querySelector('.suggestion')?.textContent).toContain('Criar a regra?');

    button('Criar regra').click();
    await render();
    expect(el.querySelector('.suggestion')).toBeNull();
    expect(el.querySelector<HTMLInputElement>('.name-input')!.value).toBe('Futebol');

    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/2/correction');
    expect([req.request.body.rule.amountMin, req.request.body.accountId, req.request.body.adopt]).toEqual([60, MERCADO.id, [9]]);
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 12 });
  });
});
