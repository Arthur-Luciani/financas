import { Component, DestroyRef, ElementRef, afterNextRender, booleanAttribute, inject, input, output } from '@angular/core';

import { BackCloses } from '../back-closes';
import { Viewport } from '../viewport';

/**
 * O painel lateral (ADR-0027, item 2): o detalhe de um item de lista abre aqui, à direita, e a lista
 * continua à vista e clicável. Tudo o que é igual em todo painel mora neste componente: posição,
 * largura (`--panel-width`), sombra, a animação de entrada e saída, o foco ao abrir e, com `heading`,
 * o cabeçalho com o título e o ×. O conteúdo da página encolhe para o painel não cobrir a lista
 * (a regra está em `styles/content.css`, com a transição), no computador; no celular ele ocupa a tela.
 *
 * Com `modal`, é um diálogo: sem recuo do conteúdo, `aria-modal` (a página de baixo para de rolar) e o
 * véu fica com quem o abre.
 *
 * Com `heading`, o corpo rola sozinho e o `[panelFoot]` (os botões) fica parado no pé; o `[panelNav]` (a posição na
 * lista, `app-panel-position`) fica no cabeçalho, antes do ×. Sem `heading`, quem usa monta o painel inteiro (o da
 * transação, com a posição no topo dele).
 *
 * No celular (#627, etapa 8), o painel com `heading` ocupa a tela, o × vira o ‹ (à esquerda do título) e o voltar do
 * Android o fecha (`BackCloses`), como o ‹.
 */
@Component({
  selector: 'app-side-panel',
  host: {
    class: 'side-panel',
    tabindex: '-1',
    '[attr.role]': 'modal() ? "dialog" : "complementary"',
    '[attr.aria-modal]': 'modal() ? "true" : null',
    '[attr.aria-label]': 'label()',
    '[class.modal]': 'modal()',
    '[class.phone]': 'phone()',
    'animate.enter': 'anim-slide-in',
    'animate.leave': 'anim-slide-out',
  },
  template: `
    @if (heading(); as h) {
      <header class="side-panel-head">
        @if (phone()) {
          <button class="side-panel-back" type="button" aria-label="Voltar" (click)="closed.emit()">
            <svg viewBox="0 0 24 24" width="22" height="22" aria-hidden="true"><path d="M15 5l-7 7 7 7" /></svg>
          </button>
        }
        <div class="side-panel-title">
          <h2>{{ h }}</h2>
          <ng-content select="[panelBadge]" />
        </div>
        <ng-content select="[panelNav]" />
        @if (!phone()) {
          <button class="side-panel-close" type="button" aria-label="Fechar" (click)="closed.emit()">×</button>
        }
      </header>
    }
    <!-- sem cabeçalho, o corpo some da caixa e o conteúdo é o painel inteiro -->
    <div class="side-panel-body" [class.bare]="!heading()"><ng-content /></div>
    <ng-content select="[panelFoot]" />
  `,
  styles: `
    :host {
      position: fixed;
      top: 0;
      right: 0;
      bottom: 0;
      width: var(--panel-width);
      max-width: 100%;
      z-index: var(--z-panel);
      background: var(--surface);
      box-shadow: var(--shadow-panel);
      overflow: hidden;
      display: flex;
      flex-direction: column;
    }
    :host(:focus) {
      outline: none;
    }
    .side-panel-head {
      flex: none;
      display: flex;
      align-items: flex-start;
      justify-content: space-between;
      gap: 12px;
      padding: 18px 24px 14px;
      border-bottom: 1px solid var(--line-strong);
    }
    .side-panel-title {
      flex: 1;
      display: flex;
      align-items: baseline;
      flex-wrap: wrap;
      gap: 6px 10px;
      min-width: 0;
    }
    .side-panel-title h2 {
      margin: 0;
      font-family: var(--serif);
      font-size: var(--text-3xl);
      overflow-wrap: anywhere;
    }
    .side-panel-close {
      flex: none;
      border: 0;
      background: transparent;
      font-size: var(--text-4xl);
      line-height: 1;
      color: var(--ink-muted);
      cursor: pointer;
      padding: 0 4px;
      margin: -2px -6px 0 0;
    }
    .side-panel-close:hover {
      color: var(--ink);
    }
    :host(.phone) {
      width: 100%;
      box-shadow: none;
    }
    :host(.phone) .side-panel-head {
      align-items: center;
      gap: 4px;
      padding: calc(6px + env(safe-area-inset-top, 0px)) 16px 8px 6px;
    }
    :host(.phone) .side-panel-title h2 {
      font-size: var(--text-2xl);
    }
    :host(.phone) .side-panel-body {
      padding: 16px 16px calc(24px + env(safe-area-inset-bottom, 0px));
    }
    .side-panel-back {
      flex: none;
      min-width: 44px;
      min-height: 44px;
      display: inline-flex;
      align-items: center;
      justify-content: center;
      border: 0;
      border-radius: var(--radius);
      background: transparent;
      color: var(--ink);
      cursor: pointer;
    }
    .side-panel-back svg {
      fill: none;
      stroke: currentColor;
      stroke-width: 2;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
    .side-panel-body {
      flex: 1;
      min-height: 0;
      overflow-y: auto;
      padding: 18px 24px;
      display: flex;
      flex-direction: column;
      gap: 16px;
    }
    .side-panel-body.bare {
      display: contents;
    }
  `,
})
export class SidePanel {
  /** o nome do painel para leitor de tela ("Corrigir transação") */
  readonly label = input.required<string>();
  /** o título do cabeçalho padrão; sem ele, quem usa monta o topo */
  readonly heading = input<string | null>(null);
  /** diálogo (com véu de quem abre), em vez de painel ao lado da lista */
  readonly modal = input(false, { transform: booleanAttribute });
  /** o foco vai para o painel ao abrir? (a lista que navega com as setas fica com ele) */
  readonly focusOnOpen = input(true);
  /** o × do cabeçalho padrão */
  readonly closed = output<void>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  protected readonly phone = inject(Viewport).phone;

  constructor() {
    // no celular, o voltar do Android fecha o painel com cabeçalho (o da transação cuida do dele)
    const back = inject(BackCloses);
    let release: () => void = () => undefined;
    afterNextRender(() => {
      if (this.focusOnOpen()) {
        this.host.nativeElement.focus();
      }
      if (this.heading() !== null) {
        release = back.push(() => this.closed.emit());
      }
    });
    inject(DestroyRef).onDestroy(() => release());
  }
}
