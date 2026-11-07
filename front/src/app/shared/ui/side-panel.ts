import { Component, ElementRef, afterNextRender, booleanAttribute, inject, input, output } from '@angular/core';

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
    'animate.enter': 'anim-slide-in',
    'animate.leave': 'anim-slide-out',
  },
  template: `
    @if (heading(); as h) {
      <header class="side-panel-head">
        <div class="side-panel-title">
          <h2>{{ h }}</h2>
          <ng-content select="[panelBadge]" />
        </div>
        <ng-content select="[panelNav]" />
        <button class="side-panel-close" type="button" aria-label="Fechar" (click)="closed.emit()">×</button>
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

  constructor() {
    afterNextRender(() => {
      if (this.focusOnOpen()) {
        this.host.nativeElement.focus();
      }
    });
  }
}
