import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { Dialog } from './dialog';
import { fakeViewport } from '../viewport.testing';

@Component({
  imports: [Dialog],
  template: `
    @if (shown()) {
      <app-dialog heading="Nova categoria" [phone]="phone()" (closed)="closes = closes + 1">
        <input class="campo" />
        <button dialogFoot class="cancelar" type="button">Cancelar</button>
        <button dialogFoot class="criar" type="button">Criar</button>
      </app-dialog>
    }
  `,
})
class Host {
  readonly shown = signal(true);
  readonly phone = signal(false);
  closes = 0;
}

/** O diálogo (ADR-0027, item 2): o que é igual em todo diálogo mora nele (#394). */
describe('Dialog', () => {
  async function render(change: (h: Host) => void = () => undefined) {
    const fixture = TestBed.createComponent(Host);
    change(fixture.componentInstance);
    document.body.append(fixture.nativeElement);
    fixture.detectChanges();
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, el, box: el.querySelector<HTMLElement>('[role="dialog"]')! };
  }

  const key = (k: string, shift = false) => {
    const e = new KeyboardEvent('keydown', { key: k, shiftKey: shift, bubbles: true, cancelable: true });
    document.dispatchEvent(e);
    return e;
  };

  it('modal (a página de baixo para de rolar), com o título ligado e o foco na caixa', async () => {
    const { box, fixture } = await render();
    expect(box.getAttribute('aria-modal')).toBe('true');
    const title = box.querySelector('h2')!;
    expect(title.textContent).toBe('Nova categoria');
    expect(box.getAttribute('aria-labelledby')).toBe(title.id);
    expect(document.activeElement).toBe(box);
    fixture.nativeElement.remove();
  });

  it('os botões marcados com dialogFoot vão para o pé', async () => {
    const { box, fixture } = await render();
    const foot = box.querySelector('.dialog-foot')!;
    expect([...foot.querySelectorAll('button')].map((b) => b.className)).toEqual(['cancelar', 'criar']);
    expect(box.querySelector('.dialog-body .campo')).not.toBeNull();
    fixture.nativeElement.remove();
  });

  it('Esc, × e o clique no véu avisam quem abriu; o clique dentro da caixa, não', async () => {
    const { box, el, fixture } = await render();
    const host = fixture.componentInstance;
    expect(key('Escape').defaultPrevented).toBe(true);
    box.querySelector<HTMLButtonElement>('.close')!.click();
    box.click();
    el.querySelector<HTMLElement>('app-dialog')!.click();
    expect(host.closes).toBe(3);
    fixture.nativeElement.remove();
  });

  it('o Esc que o conteúdo já tratou não fecha', async () => {
    const { fixture } = await render();
    const e = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
    e.preventDefault();
    document.dispatchEvent(e);
    expect(fixture.componentInstance.closes).toBe(0);
    fixture.nativeElement.remove();
  });

  it('no celular: tela cheia e "‹" no lugar do ×', async () => {
    const { box, fixture } = await render((h) => h.phone.set(true));
    expect(box.classList).toContain('phone');
    expect(box.querySelector('.back')).not.toBeNull();
    expect(box.querySelector('.close')).toBeNull();
    fixture.nativeElement.remove();
  });

  it('ao fechar, o foco volta ao que o tinha', async () => {
    const before = document.createElement('button');
    document.body.append(before);
    before.focus();
    const { fixture } = await render();
    fixture.componentInstance.shown.set(false);
    fixture.detectChanges();
    await fixture.whenStable();
    expect(document.activeElement).toBe(before);
    before.remove();
    fixture.nativeElement.remove();
  });

  describe('o voltar do Android (#627)', () => {
    const popped = (): Promise<void> =>
      new Promise((resolve) => window.addEventListener('popstate', () => setTimeout(resolve), { once: true }));

    beforeEach(async () => {
      TestBed.configureTestingModule({ providers: [fakeViewport(true).provider] });
      // o histórico do jsdom é um só para o worker (#633): o voltar de um teste anterior assenta antes, e a entrada de
      // baixo deste teste é uma comum, sem a marca de camada que outro teste tenha deixado
      await new Promise((resolve) => setTimeout(resolve, 20));
      history.pushState(null, '');
    });

    it('o voltar avisa quem abriu, como o ‹; fechado, a entrada sai', async () => {
      const { fixture } = await render();
      expect(history.state).toHaveProperty('cofreCamada');

      history.back();
      await popped();
      expect(fixture.componentInstance.closes).toBe(1);

      fixture.componentInstance.shown.set(false);
      fixture.detectChanges();
      await fixture.whenStable();
      await vi.waitFor(() => expect(history.state ?? {}).not.toHaveProperty('cofreCamada'));
      fixture.nativeElement.remove();
    });

    it('se quem abriu não fecha, o diálogo continua e o voltar seguinte vale de novo', async () => {
      const { fixture } = await render();

      history.back();
      await popped();
      fixture.detectChanges();
      await fixture.whenStable();
      expect(history.state).toHaveProperty('cofreCamada');

      history.back();
      await popped();
      expect(fixture.componentInstance.closes).toBe(2);
      fixture.nativeElement.remove();
    });
  });
});
