import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { account } from '../api/testing';
import { Month, MonthLine, Overview, Trends } from '../api/types';
import { MonthPage } from './month-page';
import { TransactionDrawerStore } from '../shared/transaction-drawer-store';
import { fakeViewport } from '../shared/viewport.testing';
import { OverviewStore } from '../shared/overview-store';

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

/** Os atalhos do Mês (#627, etapa 5): links para telas que já existem, nas duas larguras. */
describe('tela Mês, os atalhos', () => {
  let http: HttpTestingController;
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<MonthPage>>;
  let month: Month;
  let overview: Overview;
  let recurringAsked: number;
  let viewport: ReturnType<typeof fakeViewport>;
  let recurring: object;

  const RECURRING = {
    period: '2026-08',
    months: ['2026-07', '2026-08'],
    committed: 80,
    dailySpent: 92,
    dismissed: [],
    items: [
      {
        groupKey: 'acougue',
        name: 'Açougue',
        categoryId: 2,
        latestTransactionId: 10,
        typicalAmount: 80,
        months: ['2026-07', '2026-08'],
        confident: true,
        paidAmount: 80,
        paidOn: '2026-08-04',
        occurrences: [
          { transactionId: 3, date: '2026-07-04', amount: 80, name: 'Açougue' },
          { transactionId: 10, date: '2026-08-04', amount: 80, name: 'Açougue' },
        ],
      },
    ],
  };

  const COMPARISON = { last: 92, average: 40, baseMonths: 5, diff: 52, change: 1.3, isNew: false, relevant: true };
  const TRENDS: Trends = {
    to: '2026-08',
    months: [
      {
        period: '2026-08',
        coverage: 'COVERED',
        inProgress: false,
        spent: null,
        income: null,
        left: null,
        pendingCount: 0,
        provisionalCount: 0,
      },
    ],
    categories: [{ accountId: 2, values: [], total: COMPARISON, dayToDay: COMPARISON, parts: [], payees: [] }],
  };

  function answer(): void {
    for (const req of http.match(() => true)) {
      const url = req.request.url;
      if (url === '/api/overview') req.flush({ ...overview });
      else if (url === '/api/accounts') req.flush([FEIRA]);
      else if (url === '/api/connections') req.flush([]);
      else if (url === '/api/month/2026-08') req.flush(month);
      else if (url === '/api/recurring') {
        recurringAsked++;
        expect(req.request.params.get('period')).toBe('2026-08');
        req.flush(recurring);
      } else if (url === '/api/trends') req.flush(TRENDS);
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

  async function open(over: Partial<Month> = {}, ov: Partial<Overview> = {}, phone = false): Promise<void> {
    month = { ...MONTH, ...over };
    overview = { ...OVERVIEW, ...ov };
    recurringAsked = 0;
    recurring = RECURRING;
    viewport = fakeViewport(phone);
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), viewport.provider],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MonthPage);
    fixture.componentRef.setInput('period', '2026-08');
    el = fixture.nativeElement;
    // a casca é quem carrega a visão geral (as pendências do mês vêm dela)
    TestBed.inject(OverviewStore).refresh();
    await render();
  }

  function href(text: string): string | null {
    const link = [...el.querySelectorAll('a')].find((a) => a.textContent!.includes(text));
    return link ? link.getAttribute('href') : null;
  }

  it('"Fora do normal" leva a Tendências do mês', async () => {
    await open();
    expect(el.querySelector('.highlights')!.textContent).toContain('Feira');
    expect(href('Ver tendências')).toBe('/tendencias/2026-08');
  });

  it('o aviso de pendentes no banco leva a Transações só com eles', async () => {
    await open({ provisionalCount: 2 });
    expect(el.querySelector('.provisional-note')!.textContent).toContain('2 lançamentos ainda estão pendentes');
    expect(href('Ver os pendentes')).toBe('/transacoes/2026-08?provisorios=1');
  });

  it('o mês incompleto leva à conexão com o banco', async () => {
    await open({ coverage: 'PARTIAL' });
    expect(href('Ver a conexão')).toBe('/sistema#conexao');
  });

  it('as pendências levam à Revisar do mês', async () => {
    await open({}, { toReview: [{ period: '2026-08', count: 3, outflow: 50 }] });
    expect(href('Revisar agora')).toBe('/revisar/2026-08');
  });

  it('sem avisos, nenhum atalho deles', async () => {
    await open();
    expect(href('Ver os pendentes')).toBeNull();
    expect(href('Ver a conexão')).toBeNull();
    expect(href('Revisar agora')).toBeNull();
  });

  it('a categoria aberta leva a Transações filtradas, e só ela pede os recorrentes, uma vez por mês', async () => {
    await open();
    expect(recurringAsked).toBe(0);
    expect(href('Ver em Transações')).toBeNull();

    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();
    expect(href('Ver em Transações')).toBe('/transacoes/2026-08?categoria=2');
    expect(recurringAsked).toBe(1);

    // fechar e abrir de novo não pede outra vez
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();
    expect(recurringAsked).toBe(1);
  });

  it('a etiqueta "recorrente" só nas linhas que estão nas ocorrências, e com ela o atalho Recorrentes', async () => {
    await open();
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();

    const rows = el.querySelectorAll('.tx');
    expect(rows[0].querySelector('.tx-recurring')?.textContent).toBe('recorrente');
    expect(rows[1].querySelector('.tx-recurring')).toBeNull();
    expect(href('Recorrentes')).toBe('/recorrentes/2026-08?categoria=2');
  });

  it('o recorrente de outra categoria dá a etiqueta, mas não o atalho (lá ele não apareceria)', async () => {
    await open();
    recurring = { ...RECURRING, items: [{ ...RECURRING.items[0], categoryId: 99 }] };
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();
    expect(el.querySelectorAll('.tx-recurring').length).toBe(1);
    expect(href('Recorrentes')).toBeNull();
  });

  it('uma mudança na visão geral (correção, desfazer, sincronização) pede os recorrentes de novo', async () => {
    await open();
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();
    expect(recurringAsked).toBe(1);

    TestBed.inject(OverviewStore).refresh();
    await render();
    expect(recurringAsked).toBe(2);
  });

  it('sem linha recorrente na categoria, nada de etiqueta nem do atalho Recorrentes', async () => {
    await open({
      spending: [
        {
          ...MONTH.spending[0],
          parts: [{ ...MONTH.spending[0].parts[0], lines: [line({ transactionId: 11, name: 'Feirinha', amount: 92 })] }],
        },
      ],
    });
    el.querySelector<HTMLButtonElement>('.bar-btn')!.click();
    await render();
    expect(el.querySelector('.tx-recurring')).toBeNull();
    expect(href('Recorrentes')).toBeNull();
    expect(href('Ver em Transações')).toBe('/transacoes/2026-08?categoria=2');
  });

  it('no celular, o resumo compacto: o dia a dia, o que sobrou no mês e a faixa, com o livro-caixa recolhido (#646)', async () => {
    await open({ income: 200, left: 108 }, {}, true);
    expect(el.querySelector('.totals')).toBeNull();
    const summary = el.querySelector('.phone-summary')!.textContent!.replace(/\s+/g, ' ');
    expect(summary).toContain('Gasto do dia a dia');
    expect(summary).toContain('R$ 92,00');
    expect(summary).toContain('Sobrou no mês');
    expect(summary).toContain('+R$ 108,00');
    expect(el.querySelector('.phone-summary .stack')).not.toBeNull();
    // o livro-caixa começa fechado
    const toggle = el.querySelector<HTMLButtonElement>('.ledger-toggle')!;
    expect(toggle.textContent).toContain('Livro-caixa do mês');
    expect(toggle.getAttribute('aria-expanded')).toBe('false');
    expect(el.querySelector('.phone-ledger')).toBeNull();
  });

  it('no celular, o que sobrou fica verde quando sobrou', async () => {
    await open({ income: 200, left: 108 }, {}, true);
    expect(el.querySelector('.summary-left-value')!.classList).toContain('money-inflow');
  });

  it('no celular, o que faltou fica na tinta, com o sinal', async () => {
    await open({ income: 0, left: -92 }, {}, true);
    expect(el.querySelector('.summary-left-value')!.textContent).toContain('−R$ 92,00');
    expect(el.querySelector('.summary-left-value')!.classList).not.toContain('money-inflow');
  });

  it('no celular, o livro-caixa abre e fecha no toque, com as entradas por categoria', async () => {
    await open({ income: 200, left: 108 }, {}, true);
    const toggle = el.querySelector<HTMLButtonElement>('.ledger-toggle')!;
    toggle.click();
    fixture.detectChanges();
    expect(toggle.getAttribute('aria-expanded')).toBe('true');
    const ledger = [...el.querySelectorAll('.phone-ledger .ledger-row:not(.sub) span:first-child')].map((e) => e.textContent!.trim());
    expect(ledger).toEqual(['Fora da rotina', 'Total do mês', 'Entradas', 'Sobrou no dia a dia', 'Sobrou com o fora da rotina']);
    toggle.click();
    fixture.detectChanges();
    expect(el.querySelector('.phone-ledger')).toBeNull();
  });

  it('no celular, as categorias vêm antes do "Fora do normal"', async () => {
    await open({}, {}, true);
    const order = [...el.querySelectorAll('.phone-summary, .categories, .highlights')].map((e) => e.className.split(' ').at(-1));
    expect(order).toEqual(['phone-summary', 'categories', 'highlights']);
  });

  it('no celular, a categoria tem o quadrado pintado na cor dela, sem inicial, e a fatia ao lado do nome', async () => {
    await open({}, {}, true);
    const square = el.querySelector<HTMLElement>('.phone-bar .cat-square')!;
    expect(square.style.background).toBe('var(--chart-1)');
    expect(square.textContent).toBe('');
    expect(el.querySelector('.phone-bar .share-chip')!.textContent).toBe('100%');
    expect(el.querySelector<HTMLElement>('.phone-bar')!.style.getPropertyValue('--cat')).toBe('var(--chart-1)');
  });

  it('no celular, a pendência é uma linha que leva à Revisar do mês', async () => {
    await open({}, { toReview: [{ period: '2026-08', count: 3, outflow: 50 }] }, true);
    expect(el.querySelector('.task-card')).toBeNull();
    const pending = el.querySelector('.pend-line')!.textContent!.replace(/\s+/g, ' ');
    expect(pending).toContain('3');
    expect(pending).toContain('para revisar em agosto');
    expect(pending).toContain('R$ 50,00 sem categoria');
    expect(href('Revisar →')).toBe('/revisar/2026-08');
  });

  it('no computador, a ordem e o layout de sempre', async () => {
    await open();
    expect(el.querySelector('.totals')).not.toBeNull();
    expect(el.querySelector('.phone-summary')).toBeNull();
    expect(el.querySelector('.cat-square')).toBeNull();
    expect(el.querySelector('.task-card, .pend-line')).toBeNull();
    // no computador, o "Fora do normal" continua antes das categorias
    const order = [...el.querySelectorAll('.categories, .highlights')].map((e) => e.className.split(' ').at(-1));
    expect(order).toEqual(['highlights', 'categories']);
  });
});
