import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { account } from '../api/testing';
import { Month, MonthLine, Overview } from '../api/types';
import { MonthPage } from './month-page';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';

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

  describe('as setas na lista por categoria', () => {
    function press(target: Element, key: string): KeyboardEvent {
      const e = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true });
      target.dispatchEvent(e);
      return e;
    }

    it('→ expande, ← fecha e ↓ desce para as transações', async () => {
      const bar = el.querySelector<HTMLButtonElement>('.bar-btn')!;
      expect(bar.getAttribute('aria-expanded')).toBe('false');

      expect(press(bar, 'ArrowRight').defaultPrevented).toBe(true);
      await render();
      expect(bar.getAttribute('aria-expanded')).toBe('true');
      expect(el.querySelectorAll('.tx').length).toBe(2);

      bar.focus();
      press(bar, 'ArrowDown');
      expect(document.activeElement).toBe(el.querySelectorAll('.tx')[0]);

      press(el.querySelectorAll('.tx')[0], 'ArrowLeft');
      expect(document.activeElement).toBe(bar);

      press(bar, 'ArrowLeft');
      await render();
      expect(bar.getAttribute('aria-expanded')).toBe('false');
      expect(el.querySelectorAll('.tx').length).toBe(0);
    });

    it('clicar numa transação deixa o foco na lista, e ↑/↓ trocam o painel como em qualquer linha', async () => {
      const store = TestBed.inject(TransactionDrawerStore);
      const bar = el.querySelector<HTMLButtonElement>('.bar-btn')!;
      press(bar, 'ArrowRight');
      await render();
      const rows = el.querySelectorAll<HTMLElement>('.tx');
      rows[0].focus();
      rows[0].click();
      await render();
      await Promise.resolve();
      expect(store.transactionId()).toBe(10);
      expect(document.activeElement).toBe(rows[0]);

      press(rows[0], 'ArrowDown');
      await render();
      expect(document.activeElement).toBe(rows[1]);
      expect(store.transactionId()).toBe(11);

      press(rows[1], 'ArrowLeft');
      await render();
      expect(document.activeElement).toBe(bar);
      expect(store.transactionId()).toBe(11);
      store.close();
    });

    it('↑ volta para a linha anterior e nas pontas não faz nada', async () => {
      const bar = el.querySelector<HTMLButtonElement>('.bar-btn')!;
      press(bar, 'ArrowRight');
      await render();
      const second = el.querySelectorAll<HTMLElement>('.tx')[1];
      second.focus();

      press(second, 'ArrowUp');
      expect(document.activeElement).toBe(el.querySelectorAll('.tx')[0]);

      bar.focus();
      press(bar, 'ArrowUp');
      expect(document.activeElement).toBe(bar);
    });
  });

  /** Registra em que linha (por texto) o `scrollIntoView` foi chamado. */
  function trackScroll(): { calls: { text: string; options: unknown }[]; restore: () => void } {
    const original = Element.prototype.scrollIntoView;
    const calls: { text: string; options: unknown }[] = [];
    Element.prototype.scrollIntoView = vi.fn(function (this: Element, options?: unknown) {
      calls.push({ text: this.textContent ?? '', options });
    });
    return { calls, restore: () => (Element.prototype.scrollIntoView = original) };
  }

  it('trocar com ↑/↓ rola a lista para a linha aberta; o clique não rola', async () => {
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();
    const store = TestBed.inject(TransactionDrawerStore);
    const scroll = trackScroll();

    el.querySelectorAll<HTMLButtonElement>('.tx')[0].click();
    await render();
    expect(scroll.calls).toEqual([]);

    store.open(11, [10, 11], true);
    await render();
    expect(scroll.calls.length).toBe(1);
    expect(scroll.calls[0].text).toContain('Feirinha');
    expect(scroll.calls[0].options).toEqual({ block: 'nearest', behavior: 'smooth' });
    scroll.restore();
    store.close();
  });
});
