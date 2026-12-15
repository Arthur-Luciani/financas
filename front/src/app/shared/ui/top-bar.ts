import { Component, input, output } from '@angular/core';
import { RouterLink } from '@angular/router';

import { MonthSwitcher } from '../month-switcher';
import { PrivacyToggle } from '../privacy';

/**
 * O topo do celular (#627): o seletor de mês compacto (nas telas por mês: `base` e `current`) e o olho de esconder
 * valores; fora delas, o nome do Cofre. Nas telas que não são aba (`back`), o ‹ antes de tudo: quem usa decide para
 * onde ele volta (`backed`). A margem segura de cima (o entalhe) fica dentro dele.
 */
@Component({
  selector: 'app-top-bar',
  imports: [MonthSwitcher, PrivacyToggle, RouterLink],
  template: `
    <div class="bar">
      @if (back()) {
        <button class="back" type="button" aria-label="Voltar" (click)="backed.emit()">
          <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path d="M15 5l-7 7 7 7" /></svg>
        </button>
      }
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
    .back {
      flex: none;
      min-width: 44px;
      min-height: 44px;
      margin-left: -8px;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      border: 0;
      border-radius: var(--radius);
      background: transparent;
      color: var(--ink);
      cursor: pointer;
    }
    .back svg {
      fill: none;
      stroke: currentColor;
      stroke-width: 2;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
    .months {
      flex: 1 1 auto;
      min-width: 0;
    }
    .brand {
      margin-right: auto;
      display: inline-flex;
      align-items: center;
      min-height: 44px;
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
  /** mostra o ‹ (as telas que não são aba) */
  readonly back = input(false);
  /** o ‹ foi tocado */
  readonly backed = output<void>();
}
