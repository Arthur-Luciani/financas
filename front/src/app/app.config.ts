import { ApplicationConfig, Injectable, inject, provideBrowserGlobalErrorListeners } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { provideHttpClient } from '@angular/common/http';
import { RouterStateSnapshot, TitleStrategy, provideRouter, withComponentInputBinding, withViewTransitions } from '@angular/router';

// withComponentInputBinding: parametros de rota (:period) chegam como inputs dos componentes.
// withViewTransitions: a troca de tela cruza suave (o navegador anima; sem suporte, troca seco).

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

export const appConfig: ApplicationConfig = {
  providers: [
    provideBrowserGlobalErrorListeners(),
    provideHttpClient(),
    provideRouter(routes, withComponentInputBinding(), withViewTransitions()),
    { provide: TitleStrategy, useClass: CofreTitleStrategy },
  ],
};
