import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { AccountActivity, NetWorth, Receivables } from '../api/types';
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

const MONTHS: AccountActivity['months'] = [
  { period: '2026-08', opening: 0, income: 0, outflow: 0, closing: 0, coverage: 'NONE' },
  { period: '2026-09', opening: 100, income: 500, outflow: 200, closing: 400, coverage: 'COVERED' },
  { period: '2026-10', opening: 400, income: 600, outflow: 0, closing: 1000, coverage: 'PARTIAL' },
];

const ACTIVITY: AccountActivity = {
  accountId: 1,
  balance: 1000,
  balanceWithPending: 1000,
  lastAnchor: null,
  coverage: [],
  days: [],
  months: MONTHS,
  highlights: [],
};

const NO_DEBTS: Receivables = { total: 0, debtors: [] };

const EMPTY: NetWorth = { date: '2026-10-10', assets: 0, liabilities: 0, total: 0, accounts: [] };

/** As Contas (#646; eram o Início, ADR-0029): só a conta; sem conta, a história uma vez. */
describe('Contas', () => {
  let harness: RouterTestingHarness;
  let http: HttpTestingController;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([{ path: 'contas', component: AccountPage }])],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create();
  });

  afterEach(() => http.match(() => true));

  async function open(
    netWorth: NetWorth,
    receivables: Receivables = NO_DEBTS,
    activity: AccountActivity = { ...ACTIVITY, months: [] },
  ): Promise<HTMLElement> {
    await harness.navigateByUrl('/contas');
    http.expectOne('/api/net-worth').flush(netWorth);
    http.expectOne('/api/receivables').flush(receivables);
    harness.detectChanges();
    await harness.fixture.whenStable();
    http.match('/api/accounts/1/activity').forEach((r) => r.flush(activity));
    harness.detectChanges();
    await harness.fixture.whenStable();
    return harness.routeNativeElement!;
  }

  it('abre direto na conta, sem o ciclo nem os capítulos numerados', async () => {
    const el = await open(NET_WORTH);

    expect(el.querySelector('h1')!.textContent).toContain('Contas');
    expect(el.querySelector('.lead')!.textContent).toBe('Quanto você tem e como a conta anda.');
    expect(el.textContent).toContain('Você tem hoje');
    expect(el.querySelector('app-cycle-block')).toBeNull();
    expect(el.textContent).not.toContain('Para onde foi');
    expect(el.textContent).not.toMatch(/\b[1-5] ·/);
  });

  it('não pede o ciclo à API', async () => {
    await open(NET_WORTH);

    http.expectNone('/api/cycle');
  });

  it('primeiro uso: a história em cinco capítulos e a conexão com o banco', async () => {
    const el = await open(EMPTY);

    expect(el.querySelector('.first-use .title')!.textContent).toBe('O Cofre trabalha para você');
    expect([...el.querySelectorAll('.story li')].map((li) => li.querySelector('b')!.textContent)).toEqual(STORY.map((c) => c.title));
    expect(STORY).toHaveLength(5);
    expect(el.querySelector('.first-use a.btn')!.getAttribute('href')).toBe('/sistema#conexao');
  });
  it('sem devedores, o bloco A receber não aparece', async () => {
    const el = await open(NET_WORTH);

    expect(el.querySelector('.receivables')).toBeNull();
  });

  it('com devedores, lista cada um com o valor e o total, e liga às transações da conta dele', async () => {
    const el = await open(NET_WORTH, {
      total: 45,
      debtors: [
        { accountId: 9, name: 'Ana e Bruno', balance: 55, lastMovement: '2026-10-03' },
        { accountId: 10, name: 'Carla', balance: -10, lastMovement: null },
      ],
    });

    const rows = Array.from(el.querySelectorAll('.debtor'));
    expect(rows).toHaveLength(2);
    expect(rows[0].textContent).toContain('Ana e Bruno');
    expect(rows[0].textContent).toContain('te deve');
    expect(rows[0].textContent).toContain('03/10');
    expect(rows[0].textContent).toContain('55,00');
    expect(rows[0].getAttribute('href')).toBe('/transacoes?conta=9');
    expect(rows[1].textContent).toContain('você deve a Carla');
    expect(rows[1].textContent).toContain('10,00');
    expect(rows[1].textContent).not.toContain('−');
    expect(el.querySelector('.receivables-total')!.textContent).toContain('45,00');
    expect(el.querySelector('.worth')!.textContent).not.toContain('45,00');
  });

  it('na tabela de meses, o nome de cada mês com dado abre o Mês; o sem dados não é link', async () => {
    const el = await open(NET_WORTH, NO_DEBTS, ACTIVITY);

    const rows = Array.from(el.querySelectorAll('.ledger-row'));
    expect(rows).toHaveLength(3);
    const months = rows.map((r) => r.querySelector('.month')!);
    expect(months[0].tagName).toBe('A');
    expect(months[0].getAttribute('href')).toBe('/mes/2026-10');
    expect(months[1].getAttribute('href')).toBe('/mes/2026-09');
    expect(months[2].tagName).toBe('SPAN');
    expect(rows[2].querySelector('a')).toBeNull();
  });
});
