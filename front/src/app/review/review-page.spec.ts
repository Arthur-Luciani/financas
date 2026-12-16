import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { ACCOUNTS, CINEMA, FUTEBOL, LAZER, MERCADO, account, counter, fact, outcome, transaction } from '../api/testing';
import { flushAccountRequests } from '../ledger/testing';
import { Account, ReviewItem, ReviewMonth, ReviewedItem, RuleSuggestion } from '../api/types';
import { RuleDialogStore } from '../shared/rule-dialog-store';
import { fakeViewport } from '../shared/viewport.testing';
import { ReviewPage } from './review-page';

function item(id: number): ReviewItem {
  return {
    transaction: transaction({ id }),
    name: 'Pessoa Exemplo',
    nameSource: 'NICKNAME',
    payeeName: 'Pessoa Exemplo',
    statusPending: false,
    guesses: [],
  };
}

/** Uma revisada do mês: Mercado, sempre para Primor (decisão antiga). */
const REVIEWED: ReviewedItem = {
  transaction: transaction({ id: 30, date: '2026-08-02', pending: false, source: 'RULE', entries: [fact(), counter(MERCADO.id)] }),
  name: 'Compra do mês',
  nameSource: 'MANUAL',
  payeeName: 'Primor',
  how: 'PAYEE',
  along: null,
};

/**
 * A revisão montada (componente, template e o seletor dentro do cartão), com o HTTP simulado:
 * escolher a categoria é um gesto só, pela busca ou pela lista.
 */
describe('revisão (tela)', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<ReviewPage>>;
  let accounts: Account[];
  let month: ReviewMonth;
  /** o que o back sugere para a transação da vez */
  let suggestions: RuleSuggestion[] = [];
  let viewport = fakeViewport();
  /** o resumo do Mês (no celular, a cor das categorias): Mercado gasta mais que Lazer */
  const monthSummary = {
    spending: [
      { accountId: LAZER.id, totals: { total: 50, dayToDay: 50 }, parts: [] },
      { accountId: MERCADO.id, totals: { total: 300, dayToDay: 300 }, parts: [] },
    ],
  };

  /** Responde as leituras da tela (contas, fila, sugestões, visão geral). */
  function answerReads(): void {
    flushAccountRequests(http, accounts);
    for (const req of http.match((r) => r.method === 'GET')) {
      const url = req.request.url;
      if (url === '/api/accounts') req.flush(accounts);
      else if (url === '/api/review') req.flush(month);
      else if (url === '/api/overview') req.flush({ toReview: [] });
      else if (url === '/api/rules/suggestions') req.flush(suggestions);
      else if (url === '/api/month/2026-08') req.flush(monthSummary);
      else req.flush([]);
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

  function search(): HTMLInputElement {
    return el.querySelector<HTMLInputElement>('.current app-category-picker .search input')!;
  }

  async function type(text: string): Promise<void> {
    search().focus();
    search().value = text;
    search().dispatchEvent(new Event('input'));
    // a busca é do servidor e espera o digitar parar
    await new Promise((r) => setTimeout(r, 160));
    await render();
  }

  /** A lista suspensa da busca (só aberta com o foco ou com texto). */
  function listbox(): HTMLElement | null {
    return el.querySelector<HTMLElement>('.current app-category-picker .drop');
  }

  /** Uma linha da busca; abre a lista (o foco na busca) quando ela está fechada. */
  function row(text: string): HTMLButtonElement {
    if (!listbox()) {
      search().focus();
      fixture.detectChanges();
    }
    const found = [...el.querySelectorAll<HTMLButtonElement>('.current .row')].find((r) => r.textContent?.includes(text));
    if (!found) throw new Error(`linha "${text}" não encontrada`);
    return found;
  }

  function classified(): TestRequest {
    return http.expectOne((r) => r.method === 'POST' && r.url === '/api/review/1');
  }

  function key(k: string, target: EventTarget = el): void {
    target.dispatchEvent(new KeyboardEvent('keydown', { key: k, bubbles: true }));
  }

  beforeEach(async () => {
    accounts = ACCOUNTS;
    suggestions = [];
    month = { pending: [item(1), item(2)], reviewed: [REVIEWED] };
    viewport = fakeViewport();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), viewport.provider],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();
  });

  /** A 1 com palpite: Lazer › Futebol (2 das 3 do favorecido), Lazer › Cinema e Mercado (nome parecido). */
  async function withGuesses(): Promise<void> {
    month = {
      pending: [
        {
          ...item(1),
          guesses: [
            { accountId: FUTEBOL.id, basis: 'PAYEE', count: 2, total: 3, examples: [] },
            { accountId: CINEMA.id, basis: 'PAYEE', count: 1, total: 3, examples: [] },
            { accountId: MERCADO.id, basis: 'SIMILAR', count: 1, total: 1, examples: ['Primor'] },
          ],
        },
        item(2),
      ],
      reviewed: [],
    };
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();
  }

  it('a Revisão não mostra mais a linha "No CNPJ": o nome do favorecido já vem do back (ADR-0046)', () => {
    expect(el.querySelector('.registry-name')).toBeNull();
  });

  it('sem base, não há palpite: a busca é a escolha', () => {
    expect(el.querySelector('.guess')).toBeNull();
    expect(text(el.querySelector('.guesses .hint'))).toBe('Ainda não tenho palpite para este favorecido. Digite ou escolha na lista.');
  });

  it('o palpite em destaque, com o motivo, e as duas alternativas com 1 e 2', async () => {
    await withGuesses();

    expect(text(el.querySelector('.guess'))).toBe('Lazer › Futebol↵');
    expect(text(el.querySelector('.guess-why'))).toBe('2 das 3 deste favorecido foram Lazer › Futebol.');
    expect([...el.querySelectorAll('.guess-alt')].map(text)).toEqual(['Lazer › Cinema1', 'Mercado2']);
    expect(el.querySelector('.guesses .cat-square')).toBeNull();
    expect(el.querySelector('.guess-alt:last-child')?.getAttribute('title')).toBe(
      'Outro favorecido de nome parecido (Primor) está em Mercado.',
    );
  });

  it('um clique no palpite grava a subcategoria: um gesto', async () => {
    await withGuesses();
    el.querySelector<HTMLButtonElement>('.guess')!.click();

    expect(classified().request.body).toMatchObject({ accountId: FUTEBOL.id, scope: 'ONLY_THIS' });
  });

  it('↵ fora da busca escolhe o palpite', async () => {
    await withGuesses();
    key('Enter');

    expect(classified().request.body.accountId).toBe(FUTEBOL.id);
  });

  it('↵ grava a alternativa sob o mouse', async () => {
    await withGuesses();
    el.querySelector('.guess-alt')!.dispatchEvent(new MouseEvent('mouseenter'));
    await render();
    key('Enter');

    expect(classified().request.body).toMatchObject({ accountId: CINEMA.id, scope: 'ONLY_THIS' });
  });

  it('segurar ↵ ou 1 não decide (a repetição da tecla não conta)', async () => {
    await withGuesses();
    el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', repeat: true, bubbles: true }));
    el.dispatchEvent(new KeyboardEvent('keydown', { key: '1', repeat: true, bubbles: true }));
    await render();

    http.expectNone((r) => r.method === 'POST');
  });

  it('passar o mouse pelo palpite não apaga a categoria marcada na busca: o ↵ grava a marcada', async () => {
    await withGuesses();
    await type('cine');
    el.querySelector('.guess')!.dispatchEvent(new MouseEvent('mouseenter'));
    el.querySelector('.guess')!.dispatchEvent(new MouseEvent('mouseleave'));
    await render();
    el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', bubbles: true }));

    expect(classified().request.body.accountId).toBe(CINEMA.id);
  });

  it('1 e 2 escolhem as alternativas', async () => {
    await withGuesses();
    key('2');

    expect(classified().request.body).toMatchObject({ accountId: MERCADO.id, scope: 'ONLY_THIS' });
  });

  it('dentro da busca, ↵ escolhe o que a busca achou, não o palpite', async () => {
    await withGuesses();
    await type('cine');
    key('1', search());
    key('Enter', search());

    expect(classified().request.body.accountId).toBe(CINEMA.id);
  });

  it('a pendente não tem Lembrar nem a caixa "Ao escolher"', () => {
    expect(el.querySelector('.current .remember')).toBeNull();
    expect(el.querySelector('.current .effect')).toBeNull();
    expect(el.querySelector('.current')?.textContent).not.toContain('Lembrar a categoria');
    expect(el.querySelector('.current')?.textContent).not.toContain('Ao escolher');
  });

  it('a busca é um campo: a lista só abre ao focar ou ao digitar, sem a grade e sem os atalhos 1–9', async () => {
    expect(search().placeholder).toBe('Para onde foi? Digite: acad, saú, farm…');
    expect(listbox()).toBeNull();
    expect(el.querySelector('.chips')).toBeNull();

    search().focus();
    await render();
    expect(text(listbox()!.querySelector('.list-title'))).toBe('Categorias');
    expect([...listbox()!.querySelectorAll('.row .kbd')].map(text).filter(Boolean)).toEqual(['↵']);
    expect(search().getAttribute('aria-expanded')).toBe('true');
    expect(search().getAttribute('aria-activedescendant')).toBe(listbox()!.querySelector('[aria-selected="true"]')?.id);
    expect(listbox()!.querySelector('[role="listbox"] [role="option"][aria-selected="true"]')?.classList).toContain('active');

    search().blur();
    await render();
    expect(listbox()).toBeNull();

    await type('cine');
    expect(listbox()).not.toBeNull();
  });

  it('com palpite, a busca é para "Outra categoria"', async () => {
    await withGuesses();

    expect(search().placeholder).toBe('Outra categoria… digite qualquer letra');
  });

  it('o mousedown numa linha não tira o foco da busca (o clique escolhe a linha)', async () => {
    search().focus();
    await render();
    const down = new MouseEvent('mousedown', { bubbles: true, cancelable: true });
    row('Cinema').dispatchEvent(down);

    expect(down.defaultPrevented).toBe(true);
  });

  it('quando nada é achado, a lista diz e oferece criar', async () => {
    await type('Pets');

    expect(text(listbox()!.querySelector('.list-title'))).toBe('Nada encontrado');
  });

  it('digitar e ↵ escolhe a subcategoria achada pelo caminho: um gesto', async () => {
    await type('lazer fut');
    expect(row('Futebol').textContent).toContain('Lazer › ');
    key('Enter', search());

    expect(classified().request.body).toEqual({ scope: 'ONLY_THIS', accountId: FUTEBOL.id, extraordinary: false, title: undefined });
  });

  it('com a busca vazia, as subcategorias do grupo principal já estão abertas: um clique escolhe', () => {
    row('Cinema').click();

    expect(classified().request.body.accountId).toBe(CINEMA.id);
  });

  it('as setas andam pela lista e o ↵ escolhe a marcada', async () => {
    await type('e');
    // Mercado, Lazer, Futebol, Cinema… (todas têm "e"): desce duas
    key('ArrowDown', search());
    key('ArrowDown', search());
    fixture.detectChanges();
    expect(el.querySelector('.current .row.active')?.textContent).toContain('Futebol');
    key('Enter', search());

    expect(classified().request.body.accountId).toBe(FUTEBOL.id);
  });

  it('a tecla 1 fora da busca não escolhe nada', async () => {
    key('1');
    await render();

    http.expectNone((r) => r.method === 'POST');
  });

  it('/ põe o foco na busca', () => {
    key('/');

    expect(document.activeElement).toBe(search());
  });

  it('cria a subcategoria pela busca ("Lazer Natação" e ↵) e classifica com ela', async () => {
    await type('Lazer Natação');
    expect(el.querySelector('.current .row.active')?.textContent).toContain('Criar “Natação” em Lazer');
    key('Enter', search());

    const create = http.expectOne((r) => r.method === 'POST' && r.url === '/api/accounts');
    expect(create.request.body).toEqual({ name: 'Natação', type: 'CATEGORY', parentId: LAZER.id });
    const natacao = account({ id: 40, name: 'Natação', parentId: LAZER.id });
    accounts = [...ACCOUNTS, natacao];
    create.flush({ account: natacao, changeSetId: 7 });
    await render();

    expect(classified().request.body.accountId).toBe(natacao.id);
  });

  it('cria a categoria pela busca quando não acha nada', async () => {
    await type('Pets');
    row('Criar categoria “Pets”').click();

    const create = http.expectOne((r) => r.method === 'POST' && r.url === '/api/accounts');
    expect(create.request.body).toEqual({ name: 'Pets', type: 'CATEGORY', klass: 'EXPENSE' });
  });

  it('enquanto grava, o seletor não escolhe nem cria', async () => {
    row('Mercado').click();
    const pending = classified();
    await type('Pets');
    row('Criar categoria “Pets”').click();
    key('Enter', search());

    expect(row('Criar categoria “Pets”').disabled).toBe(true);
    http.expectNone((r) => r.method === 'POST' && r.url === '/api/accounts');
    pending.flush({
      transaction: transaction(),
      resolution: { name: 'Pessoa A' },
      leftTheQueue: [],
      changeSetId: 3,
      outcome: outcome({ accountId: MERCADO.id }),
    });
  });

  it('E vale fora da busca e vai na correção; o L na pendente não faz nada', async () => {
    key('e');
    key('l');
    await render();
    row('Mercado').click();

    expect(classified().request.body).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id, extraordinary: true, title: undefined });
  });

  it('o nome digitado vai como nome desta transação, só esta', async () => {
    const name = el.querySelector<HTMLInputElement>('input[aria-label="Nome desta transação"]')!;
    name.value = 'Pão de queijo';
    name.dispatchEvent(new Event('input'));
    await render();
    row('Mercado').click();

    expect(classified().request.body).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id, extraordinary: false, title: 'Pão de queijo' });
  });

  it('o favorecido aparece embaixo do nome quando o item tem favorecido, e some sem ele', async () => {
    expect(el.querySelector('.payee-line')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Favorecido Pessoa Exemplo');

    month = { pending: [{ ...item(1), payeeName: null }, item(2)], reviewed: [] };
    fixture.destroy();
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();

    expect(el.querySelector('.current .payee-line')).toBeNull();
  });

  async function renderWith(pending: ReviewItem[], reviewed: ReviewedItem[] = []): Promise<void> {
    month = { pending, reviewed };
    fixture.destroy();
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();
  }

  it('sem nome próprio, o campo de nome fica vazio e o favorecido aparece uma vez; o texto do banco não aparece', async () => {
    const input = el.querySelector<HTMLInputElement>('.name-input')!;
    expect(input.value).toBe('');
    expect(input.placeholder).toBe('Nome desta transação');
    expect(el.querySelectorAll('.current .payee-line').length).toBe(1);
    expect(el.querySelector('.current-info .muted')?.textContent).not.toContain('·  ·');
    expect(el.querySelector('.current-info .muted')?.textContent).not.toContain('Pessoa Exemplo');
  });

  it('com nome de regra ou nome à mão, o campo traz o nome e a linha do favorecido continua', async () => {
    await renderWith([{ ...item(1), name: 'Café da manhã', nameSource: 'RULE' }]);

    expect(el.querySelector<HTMLInputElement>('.name-input')!.value).toBe('Café da manhã');
    expect(el.querySelector('.current .payee-line')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Favorecido Pessoa Exemplo');
  });

  it('a revisada mostra o favorecido mesmo quando o nome próprio é igual a ele', async () => {
    const same: ReviewedItem = { ...REVIEWED, name: 'Primor', payeeName: 'Primor' };
    await renderWith([], [same]);
    block('Revisadas')[0].click();
    await render();

    expect(el.querySelector('.reviewed-card .current-payee')?.textContent).toContain('Primor');
    expect(el.querySelector('.reviewed-card .payee-line')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Favorecido Primor');
  });

  it('a revisada sem nome próprio mostra só o favorecido', async () => {
    const plain: ReviewedItem = { ...REVIEWED, name: 'Primor', nameSource: 'NICKNAME', payeeName: 'Primor' };
    await renderWith([], [plain]);
    block('Revisadas')[0].click();
    await render();

    expect(el.querySelector('.reviewed-card .current-payee')).toBeNull();
    expect(el.querySelectorAll('.reviewed-card .payee-line').length).toBe(1);
  });

  it('o nome se dá no título: T põe o foco nele, sem o botão "Dar um nome"', () => {
    expect(el.textContent).not.toContain('Dar um nome');
    key('t');

    expect(document.activeElement?.getAttribute('aria-label')).toBe('Nome desta transação');
  });

  it('sem sugestão, o link "Criar regra…" e o R abrem o diálogo a partir da transação', () => {
    const link = el.querySelector<HTMLButtonElement>('.toggles .create-rule')!;
    expect(text(link)).toBe('Criar regra… R');
    expect(el.querySelector('.suggestion')).toBeNull();
    const dialog = TestBed.inject(RuleDialogStore);

    link.click();
    expect(dialog.request()).toMatchObject({ transactionId: 1, suggestion: null, accountId: null, review: true });
    dialog.close();
    key('r');
    expect(dialog.request()).toMatchObject({ transactionId: 1, suggestion: null, accountId: null, review: true });
  });

  it('sem sugestão, o link abre com a categoria do primeiro palpite', async () => {
    await withGuesses();
    el.querySelector<HTMLButtonElement>('.toggles .create-rule')!.click();

    expect(TestBed.inject(RuleDialogStore).request()).toMatchObject({ suggestion: null, accountId: FUTEBOL.id, review: true });
  });

  it('"Criar regra" abre o diálogo com a sugestão e a categoria dela', async () => {
    const suggestion = {
      signature: 'sig',
      kind: 'REPEATED',
      text: 'Criar a regra?',
      command: { scope: 'RULE', accountId: MERCADO.id, title: 'Futebol', payeeOfTransaction: true, rule: { direction: 'OUT' } },
    } as unknown as RuleSuggestion;
    suggestions = [suggestion];
    fixture.destroy();
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();

    [...el.querySelectorAll<HTMLButtonElement>('.suggestion button')].find((b) => b.textContent?.includes('Criar regra'))!.click();

    expect(TestBed.inject(RuleDialogStore).request()).toMatchObject({ transactionId: 1, suggestion, accountId: MERCADO.id, review: true });
  });

  it('com sugestão, o cartão mostra "Criar regra" com R e não mostra o link', async () => {
    suggestions = [
      { signature: 's', kind: 'REPEATED', text: 'Café?', command: { scope: 'RULE', accountId: MERCADO.id } } as unknown as RuleSuggestion,
    ];
    fixture.destroy();
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();

    expect(text(el.querySelector('.suggestion .create-rule'))).toBe('Criar regra R');
    expect(el.querySelector('.toggles .create-rule')).toBeNull();
  });

  it('R abre o diálogo com a proposta do cartão, mesmo sem conta', async () => {
    const suggestion = {
      signature: 'NEEDS_RULE:7:MIXED_CATEGORIES',
      kind: 'NEEDS_RULE',
      text: 'Feira: 3 à mão em 2 categorias diferentes nos últimos 90 dias. Criar regra?',
      command: { scope: 'RULE', payeeOfTransaction: true, rule: { amountMin: 60, amountMax: 60 } },
    } as unknown as RuleSuggestion;
    suggestions = [suggestion];
    fixture.destroy();
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();

    key('r');

    expect(TestBed.inject(RuleDialogStore).request()).toMatchObject({ transactionId: 1, suggestion, accountId: null, review: true });
  });

  it('o cartão mostra o "pede regra" e "Criar regra" abre o diálogo com a proposta, sem conta', async () => {
    const suggestion = {
      signature: 'NEEDS_RULE:7:MIXED_CATEGORIES',
      kind: 'NEEDS_RULE',
      text: 'Feira: 3 à mão em 2 categorias diferentes nos últimos 90 dias. Criar regra?',
      command: { scope: 'RULE', payeeOfTransaction: true, rule: { amountMin: 60, amountMax: 60 } },
    } as unknown as RuleSuggestion;
    suggestions = [suggestion];
    fixture.destroy();
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();

    expect(el.querySelector('.suggestion')?.textContent).toContain('3 à mão em 2 categorias diferentes');
    [...el.querySelectorAll<HTMLButtonElement>('.suggestion button')].find((b) => b.textContent?.includes('Criar regra'))!.click();

    const request = TestBed.inject(RuleDialogStore).request();
    expect(request).toMatchObject({ transactionId: 1, suggestion, accountId: null, review: true });
    expect(request?.suggestion?.command.rule).toEqual({ amountMin: 60, amountMax: 60 });
  });

  it('salvar no diálogo recarrega a fila (a transação sai) e o Z desfaz a alteração da regra', async () => {
    const pendingRows = (): number => el.querySelectorAll('.month-block')[0].querySelectorAll('.row').length;
    expect(pendingRows()).toBe(2);
    const dialog = TestBed.inject(RuleDialogStore);
    dialog.lastSaved = { transactionId: 1, changeSetId: 8 };
    month = { pending: [item(2)], reviewed: [REVIEWED] };
    dialog.saved.update((n) => n + 1);
    fixture.detectChanges();
    const reload = http.match((r) => r.method === 'GET' && r.url === '/api/review');
    expect(reload.length).toBe(1);
    reload[0].flush(month);
    await render();

    expect(pendingRows()).toBe(1);
    // a regra do diálogo conta como revisada: o progresso não encolhe
    expect(el.querySelector('.progress-text')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('1 de 2 revisados');
    key('z');
    await render();

    http.expectOne((r) => r.method === 'POST' && r.url === '/api/history/8/undo').flush({ changeSetId: 9 });
  });

  it('com o diálogo aberto, os atalhos da fila não respondem', () => {
    key('r');
    key('e');

    expect(el.querySelector('.current .toggle.extra.on')).toBeNull();
    expect(TestBed.inject(RuleDialogStore).request()).not.toBeNull();
  });

  it('depois de decidir, a fila volta do back', async () => {
    row('Mercado').click();
    classified().flush({
      transaction: transaction(),
      resolution: { name: 'Pessoa A' },
      leftTheQueue: [],
      changeSetId: 3,
      outcome: outcome({ accountId: MERCADO.id }),
    });

    expect(http.match((r) => r.method === 'GET' && r.url === '/api/review').length).toBe(1);
  });

  /** As linhas de um bloco da lista do mês ("A revisar" ou "Revisadas"). */
  function block(title: string): HTMLButtonElement[] {
    const section = [...el.querySelectorAll('.month-block')].find((b) => b.querySelector('h2')?.textContent?.startsWith(title));
    return section ? [...section.querySelectorAll<HTMLButtonElement>('.row')] : [];
  }

  function text(node: Element | null): string {
    return node?.textContent?.replace(/\s+/g, ' ').trim() ?? '';
  }

  it('o mês vem em dois blocos, "A revisar" e "Revisadas", com o como de cada revisada', () => {
    expect([...el.querySelectorAll('.month-block h2')].map(text)).toEqual(['A revisar · 2', 'Revisadas · 1']);
    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
    expect(text(block('Revisadas')[0])).toContain('Compra do mês');
    expect(text(block('Revisadas')[0].querySelector('.reviewed-to'))).toBe('Mercado · sempre para Primor');
    expect(text(el.querySelector('.reviewed-hint'))).toBe('Clique numa revisada para mudar a decisão aqui mesmo.');
    expect(text(el.querySelector('.progress-text'))).toBe('1 de 3 revisados');
  });

  it('clicar numa pendente da lista leva a ela', async () => {
    block('A revisar')[1].click();
    await render();
    row('Mercado').click();

    expect(http.expectOne((r) => r.method === 'POST' && r.url === '/api/review/2')).toBeTruthy();
  });

  it('escolher leva à próxima pendente depois da atual, dando a volta', async () => {
    block('A revisar')[1].click();
    await render();
    key('l');
    await render();
    row('Mercado').click();
    http
      .expectOne((r) => r.url === '/api/review/2')
      .flush({
        transaction: transaction({ id: 2 }),
        resolution: { name: 'Pessoa B' },
        leftTheQueue: [],
        changeSetId: 3,
        outcome: outcome({ accountId: MERCADO.id }),
      });
    month = { pending: [item(1)], reviewed: [REVIEWED] };
    await render();

    expect(text(block('A revisar')[0])).toContain('Pessoa Exemplo');
    row('Mercado').click();
    expect(classified()).toBeTruthy();
  });

  it('"Pular" leva à próxima sem decidir', async () => {
    expect(text(el.querySelector('.skip'))).toBe('Pular S');
    el.querySelector<HTMLButtonElement>('.skip')!.click();
    await render();

    expect(block('A revisar')[1].getAttribute('aria-current')).toBe('true');
    http.expectNone((r) => r.method === 'POST');
  });

  it('S pula para a próxima', async () => {
    key('s');
    await render();

    expect(block('A revisar')[1].getAttribute('aria-current')).toBe('true');
    http.expectNone((r) => r.method === 'POST');
  });

  it('o aviso depois de decidir é o toast, com o Desfazer', async () => {
    row('Mercado').click();
    classified().flush({
      transaction: transaction(),
      resolution: { name: 'Pessoa A' },
      leftTheQueue: [],
      changeSetId: 3,
      outcome: outcome({ accountId: MERCADO.id }),
    });
    await render();
    const toast = el.querySelector('.feedback')!;

    // o mesmo aviso do painel da transação (#476): o nome e a categoria, só desta vez
    expect(text(toast.querySelector('.feedback-text strong'))).toBe('Pessoa A → Mercado.');
    expect(text(toast.querySelector('.feedback-detail'))).toBe('Só desta vez: na próxima eu pergunto de novo.');
    expect(toast.parentElement?.getAttribute('role')).toBe('status');
    [...toast.querySelectorAll<HTMLButtonElement>('button')].find((b) => b.textContent?.includes('Desfazer'))!.click();
    expect(http.expectOne((r) => r.url === '/api/history/3/undo')).toBeTruthy();
  });

  it('sem pendentes, "Tudo revisado" no lugar do cartão, com a lista ao lado', async () => {
    month = { pending: [], reviewed: [REVIEWED] };
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();

    expect(text(el.querySelector('.main app-empty-state .title'))).toBe('Tudo revisado.');
    expect(text(el.querySelector('aside .month-block .none'))).toBe('Nada a revisar ✓');
    expect(block('Revisadas').length).toBe(1);
  });

  /** A prévia do "Ao salvar" pedida para a revisada 30. */
  function editPreview(): TestRequest {
    return http.expectOne((r) => r.method === 'POST' && r.url === '/api/review/30/edit/preview');
  }

  function saveButton(): HTMLButtonElement {
    return el.querySelector<HTMLButtonElement>('.reviewed-card .save-edit')!;
  }

  async function openReviewed(): Promise<void> {
    block('Revisadas')[0].click();
    await render();
  }

  it('clicar numa revisada abre o cartão com a categoria atual, sem Lembrar e sem nada a salvar', async () => {
    await openReviewed();

    expect(text(el.querySelector('.reviewed-how app-tag'))).toBe('Revisada');
    expect(text(el.querySelector('.reviewed-how .decision'))).toBe('→ Mercado · sempre para Primor');
    expect([...el.querySelectorAll('.edit-to-box > *')].map(text)).toEqual(['Mercado', 'atual']);
    expect(search().placeholder).toBe('Trocar a categoria… digite qualquer letra');
    expect(text(el.querySelector('.reviewed-card .edit-hint'))).toBe('Mudar uma revisada pede Salvar: aqui não há próxima para seguir.');
    expect(el.querySelector('.reviewed-card')?.textContent).not.toContain('Corrigir na transação');
    expect(el.querySelector('.reviewed-card .remember')).toBeNull();
    expect(el.querySelector('.reviewed-card app-segmented')).toBeNull();
    expect(el.querySelector('.reviewed-card')?.textContent).not.toContain('Lembrar');
    expect(text(el.querySelector('.reviewed-card .effect-head'))).toBe('Mude a categoria para ver o que muda.');
    expect(saveButton().disabled).toBe(true);
    http.expectNone((r) => r.method === 'POST');
  });

  it('escolher outra categoria na revisada não grava: o "Ao salvar" vem da prévia, e Salvar grava', async () => {
    await openReviewed();
    row('Cinema').click();
    await render();

    expect([...el.querySelectorAll('.edit-to-box > *')].map(text)).toEqual(['Lazer › Cinema', 'era Mercado']);
    const preview = editPreview();
    expect(preview.request.body).toEqual({ accountId: CINEMA.id });
    http.expectNone((r) => r.url === '/api/review/30' || r.url === '/api/review/30/edit');
    preview.flush({ staying: [{ id: 31, date: '2026-08-09' }], payeeName: 'Primor', ruleBefore: MERCADO.id });
    await render();
    expect([...el.querySelectorAll('.reviewed-card .effect-lines li')].map(text)).toEqual([
      '✓Esta: Mercado → Lazer › Cinema',
      '·A regra de Primor continua levando para Mercado',
      '·A que saiu junto (09/08) continua onde está',
      '·Nada mais já classificado muda.',
    ]);

    key('Enter');
    const saved = http.expectOne((r) => r.method === 'POST' && r.url === '/api/review/30/edit');
    expect(saved.request.body).toEqual({ accountId: CINEMA.id });
    saved.flush({
      transaction: REVIEWED.transaction,
      resolution: { name: 'Compra do mês' },
      changeSetId: 8,
      outcome: outcome({ fromAccountId: MERCADO.id, accountId: CINEMA.id }),
    });
    await render();
    expect(text(el.querySelector('.feedback-text strong'))).toBe('Compra do mês: Mercado → Lazer › Cinema.');
    expect(text(el.querySelector('.feedback-detail'))).toBe('Só desta vez: na próxima eu pergunto de novo.');
    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
  });

  it('↵ num botão do cartão aciona o botão, não salva', async () => {
    await openReviewed();
    row('Cinema').click();
    await render();
    editPreview().flush({ staying: [], payeeName: 'Primor', ruleBefore: MERCADO.id });
    await render();
    const back = [...el.querySelectorAll<HTMLButtonElement>('.reviewed-card button')].find((b) => b.textContent?.includes('Voltar'))!;

    key('Enter', back);

    http.expectNone((r) => r.url === '/api/review/30/edit');
  });

  it('o L não faz nada na revisada: não há Lembrar', async () => {
    await openReviewed();
    key('l');
    await render();

    http.expectNone((r) => r.method === 'POST');
    expect(saveButton().disabled).toBe(true);
  });

  it('Esc volta às pendentes', async () => {
    await openReviewed();
    key('Escape');
    await render();
    expect(el.querySelector('.reviewed-card')).toBeNull();
    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
  });

  it('o Z devolve a escolhida à fila e a abre de novo quando a fila volta', async () => {
    row('Mercado').click();
    classified().flush({
      transaction: transaction(),
      resolution: { name: 'Pessoa A' },
      leftTheQueue: [],
      changeSetId: 3,
      outcome: outcome({ accountId: MERCADO.id }),
    });
    const one: ReviewedItem = { ...REVIEWED, transaction: transaction({ id: 1, pending: false }), how: 'ONLY_THIS' };
    month = { pending: [item(2)], reviewed: [REVIEWED, one] };
    await render();
    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');

    key('z');
    http.expectOne((r) => r.url === '/api/history/3/undo').flush({ changeSetId: 4 });
    // até a fila voltar, a 1 continua em "Revisadas": o cartão não vira o da revisada
    expect(el.querySelector('.reviewed-card')).toBeNull();
    month = { pending: [item(1), item(2)], reviewed: [REVIEWED] };
    await render();

    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
    expect(text(block('A revisar')[0])).toContain('Pessoa Exemplo');
    expect(el.querySelector('.reviewed-card')).toBeNull();
  });

  describe('com mais pendentes que uma página', () => {
    function many(ids: number[]): ReviewItem[] {
      return ids.map((id) => ({
        ...item(id),
        name: `Pendente ${id}`,
        nameSource: 'MANUAL',
        guesses: [{ accountId: FUTEBOL.id, basis: 'PAYEE' as const, count: 1, total: 1, examples: [] }],
      }));
    }
    const range = (from: number, to: number) => Array.from({ length: to - from + 1 }, (_, i) => from + i);

    function pages(): string[] {
      const section = [...el.querySelectorAll('.month-block')].find((b) => b.querySelector('h2')?.textContent?.startsWith('A revisar'));
      return [...(section?.querySelectorAll('app-pagination button') ?? [])].map((b) => b.textContent!.trim());
    }

    beforeEach(async () => {
      month = { pending: many(range(1, 60)), reviewed: [] };
      fixture = TestBed.createComponent(ReviewPage);
      fixture.componentRef.setInput('period', '2026-08');
      el = fixture.nativeElement;
      await render();
    });

    it('"A revisar" mostra 50 por vez, com a paginação no fim, e a contagem é da fila inteira', () => {
      expect(block('A revisar')).toHaveLength(50);
      expect(pages()).toEqual(['‹', '1', '2', '›']);
      expect(text(el.querySelector('#to-review-title'))).toBe('A revisar · 60');
      expect(text(el.querySelector('.progress-text'))).toContain('0 de 60');
    });

    it('a página 2 mostra o resto, na mesma ordem, sem mudar a pendente aberta', async () => {
      [...el.querySelectorAll<HTMLButtonElement>('app-pagination button')].find((b) => b.textContent!.trim() === '2')!.click();
      await render();
      expect(block('A revisar').map((r) => text(r.querySelector('.row-desc')))).toEqual(range(51, 60).map((id) => `Pendente ${id}`));
      expect(el.querySelector<HTMLInputElement>('.current .name-input')!.value).toBe('Pendente 1');
    });

    it('decidir a última pendente da página leva à próxima, e a lista vai junto', async () => {
      block('A revisar')[49].click();
      await render();
      expect(el.querySelector<HTMLInputElement>('.current .name-input')!.value).toBe('Pendente 50');
      key('Enter');
      http
        .expectOne((r) => r.method === 'POST' && r.url === '/api/review/50')
        .flush({
          transaction: transaction({ id: 50, pending: false }),
          resolution: { name: 'Pendente 50' },
          leftTheQueue: [],
          changeSetId: 7,
          outcome: outcome({ accountId: FUTEBOL.id }),
        });
      month = { pending: many([...range(1, 49), ...range(51, 60)]), reviewed: [] };
      await render();

      expect(el.querySelector<HTMLInputElement>('.current .name-input')!.value).toBe('Pendente 51');
      const active = block('A revisar').find((r) => r.getAttribute('aria-current') === 'true');
      expect(text(active?.querySelector('.row-desc') ?? null)).toBe('Pendente 51');
    });

    it('a pendente aberta na página 2 traz a lista para a página dela', async () => {
      key('s');
      for (let i = 0; i < 54; i++) {
        key('s');
      }
      await render();
      expect(el.querySelector<HTMLInputElement>('.current .name-input')!.value).toBe('Pendente 56');
      expect(block('A revisar')).toHaveLength(10);
      expect(block('A revisar').find((r) => r.getAttribute('aria-current') === 'true')).toBeDefined();
    });
  });
  describe('no celular, o cartão no toque (#627)', () => {
    // o voltar que o fechar da folha pede (history.back) chega depois: espera, para não cair no teste seguinte
    afterEach(() => new Promise((done) => setTimeout(done, 20)));

    async function onPhone(): Promise<void> {
      viewport.phone.set(true);
      await withGuesses();
    }

    function button(label: string): HTMLButtonElement {
      const found = [...el.querySelectorAll<HTMLButtonElement>('button')].find((b) => text(b) === label);
      if (!found) throw new Error(`botão "${label}" não encontrado`);
      return found;
    }

    /** Classifica a 1 com a categoria e devolve a fila sem ela. */
    async function answerClassified(accountId: number): Promise<void> {
      const req = classified();
      expect(req.request.body).toMatchObject({ accountId, scope: 'ONLY_THIS' });
      req.flush({
        transaction: transaction({ id: 1, pending: false }),
        resolution: { name: 'Pessoa Exemplo' },
        leftTheQueue: [],
        changeSetId: 3,
        outcome: outcome({ accountId }),
      });
      month = {
        pending: [item(2)],
        reviewed: [{ ...REVIEWED, transaction: transaction({ id: 1, pending: false }), how: 'ONLY_THIS' }],
      };
      await render();
    }

    it('um cartão por vez, com o progresso em cima e a lista do mês recolhida', async () => {
      await onPhone();

      expect(el.querySelectorAll('.current')).toHaveLength(1);
      expect(text(el.querySelector('.phone-progress .progress-text'))).toBe('0 de 2 revisados');
      expect(el.querySelector('.topbar .progress-text')).toBeNull();
      const details = el.querySelector<HTMLDetailsElement>('details.month-details')!;
      expect(details.open).toBe(false);
      expect(text(details.querySelector('summary'))).toBe('A revisar · 2 · Revisadas · 0');
    });

    it('o palpite em destaque, as duas alternativas e "Outra categoria…", sem busca no cartão', async () => {
      await onPhone();

      expect(text(el.querySelector('.guess'))).toBe('Lazer › Futebol✓');
      expect(text(el.querySelector('.guess-why'))).toBe('2 das 3 deste favorecido foram Lazer › Futebol.');
      expect([...el.querySelectorAll('.guess-alt')].map(text)).toEqual(['Lazer › Cinema', 'Mercado']);
      expect(text(el.querySelector('.current .other'))).toBe('Outra categoria…');
      expect(el.querySelector('.current app-category-picker')).toBeNull();
    });

    it('cada palpite com o quadrado na cor da categoria no Mês; a subcategoria, na da mãe (#646)', async () => {
      await onPhone();

      const squares = [...el.querySelectorAll<HTMLElement>('.guesses .cat-square')].map((s) => s.style.background);
      expect(squares).toEqual(['var(--chart-2)', 'var(--chart-2)', 'var(--chart-1)']);
      expect(el.querySelector('.guesses .cat-square')!.textContent).toBe('');
    });

    it('as teclas não aparecem no celular', async () => {
      await onPhone();

      expect(el.querySelectorAll('kbd')).toHaveLength(0);
      expect(text(el.querySelector('.skip'))).toBe('Pular');
    });

    it('tocar no palpite classifica, e a próxima entra sozinha com o progresso andando', async () => {
      await onPhone();
      el.querySelector<HTMLButtonElement>('.guess')!.click();
      await answerClassified(FUTEBOL.id);

      expect(el.querySelectorAll('.current')).toHaveLength(1);
      expect(block('A revisar')).toHaveLength(1);
      expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
      expect(text(el.querySelector('.phone-progress .progress-text'))).toBe('1 de 2 revisados');
      expect(text(el.querySelector('.feedback .feedback-text strong'))).toBe('Pessoa Exemplo → Lazer › Futebol.');
      expect(text(el.querySelector('.feedback button'))).toBe('Desfazer');
    });

    it('tocar numa alternativa grava a alternativa', async () => {
      await onPhone();
      el.querySelectorAll<HTMLButtonElement>('.guess-alt')[1].click();

      expect(classified().request.body.accountId).toBe(MERCADO.id);
    });

    it('Desfazer volta o cartão desfeito', async () => {
      await onPhone();
      el.querySelector<HTMLButtonElement>('.guess')!.click();
      await answerClassified(FUTEBOL.id);

      button('Desfazer').click();
      http.expectOne((r) => r.url === '/api/history/3/undo').flush({ changeSetId: 4 });
      month = { pending: [item(1), item(2)], reviewed: [] };
      await render();

      expect(text(el.querySelector('.phone-progress .progress-text'))).toBe('0 de 2 revisados');
      const open = el.querySelector('details.month-details .row[aria-current="true"]');
      expect(open).not.toBeNull();
      expect(el.querySelector('.feedback')).toBeNull();
    });

    it('sem palpite, só "Outra categoria…", que abre a busca numa folha e grava ao escolher', async () => {
      viewport.phone.set(true);
      await render();
      expect(el.querySelector('.guess')).toBeNull();
      expect(text(el.querySelector('.guesses .hint'))).toBe('Ainda não tenho palpite para este favorecido. Escolha na lista.');

      button('Outra categoria…').click();
      await render();
      const sheet = el.querySelector('app-dialog app-category-picker.sheet');
      expect(sheet).not.toBeNull();
      expect(el.querySelector('app-dialog h2')?.textContent).toBe('Outra categoria');
      [...sheet!.querySelectorAll<HTMLButtonElement>('.row')].find((r) => r.textContent?.includes('Mercado'))!.click();
      await render();

      expect(classified().request.body.accountId).toBe(MERCADO.id);
      expect(el.querySelector('app-dialog')).toBeNull();
    });

    it('o Esc na folha da categoria fecha a folha, não volta para o mês', async () => {
      viewport.phone.set(true);
      await render();
      const navigate = vi.spyOn(TestBed.inject(Router), 'navigate');
      button('Outra categoria…').click();
      await render();

      key('Escape', el.querySelector('app-dialog input')!);
      await render();

      expect(el.querySelector('app-dialog')).toBeNull();
      expect(navigate).not.toHaveBeenCalled();
    });

    it('na revisada, "Trocar a categoria…" abre a folha e a escolha só vai para o Salvar', async () => {
      viewport.phone.set(true);
      await render();
      el.querySelector<HTMLDetailsElement>('details.month-details')!.open = true;
      await openReviewed();

      button('Trocar a categoria…').click();
      await render();
      expect(el.querySelector('app-dialog h2')?.textContent).toBe('Trocar a categoria');
      const field = el.querySelector<HTMLInputElement>('app-dialog app-category-picker.sheet input')!;
      field.value = 'fut';
      field.dispatchEvent(new Event('input'));
      await new Promise((r) => setTimeout(r, 160));
      await render();
      const sheet = el.querySelector('app-dialog app-category-picker.sheet')!;
      [...sheet.querySelectorAll<HTMLButtonElement>('.row')].find((r) => r.textContent?.includes('Futebol'))!.click();
      await render();

      expect(el.querySelector('app-dialog')).toBeNull();
      http.expectNone((r) => r.method === 'POST' && r.url === '/api/review/30');
      editPreview();
      expect([...el.querySelectorAll('.edit-to-box > *')].map(text)).toEqual(['Lazer › Futebol', 'era Mercado']);
    });

    it('a janela que passa de 760 px com a folha aberta a fecha, e as teclas voltam a valer', async () => {
      await onPhone();
      button('Outra categoria…').click();
      await render();
      expect(el.querySelector('app-dialog')).not.toBeNull();

      viewport.phone.set(false);
      await render();
      expect(el.querySelector('app-dialog')).toBeNull();
      key('Enter');
      expect(classified().request.body.accountId).toBe(FUTEBOL.id);
    });

    it('no computador, nada muda: a busca no cartão e as teclas', () => {
      expect(el.querySelector('.current app-category-picker')).not.toBeNull();
      expect(el.querySelector('details.month-details')).toBeNull();
      expect(el.querySelector('.phone-progress')).toBeNull();
      expect(el.querySelectorAll('kbd').length).toBeGreaterThan(0);
    });
  });
});
