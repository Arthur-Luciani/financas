import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { CoverageLevel } from '../api/types';
import { OverviewStore } from '../overview/overview-store';
import { MonthSwitcher } from './month-switcher';

@Component({
  imports: [MonthSwitcher],
  template: `<app-month-switcher base="/mes" [current]="current()" />`,
})
class Host {
  readonly current = signal<string | null>('2026-10');
}

/** Os meses de nov/2025 a out/2026; fevereiro sem dados e outubro parcial. */
const MONTHS = [
  '2025-11',
  '2025-12',
  '2026-01',
  '2026-02',
  '2026-03',
  '2026-04',
  '2026-05',
  '2026-06',
  '2026-07',
  '2026-08',
  '2026-09',
  '2026-10',
].map((period) => ({
  period,
  coverage: (period === '2026-02' ? 'NONE' : period === '2026-10' ? 'PARTIAL' : 'COVERED') as CoverageLevel,
}));

describe('seletor de meses', () => {
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<Host>>;

  function render(months = MONTHS): void {
    TestBed.inject(OverviewStore).overview.set({ months, lastMonth: months.at(-1)!.period, toReview: [], stale: [], divergences: [] });
    fixture.detectChanges();
  }

  beforeEach(() => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
    fixture = TestBed.createComponent(Host);
    el = fixture.nativeElement;
  });

  it('os 6 últimos meses viram botões, e os anteriores ficam numa lista por ano, do mais novo ao mais antigo', () => {
    render();

    expect([...el.querySelectorAll('a')].map((a) => a.textContent!.trim())).toEqual([
      'Maio/2026',
      'Junho/2026',
      'Julho/2026',
      'Agosto/2026',
      'Setembro/2026',
      'Outubro/2026',
    ]);
    const groups = [...el.querySelectorAll('optgroup')];
    expect(groups.map((g) => g.label)).toEqual(['2026', '2025']);
    expect([...groups[0].querySelectorAll('option')].map((o) => o.textContent!.trim())).toEqual([
      'Abril',
      'Março',
      'Fevereiro · sem dados',
      'Janeiro',
    ]);
    expect([...groups[1].querySelectorAll('option')].map((o) => o.value)).toEqual(['2025-12', '2025-11']);
  });

  it('escolher um mês anterior leva a ele', () => {
    render();
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);

    const select = el.querySelector('select')!;
    select.value = '2025-12';
    select.dispatchEvent(new Event('change'));

    expect(navigate).toHaveBeenCalledWith(['/mes', '2025-12']);
  });

  it('no mês anterior aberto, a lista mostra ele', () => {
    fixture.componentInstance.current.set('2026-01');
    render();

    expect(el.querySelector('select')!.value).toBe('2026-01');
    expect(el.querySelector('a.on')).toBeNull();
  });

  it('com até 6 meses, só os botões', () => {
    render(MONTHS.slice(-4));

    expect(el.querySelectorAll('a').length).toBe(4);
    expect(el.querySelector('select')).toBeNull();
  });
});
