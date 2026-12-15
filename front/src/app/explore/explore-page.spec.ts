import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, TestRequest, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { account, payeePage, transaction } from '../api/testing';
import { Overview, SearchRow } from '../api/types';
import { OverviewStore } from '../shared/overview-store';
import { valuesHidden } from '../shared/privacy';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { ExplorePage, remaining, sparkline } from './explore-page';

const OVERVIEW: Overview = {
  months: [{ period: '2026-09', coverage: 'COVERED' }],
  lastMonth: '2026-09',
  toReview: [],
  stale: [],
  divergences: [],
};

const MERCADO = account({ id: 10, name: 'Mercado' });
const FEIRA = account({ id: 20, name: 'Feira', parentId: 10 });

function row(id: number, name: string): SearchRow {
  return { transaction: transaction({ id, date: '2026-09-0' + ((id % 9) + 1) }), name, nameSource: 'MANUAL', payeeName: null };
}

/** As respostas de cada rota; um teste troca a de uma por `fail` para ela falhar. */
type Responses = Record<string, unknown>;

const FAIL = Symbol('falha');

function responses(): Responses {
  return {
    '/api/overview': OVERVIEW,
    '/api/connections': [],
    '/api/month/2026-09': { spent: { total: 4446.8, dayToDay: 4000 } },
    '/api/recurring': {
      committed: 300,
      items: [{ paidAmount: 100 }, { paidAmount: null }, { paidAmount: 50 }],
    },
    '/api/trends': {
      months: [
        { spent: { total: 100, dayToDay: 90 } },
        { spent: null },
        { spent: { total: 300, dayToDay: 200 } },
        { spent: { total: 200, dayToDay: 150 } },
      ],
    },
    '/api/net-worth': { total: 38240.5 },
    '/api/accounts/options/tops': [
      { account: MERCADO, children: 3 },
      { account: account({ id: 11, name: 'Lazer' }), children: 2 },
    ],
    '/api/rules': { items: [], total: 14, counts: { all: 14, off: 0, idle: 0, recent: 2 } },
    '/api/payees': { ...payeePage(), mergeCount: 3 },
    '/api/accounts/options/search': {
      hits: [
        { account: MERCADO, parent: null },
        { account: FEIRA, parent: MERCADO },
        { account: account({ id: 30, name: 'Mercado Pago', klass: 'ASSET', type: 'CHECKING', category: false }), parent: null },
      ],
      exact: true,
    },
    '/api/transactions/search': {
      spent: 0,
      total: 7,
      transactions: [1, 2, 3, 4, 5, 6, 7].map((id) => row(id, 'Mercado Bom Preço ' + id)),
    },
  };
}

describe('Explorar', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<ExplorePage>>;
  let answers: Responses;
  let asked: TestRequest[];

  async function render(): Promise<void> {
    for (let i = 0; i < 4; i++) {
      fixture.detectChanges();
      for (const req of http.match(() => true)) {
        asked.push(req);
        if (req.cancelled) continue;
        const body = answers[req.request.url];
        if (body === FAIL) req.flush('erro', { status: 500, statusText: 'erro' });
        else if (body !== undefined) req.flush(body);
      }
      await fixture.whenStable();
      await new Promise((r) => setTimeout(r, 5));
    }
    fixture.detectChanges();
  }

  async function open(): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(ExplorePage);
    el = fixture.nativeElement;
    await render();
  }

  async function search(term: string): Promise<void> {
    const input = el.querySelector<HTMLInputElement>('app-search-field input')!;
    input.value = term;
    input.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    // a busca espera a pausa da digitação
    await new Promise((r) => setTimeout(r, 300));
    await render();
  }

  const card = (label: string): HTMLElement =>
    [...el.querySelectorAll<HTMLElement>('app-explore-card')].find((c) => c.querySelector('.label')?.textContent?.trim() === label)!;
  const text = (label: string): string => card(label).textContent!.replace(/\s+/g, ' ').trim();

  beforeEach(() => {
    answers = responses();
    asked = [];
  });

  afterEach(() => valuesHidden.set(false));

  it('cada cartão mostra a informação da rota dele e leva à tela dele', async () => {
    await open();
    expect(text('Transações')).toContain('R$ 4.446,80');
    expect(text('Transações')).toContain('gasto em setembro');
    expect(text('Recorrentes')).toContain('Faltam R$ 150,00');
    expect(text('Recorrentes')).toContain('de R$ 300,00 este mês');
    expect(card('Tendências').querySelector('polyline')!.getAttribute('points')!.split(' ')).toHaveLength(3);
    expect(text('Contas')).toContain('R$ 38.240,50');
    expect(text('Contas')).toContain('Você tem hoje');
    expect(text('Categorias')).toContain('7 categorias');
    expect(text('Categorias')).toContain('em 2 grupos');
    expect(text('O que o Cofre aprendeu')).toContain('+2 regras esta semana');
    expect(text('O que o Cofre aprendeu')).toContain('Juntar? 3');

    const href = (label: string): string | null => card(label).querySelector('a')!.getAttribute('href');
    expect(href('Transações')).toBe('/transacoes/2026-09');
    expect(href('Recorrentes')).toBe('/recorrentes/2026-09');
    expect(href('Tendências')).toBe('/tendencias');
    expect(href('Contas')).toBe('/contas');
    expect(href('Categorias')).toBe('/categorias');
    expect(href('O que o Cofre aprendeu')).toBe('/aprendido');
    expect(el.querySelector('a[href="/sistema"]')).not.toBeNull();
  });

  it('sem limite grande: as regras e os favorecidos pedem uma linha só, e o recorrente e o mês são do último mês', async () => {
    await open();
    const params = (url: string) => asked.find((r) => r.request.url === url)!.request.params;
    expect(params('/api/rules').get('limit')).toBe('1');
    expect(params('/api/payees').get('limit')).toBe('1');
    expect(params('/api/recurring').get('period')).toBe('2026-09');
    expect(params('/api/trends').get('months')).toBe('6');
  });

  it('um cartão que falha mostra só o nome e não derruba os outros', async () => {
    answers['/api/net-worth'] = FAIL;
    answers['/api/rules'] = FAIL;
    await open();
    expect(text('Contas')).toBe('Contas');
    expect(card('Contas').querySelector('a')!.getAttribute('href')).toBe('/contas');
    expect(text('O que o Cofre aprendeu')).toBe('O que o Cofre aprendeu');
    expect(text('Transações')).toContain('R$ 4.446,80');
    expect(text('Categorias')).toContain('7 categorias');
  });

  it('enquanto a resposta não chega, o cartão mostra o esqueleto dele', async () => {
    delete answers['/api/net-worth'];
    await open();
    expect(card('Contas').querySelector('app-skeleton')).not.toBeNull();
    expect(card('Transações').querySelector('app-skeleton')).toBeNull();
  });

  it('com o olho fechado, os valores somem e as contagens ficam', async () => {
    await open();
    valuesHidden.set(true);
    fixture.detectChanges();
    expect(text('Transações')).not.toContain('4.446,80');
    expect(text('Transações')).toContain('••••');
    expect(text('Recorrentes')).not.toContain('150,00');
    expect(text('Contas')).not.toContain('38.240,50');
    expect(text('Categorias')).toContain('7 categorias');
    expect(text('O que o Cofre aprendeu')).toContain('+2 regras esta semana');
    expect(text('O que o Cofre aprendeu')).toContain('Juntar? 3');
  });

  it('"Faltam" nunca fica negativo', async () => {
    expect(remaining(100, [80, 50])).toBe(0);
    expect(remaining(100.3, [0.1, null, 0.2])).toBe(100);
    answers['/api/recurring'] = { committed: 100, items: [{ paidAmount: 130 }] };
    await open();
    expect(text('Recorrentes')).toContain('Faltam R$ 0,00');
  });

  it('sem regra nova na semana, o total; sem juntar, sem etiqueta', async () => {
    answers['/api/rules'] = { items: [], total: 1, counts: { all: 1, off: 0, idle: 0, recent: 0 } };
    answers['/api/payees'] = payeePage();
    await open();
    expect(card('O que o Cofre aprendeu').querySelector('.value')!.textContent!.trim()).toBe('1 regra');
    expect(card('O que o Cofre aprendeu').querySelector('app-tag')).toBeNull();
  });

  it('a mini linha desenha os meses com gasto, de ponta a ponta da caixa', () => {
    expect(sparkline([100])).toBe('');
    expect(sparkline([100, 300, 200])).toBe('2,26 60,2 118,14');
  });

  it('com menos de dois meses de gasto, a Tendências diz que é cedo e não desenha', async () => {
    answers['/api/trends'] = { months: [{ spent: null }, { spent: { total: 10, dayToDay: 5 } }] };
    await open();
    expect(text('Tendências')).toContain('Ainda cedo para a linha do gasto');
    expect(card('Tendências').querySelector('svg')).toBeNull();
  });

  it('a busca acha a categoria sem acento e mostra até 5 transações do mês', async () => {
    await open();
    await search('mercado');
    const query = asked.find((r) => r.request.url === '/api/transactions/search')!.request.params;
    expect(query.get('q')).toBe('mercado');
    expect(query.get('from')).toBe('2026-09-01');
    expect(query.get('to')).toBe('2026-09-30');
    expect(asked.find((r) => r.request.url === '/api/accounts/options/search')!.request.params.get('q')).toBe('mercado');

    const categories = [...el.querySelectorAll<HTMLAnchorElement>('nav a.row')];
    expect(categories.map((a) => a.querySelector('.name')!.textContent!.trim())).toEqual(['Mercado', 'Mercado › Feira']);
    expect(categories[1].getAttribute('href')).toBe('/transacoes/2026-09?categoria=20');
    expect(el.querySelectorAll('button.tx')).toHaveLength(5);
    // os cartões saem enquanto há termo
    expect(el.querySelector('app-explore-card')).toBeNull();
  });

  it('"Ver todas" leva às Transações com o termo', async () => {
    await open();
    await search('mercado');
    const all = el.querySelector<HTMLAnchorElement>('a.see-all')!;
    expect(all.textContent).toContain('Ver todas as 7 em Transações');
    expect(all.getAttribute('href')).toBe('/transacoes/2026-09?busca=mercado');
  });

  it('tocar numa transação achada abre a folha dela', async () => {
    await open();
    await search('mercado');
    const drawer = TestBed.inject(TransactionDrawerStore);
    const openSpy = vi.spyOn(drawer, 'open');
    el.querySelectorAll<HTMLButtonElement>('button.tx')[1].click();
    expect(openSpy).toHaveBeenCalledWith(2, [1, 2, 3, 4, 5]);
  });

  it('sem nada achado, diz e sugere parte do nome', async () => {
    answers['/api/accounts/options/search'] = { hits: [], exact: false };
    answers['/api/transactions/search'] = { spent: 0, total: 0, transactions: [] };
    await open();
    await search('zzz');
    expect(el.querySelector('.nothing')!.textContent).toContain('Nada encontrado para “zzz”');
  });

  it('uma busca que falha diz isso, e a próxima busca sai', async () => {
    answers['/api/transactions/search'] = FAIL;
    await open();
    await search('mercado');
    expect(el.querySelector('.nothing')!.textContent).toContain('Não deu para buscar agora');
    answers = responses();
    await search('feira');
    expect(el.querySelectorAll('button.tx')).toHaveLength(5);
  });

  it('as Contas mostram o sinal quando o que você tem é negativo', async () => {
    answers['/api/net-worth'] = { total: -1500 };
    await open();
    expect(card('Contas').querySelector('.value')!.textContent!.trim()).toBe('−R$ 1.500,00');
  });

  it('a visão geral nova (sincronização, desfazer) pede os cartões de novo', async () => {
    await open();
    // uma cópia: o mesmo objeto não conta como visão geral nova
    answers['/api/overview'] = { ...OVERVIEW };
    answers['/api/net-worth'] = { total: 10 };
    answers['/api/month/2026-09'] = { spent: { total: 99, dayToDay: 90 } };
    TestBed.inject(OverviewStore).refresh();
    await render();
    expect(text('Contas')).toContain('R$ 10,00');
    expect(text('Transações')).toContain('R$ 99,00');
  });

  it('o Sistema com a última sincronização e o "Sincronizar agora" quando há conexão', async () => {
    answers['/api/connections'] = [{ id: 1, lastSyncAt: '2026-09-30T12:00:00Z' }];
    await open();
    const system = el.querySelector('.system')!;
    expect(system.textContent).toContain('Última sincronização');
    expect(system.querySelector('button.sync')!.textContent).toContain('Sincronizar agora');
  });
});
