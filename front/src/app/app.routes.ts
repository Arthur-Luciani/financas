import { inject } from '@angular/core';
import { Router, Routes } from '@angular/router';

import { CategoriesPage } from './category/categories-page';
import { ReviewPage } from './review/review-page';
import { SoonPage } from './shared/soon-page';
import { ImportDialogStore } from './statement/import-dialog';
import { MonthPage } from './transaction/month-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'mes' },
  // sem :period, o Mes abre no ultimo mes importado
  { path: 'mes', component: MonthPage },
  { path: 'mes/:period', component: MonthPage },
  // sem :period, a revisao vai para o primeiro mes pendente
  { path: 'revisar', component: ReviewPage },
  { path: 'revisar/:period', component: ReviewPage },
  { path: 'categorias', component: CategoriesPage },
  {
    path: 'transacoes',
    component: SoonPage,
    data: {
      title: 'Transações',
      text: 'Todas as transações do mês, com busca por favorecido ou valor e filtros por categoria. Chega na próxima etapa.',
    },
  },
  {
    path: 'recorrentes',
    component: SoonPage,
    data: {
      title: 'Recorrentes',
      text: 'O app vai detectar sozinho o que se repete todo mês (mensalidade do futebol, assinaturas) e mostrar quanto do mês já está comprometido. É uma visão à parte, que não soma de novo no total.',
    },
  },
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
