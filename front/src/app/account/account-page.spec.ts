import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { ACCOUNTS, MERCADO } from '../api/testing';
import { Cycle, NetWorth } from '../api/types';
import { AccountPage, STORY } from './account-page';

const NET_WORTH: NetWorth = {
  date: '2026-10-10',
  assets: 1000,
  liabilities: 0,
  total: 1000,
  accounts: [
    {
      accountId: 1,
      name: 'Banco Santander',
      klass: 'ASSET',
      type: 'CHECKING',
      closedOn: null,
      balance: 1000,
      balanceWithPending: 1000,
      lastAnchor: null,
      coverage: [],
    },
  ],
};

const EMPTY: NetWorth = { date: '2026-10-10', assets: 0, liabilities: 0, total: 0, accounts: [] };

function cycle(over: Partial<Cycle> = {}): Cycle {
  const now = new Date().toISOString();
  return {
    state: 'PENDING',
    batchId: 7,
    lastNewsAt: now,
    lastSyncAt: now,
    arrived: 9,
    classified: 7,
    leftForYou: 2,
    missing: 2,
    learned: [
      {
        kind: 'DEFAULT_CATEGORY',
        at: now,
        rule: null,
        payeeId: 4,
        payeeName: 'Mercado Bom Preço',
        accountId: MERCADO.id,
        joinedName: null,
      },
    ],
    learnedTotal: 3,
    ...over,
  };
}

/** O Início (ADR-0027, item 3): o ciclo no topo, depois "Para onde foi"; sem conta, a história uma vez. */
describe('Início', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'inicio', component: AccountPage }])],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.match(() => true));

  async function open(netWorth: NetWorth, c: Cycle): Promise<HTMLElement> {
    await harness.navigateByUrl('/inicio');
    http.expectOne('/api/net-worth').flush(netWorth);
    http.expectOne('/api/cycle').flush(c);
    harness.detectChanges();
    // o bloco do ciclo carrega as contas para escrever as categorias do aprendido
    http.match((r) => r.url === '/api/accounts').forEach((r) => r.flush(ACCOUNTS));
    harness.detectChanges();
    await harness.fixture.whenStable();
    return harness.routeNativeElement!;
  }

  it('com pendência: a frase, os capítulos e "Revisar agora" no 3', async () => {
    const el = await open(NET_WORTH, cycle());

    expect(el.querySelector('h1')!.textContent).toContain('Início');
    expect(el.querySelector('.headline')!.textContent).toBe('Chegaram 9 transações hoje. Classifiquei 7 sozinho. Faltam 2 para você.');
    const chapters = [...el.querySelectorAll('.chapters li')];
    expect(chapters.map((c) => c.querySelector('.count')!.textContent!.trim())).toEqual(['9', '7', '2', '3']);
    expect(chapters[2].classList).toContain('pending');
    expect(chapters[2].querySelector('a')!.getAttribute('href')).toBe('/revisar');
    expect(chapters[3].querySelector('a')!.getAttribute('href')).toBe('/aprendido');
    expect(el.querySelector('.learned li')!.textContent).toBe('Mercado Bom Preço vai sempre para Mercado.');
    expect(el.textContent).toContain('5 · Para onde foi');
    expect(el.textContent).toContain('Você tem hoje');
  });

  it('em dia: nada para você', async () => {
    const el = await open(NET_WORTH, cycle({ state: 'UP_TO_DATE', classified: 9, leftForYou: 0, missing: 0, learned: [], learnedTotal: 0 }));

    expect(el.querySelector('.headline')!.textContent).toBe('Chegaram 9 transações hoje e classifiquei todas.');
    expect(el.querySelector('.chapters li.pending')).toBeNull();
    expect(el.querySelector('.chapters')!.textContent).toContain('nada para você ✓');
    expect(el.querySelector('.learned')).toBeNull();
  });

  it('nada novo: desde quando', async () => {
    const yesterday = new Date(Date.now() - 24 * 3600_000);
    yesterday.setHours(21, 4);
    const el = await open(
      NET_WORTH,
      cycle({ state: 'NOTHING_NEW', lastNewsAt: yesterday.toISOString(), classified: 9, leftForYou: 0, missing: 0 }),
    );

    expect(el.querySelector('.headline')!.textContent).toBe('Nada novo do banco desde ontem, 21:04.');
    expect(el.querySelector('.chapters li .count')!.textContent!.trim()).toBe('0');
  });

  it('sem novidade nenhuma ainda, sem o bloco do ciclo', async () => {
    const el = await open(NET_WORTH, cycle({ state: 'NONE', batchId: null, lastNewsAt: null, arrived: 0, classified: 0, leftForYou: 0, missing: 0 }));

    expect(el.querySelector('app-cycle-block')).toBeNull();
    expect(el.textContent).toContain('Você tem hoje');
  });

  it('primeiro uso: a história em cinco capítulos e a conexão com o banco', async () => {
    const el = await open(EMPTY, cycle({ state: 'NONE', batchId: null, lastNewsAt: null, arrived: 0, classified: 0, leftForYou: 0, missing: 0 }));

    expect(el.querySelector('.first-use .title')!.textContent).toBe('O Cofre trabalha para você');
    expect([...el.querySelectorAll('.story li')].map((li) => li.querySelector('b')!.textContent)).toEqual(STORY.map((c) => c.title));
    expect(STORY).toHaveLength(5);
    expect(el.querySelector('.first-use a.btn')!.getAttribute('href')).toBe('/sistema#conexao');
  });
});
