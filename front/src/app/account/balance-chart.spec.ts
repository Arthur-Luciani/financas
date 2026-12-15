import { TestBed } from '@angular/core/testing';

import { AccountActivity } from '../api/types';
import { BalanceChart, hasGapBetween, pointAt } from './balance-chart';

describe('curva do saldo', () => {
  it('a linha quebra só quando há mês sem cobertura no meio', () => {
    const missing = new Set(['2026-07']);
    expect(hasGapBetween('2026-06-30', '2026-08-03', missing)).toBe(true);
    expect(hasGapBetween('2026-08-31', '2026-09-02', missing)).toBe(false);
    expect(hasGapBetween('2026-06-10', '2026-06-20', missing)).toBe(false);
    expect(hasGapBetween('2025-12-31', '2026-01-05', new Set(['2025-12']))).toBe(false);
    expect(hasGapBetween('2025-11-30', '2026-01-05', new Set(['2025-12']))).toBe(true);
  });

  it('o dia sob o dedo é o último com saldo até ali; antes do primeiro, o primeiro', () => {
    const points = [{ x: 0 }, { x: 100 }, { x: 250 }];
    expect(pointAt(points, -5)).toBe(points[0]);
    expect(pointAt(points, 99)).toBe(points[0]);
    expect(pointAt(points, 100)).toBe(points[1]);
    expect(pointAt(points, 999)).toBe(points[2]);
    expect(pointAt([], 10)).toBeNull();
  });
});

describe('curva do saldo no toque', () => {
  const days: AccountActivity['days'] = [
    { date: '2026-09-01', balance: 100 },
    { date: '2026-09-15', balance: 400 },
    { date: '2026-10-05', balance: 1000 },
  ];
  const months: AccountActivity['months'] = [
    { period: '2026-09', opening: 100, income: 500, outflow: 200, closing: 400, coverage: 'COVERED' },
    { period: '2026-10', opening: 400, income: 600, outflow: 0, closing: 1000, coverage: 'COVERED' },
  ];

  function render(): HTMLElement {
    const fixture = TestBed.createComponent(BalanceChart);
    fixture.componentRef.setInput('days', days);
    fixture.componentRef.setInput('months', months);
    fixture.componentRef.setInput('highlights', [
      { transactionId: 7, date: '2026-10-05', name: 'Salário', amount: 600, extraordinary: false },
    ]);
    fixture.detectChanges();
    return fixture.nativeElement as HTMLElement;
  }

  /** O jsdom não tem PointerEvent: um MouseEvent com o nome e o tipo do ponteiro faz o papel. */
  function pointer(type: string, clientX: number, pointerType: string): Event {
    const event = new MouseEvent(type, { clientX, bubbles: true });
    Object.defineProperty(event, 'pointerType', { value: pointerType });
    return event;
  }

  it('tocar no gráfico mostra o saldo do dia tocado, e soltar o dedo o deixa à vista', () => {
    const host = render();
    const svg = host.querySelector('svg')!;
    expect(host.querySelector('.tip')).toBeNull();

    svg.dispatchEvent(pointer('pointerdown', 700, 'touch'));
    TestBed.tick();
    expect(host.querySelector('.tip-date')?.textContent).toContain('05/10');
    expect(host.querySelector('.tip-balance')?.textContent).toContain('1.000,00');
    expect(host.querySelector('.tip-move')?.textContent).toContain('Salário');

    svg.dispatchEvent(pointer('pointerleave', 700, 'touch'));
    TestBed.tick();
    expect(host.querySelector('.tip')).not.toBeNull();
  });

  it('o mouse que sai apaga o dia', () => {
    const host = render();
    const svg = host.querySelector('svg')!;
    svg.dispatchEvent(pointer('pointermove', 10, 'mouse'));
    TestBed.tick();
    expect(host.querySelector('.tip-date')?.textContent).toContain('01/09');
    svg.dispatchEvent(pointer('pointerleave', 10, 'mouse'));
    TestBed.tick();
    expect(host.querySelector('.tip')).toBeNull();
  });
});
