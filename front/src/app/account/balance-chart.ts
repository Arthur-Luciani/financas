import { Component, ElementRef, OnDestroy, afterNextRender, computed, inject, input, signal } from '@angular/core';

import { endOfMonth, formatBrl, formatDayMonth, formatMoney } from '../shared/format';
import { AccountActivity } from '../api/types';

type AccountDay = AccountActivity['days'][number];
type AccountMonth = AccountActivity['months'][number];
type AccountHighlight = AccountActivity['highlights'][number];

const HEIGHT = 240;
const PAD_TOP = 18;
const PAD_BOTTOM = 28;
/** espaco a direita para os valores do eixo */
const PAD_RIGHT = 92;
/** a largura do balão do dia */
const TIP_WIDTH = 210;
const MONTHS_SHORT = ['jan', 'fev', 'mar', 'abr', 'mai', 'jun', 'jul', 'ago', 'set', 'out', 'nov', 'dez'];

interface Point {
  t: number;
  x: number;
  y: number;
  day: AccountDay;
}

/**
 * Curva do saldo da conta: um degrau por dia (o saldo muda no dia do movimento), area
 * clara embaixo, os meses no eixo, os meses sem dados como faixa hachurada (a linha
 * nao atravessa o buraco) e pontos nas entradas e nos extraordinarios. Passando o mouse, ou
 * tocando e arrastando o dedo (no celular), mostra o saldo do dia e o que aconteceu nele. Desenhada na largura real (sem esticar o
 * texto) e redesenhada quando a largura muda.
 */
@Component({
  selector: 'app-balance-chart',
  template: `
    <svg
      [attr.width]="width()"
      [attr.height]="height"
      (pointerdown)="hover($event)"
      (pointermove)="hover($event)"
      (pointerleave)="leave($event)"
      role="img"
      [attr.aria-label]="label()"
    >
      <defs>
        <linearGradient id="balance-area" x1="0" y1="0" x2="0" y2="1">
          <stop offset="0" stop-color="var(--accent)" stop-opacity="0.16" />
          <stop offset="1" stop-color="var(--accent)" stop-opacity="0.01" />
        </linearGradient>
        <pattern id="balance-gap" width="6" height="6" patternUnits="userSpaceOnUse" patternTransform="rotate(45)">
          <rect width="3" height="6" fill="var(--track)" />
        </pattern>
      </defs>

      @for (g of geometry().gaps; track g.x) {
        <rect class="gap" [attr.x]="g.x" [attr.y]="padTop" [attr.width]="g.w" [attr.height]="plotHeight" />
        <text class="gap-label" [attr.x]="g.x + g.w / 2" [attr.y]="padTop + plotHeight / 2">sem dados</text>
      }
      @for (t of geometry().yTicks; track t.y) {
        <line class="grid" x1="0" [attr.x2]="width() - padRight" [attr.y1]="t.y" [attr.y2]="t.y" />
        <text class="y-label" [attr.x]="width() - padRight + 10" [attr.y]="t.y + 4">{{ t.label }}</text>
      }
      @for (m of geometry().monthTicks; track m.x) {
        <line class="month-line" [attr.x1]="m.x" [attr.x2]="m.x" [attr.y1]="padTop" [attr.y2]="height - padBottom" />
        <text class="x-label" [attr.x]="m.x + 4" [attr.y]="height - 9">{{ m.label }}</text>
      }

      <g class="reveal">
        @for (s of geometry().segments; track $index) {
          <path class="area" [attr.d]="s.area" />
          <path class="line" [attr.d]="s.line" />
        }
        @for (h of geometry().marks; track h.key) {
          <circle class="mark" [class.extra]="h.extraordinary" [attr.cx]="h.x" [attr.cy]="h.y" r="4" />
        }
      </g>

      @if (active(); as a) {
        <line class="cursor" [attr.x1]="a.x" [attr.x2]="a.x" [attr.y1]="padTop" [attr.y2]="height - padBottom" />
        <circle class="cursor-dot" [attr.cx]="a.x" [attr.cy]="a.y" r="4.5" />
      }
    </svg>

    @if (active(); as a) {
      <div class="tip" [style.left.px]="tipLeft(a.x)" [style.top.px]="padTop">
        <div class="tip-date">{{ dayMonth(a.day.date) }}</div>
        <div class="tip-balance">{{ brl(a.day.balance) }}</div>
        @for (h of highlightsOn(a.day.date); track h.transactionId) {
          <div class="tip-move" [class.extra]="h.extraordinary">
            <span>{{ h.name }}</span>
            <span>{{ h.amount > 0 ? '+' : '−' }}{{ money(h.amount) }}</span>
          </div>
        }
      </div>
    }
  `,
  styles: `
    :host {
      position: relative;
      display: block;
      width: 100%;
    }
    svg {
      display: block;
      overflow: visible;
      /* o dedo que arrasta de lado anda pelos dias; de pé, a página rola */
      touch-action: pan-y;
      font-family: var(--sans);
    }
    .grid {
      stroke: var(--line);
    }
    .month-line {
      stroke: var(--line);
      stroke-dasharray: 2 3;
    }
    .y-label,
    .x-label {
      font-size: var(--text-2xs);
      fill: var(--ink-muted);
    }
    .y-label {
      text-anchor: start;
    }
    .gap {
      fill: url(#balance-gap);
    }
    .gap-label {
      font-size: var(--text-2xs);
      fill: var(--ink-faint);
      text-anchor: middle;
    }
    .area {
      fill: url(#balance-area);
    }
    .line {
      fill: none;
      stroke: var(--accent);
      stroke-width: 2;
      stroke-linejoin: round;
    }
    .mark {
      fill: var(--surface);
      stroke: var(--ok);
      stroke-width: 2;
    }
    .mark.extra {
      stroke: var(--extra-ink);
      fill: var(--extra-bg);
    }
    .cursor {
      stroke: var(--ink-faint);
      stroke-dasharray: 3 3;
    }
    .cursor-dot {
      fill: var(--accent);
      stroke: var(--surface);
      stroke-width: 2;
    }
    /* a curva se desenha da esquerda para a direita ao abrir */
    .reveal {
      animation: reveal var(--dur-slow) var(--ease) both;
      animation-duration: 600ms;
    }
    @keyframes reveal {
      from {
        clip-path: inset(0 100% 0 0);
      }
      to {
        clip-path: inset(0 0 0 0);
      }
    }
    .tip {
      position: absolute;
      width: 210px;
      padding: 9px 11px;
      border-radius: var(--radius);
      background: var(--ink);
      color: var(--on-dark);
      box-shadow: var(--shadow-dark);
      font-size: var(--text-xs);
      pointer-events: none;
      z-index: 2;
    }
    .tip-date {
      color: var(--on-dark-muted);
    }
    .tip-balance {
      font-family: var(--serif);
      font-size: var(--text-2xl);
      margin: 2px 0 4px;
    }
    .tip-move {
      display: flex;
      justify-content: space-between;
      gap: 10px;
      color: var(--on-dark-muted);
    }
    .tip-move span:first-child {
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }
    .tip-move.extra {
      color: var(--on-dark-accent);
    }
  `,
})
export class BalanceChart implements OnDestroy {
  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);

  readonly days = input.required<AccountDay[]>();
  readonly months = input.required<AccountMonth[]>();
  readonly highlights = input<AccountHighlight[]>([]);

  protected readonly height = HEIGHT;
  protected readonly padTop = PAD_TOP;
  protected readonly padBottom = PAD_BOTTOM;
  protected readonly padRight = PAD_RIGHT;
  protected readonly plotHeight = HEIGHT - PAD_TOP - PAD_BOTTOM;
  protected readonly width = signal(800);
  protected readonly active = signal<Point | null>(null);
  protected readonly brl = formatBrl;
  protected readonly money = formatMoney;
  protected readonly dayMonth = formatDayMonth;

  private observer: ResizeObserver | null = null;

  constructor() {
    afterNextRender(() => {
      this.width.set(this.host.nativeElement.clientWidth || 800);
      this.observer = new ResizeObserver(([entry]) => this.width.set(Math.round(entry.contentRect.width)));
      this.observer.observe(this.host.nativeElement);
    });
  }

  ngOnDestroy(): void {
    this.observer?.disconnect();
  }

  protected readonly label = computed(() => {
    const d = this.days();
    return d.length ? `Saldo de ${formatDayMonth(d[0].date)} a ${formatDayMonth(d[d.length - 1].date)}` : 'Saldo';
  });

  protected readonly geometry = computed(() => {
    const days = this.days();
    const months = this.months();
    const w = this.width();
    const empty = {
      points: [] as Point[],
      segments: [] as { line: string; area: string }[],
      gaps: [] as { x: number; w: number }[],
      yTicks: [] as { y: number; label: string }[],
      monthTicks: [] as { x: number; label: string }[],
      marks: [] as { key: string; x: number; y: number; extraordinary: boolean }[],
    };
    if (days.length === 0 || months.length === 0) {
      return empty;
    }
    const t0 = time(days[0].date);
    const t1 = time(endOfMonth(months[months.length - 1].period));
    const span = Math.max(t1 - t0, 1);
    const plotW = w - PAD_RIGHT;
    const x = (t: number) => ((t - t0) / span) * plotW;

    const values = days.map((d) => d.balance);
    let min = Math.min(...values);
    let max = Math.max(...values);
    if (min === max) {
      min -= 1;
      max += 1;
    }
    const pad = (max - min) * 0.1;
    min -= pad;
    max += pad;
    const y = (v: number) => PAD_TOP + (1 - (v - min) / (max - min)) * this.plotHeight;

    const missing = new Set(months.filter((m) => m.coverage === 'NONE').map((m) => m.period));
    const points: Point[] = days.map((d) => ({ t: time(d.date), x: x(time(d.date)), y: y(d.balance), day: d }));

    // degraus; a linha quebra onde ha mes sem cobertura entre dois pontos
    const segments: { line: string; area: string }[] = [];
    let current: Point[] = [];
    const flush = () => {
      if (current.length > 0) {
        let line = `M${current[0].x},${current[0].y}`;
        for (let i = 1; i < current.length; i++) {
          line += `H${current[i].x}V${current[i].y}`;
        }
        const bottom = HEIGHT - PAD_BOTTOM;
        const area = `${line}V${bottom}H${current[0].x}Z`;
        segments.push({ line, area });
      }
      current = [];
    };
    for (let i = 0; i < points.length; i++) {
      if (i > 0 && hasGapBetween(points[i - 1].day.date, points[i].day.date, missing)) {
        flush();
      }
      current.push(points[i]);
    }
    flush();

    const gaps = months
      .filter((m) => m.coverage === 'NONE')
      .map((m) => {
        const start = x(time(`${m.period}-01`));
        return { x: start, w: x(time(endOfMonth(m.period))) - start };
      });

    const monthTicks = months.map((m, i) => {
      const [yy, mm] = m.period.split('-').map(Number);
      const label = MONTHS_SHORT[mm - 1] + (i === 0 || mm === 1 ? ` ${String(yy).slice(2)}` : '');
      return { x: x(time(`${m.period}-01`)), label };
    });

    const yTicks = [max - pad, (max + min) / 2, min + pad].map((v) => ({ y: y(v), label: formatBrl(v) }));

    const balanceOn = new Map(days.map((d) => [d.date, d.balance]));
    const marks = this.highlights()
      .filter((h) => balanceOn.has(h.date))
      .map((h) => ({ key: `${h.transactionId}`, x: x(time(h.date)), y: y(balanceOn.get(h.date)!), extraordinary: h.extraordinary }));

    return { points, segments, gaps, yTicks, monthTicks, marks };
  });

  /** O mouse que passa, o dedo que toca ou arrasta: o dia sob ele. */
  protected hover(e: PointerEvent): void {
    const rect = (e.currentTarget as SVGElement).getBoundingClientRect();
    this.active.set(pointAt(this.geometry().points, e.clientX - rect.left));
  }

  /** O mouse (ou a caneta) que sai apaga o dia; o dedo que solta deixa o último tocado à vista. */
  protected leave(e: PointerEvent): void {
    if (e.pointerType !== 'touch') {
      this.active.set(null);
    }
  }

  protected tipLeft(x: number): number {
    const w = this.width();
    const left = x + 14 + TIP_WIDTH > w - PAD_RIGHT ? x - 14 - TIP_WIDTH : x + 14;
    // na tela estreita, nem de um lado nem do outro cabe: fica dentro do gráfico
    return Math.max(0, Math.min(left, w - TIP_WIDTH));
  }

  protected highlightsOn(date: string): AccountHighlight[] {
    return this.highlights().filter((h) => h.date === date);
  }
}

/**
 * O dia mostrado na posição `x` do gráfico: o último com saldo até ali (o saldo vale até o próximo movimento); antes do
 * primeiro, o primeiro. Nulo sem pontos.
 */
export function pointAt<T extends { x: number }>(points: readonly T[], x: number): T | null {
  let best: T | null = points[0] ?? null;
  for (const p of points) {
    if (p.x <= x) {
      best = p;
    }
  }
  return best;
}

function time(date: string): number {
  return Date.parse(date + 'T00:00:00Z');
}

/** Ha algum mes sem cobertura entre as duas datas (exclusive)? */
export function hasGapBetween(a: string, b: string, missing: Set<string>): boolean {
  if (missing.size === 0) {
    return false;
  }
  let [y, m] = a.slice(0, 7).split('-').map(Number);
  const end = b.slice(0, 7);
  for (;;) {
    m++;
    if (m > 12) {
      m = 1;
      y++;
    }
    const p = `${y}-${String(m).padStart(2, '0')}`;
    if (p >= end) {
      return false;
    }
    if (missing.has(p)) {
      return true;
    }
  }
}
