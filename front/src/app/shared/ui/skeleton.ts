import { Component, computed, input } from '@angular/core';

/**
 * Esqueleto de carregamento no lugar de "Carregando…": a forma do que vai aparecer, com um
 * brilho passando. So aparece depois de um instante (sem piscar quando a resposta e
 * rapida, o normal aqui). Formatos:
 * - `list`: linhas de lista (dentro de um .card.list ou solto)
 * - `month`: os dois cartoes de totais e as barras do Mes
 * - `card`: um cartao grande (a transacao da revisao)
 * - `lines`: poucas linhas de texto (historico, previa)
 */
@Component({
  selector: 'app-skeleton',
  host: { '[class]': '"skeleton-" + kind()', 'aria-busy': 'true', 'aria-label': 'Carregando' },
  template: `
    @switch (kind()) {
      @case ('month') {
        <div class="totals">
          <div class="card box">
            <span class="bone w-30"></span>
            <span class="bone big w-60"></span>
            <span class="bone w-90"></span>
            <span class="bone bar"></span>
          </div>
          <div class="card box">
            <span class="bone w-30"></span>
            <span class="bone big w-50"></span>
            <span class="bone w-80"></span>
            <span class="bone w-70"></span>
          </div>
        </div>
        <div class="card list-box">
          @for (r of rowList(); track r) {
            <div class="bar-row">
              <span class="bone w-name"></span>
              <span class="bone track" [style.width.%]="70 - r * 12"></span>
              <span class="bone w-value"></span>
            </div>
          }
        </div>
      }
      @case ('card') {
        <div class="card box">
          <span class="bone w-30"></span>
          <span class="bone big w-50"></span>
          <div class="grid">
            @for (r of [0, 1, 2, 3, 4, 5, 6, 7]; track r) {
              <span class="bone cell"></span>
            }
          </div>
        </div>
      }
      @case ('lines') {
        @for (r of rowList(); track r) {
          <span class="bone" [style.width.%]="92 - (r % 3) * 18"></span>
        }
      }
      @default {
        @for (r of rowList(); track r) {
          <div class="row">
            <span class="bone w-date"></span>
            <span class="bone" [style.width.%]="62 - (r % 4) * 9"></span>
            <span class="bone w-value"></span>
          </div>
        }
      }
    }
  `,
  styles: `
    :host {
      display: flex;
      flex-direction: column;
      gap: 14px;
      animation: skeleton-show var(--dur) var(--ease) 150ms both;
    }
    @keyframes skeleton-show {
      from {
        opacity: 0;
      }
    }
    @keyframes shimmer {
      from {
        background-position: 100% 0;
      }
      to {
        background-position: -100% 0;
      }
    }
    .bone {
      display: block;
      height: 12px;
      border-radius: var(--radius);
      background: linear-gradient(90deg, var(--track) 25%, rgba(36, 28, 25, 0.08) 50%, var(--track) 75%) 0 0 / 200% 100%;
      animation: shimmer 1.4s linear infinite;
    }
    .big {
      height: 44px;
    }
    .w-30 {
      width: 30%;
    }
    .w-50 {
      width: 50%;
    }
    .w-60 {
      width: 60%;
    }
    .w-70 {
      width: 70%;
    }
    .w-80 {
      width: 80%;
    }
    .w-90 {
      width: 90%;
    }
    .w-date {
      width: 40px;
      flex: none;
    }
    .w-name {
      width: 160px;
      flex: none;
    }
    .w-value {
      width: 72px;
      flex: none;
      margin-left: auto;
    }

    :host(.skeleton-list) {
      gap: 0;
      padding: 4px 0;
    }
    .row {
      display: flex;
      align-items: center;
      gap: 18px;
      padding: 15px 10px;
    }
    .row + .row {
      border-top: 1px solid var(--line);
    }

    :host(.skeleton-lines) {
      gap: 10px;
      padding: 4px 0;
    }

    .totals {
      display: grid;
      grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
      gap: 14px;
    }
    .box {
      display: flex;
      flex-direction: column;
      gap: 14px;
    }
    .bar {
      height: 12px;
      margin-top: 18px;
    }
    .list-box {
      padding: 8px 24px;
    }
    .bar-row {
      display: flex;
      align-items: center;
      gap: 24px;
      padding: 15px 0;
    }
    .track {
      height: 10px;
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(4, 1fr);
      gap: 8px;
      margin-top: 10px;
    }
    .cell {
      height: 48px;
    }
  `,
})
export class Skeleton {
  readonly kind = input<'list' | 'month' | 'card' | 'lines'>('list');
  readonly rows = input(6);
  protected readonly rowList = computed(() => Array.from({ length: this.rows() }, (_, i) => i));
}
