import { inject } from '@angular/core';
import { RedirectFunction, Router, Routes, UrlMatcher, UrlTree } from '@angular/router';

import { CategoriesPage } from './category/categories-page';
import { AccountPage } from './account/account-page';
import { RecurringPage } from './recurring/recurring-page';
import type { SystemSection } from './system/system-page';
import { MonthPage } from './transaction/month-page';
import { TransactionsPage } from './transaction/transactions-page';
import { Viewport } from './shared/viewport';

/** A página inicial: no celular, o Mês (#627, a aba de abrir); no computador, as Contas. */
const toStart: RedirectFunction = () => (inject(Viewport).phone() ? '/mes' : '/contas');

/**
 * A Conta virou o Início (ADR-0027, item 3), e o Início virou Contas (#646): `/conta`, `/inicio` e os dois com
 * `:accountId` levam às Contas, com a conta.
 */
const toAccounts: RedirectFunction = ({ params }) => {
  const accountId = params['accountId'] as string | undefined;
  return inject(Router).createUrlTree(accountId ? ['/contas', accountId] : ['/contas']);
};

/**
 * Favorecidos e Regras viraram O que o Cofre aprendeu (ADR-0027, item 4): `/regras?favorecido=N` abre o
 * favorecido; `/regras` sem ele, todas as regras na ordem em que valem.
 */
function toPayee(payee: string | undefined): UrlTree {
  return inject(Router).createUrlTree(['/aprendido'], payee ? { queryParams: { favorecido: payee } } : {});
}
const toLearned: RedirectFunction = ({ queryParams }) => toPayee(queryParams['favorecido']);
const toAllRules: RedirectFunction = ({ queryParams }) =>
  queryParams['favorecido'] ? toPayee(queryParams['favorecido']) : inject(Router).createUrlTree(['/aprendido/regras']);

/** As telas que viraram seção do Sistema (ADR-0027, item 2) levam a ela: nenhum destino se perde. */
function toSystem(section: SystemSection): () => UrlTree {
  return () => inject(Router).createUrlTree(['/sistema'], { fragment: section });
}

/**
 * `/mes` e `/mes/2026-08` numa rota só, com o `:period` opcional: trocar de mês reaproveita a tela, que
 * continua mostrando o mês anterior até o novo chegar, sem voltar ao esqueleto (#144).
 */
function withPeriod(path: string): UrlMatcher {
  return (segments) => {
    if (segments.length === 0 || segments.length > 2 || segments[0].path !== path) {
      return null;
    }
    return { consumed: segments, posParams: segments.length === 2 ? { period: segments[1] } : undefined };
  };
}

export const routes: Routes = [
  // a página inicial são as Contas (o patrimônio e o saldo de cada conta); no celular, o Mês
  { path: '', pathMatch: 'full', redirectTo: toStart },
  // sem :period, o Mês abre no último mês com dado
  { matcher: withPeriod('mes'), component: MonthPage, title: 'Mês' },
  // sem :period, a janela termina no último mês fechado com dado (R5); carregada sob demanda
  { matcher: withPeriod('tendencias'), loadComponent: () => import('./trend/trends-page').then((m) => m.TrendsPage), title: 'Tendências' },
  // sem :period, a revisão vai para o primeiro mês pendente
  { path: 'revisar', loadComponent: () => import('./review/review-page').then((m) => m.ReviewPage), title: 'Revisar' },
  { path: 'revisar/:period', loadComponent: () => import('./review/review-page').then((m) => m.ReviewPage), title: 'Revisar' },
  // sem :accountId, a primeira conta acompanhada
  { path: 'contas', component: AccountPage, title: 'Contas' },
  { path: 'contas/:accountId', component: AccountPage, title: 'Contas' },
  { path: 'inicio', pathMatch: 'full', redirectTo: toAccounts },
  { path: 'inicio/:accountId', redirectTo: toAccounts },
  { path: 'conta', pathMatch: 'full', redirectTo: toAccounts },
  { path: 'conta/:accountId', redirectTo: toAccounts },
  { path: 'categorias', component: CategoriesPage, title: 'Categorias' },
  // carregadas sob demanda: fora do caminho do dia a dia
  { path: 'aprendido', loadComponent: () => import('./learned/learned-page').then((m) => m.LearnedPage), title: 'O que o Cofre aprendeu' },
  { path: 'aprendido/regras', loadComponent: () => import('./rule/rules-page').then((m) => m.RulesPage), title: 'Todas as regras' },
  { path: 'favorecidos', redirectTo: toLearned },
  { path: 'regras', redirectTo: toAllRules },
  // o Cofre como programa: conexão, celular, versão e histórico, numa página (ADR-0027)
  { path: 'sistema', loadComponent: () => import('./system/system-page').then((m) => m.SystemPage), title: 'Sistema' },
  { path: 'conexoes', redirectTo: toSystem('conexao') },
  // a bandeja do Cofre instalado abre /celular (installer/tray/DomusTray.cs)
  { path: 'celular', redirectTo: toSystem('celular') },
  { path: 'sobre', redirectTo: toSystem('versao') },
  { path: 'atividade', redirectTo: toSystem('historico') },
  // o Explorar do celular (#627); existe também no computador, para um link do celular aberto no PC não cair nas Contas
  { path: 'explorar', loadComponent: () => import('./explore/explore-page').then((m) => m.ExplorePage), title: 'Explorar' },
  // catálogo de componentes (referência, fora do menu)
  { path: 'componentes', loadComponent: () => import('./shared/ui/components-page').then((m) => m.ComponentsPage), title: 'Componentes' },
  { matcher: withPeriod('transacoes'), component: TransactionsPage, title: 'Transações' },
  { matcher: withPeriod('recorrentes'), component: RecurringPage, title: 'Recorrentes' },
  { path: '**', redirectTo: toStart },
];
