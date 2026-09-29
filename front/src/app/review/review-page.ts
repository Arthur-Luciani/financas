import { Component } from '@angular/core';
import { RouterLink } from '@angular/router';

/** Passo 2: fila de revisao. Placeholder ate a proxima fatia (categorias + regras). */
@Component({
  selector: 'app-review-page',
  imports: [RouterLink],
  template: `
    <div class="page-step">Passo 2 de 3</div>
    <h1>Revisar</h1>
    <p class="lead">
      A fila de revisão, com categoria em um clique e regras aprendidas, é a próxima etapa. Por enquanto,
      importe o extrato e confira as transações no <a routerLink="/mes">Mês</a>.
    </p>
  `,
})
export class ReviewPage {}
