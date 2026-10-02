import { Component, input } from '@angular/core';

/**
 * Cabecalho de tela: titulo (serif), o que vem ao lado do titulo ([pageBadge], ex.:
 * "Tudo em dia ✓"), a explicacao ([pageLead]) e as acoes a direita ([pageActions], ex.:
 * o seletor de mes). Igual em todas as telas.
 */
@Component({
  selector: 'app-page-header',
  template: `
    <div class="text">
      <div class="title-row">
        <h1>{{ title() }}</h1>
        <ng-content select="[pageBadge]" />
      </div>
      <div class="lead-slot"><ng-content select="[pageLead]" /></div>
    </div>
    <ng-content select="[pageActions]" />
  `,
  styles: `
    :host {
      display: flex;
      justify-content: space-between;
      align-items: flex-end;
      gap: 20px;
      flex-wrap: wrap;
    }
    .text {
      min-width: 0;
    }
    .title-row {
      display: flex;
      align-items: baseline;
      gap: 14px;
      flex-wrap: wrap;
    }
    .lead-slot:empty {
      display: none;
    }
    .lead-slot ::ng-deep .lead {
      margin-top: 10px;
    }
  `,
})
export class PageHeader {
  readonly title = input.required<string>();
}
