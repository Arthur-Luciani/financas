import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';

import { MERCADO } from '../../api/testing';
import { flushAccountRequests } from '../../ledger/testing';
import { CategoryPicker } from './category-picker';

/** Setas ← e → no seletor: abrem e fecham as mães sem sair da busca (#344). */
describe('category-picker: ← e →', () => {
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<CategoryPicker>>;

  async function render(): Promise<void> {
    fixture.detectChanges();
    flushAccountRequests(TestBed.inject(HttpTestingController));
    await fixture.whenStable();
    fixture.detectChanges();
    flushAccountRequests(TestBed.inject(HttpTestingController));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  function search(): HTMLInputElement {
    return el.querySelector<HTMLInputElement>('.search input')!;
  }

  /** a tecla na busca; devolve se o componente a tomou (preventDefault) */
  async function press(key: string, mods: KeyboardEventInit = {}): Promise<boolean> {
    const ev = new KeyboardEvent('keydown', { key, bubbles: true, cancelable: true, ...mods });
    search().dispatchEvent(ev);
    await render();
    return ev.defaultPrevented;
  }

  function labels(): string[] {
    return [...el.querySelectorAll('.row')].map((r) => r.querySelector('.label')!.textContent!.trim());
  }

  function activeLabel(): string {
    return el.querySelector('.row.active .label')!.textContent!.trim();
  }

  /** marca a linha pelo nome, descendo com ↓ */
  async function goTo(label: string): Promise<void> {
    for (let i = 0; i < 30 && activeLabel() !== label; i++) await press('ArrowDown');
    expect(activeLabel()).toBe(label);
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(CategoryPicker);
    el = fixture.nativeElement;
    const http = TestBed.inject(HttpTestingController);
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      flushAccountRequests(http);
      await fixture.whenStable();
    }
    fixture.componentInstance.open();
    await render();
  });

  it('→ numa mãe fechada abre as subcategorias, mantendo a mãe marcada', async () => {
    await goTo('Lazer');
    expect(labels()).not.toContain('Futebol');
    expect(await press('ArrowRight')).toBe(true);
    expect(labels()).toContain('Futebol');
    expect(activeLabel()).toBe('Lazer');
  });

  it('→ numa mãe aberta marca a primeira subcategoria', async () => {
    await goTo('Lazer');
    await press('ArrowRight');
    expect(await press('ArrowRight')).toBe(true);
    expect(activeLabel()).toBe('Geral');
  });

  it('← numa subcategoria volta a marcar a mãe e a fecha', async () => {
    await goTo('Lazer');
    await press('ArrowRight');
    await goTo('Futebol');
    expect(await press('ArrowLeft')).toBe(true);
    expect(activeLabel()).toBe('Lazer');
    expect(labels()).not.toContain('Futebol');
  });

  it('← numa mãe aberta a fecha; numa fechada não faz nada', async () => {
    await goTo('Lazer');
    await press('ArrowRight');
    expect(await press('ArrowLeft')).toBe(true);
    expect(labels()).not.toContain('Futebol');
    expect(activeLabel()).toBe('Lazer');
    expect(await press('ArrowLeft')).toBe(false);
  });

  it('→ e ← numa categoria sem filhas seguem o campo', async () => {
    await goTo('Mercado');
    expect(await press('ArrowRight')).toBe(false);
    expect(await press('ArrowLeft')).toBe(false);
  });

  for (const mod of ['shiftKey', 'ctrlKey', 'altKey', 'metaKey'] as const) {
    it(`com ${mod} apertado, → e ← ficam para o navegador (#451)`, async () => {
      await goTo('Lazer');
      expect(await press('ArrowRight', { [mod]: true })).toBe(false);
      expect(labels()).not.toContain('Futebol');
      await press('ArrowRight');
      expect(labels()).toContain('Futebol');
      expect(await press('ArrowLeft', { [mod]: true })).toBe(false);
      expect(labels()).toContain('Futebol');
    });
  }

  it('com texto na busca, → e ← não são tomadas', async () => {
    search().value = 'laz';
    search().dispatchEvent(new Event('input'));
    await render();
    expect(await press('ArrowRight')).toBe(false);
    expect(await press('ArrowLeft')).toBe(false);
  });

  /** O que é igual no seletor de favorecido: a base comum (shared/combobox.ts, #476). */
  it('o mouse marca a linha e o ↵ escolhe a que está sob ele', async () => {
    const emitted: number[] = [];
    fixture.componentInstance.valueChange.subscribe((v) => emitted.push(v));
    const mercado = [...el.querySelectorAll<HTMLElement>('.row')].find(
      (r) => r.querySelector('.label')!.textContent!.trim() === 'Mercado',
    )!;
    mercado.dispatchEvent(new MouseEvent('mousemove', { bubbles: true }));
    await render();
    expect(activeLabel()).toBe('Mercado');
    expect(await press('Enter')).toBe(true);
    expect(emitted).toEqual([MERCADO.id]);
  });

  it('Esc com texto na busca só a limpa; a lista continua aberta', async () => {
    search().value = 'laz';
    search().dispatchEvent(new Event('input'));
    await render();
    expect(await press('Escape')).toBe(true);
    expect(search().value).toBe('');
    expect(fixture.componentInstance.opened()).toBe(true);
  });

  it('compondo um acento (IME), o ↵ não escolhe', async () => {
    const emitted: number[] = [];
    fixture.componentInstance.valueChange.subscribe((v) => emitted.push(v));
    await goTo('Mercado');
    expect(await press('Enter', { isComposing: true })).toBe(false);
    expect(emitted).toEqual([]);
  });
});

/** O modo `compact` do card de regra: lista ancorada, sem atalhos, grupos recolhidos (#345). */
describe('category-picker: compact', () => {
  let el: HTMLElement;
  let fixture: ReturnType<typeof TestBed.createComponent<CategoryPicker>>;

  async function render(): Promise<void> {
    fixture.detectChanges();
    flushAccountRequests(TestBed.inject(HttpTestingController));
    await fixture.whenStable();
    fixture.detectChanges();
    flushAccountRequests(TestBed.inject(HttpTestingController));
    await fixture.whenStable();
    fixture.detectChanges();
  }

  /** Espera a busca (ela espera o digitar parar) e responde. */
  async function searched(): Promise<void> {
    await new Promise((r) => setTimeout(r, 160));
    await render();
  }

  function labels(): string[] {
    return [...el.querySelectorAll('.row')].map((r) => r.querySelector('.label')!.textContent!.trim());
  }

  async function setup(compact: boolean): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    fixture = TestBed.createComponent(CategoryPicker);
    el = fixture.nativeElement;
    document.body.appendChild(el);
    fixture.componentRef.setInput('compact', compact);
    const http = TestBed.inject(HttpTestingController);
    for (let i = 0; i < 3; i++) {
      fixture.detectChanges();
      flushAccountRequests(http);
      await fixture.whenStable();
    }
  }

  it('sem o compacto, o campo tem o /, a lista é a do painel e os atalhos valem', async () => {
    await setup(false);
    el.querySelector<HTMLElement>('.field')!.click();
    await render();
    expect(el.querySelector('.field kbd')).not.toBeNull();
    expect(el.querySelector('.pop.compact')).toBeNull();
    expect(el.querySelector('.veil.clear')).toBeNull();
    expect(fixture.componentInstance.shortcuts().length).toBeGreaterThan(0);
    expect(labels()).toContain('Receitas');
  });

  it('abre ancorada, sem o /, sem atalhos e sem véu', async () => {
    await setup(true);
    el.querySelector<HTMLElement>('.field')!.click();
    await render();
    expect(el.querySelector('.field kbd')).toBeNull();
    expect(el.querySelector('.pop.compact')).not.toBeNull();
    expect(el.querySelector('.veil')).toBeNull();
    expect(fixture.componentInstance.shortcuts()).toEqual([]);
    await new Promise((r) => setTimeout(r));
    expect(document.activeElement).toBe(el.querySelector('.search input'));
  });

  it('recolhe os grupos fora do principal, com a contagem, e abre ao clicar', async () => {
    await setup(true);
    fixture.componentInstance.open();
    await render();
    expect(labels()).toContain('Mercado');
    expect(labels()).not.toContain('Rendimentos');
    const group = [...el.querySelectorAll<HTMLElement>('.row.group')].find((r) => r.textContent!.includes('Receitas'))!;
    expect(group.textContent).toContain('▸');
    expect(group.querySelector('.row-hint')!.textContent!.trim()).toMatch(/^\d+$/);
    group.click();
    await render();
    expect(labels()).toContain('Rendimentos');
  });

  it('a busca acha nos grupos recolhidos', async () => {
    await setup(true);
    fixture.componentInstance.open();
    await render();
    const input = el.querySelector<HTMLInputElement>('.search input')!;
    input.value = 'rendim';
    input.dispatchEvent(new Event('input'));
    await searched();
    expect(labels()).toContain('Rendimentos');
  });

  it('Esc fecha só a lista, sem subir ao diálogo, e o foco volta ao campo', async () => {
    await setup(true);
    fixture.componentInstance.open();
    await render();
    const ev = new KeyboardEvent('keydown', { key: 'Escape', bubbles: true, cancelable: true });
    el.querySelector('.search input')!.dispatchEvent(ev);
    await render();
    await new Promise((r) => setTimeout(r));
    expect(el.querySelector('.pop')).toBeNull();
    expect(document.activeElement).toBe(el.querySelector('.field'));
  });

  it('escolher emite o valor e fecha', async () => {
    await setup(true);
    const emitted: number[] = [];
    fixture.componentInstance.valueChange.subscribe((v) => emitted.push(v));
    fixture.componentInstance.open();
    await render();
    [...el.querySelectorAll<HTMLElement>('.row')].find((r) => r.textContent!.includes('Mercado'))!.click();
    await render();
    expect(emitted).toEqual([MERCADO.id]);
    expect(el.querySelector('.pop')).toBeNull();
  });

  function key(k: string, target: Element = el.querySelector('.search input')!): KeyboardEvent {
    const ev = new KeyboardEvent('keydown', { key: k, bubbles: true, cancelable: true });
    target.dispatchEvent(ev);
    return ev;
  }

  it('↑/↓ e ↵ andam pela lista; ↵ na linha de grupo abre e fecha o grupo', async () => {
    await setup(true);
    fixture.componentInstance.open();
    await render();
    const active = () => el.querySelector('.row.active .label')!.textContent!.trim();
    for (let i = 0; i < 30 && active() !== 'Receitas'; i++) {
      key('ArrowDown');
      await render();
    }
    expect(active()).toBe('Receitas');
    key('Enter');
    await render();
    expect(labels()).toContain('Rendimentos');
    expect(active()).toBe('Receitas');
    key('Enter');
    await render();
    expect(labels()).not.toContain('Rendimentos');
  });

  it('↵ numa categoria emite o valor e fecha', async () => {
    await setup(true);
    const emitted: number[] = [];
    fixture.componentInstance.valueChange.subscribe((v) => emitted.push(v));
    fixture.componentInstance.open();
    await render();
    const active = () => el.querySelector('.row.active .label')!.textContent!.trim();
    for (let i = 0; i < 30 && active() !== 'Mercado'; i++) {
      key('ArrowDown');
      await render();
    }
    key('Enter');
    await render();
    expect(emitted).toEqual([MERCADO.id]);
    expect(el.querySelector('.pop')).toBeNull();
  });

  it('Esc não sobe ao diálogo', async () => {
    await setup(true);
    fixture.componentInstance.open();
    await render();
    const up = vi.fn();
    document.body.addEventListener('keydown', up);
    key('Escape');
    document.body.removeEventListener('keydown', up);
    expect(up).not.toHaveBeenCalled();
  });

  it('clique fora fecha a lista', async () => {
    await setup(true);
    fixture.componentInstance.open();
    await render();
    document.body.dispatchEvent(new Event('pointerdown', { bubbles: true }));
    document.body.dispatchEvent(new Event('pointerup', { bubbles: true }));
    await new Promise((r) => setTimeout(r));
    await render();
    expect(el.querySelector('.pop')).toBeNull();
  });

  it('o rodapé continua oferecendo criar categoria', async () => {
    await setup(true);
    fixture.componentInstance.open();
    await render();
    const link = el.querySelector<HTMLElement>('.foot .link')!;
    expect(link.textContent).toContain('Nova categoria');
    link.click();
    await render();
    expect(el.querySelector('.foot input')).not.toBeNull();
  });

  it('com touch, a lista ganha a classe de 44px', async () => {
    await setup(true);
    fixture.componentRef.setInput('touch', true);
    fixture.componentInstance.open();
    await render();
    expect(el.querySelector('.pop.compact.touch')).not.toBeNull();
  });
});
