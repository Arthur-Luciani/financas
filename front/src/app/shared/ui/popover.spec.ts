import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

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
});
