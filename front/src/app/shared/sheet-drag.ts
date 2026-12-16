import { DestroyRef, Directive, ElementRef, booleanAttribute, inject, input, output } from '@angular/core';

/** Soltar depois desta fração da altura da folha fecha (#643). */
export const CLOSE_FRACTION = 1 / 3;

/** Um movimento para baixo a esta velocidade (px/ms) ou mais fecha, mesmo curto. */
export const FLICK_SPEED = 0.5;

/** Abaixo disto (px), foi um toque, não um arraste: não fecha por velocidade. */
const MIN_FLICK_DISTANCE = 12;

/** A janela (ms) das amostras que dão a velocidade ao soltar. */
const SPEED_WINDOW = 100;

/** Uma posição do dedo: `y` em px, `t` em ms. */
export interface DragSample {
  y: number;
  t: number;
}

/**
 * A regra de fechar a folha puxada para baixo (#643): soltar depois de um terço da altura, ou com um movimento rápido
 * para baixo, fecha; antes disso, a folha volta ao lugar. `distance` é quanto ela desceu (px), `height` a altura dela e
 * `speed` a velocidade ao soltar (px/ms, positiva para baixo).
 */
export function closesOnRelease(distance: number, height: number, speed: number): boolean {
  if (height <= 0) {
    return false;
  }
  if (distance >= height * CLOSE_FRACTION) {
    return true;
  }
  return distance >= MIN_FLICK_DISTANCE && speed >= FLICK_SPEED;
}

/** A velocidade (px/ms) das amostras dos últimos 100 ms antes de `now` (por padrão, a última); sem duas, zero. */
export function releaseSpeed(samples: readonly DragSample[], now = samples.at(-1)?.t ?? 0): number {
  const recent = samples.filter((s) => s.t >= now - SPEED_WINDOW);
  const first = recent[0];
  const last = recent.at(-1);
  if (!first || !last || last.t === first.t) {
    return 0;
  }
  return (last.y - first.y) / (last.t - first.t);
}

/** O que não começa arraste: quem recebe o toque (o ×, um campo, um link). */
const NOT_A_GRIP = 'button, input, textarea, select, a, [contenteditable]';

/**
 * Puxar uma folha do celular para baixo (#643). Vai na faixa de arraste (a alça e o topo, nunca o corpo que rola): a
 * folha (`.side-panel` em volta) acompanha o dedo, e ao soltar `closesOnRelease` decide. Para fechar, emite
 * `sheetDragClose` e deixa a folha onde o dedo soltou, para a saída (`anim-slide-out`) continuar dali; se não fecha,
 * ou se `sheetDragCanClose` diz que não pode (alteração não salva), ela volta ao lugar. Dedo e mouse pelo mesmo
 * caminho (Pointer Events). Com "reduzir movimento", o `motion.css` faz a volta ser instantânea.
 */
@Directive({
  selector: '[appSheetDrag]',
  host: {
    '[class.sheet-drag]': 'enabled()',
    '(pointerdown)': 'down($event)',
    '(pointermove)': 'move($event)',
    '(pointerup)': 'up($event)',
    '(pointercancel)': 'cancel()',
  },
})
export class SheetDrag {
  /** liga o arraste (no celular) */
  readonly enabled = input(false, { alias: 'appSheetDrag', transform: booleanAttribute });
  /** pode fechar agora? (com alteração não salva, não: a folha volta ao lugar) */
  readonly sheetDragCanClose = input<() => boolean>(() => true);
  /** soltou além do limite: quem usa fecha a folha (pelo mesmo caminho do ×) */
  readonly sheetDragClose = output<void>();

  private readonly host = inject<ElementRef<HTMLElement>>(ElementRef);
  private drag: { sheet: HTMLElement; pointer: number; start: number; height: number; samples: DragSample[] } | null = null;
  private settling: (() => void) | null = null;

  constructor() {
    inject(DestroyRef).onDestroy(() => this.settling?.());
  }

  protected down(e: PointerEvent): void {
    if (!this.enabled() || this.drag !== null || !e.isPrimary || e.button !== 0) {
      return;
    }
    if (e.target instanceof Element && e.target.closest(NOT_A_GRIP)) {
      return;
    }
    const sheet = this.host.nativeElement.closest<HTMLElement>('.side-panel');
    if (!sheet) {
      return;
    }
    // pegou a folha ainda voltando ao lugar: continua de onde ela está, sem pular
    const offset = offsetOf(sheet);
    this.settling?.();
    this.host.nativeElement.setPointerCapture?.(e.pointerId);
    sheet.style.transition = 'none';
    sheet.style.transform = offset > 0 ? `translateY(${offset}px)` : '';
    this.drag = {
      sheet,
      pointer: e.pointerId,
      start: e.clientY - offset,
      height: sheet.getBoundingClientRect().height,
      samples: [{ y: e.clientY, t: e.timeStamp }],
    };
  }

  protected move(e: PointerEvent): void {
    const d = this.drag;
    if (d?.pointer !== e.pointerId) {
      return;
    }
    e.preventDefault();
    d.samples.push({ y: e.clientY, t: e.timeStamp });
    if (d.samples.length > 20) {
      d.samples.shift();
    }
    d.sheet.style.transform = `translateY(${Math.max(0, e.clientY - d.start)}px)`;
  }

  protected up(e: PointerEvent): void {
    const d = this.drag;
    if (d?.pointer !== e.pointerId) {
      return;
    }
    this.drag = null;
    d.samples.push({ y: e.clientY, t: e.timeStamp });
    const distance = Math.max(0, e.clientY - d.start);
    if (closesOnRelease(distance, d.height, releaseSpeed(d.samples)) && this.sheetDragCanClose()()) {
      // a folha fica onde o dedo soltou: a saída desce dali
      d.sheet.style.transition = '';
      this.sheetDragClose.emit();
      return;
    }
    this.putBack(d.sheet);
  }

  protected cancel(): void {
    const d = this.drag;
    this.drag = null;
    if (d) {
      this.putBack(d.sheet);
    }
  }

  /** Devolve a folha ao lugar, deslizando (instantâneo com "reduzir movimento"). */
  private putBack(sheet: HTMLElement): void {
    sheet.style.transition = 'transform var(--dur) var(--ease)';
    sheet.style.transform = '';
    const done = (): void => {
      clearTimeout(timer);
      sheet.removeEventListener('transitionend', onEnd);
      sheet.style.transition = '';
      this.settling = null;
    };
    // o transitionend não vem se a folha já estava no lugar
    const timer = setTimeout(done, 400);
    // o transitionend de um filho (a cor de um botão) sobe até a folha: só o da própria folha encerra
    const onEnd = (ev: TransitionEvent): void => {
      if (ev.target === sheet && ev.propertyName === 'transform') {
        done();
      }
    };
    sheet.addEventListener('transitionend', onEnd);
    this.settling = done;
  }
}

/** Quanto a folha está descida agora (px), pelo estilo calculado (no meio da volta, o valor da transição). */
function offsetOf(sheet: HTMLElement): number {
  if (typeof DOMMatrixReadOnly !== 'function') {
    return 0;
  }
  const transform = getComputedStyle(sheet).transform;
  return transform && transform !== 'none' ? Math.max(0, new DOMMatrixReadOnly(transform).m42) : 0;
}
