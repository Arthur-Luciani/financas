import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';

import { SidePanel } from './side-panel';

@Component({
  imports: [SidePanel],
  template: `
    @if (shown()) {
      <app-side-panel label="Favorecido Aurora" [heading]="heading()" [modal]="modal()" (closed)="closes = closes + 1">
        <span panelBadge class="badge">Sem regra</span>
        <p class="content">corpo</p>
        <div panelFoot class="foot">botões</div>
      </app-side-panel>
    }
  `,
})
class Host {
  readonly shown = signal(true);
  readonly heading = signal<string | null>('Aurora');
  readonly modal = signal(false);
  closes = 0;
}

/** O painel lateral (ADR-0027, item 2): o que é igual em todo painel mora nele. */
describe('SidePanel', () => {
  async function render(change: (h: Host) => void = () => undefined) {
    const fixture = TestBed.createComponent(Host);
    change(fixture.componentInstance);
    document.body.append(fixture.nativeElement);
    fixture.detectChanges();
    await fixture.whenStable();
    const el = fixture.nativeElement as HTMLElement;
    return { fixture, el, panel: el.querySelector<HTMLElement>('app-side-panel')! };
  }

  it('ao lado da lista: complementar, sem aria-modal, com o nome e o foco ao abrir', async () => {
    const { panel, fixture } = await render();
    expect(panel.getAttribute('role')).toBe('complementary');
    expect(panel.getAttribute('aria-modal')).toBeNull();
    expect(panel.getAttribute('aria-label')).toBe('Favorecido Aurora');
    expect(panel.classList).not.toContain('modal');
    expect(document.activeElement).toBe(panel);
    fixture.nativeElement.remove();
  });

  it('com heading: título, etiqueta, corpo e pé no lugar; o × avisa quem abriu', async () => {
    const { panel, fixture } = await render();
    expect(panel.querySelector('.side-panel-head h2')!.textContent).toBe('Aurora');
    expect(panel.querySelector('.side-panel-title .badge')).not.toBeNull();
    expect(panel.querySelector('.side-panel-body .content')).not.toBeNull();
    expect(panel.querySelector('.side-panel-body .foot')).toBeNull();
    expect(panel.lastElementChild!.classList).toContain('foot');

    panel.querySelector<HTMLButtonElement>('.side-panel-close')!.click();
    expect(fixture.componentInstance.closes).toBe(1);
    fixture.nativeElement.remove();
  });

  it('sem heading, não há cabeçalho e o conteúdo é o painel inteiro', async () => {
    const { panel, fixture } = await render((h) => h.heading.set(null));
    expect(panel.querySelector('.side-panel-head')).toBeNull();
    expect(panel.querySelector('.side-panel-body')!.classList).toContain('bare');
    fixture.nativeElement.remove();
  });

  it('modal: é um diálogo com aria-modal (a página de baixo para de rolar, #393)', async () => {
    const { panel, fixture } = await render((h) => h.modal.set(true));
    expect(panel.getAttribute('role')).toBe('dialog');
    expect(panel.getAttribute('aria-modal')).toBe('true');
    expect(panel.classList).toContain('modal');
    fixture.nativeElement.remove();
  });
});
