import { Component, input } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';

/** Uma aba: o destino, o rótulo, o ícone, o número (0 some) e o ponto. */
export interface TabItem {
  path: string;
  label: string;
  icon: 'month' | 'review' | 'explore';
  count?: number;
  dot?: boolean;
  /** o que o ponto quer dizer, para o leitor de tela */
  dotLabel?: string;
}

/**
 * As abas embaixo do celular (#627): ícone e rótulo, a do lugar atual marcada, o número de pendências e o ponto de
 * novidade. Alvos de 44 px ou mais; a margem segura de baixo (a barra de gestos) fica dentro dela.
 */
@Component({
  selector: 'app-tab-bar',
  imports: [RouterLink, RouterLinkActive],
  template: `
    <nav class="tabs" aria-label="Abas">
      @for (t of items(); track t.path) {
        <a class="tab" [routerLink]="t.path" routerLinkActive="on" ariaCurrentWhenActive="page">
          <span class="icon">
            <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true">
              @switch (t.icon) {
                @case ('month') {
                  <path d="M4 6h16v14H4zM4 10h16M8 3v4M16 3v4" />
                }
                @case ('review') {
                  <path d="M5 4h14v16H5zM8.5 12l2.5 2.5 4.5-5" />
                }
                @case ('explore') {
                  <path d="M5 5h5v5H5zM14 5h5v5h-5zM5 14h5v5H5zM14 14h5v5h-5z" />
                }
              }
            </svg>
            @if (t.count) {
              <span class="count" [attr.aria-label]="t.count + (t.count === 1 ? ' pendente' : ' pendentes')">{{ t.count }}</span>
            } @else if (t.dot) {
              <span class="dot" role="img" [attr.aria-label]="t.dotLabel ?? 'novidade'"></span>
            }
          </span>
          <span class="label">{{ t.label }}</span>
        </a>
      }
    </nav>
  `,
  styles: `
    :host {
      display: block;
      background: var(--surface);
      border-top: 1px solid var(--line-strong);
      padding-bottom: env(safe-area-inset-bottom, 0px);
    }
    .tabs {
      display: flex;
      height: var(--tab-bar-height);
    }
    .tab {
      flex: 1;
      min-width: 44px;
      min-height: 44px;
      display: flex;
      flex-direction: column;
      align-items: center;
      justify-content: center;
      gap: 3px;
      color: var(--ink-muted);
      font-size: var(--text-xs);
      font-weight: 600;
      text-decoration: none;
      -webkit-tap-highlight-color: transparent;
      transition: color var(--dur-fast) var(--ease);
    }
    .tab.on {
      color: var(--accent);
    }
    .icon {
      position: relative;
      display: flex;
    }
    svg {
      fill: none;
      stroke: currentColor;
      stroke-width: 1.6;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
    .count {
      position: absolute;
      top: -6px;
      left: 14px;
      min-width: 20px;
      height: 18px;
      padding: 0 5px;
      border-radius: var(--radius);
      background: var(--accent);
      color: #fff;
      font-size: var(--text-2xs);
      font-weight: 700;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    .dot {
      position: absolute;
      top: -2px;
      right: -4px;
      width: 9px;
      height: 9px;
      border-radius: 50%;
      background: var(--accent);
      box-shadow: 0 0 0 2px var(--surface);
    }
  `,
})
export class TabBar {
  readonly items = input.required<readonly TabItem[]>();
}
