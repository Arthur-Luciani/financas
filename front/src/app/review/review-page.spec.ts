import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { ACCOUNTS, CINEMA, FUTEBOL, LAZER, MERCADO, account, counter, fact, transaction } from '../api/testing';
import { Account, ReviewItem, ReviewMonth, ReviewedItem, RuleSuggestion } from '../api/types';
import { RuleDialogStore } from '../rule/rule-dialog';
import { ReviewPage } from './review-page';

/** A 1 leva junto a 2 (na fila do mês) e uma de julho. */
function item(id: number): ReviewItem {
  const alike =
    id === 1
      ? [
          { id: 2, date: '2026-08-20' },
          { id: 9, date: '2026-07-03' },
        ]
      : [{ id: 1, date: '2026-08-10' }];
  return {
    transaction: transaction({ id }),
    name: 'Pessoa Exemplo',
    payeeName: null,
    statusPending: false,
    remember: true,
    alike,
    guesses: [],
  };
}

/** Uma revisada do mês: Mercado, sempre para Primor. */
const REVIEWED: ReviewedItem = {
  transaction: transaction({ id: 30, date: '2026-08-02', pending: false, source: 'RULE', entries: [fact(), counter(MERCADO.id)] }),
  name: 'Compra do mês',
  payeeName: 'Primor',
  remember: true,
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

  /** Responde as leituras da tela (contas, fila, sugestões, visão geral). */
  function answerReads(): void {
    for (const req of http.match((r) => r.method === 'GET')) {
      const url = req.request.url;
      if (url === '/api/accounts') req.flush(accounts);
      else if (url === '/api/review') req.flush(month);
      else if (url === '/api/overview') req.flush({ toReview: [] });
      else if (url === '/api/rules/suggestions') req.flush(suggestions);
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
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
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

  it('sem base, não há palpite: a busca é a escolha', () => {
    expect(el.querySelector('.guess')).toBeNull();
    expect(text(el.querySelector('.guesses .hint'))).toBe('Ainda não tenho palpite para Pessoa Exemplo. Digite ou escolha na lista.');
  });

  it('o palpite em destaque, com o motivo, e as duas alternativas com 1 e 2', async () => {
    await withGuesses();

    expect(text(el.querySelector('.guess'))).toBe('Lazer › Futebol↵');
    expect(text(el.querySelector('.guess-why'))).toBe('2 das 3 de Pessoa Exemplo foram Lazer › Futebol.');
    expect([...el.querySelectorAll('.guess-alt')].map(text)).toEqual(['Lazer › Cinema1', 'Mercado2']);
    expect(el.querySelector('.guess-alt:last-child')?.getAttribute('title')).toBe(
      'Outro favorecido de nome parecido (Primor) está em Mercado.',
    );
  });

  it('um clique no palpite grava a subcategoria: um gesto', async () => {
    await withGuesses();
    el.querySelector<HTMLButtonElement>('.guess')!.click();

    expect(classified().request.body).toMatchObject({ accountId: FUTEBOL.id, scope: 'PAYEE' });
  });

  it('↵ fora da busca escolhe o palpite', async () => {
    await withGuesses();
    key('Enter');

    expect(classified().request.body.accountId).toBe(FUTEBOL.id);
  });

  it('↵ grava o que o "Ao escolher" diz: a alternativa sob o mouse', async () => {
    await withGuesses();
    el.querySelector('.guess-alt')!.dispatchEvent(new MouseEvent('mouseenter'));
    await render();
    key('Enter');

    expect(classified().request.body.accountId).toBe(CINEMA.id);
  });

  it('segurar ↵ ou 1 não decide (a repetição da tecla não conta)', async () => {
    await withGuesses();
    el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', repeat: true, bubbles: true }));
    el.dispatchEvent(new KeyboardEvent('keydown', { key: '1', repeat: true, bubbles: true }));
    await render();

    http.expectNone((r) => r.method === 'POST');
  });

  it('passar o mouse pelo palpite não apaga a categoria marcada na busca', async () => {
    await withGuesses();
    search().focus();
    await type('cine');
    expect(text(el.querySelector('.effect-head b'))).toBe('Ao escolher Lazer › Cinema:');
    el.querySelector('.guess')!.dispatchEvent(new MouseEvent('mouseenter'));
    el.querySelector('.guess')!.dispatchEvent(new MouseEvent('mouseleave'));
    await render();

    expect(text(el.querySelector('.effect-head b'))).toBe('Ao escolher Lazer › Cinema:');
  });

  it('1 e 2 escolhem as alternativas', async () => {
    await withGuesses();
    key('2');

    expect(classified().request.body.accountId).toBe(MERCADO.id);
  });

  it('dentro da busca, ↵ escolhe o que a busca achou, não o palpite', async () => {
    await withGuesses();
    await type('cine');
    key('1', search());
    key('Enter', search());

    expect(classified().request.body.accountId).toBe(CINEMA.id);
  });

  it('"Ao escolher" fala do palpite e acompanha a alternativa sob o mouse', async () => {
    await withGuesses();
    expect(text(el.querySelector('.effect-head b'))).toBe('Ao escolher Lazer › Futebol:');

    el.querySelector('.guess-alt')!.dispatchEvent(new MouseEvent('mouseenter'));
    await render();
    expect(text(el.querySelector('.effect-head b'))).toBe('Ao escolher Lazer › Cinema:');

    el.querySelector('.guess-alt')!.dispatchEvent(new MouseEvent('mouseleave'));
    await render();
    expect(text(el.querySelector('.effect-head b'))).toBe('Ao escolher Lazer › Futebol:');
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

    expect(classified().request.body).toEqual({ scope: 'PAYEE', accountId: FUTEBOL.id, extraordinary: false, title: undefined });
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
    create.flush({ account: natacao, batchId: 7 });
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
    pending.flush({ transaction: transaction(), resolution: null, leftTheQueue: [], batchId: 3 });
  });

  it('E e L continuam valendo fora da busca e vão na correção: L troca para "Só esta"', async () => {
    key('e');
    key('l');
    await render();
    row('Mercado').click();

    expect(classified().request.body).toEqual({ scope: 'ONLY_THIS', accountId: MERCADO.id, extraordinary: true, title: undefined });
  });

  it('o Lembrar começa em "Sempre para" o favorecido, mesmo para uma pessoa', () => {
    const on = el.querySelector('.remember button.on');
    expect(on?.textContent?.trim()).toBe('Sempre para Pessoa Exemplo');
    expect(el.textContent).not.toContain('Parece uma pessoa');
    expect(el.textContent).not.toContain('Lembrar quando for');
  });

  it('"Só esta" no Lembrar classifica só esta', async () => {
    [...el.querySelectorAll<HTMLButtonElement>('.remember button')].find((b) => b.textContent?.trim() === 'Só esta')!.click();
    await render();
    row('Mercado').click();

    expect(classified().request.body.scope).toBe('ONLY_THIS');
  });

  it('o nome digitado vai como nome desta transação, com o Lembrar em "Sempre para"', async () => {
    const name = el.querySelector<HTMLInputElement>('input[aria-label="Nome desta transação"]')!;
    name.value = 'Pão de queijo';
    name.dispatchEvent(new Event('input'));
    await render();
    row('Mercado').click();

    expect(classified().request.body).toEqual({ scope: 'PAYEE', accountId: MERCADO.id, extraordinary: false, title: 'Pão de queijo' });
  });

  it('o favorecido aparece embaixo do nome', () => {
    expect(el.querySelector('.payee-line')?.textContent?.replace(/\s+/g, ' ').trim()).toBe('Favorecido Pessoa Exemplo');
  });

  it('o nome se dá no título: T põe o foco nele, sem o botão "Dar um nome"', () => {
    expect(el.textContent).not.toContain('Dar um nome');
    key('t');

    expect(document.activeElement?.getAttribute('aria-label')).toBe('Nome desta transação');
  });

  it('R abre o diálogo de regra desta transação', () => {
    key('r');

    const dialog = TestBed.inject(RuleDialogStore);
    expect(dialog.request()).toEqual({ transactionId: 1, suggestion: null, accountId: null, review: true });
  });

  it('"Criar regra" abre o diálogo com a sugestão e a categoria dela', async () => {
    const suggestion = {
      signature: 'sig',
      kind: 'REPEATED',
      text: 'Criar a regra?',
      reach: 2,
      command: { scope: 'RULE', accountId: MERCADO.id, title: 'Futebol', payeeOfTransaction: true, rule: { direction: 'OUT' } },
    } as unknown as RuleSuggestion;
    suggestions = [suggestion];
    fixture.destroy();
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();

    [...el.querySelectorAll<HTMLButtonElement>('.suggestion button')].find((b) => b.textContent?.includes('Criar regra'))!.click();

    expect(TestBed.inject(RuleDialogStore).request()).toEqual({ transactionId: 1, suggestion, accountId: MERCADO.id, review: true });
  });

  it('R abre o diálogo com a proposta do cartão, mesmo sem conta', async () => {
    const suggestion = {
      signature: 'NEEDS_RULE:7:MIXED_CATEGORIES',
      kind: 'NEEDS_RULE',
      text: 'Feira: 3 à mão em 2 categorias diferentes nos últimos 90 dias. Definir uma regra?',
      reach: 0,
      command: { scope: 'RULE', payeeOfTransaction: true, rule: { amountMin: 60, amountMax: 60 } },
    } as unknown as RuleSuggestion;
    suggestions = [suggestion];
    fixture.destroy();
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();

    key('r');

    expect(TestBed.inject(RuleDialogStore).request()).toEqual({ transactionId: 1, suggestion, accountId: null, review: true });
  });

  it('o cartão mostra o "pede regra" e "Criar regra" abre o diálogo com a proposta, sem conta', async () => {
    const suggestion = {
      signature: 'NEEDS_RULE:7:MIXED_CATEGORIES',
      kind: 'NEEDS_RULE',
      text: 'Feira: 3 à mão em 2 categorias diferentes nos últimos 90 dias. Definir uma regra?',
      reach: 0,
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
    expect(request).toEqual({ transactionId: 1, suggestion, accountId: null, review: true });
    expect(request?.suggestion?.command.rule).toEqual({ amountMin: 60, amountMax: 60 });
  });

  it('salvar no diálogo recarrega a fila (a transação sai) e o Z desfaz o lote da regra', async () => {
    const pendingRows = (): number => el.querySelectorAll('.month-block')[0].querySelectorAll('.row').length;
    expect(pendingRows()).toBe(2);
    const dialog = TestBed.inject(RuleDialogStore);
    dialog.lastSaved = { transactionId: 1, batchId: 8 };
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

    http.expectOne((r) => r.method === 'POST' && r.url === '/api/history/8/undo').flush({ batchId: 9 });
  });

  it('com o diálogo aberto, os atalhos da fila não respondem', () => {
    key('r');
    key('e');

    expect(el.querySelector('.current .toggle.extra.on')).toBeNull();
    expect(TestBed.inject(RuleDialogStore).request()).not.toBeNull();
  });

  /** As linhas do "Ao escolher": a marca, o texto e o lado. */
  function effect(): string[] {
    return [...el.querySelectorAll('.effect li')].map((li) =>
      [...li.querySelectorAll('span')]
        .map((span) => span.textContent?.trim())
        .filter(Boolean)
        .join(' | '),
    );
  }

  it('"Ao escolher" diz, antes do clique, as pendentes que saem junto, daqui e de outros meses', () => {
    expect(el.querySelector('.effect-head b')?.textContent).toBe('Ao escolher a categoria:');
    expect(effect()).toEqual([
      '✓ | Esta transação vai para a categoria escolhida | 1',
      '✓ | Pendentes de Pessoa Exemplo também (1 aqui na fila, 1 em julho) | 2',
      '✓ | As próximas de Pessoa Exemplo vêm na categoria escolhida | daqui para frente',
      '· | Nada já classificado muda.',
    ]);
  });

  it('o quadro acompanha a categoria sob o mouse', async () => {
    row('Cinema').dispatchEvent(new MouseEvent('mouseenter'));
    await render();
    const label = el.querySelector('.effect-head b')?.textContent ?? '';

    expect(label).toMatch(/^Ao escolher .*Cinema:$/);
    expect(effect()[0]).toMatch(/Esta transação vai para .*Cinema \| 1$/);

    el.querySelector('.current .list')!.dispatchEvent(new MouseEvent('mouseleave'));
    search().blur();
    await render();
    expect(el.querySelector('.effect-head b')?.textContent).toBe('Ao escolher a categoria:');
  });

  it('a lista marca a que sai junto e diz as de outros meses embaixo', () => {
    const rows = [...el.querySelectorAll('.month-block')[0].querySelectorAll('.row')];
    expect(rows[0].textContent).not.toContain('sai junto');
    expect(rows[1].textContent).toContain('sai junto');
    expect(el.querySelector('.month-block .elsewhere')?.textContent?.trim()).toBe('Saem junto também 1 de julho, fora deste mês.');
  });

  it('com "Só esta", nada sai junto e as iguais continuam na fila', async () => {
    key('l');
    await render();

    expect(el.querySelector('.month-block')?.textContent).not.toContain('sai junto');
    expect(el.querySelector('.month-block .elsewhere')).toBeNull();
    expect(effect()).toContain('· | Na próxima de Pessoa Exemplo, eu pergunto de novo.');
    expect(effect()).toContain('· | As outras pendentes de Pessoa Exemplo continuam na fila.');
  });

  it('fechar a lista tira o alvo dela: o "Ao escolher" volta à categoria escolhida', async () => {
    search().focus();
    row('Cinema').dispatchEvent(new MouseEvent('mouseenter'));
    await render();
    expect(el.querySelector('.effect-head b')?.textContent).toMatch(/Cinema:$/);
    search().blur();
    await render();

    expect(el.querySelector('.effect-head b')?.textContent).toBe('Ao escolher a categoria:');
  });

  it('depois de decidir, a fila volta do back (as iguais das outras mudaram)', async () => {
    key('l');
    await render();
    row('Mercado').click();
    classified().flush({ transaction: transaction(), resolution: null, leftTheQueue: [], batchId: 3 });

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
      .flush({ transaction: transaction({ id: 2 }), resolution: null, leftTheQueue: [], batchId: 3 });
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
    key('l');
    await render();
    row('Mercado').click();
    classified().flush({ transaction: transaction(), resolution: null, leftTheQueue: [], batchId: 3 });
    await render();
    const toast = el.querySelector('.feedback')!;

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

  it('clicar numa revisada abre o cartão com a categoria atual e o Lembrar como estava, sem nada a salvar', async () => {
    await openReviewed();

    expect(text(el.querySelector('.reviewed-how app-tag'))).toBe('Revisada');
    expect(text(el.querySelector('.reviewed-how .decision'))).toBe('→ Mercado · sempre para Primor');
    expect([...el.querySelectorAll('.edit-to-box > *')].map(text)).toEqual(['Mercado', 'atual']);
    expect(search().placeholder).toBe('Trocar a categoria… digite qualquer letra');
    expect(text(el.querySelector('.reviewed-card .edit-hint'))).toBe('Mudar uma revisada pede Salvar: aqui não há próxima para seguir.');
    expect(el.querySelector('.reviewed-card')?.textContent).not.toContain('Corrigir na transação');
    expect(text(el.querySelector('.reviewed-card app-segmented button[aria-pressed="true"]'))).toContain('Sempre para Primor');
    expect(text(el.querySelector('.reviewed-card .effect-head'))).toBe('Mude a categoria ou o Lembrar para ver o que muda.');
    expect(saveButton().disabled).toBe(true);
    http.expectNone((r) => r.method === 'POST');
  });

  it('escolher outra categoria na revisada não grava: o "Ao salvar" vem da prévia, e Salvar grava', async () => {
    await openReviewed();
    row('Cinema').click();
    await render();

    expect([...el.querySelectorAll('.edit-to-box > *')].map(text)).toEqual(['Lazer › Cinema', 'era Mercado']);
    const preview = editPreview();
    expect(preview.request.body).toEqual({ accountId: CINEMA.id, remember: true });
    http.expectNone((r) => r.url === '/api/review/30' || r.url === '/api/review/30/edit');
    preview.flush({
      along: [{ id: 31, date: '2026-08-09' }],
      staying: [],
      pending: [],
      payeeName: 'Primor',
      ruleBefore: MERCADO.id,
      ruleAfter: CINEMA.id,
    });
    await render();
    expect([...el.querySelectorAll('.reviewed-card .effect-lines li')].map(text)).toEqual([
      '✓Esta: Mercado → Lazer › Cinema',
      '✓A que saiu junto (09/08) também vai para Lazer › Cinema',
      '✓Regra de Primor: Mercado → Lazer › Cinema; as próximas vêm em Lazer › Cinema',
      '·Nada mais já classificado muda.',
    ]);

    key('Enter');
    const saved = http.expectOne((r) => r.method === 'POST' && r.url === '/api/review/30/edit');
    expect(saved.request.body).toEqual({ accountId: CINEMA.id, remember: true });
    saved.flush({ transaction: REVIEWED.transaction, resolution: null, along: [31], leftTheQueue: [], batchId: 8 });
    await render();
    expect(text(el.querySelector('.feedback-detail'))).toBe(
      'Compra do mês: Mercado → Lazer › Cinema. Regra de Primor: Lazer › Cinema. Mudei também 1 que saiu junto.',
    );
    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
  });

  it('↵ num botão do cartão aciona o botão, não salva', async () => {
    await openReviewed();
    row('Cinema').click();
    await render();
    editPreview().flush({ along: [], staying: [], pending: [], payeeName: 'Primor', ruleBefore: MERCADO.id, ruleAfter: CINEMA.id });
    await render();
    const back = [...el.querySelectorAll<HTMLButtonElement>('.reviewed-card button')].find((b) => b.textContent?.includes('Voltar'))!;

    key('Enter', back);

    http.expectNone((r) => r.url === '/api/review/30/edit');
  });

  it('L troca o Lembrar da revisada para "Só esta" e a prévia acompanha', async () => {
    await openReviewed();
    key('l');
    await render();

    expect(editPreview().request.body).toEqual({ accountId: MERCADO.id, remember: false });
  });

  it('Esc volta às pendentes', async () => {
    await openReviewed();
    key('Escape');
    await render();
    expect(el.querySelector('.reviewed-card')).toBeNull();
    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
  });

  it('o Z devolve a escolhida à fila e a abre de novo quando a fila volta', async () => {
    key('l');
    await render();
    row('Mercado').click();
    classified().flush({ transaction: transaction(), resolution: null, leftTheQueue: [], batchId: 3 });
    const one: ReviewedItem = { ...REVIEWED, transaction: transaction({ id: 1, pending: false }), how: 'ONLY_THIS' };
    month = { pending: [item(2)], reviewed: [REVIEWED, one] };
    await render();
    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');

    key('z');
    http.expectOne((r) => r.url === '/api/history/3/undo').flush({ batchId: 4 });
    // até a fila voltar, a 1 continua em "Revisadas": o cartão não vira o da revisada
    expect(el.querySelector('.reviewed-card')).toBeNull();
    month = { pending: [item(1), item(2)], reviewed: [REVIEWED] };
    await render();

    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
    expect(text(block('A revisar')[0])).toContain('Pessoa Exemplo');
    expect(el.querySelector('.reviewed-card')).toBeNull();
  });
});
