import { Component, input } from '@angular/core';
import { RouterLink } from '@angular/router';

import { Skeleton } from './skeleton';

/** Onde está a informação viva do cartão: chegando, pronta ou falhou (aí só o nome da tela). */
export type CardState = 'loading' | 'ready' | 'failed';

/**
 * Um cartão do Explorar (#627): o nome da tela, a informação viva dela e o link. Cada cartão carrega sozinho: enquanto
 * a informação chega, o esqueleto; se ela falha, fica só o nome (o link continua). O que vai além do valor e do
 * detalhe (a mini linha das Tendências, a etiqueta "Juntar?") entra pelo conteúdo.
 */
@Component({
  selector: 'app-explore-card',
  imports: [RouterLink, Skeleton],
  template: `
    <a class="card tile" [routerLink]="link()" [attr.aria-busy]="state() === 'loading' || null">
      <span class="label">{{ label() }}</span>
      @switch (state()) {
        @case ('loading') {
          <app-skeleton kind="lines" [rows]="2" />
        }
        @case ('ready') {
          @if (value()) {
            <span class="value">{{ value() }}</span>
          }
          <ng-content />
          @if (detail()) {
            <span class="detail">{{ detail() }}</span>
          }
        }
      }
    </a>
  `,
  styles: `
    :host {
      display: flex;
      min-width: 0;
    }
    .tile {
      flex: 1;
      display: flex;
      flex-direction: column;
      gap: 6px;
      min-width: 0;
      min-height: 112px;
      padding: 14px;
      color: var(--ink);
      text-decoration: none;
      transition: border-color var(--dur-fast) var(--ease);
    }
    .tile:hover {
      border-color: var(--line-control);
    }
    .label {
      font-size: var(--text-xs);
      font-weight: 600;
      letter-spacing: 0.06em;
      text-transform: uppercase;
      color: var(--ink-muted);
    }
    .value {
      font-size: var(--text-lg);
      font-weight: 600;
      line-height: 1.25;
      overflow-wrap: anywhere;
      font-variant-numeric: tabular-nums;
    }
    .detail {
      font-size: var(--text-sm);
      line-height: 1.3;
      color: var(--ink-soft);
    }
    app-skeleton {
      margin-top: 4px;
    }
  `,
})
export class ExploreCard {
  /** o nome da tela */
  readonly label = input.required<string>();
  /** para onde o cartão leva */
  readonly link = input.required<string | readonly unknown[]>();
  readonly state = input<CardState>('loading');
  /** a informação viva, numa linha */
  readonly value = input('');
  /** o que explica o valor */
  readonly detail = input('');
}
