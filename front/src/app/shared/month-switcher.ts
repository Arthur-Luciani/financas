import { NgTemplateOutlet } from '@angular/common';
import { Component, ElementRef, OnDestroy, afterNextRender, computed, inject, input, signal } from '@angular/core';
import { Router, RouterLink } from '@angular/router';

import { CoverageLevel } from '../api/types';
import { OverviewStore } from '../overview/overview-store';
import { formatPeriod, formatShortPeriod, shortMonthName } from './format';
import { Popover } from './ui/popover';

/** Largura de um mês na tira: "Ago/2026" no computador; "Ago" com o ano embaixo no celular. */
const ITEM = 84;
const ITEM_COMPACT = 52;
/** O lado das setas e do calendário (no celular, o alvo de toque). */
const ARROW = 34;
const ARROW_COMPACT = 44;
const GAP = 4;
/** O recheio da tira, de cada lado. */
const PADDING = 3;
/** Meses visíveis, no máximo: 6 no computador, 3 no celular; com menos espaço, menos (até 1). */
const MAX_VISIBLE = 6;
const MAX_VISIBLE_COMPACT = 3;
/** O mesmo corte do resto do app para o celular. */
const PHONE = '(max-width: 760px)';

/** Passos do teclado, em meses. */
const STEPS: Record<string, number> = { ArrowLeft: -1, ArrowRight: 1, PageUp: -12, PageDown: 12 };

const MONTHS_OF_YEAR = ['01', '02', '03', '04', '05', '06', '07', '08', '09', '10', '11', '12'];

/**
 * Seletor dos meses com dados (sem cobertura, ponto cheio; parcial, ponto vazado), para as telas
 * por mês (#144): uma tira de meses com setas, que anda um mês por vez e desliza mantendo o mês
 * aberto à vista (até 6 no computador, 3 no celular), e um calendário que abre a grade do ano para
 * ir longe. Cada mês leva a `<base>/<mes>` (ex.: /mes/2026-08, /transacoes/2026-08). Com o foco no
 * seletor, ← → andam um mês, PageUp e PageDown um ano, Home e End vão ao primeiro e ao último mês.
 */
@Component({
  selector: 'app-month-switcher',
  imports: [NgTemplateOutlet, RouterLink, Popover],
  host: { '[class.compact]': 'compact()' },
  template: `
    @if (all().length > 1) {
      <div class="switcher" role="presentation" (keydown)="onKey($event)">
        @if (prefix()) {
          <span class="prefix">{{ prefix() }}</span>
        }
        <button class="icon-btn arrow" aria-label="Mês anterior" title="Mês anterior" [disabled]="anchor() <= 0" (click)="go(anchor() - 1)">
          ‹
        </button>
        <nav class="viewport" aria-label="Meses" [style.width.px]="viewportWidth()">
          <div class="track" [style.transform]="'translateX(' + -shift() + 'px)'">
            @for (m of items(); track m.period) {
              <a
                [routerLink]="[base(), m.period]"
                [class.on]="m.on"
                [attr.aria-current]="m.on ? 'page' : null"
                [attr.tabindex]="m.shown ? null : -1"
                [attr.aria-hidden]="m.shown ? null : 'true'"
              >
                <span class="name">
                  <ng-container *ngTemplateOutlet="dot; context: { $implicit: m.coverage }" />
                  {{ compact() ? m.short : m.label }}
                </span>
                @if (compact()) {
                  <span class="year">{{ m.year }}</span>
                }
              </a>
            }
          </div>
        </nav>
        <button
          class="icon-btn arrow"
          aria-label="Próximo mês"
          title="Próximo mês"
          [disabled]="anchor() >= all().length - 1"
          (click)="go(anchor() + 1)"
        >
          ›
        </button>
        <button
          #calendar
          class="icon-btn arrow calendar"
          aria-label="Escolher mês"
          title="Escolher mês"
          aria-haspopup="dialog"
          [attr.aria-expanded]="gridOpen()"
          (click)="toggleGrid()"
        >
          <svg viewBox="0 0 24 24" width="18" height="18" aria-hidden="true"><path d="M4 6h16v14H4zM4 10h16M8 3v4M16 3v4" /></svg>
        </button>

        @if (gridOpen()) {
          <app-popover
            class="grid-pop"
            role="dialog"
            aria-label="Escolher mês"
            [anchor]="calendar"
            (closed)="closeGrid($event === 'escape')"
          >
            <div class="year-row">
              <button
                class="icon-btn arrow"
                aria-label="Ano anterior"
                title="Ano anterior"
                [disabled]="gridYear() <= firstYear()"
                (click)="gridYear.set(gridYear() - 1)"
              >
                ‹
              </button>
              <span class="year-title">{{ gridYear() }}</span>
              <button
                class="icon-btn arrow"
                aria-label="Próximo ano"
                title="Próximo ano"
                [disabled]="gridYear() >= lastYear()"
                (click)="gridYear.set(gridYear() + 1)"
              >
                ›
              </button>
            </div>
            <div class="grid">
              @for (c of cells(); track c.period) {
                <button
                  [class.on]="c.on"
                  [disabled]="c.index < 0"
                  [attr.aria-current]="c.on ? 'page' : null"
                  [attr.aria-label]="c.aria"
                  (click)="pick(c.index)"
                >
                  <ng-container *ngTemplateOutlet="dot; context: { $implicit: c.coverage }" />
                  {{ c.label }}
                </button>
              }
            </div>
            <div class="foot">
              <span class="legend">
                <span><span class="dot"></span>sem dados</span>
                <span><span class="dot partial"></span>parcial</span>
              </span>
              <button class="link-btn" [disabled]="anchor() === all().length - 1" (click)="pick(all().length - 1)">
                Último mês · {{ lastLabel() }}
              </button>
            </div>
          </app-popover>
        }
      </div>
    }

    <ng-template #dot let-coverage>
      @if (coverage === 'NONE') {
        <span class="dot" title="Sem dados do banco"></span>
      } @else if (coverage === 'PARTIAL') {
        <span class="dot partial" title="Só parte do mês conferida com o banco"></span>
      }
    </ng-template>
  `,
  styles: `
    :host {
      display: flex;
      justify-content: flex-end;
      flex: 1 1 auto;
      min-width: 0;
    }
    :host(.compact) {
      justify-content: center;
    }
    .switcher {
      position: relative;
      display: flex;
      align-items: center;
      gap: 4px;
    }
    .prefix {
      font-size: var(--text-sm);
      color: var(--ink-soft);
      margin-right: 4px;
    }
    .arrow {
      min-width: ${ARROW}px;
      min-height: ${ARROW}px;
      font-size: var(--text-2xl);
      line-height: 1;
      display: flex;
      align-items: center;
      justify-content: center;
    }
    :host(.compact) .arrow {
      min-width: ${ARROW_COMPACT}px;
      min-height: ${ARROW_COMPACT}px;
      font-size: var(--text-3xl);
    }
    .calendar svg {
      fill: none;
      stroke: currentColor;
      stroke-width: 1.5;
      stroke-linecap: round;
      stroke-linejoin: round;
    }
    .viewport {
      overflow: hidden;
      background: var(--track);
      padding: ${PADDING}px;
      border-radius: var(--radius);
    }
    .track {
      display: flex;
      gap: ${GAP}px;
      transition: transform var(--dur-slow) var(--ease);
    }
    .track a,
    .grid button {
      display: flex;
      align-items: center;
      justify-content: center;
      gap: 5px;
      border: 0;
      border-radius: var(--radius);
      background: transparent;
      font: inherit;
      font-size: var(--text-sm);
      font-weight: 600;
      color: var(--ink-soft);
      text-decoration: none;
      white-space: nowrap;
      cursor: pointer;
      transition:
        background-color var(--dur) var(--ease),
        color var(--dur) var(--ease),
        box-shadow var(--dur) var(--ease);
    }
    .track a {
      flex: 0 0 ${ITEM}px;
      box-sizing: border-box;
      flex-direction: column;
      gap: 1px;
      height: 30px;
    }
    :host(.compact) .track a {
      flex-basis: ${ITEM_COMPACT}px;
      height: 44px;
    }
    .track a:hover,
    .grid button:hover:not(:disabled) {
      color: var(--ink);
    }
    .track a.on,
    .grid button.on {
      background: var(--surface);
      color: var(--ink);
      box-shadow: 0 1px 3px rgba(36, 28, 25, 0.1);
    }
    .name {
      display: flex;
      align-items: center;
      gap: 5px;
    }
    .year {
      font-size: var(--text-2xs);
      font-weight: 500;
      color: var(--ink-muted);
    }
    .dot {
      width: 6px;
      height: 6px;
      box-sizing: border-box;
      border-radius: 50%;
      background: var(--warn-dot);
    }
    .dot.partial {
      background: transparent;
      border: 1.5px solid var(--warn-dot);
    }
    /* a caixa é o app-popover; aqui, só onde ela fica: embaixo do calendário, à direita */
    .grid-pop {
      top: calc(100% + 6px);
      right: 0;
      width: 320px;
      box-sizing: border-box;
      gap: 10px;
      padding: 12px;
    }
    :host(.compact) .grid-pop {
      left: 0;
      width: auto;
    }
    .year-row {
      display: flex;
      align-items: center;
      justify-content: space-between;
    }
    .year-title {
      font-family: var(--font-serif);
      font-size: var(--text-2xl);
    }
    .grid {
      display: grid;
      grid-template-columns: repeat(4, minmax(0, 1fr));
      gap: 4px;
      padding: 4px;
      background: var(--track);
      border-radius: var(--radius);
    }
    .grid button {
      height: 34px;
      padding: 0;
    }
    :host(.compact) .grid button {
      height: 44px;
    }
    .grid button:disabled {
      color: var(--ink-disabled);
      cursor: default;
    }
    .foot {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 12px;
      border-top: 1px solid var(--line);
      padding-top: 10px;
    }
    .legend {
      display: flex;
      gap: 12px;
      font-size: var(--text-xs);
      color: var(--ink-muted);
    }
    .legend > span {
      display: flex;
      align-items: center;
      gap: 5px;
    }
  `,
})
export class MonthSwitcher implements OnDestroy {
  private readonly overview = inject(OverviewStore);
  private readonly router = inject(Router);
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  /** rota base ("/mes", "/transacoes") */
  readonly base = input.required<string>();
  /** mes selecionado ("2026-08") */
  readonly current = input<string | null>(null);
  /** antes da tira (em Tendências, "até": o mês é o fim da janela) */
  readonly prefix = input('');

  /** todos os meses (com e sem cobertura), em ordem */
  protected readonly all = computed(() => this.overview.overview()?.months ?? []);

  /** o celular: até 3 meses, com o ano embaixo, e os alvos de toque maiores */
  protected readonly compact = signal(false);
  /** a largura que o seletor tem para a tira (a do componente, menos o prefixo); null antes de medir */
  private readonly room = signal<number | null>(null);
  /**
   * Quantos meses cabem (#492): pela largura que o seletor tem na página, não pela janela; o painel aberto e a página
   * estreita deixam menos meses à vista, até 1, e a tira nunca passa da página.
   */
  private readonly fits = computed(() => {
    const compact = this.compact();
    const max = compact ? MAX_VISIBLE_COMPACT : MAX_VISIBLE;
    const room = this.room();
    if (room === null) return max;
    const controls = 3 * (compact ? ARROW_COMPACT : ARROW) + 4 * GAP + 2 * PADDING;
    const fit = Math.floor((room - controls + GAP) / ((compact ? ITEM_COMPACT : ITEM) + GAP));
    return Math.max(1, Math.min(max, fit));
  });
  protected readonly visible = computed(() => Math.min(this.fits(), this.all().length));

  /** o mês aberto na lista; fora dela, o último (a tira encosta na direita, sem mês ligado) */
  private readonly index = computed(() => this.all().findIndex((m) => m.period === this.current()));
  protected readonly anchor = computed(() => (this.index() < 0 ? this.all().length - 1 : this.index()));

  /** o primeiro mês da janela: o aberto com até metade da janela antes dele, encostando nas pontas */
  private readonly start = computed(() => {
    const n = this.visible();
    const before = Math.ceil((n - 1) / 2);
    return Math.max(0, Math.min(this.all().length - n, this.anchor() - before));
  });
  private readonly itemWidth = computed(() => (this.compact() ? ITEM_COMPACT : ITEM));
  /** os meses visíveis mais o recheio da tira (o `box-sizing` do app é `border-box`) */
  protected readonly viewportWidth = computed(() => this.visible() * this.itemWidth() + (this.visible() - 1) * GAP + 2 * PADDING);
  protected readonly shift = computed(() => this.start() * (this.itemWidth() + GAP));

  protected readonly items = computed(() => {
    const start = this.start();
    const end = start + this.visible();
    const current = this.current();
    return this.all().map((m, i) => ({
      period: m.period,
      coverage: m.coverage,
      label: formatShortPeriod(m.period),
      short: shortMonthName(m.period),
      year: m.period.slice(0, 4),
      on: m.period === current,
      shown: i >= start && i < end,
    }));
  });

  protected readonly gridOpen = signal(false);
  protected readonly gridYear = signal(0);
  protected readonly firstYear = computed(() => Number(this.all()[0]?.period.slice(0, 4)));
  protected readonly lastYear = computed(() => Number(this.all().at(-1)?.period.slice(0, 4)));
  protected readonly lastLabel = computed(() => {
    const last = this.all().at(-1);
    return last ? formatShortPeriod(last.period) : '';
  });

  /** os 12 meses do ano aberto na grade; os sem dado ficam desabilitados (índice -1) */
  protected readonly cells = computed(() => {
    const year = this.gridYear();
    const all = this.all();
    const current = this.current();
    return MONTHS_OF_YEAR.map((mm) => {
      const period = `${year}-${mm}`;
      const index = all.findIndex((m) => m.period === period);
      const coverage: CoverageLevel | null = index < 0 ? null : all[index].coverage;
      const name = formatPeriod(period);
      return {
        period,
        index,
        coverage,
        label: shortMonthName(period),
        on: period === current,
        aria: coverage === 'NONE' ? `${name}, sem dados` : coverage === 'PARTIAL' ? `${name}, parcial` : name,
      };
    });
  });

  private observer: ResizeObserver | null = null;
  private phone: MediaQueryList | null = null;
  private readonly onPhoneChange = (e: MediaQueryListEvent) => this.compact.set(e.matches);

  constructor() {
    afterNextRender(() => {
      this.phone = typeof window.matchMedia === 'function' ? window.matchMedia(PHONE) : null;
      this.compact.set(this.phone?.matches ?? false);
      this.phone?.addEventListener('change', this.onPhoneChange);
      if (typeof ResizeObserver !== 'undefined') {
        this.observer = new ResizeObserver(([entry]) => this.measure(entry.contentRect.width));
        this.observer.observe(this.host.nativeElement);
      }
    });
  }

  ngOnDestroy(): void {
    this.observer?.disconnect();
    this.phone?.removeEventListener('change', this.onPhoneChange);
  }

  /** Guarda a largura que a tira tem (a conta dos meses é o `fits`). */
  private measure(width: number): void {
    this.room.set(width - this.prefixWidth());
  }

  /** O prefixo ("até"), com a margem dele e o espaço até a primeira seta. */
  private prefixWidth(): number {
    const prefix = this.host.nativeElement.querySelector<HTMLElement>('.prefix');
    return prefix ? prefix.offsetWidth + (Number.parseFloat(getComputedStyle(prefix).marginRight) || 0) + GAP : 0;
  }

  /** Vai ao mês de índice `i` (preso às pontas). */
  protected go(i: number, focusStrip = false): void {
    const all = this.all();
    const target = all[Math.max(0, Math.min(all.length - 1, i))];
    if (!target || target.period === this.current()) {
      return;
    }
    if (this.gridOpen()) {
      this.gridYear.set(Number(target.period.slice(0, 4)));
    }
    const host = this.host.nativeElement;
    const hadFocus = host.contains(document.activeElement);
    void this.router.navigate([this.base(), target.period]).then(() =>
      setTimeout(() => {
        // o foco acompanha o mês aberto quando estava na tira, ou quando a seta com o foco ficou
        // desabilitada na ponta (botão desabilitado não recebe tecla, e o teclado pararia); sem
        // rolar a tira, que desliza sozinha
        const active = document.activeElement as HTMLButtonElement | null;
        if (focusStrip || (hadFocus && (!active || !host.contains(active) || active.disabled))) {
          host.querySelector<HTMLElement>('.track a.on')?.focus({ preventScroll: true });
        }
      }),
    );
  }

  protected pick(i: number): void {
    if (i < 0) {
      return;
    }
    this.closeGrid();
    this.go(i);
  }

  protected toggleGrid(): void {
    if (this.gridOpen()) {
      this.closeGrid();
      return;
    }
    const period = this.all()[this.anchor()]?.period;
    this.gridYear.set(Number(period?.slice(0, 4)));
    this.gridOpen.set(true);
  }

  /** Fecha a grade; `refocus`: o foco volta ao calendário (o Esc dentro da grade). */
  protected closeGrid(refocus = false): void {
    if (refocus && this.gridOpen()) queueMicrotask(() => this.host.nativeElement.querySelector<HTMLElement>('.calendar')?.focus());
    this.gridOpen.set(false);
  }

  protected onKey(e: KeyboardEvent): void {
    if (e.key === 'Escape' && this.gridOpen()) {
      e.preventDefault();
      this.closeGrid();
      this.host.nativeElement.querySelector<HTMLElement>('.calendar')?.focus();
      return;
    }
    const target = e.key in STEPS ? this.anchor() + STEPS[e.key] : e.key === 'Home' ? 0 : e.key === 'End' ? this.all().length - 1 : null;
    if (target === null) {
      return;
    }
    e.preventDefault();
    this.go(target, (e.target as HTMLElement).closest('.track') !== null);
  }
}
