import { Routes } from '@angular/router';

import { CategoriesPage } from './category/categories-page';
import { ImportPage } from './statement/import-page';
import { ReviewPage } from './review/review-page';
import { MonthPage } from './transaction/month-page';

export const routes: Routes = [
  { path: '', pathMatch: 'full', redirectTo: 'importar' },
  { path: 'importar', component: ImportPage },
  { path: 'revisar', component: ReviewPage },
  { path: 'mes', component: MonthPage },
  { path: 'mes/:period', component: MonthPage },
  { path: 'categorias', component: CategoriesPage },
  { path: '**', redirectTo: 'importar' },
];
