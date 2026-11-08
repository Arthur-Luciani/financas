import { Component, computed, input, output } from '@angular/core';

import { PAGE_SIZE, pageCount, pageItems } from '../pagination';

/**
 * Paginação do fim das listas: `‹ 1 2 3 … 9 ›`. Quem usa corta a lista com `pageSlice` e guarda a
 * página na URL (`urlPage`); com uma página só, não aparece.
 */
@Component({
  selector: 'app-pagination',
  template: `
    @if (pages() > 1) {
      <nav aria-label="Páginas">
        <button type="button" class="step" aria-label="Página anterior" [disabled]="page() <= 1" (click)="pick(page() - 1)">‹</button>
        @for (item of items(); track $index) {
          @if (item === null) {
            <span class="gap" aria-hidden="true">…</span>
          } @else {
            <button type="button" [class.on]="item === page()" [attr.aria-current]="item === page() ? 'page' : null" (click)="pick(item)">
              {{ item }}
            </button>
          }
        }
        <button type="button" class="step" aria-label="Próxima página" [disabled]="page() >= pages()" (click)="pick(page() + 1)">›</button>
      </nav>
    }
  `,
  styles: `
    nav {
      display: flex;
      justify-content: center;
      flex-wrap: wrap;
      gap: 4px;
      padding: 14px 0 4px;
    }
    button,
    .gap {
      min-width: 40px;
      height: 40px;
      display: inline-flex;
      align-items: center;
      justify-content: center;
    }
    button {
      border: 1px solid var(--line-control);
      border-radius: var(--radius);
      background: var(--surface);
      color: var(--ink-soft);
      font: inherit;
      font-size: var(--text-sm);
      font-weight: 600;
      cursor: pointer;
      padding: 0 8px;
      transition:
        background-color var(--dur) var(--ease),
        color var(--dur) var(--ease);
    }
    button:hover:not(:disabled):not(.on) {
      color: var(--ink);
      background: var(--surface-sunk);
    }
    button.on {
      background: var(--ink);
      border-color: var(--ink);
      color: #fff;
    }
    button:disabled {
      opacity: 0.4;
      cursor: default;
    }
    .gap {
      min-width: 20px;
      color: var(--ink-muted);
    }
    /* pela página, não pela janela (ADR-0047, item 7) */
    @container page (max-width: 488px) {
      button {
        min-width: 38px;
      }
      nav {
        gap: 3px;
      }
    }
  `,
})
export class Pagination {
  /** quantos itens a lista inteira tem */
  readonly total = input.required<number>();
  /** a página aberta, a partir de 1 */
  readonly page = input.required<number>();
  readonly size = input(PAGE_SIZE);
  readonly pageChange = output<number>();

  protected readonly pages = computed(() => pageCount(this.total(), this.size()));
  protected readonly items = computed(() => pageItems(this.page(), this.pages()));

  protected pick(page: number): void {
    if (page !== this.page() && page >= 1 && page <= this.pages()) this.pageChange.emit(page);
  }
}
