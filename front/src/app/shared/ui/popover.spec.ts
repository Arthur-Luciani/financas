import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Dialog } from './dialog';
import { Popover, PopoverOutside } from './popover';

@Component({
  imports: [Popover],
  template: `
    <button #anchor class="anchor" type="button">abre</button>
    <button class="fora" type="button" (click)="clicks = clicks + 1">fora</button>
    @if (shown()) {
      <app-popover [anchor]="anchor" [outside]="outside()" (closed)="reasons.push($event)">
        <button class="dentro" type="button">dentro</button>
      </app-popover>
    }
  `,
})
class Host {
  readonly shown = signal(true);
  readonly outside = signal<PopoverOutside>('swallow');
  readonly reasons: string[] = [];
  clicks = 0;
}

/** A lista suspensa (#398): o que é igual em toda lista suspensa mora nela. */
describe('Popover', () => {
  async function render(change: (h: Host) => void = () => undefined) {
    const fixture = TestBed.createComponent(Host);
    change(fixture.componentInstance);
    document.body.append(fixture.nativeElement);
    fixture.detectChanges();
    await fixture.whenStable();
    return { fixture, el: fixture.nativeElement as HTMLElement, host: fixture.componentInstance };
  }

  /** Um clique de verdade: pointerdown, pointerup e click. */
  async function press(target: HTMLElement): Promise<void> {
    target.dispatchEvent(new Event('pointerdown', { bubbles: true }));
    target.dispatchEvent(new Event('pointerup', { bubbles: true }));
    target.click();
    await new Promise((r) => setTimeout(r));
  }

  it('o clique fora fecha e, com swallow, não aperta o que está embaixo', async () => {
    const { el, host, fixture } = await render();
    await press(el.querySelector<HTMLElement>('.fora')!);
    expect(host.reasons).toEqual(['outside']);
    expect(host.clicks).toBe(0);
    // fechada, o próximo clique já passa
    host.shown.set(false);
    fixture.detectChanges();
    await press(el.querySelector<HTMLElement>('.fora')!);
    expect(host.clicks).toBe(1);
    fixture.nativeElement.remove();
  });

  it('com pass, o clique fora fecha e segue; com none, nada acontece', async () => {
    const { el, host, fixture } = await render((h) => h.outside.set('pass'));
    await press(el.querySelector<HTMLElement>('.fora')!);
    expect(host.reasons).toEqual(['outside']);
    expect(host.clicks).toBe(1);

    host.outside.set('none');
    fixture.detectChanges();
    await press(el.querySelector<HTMLElement>('.fora')!);
    expect(host.reasons).toEqual(['outside']);
    expect(host.clicks).toBe(2);
    fixture.nativeElement.remove();
  });

  it('o clique dentro da lista ou no campo que a abre não conta como fora', async () => {
    const { el, host, fixture } = await render();
    await press(el.querySelector<HTMLElement>('.dentro')!);
    await press(el.querySelector<HTMLElement>('.anchor')!);
    expect(host.reasons).toEqual([]);
    fixture.nativeElement.remove();
  });

  it('Esc com o foco dentro fecha só a lista: o evento não sobe', async () => {
    const { el, host, fixture } = await render();
    const up = vi.fn();
    el.addEventListener('keydown', up);
    const esc = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
    el.querySelector<HTMLElement>('.dentro')!.dispatchEvent(esc);
    expect(host.reasons).toEqual(['escape']);
    expect(esc.defaultPrevented).toBe(true);
    expect(up).not.toHaveBeenCalled();
    fixture.nativeElement.remove();
  });

  it('fechada, para de ouvir o clique fora', async () => {
    const { el, host, fixture } = await render();
    host.shown.set(false);
    fixture.detectChanges();
    await fixture.whenStable();
    await press(el.querySelector<HTMLElement>('.fora')!);
    expect(host.reasons).toEqual([]);
    expect(host.clicks).toBe(1);
    fixture.nativeElement.remove();
  });

  describe('dentro de um diálogo (#500)', () => {
    @Component({
      imports: [Popover, Dialog],
      template: `
        <app-dialog heading="Dividir" [restoreFocus]="false">
          <button #anchor class="anchor" type="button">campo</button>
          @if (shown()) {
            <app-popover class="pop" [anchor]="anchor">lista</app-popover>
          }
        </app-dialog>
      `,
    })
    class InDialog {
      readonly shown = signal(true);
    }

    @Component({
      imports: [Popover],
      template: `
        <div class="corpo">
          <button #anchor class="anchor" type="button">campo</button>
          <app-popover class="pop" [anchor]="anchor">lista</app-popover>
        </div>
      `,
    })
    class Outside {}

    let scrolled = 0;
    let rects: ReturnType<typeof vi.spyOn>;
    let show: ReturnType<typeof vi.fn>;

    beforeEach(() => {
      scrolled = 0;
      show = vi.fn();
      (HTMLElement.prototype as unknown as { showPopover: unknown }).showPopover = show;
      // o campo está em (100, 200) e a caixa pede ficar logo embaixo dele; o corpo do diálogo ocupa de 100 a 400
      rects = vi.spyOn(Element.prototype, 'getBoundingClientRect').mockImplementation(function (this: Element) {
        const box = (left: number, top: number, width: number, height: number) =>
          ({ left, top, width, height, right: left + width, bottom: top + height, x: left, y: top, toJSON: () => ({}) }) as DOMRect;
        if (this.classList.contains('anchor')) return box(100, 200 - scrolled, 200, 32);
        if (this.classList.contains('pop')) return box(100, 236, 280, 180);
        if (this.classList.contains('dialog-body')) return box(0, 100, 640, 300);
        return box(0, 0, 0, 0);
      });
    });

    afterEach(() => {
      rects.mockRestore();
      delete (HTMLElement.prototype as unknown as { showPopover?: unknown }).showPopover;
    });

    async function open<T>(type: new () => T) {
      const fixture = TestBed.createComponent(type);
      document.body.append(fixture.nativeElement);
      fixture.detectChanges();
      await fixture.whenStable();
      const el = fixture.nativeElement as HTMLElement;
      return { fixture, el, pop: el.querySelector<HTMLElement>('app-popover')! };
    }

    it('sai do corpo rolável: vai para a camada superior, na posição que o CSS de quem usa deu', async () => {
      const { fixture, pop } = await open(InDialog);
      expect(pop.getAttribute('popover')).toBe('manual');
      expect(show).toHaveBeenCalledTimes(1);
      expect(pop.style.position).toBe('fixed');
      expect(pop.style.left).toBe('100px');
      expect(pop.style.top).toBe('236px');
      expect(pop.style.width).toBe('280px');
      fixture.nativeElement.remove();
    });

    it('rolar o corpo leva a lista junto com o campo', async () => {
      const { fixture, el, pop } = await open(InDialog);
      scrolled = 50;
      el.querySelector('.dialog-body')!.dispatchEvent(new Event('scroll'));
      expect(pop.style.top).toBe('186px');
      expect(pop.style.visibility).toBe('');
      fixture.nativeElement.remove();
    });

    it('o campo que rolou para fora do corpo esconde a lista até voltar', async () => {
      const { fixture, el, pop } = await open(InDialog);
      scrolled = 150;
      el.querySelector('.dialog-body')!.dispatchEvent(new Event('scroll'));
      expect(pop.style.visibility).toBe('hidden');
      scrolled = 0;
      el.querySelector('.dialog-body')!.dispatchEvent(new Event('scroll'));
      expect(pop.style.visibility).toBe('');
      fixture.nativeElement.remove();
    });

    it('a caixa não passa da borda de baixo da janela: cabe e rola por dentro', async () => {
      const { fixture, pop } = await open(InDialog);
      expect(pop.style.maxHeight).toBe(`${window.innerHeight - 236 - 8}px`);
      fixture.nativeElement.remove();
    });

    it('fechada, deixa de acompanhar a rolagem', async () => {
      const { fixture, el, pop } = await open(InDialog);
      fixture.componentInstance.shown.set(false);
      fixture.detectChanges();
      await fixture.whenStable();
      scrolled = 50;
      el.querySelector('.dialog-body')!.dispatchEvent(new Event('scroll'));
      expect(pop.style.top).toBe('236px');
      fixture.nativeElement.remove();
    });

    it('fora de diálogo continua como era: sem camada superior e sem posição fixa', async () => {
      const { fixture, pop } = await open(Outside);
      expect(pop.hasAttribute('popover')).toBe(false);
      expect(show).not.toHaveBeenCalled();
      expect(pop.style.position).toBe('');
      fixture.nativeElement.remove();
    });
  });
});
