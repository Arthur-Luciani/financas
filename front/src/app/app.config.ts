import { ApplicationConfig, Injectable, inject, isDevMode, provideBrowserGlobalErrorListeners } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { provideHttpClient } from '@angular/common/http';
import { provideServiceWorker } from '@angular/service-worker';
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
// desliza (#144). Entre as abas do celular, o conteúdo desliza na ordem delas (#643).

import { routes } from './app.routes';
import { screenMove } from './shared/navigation';
import { Viewport } from './shared/viewport';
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

/** A marca no `<html>` que escolhe o deslizar das abas em `styles/motion.css` (#643). */
const TAB_MOVE = 'data-aba-vt';

/**
 * Escolhe a transição da troca de tela (`screenMove`): na mesma tela (a mesma rota, com outro mês), pula; entre as
 * abas do celular, marca o `<html>` com o sentido, para o conteúdo deslizar com o topo e a barra parados, e tira a
 * marca no fim; no resto, deixa o cruzamento. Roda num contexto de injeção (o roteador garante).
 */
export function skipOnSameScreen({ transition, from, to }: ViewTransitionInfo): void {
  const phone = inject(Viewport).phone();
  const move = screenMove(firstSegment(from), firstSegment(to), leaf(from).routeConfig === leaf(to).routeConfig, phone);
  // toda troca começa limpando a marca de uma troca entre abas que ainda não terminou: senão esta deslizaria também
  const mine = ++tabMoves;
  const root = typeof document === 'undefined' ? null : document.documentElement;
  root?.removeAttribute(TAB_MOVE);
  if (move === 'none') {
    transition.skipTransition();
    return;
  }
  if (move === 'cross' || root === null) {
    return;
  }
  root.setAttribute(TAB_MOVE, move === 'forward' ? 'direita' : 'esquerda');
  // a transição pulada por uma troca seguinte termina depois que a seguinte marcou: só a última tira a marca
  const clear = (): void => {
    if (mine === tabMoves) {
      root.removeAttribute(TAB_MOVE);
    }
  };
  transition.finished.then(clear, clear);
}

/** Conta as trocas entre abas, para a que terminou não tirar a marca da que começou depois. */
let tabMoves = 0;

function firstSegment(route: ActivatedRouteSnapshot): string {
  return leaf(route).pathFromRoot.flatMap((r) => r.url)[0]?.path ?? '';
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
    // o app instalável (ADR-0023, item 1): o service worker guarda só a casca, nunca a API; fora do build
    // de produção, não existe
    provideServiceWorker('ngsw-worker.js', { enabled: !isDevMode(), registrationStrategy: 'registerWhenStable:30000' }),
  ],
};
