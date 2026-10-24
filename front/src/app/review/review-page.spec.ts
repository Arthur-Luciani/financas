import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { ACCOUNTS, CINEMA, FUTEBOL, LAZER, MERCADO, account, transaction } from '../api/testing';
import { Account, ReviewItem } from '../api/types';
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
  return { transaction: transaction({ id }), name: 'Pessoa Exemplo', payeeName: null, statusPending: false, remember: true, alike };
}

/**
 * A revisão montada (componente, template e o seletor dentro do cartão), com o HTTP simulado:
 * escolher a categoria é um gesto só, pela busca ou pela lista.
 */
describe('revisão (tela)', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<ReviewPage>>;
  let accounts: Account[];

  /** Responde as leituras da tela (contas, fila, sugestões, visão geral). */
  function answerReads(): void {
    for (const req of http.match((r) => r.method === 'GET')) {
      const url = req.request.url;
      if (url === '/api/accounts') req.flush(accounts);
      else if (url === '/api/review') req.flush([item(1), item(2)]);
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
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ReviewPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();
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
    const rows = [...el.querySelectorAll('.upcoming .row')];
    expect(rows[0].textContent).toContain('sai junto');
    expect(el.querySelector('.upcoming .elsewhere')?.textContent?.trim()).toBe('Saem junto também 1 de julho, fora deste mês.');
  });

  it('com "Só esta", nada sai junto e as iguais continuam na fila', async () => {
    key('l');
    await render();

    expect(el.querySelector('.upcoming')?.textContent).not.toContain('sai junto');
    expect(el.querySelector('.upcoming .elsewhere')).toBeNull();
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
});
