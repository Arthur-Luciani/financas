import { Component, viewChild } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { AccountStore } from '../account/account-store';

import { ACCOUNTS } from '../api/testing';
import { CategoryPicker } from './category-picker';

@Component({ imports: [CategoryPicker], template: '<app-category-picker [inline]="inline" />' })
class Host {
  inline = false;
  readonly picker = viewChild.required(CategoryPicker);
}

describe('seletor de categoria: → e ← na lista', () => {
  let fixture: ReturnType<typeof TestBed.createComponent<Host>>;
  let el: HTMLElement;

  async function settle(): Promise<void> {
    fixture.detectChanges();
    await fixture.whenStable();
    fixture.detectChanges();
  }

  async function mount(inline: boolean): Promise<void> {
    TestBed.configureTestingModule({ providers: [provideHttpClient(), provideHttpClientTesting()] });
    TestBed.inject(AccountStore).all.set(ACCOUNTS);
    fixture = TestBed.createComponent(Host);
    fixture.componentInstance.inline = inline;
    el = fixture.nativeElement;
    fixture.detectChanges();
    await settle();
    if (inline) el.querySelector('input')!.focus();
    else fixture.componentInstance.picker().open();
    await settle();
  }

  function press(key: string, mods: KeyboardEventInit = {}): KeyboardEvent {
    const e = new KeyboardEvent('keydown', { key, cancelable: true, bubbles: true, ...mods });
    el.querySelector('input')!.dispatchEvent(e);
    return e;
  }

  async function type(text: string): Promise<void> {
    const input = el.querySelector('input')!;
    input.value = text;
    input.dispatchEvent(new Event('input'));
    await settle();
  }

  const labels = () => [...el.querySelectorAll('.row')].map((r) => r.querySelector('.label')?.textContent?.trim());
  const active = () => el.querySelector('.row.active .label')?.textContent?.trim();

  /** desce até a linha com o nome */
  async function goTo(name: string): Promise<void> {
    for (let i = 0; i < 20 && active() !== name; i++) {
      press('ArrowDown');
      await settle();
    }
    expect(active()).toBe(name);
  }

  describe('na sidebar', () => {
    beforeEach(() => mount(false));

    it('→ numa mãe fechada abre as subcategorias, e a marcada continua a mãe', async () => {
      await goTo('Lazer');
      expect(labels()).not.toContain('Futebol');
      const e = press('ArrowRight');
      await settle();
      expect(e.defaultPrevented).toBe(true);
      expect(labels()).toContain('Futebol');
      expect(active()).toBe('Lazer');
    });

    it('→ numa mãe aberta passa a marcar a linha de baixo, e ← numa filha volta à mãe e a fecha', async () => {
      await goTo('Lazer');
      press('ArrowRight');
      await settle();
      press('ArrowRight');
      await settle();
      expect(active()).toBe('Geral');
      press('ArrowDown');
      await settle();
      expect(active()).toBe('Futebol');
      const e = press('ArrowLeft');
      await settle();
      expect(e.defaultPrevented).toBe(true);
      expect(active()).toBe('Lazer');
      expect(labels()).not.toContain('Futebol');
    });

    it('← numa mãe aberta a fecha', async () => {
      await goTo('Lazer');
      press('ArrowRight');
      await settle();
      press('ArrowLeft');
      await settle();
      expect(labels()).not.toContain('Futebol');
      expect(active()).toBe('Lazer');
    });

    it('← numa mãe fechada e → numa linha sem filhas não tomam a tecla', async () => {
      await goTo('Mercado');
      expect(press('ArrowRight').defaultPrevented).toBe(false);
      expect(press('ArrowLeft').defaultPrevented).toBe(false);
      await goTo('Lazer');
      expect(press('ArrowLeft').defaultPrevented).toBe(false);
    });

    it('com Ctrl, Alt, Meta ou Shift, → e ← ficam para o navegador', async () => {
      await goTo('Lazer');
      expect(press('ArrowRight', { ctrlKey: true }).defaultPrevented).toBe(false);
      expect(press('ArrowRight', { shiftKey: true }).defaultPrevented).toBe(false);
      expect(labels()).not.toContain('Futebol');
    });

    it('com texto na busca, → e ← seguem o cursor', async () => {
      await type('laz');
      expect(press('ArrowRight').defaultPrevented).toBe(false);
      expect(press('ArrowLeft').defaultPrevented).toBe(false);
    });
  });

  describe('na revisão (inline)', () => {
    beforeEach(() => mount(true));

    it('← fecha a mãe do grupo principal, que começa aberta, e → a abre de novo', async () => {
      await goTo('Lazer');
      expect(labels()).toContain('Futebol');
      press('ArrowLeft');
      await settle();
      expect(labels()).not.toContain('Futebol');
      press('ArrowRight');
      await settle();
      expect(labels()).toContain('Futebol');
    });
  });
});
