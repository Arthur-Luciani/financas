import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';

import { CategoriesPage } from './category/categories-page';
import { AccountPage } from './account/account-page';
import { ActivityPage } from './history/activity-page';
import { StatementsPage } from './statement/statements-page';
import { PayeesPage } from './payee/payees-page';
import { RecurringPage } from './recurring/recurring-page';
import { ReviewPage } from './review/review-page';
import { ImportDialogStore } from './statement/import-dialog';
import { MonthPage } from './transaction/month-page';
import { TransactionsPage } from './transaction/transactions-page';

export const routes: Routes = [
  // a pagina inicial e a Conta: quanto ha, e dali para onde foi
  { path: '', pathMatch: 'full', redirectTo: 'conta' },
  // sem :period, o Mes abre no ultimo mes importado
  { path: 'mes', component: MonthPage, title: 'Mês' },
  { path: 'mes/:period', component: MonthPage, title: 'Mês' },
  // sem :period, a janela termina no ultimo mes importado (ADR-0013); carregada sob demanda
  { path: 'tendencias', loadComponent: () => import('./trend/trends-page').then((m) => m.TrendsPage), title: 'Tendências' },
  { path: 'tendencias/:period', loadComponent: () => import('./trend/trends-page').then((m) => m.TrendsPage), title: 'Tendências' },
  // sem :period, a revisao vai para o primeiro mes pendente
  { path: 'revisar', component: ReviewPage, title: 'Revisar' },
  { path: 'revisar/:period', component: ReviewPage, title: 'Revisar' },
  { path: 'conta', component: AccountPage, title: 'Conta' },
  { path: 'categorias', component: CategoriesPage, title: 'Categorias' },
  { path: 'favorecidos', component: PayeesPage, title: 'Favorecidos' },
  // carregada sob demanda: e uma tela de ajuste, fora do caminho do dia a dia
  { path: 'regras', loadComponent: () => import('./rule/rules-page').then((m) => m.RulesPage), title: 'Regras' },
  { path: 'atividade', component: ActivityPage, title: 'Atividade' },
  // catalogo de componentes (referencia, fora do menu)
  { path: 'componentes', loadComponent: () => import('./shared/ui/components-page').then((m) => m.ComponentsPage), title: 'Componentes' },
  { path: 'extratos', component: StatementsPage, title: 'Extratos' },
  { path: 'transacoes', component: TransactionsPage, title: 'Transações' },
  { path: 'transacoes/:period', component: TransactionsPage, title: 'Transações' },
  { path: 'recorrentes', component: RecurringPage, title: 'Recorrentes' },
  { path: 'recorrentes/:period', component: RecurringPage, title: 'Recorrentes' },
  // links antigos: /importar abre o modal por cima do Mes
  {
    path: 'importar',
    canActivate: [
      () => {
        inject(ImportDialogStore).open();
        return inject(Router).parseUrl('/mes');
      },
    ],
    children: [],
  },
  { path: '**', redirectTo: 'conta' },
];
