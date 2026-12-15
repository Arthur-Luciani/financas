import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import {
  ACCOUNTS,
  A_CLASSIFICAR,
  CINEMA,
  FUTEBOL,
  LAZER,
  SALDO_INICIAL,
  MERCADO,
  counter,
  fact,
  transaction,
  outcome,
} from '../api/testing';
import { flushAccountRequests } from '../ledger/testing';
import { OrderResult, Resolution, ReviewGuess, Rule, RuleEntry, RuleSuggestion, Transaction } from '../api/types';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { ToastStore } from '../shared/toast';
import { TransactionDrawer } from './transaction-drawer';
import { SidePanels } from '../shared/side-panels';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { fakeViewport } from '../shared/viewport.testing';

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

const FUTEBOL_RULE: Rule = {
  id: 3,
  priority: 1,
  enabled: true,
  payeeId: 4,
  counterpartyOp: null,
  counterpartyText: null,
  descriptionOp: null,
  descriptionText: null,
  channels: null,
  direction: 'OUT',
  amountMin: 60,
  amountMax: 60,
  dayMin: null,
  dayMax: null,
  accountId: null,
  document: null,
  title: 'Futebol',
  counterAccountId: MERCADO.id,
  extraordinary: false,
  createdAt: null,
  updatedAt: null,
};

/**
 * A sidebar montada (componente e template), com o HTTP simulado: abre uma transação, corrige-a pela tela
 * e confere a correção que sai e a linha da regra, que abre o diálogo (ADR-0038).
 */
describe('sidebar de correção (tela)', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<TransactionDrawer>>;
  /** o que o back sugere para a transação aberta */
  let suggestions: RuleSuggestion[] = [];
  /** como o back resolve a transação aberta */
  let resolution: Resolution = RESOLUTION;
  /** as regras que o back devolve */
  let rules: Pick<RuleEntry, 'rule'>[] = [];
  /** o que muda na transação aberta */
  let opened: Partial<Transaction> = {};
  /** o resultado da busca do pedido no email (null = 404, nunca buscada) */
  let orderResult: OrderResult | null = null;
  /** os palpites de categoria da transação aberta (a folha do celular) */
  let guesses: ReviewGuess[] = [];
  /** o celular ou o computador */
  let viewport = fakeViewport();

  /** Responde o que a sidebar pede (contas, transação, resolução, regras, histórico). */
  function answerReads(): void {
    flushAccountRequests(http);
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (req.request.method !== 'GET') continue;
      if (url === '/api/accounts') req.flush(ACCOUNTS);
      else if (/^\/api\/transactions\/\d+$/.test(url)) req.flush(transaction({ id: Number(url.split('/').at(-1)), ...opened }));
      else if (url.endsWith('/resolution')) req.flush(resolution);
      else if (/^\/api\/rules\/\d+$/.test(url)) req.flush(rules.find((r) => r.rule.id === Number(url.split('/').at(-1))) ?? null);
      else if (url === '/api/rules/suggestions') req.flush(suggestions);
      else if (url.endsWith('/guesses')) req.flush(guesses);
      else if (url.endsWith('/history')) req.flush([]);
      else if (url.endsWith('/source-records')) req.flush([]);
      else if (/^\/api\/orders\/\d+$/.test(url)) {
        if (orderResult) req.flush(orderResult);
        else req.flush({ code: 'NOT_FOUND', message: 'sem busca' }, { status: 404, statusText: 'Not Found' });
      }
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
    rules = [];
    opened = {};
    orderResult = null;
    guesses = [];
    viewport = fakeViewport();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), viewport.provider],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TransactionDrawer);
    el = fixture.nativeElement;
    TestBed.inject(TransactionDrawerStore).open(1);
    await render();
  });

  it('abre sem nada para salvar, com a linha da regra no lugar do "Lembrar"', () => {
    expect(el.querySelector('.name-input')).not.toBeNull();
    expect(el.querySelector('.remember')).toBeNull();
    expect(el.textContent).not.toContain('Sempre para');
    expect(el.querySelector('.rule')).toBeNull();
    expect(button('Nada mudou').disabled).toBe(true);
  });

  it('salvar vale só para esta: a correção só desta', async () => {
    await pickMercado();
    const save = el.querySelector<HTMLButtonElement>('.actions .btn')!;
    expect(save.textContent?.trim()).toBe('Salvar');
    save.click();

    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(req.request.body).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id });
    // o aviso diz o que o back gravou (#476): o nome e a categoria, só desta vez
    req.flush({ transaction: transaction(), resolution: RESOLUTION, changeSetId: 10, outcome: outcome({ accountId: MERCADO.id }) });
    expect(TestBed.inject(ToastStore).message()?.text).toBe('Pessoa Exemplo → Mercado.');
    expect(TestBed.inject(ToastStore).message()?.detail).toBe('Só desta vez: na próxima eu pergunto de novo.');
  });

  it('nome, anotação e fora da rotina vão na mesma correção', async () => {
    const name = el.querySelector<HTMLInputElement>('.name-input')!;
    name.value = 'Futebol';
    name.dispatchEvent(new Event('input'));
    const note = el.querySelector<HTMLInputElement>('.note-input')!;
    note.value = 'aula';
    note.dispatchEvent(new Event('input'));
    await render();
    el.querySelector<HTMLButtonElement>('.actions .btn')!.click();

    const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction');
    expect(req.request.body).toEqual({ scope: 'ONLY_THIS', title: 'Futebol', note: 'aula' });
    req.flush({ transaction: transaction(), resolution: RESOLUTION, changeSetId: 11, outcome: outcome() });
  });

  describe('a linha "Regra"', () => {
    const dialog = () => TestBed.inject(RuleDialogStore);
    const row = () => el.querySelector('.rule-row')!;

    it('sem regra: diz que nenhuma decide e oferece "Criar regra…"', () => {
      expect(row().querySelector('.label')?.textContent?.trim()).toBe('Regra');
      expect(row().textContent).toContain('Nenhuma regra decide esta transação');
      expect(button('Criar regra…')).toBeTruthy();
    });

    it('"Criar regra…" abre o diálogo por cima, sem fechar o painel', async () => {
      button('Criar regra…').click();
      await render();
      expect(dialog().request()?.transactionId).toBe(1);
      expect(dialog().request()?.suggestion).toBeNull();
      expect(TestBed.inject(TransactionDrawerStore).transactionId()).toBe(1);
    });

    it('R abre o diálogo; com o foco num campo, não', async () => {
      el.querySelector<HTMLInputElement>('.name-input')!.dispatchEvent(new KeyboardEvent('keydown', { key: 'r', bubbles: true }));
      await render();
      expect(dialog().request()).toBeNull();

      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'r', bubbles: true }));
      await render();
      expect(dialog().request()?.transactionId).toBe(1);
    });

    it('com o diálogo aberto, Esc e as setas são dele: o painel não fecha nem troca', async () => {
      const drawer = TestBed.inject(TransactionDrawerStore);
      drawer.open(1, [1, 2]);
      await render();
      dialog().open(1);
      await render();
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true }));
      document.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true }));
      await render();
      expect(drawer.transactionId()).toBe(1);
    });

    it('fechar o diálogo devolve o foco ao painel', async () => {
      document.body.append(el);
      button('Criar regra…').click();
      await render();
      dialog().close();
      await render();
      expect(document.activeElement).toBe(el.querySelector('app-side-panel.drawer'));
      el.remove();
    });

    it('a regra só do favorecido diz "Todas de X"', async () => {
      rules = [{ rule: { ...FUTEBOL_RULE, amountMin: null, amountMax: null, direction: null } }];
      resolution = { ...RESOLUTION, transactionId: 2, followedRuleId: 3, payeeId: 4, name: 'Futebol', nameSource: 'RULE' };
      opened = { source: 'RULE', pending: false, entries: [fact(), counter(MERCADO.id)] };
      TestBed.inject(TransactionDrawerStore).close();
      await render();
      TestBed.inject(TransactionDrawerStore).open(2);
      await render();
      expect(row().textContent).toContain('Todas de Pessoa Exemplo');
    });

    it('o Esc que o diálogo já tratou não fecha o painel', async () => {
      const esc = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
      esc.preventDefault();
      document.dispatchEvent(esc);
      await render();
      expect(TestBed.inject(TransactionDrawerStore).transactionId()).toBe(1);
    });

    it('a regra seguida aparece em frase, com "Editar a regra…"', async () => {
      rules = [{ rule: FUTEBOL_RULE }];
      resolution = { ...RESOLUTION, transactionId: 2, followedRuleId: 3, payeeId: 4, name: 'Futebol', nameSource: 'RULE' };
      opened = { source: 'RULE', pending: false, entries: [fact(), counter(MERCADO.id)] };
      TestBed.inject(TransactionDrawerStore).close();
      await render();
      TestBed.inject(TransactionDrawerStore).open(2);
      await render();

      expect(row().textContent).toContain('R$ 60,00');
      expect(row().textContent).not.toContain('Qualquer transação');
      expect(button('Editar a regra…')).toBeTruthy();
      button('Editar a regra…').click();
      await render();
      expect(dialog().request()?.transactionId).toBe(2);
    });

    it('depois de salvar a regra no diálogo, o painel recarrega a transação e avisa as listas', async () => {
      const drawer = TestBed.inject(TransactionDrawerStore);
      const before = drawer.saved();
      dialog().open(1);
      await render();
      dialog().saved.update((n) => n + 1);
      dialog().close();
      await render();
      expect(drawer.saved()).toBe(before + 1);
      expect(drawer.transactionId()).toBe(1);
      expect(el.querySelector('.name-input')).not.toBeNull();
    });

    it('com alteração não salva, pergunta antes: continuar editando fica, descartar abre', async () => {
      const name = el.querySelector<HTMLInputElement>('.name-input')!;
      name.value = 'Outro nome';
      name.dispatchEvent(new Event('input'));
      await render();

      button('Criar regra…').click();
      await render();
      expect(dialog().request()).toBeNull();
      expect(el.querySelector('.switch-note')?.textContent).toContain('alterações não salvas');

      button('Continuar editando').click();
      await render();
      expect(el.querySelector('.switch-note')).toBeNull();
      expect(el.querySelector<HTMLInputElement>('.name-input')!.value).toBe('Outro nome');

      button('Criar regra…').click();
      await render();
      button('Descartar').click();
      await render();
      expect(dialog().request()?.transactionId).toBe(1);
      expect(el.querySelector<HTMLInputElement>('.name-input')!.value).toBe('Pessoa Exemplo');
    });

    it('"Salvar e abrir a regra" salva a transação e abre o diálogo', async () => {
      await pickMercado();
      button('Criar regra…').click();
      await render();
      button('Salvar e abrir a regra').click();
      http
        .expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/1/correction')
        .flush({ transaction: transaction(), resolution: RESOLUTION, changeSetId: 30, outcome: outcome({ accountId: MERCADO.id }) });
      await render();
      expect(dialog().request()?.transactionId).toBe(1);
      expect(TestBed.inject(TransactionDrawerStore).transactionId()).toBe(1);
    });

    it('sem contraparte ou juntada, não há linha de regra', async () => {
      opened = { entries: [fact({ counterparty: null }), counter()] };
      TestBed.inject(TransactionDrawerStore).close();
      await render();
      TestBed.inject(TransactionDrawerStore).open(2);
      await render();
      expect(el.querySelector('.rule-row')).toBeNull();
    });
  });

  it('salvar numa que seguia uma regra avisa que ela deixa de segui-la', async () => {
    rules = [{ rule: FUTEBOL_RULE }];
    resolution = { ...RESOLUTION, transactionId: 2, followedRuleId: 3, payeeId: 4, name: 'Futebol', nameSource: 'RULE' };
    opened = { source: 'RULE', pending: false, entries: [fact(), counter(MERCADO.id)] };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(2);
    await render();
    expect(el.querySelector('.hint')).toBeNull();

    const note = el.querySelector<HTMLInputElement>('.note-input')!;
    note.value = 'aula';
    note.dispatchEvent(new Event('input'));
    await render();
    expect(el.querySelector('.hint')?.textContent).toContain('deixa de seguir a regra de');
  });

  it('a que ficou na categoria de antes de uma regra diz a que a regra dá hoje', async () => {
    resolution = { ...RESOLUTION, transactionId: 3, payeeId: 7, ruleAccountId: MERCADO.id };
    opened = { source: 'RULE', pending: false, entries: [fact(), counter(LAZER.id)] };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(3);
    await render();

    const stale = el.querySelector('.stale')?.textContent?.replace(/\s+/g, ' ');
    expect(stale).toContain('Esta ficou em Lazer');
    expect(stale).toContain('hoje a regra de Pessoa Exemplo leva para Mercado');
  });

  it('sem favorecido cadastrado, não há regra para comparar: sem aviso', async () => {
    resolution = { ...RESOLUTION, transactionId: 3 };
    opened = { source: 'RULE', pending: false, entries: [fact(), counter(LAZER.id)] };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(3);
    await render();

    expect(el.querySelector('.stale')).toBeNull();
  });

  it('a que está na conta que a regra dá hoje não tem aviso', async () => {
    resolution = { ...RESOLUTION, transactionId: 3, payeeId: 7, ruleAccountId: LAZER.id };
    opened = { source: 'RULE', pending: false, entries: [fact(), counter(LAZER.id)] };
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(3);
    await render();

    expect(el.querySelector('.stale')).toBeNull();
  });

  it('a sugestão "Criar regra" abre o diálogo com ela, sem tocar no rascunho', async () => {
    const suggestion = {
      signature: 'REPEATED:PESSOA EXEMPLO:10:60',
      kind: 'REPEATED',
      text: 'Você pôs 2 de R$ 60 para Pessoa Exemplo em Mercado à mão. Criar a regra?',
      command: { scope: 'RULE', accountId: MERCADO.id, title: 'Futebol', payeeOfTransaction: true, adopt: [9] },
    } as RuleSuggestion;
    suggestions = [suggestion];
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(2);
    await render();
    expect(el.querySelector('.suggestion')?.textContent).toContain('Criar a regra?');

    el.querySelector<HTMLButtonElement>('.suggestion .link-btn')!.click();
    await render();
    const dialog = TestBed.inject(RuleDialogStore);
    expect(dialog.request()?.transactionId).toBe(2);
    expect(dialog.request()?.suggestion).toEqual(suggestion);
    expect(button('Nada mudou').disabled).toBe(true);
  });

  it('a sugestão "pede regra" não aparece na sidebar', async () => {
    suggestions = [
      { signature: 'NEEDS_RULE:7:MIXED_CATEGORIES', kind: 'NEEDS_RULE', text: 'Feira: pede regra', command: { scope: 'RULE' } },
    ] as unknown as RuleSuggestion[];
    TestBed.inject(TransactionDrawerStore).close();
    await render();
    TestBed.inject(TransactionDrawerStore).open(2);
    await render();

    expect(el.querySelector('.suggestion')).toBeNull();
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
      const panel = el.querySelector('app-side-panel.drawer');
      expect(panel?.getAttribute('role')).toBe('complementary');
      expect(panel?.getAttribute('aria-modal')).toBeNull();
      expect(panel?.getAttribute('aria-label')).toBe('Corrigir transação');
      // o recuo do conteúdo vem do CSS (body:has(app-side-panel:not(.modal))), sem classe no body
      expect(panel?.classList).not.toContain('modal');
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

    it('com modificador ou com a lista de categorias aberta, as setas não trocam', async () => {
      await openList(1, [1, 2]);
      for (const mod of ['ctrlKey', 'altKey', 'metaKey', 'shiftKey']) {
        document.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowDown', bubbles: true, [mod]: true }));
      }
      await render();
      expect(store().transactionId()).toBe(1);

      key('/');
      await render();
      expect(el.querySelector('app-popover')).not.toBeNull();
      key('ArrowDown');
      await render();
      expect(store().transactionId()).toBe(1);
      key('Escape');
      await render();
      // o Esc fecha a lista antes do painel
      expect(el.querySelector('app-popover')).toBeNull();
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
      expect(el.querySelector('app-side-panel')).toBeNull();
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
          changeSetId: 20,
          outcome: outcome({ accountId: MERCADO.id }),
        });
      await render();
      expect(store().transactionId()).toBe(2);
    });

    it('um painel por vez: abrir outro painel (a atualização) fecha a transação, perguntando antes se há alteração (#476)', async () => {
      const panels = TestBed.inject(SidePanels);
      let other = false;
      const update = { hide: () => (other = false) };
      await openList(1, [1, 2]);
      const name = el.querySelector<HTMLInputElement>('.name-input')!;
      name.value = 'Outro nome';
      name.dispatchEvent(new Event('input'));
      await render();

      panels.open(update, () => (other = true));
      await render();
      expect(other).toBe(false);
      expect(store().transactionId()).toBe(1);
      expect(el.querySelector('.switch-note')?.textContent).toContain('alterações não salvas');

      button('Descartar').click();
      await render();
      expect(other).toBe(true);
      expect(store().transactionId()).toBeNull();
      expect(el.querySelector('app-side-panel')).toBeNull();

      // sem alteração, abre a transação de volta e a outra some
      store().open(2, [1, 2]);
      await render();
      expect(other).toBe(false);
      expect(store().transactionId()).toBe(2);
    });
  });

  describe('pedido no email (buscar de novo)', () => {
    async function reopen(result: OrderResult | null): Promise<void> {
      orderResult = result;
      const drawer = TestBed.inject(TransactionDrawerStore);
      drawer.close();
      await render();
      drawer.open(1);
      await render();
    }

    const result = (status: OrderResult['status'], over: Partial<OrderResult> = {}): OrderResult => ({
      status,
      name: null,
      searchedAt: '2026-09-30T10:00:00Z',
      configured: true,
      reason: null,
      ...over,
    });

    const orderRow = (): HTMLElement | null => el.querySelector('.order-row');

    it('sem email achado: mostra "não achado" e o botão Buscar de novo', async () => {
      await reopen(result('NOTHING'));

      expect(orderRow()!.textContent).toContain('Pedido no email: não achado');
      expect(button('Buscar de novo').disabled).toBe(false);
    });

    it('ambíguo: diz que mais de um pedido serve', async () => {
      await reopen(result('AMBIGUOUS'));

      expect(orderRow()!.textContent).toContain('mais de um pedido serve');
      expect(button('Buscar de novo')).toBeTruthy();
    });

    it('ainda não buscado: diz isso e o botão Buscar agora busca na hora', async () => {
      await reopen(result('NOT_SEARCHED', { searchedAt: null }));

      expect(orderRow()!.textContent).toContain('Pedido no email: ainda não buscado');
      button('Buscar agora').click();
      http.expectOne((r) => r.method === 'POST' && r.url === '/api/orders/1/search').flush(result('NOTHING'));
      await render();

      expect(orderRow()!.textContent).toContain('Pedido no email: não achado');
      expect(button('Buscar de novo')).toBeTruthy();
    });

    it('esperando a fonte: mostra o motivo e o botão Buscar agora', async () => {
      await reopen(result('WAITING', { searchedAt: null, reason: 'o Ollama não está no ar' }));

      expect(orderRow()!.textContent).toContain('Pedido no email: esperando (o Ollama não está no ar)');
      expect(button('Buscar agora').disabled).toBe(false);
    });

    it('não mostra o botão para "achou", para o que não é gasto nem sem o email configurado', async () => {
      for (const r of [
        result('FOUND', { name: 'Fone' }),
        null,
        result('NOTHING', { configured: false }),
        result('NOT_SEARCHED', { searchedAt: null, configured: false }),
      ]) {
        await reopen(r);
        expect(orderRow()).toBeNull();
      }
    });

    it('durante a busca o botão fica desabilitado com "Buscando…"; ao fim mostra o resultado novo', async () => {
      await reopen(result('NOTHING'));

      button('Buscar de novo').click();
      fixture.detectChanges();
      expect(button('Buscando…').disabled).toBe(true);
      const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/orders/1/search');
      req.flush(result('AMBIGUOUS'));
      await render();

      expect(orderRow()!.textContent).toContain('mais de um pedido serve');
      expect(button('Buscar de novo').disabled).toBe(false);
    });

    it('com o Gmail fora (503) mostra o motivo e deixa buscar de novo', async () => {
      await reopen(result('NOTHING'));

      button('Buscar de novo').click();
      http
        .expectOne((r) => r.method === 'POST' && r.url === '/api/orders/1/search')
        .flush({ code: 'SOURCE', message: 'a caixa não respondeu' }, { status: 503, statusText: 'Service Unavailable' });
      await render();

      expect(orderRow()!.querySelector('[role=alert]')!.textContent).toContain('a caixa não respondeu');
      expect(button('Buscar de novo').disabled).toBe(false);
    });
  });

  describe('dividir', () => {
    it('mostra "Dividir" numa saída com um fato', () => {
      expect(button('Dividir')).toBeDefined();
    });

    it('não mostra "Dividir" numa entrada', async () => {
      opened = { entries: [fact({ amount: 60 }), counter(A_CLASSIFICAR.id, -60)] };
      TestBed.inject(TransactionDrawerStore).open(2);
      await render();
      expect([...el.querySelectorAll('button')].some((b) => b.textContent?.trim() === 'Dividir')).toBe(false);
    });

    it('a dividida mostra as partes e "Editar divisão" no lugar do seletor', async () => {
      opened = {
        pending: false,
        entries: [fact({ amount: -90 }), counter(MERCADO.id, 60), counter(MERCADO.id, 30, { id: 102, accountId: LAZER.id })],
      };
      TestBed.inject(TransactionDrawerStore).open(3);
      await render();
      expect(el.querySelectorAll('.legs .leg').length).toBe(2);
      expect(el.querySelector('app-category-picker')).toBeNull();
      expect(button('Editar divisão')).toBeDefined();
      expect([...el.querySelectorAll('button')].some((b) => b.textContent?.trim() === 'Dividir')).toBe(false);
    });

    it('não mostra "Dividir" numa juntada nem num saldo de abertura', async () => {
      const dividir = (): boolean => [...el.querySelectorAll('button')].some((b) => b.textContent?.trim() === 'Dividir');
      opened = { entries: [fact({ amount: -60 }), fact({ id: 102, amount: 60 })] };
      TestBed.inject(TransactionDrawerStore).open(4);
      await render();
      expect(dividir()).toBe(false);
      opened = { entries: [fact({ amount: -60 }), counter(SALDO_INICIAL.id, 60)] };
      TestBed.inject(TransactionDrawerStore).open(5);
      await render();
      expect(dividir()).toBe(false);
    });

    it('gravar a divisão oferece Desfazer com a alteração', async () => {
      opened = { pending: false, entries: [fact({ amount: -90 }), counter(MERCADO.id, 90)] };
      TestBed.inject(TransactionDrawerStore).open(6);
      await render();
      button('Dividir').click();
      await render();
      const name = el.querySelector<HTMLInputElement>('app-split-dialog input[aria-label="Quem deve"]')!;
      name.value = 'Ana';
      name.dispatchEvent(new Event('input'));
      await render();
      [...el.querySelectorAll<HTMLButtonElement>('app-split-dialog button')].find((b) => b.textContent?.trim() === 'Dividir')!.click();
      http.expectOne('/api/transactions/6/split-bill').flush({ transaction: transaction({ id: 6 }), changeSetId: 9 });
      await render();
      const toast = TestBed.inject(ToastStore).message();
      expect(toast?.text).toBe('Dividida');
      expect(toast?.action?.label).toBe('Desfazer');
    });

    it('"Dividir" abre o diálogo', async () => {
      button('Dividir').click();
      await render();
      expect(el.querySelector('app-split-dialog')).not.toBeNull();
    });
  });

  describe('no celular, a folha que sobe (#627)', () => {
    const guess = (accountId: number, count = 1): ReviewGuess => ({ accountId, basis: 'PAYEE', count, total: count, examples: [] });

    /** Abre a transação no celular (os palpites só se pedem lá). */
    async function openOnPhone(id = 2): Promise<void> {
      viewport.phone.set(true);
      TestBed.inject(TransactionDrawerStore).close();
      await render();
      TestBed.inject(TransactionDrawerStore).open(id);
      await render();
    }

    // o voltar que o fechar pede (history.back) chega depois: espera, para não cair no teste seguinte
    afterEach(() => new Promise((done) => setTimeout(done, 20)));

    const guessLabels = (): string[] =>
      [...el.querySelectorAll('.where .guess:not(.other) .guess-label')].map((b) => b.textContent?.trim() ?? '');

    it('no computador, nem "Para onde foi?" nem palpite pedido: o painel de sempre, com as abas', () => {
      expect(el.querySelector('.where')).toBeNull();
      expect(el.querySelector('.tabs')).not.toBeNull();
      expect(el.querySelector('.drawer.sheet')).toBeNull();
      http.expectNone((r) => r.url.endsWith('/guesses'));
    });

    it('mostra os palpites na ordem da API, até 3, e "Outra categoria…"', async () => {
      guesses = [guess(LAZER.id, 3), guess(MERCADO.id, 2), guess(FUTEBOL.id), guess(CINEMA.id)];
      await openOnPhone();
      expect(el.querySelector('.drawer.sheet')).not.toBeNull();
      expect(el.querySelector('.where-title')?.textContent).toBe('Para onde foi?');
      expect(guessLabels()).toEqual(['Lazer', 'Mercado', 'Lazer › Futebol']);
      expect(el.querySelector('.where .guess .guess-reason')?.textContent).toBe('As 3 últimas deste favorecido foram Lazer.');
      expect(el.querySelector('.where .guess.other')?.textContent).toContain('Outra categoria…');
    });

    it('sem palpite, só "Outra categoria…"', async () => {
      await openOnPhone();
      expect(guessLabels()).toEqual([]);
      expect(el.querySelectorAll('.where .guess').length).toBe(1);
      expect(el.querySelector('.where .guess.other')).not.toBeNull();
    });

    it('as abas viram "Como veio do banco" e Histórico recolhidos, e o Salvar fica no pé ("Nada mudou")', async () => {
      await openOnPhone();
      expect(el.querySelector('.tabs')).toBeNull();
      expect([...el.querySelectorAll('details.fold summary')].map((x) => x.textContent?.trim())).toEqual([
        'Como veio do banco',
        'Histórico 0',
      ]);
      const save = el.querySelector<HTMLButtonElement>('.actions .save')!;
      expect(save.textContent?.trim()).toBe('Nada mudou');
      expect(save.disabled).toBe(true);
      const note = el.querySelector<HTMLInputElement>('.note-input')!;
      note.value = 'aula';
      note.dispatchEvent(new Event('input'));
      await render();
      expect(save.textContent?.trim()).toBe('Salvar');
      expect(save.disabled).toBe(false);
    });

    it('tocar num palpite salva na hora a categoria, com o aviso e o Desfazer', async () => {
      guesses = [guess(MERCADO.id, 2)];
      await openOnPhone();
      el.querySelector<HTMLButtonElement>('.where .guess')!.click();

      const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/2/correction');
      expect(req.request.body).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id });
      req.flush({ transaction: transaction(), resolution: RESOLUTION, changeSetId: 12, outcome: outcome({ accountId: MERCADO.id }) });
      await render();
      expect(TestBed.inject(ToastStore).message()?.text).toBe('Pessoa Exemplo → Mercado.');
      expect(TestBed.inject(ToastStore).message()?.action?.label).toBe('Desfazer');
      expect(TestBed.inject(TransactionDrawerStore).transactionId()).toBeNull();
    });

    it('"Outra categoria…" abre o seletor numa folha própria, e escolher salva', async () => {
      await openOnPhone();
      el.querySelector<HTMLButtonElement>('.where .guess.other')!.click();
      await render();
      const sheet = el.querySelector('app-dialog app-category-picker.sheet');
      expect(sheet).not.toBeNull();
      expect(el.querySelector('app-dialog h2')?.textContent).toBe('Outra categoria');
      [...sheet!.querySelectorAll<HTMLButtonElement>('.row')].find((r) => r.textContent?.includes('Mercado'))!.click();

      const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/2/correction');
      expect(req.request.body).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id });
      req.flush({ transaction: transaction(), resolution: RESOLUTION, changeSetId: 13, outcome: outcome({ accountId: MERCADO.id }) });
      await render();
      expect(el.querySelector('app-dialog')).toBeNull();
    });

    it('a sugestão de regra aparece quando a API devolve uma, e "Não sugerir" a tira', async () => {
      suggestions = [
        {
          signature: 'REPEATED:PESSOA EXEMPLO:10:60',
          kind: 'REPEATED',
          text: 'Você pôs 2 de R$ 60 para Pessoa Exemplo em Mercado à mão. Criar a regra?',
          command: { scope: 'RULE', accountId: MERCADO.id },
        } as RuleSuggestion,
      ];
      await openOnPhone();
      expect(el.querySelector('.suggestion')?.textContent).toContain('Criar a regra?');
      button('Não sugerir').click();
      http.expectOne((r) => r.method === 'POST' && r.url === '/api/rules/suggestions/dismiss').flush(null);
      await render();
      expect(el.querySelector('.suggestion')).toBeNull();
    });

    it('na que segue uma regra, o palpite só marca: o aviso da regra aparece e o Salvar decide', async () => {
      rules = [{ rule: FUTEBOL_RULE }];
      resolution = { ...RESOLUTION, transactionId: 2, followedRuleId: 3, payeeId: 4, name: 'Futebol', nameSource: 'RULE' };
      opened = { source: 'RULE', pending: false, entries: [fact(), counter(MERCADO.id)] };
      guesses = [guess(LAZER.id, 2)];
      await openOnPhone();
      el.querySelector<HTMLButtonElement>('.where .guess')!.click();
      http.expectNone((r) => r.method === 'POST');
      await render();
      expect(el.querySelector('.where .hint')?.textContent).toContain('deixa de seguir a regra de');
      expect(el.querySelector('.where .guess.current')?.textContent).toContain('Lazer');
      const save = el.querySelector<HTMLButtonElement>('.actions .save')!;
      expect(save.textContent?.trim()).toBe('Salvar');
      save.click();
      const req = http.expectOne((r) => r.method === 'POST' && r.url === '/api/transactions/2/correction');
      expect(req.request.body).toMatchObject({ scope: 'ONLY_THIS', accountId: LAZER.id });
      req.flush({ transaction: transaction(), resolution: RESOLUTION, changeSetId: 14, outcome: outcome({ accountId: LAZER.id }) });
    });

    it('com outra mudança por salvar, o palpite só marca a categoria', async () => {
      guesses = [guess(MERCADO.id)];
      await openOnPhone();
      const note = el.querySelector<HTMLInputElement>('.note-input')!;
      note.value = 'aul';
      note.dispatchEvent(new Event('input'));
      await render();
      el.querySelector<HTMLButtonElement>('.where .guess')!.click();
      http.expectNone((r) => r.method === 'POST');
      await render();
      expect(el.querySelector('.where .guess.current')).not.toBeNull();
      expect(TestBed.inject(TransactionDrawerStore).transactionId()).toBe(2);
    });

    it('o mesmo palpite da categoria de agora só fecha a folha', async () => {
      opened = { pending: false, entries: [fact(), counter(MERCADO.id)] };
      guesses = [guess(MERCADO.id)];
      await openOnPhone();
      el.querySelector<HTMLButtonElement>('.where .guess')!.click();
      http.expectNone((r) => r.method === 'POST');
      await render();
      expect(TestBed.inject(TransactionDrawerStore).transactionId()).toBeNull();
    });

    it('a dividida não pede palpite', async () => {
      opened = {
        pending: false,
        entries: [fact({ amount: -90 }), counter(MERCADO.id, 60), counter(MERCADO.id, 30, { id: 102, accountId: LAZER.id })],
      };
      viewport.phone.set(true);
      TestBed.inject(TransactionDrawerStore).close();
      await render();
      TestBed.inject(TransactionDrawerStore).open(3);
      fixture.detectChanges();
      await fixture.whenStable();
      flushAccountRequests(http);
      for (let i = 0; i < 3; i++) {
        http.expectNone((r) => r.url.endsWith('/guesses'));
        await render();
      }
      expect(el.querySelector('.where')).toBeNull();
    });

    it('o Esc na busca vazia da "Outra categoria…" fecha a folha da categoria, não a de baixo', async () => {
      await openOnPhone();
      el.querySelector<HTMLButtonElement>('.where .guess.other')!.click();
      await render();
      const search = el.querySelector<HTMLInputElement>('app-category-picker.sheet input')!;
      search.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true }));
      await render();
      expect(el.querySelector('app-dialog')).toBeNull();
      expect(TestBed.inject(TransactionDrawerStore).transactionId()).toBe(2);
    });

    it('"Criar regra…" abre o diálogo da regra e não grava regra pela folha', async () => {
      await openOnPhone();
      button('Criar regra…').click();
      await render();
      expect(TestBed.inject(RuleDialogStore).request()?.transactionId).toBe(2);
      http.expectNone((r) => r.method === 'POST');
    });
  });
});
