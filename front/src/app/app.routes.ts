import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';

import { CategoriesPage } from './category/categories-page';
import { ActivityPage } from './history/activity-page';
import { StatementsPage } from './statement/statements-page';
import { ComponentsPage } from './shared/ui/components-page';
import { PayeesPage } from './payee/payees-page';
import { RecurringPage } from './recurring/recurring-page';
import { ReviewPage } from './review/review-page';
import { ImportDialogStore } from './statement/import-dialog';
import { MonthPage } from './transaction/month-page';
import { TransactionsPage } from './transaction/transactions-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'mes' },
  // sem :period, o Mes abre no ultimo mes importado
  { path: 'mes', component: MonthPage },
  { path: 'mes/:period', component: MonthPage },
  // sem :period, a revisao vai para o primeiro mes pendente
  { path: 'revisar', component: ReviewPage },
  { path: 'revisar/:period', component: ReviewPage },
  { path: 'categorias', component: CategoriesPage },
  { path: 'favorecidos', component: PayeesPage },
  { path: 'atividade', component: ActivityPage },
  // catalogo de componentes (referencia, fora do menu)
  { path: 'componentes', component: ComponentsPage },
  { path: 'extratos', component: StatementsPage },
  { path: 'transacoes', component: TransactionsPage },
  { path: 'transacoes/:period', component: TransactionsPage },
  { path: 'recorrentes', component: RecurringPage },
  { path: 'recorrentes/:period', component: RecurringPage },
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
  { path: '**', redirectTo: 'mes' },
];
