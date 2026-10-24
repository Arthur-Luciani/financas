import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { ACCOUNTS, CINEMA, FUTEBOL, LAZER, MERCADO, account, counter, fact, transaction } from '../api/testing';
import { Account, ReviewItem, ReviewMonth, ReviewedItem } from '../api/types';
import { TransactionDrawerStore } from '../transaction/transaction-drawer';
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

  /** Responde as leituras da tela (contas, fila, sugestões, visão geral). */
  function answerReads(): void {
    for (const req of http.match((r) => r.method === 'GET')) {
      const url = req.request.url;
      if (url === '/api/accounts') req.flush(accounts);
      else if (url === '/api/review') req.flush(month);
      else if (url === '/api/overview') req.flush({ toReview: [] });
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
    search().value = text;
    search().dispatchEvent(new Event('input'));
    await render();
  }

  function row(text: string): HTMLButtonElement {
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
    expect(text(el.querySelector('.guess-why'))).toBe('2 das 3 de Pessoa Exemplo foram para Lazer › Futebol.');
    expect([...el.querySelectorAll('.guess-alt')].map(text)).toEqual(['Lazer › Cinema1', 'Mercado2']);
    expect(el.querySelector('.guess-alt:last-child')?.getAttribute('title')).toBe('Primor, de nome parecido, está em Mercado.');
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

  it('o cartão traz a busca aberta, sem a grade e sem os atalhos 1–9', () => {
    expect(search()).not.toBeNull();
    expect(el.querySelector('.chips')).toBeNull();
    expect(el.querySelector('.current .row .kbd')?.textContent?.trim()).toBe('');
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

  it('R abre a sidebar desta transação para definir uma regra', () => {
    key('r');

    const drawer = TestBed.inject(TransactionDrawerStore);
    expect(drawer.transactionId()).toBe(1);
    expect(drawer.asRule()).toBe(true);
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

  it('o clique que tira o foco da busca não apaga o alvo sob o mouse', async () => {
    search().focus();
    row('Cinema').dispatchEvent(new MouseEvent('mouseenter'));
    search().blur();
    await render();

    expect(el.querySelector('.effect-head b')?.textContent).toMatch(/Cinema:$/);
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
    expect(text(block('Revisadas')[0])).toContain('Compra do mês → Mercado · sempre para Primor');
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
    el.querySelector<HTMLButtonElement>('.skip')!.click();
    await render();

    expect(block('A revisar')[1].getAttribute('aria-current')).toBe('true');
    http.expectNone((r) => r.method === 'POST');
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

    expect(text(el.querySelector('.reviewed-how'))).toBe('Revisada: → Mercado · sempre para Primor');
    expect([...el.querySelectorAll('.edit-to > *')].map(text)).toEqual(['Para onde foi?', 'Mercado', 'atual']);
    expect(el.querySelector('.reviewed-card app-category-picker')).not.toBeNull();
    expect(text(el.querySelector('.reviewed-card app-segmented button[aria-pressed="true"]'))).toContain('Sempre para Primor');
    expect(text(el.querySelector('.reviewed-card .effect-head'))).toBe('Mude a categoria ou o Lembrar para ver o que muda.');
    expect(saveButton().disabled).toBe(true);
    http.expectNone((r) => r.method === 'POST');
  });

  it('escolher outra categoria na revisada não grava: o "Ao salvar" vem da prévia, e Salvar grava', async () => {
    await openReviewed();
    row('Cinema').click();
    await render();

    expect([...el.querySelectorAll('.edit-to > *')].map(text)).toEqual(['Para onde foi?', 'Lazer › Cinema', 'era Mercado']);
    const preview = editPreview();
    expect(preview.request.body).toEqual({ accountId: CINEMA.id, remember: true });
    http.expectNone((r) => r.url === '/api/review/30' || r.url === '/api/review/30/edit');
    preview.flush({
      along: [{ id: 31, date: '2026-08-09' }],
      staying: [],
      pending: [],
      payeeName: 'Primor',
      defaultBefore: MERCADO.id,
      defaultAfter: CINEMA.id,
    });
    await render();
    expect([...el.querySelectorAll('.reviewed-card .effect-lines li')].map(text)).toEqual([
      '✓Esta: Mercado → Lazer › Cinema',
      '✓A que saiu junto (09/08) também vai para Lazer › Cinema',
      '✓Categoria padrão de Primor: Mercado → Lazer › Cinema; as próximas vêm em Lazer › Cinema',
      '·Nada mais já classificado muda.',
    ]);

    key('Enter');
    const saved = http.expectOne((r) => r.method === 'POST' && r.url === '/api/review/30/edit');
    expect(saved.request.body).toEqual({ accountId: CINEMA.id, remember: true });
    saved.flush({ transaction: REVIEWED.transaction, resolution: null, along: [31], leftTheQueue: [], batchId: 8 });
    await render();
    expect(text(el.querySelector('.feedback-detail'))).toBe(
      'Compra do mês: Mercado → Lazer › Cinema. Categoria padrão de Primor: Lazer › Cinema. Mudei também 1 que saiu junto.',
    );
    expect(block('A revisar')[0].getAttribute('aria-current')).toBe('true');
  });

  it('↵ num botão do cartão aciona o botão, não salva', async () => {
    await openReviewed();
    row('Cinema').click();
    await render();
    editPreview().flush({ along: [], staying: [], pending: [], payeeName: 'Primor', defaultBefore: MERCADO.id, defaultAfter: CINEMA.id });
    await render();
    const fix = [...el.querySelectorAll<HTMLButtonElement>('.reviewed-card button')].find((b) => b.textContent?.includes('Corrigir'))!;

    key('Enter', fix);

    http.expectNone((r) => r.url === '/api/review/30/edit');
  });

  it('L troca o Lembrar da revisada para "Só esta" e a prévia acompanha', async () => {
    await openReviewed();
    key('l');
    await render();

    expect(editPreview().request.body).toEqual({ accountId: MERCADO.id, remember: false });
  });

  it('a sidebar da revisada fica para o resto, e Esc volta às pendentes', async () => {
    await openReviewed();
    [...el.querySelectorAll<HTMLButtonElement>('.reviewed-card button')].find((b) => b.textContent?.includes('Corrigir'))!.click();
    expect(TestBed.inject(TransactionDrawerStore).transactionId()).toBe(30);

    TestBed.inject(TransactionDrawerStore).close();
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
