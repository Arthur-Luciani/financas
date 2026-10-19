import { inject } from '@angular/core';
import { Router, Routes, UrlTree } from '@angular/router';

import { CategoriesPage } from './category/categories-page';
import { AccountPage } from './account/account-page';
import { PayeesPage } from './payee/payees-page';
import { RecurringPage } from './recurring/recurring-page';
import { ReviewPage } from './review/review-page';
import type { SystemSection } from './system/system-page';
import { MonthPage } from './transaction/month-page';
import { TransactionsPage } from './transaction/transactions-page';

/** As telas que viraram seção do Sistema (ADR-0027, item 2) levam a ela: nenhum destino se perde. */
function toSystem(section: SystemSection): () => UrlTree {
  return () => inject(Router).createUrlTree(['/sistema'], { fragment: section });
}

export const routes: Routes = [
  // a página inicial é a Conta: quanto há, e dali para onde foi
  { path: '', pathMatch: 'full', redirectTo: 'conta' },
  // sem :period, o Mês abre no último mês com dado
  { path: 'mes', component: MonthPage, title: 'Mês' },
  { path: 'mes/:period', component: MonthPage, title: 'Mês' },
  // sem :period, a janela termina no último mês fechado com dado (R5); carregada sob demanda
  { path: 'tendencias', loadComponent: () => import('./trend/trends-page').then((m) => m.TrendsPage), title: 'Tendências' },
  { path: 'tendencias/:period', loadComponent: () => import('./trend/trends-page').then((m) => m.TrendsPage), title: 'Tendências' },
  // sem :period, a revisão vai para o primeiro mês pendente
  { path: 'revisar', component: ReviewPage, title: 'Revisar' },
  { path: 'revisar/:period', component: ReviewPage, title: 'Revisar' },
  // sem :accountId, a primeira conta acompanhada
  { path: 'conta', component: AccountPage, title: 'Conta' },
  { path: 'conta/:accountId', component: AccountPage, title: 'Conta' },
  { path: 'categorias', component: CategoriesPage, title: 'Categorias' },
  { path: 'favorecidos', component: PayeesPage, title: 'Favorecidos' },
  // carregadas sob demanda: fora do caminho do dia a dia
  { path: 'regras', loadComponent: () => import('./rule/rules-page').then((m) => m.RulesPage), title: 'Regras' },
  // o Cofre como programa: conexão, celular, versão e histórico, numa página (ADR-0027)
  { path: 'sistema', loadComponent: () => import('./system/system-page').then((m) => m.SystemPage), title: 'Sistema' },
  { path: 'conexoes', redirectTo: toSystem('conexao') },
  // a bandeja do Cofre instalado abre /celular (installer/tray/DomusTray.cs)
  { path: 'celular', redirectTo: toSystem('celular') },
  { path: 'sobre', redirectTo: toSystem('versao') },
  { path: 'atividade', redirectTo: toSystem('historico') },
  // catálogo de componentes (referência, fora do menu)
  { path: 'componentes', loadComponent: () => import('./shared/ui/components-page').then((m) => m.ComponentsPage), title: 'Componentes' },
  { path: 'transacoes', component: TransactionsPage, title: 'Transações' },
  { path: 'transacoes/:period', component: TransactionsPage, title: 'Transações' },
  { path: 'recorrentes', component: RecurringPage, title: 'Recorrentes' },
  { path: 'recorrentes/:period', component: RecurringPage, title: 'Recorrentes' },
  { path: '**', redirectTo: 'conta' },
];
