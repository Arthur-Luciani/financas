import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';

import { NetWorth } from '../api/types';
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

/** O Início (ADR-0029): só a conta; sem conta, a história uma vez. */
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

  async function open(netWorth: NetWorth): Promise<HTMLElement> {
    await harness.navigateByUrl('/inicio');
    http.expectOne('/api/net-worth').flush(netWorth);
    harness.detectChanges();
    await harness.fixture.whenStable();
    return harness.routeNativeElement!;
  }

  it('abre direto na conta, sem o ciclo nem os capítulos numerados', async () => {
    const el = await open(NET_WORTH);

    expect(el.querySelector('h1')!.textContent).toContain('Início');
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
});
