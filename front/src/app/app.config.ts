import { ApplicationConfig, Injectable, inject, provideBrowserGlobalErrorListeners } from '@angular/core';
import { Title } from '@angular/platform-browser';
import { provideHttpClient } from '@angular/common/http';
import { RouterStateSnapshot, TitleStrategy, provideRouter, withComponentInputBinding, withViewTransitions } from '@angular/router';

// withComponentInputBinding: parametros de rota (:period) chegam como inputs dos componentes.
// withViewTransitions: a troca de tela cruza suave (o navegador anima; sem suporte, troca seco).

import { routes } from './app.routes';

/** Titulo da aba do navegador: "Transações · Cofre". */
@Injectable()
class CofreTitleStrategy extends TitleStrategy {
  private readonly title = inject(Title);

  override updateTitle(snapshot: RouterStateSnapshot): void {
    const page = this.buildTitle(snapshot);
    this.title.setTitle(page ? `${page} · Cofre` : 'Cofre');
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
