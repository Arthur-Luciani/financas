import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

import { MonthSwitcher } from '../month-switcher';
import { PrivacyToggle } from '../privacy';

/**
 * O topo do celular (#627): o seletor de mês compacto (nas telas por mês: `base` e `current`) e o olho de esconder
 * valores; fora delas, o nome do Cofre. A margem segura de cima (o entalhe) fica dentro dele.
 */
@Component({
  selector: 'app-top-bar',
  imports: [MonthSwitcher, PrivacyToggle, RouterLink],
  template: `
    <div class="bar">
      @if (base(); as b) {
        <app-month-switcher class="months" [base]="b" [current]="current()" [prefix]="prefix()" />
      } @else {
        <a class="brand" routerLink="/mes">COFRE</a>
      }
      <app-privacy-toggle class="eye" />
    </div>
  `,
  styles: `
    :host {
      display: block;
      background: var(--surface);
      border-bottom: 1px solid var(--line-strong);
      padding-top: env(safe-area-inset-top, 0px);
    }
    .bar {
      display: flex;
      align-items: center;
      gap: 4px;
      min-height: 56px;
      padding: 4px 8px 4px 12px;
    }
    .months {
      flex: 1 1 auto;
      min-width: 0;
    }
    .brand {
      flex: 1;
      font-family: var(--serif);
      font-weight: 700;
      font-size: var(--text-xl);
      letter-spacing: 0.14em;
      color: var(--ink);
      text-decoration: none;
    }
    .eye ::ng-deep button {
      min-width: 44px;
      min-height: 44px;
      justify-content: center;
    }
  `,
})
export class TopBar {
  /** a rota base do seletor ("/mes"); nula fora das telas por mês */
  readonly base = input<string | null>(null);
  /** o mês aberto ("2026-08") */
  readonly current = input<string | null>(null);
  /** antes da tira (em Tendências, "até") */
  readonly prefix = input('');
}
