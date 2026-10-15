import { Routes } from '@angular/router';

import { CategoriesPage } from './category/categories-page';
import { AccountPage } from './account/account-page';
import { ActivityPage } from './history/activity-page';
import { PayeesPage } from './payee/payees-page';
import { RecurringPage } from './recurring/recurring-page';
import { ReviewPage } from './review/review-page';
import { MonthPage } from './transaction/month-page';
import { TransactionsPage } from './transaction/transactions-page';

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
  // carregadas sob demanda: telas de ajuste, fora do caminho do dia a dia
  { path: 'regras', loadComponent: () => import('./rule/rules-page').then((m) => m.RulesPage), title: 'Regras' },
  { path: 'conexoes', loadComponent: () => import('./connection/connections-page').then((m) => m.ConnectionsPage), title: 'Conexões' },
  { path: 'atividade', component: ActivityPage, title: 'Atividade' },
  // o QR do endereço do Tailscale (I2): aberta pela bandeja e pelos Ajustes
  { path: 'celular', loadComponent: () => import('./system/phone-page').then((m) => m.PhonePage), title: 'Abrir no celular' },
  // a versão e a atualização pelo app (I3)
  { path: 'sobre', loadComponent: () => import('./system/about-page').then((m) => m.AboutPage), title: 'Sobre' },
  // catálogo de componentes (referência, fora do menu)
  { path: 'componentes', loadComponent: () => import('./shared/ui/components-page').then((m) => m.ComponentsPage), title: 'Componentes' },
  { path: 'transacoes', component: TransactionsPage, title: 'Transações' },
  { path: 'transacoes/:period', component: TransactionsPage, title: 'Transações' },
  { path: 'recorrentes', component: RecurringPage, title: 'Recorrentes' },
  { path: 'recorrentes/:period', component: RecurringPage, title: 'Recorrentes' },
  { path: '**', redirectTo: 'conta' },
];
