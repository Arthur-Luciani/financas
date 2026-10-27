import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { ACCOUNTS, LAZER, MERCADO, counter, fact, transaction } from '../api/testing';
import { Preview, PreviewChange, Resolution, RuleSuggestion, Transaction } from '../api/types';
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
  ruleAccountId: null,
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
  classified: [],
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
  /** o que a prévia devolve */
  let preview: Preview = PREVIEW;
  /** o que muda na transação aberta */
  let opened: Partial<Transaction> = {};

  /** Responde o que a sidebar pede (contas, transação, resolução, regras, histórico, prévia). */
  function answerReads(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (req.request.method === 'POST' && url.endsWith('/correction/preview')) req.flush(preview);
      if (req.request.method !== 'GET') continue;
      if (url === '/api/accounts') req.flush(ACCOUNTS);
      else if (/^\/api\/transactions\/\d+$/.test(url)) req.flush(transaction({ id: Number(url.split('/').at(-1)), ...opened }));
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
    preview = PREVIEW;
    opened = {};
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

  it('"Definir uma regra…" da revisão abre já em "Sempre para", pronta para a condição', async () => {
    const store = TestBed.inject(TransactionDrawerStore);
    store.close();
    await render();
    store.open(2, [], null, true);
    await render();

    expect(button('Sempre para Pessoa Exemplo').classList).toContain('on');
    expect(button('+ Valor')).toBeTruthy();
    // abrir em "Sempre para" não é uma mudança: nada a salvar até escolher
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
      payeeOfTransaction: true,
      rule: {
        id: null,
        enabled: null,
        title: null,
        counterAccountId: null,
        extraordinary: null,
        payeeId: null,
        counterpartyOp: null,
        counterpartyText: null,
        descriptionOp: null,
        descriptionText: null,
        channels: null,
        amountMin: 60,
        amountMax: 60,
        dayMin: null,
        dayMax: null,
        direction: 'OUT',
        accountId: null,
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

  it('a prévia lista à parte as já classificadas que mudariam, e só as marcadas mudam (ADR-0033, item 3)', async () => {
    const classified = (id: number): PreviewChange => ({ ...change(id), nameAfter: 'Pessoa Exemplo', accountBefore: LAZER.id });
    preview = { ...PREVIEW, manual: [], classified: [classified(5), classified(6)], matchCount: 4 };
    button('Sempre para Pessoa Exemplo').click();
    await render();
    button('+ Valor').click();
    await render();
    await pickMercado();

    expect(el.querySelector('.rule-foot')?.textContent).toContain('Muda também 1 já importada · 2 já classificadas ficam como estão');
    expect(el.querySelector('.rule-foot')?.textContent).toContain('confira a prévia');
    button('Ver o que muda').click();
    await render();
    const rows = () => [...el.querySelectorAll<HTMLLabelElement>('.pv-classified')];
    expect(rows().length).toBe(2);
    expect(rows()[0].textContent).toContain('Lazer → Mercado');
    expect(rows().every((r) => !r.querySelector('input')!.checked)).toBe(true);
    expect(el.querySelector('.pv-title')?.textContent).toContain('Muda 2 transações');

    button('Aplicar também a estas 2').click();
    await render();
    expect(rows().every((r) => r.querySelector('input')!.checked)).toBe(true);
    expect(el.querySelector('.pv-title')?.textContent).toContain('Muda 4 transações');
    expect(button('Desmarcar todas')).toBeTruthy();

    rows()[0].querySelector('input')!.click();
    await render();
    expect(el.querySelector('.pv-title')?.textContent).toContain('Muda 3 transações');

    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(req.request.body.adopt).toEqual([6]);
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 14 });
  });

  it('a já classificada marcada sai da escolha quando a nova prévia não a traz mais', async () => {
    const classified = (id: number): PreviewChange => ({ ...change(id), accountBefore: LAZER.id });
    preview = { ...PREVIEW, manual: [], classified: [classified(5), classified(6)] };
    button('Sempre para Pessoa Exemplo').click();
    await render();
    button('+ Valor').click();
    await render();
    await pickMercado();
    button('Ver o que muda').click();
    await render();
    button('Aplicar também a estas 2').click();
    await render();

    preview = { ...PREVIEW, manual: [], classified: [classified(6)] };
    button('← Voltar para a regra').click();
    await render();
    const name = el.querySelector<HTMLInputElement>('.name-input')!;
    name.value = 'Futebol';
    name.dispatchEvent(new Event('input'));
    await render();

    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();
    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(req.request.body.adopt).toEqual([6]);
    req.flush({ transaction: transaction(), resolution: RESOLUTION, batchId: 15 });
  });

  it('a que ficou na categoria de antes de uma regra diz a que a regra dá hoje', async () => {
    resolution = { ...RESOLUTION, transactionId: 3, payeeId: 7, ruleAccountId: MERCADO.id };
    opened = { source: 'RULE', pending: false, entries: [fact(), counter(LAZER.id)] };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(3);
    await render();

    expect(button('Sempre para Pessoa Exemplo').classList).toContain('on');
    const stale = el.querySelector('.stale')?.textContent?.replace(/\s+/g, ' ');
    expect(stale).toContain('Esta ficou em Lazer');
    expect(stale).toContain('hoje a regra de Pessoa Exemplo leva para Mercado');
    // o rascunho continua na dela
    expect([...el.querySelectorAll('.then')][1].textContent?.replace(/\s+/g, '')).toBe('Categoria→Lazer');
  });

  it('sem favorecido cadastrado, não há regra para comparar: sem aviso', async () => {
    resolution = { ...RESOLUTION, transactionId: 3 };
    opened = { source: 'RULE', pending: false, entries: [fact(), counter(LAZER.id)] };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(3);
    await render();

    expect(button('Sempre para Pessoa Exemplo').classList).toContain('on');
    expect(el.querySelector('.stale')).toBeNull();
  });

  it('a que está na conta que a regra dá hoje não tem aviso', async () => {
    resolution = { ...RESOLUTION, transactionId: 3, payeeId: 7, ruleAccountId: LAZER.id };
    opened = { source: 'RULE', pending: false, entries: [fact(), counter(LAZER.id)] };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(3);
    await render();

    expect(button('Sempre para Pessoa Exemplo').classList).toContain('on');
    expect(el.querySelector('.stale')).toBeNull();
  });

  it('aceitar a sugestão preenche a regra e adota as manuais', async () => {
    suggestions = [
      {
        signature: 'REPEATED:PESSOA EXEMPLO:10:60',
        kind: 'REPEATED',
        text: 'Você pôs 2 de R$ 60 para Pessoa Exemplo em Mercado à mão. Criar a regra?',
        command: {
          scope: 'RULE',
          accountId: MERCADO.id,
          title: 'Futebol',
          payeeOfTransaction: true,
          rule: {
            id: null,
            enabled: null,
            title: null,
            counterAccountId: null,
            extraordinary: null,
            payeeId: null,
            counterpartyOp: null,
            counterpartyText: null,
            descriptionOp: null,
            descriptionText: null,
            channels: null,
            amountMin: 60,
            amountMax: 60,
            dayMin: null,
            dayMax: null,
            direction: 'OUT',
            accountId: null,
            document: null,
          },
          adopt: [9],
        },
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
  describe('painel', () => {
    const store = () => TestBed.inject(TransactionDrawerStore);
    const position = () => el.querySelector('.position')?.textContent?.trim();
    const key = (k: string) => document.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true }));
    const step = (label: string) => el.querySelector<HTMLButtonElement>(`.step[aria-label="${label}"]`)!;

    async function openList(id: number, ids: number[]): Promise<void> {
      store().close();
      await render();
      store().open(id, ids);
      await render();
    }

    it('não tem véu e não é um diálogo modal', () => {
      expect(el.querySelector('.veil, .backdrop')).toBeNull();
      expect(el.querySelector('aside.drawer')?.getAttribute('role')).toBeNull();
      expect(el.querySelector('aside.drawer')?.getAttribute('aria-label')).toBe('Corrigir transação');
      expect(document.body.classList).toContain('painel-aberto');
    });

    it('↑ e ↓ trocam na ordem recebida e param nas pontas, com "n de m"', async () => {
      await openList(2, [1, 2, 3]);
      expect(position()).toBe('2 de 3');

      key('ArrowDown');
      await render();
      expect(store().transactionId()).toBe(3);
      expect(position()).toBe('3 de 3');
      expect(step('Próxima transação').disabled).toBe(true);

      key('ArrowDown');
      await render();
      expect(store().transactionId()).toBe(3);

      key('ArrowUp');
      key('ArrowUp');
      await render();
      expect(store().transactionId()).toBe(1);
      expect(step('Transação anterior').disabled).toBe(true);
      key('ArrowUp');
      await render();
      expect(store().transactionId()).toBe(1);
    });

    it('os botões ↑ ↓ do topo trocam também', async () => {
      await openList(1, [1, 2]);
      step('Próxima transação').click();
      await render();
      expect(store().transactionId()).toBe(2);
      step('Transação anterior').click();
      await render();
      expect(store().transactionId()).toBe(1);
    });

    it('as setas dentro de um campo de texto não trocam', async () => {
      await openList(1, [1, 2]);
      el.querySelector<HTMLInputElement>('.name-input')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
      await render();
      expect(store().transactionId()).toBe(1);
    });

    it('sem a lista, não há ↑ ↓ nem posição', async () => {
      expect(position()).toBeUndefined();
      expect(el.querySelector('.step')).toBeNull();
      key('ArrowDown');
      await render();
      expect(store().transactionId()).toBe(1);
    });

    it('Esc fecha, devolve o foco à linha e tira o espaço aberto na página', async () => {
      const row = document.createElement('button');
      document.body.append(row);
      row.focus();
      store().close();
      await render();
      store().open(1, [1, 2]);
      await render();

      key('Escape');
      await render();
      expect(store().transactionId()).toBeNull();
      expect(document.activeElement).toBe(row);
      expect(document.body.classList).not.toContain('painel-aberto');
      row.remove();
    });

    it('com alteração não salva, trocar pergunta antes; descartar vai, continuar editando fica', async () => {
      await openList(1, [1, 2]);
      const name = el.querySelector<HTMLInputElement>('.name-input')!;
      name.value = 'Outro nome';
      name.dispatchEvent(new Event('input'));
      await render();

      store().open(2, [1, 2]);
      await render();
      expect(store().transactionId()).toBe(1);
      expect(el.querySelector('.switch-note')?.textContent).toContain('alterações não salvas');
      expect(el.querySelector<HTMLInputElement>('.name-input')!.value).toBe('Outro nome');

      button('Continuar editando').click();
      await render();
      expect(el.querySelector('.switch-note')).toBeNull();
      expect(store().transactionId()).toBe(1);

      store().open(2, [1, 2]);
      await render();
      button('Descartar').click();
      await render();
      expect(store().transactionId()).toBe(2);
      expect(position()).toBe('2 de 2');
    });

    it('"Salvar e ir" salva e abre a que esperava', async () => {
      await openList(1, [1, 2]);
      const name = el.querySelector<HTMLInputElement>('.name-input')!;
      name.value = 'Outro nome';
      name.dispatchEvent(new Event('input'));
      await render();
      store().open(2, [1, 2]);
      await render();

      button('Salvar e ir').click();
      http
        .expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction')
        .flush({
          transaction: transaction(),
          resolution: RESOLUTION,
          batchId: 20,
        });
      await render();
      expect(store().transactionId()).toBe(2);
    });
  });
});
