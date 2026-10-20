import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';

import { Overview } from '../../api/types';
import { AccountPage } from '../../account/account-page';
import { OverviewStore } from '../../overview/overview-store';
import { RecurringPage } from '../../recurring/recurring-page';
import { MonthPage } from '../../transaction/month-page';
import { TransactionsPage } from '../../transaction/transactions-page';
import { TrendsPage } from '../../trend/trends-page';

const NO_DATA: Overview = { months: [], lastMonth: null, toReview: [], stale: [], divergences: [] };
const NET_WORTH = { date: '2026-10-10', assets: 0, liabilities: 0, total: 0, accounts: [] };
const RECURRING = { period: '2026-10', months: [], items: [], dismissed: [], committed: 0, dailySpent: 0 };

/** O Cofre sem nenhum dado: toda tela leva à conexão pelo mesmo estado vazio, com o mesmo botão. */
describe('estado vazio de quem não tem dado do banco', () => {
  const screens: [string, Type<unknown>][] = [
    ['Início', AccountPage],
    ['Mês', MonthPage],
    ['Tendências', TrendsPage],
    ['Recorrentes', RecurringPage],
    ['Transações', TransactionsPage],
  ];

  for (const [name, page] of screens) {
    it(`${name}: o botão Conectar o banco, em accent, vai a Sistema › Conexão`, async () => {
      TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])] });
      const http = TestBed.inject(HttpTestingController);
      const fixture = TestBed.createComponent(page);
      TestBed.inject(OverviewStore).refresh();

      for (let i = 0; i < 4; i++) {
        fixture.detectChanges();
        for (const req of http.match(() => true)) {
          const url = req.request.url;
          if (url === '/api/overview') req.flush(NO_DATA);
          else if (url === '/api/net-worth') req.flush(NET_WORTH);
          else if (url === '/api/recurring') req.flush(RECURRING);
          else if (url === '/api/accounts' || url === '/api/connections') req.flush([]);
        }
        await fixture.whenStable();
      }
      fixture.detectChanges();

      const el: HTMLElement = fixture.nativeElement;
      expect(el.querySelectorAll('app-no-bank-data')).toHaveLength(1);
      const button = el.querySelector('app-no-bank-data a.btn')!;
      expect(button.textContent!.trim()).toBe('Conectar o banco');
      expect(button.classList).toContain('btn-accent');
      expect(button.getAttribute('href')).toBe('/sistema#conexao');
      expect(el.querySelector('app-no-bank-data .title')!.textContent!.trim()).toBe(
        name === 'Início' ? 'O Cofre trabalha para você' : 'Ainda sem dados do banco',
      );
    });
  }
});
