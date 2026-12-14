import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';

import { CoverageLevel } from '../api/types';
import { OverviewStore } from './overview-store';
import { MonthSwitcher } from './month-switcher';
import { fakeViewport } from './viewport.testing';

@Component({
  imports: [MonthSwitcher],
  template: `<app-month-switcher base="/mes" [current]="current()" [prefix]="prefix()" />`,
})
class Host {
  readonly current = signal<string | null>('2026-10');
  readonly prefix = signal('');
}

/** Os meses de nov/2025 a out/2026; fevereiro sem dados e outubro parcial. */
const MONTHS = [
  '2025-11',
  '2025-12',
  '2026-01',
  '2026-02',
  '2026-03',
  '2026-04',
  '2026-05',
  '2026-06',
  '2026-07',
  '2026-08',
  '2026-09',
  '2026-10',
].map((period) => ({
  period,
  coverage: (period === '2026-02' ? 'NONE' : period === '2026-10' ? 'PARTIAL' : 'COVERED') as CoverageLevel,
}));

describe('seletor de meses', () => {
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<Host>>;
  let navigate: ReturnType<typeof vi.spyOn>;
  let viewport: ReturnType<typeof fakeViewport>;

  function render(months = MONTHS): void {
    TestBed.inject(OverviewStore).overview.set({ months, lastMonth: months.at(-1)!.period, toReview: [], stale: [], divergences: [] });
    fixture.detectChanges();
  }

  function open(period: string): void {
    fixture.componentInstance.current.set(period);
    render();
  }

  /** os meses à vista na tira (os de fora da janela ficam escondidos e fora do Tab) */
  function shown(): string[] {
    return [...el.querySelectorAll<HTMLAnchorElement>('.track a:not([aria-hidden])')].map((a) => a.textContent!.trim());
  }

  function button(label: string): HTMLButtonElement {
    return el.querySelector<HTMLButtonElement>(`button[aria-label="${label}"]`)!;
  }

  function press(key: string, target: Element = button('Mês anterior')): void {
    target.dispatchEvent(new KeyboardEvent('keydown', { key, bubbles: true }));
    fixture.detectChanges();
  }

  function cells(): HTMLButtonElement[] {
    return [...el.querySelectorAll<HTMLButtonElement>('.grid button')];
  }

  beforeEach(() => {
    viewport = fakeViewport();
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([]), viewport.provider] });
    fixture = TestBed.createComponent(Host);
    el = fixture.nativeElement;
    navigate = vi.spyOn(TestBed.inject(Router), 'navigate').mockResolvedValue(true);
  });

  describe('a tira', () => {
    it('no último mês, mostra os 6 até ele, com o aberto ligado', () => {
      render();

      expect(shown()).toEqual(['Mai/2026', 'Jun/2026', 'Jul/2026', 'Ago/2026', 'Set/2026', 'Out/2026']);
      expect(el.querySelector('.track a.on')!.textContent!.trim()).toBe('Out/2026');
      expect(el.querySelector('.track a.on')!.getAttribute('aria-current')).toBe('page');
    });

    it('no meio, mostra até 3 meses antes do aberto e 2 depois', () => {
      open('2026-03');

      expect(shown()).toEqual(['Dez/2025', 'Jan/2026', 'Fev/2026', 'Mar/2026', 'Abr/2026', 'Mai/2026']);
    });

    it('no primeiro mês, encosta na esquerda', () => {
      open('2025-11');

      expect(shown()).toEqual(['Nov/2025', 'Dez/2025', 'Jan/2026', 'Fev/2026', 'Mar/2026', 'Abr/2026']);
    });

    it('os meses fora da janela ficam fora do Tab', () => {
      render();

      const hidden = [...el.querySelectorAll('.track a[aria-hidden="true"]')];
      expect(hidden.length).toBe(6);
      expect(hidden.every((a) => a.getAttribute('tabindex') === '-1')).toBe(true);
    });

    it('cada mês leva à rota dele', () => {
      render();

      expect(el.querySelector('.track a.on')!.getAttribute('href')).toBe('/mes/2026-10');
    });

    it('os pontos de cobertura ficam nos meses: cheio sem dados, vazado parcial', () => {
      open('2026-03');

      const links = [...el.querySelectorAll('.track a')];
      const fev = links.find((a) => a.textContent!.includes('Fev/2026'))!;
      const out = links.find((a) => a.textContent!.includes('Out/2026'))!;
      const jan = links.find((a) => a.textContent!.includes('Jan/2026'))!;
      expect(fev.querySelector('.dot:not(.partial)')!.getAttribute('title')).toBe('Sem dados do banco');
      expect(out.querySelector('.dot.partial')).not.toBeNull();
      expect(jan.querySelector('.dot')).toBeNull();
    });

    it('com até 6 meses, todos à vista', () => {
      render(MONTHS.slice(-4));

      expect(shown()).toEqual(['Jul/2026', 'Ago/2026', 'Set/2026', 'Out/2026']);
    });

    it('com um mês só, não aparece', () => {
      render(MONTHS.slice(-1));

      expect(el.querySelector('.switcher')).toBeNull();
    });

    it('em Tendências, leva o "até" antes', () => {
      fixture.componentInstance.prefix.set('até');
      render();

      expect(el.querySelector('.prefix')!.textContent!.trim()).toBe('até');
    });
  });

  describe('a largura (#492)', () => {
    /** o ResizeObserver de mentira: `resize(px)` diz ao seletor a largura que ele tem */
    let observed: ((entries: { contentRect: { width: number } }[]) => void) | null = null;
    const resize = (width: number) => {
      observed!([{ contentRect: { width } }]);
      fixture.detectChanges();
    };
    const phone = (matches: boolean) => viewport.phone.set(matches);

    beforeEach(() => {
      observed = null;
      vi.stubGlobal(
        'ResizeObserver',
        class {
          constructor(callback: typeof observed) {
            observed = callback;
          }
          observe = vi.fn();
          disconnect = vi.fn();
        },
      );
    });

    afterEach(() => vi.unstubAllGlobals());

    async function start(): Promise<void> {
      render();
      await fixture.whenStable();
      fixture.detectChanges();
    }

    it('com a página estreita (o painel aberto), mostra menos meses, até 1, sem passar da largura', async () => {
      phone(false);
      await start();
      resize(700);
      expect(shown()).toHaveLength(6);
      resize(400);
      expect(shown()).toEqual(['Ago/2026', 'Set/2026', 'Out/2026']);
      // Transações numa janela de 1100px com o painel aberto: a página tem 302px
      resize(302);
      expect(shown()).toEqual(['Set/2026', 'Out/2026']);
      resize(220);
      expect(shown()).toEqual(['Out/2026']);
      // a tira (setas, meses e calendário) cabe no que mediu
      const width = Number.parseFloat(el.querySelector<HTMLElement>('.viewport')!.style.width) + 3 * 34 + 4 * 4;
      expect(width).toBeLessThanOrEqual(220);
    });

    it('no celular, até 3 meses; numa tela de 360px (318px de página), os 3 cabem', async () => {
      phone(true);
      await start();
      resize(318);
      expect(shown()).toHaveLength(3);
      const width = Number.parseFloat(el.querySelector<HTMLElement>('.viewport')!.style.width) + 3 * 44 + 4 * 4;
      expect(width).toBeLessThanOrEqual(318);
      resize(300);
      expect(shown()).toHaveLength(2);
    });
  });

  describe('as setas', () => {
    it('andam um mês para trás e para a frente', () => {
      open('2026-03');

      button('Mês anterior').click();
      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2026-02']);
      button('Próximo mês').click();
      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2026-04']);
    });

    it('no último mês, a seguinte fica desabilitada', () => {
      render();

      expect(button('Próximo mês').disabled).toBe(true);
      expect(button('Mês anterior').disabled).toBe(false);
    });

    it('no primeiro mês, a anterior fica desabilitada', () => {
      open('2025-11');

      expect(button('Mês anterior').disabled).toBe(true);
      expect(button('Próximo mês').disabled).toBe(false);
    });
  });

  describe('o teclado', () => {
    it('← e → andam um mês', () => {
      open('2026-03');

      press('ArrowLeft');
      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2026-02']);
      press('ArrowRight');
      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2026-04']);
    });

    it('PageUp e PageDown andam um ano, presos às pontas', () => {
      open('2026-03');

      press('PageDown');
      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2026-10']);
      press('PageUp');
      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2025-11']);
    });

    it('Home e End vão ao primeiro e ao último mês', () => {
      open('2026-03');

      press('Home');
      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2025-11']);
      press('End');
      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2026-10']);
    });

    it('na ponta, não navega', () => {
      render();

      press('ArrowRight');
      expect(navigate).not.toHaveBeenCalled();
    });
  });

  describe('a grade do ano', () => {
    it('o calendário abre a grade no ano do mês aberto, com o aberto ligado e a cobertura', () => {
      render();

      button('Escolher mês').click();
      fixture.detectChanges();

      expect(button('Escolher mês').getAttribute('aria-expanded')).toBe('true');
      expect(el.querySelector('.year-title')!.textContent!.trim()).toBe('2026');
      expect(cells().map((c) => c.textContent!.trim())).toEqual([
        'Jan',
        'Fev',
        'Mar',
        'Abr',
        'Mai',
        'Jun',
        'Jul',
        'Ago',
        'Set',
        'Out',
        'Nov',
        'Dez',
      ]);
      expect(
        cells()
          .filter((c) => c.disabled)
          .map((c) => c.textContent!.trim()),
      ).toEqual(['Nov', 'Dez']);
      expect(cells()[1].getAttribute('aria-label')).toBe('Fevereiro/2026, sem dados');
      expect(cells()[9].getAttribute('aria-label')).toBe('Outubro/2026, parcial');
      expect(cells()[9].classList).toContain('on');
      expect(button('Próximo ano').disabled).toBe(true);
    });

    it('troca de ano e chega a qualquer mês com dado', () => {
      render();
      button('Escolher mês').click();
      fixture.detectChanges();

      button('Ano anterior').click();
      fixture.detectChanges();

      expect(el.querySelector('.year-title')!.textContent!.trim()).toBe('2025');
      expect(
        cells()
          .filter((c) => !c.disabled)
          .map((c) => c.textContent!.trim()),
      ).toEqual(['Nov', 'Dez']);
      expect(button('Ano anterior').disabled).toBe(true);

      cells()[11].click();
      fixture.detectChanges();

      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2025-12']);
      expect(el.querySelector('.grid-pop')).toBeNull();
    });

    it('"Último mês" volta ao presente', () => {
      open('2025-12');
      button('Escolher mês').click();
      fixture.detectChanges();

      const last = el.querySelector<HTMLButtonElement>('.foot .link-btn')!;
      expect(last.textContent!.trim()).toBe('Último mês · Out/2026');
      last.click();

      expect(navigate).toHaveBeenLastCalledWith(['/mes', '2026-10']);
    });

    it('Esc fecha a grade', () => {
      render();
      button('Escolher mês').click();
      fixture.detectChanges();

      press('Escape', cells()[0]);

      expect(el.querySelector('.grid-pop')).toBeNull();
      expect(button('Escolher mês').getAttribute('aria-expanded')).toBe('false');
    });
  });
});
