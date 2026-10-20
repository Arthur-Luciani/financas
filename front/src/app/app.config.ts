import { ApplicationConfig, Injectable, inject, provideBrowserGlobalErrorListeners } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { provideHttpClient } from '@angular/common/http';
import {
  ActivatedRouteSnapshot,
  RouterStateSnapshot,
  TitleStrategy,
  ViewTransitionInfo,
  provideRouter,
  withComponentInputBinding,
  withViewTransitions,
} from '@angular/router';

// withComponentInputBinding: parametros de rota (:period) chegam como inputs dos componentes.
// withViewTransitions: a troca de tela cruza suave (o navegador anima; sem suporte, troca seco). Na
// mesma tela (só o mês ou um filtro muda), não cruza: o conteúdo troca no lugar e o seletor de meses
// desliza (#144).

import { routes } from './app.routes';
import { AppMode } from './system/app-mode';

/** Titulo da aba do navegador: "Transações · Cofre" (na demonstração, "Transações · Cofre · Demonstração"). */
@Injectable()
class CofreTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);
  private readonly mode = inject(AppMode);

  override updateTitle(snapshot: RouterStateSnapshot): void {
    const page = this.buildTitle(snapshot);
    const app = this.mode.demo() ? AppMode.DEMO_TITLE : 'Cofre';
    this.title.setTitle(page ? `${page} · ${app}` : app);
  }
}

/** Pula a transição quando a navegação fica na mesma tela (a mesma rota, com outro mês). */
export function skipOnSameScreen({ transition, from, to }: ViewTransitionInfo): void {
  if (leaf(from).routeConfig === leaf(to).routeConfig) {
    transition.skipTransition();
  }
}

function leaf(route: ActivatedRouteSnapshot): ActivatedRouteSnapshot {
  return route.firstChild ? leaf(route.firstChild) : route;
}

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(),
    provideRouter(routes, withComponentInputBinding(), withViewTransitions({ onViewTransitionCreated: skipOnSameScreen })),
    { provide: TitleStrategy, useClass: CofreTitleStrategy },
  ],
};
