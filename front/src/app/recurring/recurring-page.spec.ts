import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { account } from '../api/testing';
import { Overview, Recurring, RecurringItem } from '../api/types';
import { OverviewStore } from '../shared/overview-store';
import { RecurringPage } from './recurring-page';

const ACCOUNTS = [account({ id: 3, name: 'Futebol' })];

const OVERVIEW: Overview = {
  months: [
    { period: '2026-08', coverage: 'COVERED' },
    { period: '2026-09', coverage: 'COVERED' },
  ],
  lastMonth: '2026-09',
  toReview: [],
  stale: [],
  divergences: [],
};

function item(over: Partial<RecurringItem> & { groupKey: string; name: string }): RecurringItem {
  return {
    categoryId: null,
    latestTransactionId: 1,
    typicalAmount: 55,
    months: ['2026-08', '2026-09'],
    confident: true,
    paidAmount: 55,
    paidOn: '2026-09-10',
    occurrences: [
      { transactionId: 1, date: '2026-08-10', amount: 55, name: over.name },
      { transactionId: 2, date: '2026-09-10', amount: 55, name: over.name },
    ],
    ...over,
  };
}

const RECURRING: Recurring = {
  period: '2026-09',
  months: ['2026-08', '2026-09'],
  items: [
    item({ groupKey: 'rule:1', name: 'Mensalidade', categoryId: 3, latestTransactionId: 11 }),
    item({ groupKey: 'payee:3', name: 'Pendente', latestTransactionId: null }),
    item({ groupKey: 'payee:2', name: 'Aula', latestTransactionId: 12 }),
  ],
  dismissed: [],
  committed: 110,
  dailySpent: 500,
};

/** A tela Recorrentes montada, com o HTTP simulado. */
describe('tela Recorrentes', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<RecurringPage>>;

  async function render(): Promise<void> {
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      for (const req of http.match(() => true)) {
        const url = req.request.url;
        if (url === '/api/overview') req.flush(OVERVIEW);
        else if (url === '/api/accounts') req.flush(ACCOUNTS);
        else if (url === '/api/connections') req.flush([]);
        else if (url === '/api/recurring') req.flush(RECURRING);
      }
      await fixture.whenStable();
    }
    fixture.detectChanges();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RecurringPage);
    fixture.componentRef.setInput('period', '2026-09');
    el = fixture.nativeElement;
    // no app, quem carrega o resumo geral é o componente raiz
    TestBed.inject(OverviewStore).refresh();
    await render();
  });

  it('cada recorrente mostra a categoria; o pendente, "Sem categoria"', () => {
    const cats = [...el.querySelectorAll('.who .cat')].map((c) => c.textContent!.replace(/\s+/g, ' ').trim());
    expect(cats.length).toBe(3);
    expect(cats[0]).toMatch(/^Futebol · 2 vezes/);
    expect(cats[1]).toMatch(/^Sem categoria · 2 vezes/);
  });

  it('abre a última ocorrência no painel com a lista dos recorrentes: ↑ e ↓ andam por ela, e a linha aberta fica marcada (#472)', async () => {
    // o serviço do painel é o da página (importá-lo da pasta da transação cruzaria a fronteira das telas)
    const drawer = fixture.componentInstance['drawer'];
    const rows = () => [...el.querySelectorAll<HTMLElement>('.row')];
    rows()[0].querySelector<HTMLButtonElement>('.who')!.click();
    await render();
    expect(drawer.transactionId()).toBe(11);
    // o recorrente sem ocorrência para abrir fica de fora
    expect(drawer.ids()).toEqual([11, 12]);
    expect(rows().map((r) => r.classList.contains('active'))).toEqual([true, false, false]);

    // o ↓ do painel abre a do recorrente de baixo
    drawer.open(12, drawer.ids(), true);
    await render();
    expect(rows().map((r) => r.classList.contains('active'))).toEqual([false, false, true]);
    drawer.close();
  });
});

/** `?categoria=<id>`: o atalho da categoria aberta no Mês (#627, etapa 5). */
describe('tela Recorrentes por categoria', () => {
  const LAZER = account({ id: 9, name: 'Lazer' });
  const FUTEBOL = account({ id: 3, name: 'Futebol', parentId: 9 });
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<RecurringPage>>;

  async function render(): Promise<void> {
    for (let i = 0; i < 4; i++) {
      fixture.detectChanges();
      for (const req of http.match(() => true)) {
        const url = req.request.url;
        if (url === '/api/overview') req.flush(OVERVIEW);
        else if (url === '/api/accounts') req.flush([LAZER, FUTEBOL]);
        else if (url === '/api/connections') req.flush([]);
        else if (url === '/api/recurring') req.flush(RECURRING);
      }
      await fixture.whenStable();
    }
    fixture.detectChanges();
  }

  async function open(categoria?: string): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(RecurringPage);
    fixture.componentRef.setInput('period', '2026-09');
    if (categoria !== undefined) fixture.componentRef.setInput('categoria', categoria);
    el = fixture.nativeElement;
    TestBed.inject(OverviewStore).refresh();
    await render();
  }

  const names = (): string[] => [...el.querySelectorAll('.who .name')].map((n) => n.textContent!.replace(/\s+/g, ' ').trim());

  it('sem parâmetro, todos e nenhum chip', async () => {
    await open();
    expect(names()).toEqual(['Mensalidade', 'Pendente', 'Aula']);
    expect(el.querySelector('app-filter-chip')).toBeNull();
  });

  it('com a categoria, só os dela, com o chip', async () => {
    await open('3');
    expect(names()).toEqual(['Mensalidade']);
    expect(el.querySelector('app-filter-chip')!.textContent).toContain('Lazer › Futebol');
  });

  it('a categoria de topo inclui as subcategorias', async () => {
    await open('9');
    expect(names()).toEqual(['Mensalidade']);
  });

  it('sem recorrente na categoria, diz isso', async () => {
    await open('77');
    expect(names()).toEqual([]);
    expect(el.textContent).toContain('Nenhum recorrente em');
  });

  it('o × tira o filtro e fica no mês', async () => {
    await open('3');
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
    el.querySelector<HTMLButtonElement>('app-filter-chip .chip-clear')!.click();
    expect(navigate).toHaveBeenCalledWith([], { queryParams: { categoria: null }, queryParamsHandling: 'merge' });
  });
});
