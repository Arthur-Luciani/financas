import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

import { EmptyState } from './empty-state';

/**
 * O estado vazio de quem ainda não tem dado do banco: o mesmo título, o mesmo botão (a ação que
 * resolve, em `accent`) e o mesmo destino (Sistema › Conexão) em toda tela. O texto projetado diz só
 * o que a tela mostraria quando o dado chegar.
 */
@Component({
  selector: 'app-no-bank-data',
  imports: [RouterLink, EmptyState],
  template: `
    <app-empty-state [title]="title()">
      <ng-content />
      <a emptyActions class="btn btn-accent" routerLink="/sistema" fragment="conexao">Conectar o banco</a>
    </app-empty-state>
  `,
  styles: `
    :host {
      display: block;
    }
  `,
})
export class NoBankData {
  readonly title = input<string>('Ainda sem dados do banco');
}
