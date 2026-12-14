import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { account, transaction } from '../api/testing';
import { Overview, SearchResult } from '../api/types';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { TransactionsPage } from './transactions-page';

const OVERVIEW: Overview = {
  months: [{ period: '2026-08', coverage: 'COVERED' }],
  lastMonth: '2026-08',
  toReview: [],
  stale: [],
  divergences: [],
};

const RESULT: SearchResult = {
  spent: 50,
  total: 2,
  transactions: [
    { transaction: transaction({ id: 1 }), name: 'Mercado', nameSource: 'NICKNAME', payeeName: 'Mercado Bom Preço' },
    { transaction: transaction({ id: 2, date: '2026-03-02' }), name: 'Mercado', nameSource: 'NICKNAME', payeeName: 'Mercado Bom Preço' },
  ],
};

/** A tela Transações com o favorecido na URL (`?favorecido=<id>`): todas as dele, com um chip para tirar. */
describe('tela Transações por favorecido', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<TransactionsPage>>;
  let result = RESULT;

  function answer(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (url === '/api/overview') req.flush(OVERVIEW);
      else if (url === '/api/accounts') req.flush([account({ id: 2, name: 'Mercado' })]);
      else if (url === '/api/connections') req.flush([]);
      else if (url === '/api/transactions/search') req.flush(result);
    }
  }

  async function render(): Promise<void> {
    for (let i = 0; i < 4; i++) {
      fixture.detectChanges();
      answer();
      await fixture.whenStable();
      // a busca espera um instante (o debounce) antes de pedir
      await new Promise((r) => setTimeout(r, 5));
    }
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    result = RESULT;
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TransactionsPage);
    el = fixture.nativeElement;
  });

  it('com o favorecido, busca sem período e mostra o chip', async () => {
    const urls: string[] = [];
    const original = http.match.bind(http);
    http.match = ((matcher: Parameters<typeof original>[0]) => {
      const found = original(matcher);
      found.forEach((r) => urls.push(r.request.urlWithParams));
      return found;
    }) as typeof http.match;
    fixture.componentRef.setInput('favorecido', '7');
    await render();

    const search = urls.find((u) => u.startsWith('/api/transactions/search'))!;
    expect(search).toContain('payeeId=7');
    expect(search).not.toContain('from=');
    expect(search).not.toContain('to=');
    expect(el.querySelector('app-filter-chip')?.textContent).toContain('Mercado Bom Preço');
    expect(el.querySelectorAll('.row').length).toBe(2);
    expect(el.querySelector('app-month-switcher')).toBeNull();
  });

  it('com a conta na URL, busca pela contrapartida sem período e mostra o chip com o nome dela', async () => {
    const urls: string[] = [];
    const original = http.match.bind(http);
    http.match = ((matcher: Parameters<typeof original>[0]) => {
      const found = original(matcher);
      found.forEach((r) => urls.push(r.request.urlWithParams));
      return found;
    }) as typeof http.match;
    fixture.componentRef.setInput('conta', '2');
    await render();

    const search = urls.find((u) => u.startsWith('/api/transactions/search'))!;
    expect(search).toContain('categoryId=2');
    expect(search).not.toContain('from=');
    expect(search).not.toContain('to=');
    expect(el.querySelector('app-filter-chip')?.textContent).toContain('A receber');
    expect(el.querySelector('app-filter-chip b')?.textContent).toBe('Mercado');
    expect(el.querySelector('app-month-switcher')).toBeNull();
    expect(el.querySelector('.category-filter')).toBeNull();
    expect(el.querySelectorAll('.row').length).toBe(2);
  });

  it('com nome próprio a linha mostra os dois; sem ele, só o favorecido', async () => {
    result = {
      spent: 0,
      total: 3,
      transactions: [
        { transaction: transaction({ id: 1 }), name: 'Almoço de domingo', nameSource: 'MANUAL', payeeName: 'Mercado Bom Preço' },
        { transaction: transaction({ id: 2 }), name: 'Mercado Bom Preço', nameSource: 'NICKNAME', payeeName: 'Mercado Bom Preço' },
        { transaction: transaction({ id: 3 }), name: 'Mercado Bom Preço', nameSource: 'MANUAL', payeeName: 'Mercado Bom Preço' },
      ],
    };
    fixture.componentRef.setInput('favorecido', '7');
    await render();

    const rows = [...el.querySelectorAll('.row .desc .ellipsis')].map((r) => r.textContent?.replace(/\s+/g, ' ').trim());
    expect(rows).toEqual([
      'Pix · Almoço de domingo Mercado Bom Preço',
      'Pix · Mercado Bom Preço',
      'Pix · Mercado Bom Preço Mercado Bom Preço',
    ]);
  });

  it('sem o favorecido, a lista é a do mês e não há chip', async () => {
    fixture.componentRef.setInput('period', '2026-08');
    await render();

    expect(el.querySelector('app-filter-chip')).toBeNull();
    expect(el.querySelector('app-month-switcher')).not.toBeNull();
  });

  it('abrir passa os ids na ordem da tela e marca a linha aberta', async () => {
    fixture.componentRef.setInput('favorecido', '7');
    await render();
    const store = TestBed.inject(TransactionDrawerStore);

    el.querySelectorAll<HTMLButtonElement>('.row')[1].click();
    await render();

    expect(store.transactionId()).toBe(2);
    expect(store.ids()).toEqual([1, 2]);
    const rows = el.querySelectorAll('.row');
    expect(rows[0].classList).not.toContain('active');
    expect(rows[1].classList).toContain('active');

    store.open(1, [1, 2]);
    await render();
    expect(el.querySelectorAll('.row')[0].classList).toContain('active');
    expect(el.querySelectorAll('.row')[1].classList).not.toContain('active');
    store.close();
  });

  it('tirar o filtro volta à lista do mês', async () => {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    fixture.componentRef.setInput('favorecido', '7');
    await render();

    el.querySelector<HTMLButtonElement>('.chip-clear')!.click();

    expect(navigate).toHaveBeenCalledWith(['/transacoes']);
  });
});

describe('tela Transações com mais de 50 linhas', () => {
  const MANY: SearchResult = {
    spent: 900,
    total: 120,
    transactions: Array.from({ length: 120 }, (_, i) => ({
      transaction: transaction({ id: i + 1, date: '2026-08-15' }),
      name: `Compra ${i + 1}`,
      nameSource: 'MANUAL',
      payeeName: null,
    })),
  };
  let http: HttpTestingController;
  let fixture: ReturnType<typeof TestBed.createComponent<TransactionsPage>>;
  let el: HTMLElement;

  async function render(): Promise<void> {
    for (let i = 0; i < 4; i++) {
      fixture.detectChanges();
      for (const req of http.match(() => true)) {
        const url = req.request.url;
        if (url === '/api/overview') req.flush(OVERVIEW);
        else if (url === '/api/accounts') req.flush([account({ id: 2, name: 'Mercado' })]);
        else if (url === '/api/connections') req.flush([]);
        else if (url === '/api/transactions/search') req.flush(MANY);
      }
      await fixture.whenStable();
      // a busca espera um instante (o debounce) antes de pedir
      await new Promise((r) => setTimeout(r, 5));
    }
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TransactionsPage);
    el = fixture.nativeElement;
    fixture.componentRef.setInput('period', '2026-08');
  });

  it('mostra 50 por vez, o total da lista inteira e a paginação', async () => {
    await render();
    expect(el.querySelectorAll('.row').length).toBe(50);
    expect(el.querySelector('.bar .muted')!.textContent).toContain('120 transações');
    expect([...el.querySelectorAll('app-pagination button')].map((b) => b.textContent!.trim())).toEqual(['‹', '1', '2', '3', '›']);
  });

  it('a página 3 tem o resto, e a página vai para a URL', async () => {
    await render();
    const router = TestBed.inject(Router);
    [...el.querySelectorAll<HTMLButtonElement>('app-pagination button')].find((b) => b.textContent!.trim() === '3')!.click();
    await render();
    expect(router.url).toContain('pagina=3');
    expect(el.querySelectorAll('.row').length).toBe(20);
    expect(el.querySelector('.bar .muted')!.textContent).toContain('120 transações');
  });

  it('o painel abre com as transações da página aberta, então ↑/↓ não passam para a página seguinte', async () => {
    await render();
    const store = TestBed.inject(TransactionDrawerStore);

    el.querySelectorAll<HTMLButtonElement>('.row')[49].click();
    await render();

    expect(store.transactionId()).toBe(50);
    expect(store.ids()).toEqual(MANY.transactions.slice(0, 50).map((t) => t.transaction.id));
    store.close();
  });

  describe('a folga ao andar com ↑/↓', () => {
    const original = Element.prototype.scrollIntoView;
    let scrolled: Element[];

    beforeEach(() => {
      scrolled = [];
      Element.prototype.scrollIntoView = vi.fn(function (this: Element) {
        scrolled.push(this);
      });
    });

    afterEach(() => {
      Element.prototype.scrollIntoView = original;
      TestBed.inject(TransactionDrawerStore).close();
    });

    async function walkTo(id: number, from: number): Promise<void> {
      const store = TestBed.inject(TransactionDrawerStore);
      const ids = MANY.transactions.slice(0, 50).map((t) => t.transaction.id);
      store.open(from, ids);
      await render();
      store.open(id, ids, true);
      await render();
      await render();
    }

    it('para baixo mostra a transação aberta e mais duas', async () => {
      await render();
      await walkTo(10, 9);
      expect(scrolled.length).toBe(1);
      expect(scrolled[0].textContent).toContain('Compra 12');
    });

    it('para cima mostra a aberta e as duas de antes', async () => {
      await render();
      await walkTo(10, 11);
      expect(scrolled[0].textContent).toContain('Compra 8');
    });

    it('perto do fim da página desce até os controles de página', async () => {
      await render();
      await walkTo(49, 48);
      expect(scrolled.length).toBe(1);
      expect(scrolled[0].tagName).toBe('APP-PAGINATION');
    });
  });
});

/** Sem período (o favorecido na URL), a página vem do servidor: o total é o dele, e mudar de página pede outra. */
describe('tela Transações por favorecido, paginada no servidor', () => {
  let http: HttpTestingController;
  let fixture: ReturnType<typeof TestBed.createComponent<TransactionsPage>>;
  let el: HTMLElement;
  let asked: string[];

  function pageOf(offset: number): SearchResult {
    const size = Math.max(0, Math.min(50, 120 - offset));
    return {
      spent: 900,
      total: 120,
      transactions: Array.from({ length: size }, (_, i) => ({
        transaction: transaction({ id: offset + i + 1, date: '2026-08-15' }),
        name: `Compra ${offset + i + 1}`,
        nameSource: 'MANUAL',
        payeeName: 'Mercado Bom Preço',
      })),
    };
  }

  async function render(): Promise<void> {
    for (let i = 0; i < 4; i++) {
      fixture.detectChanges();
      for (const req of http.match(() => true)) {
        const url = req.request.url;
        if (url === '/api/overview') req.flush(OVERVIEW);
        else if (url === '/api/accounts') req.flush([account({ id: 2, name: 'Mercado' })]);
        else if (url === '/api/connections') req.flush([]);
        else if (url === '/api/transactions/search') {
          asked.push(req.request.urlWithParams);
          req.flush(pageOf(Number(req.request.params.get('offset'))));
        }
      }
      await fixture.whenStable();
      // a busca sai num setTimeout (o atraso da digitação)
      await new Promise((resolve) => setTimeout(resolve));
    }
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(TransactionsPage);
    el = fixture.nativeElement;
    asked = [];
    fixture.componentRef.setInput('favorecido', '7');
  });

  it('pede a primeira página e mostra o total e a paginação do servidor', async () => {
    await render();
    expect(asked.at(-1)).toContain('offset=0');
    expect(asked.at(-1)).toContain('limit=50');
    expect(el.querySelectorAll('.row').length).toBe(50);
    expect(el.querySelector('.bar .muted')!.textContent).toContain('120 transações');
    expect([...el.querySelectorAll('app-pagination button')].map((b) => b.textContent!.trim())).toEqual(['‹', '1', '2', '3', '›']);
  });

  it('a página 3 é outra busca, com o resto', async () => {
    await render();
    const router = TestBed.inject(Router);
    [...el.querySelectorAll<HTMLButtonElement>('app-pagination button')].find((b) => b.textContent!.trim() === '3')!.click();
    await render();
    expect(router.url).toContain('pagina=3');
    expect(asked.at(-1)).toContain('offset=100');
    expect(el.querySelectorAll('.row').length).toBe(20);
    expect(el.querySelector('.row')!.textContent).toContain('Compra 101');
    expect(el.querySelector('.bar .muted')!.textContent).toContain('120 transações');
  });
});

/** Os atalhos do Mês (#627, etapa 5): `?categoria=<id>` e `?provisorios=1`, no mês. */
describe('tela Transações pelos atalhos do Mês', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<TransactionsPage>>;
  let searches: string[];

  async function render(): Promise<void> {
    for (let i = 0; i < 4; i++) {
      fixture.detectChanges();
      for (const req of http.match(() => true)) {
        const url = req.request.url;
        if (url === '/api/overview') req.flush(OVERVIEW);
        else if (url === '/api/accounts') req.flush([account({ id: 2, name: 'Mercado' })]);
        else if (url === '/api/connections') req.flush([]);
        else if (url === '/api/transactions/search') {
          searches.push(req.request.urlWithParams);
          req.flush(RESULT);
        } else if (url === '/api/accounts/options/tops') {
          req.flush(req.request.params.get('klass') === 'EXPENSE' ? [{ account: account({ id: 2, name: 'Mercado' }), children: 0 }] : []);
        } else if (url.startsWith('/api/accounts/options')) req.flush([]);
      }
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r, 5));
    }
    fixture.detectChanges();
  }

  async function open(inputs: Record<string, string>): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    searches = [];
    fixture = TestBed.createComponent(TransactionsPage);
    fixture.componentRef.setInput('period', '2026-08');
    for (const [k, v] of Object.entries(inputs)) fixture.componentRef.setInput(k, v);
    el = fixture.nativeElement;
    await render();
  }

  it('sem parâmetro, a busca do mês de sempre, sem chip', async () => {
    await open({});
    const last = searches.at(-1)!;
    expect(last).toContain('from=2026-08-01');
    expect(last).not.toContain('categoryId');
    expect(last).not.toContain('provisional');
    expect(el.querySelector('app-filter-chip')).toBeNull();
  });

  it('com ?categoria=, filtra a categoria no mês', async () => {
    await open({ categoria: '2' });
    const last = searches.at(-1)!;
    expect(last).toContain('categoryId=2');
    expect(last).toContain('from=2026-08-01');
    expect(last).toContain('to=2026-08-31');
    expect(el.querySelector<HTMLSelectElement>('.category-filter')!.value).toBe('2');
  });

  it('com ?provisorios=1, pede só as pendentes no banco, no mês, e mostra o chip', async () => {
    await open({ provisorios: '1' });
    const last = searches.at(-1)!;
    expect(last).toContain('provisional=true');
    expect(last).toContain('from=2026-08-01');
    expect(el.querySelector('app-filter-chip')!.textContent).toContain('Pendentes no banco');
  });

  it('com ?busca=, a busca já vem preenchida e vai ao servidor (o "Ver todas" do Explorar)', async () => {
    await open({ busca: 'mercado' });
    await new Promise((r) => setTimeout(r, 300));
    await render();
    expect(searches.at(-1)!).toContain('q=mercado');
    expect(searches.at(-1)!).toContain('from=2026-08-01');
    expect(el.querySelector<HTMLInputElement>('app-search-field input')!.value).toBe('mercado');
  });

  it('o × dos pendentes tira só esse filtro e fica no mês', async () => {
    await open({ provisorios: '1' });
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    el.querySelector<HTMLButtonElement>('app-filter-chip .chip-clear')!.click();
    expect(navigate).toHaveBeenCalledWith([], { queryParams: { provisorios: null }, queryParamsHandling: 'merge' });
  });
});
