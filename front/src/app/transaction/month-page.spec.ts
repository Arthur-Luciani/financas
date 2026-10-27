import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { account } from '../api/testing';
import { Month, MonthLine, Overview } from '../api/types';
import { MonthPage } from './month-page';
import { TransactionDrawerStore } from './transaction-drawer';

const FEIRA = account({ id: 2, name: 'Feira' });

const OVERVIEW: Overview = {
  months: [{ period: '2026-08', coverage: 'COVERED' }],
  lastMonth: '2026-08',
  toReview: [],
  stale: [],
  divergences: [],
};

function line(over: Partial<MonthLine> & { transactionId: number; name: string }): MonthLine {
  return { date: '2026-08-04', amount: 40, extraordinary: false, provisional: false, note: null, channel: null, ...over };
}

const MONTH: Month = {
  period: '2026-08',
  coverage: 'COVERED',
  spent: { total: 92, dayToDay: 92 },
  income: 0,
  left: -92,
  pendingCount: 0,
  provisionalCount: 0,
  spending: [
    {
      accountId: 2,
      totals: { total: 92, dayToDay: 92 },
      parts: [
        {
          accountId: null,
          totals: { total: 92, dayToDay: 92 },
          lines: [
            line({ transactionId: 10, name: 'Açougue', amount: 80, channel: 'DEBIT', note: 'churrasco' }),
            line({ transactionId: 11, name: 'Feirinha', amount: 12, date: '2026-08-06' }),
          ],
        },
      ],
    },
  ],
  incomes: [],
};

/** A tela Mês montada, com o HTTP simulado. */
describe('tela Mês', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<MonthPage>>;

  function answer(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (url === '/api/overview') req.flush(OVERVIEW);
      else if (url === '/api/accounts') req.flush([FEIRA]);
      else if (url === '/api/connections') req.flush([]);
      else if (url === '/api/month/2026-08') req.flush(MONTH);
    }
  }

  async function render(): Promise<void> {
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      answer();
      await fixture.whenStable();
    }
    fixture.detectChanges();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MonthPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    await render();
  });

  it('a linha mostra o meio antes do nome e a anotação', async () => {
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();

    const rows = [...el.querySelectorAll('.tx')];
    expect(rows.length).toBe(2);
    expect(rows[0].querySelector('.tx-payee')!.textContent!.trim()).toBe('Débito · Açougue');
    expect(rows[0].querySelector('.tx-note')!.textContent).toContain('churrasco');
    expect(rows[1].querySelector('.tx-payee')!.textContent!.trim()).toBe('Feirinha');
    expect(rows[1].querySelector('.tx-note')).toBeNull();
  });

  it('abrir passa os ids na ordem da tela e marca a linha aberta', async () => {
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();
    const store = TestBed.inject(TransactionDrawerStore);

    el.querySelectorAll<HTMLButtonElement>('.tx')[1].click();
    await render();

    expect(store.transactionId()).toBe(11);
    expect(store.ids()).toEqual([10, 11]);
    const rows = el.querySelectorAll('.tx');
    expect(rows[0].classList).not.toContain('active');
    expect(rows[1].classList).toContain('active');
    store.close();
  });
});
