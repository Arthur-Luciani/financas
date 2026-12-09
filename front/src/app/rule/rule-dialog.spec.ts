import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { ACCOUNTS, MERCADO, counter, fact, outcome, transaction } from '../api/testing';
import { Preview, Resolution, Rule, RuleDraft, RuleEntry, RuleSuggestion } from '../api/types';
import { UndoService } from '../shared/undo';
import { ToastStore } from '../shared/toast';
import { RuleDialog, correctionOf, seedOf } from './rule-dialog';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { emptyForm } from '../shared/rule-form';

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

/** A resposta de salvar a regra da transação: a resolução e o que o back gravou (#476). */
const SAVED = {
  transaction: transaction(),
  resolution: RESOLUTION,
  outcome: outcome({ kind: 'RULE', accountId: MERCADO.id, payeeName: RESOLUTION.payeeName, along: 2 }),
};

const PREVIEW: Preview = {
  draftId: -1,
  changes: [
    {
      transactionId: 1,
      date: '2026-08-05',
      amount: -60,
      nameBefore: 'Pessoa Exemplo',
      nameAfter: 'Futebol',
      accountBefore: null,
      accountAfter: MERCADO.id,
      extraordinaryBefore: false,
      extraordinaryAfter: false,
      pendingAfter: false,
    },
    {
      transactionId: 2,
      date: '2026-08-12',
      amount: -60,
      nameBefore: 'Pessoa Exemplo',
      nameAfter: 'Futebol',
      accountBefore: null,
      accountAfter: MERCADO.id,
      extraordinaryBefore: false,
      extraordinaryAfter: false,
      pendingAfter: false,
    },
  ],
  classified: [],
  takenFrom: [],
  shadowedBy: [],
  manual: [],
  matchCount: 2,
};

const ORIGIN = { transaction: transaction(), resolution: RESOLUTION, rule: null };

describe('rule-dialog: a semente do card', () => {
  it('parte da transação: favorecido e sentido dela, sem valor e sem meio, e a categoria pedida', () => {
    const form = seedOf(ORIGIN, null, MERCADO.id);

    expect(form).toMatchObject({
      payeeOp: 'this',
      amountOp: 'none',
      channels: [],
      direction: 'OUT',
      counterAccountId: MERCADO.id,
      title: '',
    });
    expect(form.amountA).toBe('');
  });

  it('sem categoria pedida, usa a da transação', () => {
    const tx = transaction({ entries: [fact(), counter(MERCADO.id)] });

    expect(seedOf({ ...ORIGIN, transaction: tx }, null, null).counterAccountId).toBe(MERCADO.id);
  });

  it('com o favorecido cadastrado, a condição é o cadastro', () => {
    const form = seedOf({ ...ORIGIN, resolution: { ...RESOLUTION, payeeId: 7 } }, null, null);

    expect(form).toMatchObject({ payeeOp: 'payee', payeeId: 7, counterAccountId: null });
  });

  it('sem nome de contraparte, não há favorecido a oferecer', () => {
    const noName = transaction({ entries: [fact({ counterparty: null }), counter()] });

    expect(seedOf({ ...ORIGIN, transaction: noName }, null, null).payeeOp).toBe('any');
  });

  it('a sugestão traz a regra, o nome e a categoria dela', () => {
    const suggestion = {
      signature: 's',
      kind: 'REPEATED',
      text: 'Criar a regra?',
      command: {
        scope: 'RULE',
        accountId: MERCADO.id,
        title: 'Futebol',
        payeeOfTransaction: true,
        rule: { amountMin: 60, amountMax: 60, direction: 'OUT', channels: ['PIX'] },
      },
    } as unknown as RuleSuggestion;

    expect(seedOf(ORIGIN, suggestion, null)).toMatchObject({
      payeeOp: 'this',
      amountOp: 'eq',
      amountA: '60,00',
      direction: 'OUT',
      channels: ['PIX'],
      title: 'Futebol',
      counterAccountId: MERCADO.id,
    });
  });

  describe('a sugestão do favorecido (sem regra)', () => {
    const suggestion = {
      signature: 's',
      kind: 'PAYEE_DEFAULT',
      text: 'Sempre que for Pessoa Exemplo, Mercado?',
      command: { scope: 'PAYEE', accountId: MERCADO.id, title: 'Futebol', rule: null },
    } as unknown as RuleSuggestion;

    it('abre com o favorecido, o sentido e a categoria da sugestão, sem valor nem meio', () => {
      const form = seedOf(ORIGIN, suggestion, null);

      expect(form).toMatchObject({
        payeeOp: 'this',
        direction: 'OUT',
        amountOp: 'none',
        amountA: '',
        amountB: '',
        channels: [],
        title: 'Futebol',
        counterAccountId: MERCADO.id,
      });
    });

    it('com o favorecido cadastrado, a condição é o cadastro', () => {
      const form = seedOf({ ...ORIGIN, resolution: { ...RESOLUTION, payeeId: 7 } }, suggestion, null);

      expect(form).toMatchObject({ payeeOp: 'payee', payeeId: 7, amountOp: 'none', channels: [] });
    });
  });

  it('a regra que a transação já segue é o que se edita', () => {
    const followed = {
      id: 4,
      enabled: true,
      payeeId: 7,
      direction: 'OUT',
      title: 'Antiga',
      counterAccountId: MERCADO.id,
      extraordinary: false,
    } as Rule;
    const form = seedOf({ ...ORIGIN, rule: followed }, null, null);

    expect(form).toMatchObject({ payeeOp: 'payee', payeeId: 7, title: 'Antiga', counterAccountId: MERCADO.id });
  });
});

describe('rule-dialog: a correção', () => {
  it('manda só as condições na regra e o nome, a categoria e o fora da rotina à parte', () => {
    const correction = correctionOf({
      rule: {
        id: 3,
        enabled: true,
        title: 'Futebol',
        counterAccountId: MERCADO.id,
        extraordinary: true,
        payeeId: null,
        direction: 'OUT',
      } as RuleDraft,
      payeeOfTransaction: true,
      adopt: [9],
      aboveRuleId: 5,
    });

    expect(correction).toEqual({
      scope: 'RULE',
      rule: { id: null, enabled: null, title: null, counterAccountId: null, extraordinary: null, payeeId: null, direction: 'OUT' },
      payeeOfTransaction: true,
      accountId: MERCADO.id,
      title: 'Futebol',
      extraordinary: true,
      adopt: [9],
      aboveRuleId: 5,
    });
  });
});

describe('diálogo de regra (tela)', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<RuleDialog>>;
  let store: RuleDialogStore;
  let rulesAnswer: unknown[] = [];
  let resolutionAnswer: Resolution = RESOLUTION;
  let rulePreview: Preview = PREVIEW;

  function answerReads(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (req.request.method === 'POST' && url.endsWith('/correction/preview')) req.flush(PREVIEW);
      if (req.request.method === 'POST' && url === '/api/rules/preview') req.flush(rulePreview);
      if (req.request.method !== 'GET') continue;
      if (url === '/api/accounts') req.flush(ACCOUNTS);
      else if (/^\/api\/transactions\/\d+$/.test(url)) req.flush(transaction({ id: Number(url.split('/').at(-1)) }));
      else if (url.endsWith('/resolution')) req.flush(resolutionAnswer);
      else if (/^\/api\/rules\/\d+$/.test(url)) {
        const id = Number(url.split('/').at(-1));
        req.flush((rulesAnswer as { rule: { id: number } }[]).find((r) => r.rule.id === id) ?? null);
      } else if (url === '/api/payees/options') req.flush({ items: [], total: 0 });
    }
  }

  async function render(wait = 0): Promise<void> {
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      answerReads();
      await fixture.whenStable();
    }
    if (wait) {
      await new Promise((resolve) => setTimeout(resolve, wait));
      answerReads();
      await fixture.whenStable();
    }
    fixture.detectChanges();
  }

  const button = (text: string): HTMLButtonElement =>
    [...el.querySelectorAll('button')].find((b) => b.textContent?.trim().startsWith(text)) as HTMLButtonElement;
  const press = (key: string, init: KeyboardEventInit = {}): void => {
    (el.querySelector('.dialog') as HTMLElement).dispatchEvent(
      new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...init }),
    );
  };

  beforeEach(async () => {
    rulesAnswer = [];
    resolutionAnswer = RESOLUTION;
    rulePreview = PREVIEW;
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    http = TestBed.inject(HttpTestingController);
    store = TestBed.inject(RuleDialogStore);
    fixture = TestBed.createComponent(RuleDialog);
    el = fixture.nativeElement;
    await render();
  });

  it('no celular o diálogo ocupa a tela, com o ‹ e o card em alvos de toque', async () => {
    const query = Object.assign(new EventTarget(), { matches: true });
    window.matchMedia = (() => query) as unknown as typeof window.matchMedia;
    fixture.destroy();
    fixture = TestBed.createComponent(RuleDialog);
    el = fixture.nativeElement;
    store.open(1);
    await render();

    expect(el.querySelector('.dialog')?.classList).toContain('phone');
    expect(el.querySelector('.back')).not.toBeNull();
    expect(el.querySelector('.close')).toBeNull();
    expect(el.querySelector('app-rule-editor .editor')?.classList).toContain('touch');
    delete (window as { matchMedia?: unknown }).matchMedia;
  });

  it('fechado, não mostra nada', () => {
    expect(el.querySelector('.dialog')).toBeNull();
  });

  it('abre com a transação de origem, o que veio do banco e o card embutido', async () => {
    store.open(1);
    await render();

    expect(el.querySelector('.dialog')?.getAttribute('aria-modal')).toBe('true');
    expect(el.querySelector('#rule-dialog-title')?.textContent).toBe('Criar regra');
    expect(el.querySelector('.origin')?.textContent).toContain('Pessoa Exemplo');
    expect(el.querySelector('.bank')?.textContent).toContain('PIX ENVIADO');
    expect(el.querySelector('app-rule-editor')).not.toBeNull();
    // o card embutido não traz Salvar nem Cancelar: ficam no rodapé do diálogo
    expect(el.querySelectorAll('app-rule-editor .actions').length).toBe(0);
    expect(button('Criar regra').disabled).toBe(true);
  });

  it('editando a regra que a transação segue, o título é "Regra de <nome>"', async () => {
    resolutionAnswer = { ...RESOLUTION, followedRuleId: 4 };
    rulesAnswer = [{ rule: { id: 4, enabled: true, payeeId: null, direction: 'OUT', channels: [] }, lastMonth: null }];
    store.open(1);
    await render();

    expect(el.querySelector('#rule-dialog-title')?.textContent).toBe('Regra de Pessoa Exemplo');
    expect(button('Salvar regra')).toBeTruthy();
  });

  it('com nome ou categoria, Salvar grava uma correção só, com escopo de regra, e avisa', async () => {
    store.open(1, { accountId: MERCADO.id });
    await render(300);

    expect(button('Criar regra').disabled).toBe(false);
    expect(el.querySelector('.pv-title')?.textContent).toContain('Muda 2 transações');
    button('Criar regra').click();
    const post = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(post.request.body).toMatchObject({
      scope: 'RULE',
      accountId: MERCADO.id,
      payeeOfTransaction: true,
      rule: { id: null, payeeId: null, direction: 'OUT', channels: null },
    });
    expect(post.request.body.rule.amountMin ?? null).toBeNull();
    post.flush({ ...SAVED, changeSetId: 8 });
    await render();

    expect(store.request()).toBeNull();
    expect(store.saved()).toBe(1);
    expect(store.lastSaved).toEqual({ transactionId: 1, changeSetId: 8 });
    // o aviso diz o que o back gravou (#476), com o que a alteração mudou junto
    const toast = TestBed.inject(ToastStore).message();
    expect(toast?.text).toBe(`Aprendi: as próximas de ${RESOLUTION.payeeName} são Mercado.`);
    expect(toast?.detail).toBe('Mudei também 2 transações junto.');
    expect(toast?.action?.label).toBe('Desfazer');
  });

  it('aberto pela revisão, Salvar decide pela revisão (a transação e as que saem junto ficam revisadas)', async () => {
    store.open(1, { accountId: MERCADO.id, review: true });
    await render(300);

    button('Criar regra').click();
    const post = http.expectOne((r) => r.method === 'POST' && r.url === '/api/review/1');
    expect(post.request.body).toMatchObject({ scope: 'RULE', accountId: MERCADO.id, payeeOfTransaction: true });
    post.flush({ ...SAVED, changeSetId: 8, leftTheQueue: [2] });
    await render();

    expect(store.request()).toBeNull();
    expect(store.lastSaved).toEqual({ transactionId: 1, changeSetId: 8 });
    expect(store.saved()).toBe(1);
  });

  it('aberto pela revisão, a regra que só dá nome (sem categoria) grava pela correção', async () => {
    store.open(1, { review: true });
    await render(300);
    const name = el.querySelector<HTMLInputElement>('input[aria-label="Nome"]')!;
    name.value = 'Mercado do mês';
    name.dispatchEvent(new Event('input'));
    await render(300);

    button('Criar regra').click();

    http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction').flush({ ...SAVED, changeSetId: 8 });
    await render();
    expect(store.saved()).toBe(1);
  });

  it('Esc fecha sem salvar e devolve o foco a quem abriu', async () => {
    const origin = document.createElement('button');
    document.body.appendChild(origin);
    store.open(1, { origin });
    await render();

    press('Escape');
    await render();

    expect(store.request()).toBeNull();
    expect(document.activeElement).toBe(origin);
    origin.remove();
  });

  it('Ctrl+Enter salva quando a regra está pronta', async () => {
    store.open(1, { accountId: MERCADO.id });
    await render(300);

    press('Enter', { ctrlKey: true });

    http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction').flush({ ...SAVED, changeSetId: 8 });
    await render();
    expect(store.saved()).toBe(1);
  });

  it('Esc e Ctrl+Enter valem também com o foco solto no documento', async () => {
    store.open(1, { accountId: MERCADO.id });
    await render(300);

    document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', ctrlKey: true, bubbles: true, cancelable: true }));

    http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction').flush({ ...SAVED, changeSetId: 8 });
    await render();
    store.open(1);
    await render();
    document.body.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }));
    expect(store.request()).toBeNull();
  });

  it('Ctrl+Enter não salva a regra incompleta', async () => {
    store.open(1);
    await render(300);

    press('Enter', { ctrlKey: true });

    http.expectNone((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(store.request()).not.toBeNull();
  });

  it('o back recusar mantém o diálogo aberto com a mensagem', async () => {
    store.open(1, { accountId: MERCADO.id });
    await render(300);

    button('Criar regra').click();
    http
      .expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction')
      .flush({ message: 'A categoria está arquivada.' }, { status: 400, statusText: 'Bad Request' });
    await render();

    expect(store.request()).not.toBeNull();
    expect(el.querySelector('.alert-error')?.textContent).toContain('A categoria está arquivada.');
    expect(button('Criar regra').disabled).toBe(false);
  });

  describe('sem transação (a página Regras, o painel do favorecido)', () => {
    const ENTRY = {
      rule: {
        id: 4,
        priority: 1,
        enabled: true,
        payeeId: null,
        counterpartyOp: 'CONTAINS',
        counterpartyText: 'AURORA',
        direction: 'OUT',
        descriptionOp: null,
        descriptionText: null,
        channels: null,
        amountMin: null,
        amountMax: null,
        dayMin: null,
        dayMax: null,
        accountId: null,
        document: null,
        title: 'Aurora',
        counterAccountId: MERCADO.id,
        extraordinary: false,
        createdAt: '2026-10-01T15:00:00Z',
        updatedAt: '2026-10-05T15:00:00Z',
      },
      label: 'nome contém AURORA',
      followCount: 2,
      lastMonth: '2026-10',
    } as unknown as RuleEntry;

    it('uma regra existente abre no card autônomo, sem origem nem rodapé do diálogo', async () => {
      store.openRule({ entry: ENTRY });
      await render();

      expect(el.querySelector('#rule-dialog-title')?.textContent).toBe('Regra');
      expect(el.querySelector('.origin')).toBeNull();
      expect(el.querySelector('app-rule-editor')).not.toBeNull();
      expect(el.querySelectorAll('app-rule-editor .actions').length).toBe(1);
      expect([...el.querySelectorAll('button')].filter((b) => b.textContent?.trim() === 'Salvar regra').length).toBe(1);
    });

    it('uma regra nova abre com "Criar regra" e a semente que veio', async () => {
      store.openRule({ form: { ...emptyForm(), payeeOp: 'IS', payeeText: 'Feira' } });
      await render();

      expect(el.querySelector('#rule-dialog-title')?.textContent).toBe('Criar regra');
      expect(el.querySelector<HTMLInputElement>('app-rule-editor .cond input')?.value).toBe('Feira');
    });

    it('salvar grava pelo /api/rules, fecha, avisa e recarrega a lista de quem abriu, sem mexer no contador da transação', async () => {
      const reload = vi.fn();
      const offer = vi.spyOn(TestBed.inject(UndoService), 'offer');
      store.openRule({ entry: ENTRY, reload });
      await render();

      el.querySelector<HTMLButtonElement>('app-rule-editor .actions .btn')!.click();
      http
        .expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/4')
        .flush({
          rule: ENTRY.rule,
          changeSetId: 9,
          outcome: outcome({ kind: 'RULE', accountId: ENTRY.rule.counterAccountId, rule: ENTRY.rule }),
        });
      await render();

      expect(store.request()).toBeNull();
      expect(store.saved()).toBe(0);
      expect(reload).toHaveBeenCalledTimes(1);
      expect(offer).toHaveBeenCalledWith(expect.stringMatching(/^Aprendi: /), '', 9, expect.any(Function));
    });

    it('Esc fecha e devolve o foco à linha que abriu; Ctrl+Enter salva', async () => {
      const origin = document.createElement('button');
      document.body.appendChild(origin);
      store.openRule({ entry: ENTRY, origin });
      await render();
      press('Escape');
      await render();
      expect(store.request()).toBeNull();
      expect(document.activeElement).toBe(origin);
      origin.remove();

      store.openRule({ entry: ENTRY });
      await render();
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', ctrlKey: true, bubbles: true, cancelable: true }));
      http
        .expectOne((r) => r.method === 'PUT' && r.url === '/api/rules/4')
        .flush({
          rule: ENTRY.rule,
          changeSetId: 9,
          outcome: outcome({ kind: 'RULE', accountId: ENTRY.rule.counterAccountId, rule: ENTRY.rule }),
        });
      await render();
      expect(store.request()).toBeNull();
    });

    const classified = (id: number): Preview['changes'][number] => ({
      ...PREVIEW.changes[0],
      transactionId: id,
      accountBefore: 9,
      accountAfter: 2,
    });

    it('mostra desde quando a regra vale, com as duas datas', async () => {
      store.openRule({ entry: ENTRY });
      await render();
      expect(el.querySelector('.editor .stamp-full')?.textContent?.trim()).toBe('Desde 01/10/26 · mudou em 05/10/26.');
    });

    it('a prévia conta à parte as já classificadas que mudariam e ficam (ADR-0033, item 3)', async () => {
      rulePreview = { ...PREVIEW, changes: [], classified: [classified(5), classified(6)] };
      store.openRule({ entry: ENTRY });
      await render(300);

      const text = el.querySelector('.preview')?.textContent?.replace(/\s+/g, ' ');
      expect(text).toContain('Nada muda agora');
      expect(text).toContain('2 já classificadas mudariam e ficam como estão (para aplicar também, edite a regra pela transação).');
    });

    it('a prévia de uma regra que não pega nada diz isso', async () => {
      rulePreview = { ...PREVIEW, changes: [], matchCount: 0 };
      store.openRule({ entry: { ...ENTRY, followCount: 0, lastMonth: null } });
      await render(300);

      expect(el.querySelector('.preview')?.textContent).toContain('Não pega nenhuma transação hoje');
    });

    it('a regra sem uso diz desde quando e, com "descrição é" que não pega nada, sugere "contém"', async () => {
      rulePreview = { ...PREVIEW, changes: [], matchCount: 0 };
      const rule = {
        ...ENTRY.rule,
        counterpartyOp: null,
        counterpartyText: null,
        descriptionOp: 'IS' as const,
        descriptionText: 'PIX ENVIADO',
      };
      store.openRule({ entry: { ...ENTRY, rule, followCount: 0, lastMonth: '2026-07' } });
      await render(300);

      expect(el.querySelector('.idle-note')?.textContent).toContain('desde jul/26');
      expect(el.querySelector('.preview')?.textContent).toContain('Experimente “contém”');
    });

    it('excluir diz que as já classificadas ficam onde estão e grava pelo /api/rules', async () => {
      store.openRule({ entry: ENTRY });
      await render();
      [...el.querySelectorAll<HTMLButtonElement>('app-rule-editor button')].find((b) => b.textContent?.includes('Excluir…'))!.click();
      http
        .expectOne((r) => r.method === 'POST' && r.url === '/api/rules/preview' && r.body.delete === true)
        .flush({ ...PREVIEW, changes: [], classified: [classified(5), classified(6), classified(7)] });
      await render();

      const text = el.querySelector('.delete-confirm')?.textContent?.replace(/\s+/g, ' ');
      expect(text).toContain('Excluir não muda nenhuma transação: as 3 já classificadas que mudariam ficam onde estão.');
      [...el.querySelectorAll<HTMLButtonElement>('app-rule-editor .delete-confirm button')]
        .find((b) => b.textContent?.trim() === 'Excluir')!
        .click();
      http.expectOne((r) => r.method === 'DELETE' && r.url === '/api/rules/4').flush({ changeSetId: 11 });
      await render();
      expect(store.request()).toBeNull();
    });

    it('Cancelar do card fecha sem gravar', async () => {
      store.openRule({ entry: ENTRY });
      await render();

      [...el.querySelectorAll<HTMLButtonElement>('app-rule-editor .actions .link-btn')]
        .find((b) => b.textContent!.includes('Cancelar'))!
        .click();
      await render();

      expect(store.request()).toBeNull();
      http.expectNone((r) => r.method !== 'GET' && r.url !== '/api/rules/preview');
    });
  });
});
